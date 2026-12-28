package com.minibanco.account.api;

import com.minibanco.account.cache.AccountCache;
import com.minibanco.account.repository.AccountMovementRepository;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.repository.IdempotencyRecordRepository;
import com.minibanco.account.repository.OutboxEventRepository;
import com.minibanco.account.repository.LedgerEntryRepository;
import com.minibanco.account.repository.TransferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mssqlserver.MSSQLServerContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes de integracao do cache de saldo (Caffeine) com SQL Server real.
 *
 * <p>O cache e local da JVM; aqui o bean e o mesmo usado pela aplicacao, entao
 * os testes verificam tanto o acerto (conta em cache) quanto a invalidacao em
 * deposito, saque e transferencia.
 */
@SpringBootTest(properties = {
        "spring.datasource.password=testcontainers",
        "spring.kafka.admin.auto-create=false",
        "outbox.publisher.enabled=false",
		// Sem o job agendado: o teste controla o banco e o container pode encerrar.
		"reconciliation.job.enabled=false"
})
@AutoConfigureMockMvc
@Testcontainers
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class BalanceCacheIntegrationTest {

    private static final String OWNER = "user-1";
    private static final String OTHER = "user-2";

    @Container
    @ServiceConnection
    static final MSSQLServerContainer SQL_SERVER =
            new MSSQLServerContainer(DockerImageName.parse("mcr.microsoft.com/mssql/server:2022-latest"));

    private final MockMvc mockMvc;
    private final AccountRepository accountRepository;
    private final AccountMovementRepository accountMovementRepository;
    private final TransferRepository transferRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;
    private final AccountCache accountCache;

    BalanceCacheIntegrationTest(MockMvc mockMvc,
                                AccountRepository accountRepository,
                                AccountMovementRepository accountMovementRepository,
                                TransferRepository transferRepository,
                                LedgerEntryRepository ledgerEntryRepository,
                                IdempotencyRecordRepository idempotencyRecordRepository,
                                OutboxEventRepository outboxEventRepository,
                                JsonMapper jsonMapper,
                                AccountCache accountCache) {
        this.mockMvc = mockMvc;
        this.accountRepository = accountRepository;
        this.accountMovementRepository = accountMovementRepository;
        this.transferRepository = transferRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.jsonMapper = jsonMapper;
        this.accountCache = accountCache;
    }

    @BeforeEach
    void cleanDatabase() {
        accountCache.clear();
        idempotencyRecordRepository.deleteAll();
        outboxEventRepository.deleteAll();
        ledgerEntryRepository.deleteAll();
        accountMovementRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void shouldCacheAccountAndKeepBalanceFreshAfterDepositAndWithdrawal() throws Exception {
        long accountId = createAccount(OWNER, "Paulo Gustavo");

        // POST /accounts/me devolve e guarda a conta no cache.
        assertTrue(accountCache.findById(accountId).isPresent(),
                "POST /accounts/me deve popular o cache");

        // Acerto de cache nao pode pular a autorizacao por dono.
        mockMvc.perform(get("/accounts/{id}", accountId)
                        .with(tokenFor(OTHER)))
                .andExpect(status().isForbidden());

        assertEquals(0, BigDecimal.ZERO.compareTo(getAccount(accountId, OWNER).get("balance").decimalValue()));

        mockMvc.perform(post("/accounts/{id}/deposits", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "cache-deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isOk());

        assertTrue(accountCache.findById(accountId).isEmpty(), "deposito deve invalidar o cache");
        assertEquals(0, new BigDecimal("100.00").compareTo(
                getAccount(accountId, OWNER).get("balance").decimalValue()));
        assertTrue(accountCache.findById(accountId).isPresent(), "GET deve repopular o cache");

        MvcResult meAfterDeposit = mockMvc.perform(post("/accounts/me")
                        .with(tokenFor(OWNER)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode account = jsonMapper.readTree(meAfterDeposit.getResponse().getContentAsByteArray());
        assertEquals(0, new BigDecimal("100.00").compareTo(account.get("balance").decimalValue()));

        mockMvc.perform(post("/accounts/{id}/withdrawals", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "cache-withdrawal")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 40.00}"))
                .andExpect(status().isOk());

        assertTrue(accountCache.findById(accountId).isEmpty(), "saque deve invalidar o cache");
        assertEquals(0, new BigDecimal("60.00").compareTo(
                getAccount(accountId, OWNER).get("balance").decimalValue()));
    }

    @Test
    void shouldInvalidateBothAccountsOnTransfer() throws Exception {
        long fromId = createAccount(OWNER, "Paulo Gustavo");
        long toId = createAccount(OTHER, "Maria Silva");

        mockMvc.perform(post("/accounts/{id}/deposits", fromId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "cache-transfer-deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isOk());

        // Aquece os dois lados no cache antes da transferencia.
        getAccount(fromId, OWNER);
        getAccount(toId, OTHER);
        assertTrue(accountCache.findById(fromId).isPresent());
        assertTrue(accountCache.findById(toId).isPresent());

        mockMvc.perform(post("/transfers")
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "cache-transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromAccountId\":" + fromId + ",\"toAccountId\":" + toId
                                + ",\"amount\": 30.00}"))
                .andExpect(status().isCreated());

        assertTrue(accountCache.findById(fromId).isEmpty(), "origem deve ser invalidada");
        assertTrue(accountCache.findById(toId).isEmpty(), "destino deve ser invalidado");
        assertEquals(0, new BigDecimal("70.00").compareTo(
                getAccount(fromId, OWNER).get("balance").decimalValue()));
        assertEquals(0, new BigDecimal("30.00").compareTo(
                getAccount(toId, OTHER).get("balance").decimalValue()));
    }

    private JsonNode getAccount(long accountId, String subject) throws Exception {
        MvcResult result = mockMvc.perform(get("/accounts/{id}", accountId)
                        .with(tokenFor(subject)))
                .andExpect(status().isOk())
                .andReturn();
        return jsonMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private long createAccount(String subject, String holderName) throws Exception {
        MvcResult result = mockMvc.perform(post("/accounts/me")
                        .with(tokenFor(subject, holderName)))
                .andExpect(status().isOk())
                .andReturn();
        return jsonMapper.readTree(result.getResponse().getContentAsByteArray()).get("id").asLong();
    }

    private static RequestPostProcessor tokenFor(String subject) {
        return jwt().jwt(token -> token.subject(subject));
    }

    private static RequestPostProcessor tokenFor(String subject, String name) {
        return jwt().jwt(token -> token.subject(subject).claim("name", name));
    }
}
