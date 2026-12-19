package com.minibanco.account.service;

import com.minibanco.account.api.dto.CreateTransferRequest;
import com.minibanco.account.domain.Account;
import com.minibanco.account.event.TransferCompletedEvent;
import com.minibanco.account.exception.InsufficientFundsException;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.repository.IdempotencyRecordRepository;
import com.minibanco.account.repository.TransferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.TestConstructor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.mssqlserver.MSSQLServerContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Testes de concorrencia com SQL Server real (Testcontainers).
 *
 * <p>Os testes unitarios usam mocks e nao provam o lock otimista. Aqui cada
 * thread abre sua propria transacao contra o banco, e o {@code @Version} da
 * entidade e a constraint {@code balance >= 0} sao exercitados de verdade.
 */
@SpringBootTest(properties = {
        "spring.datasource.password=testcontainers",
        "spring.kafka.consumer.group-id=transfer-concurrency-test",
        "spring.kafka.consumer.auto-offset-reset=earliest",
        "spring.kafka.consumer.value-deserializer=org.springframework.kafka.support.serializer.JacksonJsonDeserializer",
        "spring.kafka.consumer.properties.spring.json.trusted.packages=com.minibanco.account.event",
        "spring.kafka.consumer.properties.spring.json.value.default.type=com.minibanco.account.event.TransferCompletedEvent",
        "spring.kafka.consumer.properties.spring.json.use.type.headers=false"
})
@Testcontainers
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Import(TransferConcurrencyIntegrationTest.KafkaTestConfig.class)
class TransferConcurrencyIntegrationTest {

    private static final String OWNER = "user-1";
    private static final String OTHER_OWNER = "user-2";

    // Mesma imagem do docker-compose.yml, para o teste rodar offline depois do primeiro pull.
    @Container
    @ServiceConnection
    static final MSSQLServerContainer SQL_SERVER =
            new MSSQLServerContainer(DockerImageName.parse("mcr.microsoft.com/mssql/server:2022-latest"));

    // Kafka real para provar que so a transferencia commitada publica o evento.
    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA =
            new KafkaContainer(DockerImageName.parse("apache/kafka:4.4.0"));

    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final TransferService transferService;
    private final PlatformTransactionManager transactionManager;
    private final TransferEventTestListener eventListener;

    TransferConcurrencyIntegrationTest(
            AccountRepository accountRepository,
            TransferRepository transferRepository,
            IdempotencyRecordRepository idempotencyRecordRepository,
            TransferService transferService,
            PlatformTransactionManager transactionManager,
            TransferEventTestListener eventListener) {
        this.accountRepository = accountRepository;
        this.transferRepository = transferRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.transferService = transferService;
        this.transactionManager = transactionManager;
        this.eventListener = eventListener;
    }

    @BeforeEach
    void cleanDatabase() {
        // transfer tem FK para account: apaga os filhos primeiro.
        idempotencyRecordRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
        eventListener.clear();
    }

    @Test
    void shouldCommitOnlyOneOfTwoConcurrentTransfersAndKeepBalancesConsistent() throws Exception {
        Account from = createAccountWithBalance("Origem", OWNER, "100.00");
        Account to = createAccountWithBalance("Destino", OTHER_OWNER, "0.00");
        long fromVersionBefore = from.getVersion();
        long toVersionBefore = to.getVersion();

        CountDownLatch bothInTransaction = new CountDownLatch(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        // Chaves diferentes: sao duas transferencias independentes disputando a conta.
        Callable<Boolean> firstAttempt = () -> runAsSubject(OWNER, () -> attemptTransfer(
                from, to, new BigDecimal("30.00"), "concurrent-transfer-1", bothInTransaction));
        Callable<Boolean> secondAttempt = () -> runAsSubject(OWNER, () -> attemptTransfer(
                from, to, new BigDecimal("30.00"), "concurrent-transfer-2", bothInTransaction));

        try {
            Future<Boolean> first = executor.submit(firstAttempt);
            Future<Boolean> second = executor.submit(secondAttempt);

            int successes = (first.get(30, TimeUnit.SECONDS) ? 1 : 0)
                    + (second.get(30, TimeUnit.SECONDS) ? 1 : 0);

            assertEquals(1, successes, "exactly one concurrent transfer should commit");
        } finally {
            executor.shutdownNow();
        }

        Account reloadedFrom = reload(from.getId());
        Account reloadedTo = reload(to.getId());
        assertEquals(0, new BigDecimal("70.00").compareTo(reloadedFrom.getBalance()));
        assertEquals(0, new BigDecimal("30.00").compareTo(reloadedTo.getBalance()));
        assertEquals(1, transferRepository.count());
        assertEquals(fromVersionBefore + 1, reloadedFrom.getVersion());
        assertEquals(toVersionBefore + 1, reloadedTo.getVersion());

        // So a transacao commitada dispara o evento; a que falhou no lock nao publica nada.
        TransferCompletedEvent published = eventListener.poll(Duration.ofSeconds(15));
        assertNotNull(published, "committed transfer should publish transfer-completed");
        assertEquals(from.getId(), published.fromAccountId());
        assertEquals(to.getId(), published.toAccountId());
        assertEquals(0, new BigDecimal("30.00").compareTo(published.amount()));
        assertNull(eventListener.poll(Duration.ofMillis(500)),
                "rolled-back transfer must not publish transfer-completed");
    }

    @Test
    void shouldKeepInvariantsUnderManyConcurrentTransfers() throws Exception {
        int threads = 10;
        BigDecimal initialBalance = new BigDecimal("50.00");
        BigDecimal amount = new BigDecimal("10.00");
        Account from = createAccountWithBalance("Origem", OWNER, initialBalance.toPlainString());
        Account to = createAccountWithBalance("Destino", OTHER_OWNER, "0.00");

        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Outcome>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threads; i++) {
                String idempotencyKey = "concurrent-transfer-many-" + i;
                futures.add(executor.submit(() -> runAsSubject(OWNER, () -> {
                    start.await();
                    try {
                        transferService.transfer(new CreateTransferRequest(
                                from.getId(), to.getId(), amount), idempotencyKey);
                        return Outcome.SUCCESS;
                    } catch (OptimisticLockingFailureException ex) {
                        return Outcome.CONFLICT;
                    } catch (InsufficientFundsException ex) {
                        return Outcome.INSUFFICIENT_FUNDS;
                    }
                })));
            }

            start.countDown();

            int successes = 0;
            int conflicts = 0;
            int insufficientFunds = 0;
            for (Future<Outcome> future : futures) {
                switch (future.get(30, TimeUnit.SECONDS)) {
                    case SUCCESS -> successes++;
                    case CONFLICT -> conflicts++;
                    case INSUFFICIENT_FUNDS -> insufficientFunds++;
                }
            }

            assertEquals(threads, successes + conflicts + insufficientFunds);
            assertTrue(successes >= 1 && successes <= 5,
                    "balance 50.00 should allow between 1 and 5 transfers of 10.00");

            BigDecimal totalTransferred = amount.multiply(BigDecimal.valueOf(successes));
            BigDecimal expectedFromBalance = initialBalance.subtract(totalTransferred);
            Account reloadedFrom = reload(from.getId());
            Account reloadedTo = reload(to.getId());

            assertEquals(0, expectedFromBalance.compareTo(reloadedFrom.getBalance()));
            assertEquals(0, totalTransferred.compareTo(reloadedTo.getBalance()));
            assertTrue(reloadedFrom.getBalance().compareTo(BigDecimal.ZERO) >= 0,
                    "balance must never be negative");
            assertEquals(successes, transferRepository.count(),
                    "only committed transfers should be persisted");

            // Cada transferencia commitada gera exatamente um evento transfer-completed.
            for (int i = 0; i < successes; i++) {
                TransferCompletedEvent event = eventListener.poll(Duration.ofSeconds(15));
                assertNotNull(event, "every committed transfer should publish transfer-completed");
                assertEquals(from.getId(), event.fromAccountId());
                assertEquals(to.getId(), event.toAccountId());
                assertEquals(0, amount.compareTo(event.amount()));
            }
            assertNull(eventListener.poll(Duration.ofMillis(500)),
                    "failed transfers must not publish transfer-completed");
        } finally {
            executor.shutdownNow();
        }
    }

    private boolean attemptTransfer(Account from,
                                    Account to,
                                    BigDecimal amount,
                                    String idempotencyKey,
                                    CountDownLatch bothInTransaction) throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        try {
            transaction.executeWithoutResult(status -> {
                transferService.transfer(new CreateTransferRequest(
                        from.getId(), to.getId(), amount), idempotencyKey);
                // Segura as duas transacoes abertas depois de lerem version 0.
                // Quando ambas sairem daqui, as duas vao tentar commitar.
                bothInTransaction.countDown();
                awaitAll(bothInTransaction);
            });
            return true;
        } catch (OptimisticLockingFailureException ex) {
            return false;
        }
    }

    private Account createAccountWithBalance(String holderName, String ownerSubject, String initialBalance) {
        Account account = accountRepository.save(new Account(holderName, ownerSubject));
        BigDecimal balance = new BigDecimal(initialBalance);
        if (balance.compareTo(BigDecimal.ZERO) > 0) {
            account.credit(balance);
            account = accountRepository.saveAndFlush(account);
        }
        return account;
    }

    /**
     * Executa a acao com um JWT autenticado na thread atual.
     *
     * <p>O SecurityContextHolder e ThreadLocal: o teste roda na thread
     * principal, mas cada transferencia acontece em uma thread do executor,
     * entao cada thread precisa receber seu proprio contexto.
     */
    private static <T> T runAsSubject(String subject, Callable<T> action) throws Exception {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(subject)
                .build();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        SecurityContextHolder.setContext(context);
        try {
            return action.call();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Account reload(Long accountId) {
        return accountRepository.findById(accountId).orElseThrow();
    }

    private static void awaitAll(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timed out waiting for concurrent transactions");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while waiting for concurrent transactions", ex);
        }
    }

    @TestConfiguration
    static class KafkaTestConfig {

        @Bean
        TransferEventTestListener transferEventTestListener() {
            return new TransferEventTestListener();
        }
    }

    static class TransferEventTestListener {

        private final BlockingQueue<TransferCompletedEvent> events = new LinkedBlockingQueue<>();

        @KafkaListener(topics = TransferCompletedEvent.TOPIC, groupId = "transfer-concurrency-test")
        public void onTransferCompleted(TransferCompletedEvent event) {
            events.add(event);
        }

        TransferCompletedEvent poll(Duration timeout) throws InterruptedException {
            return events.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }

        void clear() {
            events.clear();
        }
    }

    private enum Outcome {
        SUCCESS,
        CONFLICT,
        INSUFFICIENT_FUNDS
    }
}
