package com.minibanco.account.service;

import com.minibanco.account.domain.LedgerEntry;
import com.minibanco.account.domain.LedgerOperation;
import com.minibanco.account.repository.LedgerEntryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @AfterEach
    void clearMdc() {
        com.minibanco.account.logging.CorrelationId.clear();
    }

    private List<LedgerEntry> capturedEntries(int expectedSaves) {
        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryRepository, times(expectedSaves)).save(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void depositShouldRecordBalancedEntriesCreditingAccount() {
        LedgerService ledgerService = new LedgerService(ledgerEntryRepository);
        Instant now = Instant.parse("2026-12-27T18:00:00Z");

        String ref = ledgerService.recordDeposit(7L, new BigDecimal("150.00"), now);

        List<LedgerEntry> entries = capturedEntries(2);
        assertEquals(entries.get(0).getTransactionRef(), ref);
        assertEquals(ref, entries.get(1).getTransactionRef());
        assertEquals(0, entries.get(0).getAmount().add(entries.get(1).getAmount()).signum());
        assertEquals(7L, entries.get(0).getAccountId());
        assertNull(entries.get(1).getAccountId());
        assertEquals(new BigDecimal("150.00"), entries.get(0).getAmount());
        assertEquals(new BigDecimal("-150.00"), entries.get(1).getAmount());
        assertEquals(LedgerOperation.DEPOSIT, entries.get(0).getOperationType());
        assertEquals(entries.get(0).getCorrelationId(), entries.get(1).getCorrelationId());
    }

    @Test
    void withdrawalShouldRecordBalancedEntriesDebitingAccount() {
        LedgerService ledgerService = new LedgerService(ledgerEntryRepository);

        ledgerService.recordWithdrawal(7L, new BigDecimal("40.00"), Instant.now());

        List<LedgerEntry> entries = capturedEntries(2);
        assertEquals(new BigDecimal("-40.00"), entries.get(0).getAmount());
        assertEquals(new BigDecimal("40.00"), entries.get(1).getAmount());
        assertEquals(7L, entries.get(0).getAccountId());
        assertNull(entries.get(1).getAccountId());
        assertEquals(0, entries.get(0).getAmount().add(entries.get(1).getAmount()).signum());
    }

    @Test
    void transferShouldRecordDebitOnOriginAndCreditOnDestination() {
        LedgerService ledgerService = new LedgerService(ledgerEntryRepository);

        String ref = ledgerService.recordTransfer(1L, 2L, new BigDecimal("1000.00"), Instant.now());

        List<LedgerEntry> entries = capturedEntries(2);
        assertEquals(ref, entries.get(0).getTransactionRef());
        assertEquals(ref, entries.get(1).getTransactionRef());
        assertEquals(1L, entries.get(0).getAccountId());
        assertEquals(new BigDecimal("-1000.00"), entries.get(0).getAmount());
        assertEquals(2L, entries.get(1).getAccountId());
        assertEquals(new BigDecimal("1000.00"), entries.get(1).getAmount());
        assertEquals(LedgerOperation.TRANSFER, entries.get(0).getOperationType());
        assertEquals(0, entries.get(0).getAmount().add(entries.get(1).getAmount()).signum());
    }
}
