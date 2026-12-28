package com.minibanco.account.api;

import com.minibanco.account.cache.AccountCache;
import com.minibanco.account.domain.Account;
import com.minibanco.account.repository.AccountMovementRepository;
import com.minibanco.account.repository.AccountRepository;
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
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes HTTP de autenticacao e autorizacao por dono.
 *
 * <p>O JWT e injetado pelo spring-security-test ({@code jwt()}): nao precisa
 * de Keycloak rodando. O banco e SQL Server real via Testcontainers.
 */
@SpringBootTest(properties = {
        "spring.datasource.password=testcontainers",
        // Nenhum teste aqui deve publicar evento no Kafka.
        "spring.kafka.admin.auto-create=false",
        // Sem o publicador do outbox: estes testes nao tem broker Kafka.
        "outbox.publisher.enabled=false",
		// Sem o job agendado: o teste controla o banco e o container pode encerrar.
		"reconciliation.job.enabled=false"
})
@AutoConfigureMockMvc
@Testcontainers
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class SecurityIntegrationTest {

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
    private final JsonMapper jsonMapper;
    private final AccountCache accountCache;

    SecurityIntegrationTest(MockMvc mockMvc,
                            AccountRepository accountRepository,
                            AccountMovementRepository accountMovementRepository,
                            TransferRepository transferRepository,
                            LedgerEntryRepository ledgerEntryRepository,
                            JsonMapper jsonMapper,
                            AccountCache accountCache) {
        this.mockMvc = mockMvc;
        this.accountRepository = accountRepository;
        this.accountMovementRepository = accountMovementRepository;
        this.transferRepository = transferRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.jsonMapper = jsonMapper;
        this.accountCache = accountCache;
    }

    @BeforeEach
    void cleanDatabase() {
        accountCache.clear();
        ledgerEntryRepository.deleteAll();
        accountMovementRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void shouldReturn401WithoutToken() throws Exception {
        mockMvc.perform(get("/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().string(containsString("Authentication is required")));
    }

    @Test
    void shouldAllowCorsPreflightFromFrontendOrigin() throws Exception {
        mockMvc.perform(options("/accounts")
                        .header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers",
                                "authorization,content-type,idempotency-key"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("POST")));
    }

    @Test
    void shouldRejectCorsPreflightFromAnotherOrigin() throws Exception {
        mockMvc.perform(options("/accounts")
                        .header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void shouldOpenOneAccountForTokenSubjectAndAllowOwnerToDeposit() throws Exception {
        long accountId = createAccount(OWNER, "Paulo Gustavo");

        mockMvc.perform(post("/accounts/{id}/deposits", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "deposit-owner")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 25.50}"))
                .andExpect(status().isOk());

        Account account = accountRepository.findById(accountId).orElseThrow();
        assertEquals(OWNER, account.getOwnerSubject());
        assertEquals(0, new BigDecimal("25.50").compareTo(account.getBalance()));
    }

    @Test
    void shouldReturnTheSameAccountWhenOpeningItTwice() throws Exception {
        long firstId = createAccount(OWNER, "Paulo Gustavo");

        MvcResult second = mockMvc.perform(post("/accounts/me")
                        .with(tokenFor(OWNER, "Outro Nome")))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = jsonMapper.readTree(second.getResponse().getContentAsByteArray());
        assertEquals(firstId, body.get("id").asLong());
        assertEquals("Paulo Gustavo", body.get("holderName").asString());
        assertEquals(1, accountRepository.findByOwnerSubject(OWNER).size());
    }

    @Test
    void shouldProvisionOnlyOneAccountWhenTwoFirstAccessesRace() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<Long> firstAccess = () -> {
                start.await();
                return createAccount(OWNER, "Paulo Gustavo");
            };
            Future<Long> first = executor.submit(firstAccess);
            Future<Long> second = executor.submit(firstAccess);
            start.countDown();

            // As duas requisicoes devolvem a mesma conta e o banco tem uma so.
            assertEquals(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
            assertEquals(1, accountRepository.findByOwnerSubject(OWNER).size());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldWithdrawAndRejectWithdrawAboveBalance() throws Exception {
        long accountId = createAccount(OWNER, "Paulo Gustavo");
        mockMvc.perform(post("/accounts/{id}/deposits", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "deposit-before-withdraw")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/accounts/{id}/withdrawals", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "withdraw-owner")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 40.00}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/accounts/{id}/withdrawals", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "withdraw-too-much")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(containsString("Insufficient funds")));

        Account account = accountRepository.findById(accountId).orElseThrow();
        assertEquals(0, new BigDecimal("60.00").compareTo(account.getBalance()));
    }

    @Test
    void shouldFreezeAndReactivateAccountBlockingOutflowsButAllowingDeposits() throws Exception {
        long ownerId = createAccount(OWNER, "Paulo Gustavo");
        long otherId = createAccount(OTHER, "Maria Silva");
        mockMvc.perform(post("/accounts/{id}/deposits", ownerId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "deposit-before-freeze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 200.00}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/accounts/{id}/freeze", ownerId).with(tokenFor(OWNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
        mockMvc.perform(post("/accounts/{id}/freeze", ownerId).with(tokenFor(OTHER)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/accounts/{id}/withdrawals", ownerId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "withdraw-while-frozen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 10.00}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(containsString("Account frozen")));
        // Conta congelada tem precedencia sobre o limite por operacao.
        mockMvc.perform(post("/accounts/{id}/withdrawals", ownerId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "withdraw-while-frozen-over-limit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 5000.01}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(containsString("Account frozen")));
        mockMvc.perform(post("/transfers")
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "transfer-while-frozen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromAccountId\":" + ownerId + ",\"toAccountId\":" + otherId
                                + ",\"amount\": 10.00}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(containsString("Account frozen")));
        // Entrada continua permitida em conta congelada.
        mockMvc.perform(post("/accounts/{id}/deposits", ownerId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "deposit-while-frozen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 50.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));

        mockMvc.perform(post("/accounts/{id}/activate", ownerId).with(tokenFor(OWNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mockMvc.perform(post("/accounts/{id}/withdrawals", ownerId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "withdraw-after-activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 10.00}"))
                .andExpect(status().isOk());

        Account account = accountRepository.findById(ownerId).orElseThrow();
        assertEquals(0, new BigDecimal("240.00").compareTo(account.getBalance()));
    }

    @Test
    void shouldEnforcePerTransferAndDailyTransferLimits() throws Exception {
        long ownerId = createAccount(OWNER, "Paulo Gustavo");
        long otherId = createAccount(OTHER, "Maria Silva");
        mockMvc.perform(post("/accounts/{id}/deposits", ownerId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "deposit-large")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 20000.00}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/transfers")
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "transfer-above-max")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromAccountId\":" + ownerId + ",\"toAccountId\":" + otherId
                                + ",\"amount\": 5000.01}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Transfer limit exceeded"))
                .andExpect(jsonPath("$.scope").value("per_transfer"));

        for (int i = 1; i <= 2; i++) {
            mockMvc.perform(post("/transfers")
                            .with(tokenFor(OWNER))
                            .header("Idempotency-Key", "transfer-daily-" + i)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"fromAccountId\":" + ownerId + ",\"toAccountId\":" + otherId
                                    + ",\"amount\": 5000.00}"))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(post("/transfers")
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "transfer-daily-over")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromAccountId\":" + ownerId + ",\"toAccountId\":" + otherId
                                + ",\"amount\": 0.01}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Transfer limit exceeded"))
                .andExpect(jsonPath("$.scope").value("daily"));

        Account from = accountRepository.findById(ownerId).orElseThrow();
        Account to = accountRepository.findById(otherId).orElseThrow();
        assertEquals(0, new BigDecimal("10000.00").compareTo(from.getBalance()));
        assertEquals(0, new BigDecimal("10000.00").compareTo(to.getBalance()));
    }

    @Test
    void shouldEnforcePerOperationAndDailyDepositAndWithdrawalLimits() throws Exception {
        long accountId = createAccount(OWNER, "Paulo Gustavo");

        mockMvc.perform(post("/accounts/{id}/deposits", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "deposit-above-max")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 50000.01}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Deposit limit exceeded"))
                .andExpect(jsonPath("$.operation").value("DEPOSIT"))
                .andExpect(jsonPath("$.scope").value("per_operation"));

        for (int i = 1; i <= 2; i++) {
            mockMvc.perform(post("/accounts/{id}/deposits", accountId)
                            .with(tokenFor(OWNER))
                            .header("Idempotency-Key", "deposit-daily-" + i)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"amount\": 50000.00}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/accounts/{id}/deposits", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "deposit-daily-over")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 0.01}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Deposit limit exceeded"))
                .andExpect(jsonPath("$.operation").value("DEPOSIT"))
                .andExpect(jsonPath("$.scope").value("daily"));

        mockMvc.perform(post("/accounts/{id}/withdrawals", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "withdrawal-above-max")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 5000.01}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Withdrawal limit exceeded"))
                .andExpect(jsonPath("$.operation").value("WITHDRAWAL"))
                .andExpect(jsonPath("$.scope").value("per_operation"));

        for (int i = 1; i <= 2; i++) {
            mockMvc.perform(post("/accounts/{id}/withdrawals", accountId)
                            .with(tokenFor(OWNER))
                            .header("Idempotency-Key", "withdrawal-daily-" + i)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"amount\": 5000.00}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/accounts/{id}/withdrawals", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "withdrawal-daily-over")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 0.01}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Withdrawal limit exceeded"))
                .andExpect(jsonPath("$.operation").value("WITHDRAWAL"))
                .andExpect(jsonPath("$.scope").value("daily"));

        Account account = accountRepository.findById(accountId).orElseThrow();
        assertEquals(0, new BigDecimal("90000.00").compareTo(account.getBalance()));
    }

    @Test
    void shouldLookupRecipientByKeyWithoutExposingBalanceOrOwner() throws Exception {
        createAccount(OWNER, "Paulo Gustavo", "paulo@example.com");
        long otherId = createAccount(OTHER, "Maria Silva", "Maria@Example.com");

        // A chave e normalizada (minusculas, sem espacos) e persistida na criacao.
        assertEquals("maria@example.com",
                accountRepository.findById(otherId).orElseThrow().getTransferKey());

        MvcResult result = mockMvc.perform(get("/accounts/lookup")
                        .param("key", "  MARIA@example.COM  ")
                        .with(tokenFor(OWNER)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(2, body.size());
        assertEquals(otherId, body.get("id").asLong());
        assertEquals("Maria Silva", body.get("holderName").asString());
        assertEquals(false, body.has("balance"));
        assertEquals(false, body.has("ownerSubject"));
        assertEquals(false, body.has("transferKey"));
    }

    @Test
    void shouldReturn404WhenLookupKeyDoesNotExist() throws Exception {
        createAccount(OWNER, "Paulo Gustavo", "paulo@example.com");

        mockMvc.perform(get("/accounts/lookup")
                        .param("key", "missing@example.com")
                        .with(tokenFor(OWNER)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().string(containsString("Recipient not found")));
    }

    @Test
    void shouldReturn422WhenLookingUpOwnAccountByKey() throws Exception {
        createAccount(OWNER, "Paulo Gustavo", "paulo@example.com");

        mockMvc.perform(get("/accounts/lookup")
                        .param("key", "PAULO@example.com")
                        .with(tokenFor(OWNER)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().string(containsString("Invalid transfer")));
    }

    @Test
    void shouldReturn400WhenLookupKeyIsBlank() throws Exception {
        createAccount(OWNER, "Paulo Gustavo", "paulo@example.com");

        mockMvc.perform(get("/accounts/lookup")
                        .param("key", "   ")
                        .with(tokenFor(OWNER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().string(containsString("Invalid transfer key")));
    }

    @Test
    void shouldUsePreferredUsernameAsTransferKeyWhenEmailIsMissing() throws Exception {
        MvcResult result = mockMvc.perform(post("/accounts/me")
                        .with(jwt().jwt(token -> token.subject(OTHER)
                                .claim("name", "Maria Silva")
                                .claim("preferred_username", "Maria.Silva"))))
                .andExpect(status().isOk())
                .andReturn();
        long accountId = jsonMapper.readTree(result.getResponse().getContentAsByteArray())
                .get("id").asLong();

        assertEquals("maria.silva",
                accountRepository.findById(accountId).orElseThrow().getTransferKey());
    }

    @Test
    void shouldBackfillTransferKeyForExistingAccount() throws Exception {
        long accountId = createAccount(OWNER, "Paulo Gustavo");
        assertNull(accountRepository.findById(accountId).orElseThrow().getTransferKey());

        // Simula uma instancia nova (cache vazio) apos o deploy da migration V8.
        accountCache.clear();
        mockMvc.perform(post("/accounts/me")
                        .with(tokenFor(OWNER, "Paulo Gustavo", "paulo@example.com")))
                .andExpect(status().isOk());

        assertEquals("paulo@example.com",
                accountRepository.findById(accountId).orElseThrow().getTransferKey());
    }

    @Test
    void shouldReturn403WhenOperatingSomeoneElsesAccount() throws Exception {
        long accountId = createAccount(OWNER, "Paulo Gustavo");

        MvcResult readResult = mockMvc.perform(get("/accounts/{id}", accountId)
                        .with(tokenFor(OTHER)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andReturn();
        JsonNode problem = jsonMapper.readTree(readResult.getResponse().getContentAsByteArray());
        assertEquals("Forbidden", problem.get("title").asString());

        mockMvc.perform(post("/accounts/{id}/deposits", accountId)
                        .with(tokenFor(OTHER))
                        .header("Idempotency-Key", "deposit-other")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 10.00}"))
                .andExpect(status().isForbidden());

        MvcResult listResult = mockMvc.perform(get("/accounts")
                        .with(tokenFor(OTHER)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode accounts = jsonMapper.readTree(listResult.getResponse().getContentAsByteArray());
        assertEquals(0, accounts.size());

        Account account = accountRepository.findById(accountId).orElseThrow();
        assertEquals(0, BigDecimal.ZERO.compareTo(account.getBalance()));
    }

    @Test
    void shouldReturn403WhenTransferringFromSomeoneElsesAccount() throws Exception {
        long fromId = createAccount(OWNER, "Origem");
        long toId = createAccount(OTHER, "Destino");
        mockMvc.perform(post("/accounts/{id}/deposits", fromId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "deposit-from")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/transfers")
                        .with(tokenFor(OTHER))
                        .header("Idempotency-Key", "transfer-from-other")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromAccountId\":" + fromId
                                + ",\"toAccountId\":" + toId
                                + ",\"amount\": 10.00}"))
                .andExpect(status().isForbidden());

        Account from = accountRepository.findById(fromId).orElseThrow();
        Account to = accountRepository.findById(toId).orElseThrow();
        assertEquals(0, new BigDecimal("100.00").compareTo(from.getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(to.getBalance()));
    }

    @Test
    void shouldExposeOnlyOwnMovementsAndForbidOtherUsers() throws Exception {
        long ownerId = createAccount(OWNER, "Paulo Gustavo");
        long otherId = createAccount(OTHER, "Maria Silva");

        mockMvc.perform(post("/accounts/{id}/deposits", ownerId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "movement-deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/accounts/{id}/withdrawals", ownerId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "movement-withdraw")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 30.00}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/transfers")
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "movement-transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromAccountId\":" + ownerId + ",\"toAccountId\":" + otherId
                                + ",\"amount\": 20.00}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fromHolderName").value("Paulo Gustavo"))
                .andExpect(jsonPath("$.toHolderName").value("Maria Silva"));

        mockMvc.perform(get("/accounts/{id}/movements", ownerId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/accounts/{id}/movements", ownerId).with(tokenFor(OTHER)))
                .andExpect(status().isForbidden());

        MvcResult ownerResult = mockMvc.perform(get("/accounts/{id}/movements", ownerId)
                        .header("X-Correlation-Id", "corr-test-123")
                        .with(tokenFor(OWNER)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "corr-test-123"))
                .andReturn();
        JsonNode ownerPage = jsonMapper.readTree(ownerResult.getResponse().getContentAsByteArray());
        JsonNode ownerMovements = ownerPage.get("content");
        assertEquals(3, ownerMovements.size());
        assertEquals(3, ownerPage.get("totalElements").asLong());
        assertEquals(1, ownerPage.get("totalPages").asInt());
        assertEquals(false, ownerPage.get("hasNext").asBoolean());
        JsonNode transferOut = findMovement(ownerMovements, "TRANSFER_OUT");
        assertEquals(0, new BigDecimal("20.00").compareTo(transferOut.get("amount").decimalValue()));
        assertEquals(otherId, transferOut.get("counterpartyAccountId").asLong());
        assertEquals("Maria Silva", transferOut.get("counterpartyName").asString());
        assertEquals(0, new BigDecimal("30.00").compareTo(
                findMovement(ownerMovements, "WITHDRAWAL").get("amount").decimalValue()));
        assertEquals(0, new BigDecimal("100.00").compareTo(
                findMovement(ownerMovements, "DEPOSIT").get("amount").decimalValue()));

        mockMvc.perform(get("/accounts/{id}/movements", ownerId)
                        .param("type", "TRANSFER_OUT")
                        .param("size", "1")
                        .with(tokenFor(OWNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].type").value("TRANSFER_OUT"))
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/accounts/{id}/movements", ownerId)
                        .param("page", "1")
                        .param("size", "2")
                        .with(tokenFor(OWNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.hasNext").value(false));

        mockMvc.perform(get("/accounts/{id}/movements", ownerId)
                        .param("from", "2000-01-01T00:00:00Z")
                        .param("to", "2000-01-02T00:00:00Z")
                        .with(tokenFor(OWNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/accounts/{id}/movements", ownerId)
                        .param("size", "0")
                        .with(tokenFor(OWNER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid movement query"));

        MvcResult otherResult = mockMvc.perform(get("/accounts/{id}/movements", otherId)
                        .with(tokenFor(OTHER)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode otherMovements = jsonMapper.readTree(otherResult.getResponse().getContentAsByteArray())
                .get("content");
        assertEquals(1, otherMovements.size());
        assertEquals("TRANSFER_IN", otherMovements.get(0).get("type").asString());
        assertEquals("Paulo Gustavo", otherMovements.get(0).get("counterpartyName").asString());
    }

    @Test
    void shouldRecordDoubleEntryLedgerAndReconcileAccount() throws Exception {
        long ownerId = createAccount(OWNER, "Paulo Gustavo", "paulo@example.com");
        long otherId = createAccount(OTHER, "Maria Silva", "maria@example.com");

        mockMvc.perform(post("/accounts/{id}/deposits", ownerId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "ledger-deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/accounts/{id}/withdrawals", ownerId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "ledger-withdraw")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 30.00}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/transfers")
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "ledger-transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromAccountId\":" + ownerId + ",\"toAccountId\":" + otherId
                                + ",\"amount\": 20.00}"))
                .andExpect(status().isCreated());

        // Cada operacao grava duas linhas com o mesmo transaction_ref e soma zero.
        assertEquals(6L, ledgerEntryRepository.count());
        mockMvc.perform(get("/accounts/{id}/reconciliation", ownerId)
                        .with(tokenFor(OWNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(ownerId))
                .andExpect(jsonPath("$.accountBalance").value(50.00))
                .andExpect(jsonPath("$.ledgerBalance").value(50.00))
                .andExpect(jsonPath("$.consistent").value(true))
                .andExpect(jsonPath("$.entryCount").value(3));
        mockMvc.perform(get("/accounts/{id}/reconciliation", otherId)
                        .with(tokenFor(OTHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountBalance").value(20.00))
                .andExpect(jsonPath("$.ledgerBalance").value(20.00))
                .andExpect(jsonPath("$.consistent").value(true))
                .andExpect(jsonPath("$.entryCount").value(1));

        mockMvc.perform(get("/accounts/{id}/reconciliation", ownerId)
                        .with(tokenFor(OTHER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/accounts/{id}/reconciliation", ownerId))
                .andExpect(status().isUnauthorized());

        // Simula uma escrita fora do ledger: o job/endpoint precisa acusar divergencia.
        Account tampered = accountRepository.findById(ownerId).orElseThrow();
        tampered.credit(new BigDecimal("5.00"));
        accountRepository.save(tampered);

        mockMvc.perform(get("/accounts/{id}/reconciliation", ownerId)
                        .with(tokenFor(OWNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountBalance").value(55.00))
                .andExpect(jsonPath("$.ledgerBalance").value(50.00))
                .andExpect(jsonPath("$.consistent").value(false));
    }

    private static JsonNode findMovement(JsonNode movements, String type) {
        for (JsonNode movement : movements) {
            if (type.equals(movement.get("type").asString())) {
                return movement;
            }
        }
        throw new AssertionError("movement not found: " + type);
    }

    private long createAccount(String subject, String holderName) throws Exception {
        return createAccountWithToken(subject, holderName, tokenFor(subject, holderName));
    }

    private long createAccount(String subject, String holderName, String email) throws Exception {
        return createAccountWithToken(subject, holderName, tokenFor(subject, holderName, email));
    }

    private long createAccountWithToken(String subject,
                                        String holderName,
                                        RequestPostProcessor token) throws Exception {
        MvcResult result = mockMvc.perform(post("/accounts/me")
                        .with(token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(subject, body.get("ownerSubject").asString());
        assertEquals(holderName, body.get("holderName").asString());
        return body.get("id").asLong();
    }

    private static RequestPostProcessor tokenFor(String subject) {
        return jwt().jwt(token -> token.subject(subject));
    }

    private static RequestPostProcessor tokenFor(String subject, String name) {
        return jwt().jwt(token -> token.subject(subject).claim("name", name));
    }

    private static RequestPostProcessor tokenFor(String subject, String name, String email) {
        return jwt().jwt(token -> token.subject(subject).claim("name", name).claim("email", email));
    }
}
