package com.minibanco.account.domain;

import com.minibanco.account.exception.AccountFrozenException;
import com.minibanco.account.exception.InsufficientFundsException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AccountTest {

    @Test
    void shouldStartWithZeroBalanceAndTwoDecimals() {
        Account account = new Account("Paulo Gustavo", "user-1");

        assertEquals(0, BigDecimal.ZERO.compareTo(account.getBalance()));
        assertEquals(2, account.getBalance().scale());
    }

    @Test
    void shouldIncreaseBalanceOnCredit() {
        Account account = new Account("Paulo Gustavo", "user-1");

        account.credit(new BigDecimal("100.00"));

        assertEquals(0, new BigDecimal("100.00").compareTo(account.getBalance()));
    }

    @Test
    void shouldDecreaseBalanceOnDebit() {
        Account account = new Account("Paulo Gustavo", "user-1");
        account.credit(new BigDecimal("100.00"));

        account.debit(new BigDecimal("30.00"));

        assertEquals(0, new BigDecimal("70.00").compareTo(account.getBalance()));
    }

    @Test
    void shouldAllowDebitOfEntireBalance() {
        Account account = new Account("Paulo Gustavo", "user-1");
        account.credit(new BigDecimal("50.00"));

        account.debit(new BigDecimal("50.00"));

        assertEquals(0, BigDecimal.ZERO.compareTo(account.getBalance()));
    }

    @Test
    void shouldRejectDebitAboveBalanceAndKeepBalanceUnchanged() {
        Account account = new Account("Paulo Gustavo", "user-1");
        account.credit(new BigDecimal("50.00"));

        InsufficientFundsException ex = assertThrows(InsufficientFundsException.class,
                () -> account.debit(new BigDecimal("50.01")));

        assertEquals(0, new BigDecimal("50.00").compareTo(account.getBalance()));
        assertEquals(0, new BigDecimal("50.00").compareTo(ex.getBalance()));
        assertEquals(0, new BigDecimal("50.01").compareTo(ex.getRequestedAmount()));
    }

    @Test
    void shouldRejectNonPositiveAmounts() {
        Account account = new Account("Paulo Gustavo", "user-1");
        account.credit(new BigDecimal("10.00"));

        assertThrows(IllegalArgumentException.class, () -> account.credit(BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> account.credit(new BigDecimal("-1.00")));
        assertThrows(IllegalArgumentException.class, () -> account.debit(BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> account.debit(new BigDecimal("-1.00")));
        assertEquals(0, new BigDecimal("10.00").compareTo(account.getBalance()));
    }

    @Test
    void shouldRecognizeOnlyTheStoredOwner() {
        Account account = new Account("Paulo Gustavo", "user-1");

        assertEquals(true, account.isOwnedBy("user-1"));
        assertEquals(false, account.isOwnedBy("user-2"));
    }

    @Test
    void shouldNormalizeTransferKeyByTrimmingAndLowercasing() {
        assertEquals("maria@example.com", Account.normalizeTransferKey("  Maria@Example.COM  "));
        assertEquals("maria_silva", Account.normalizeTransferKey("Maria_Silva"));
        assertNull(Account.normalizeTransferKey(null));
        assertNull(Account.normalizeTransferKey("   "));
    }

    @Test
    void shouldStoreNormalizedTransferKeyAndKeepExistingOnBackfill() {
        Account account = new Account("Paulo Gustavo", "user-1", " Paulo@Example.com ");

        assertEquals("paulo@example.com", account.getTransferKey());

        account.assignTransferKeyIfAbsent("outra@example.com");

        assertEquals("paulo@example.com", account.getTransferKey());
    }

    @Test
    void shouldAssignTransferKeyWhenAbsent() {
        Account account = new Account("Paulo Gustavo", "user-1");

        assertNull(account.getTransferKey());
        account.assignTransferKeyIfAbsent("Paulo@Example.com");

        assertEquals("paulo@example.com", account.getTransferKey());
    }

    @Test
    void shouldStartActiveAndFreezeBlocksDebitButKeepsBalance() {
        Account account = new Account("Paulo Gustavo", "user-1");
        account.credit(new BigDecimal("100.00"));

        assertEquals(AccountStatus.ACTIVE, account.getStatus());

        account.freeze();

        assertEquals(AccountStatus.FROZEN, account.getStatus());
        assertThrows(AccountFrozenException.class, () -> account.debit(new BigDecimal("10.00")));
        assertEquals(0, new BigDecimal("100.00").compareTo(account.getBalance()));
    }

    @Test
    void shouldStillAllowCreditWhileFrozenAndAllowDebitAfterActivate() {
        Account account = new Account("Paulo Gustavo", "user-1");
        account.freeze();

        account.credit(new BigDecimal("50.00"));
        assertEquals(0, new BigDecimal("50.00").compareTo(account.getBalance()));

        account.activate();
        account.debit(new BigDecimal("20.00"));

        assertEquals(AccountStatus.ACTIVE, account.getStatus());
        assertEquals(0, new BigDecimal("30.00").compareTo(account.getBalance()));
    }
}
