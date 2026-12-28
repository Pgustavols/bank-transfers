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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Testes de idempotencia com HTTP real, JWT de teste e SQL Server real.
 *
 * <p>Repeticao sequencial, reuso com corpo diferente e concorrencia sao
 * provados contra o banco de verdade, incluindo a constraint unica
 * (owner_subject, idempotency_key). O Kafka e simulado apenas para nao
 * depender de um broker a cada teste de transferencia.
 */
@SpringBootTest(properties = {
        "spring.datasource.password=testcontainers",
        "spring.kafka.admin.auto-create=false",
        // Aqui o publicador do outbox nao roda: o foco e a chave de idempotencia.
        "outbox.publisher.enabled=false",
		// Sem o job agendado: o teste controla o banco e o container pode encerrar.
		"reconciliation.job.enabled=false"
})
@AutoConfigureMockMvc
@Testcontainers
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class IdempotencyIntegrationTest {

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

    IdempotencyIntegrationTest(MockMvc mockMvc,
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
    void shouldReplayOriginalDepositResponseAndNotCreditTwice() throws Exception {
        long accountId = createAccount(OWNER, "Alice");

        MvcResult first = performDeposit(OWNER, accountId, "deposit-key-1", "25.50");
        assertEquals(200, first.getResponse().getStatus());

        MvcResult repeated = performDeposit(OWNER, accountId, "deposit-key-1", "25.50");
        assertEquals(200, repeated.getResponse().getStatus());
        assertArrayEquals(first.getResponse().getContentAsByteArray(),
                repeated.getResponse().getContentAsByteArray(),
                "a repeticao deve devolver exatamente o corpo original");

        assertEquals(0, new BigDecimal("25.50").compareTo(reloadBalance(accountId)));
        assertEquals(1, idempotencyRecordRepository.count());
    }

    @Test
    void shouldReplayDepositAfterDailyLimitReachedWithoutReevaluatingLimits() throws Exception {
        long accountId = createAccount(OWNER, "Alice");

        MvcResult first = performDeposit(OWNER, accountId, "deposit-daily-a", "50000.00");
        assertEquals(200, first.getResponse().getStatus());
        MvcResult second = performDeposit(OWNER, accountId, "deposit-daily-b", "50000.00");
        assertEquals(200, second.getResponse().getStatus());

        MvcResult overLimit = performDeposit(OWNER, accountId, "deposit-daily-c", "0.01");
        assertProblem(overLimit, 422, "Deposit limit exceeded",
                "Deposit daily limit of 100000.00 would be exceeded");

        // A chave original continua devolvendo o resultado, mesmo com o limite diario cheio.
        MvcResult repeated = performDeposit(OWNER, accountId, "deposit-daily-a", "50000.00");
        assertEquals(200, repeated.getResponse().getStatus());
        assertArrayEquals(first.getResponse().getContentAsByteArray(),
                repeated.getResponse().getContentAsByteArray(),
                "a repeticao deve devolver exatamente o corpo original");

        assertEquals(0, new BigDecimal("100000.00").compareTo(reloadBalance(accountId)));
        assertEquals(2, idempotencyRecordRepository.count());
    }

    @Test
    void shouldRejectSameIdempotencyKeyWithDifferentDepositBody() throws Exception {
        long accountId = createAccount(OWNER, "Alice");
        assertEquals(200, performDeposit(OWNER, accountId, "deposit-key-2", "25.50")
                .getResponse().getStatus());

        MvcResult conflict = performDeposit(OWNER, accountId, "deposit-key-2", "10.00");

        assertProblem(conflict, 409, "Idempotency key conflict",
                "Idempotency-Key was already used with a different request");
        assertEquals(0, new BigDecimal("25.50").compareTo(reloadBalance(accountId)));
        assertEquals(1, idempotencyRecordRepository.count());
    }

    @Test
    void shouldRejectMissingBlankAndTooLongIdempotencyKeys() throws Exception {
        long accountId = createAccount(OWNER, "Alice");

        MvcResult missing = performDeposit(OWNER, accountId, null, "10.00");
        assertProblem(missing, 400, "Invalid idempotency key",
                "Idempotency-Key header is required");

        MvcResult blank = performDeposit(OWNER, accountId, "   ", "10.00");
        assertProblem(blank, 400, "Invalid idempotency key",
                "Idempotency-Key header is required");

        MvcResult tooLong = performDeposit(OWNER, accountId, "x".repeat(256), "10.00");
        assertProblem(tooLong, 400, "Invalid idempotency key",
                "Idempotency-Key must have at most 255 characters");

        MvcResult transferMissing = performTransfer(OWNER, null, accountId, accountId, "10.00");
        assertProblem(transferMissing, 400, "Invalid idempotency key",
                "Idempotency-Key header is required");

        assertEquals(0, BigDecimal.ZERO.compareTo(reloadBalance(accountId)));
        assertEquals(0, idempotencyRecordRepository.count());
    }

    @Test
    void shouldAllowSameIdempotencyKeyForDifferentUsers() throws Exception {
        long aliceAccount = createAccount(OWNER, "Alice");
        long bobAccount = createAccount(OTHER, "Bob");

        assertEquals(200, performDeposit(OWNER, aliceAccount, "shared-key", "10.00")
                .getResponse().getStatus());
        assertEquals(200, performDeposit(OTHER, bobAccount, "shared-key", "20.00")
                .getResponse().getStatus());

        assertEquals(0, new BigDecimal("10.00").compareTo(reloadBalance(aliceAccount)));
        assertEquals(0, new BigDecimal("20.00").compareTo(reloadBalance(bobAccount)));
        assertEquals(2, idempotencyRecordRepository.count());
    }

    @Test
    void shouldExecuteSimultaneousDepositsWithSameKeyOnlyOnce() throws Exception {
        long accountId = createAccount(OWNER, "Alice");
        int concurrentRequests = 4;
        ExecutorService executor = Executors.newFixedThreadPool(concurrentRequests);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < concurrentRequests; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return performDeposit(OWNER, accountId, "concurrent-deposit-key", "25.50");
                }));
            }
            start.countDown();

            byte[] firstBody = null;
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(30, TimeUnit.SECONDS);
                assertEquals(200, result.getResponse().getStatus());
                byte[] body = result.getResponse().getContentAsByteArray();
                if (firstBody == null) {
                    firstBody = body;
                } else {
                    assertArrayEquals(firstBody, body,
                            "todas as requisicoes simultaneas devem ver o mesmo resultado");
                }
            }
        } finally {
            executor.shutdownNow();
        }

        assertEquals(0, new BigDecimal("25.50").compareTo(reloadBalance(accountId)));
        assertEquals(1, idempotencyRecordRepository.count());
    }

    @Test
    void shouldReplayTransferAndRecordEventOnlyOnce() throws Exception {
        long fromId = createAccount(OWNER, "Alice");
        long toId = createAccount(OTHER, "Bob");
        assertEquals(200, performDeposit(OWNER, fromId, "seed-deposit", "100.00")
                .getResponse().getStatus());

        MvcResult first = performTransfer(OWNER, "transfer-key-1", fromId, toId, "30.00");
        assertEquals(201, first.getResponse().getStatus());

        MvcResult repeated = performTransfer(OWNER, "transfer-key-1", fromId, toId, "30.00");
        assertEquals(201, repeated.getResponse().getStatus());
        assertArrayEquals(first.getResponse().getContentAsByteArray(),
                repeated.getResponse().getContentAsByteArray(),
                "a transferencia repetida deve devolver o resultado original");

        MvcResult conflict = performTransfer(OWNER, "transfer-key-1", fromId, toId, "10.00");
        assertProblem(conflict, 409, "Idempotency key conflict",
                "Idempotency-Key was already used with a different request");

        assertEquals(0, new BigDecimal("70.00").compareTo(reloadBalance(fromId)));
        assertEquals(0, new BigDecimal("30.00").compareTo(reloadBalance(toId)));
        assertEquals(1, transferRepository.count());
        assertEquals(2, idempotencyRecordRepository.count());
        assertEquals(1, outboxEventRepository.count(),
                "a transferencia repetida deve gravar um unico evento no outbox");
    }

    @Test
    void shouldExecuteSimultaneousTransfersWithSameKeyOnlyOnce() throws Exception {
        long fromId = createAccount(OWNER, "Alice");
        long toId = createAccount(OTHER, "Bob");
        assertEquals(200, performDeposit(OWNER, fromId, "seed-deposit-concurrent", "100.00")
                .getResponse().getStatus());

        int concurrentRequests = 2;
        ExecutorService executor = Executors.newFixedThreadPool(concurrentRequests);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < concurrentRequests; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return performTransfer(OWNER, "concurrent-transfer-key", fromId, toId, "30.00");
                }));
            }
            start.countDown();

            byte[] firstBody = null;
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(30, TimeUnit.SECONDS);
                assertEquals(201, result.getResponse().getStatus());
                byte[] body = result.getResponse().getContentAsByteArray();
                if (firstBody == null) {
                    firstBody = body;
                } else {
                    assertArrayEquals(firstBody, body,
                            "as duas requisicoes simultaneas devem ver a mesma transferencia");
                }
            }
        } finally {
            executor.shutdownNow();
        }

        assertEquals(0, new BigDecimal("70.00").compareTo(reloadBalance(fromId)));
        assertEquals(0, new BigDecimal("30.00").compareTo(reloadBalance(toId)));
        assertEquals(1, transferRepository.count());
        assertEquals(2, idempotencyRecordRepository.count());
        assertEquals(1, outboxEventRepository.count(),
                "as duas requisicoes simultaneas devem gravar um unico evento no outbox");
    }

    @Test
    void shouldReplayWithdrawAndNotDebitTwice() throws Exception {
        long accountId = createAccount(OWNER, "Alice");
        assertEquals(200, performDeposit(OWNER, accountId, "seed-withdraw", "100.00")
                .getResponse().getStatus());

        MvcResult first = performWithdraw(OWNER, accountId, "withdraw-key-1", "30.00");
        assertEquals(200, first.getResponse().getStatus());

        MvcResult repeated = performWithdraw(OWNER, accountId, "withdraw-key-1", "30.00");
        assertEquals(200, repeated.getResponse().getStatus());
        assertArrayEquals(first.getResponse().getContentAsByteArray(),
                repeated.getResponse().getContentAsByteArray(),
                "o saque repetido deve devolver exatamente o corpo original");

        assertEquals(0, new BigDecimal("70.00").compareTo(reloadBalance(accountId)));
        assertEquals(2, idempotencyRecordRepository.count());
    }

    private long createAccount(String subject, String holderName) throws Exception {
        MvcResult result = mockMvc.perform(post("/accounts/me")
                        .with(tokenFor(subject, holderName)))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus());
        return jsonMapper.readTree(result.getResponse().getContentAsByteArray())
                .get("id").asLong();
    }

    private MvcResult performWithdraw(String subject,
                                      long accountId,
                                      String idempotencyKey,
                                      String amount) throws Exception {
        var request = post("/accounts/{id}/withdrawals", accountId)
                .with(tokenFor(subject))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + "}");
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request).andReturn();
    }

    private MvcResult performDeposit(String subject,
                                     long accountId,
                                     String idempotencyKey,
                                     String amount) throws Exception {
        var request = post("/accounts/{id}/deposits", accountId)
                .with(tokenFor(subject))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + "}");
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request).andReturn();
    }

    private MvcResult performTransfer(String subject,
                                      String idempotencyKey,
                                      long fromId,
                                      long toId,
                                      String amount) throws Exception {
        var request = post("/transfers")
                .with(tokenFor(subject))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromAccountId\":" + fromId
                        + ",\"toAccountId\":" + toId
                        + ",\"amount\":" + amount + "}");
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request).andReturn();
    }

    private BigDecimal reloadBalance(long accountId) {
        return accountRepository.findById(accountId).orElseThrow().getBalance();
    }

    private void assertProblem(MvcResult result, int status, String title, String detail) throws Exception {
        assertEquals(status, result.getResponse().getStatus());
        assertTrue(result.getResponse().getContentType()
                .startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));
        JsonNode problem = jsonMapper.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(title, problem.get("title").asString());
        assertEquals(detail, problem.get("detail").asString());
    }

    private static RequestPostProcessor tokenFor(String subject) {
        return jwt().jwt(token -> token.subject(subject));
    }

    private static RequestPostProcessor tokenFor(String subject, String name) {
        return jwt().jwt(token -> token.subject(subject).claim("name", name));
    }
}
