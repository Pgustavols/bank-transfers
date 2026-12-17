package com.minibanco.account.service;

import com.minibanco.account.api.dto.CreateTransferRequest;
import com.minibanco.account.domain.Account;
import com.minibanco.account.exception.InsufficientFundsException;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.repository.TransferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.TestConstructor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mssqlserver.MSSQLServerContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Testes de concorrencia com SQL Server real (Testcontainers).
 *
 * <p>Os testes unitarios usam mocks e nao provam o lock otimista. Aqui cada
 * thread abre sua propria transacao contra o banco, e o {@code @Version} da
 * entidade e a constraint {@code balance >= 0} sao exercitados de verdade.
 */
@SpringBootTest(properties = "spring.datasource.password=testcontainers")
@Testcontainers
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class TransferConcurrencyIntegrationTest {

    // Mesma imagem do docker-compose.yml, para o teste rodar offline depois do primeiro pull.
    @Container
    @ServiceConnection
    static final MSSQLServerContainer SQL_SERVER =
            new MSSQLServerContainer(DockerImageName.parse("mcr.microsoft.com/mssql/server:2022-latest"));

    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;
    private final TransferService transferService;
    private final PlatformTransactionManager transactionManager;

    TransferConcurrencyIntegrationTest(
            AccountRepository accountRepository,
            TransferRepository transferRepository,
            TransferService transferService,
            PlatformTransactionManager transactionManager) {
        this.accountRepository = accountRepository;
        this.transferRepository = transferRepository;
        this.transferService = transferService;
        this.transactionManager = transactionManager;
    }

    @BeforeEach
    void cleanDatabase() {
        // transfer tem FK para account: apaga os filhos primeiro.
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void shouldCommitOnlyOneOfTwoConcurrentTransfersAndKeepBalancesConsistent() throws Exception {
        Account from = createAccountWithBalance("Origem", "100.00");
        Account to = createAccountWithBalance("Destino", "0.00");
        long fromVersionBefore = from.getVersion();
        long toVersionBefore = to.getVersion();

        CountDownLatch bothInTransaction = new CountDownLatch(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        Callable<Boolean> transferAttempt = () -> {
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            try {
                transaction.executeWithoutResult(status -> {
                    transferService.transfer(new CreateTransferRequest(
                            from.getId(), to.getId(), new BigDecimal("30.00")));
                    // Segura as duas transacoes abertas depois de lerem version 0.
                    // Quando ambas sairem daqui, as duas vao tentar commitar.
                    bothInTransaction.countDown();
                    awaitAll(bothInTransaction);
                });
                return true;
            } catch (OptimisticLockingFailureException ex) {
                return false;
            }
        };

        try {
            Future<Boolean> first = executor.submit(transferAttempt);
            Future<Boolean> second = executor.submit(transferAttempt);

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
    }

    @Test
    void shouldKeepInvariantsUnderManyConcurrentTransfers() throws Exception {
        int threads = 10;
        BigDecimal initialBalance = new BigDecimal("50.00");
        BigDecimal amount = new BigDecimal("10.00");
        Account from = createAccountWithBalance("Origem", initialBalance.toPlainString());
        Account to = createAccountWithBalance("Destino", "0.00");

        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Outcome>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    try {
                        transferService.transfer(new CreateTransferRequest(
                                from.getId(), to.getId(), amount));
                        return Outcome.SUCCESS;
                    } catch (OptimisticLockingFailureException ex) {
                        return Outcome.CONFLICT;
                    } catch (InsufficientFundsException ex) {
                        return Outcome.INSUFFICIENT_FUNDS;
                    }
                }));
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
        } finally {
            executor.shutdownNow();
        }
    }

    private Account createAccountWithBalance(String holderName, String initialBalance) {
        Account account = accountRepository.save(new Account(holderName));
        BigDecimal balance = new BigDecimal(initialBalance);
        if (balance.compareTo(BigDecimal.ZERO) > 0) {
            account.credit(balance);
            account = accountRepository.saveAndFlush(account);
        }
        return account;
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

    private enum Outcome {
        SUCCESS,
        CONFLICT,
        INSUFFICIENT_FUNDS
    }
}
