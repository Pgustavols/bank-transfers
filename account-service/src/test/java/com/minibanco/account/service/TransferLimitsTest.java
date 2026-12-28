package com.minibanco.account.service;

import com.minibanco.account.exception.TransferLimitExceededException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransferLimitsTest {

    private static TransferLimits limits() {
        return new TransferLimits(
                new BigDecimal("5000.00"),
                new BigDecimal("10000.00"),
                "America/Sao_Paulo");
    }

    @Test
    void shouldAcceptAmountAtPerTransferLimitAndRejectAboveIt() {
        TransferLimits limits = limits();

        assertDoesNotThrow(() -> limits.checkPerTransfer(new BigDecimal("5000.00")));
        TransferLimitExceededException ex = assertThrows(TransferLimitExceededException.class,
                () -> limits.checkPerTransfer(new BigDecimal("5000.01")));

        assertEquals("per_transfer", ex.getScope());
        assertEquals(0, new BigDecimal("5000.00").compareTo(ex.getLimit()));
    }

    @Test
    void shouldAcceptWhenDailyTotalReachesLimitAndRejectWhenExceeded() {
        TransferLimits limits = limits();

        assertDoesNotThrow(() -> limits.checkDaily(new BigDecimal("9500.00"), new BigDecimal("500.00")));
        TransferLimitExceededException ex = assertThrows(TransferLimitExceededException.class,
                () -> limits.checkDaily(new BigDecimal("9800.00"), new BigDecimal("300.00")));

        assertEquals("daily", ex.getScope());
        assertEquals(0, new BigDecimal("10000.00").compareTo(ex.getLimit()));
        assertEquals(0, new BigDecimal("10100.00").compareTo(ex.getAttemptedAmount()));
    }

    @Test
    void shouldTreatNoOutgoingTransfersTodayAsZero() {
        assertDoesNotThrow(() -> limits().checkDaily(null, new BigDecimal("5000.00")));
    }

    @Test
    void shouldUseConfiguredZoneForDailyWindow() {
        TransferLimits limits = limits();

        Instant start = limits.dayStart();
        Instant end = limits.dayEnd();

        assertTrue(start.isBefore(end));
        // America/Sao_Paulo fica em UTC-3 o ano todo desde 2019.
        long hours = java.time.Duration.between(start, end).toHours();
        assertEquals(24, hours);
        assertEquals(-3, start.atZone(java.time.ZoneId.of("America/Sao_Paulo"))
                .getOffset().getTotalSeconds() / 3600);
    }
}
