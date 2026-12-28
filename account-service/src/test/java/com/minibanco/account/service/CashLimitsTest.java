package com.minibanco.account.service;

import com.minibanco.account.exception.OperationLimitExceededException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CashLimitsTest {

    private static CashLimits limits() {
        return new CashLimits(
                new BigDecimal("50000.00"),
                new BigDecimal("100000.00"),
                new BigDecimal("5000.00"),
                new BigDecimal("10000.00"),
                "America/Sao_Paulo");
    }

    @Test
    void shouldAcceptDepositAtPerOperationLimitAndRejectAboveIt() {
        CashLimits limits = limits();

        assertDoesNotThrow(() -> limits.checkDepositPerOperation(new BigDecimal("50000.00")));
        OperationLimitExceededException ex = assertThrows(OperationLimitExceededException.class,
                () -> limits.checkDepositPerOperation(new BigDecimal("50000.01")));

        assertEquals("DEPOSIT", ex.getOperation());
        assertEquals("per_operation", ex.getScope());
        assertEquals("Deposit limit exceeded", ex.getTitle());
        assertEquals(0, new BigDecimal("50000.00").compareTo(ex.getLimit()));
        assertEquals(0, new BigDecimal("50000.01").compareTo(ex.getAttemptedAmount()));
        assertEquals("Deposit amount exceeds the per-operation limit of 50000.00", ex.getMessage());
    }

    @Test
    void shouldAcceptWithdrawalAtPerOperationLimitAndRejectAboveIt() {
        CashLimits limits = limits();

        assertDoesNotThrow(() -> limits.checkWithdrawalPerOperation(new BigDecimal("5000.00")));
        OperationLimitExceededException ex = assertThrows(OperationLimitExceededException.class,
                () -> limits.checkWithdrawalPerOperation(new BigDecimal("5000.01")));

        assertEquals("WITHDRAWAL", ex.getOperation());
        assertEquals("per_operation", ex.getScope());
        assertEquals("Withdrawal limit exceeded", ex.getTitle());
        assertEquals(0, new BigDecimal("5000.00").compareTo(ex.getLimit()));
    }

    @Test
    void shouldAcceptWhenDailyDepositTotalReachesLimitAndRejectWhenExceeded() {
        CashLimits limits = limits();

        assertDoesNotThrow(() -> limits.checkDepositDaily(new BigDecimal("95000.00"), new BigDecimal("5000.00")));
        OperationLimitExceededException ex = assertThrows(OperationLimitExceededException.class,
                () -> limits.checkDepositDaily(new BigDecimal("98000.00"), new BigDecimal("3000.00")));

        assertEquals("DEPOSIT", ex.getOperation());
        assertEquals("daily", ex.getScope());
        assertEquals("Deposit limit exceeded", ex.getTitle());
        assertEquals(0, new BigDecimal("100000.00").compareTo(ex.getLimit()));
        assertEquals(0, new BigDecimal("101000.00").compareTo(ex.getAttemptedAmount()));
        assertEquals("Deposit daily limit of 100000.00 would be exceeded", ex.getMessage());
    }

    @Test
    void shouldAcceptWhenDailyWithdrawalTotalReachesLimitAndRejectWhenExceeded() {
        CashLimits limits = limits();

        assertDoesNotThrow(() -> limits.checkWithdrawalDaily(new BigDecimal("9000.00"), new BigDecimal("1000.00")));
        OperationLimitExceededException ex = assertThrows(OperationLimitExceededException.class,
                () -> limits.checkWithdrawalDaily(new BigDecimal("9800.00"), new BigDecimal("300.00")));

        assertEquals("WITHDRAWAL", ex.getOperation());
        assertEquals("daily", ex.getScope());
        assertEquals("Withdrawal limit exceeded", ex.getTitle());
        assertEquals(0, new BigDecimal("10000.00").compareTo(ex.getLimit()));
        assertEquals(0, new BigDecimal("10100.00").compareTo(ex.getAttemptedAmount()));
        assertEquals("Withdrawal daily limit of 10000.00 would be exceeded", ex.getMessage());
    }

    @Test
    void shouldTreatNoDepositsOrWithdrawalsTodayAsZero() {
        CashLimits limits = limits();

        assertDoesNotThrow(() -> limits.checkDepositDaily(null, new BigDecimal("50000.00")));
        assertDoesNotThrow(() -> limits.checkWithdrawalDaily(null, new BigDecimal("5000.00")));
    }

    @Test
    void shouldUseConfiguredZoneForDailyWindow() {
        CashLimits limits = limits();

        Instant start = limits.dayStart();
        Instant end = limits.dayEnd();

        assertTrue(start.isBefore(end));
        // America/Sao_Paulo fica em UTC-3 o ano todo desde 2019.
        long hours = Duration.between(start, end).toHours();
        assertEquals(24, hours);
        assertEquals(-3, start.atZone(ZoneId.of("America/Sao_Paulo"))
                .getOffset().getTotalSeconds() / 3600);
    }
}
