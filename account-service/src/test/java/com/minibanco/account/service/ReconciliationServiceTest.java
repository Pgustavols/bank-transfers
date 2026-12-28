package com.minibanco.account.service;

import com.minibanco.account.api.dto.ReconciliationResponse;
import com.minibanco.account.domain.Account;
import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.repository.LedgerEntryRepository;
import com.minibanco.account.security.CurrentUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReconciliationServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @Mock
    private CurrentUser currentUser;

    private static Account accountWithBalance(Long id, String owner, String balance) {
        Account account = new Account("Paulo Gustavo", owner);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", id);
        if (new BigDecimal(balance).signum() > 0) {
            account.credit(new BigDecimal(balance));
        }
        return account;
    }

    @Test
    void shouldReportConsistentWhenBalanceMatchesLedgerSum() {
        Account account = accountWithBalance(1L, "user-1", "70.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(currentUser.subject()).thenReturn("user-1");
        when(ledgerEntryRepository.sumAmountByAccountId(1L)).thenReturn(new BigDecimal("70.00"));
        when(ledgerEntryRepository.countByAccountId(1L)).thenReturn(4L);

        ReconciliationResponse response = new ReconciliationService(
                accountRepository, ledgerEntryRepository, currentUser).reconcileAccount(1L);

        assertEquals(1L, response.accountId());
        assertTrue(response.consistent());
        assertEquals(new BigDecimal("70.00"), response.accountBalance());
        assertEquals(new BigDecimal("70.00"), response.ledgerBalance());
        assertEquals(4L, response.entryCount());
    }

    @Test
    void shouldReportDivergenceWhenBalanceDoesNotMatchLedger() {
        Account account = accountWithBalance(1L, "user-1", "70.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(currentUser.subject()).thenReturn("user-1");
        when(ledgerEntryRepository.sumAmountByAccountId(1L)).thenReturn(new BigDecimal("50.00"));

        ReconciliationResponse response = new ReconciliationService(
                accountRepository, ledgerEntryRepository, currentUser).reconcileAccount(1L);

        assertFalse(response.consistent());
        assertEquals(new BigDecimal("70.00"), response.accountBalance());
        assertEquals(new BigDecimal("50.00"), response.ledgerBalance());
    }

    @Test
    void shouldTreatAccountWithoutLedgerEntriesAsZeroBalance() {
        Account account = accountWithBalance(1L, "user-1", "0.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(currentUser.subject()).thenReturn("user-1");
        when(ledgerEntryRepository.sumAmountByAccountId(1L)).thenReturn(null);

        ReconciliationResponse response = new ReconciliationService(
                accountRepository, ledgerEntryRepository, currentUser).reconcileAccount(1L);

        assertTrue(response.consistent());
        assertEquals(new BigDecimal("0.00"), response.ledgerBalance());
    }

    @Test
    void shouldForbidReconcilingAnotherUsersAccount() {
        Account account = accountWithBalance(1L, "user-1", "10.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(currentUser.subject()).thenReturn("user-2");

        assertThrows(AccountForbiddenException.class, () -> new ReconciliationService(
                accountRepository, ledgerEntryRepository, currentUser).reconcileAccount(1L));
    }
}
