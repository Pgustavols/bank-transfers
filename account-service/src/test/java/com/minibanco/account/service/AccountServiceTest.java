package com.minibanco.account.service;

import com.minibanco.account.api.dto.AccountLookupResponse;
import com.minibanco.account.api.dto.AccountResponse;
import com.minibanco.account.api.dto.MovementPageResponse;
import com.minibanco.account.cache.AccountCache;
import com.minibanco.account.domain.Account;
import com.minibanco.account.domain.AccountMovement;
import com.minibanco.account.domain.AccountStatus;
import com.minibanco.account.domain.MovementType;
import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountFrozenException;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.exception.InsufficientFundsException;
import com.minibanco.account.exception.InvalidMovementQueryException;
import com.minibanco.account.exception.InvalidTransferException;
import com.minibanco.account.exception.InvalidTransferKeyException;
import com.minibanco.account.exception.OperationLimitExceededException;
import com.minibanco.account.exception.RecipientNotFoundException;
import com.minibanco.account.repository.AccountMovementRepository;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.security.CurrentUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    private static final String OWNER = "user-1";

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AccountMovementRepository accountMovementRepository;

    @Mock
    private CurrentUser currentUser;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private AccountCache accountCache;

    @Mock
    private LedgerService ledgerService;

    @Mock
    private CashLimits cashLimits;

    @InjectMocks
    private AccountService accountService;

    @SuppressWarnings("unchecked")
    private void runIdempotentOperation() {
        when(idempotencyService.execute(anyString(), anyString(), eq(AccountResponse.class), any()))
                .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(3)).get());
    }

    @Test
    void shouldOpenAccountWithZeroBalanceForTheAuthenticatedSubject() {
        when(currentUser.subject()).thenReturn(OWNER);
        when(currentUser.displayName()).thenReturn("Paulo Gustavo");
        when(accountRepository.findFirstByOwnerSubjectOrderByIdAsc(OWNER)).thenReturn(Optional.empty());
        when(accountRepository.save(any(Account.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AccountResponse response = accountService.openForCurrentUser();

        assertEquals("Paulo Gustavo", response.holderName());
        assertEquals(OWNER, response.ownerSubject());
        assertEquals(0, BigDecimal.ZERO.compareTo(response.balance()));
    }

    @Test
    void shouldReturnExistingAccountInsteadOfOpeningAnother() {
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findFirstByOwnerSubjectOrderByIdAsc(OWNER))
                .thenReturn(Optional.of(new Account("Paulo Gustavo", OWNER)));

        AccountResponse response = accountService.openForCurrentUser();

        assertEquals(OWNER, response.ownerSubject());
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    void shouldOpenAccountWithTransferKeyFromToken() {
        when(currentUser.subject()).thenReturn(OWNER);
        when(currentUser.displayName()).thenReturn("Paulo Gustavo");
        when(currentUser.transferKey()).thenReturn(Optional.of("paulo@example.com"));
        when(accountRepository.findFirstByOwnerSubjectOrderByIdAsc(OWNER)).thenReturn(Optional.empty());
        when(accountRepository.save(any(Account.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        accountService.openForCurrentUser();

        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).save(saved.capture());
        assertEquals("paulo@example.com", saved.getValue().getTransferKey());
    }

    @Test
    void shouldBackfillTransferKeyOnExistingAccountWhenMissing() {
        Account existing = new Account("Paulo Gustavo", OWNER);
        when(currentUser.subject()).thenReturn(OWNER);
        when(currentUser.transferKey()).thenReturn(Optional.of("paulo@example.com"));
        when(accountRepository.findFirstByOwnerSubjectOrderByIdAsc(OWNER))
                .thenReturn(Optional.of(existing));

        accountService.openForCurrentUser();

        assertEquals("paulo@example.com", existing.getTransferKey());
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    void shouldThrowWhenAccountDoesNotExist() {
        when(accountRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> accountService.findById(99L));
    }

    @Test
    void shouldIncreaseBalanceOnDeposit() {
        // Given
        runIdempotentOperation();
        Account account = new Account("Paulo Gustavo", OWNER);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        // When
        AccountResponse response = accountService.deposit(1L, new BigDecimal("100.00"), "deposit-1");

        // Then
        assertEquals(0, new BigDecimal("100.00").compareTo(account.getBalance()));
        assertEquals(0, new BigDecimal("100.00").compareTo(response.balance()));
        verify(accountMovementRepository).save(any(AccountMovement.class));
        verify(accountCache).evict(1L);
    }

    @Test
    void shouldRejectDepositByPerOperationLimitBeforeQueryingDailyTotal() {
        runIdempotentOperation();
        Account account = new Account("Paulo Gustavo", OWNER);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        doThrow(new OperationLimitExceededException("DEPOSIT", "per_operation",
                new BigDecimal("50000.00"), new BigDecimal("50000.01")))
                .when(cashLimits).checkDepositPerOperation(new BigDecimal("50000.01"));

        assertThrows(OperationLimitExceededException.class,
                () -> accountService.deposit(1L, new BigDecimal("50000.01"), "deposit-limit"));

        assertEquals(0, BigDecimal.ZERO.compareTo(account.getBalance()));
        verify(accountMovementRepository, never()).sumAmountByAccountAndTypeBetween(any(), any(), any(), any());
        verify(accountMovementRepository, never()).save(any(AccountMovement.class));
        verify(accountCache, never()).evict(1L);
    }

    @Test
    void shouldRejectDepositByDailyLimitBeforeCrediting() {
        runIdempotentOperation();
        Account account = new Account("Paulo Gustavo", OWNER);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
        Instant dayStart = Instant.parse("2026-12-28T03:00:00Z");
        Instant dayEnd = Instant.parse("2026-12-29T03:00:00Z");
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(cashLimits.dayStart()).thenReturn(dayStart);
        when(cashLimits.dayEnd()).thenReturn(dayEnd);
        when(accountMovementRepository.sumAmountByAccountAndTypeBetween(
                1L, MovementType.DEPOSIT, dayStart, dayEnd))
                .thenReturn(new BigDecimal("98000.00"));
        doThrow(new OperationLimitExceededException("DEPOSIT", "daily",
                new BigDecimal("100000.00"), new BigDecimal("101000.00")))
                .when(cashLimits).checkDepositDaily(
                        new BigDecimal("98000.00"), new BigDecimal("3000.00"));

        assertThrows(OperationLimitExceededException.class,
                () -> accountService.deposit(1L, new BigDecimal("3000.00"), "deposit-daily-limit"));

        assertEquals(0, BigDecimal.ZERO.compareTo(account.getBalance()));
        verify(cashLimits).checkDepositPerOperation(new BigDecimal("3000.00"));
        verify(cashLimits).checkDepositDaily(
                new BigDecimal("98000.00"), new BigDecimal("3000.00"));
        verify(accountMovementRepository, never()).save(any(AccountMovement.class));
        verify(accountCache, never()).evict(1L);
    }

    @Test
    void shouldRejectWithdrawByPerOperationLimitBeforeQueryingDailyTotal() {
        runIdempotentOperation();
        Account account = new Account("Paulo Gustavo", OWNER);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
        account.credit(new BigDecimal("10000.00"));
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        doThrow(new OperationLimitExceededException("WITHDRAWAL", "per_operation",
                new BigDecimal("5000.00"), new BigDecimal("5000.01")))
                .when(cashLimits).checkWithdrawalPerOperation(new BigDecimal("5000.01"));

        assertThrows(OperationLimitExceededException.class,
                () -> accountService.withdraw(1L, new BigDecimal("5000.01"), "withdraw-limit"));

        assertEquals(0, new BigDecimal("10000.00").compareTo(account.getBalance()));
        verify(accountMovementRepository, never()).sumAmountByAccountAndTypeBetween(any(), any(), any(), any());
        verify(cashLimits, never()).checkWithdrawalDaily(any(), any());
        verify(accountMovementRepository, never()).save(any(AccountMovement.class));
        verify(accountCache, never()).evict(1L);
    }

    @Test
    void shouldRejectWithdrawByDailyLimitBeforeDebiting() {
        runIdempotentOperation();
        Account account = new Account("Paulo Gustavo", OWNER);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
        account.credit(new BigDecimal("10000.00"));
        Instant dayStart = Instant.parse("2026-12-28T03:00:00Z");
        Instant dayEnd = Instant.parse("2026-12-29T03:00:00Z");
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(cashLimits.dayStart()).thenReturn(dayStart);
        when(cashLimits.dayEnd()).thenReturn(dayEnd);
        when(accountMovementRepository.sumAmountByAccountAndTypeBetween(
                1L, MovementType.WITHDRAWAL, dayStart, dayEnd))
                .thenReturn(new BigDecimal("9000.00"));
        doThrow(new OperationLimitExceededException("WITHDRAWAL", "daily",
                new BigDecimal("10000.00"), new BigDecimal("11000.00")))
                .when(cashLimits).checkWithdrawalDaily(
                        new BigDecimal("9000.00"), new BigDecimal("2000.00"));

        assertThrows(OperationLimitExceededException.class,
                () -> accountService.withdraw(1L, new BigDecimal("2000.00"), "withdraw-daily-limit"));

        assertEquals(0, new BigDecimal("10000.00").compareTo(account.getBalance()));
        verify(cashLimits).checkWithdrawalDaily(
                new BigDecimal("9000.00"), new BigDecimal("2000.00"));
        verify(accountMovementRepository, never()).save(any(AccountMovement.class));
        verify(accountCache, never()).evict(1L);
    }

    @Test
    void shouldThrowWhenDepositingIntoUnknownAccount() {
        runIdempotentOperation();
        when(accountRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class,
                () -> accountService.deposit(99L, new BigDecimal("10.00"), "deposit-2"));
    }

    @Test
    void shouldRejectDepositIntoSomeoneElsesAccount() {
        runIdempotentOperation();
        Account account = new Account("Paulo Gustavo", "user-2");
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThrows(AccountForbiddenException.class,
                () -> accountService.deposit(1L, new BigDecimal("10.00"), "deposit-3"));
        assertEquals(0, BigDecimal.ZERO.compareTo(account.getBalance()));
    }

    @Test
    void shouldListOnlyAccountsOfTheAuthenticatedSubject() {
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findByOwnerSubject(OWNER))
                .thenReturn(List.of(new Account("Paulo Gustavo", OWNER)));

        List<AccountResponse> accounts = accountService.findAll();

        assertEquals(1, accounts.size());
        assertEquals(OWNER, accounts.getFirst().ownerSubject());
        verify(accountRepository).findByOwnerSubject(OWNER);
    }

    @Test
    void shouldDecreaseBalanceOnWithdraw() {
        runIdempotentOperation();
        Account account = new Account("Paulo Gustavo", OWNER);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
        account.credit(new BigDecimal("100.00"));
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        AccountResponse response = accountService.withdraw(1L, new BigDecimal("30.00"), "withdraw-1");

        assertEquals(0, new BigDecimal("70.00").compareTo(account.getBalance()));
        assertEquals(0, new BigDecimal("70.00").compareTo(response.balance()));
        verify(accountMovementRepository).save(any(AccountMovement.class));
        verify(accountCache).evict(1L);
    }

    @Test
    void shouldRejectWithdrawAboveBalance() {
        runIdempotentOperation();
        Account account = new Account("Paulo Gustavo", OWNER);
        account.credit(new BigDecimal("20.00"));
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThrows(InsufficientFundsException.class,
                () -> accountService.withdraw(1L, new BigDecimal("50.00"), "withdraw-2"));
        assertEquals(0, new BigDecimal("20.00").compareTo(account.getBalance()));
    }

    @Test
    void shouldLookupRecipientByNormalizedTransferKey() {
        Account target = new Account("Maria Silva", "user-2", "maria@example.com");
        org.springframework.test.util.ReflectionTestUtils.setField(target, "id", 2L);
        when(accountRepository.findByTransferKey("maria@example.com"))
                .thenReturn(Optional.of(target));
        when(currentUser.subject()).thenReturn(OWNER);

        AccountLookupResponse response = accountService.lookupByKey("  MARIA@Example.COM  ");

        assertEquals(2L, response.id());
        assertEquals("Maria Silva", response.holderName());
        verify(accountRepository).findByTransferKey("maria@example.com");
    }

    @Test
    void shouldThrowNotFoundWhenLookupKeyDoesNotMatchAnyAccount() {
        when(accountRepository.findByTransferKey("missing@example.com"))
                .thenReturn(Optional.empty());

        assertThrows(RecipientNotFoundException.class,
                () -> accountService.lookupByKey("missing@example.com"));
    }

    @Test
    void shouldRejectLookupOfOwnAccount() {
        Account own = new Account("Paulo Gustavo", OWNER, "paulo@example.com");
        when(accountRepository.findByTransferKey("paulo@example.com"))
                .thenReturn(Optional.of(own));
        when(currentUser.subject()).thenReturn(OWNER);

        assertThrows(InvalidTransferException.class,
                () -> accountService.lookupByKey("paulo@example.com"));
    }

    @Test
    void shouldRejectBlankLookupKey() {
        assertThrows(InvalidTransferKeyException.class,
                () -> accountService.lookupByKey("   "));
        verifyNoInteractions(accountRepository);
    }

    @Test
    void shouldReturnRecentMovementsPageOnlyForOwnedAccount() {
        Account account = new Account("Paulo Gustavo", OWNER);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
        AccountMovement movement = AccountMovement.deposit(1L, new BigDecimal("50.00"));
        org.springframework.test.util.ReflectionTestUtils.setField(movement, "id", 10L);
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(accountMovementRepository.findAll(any(Specification.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(movement), PageRequest.of(0, 10), 1));

        MovementPageResponse page = accountService.movements(1L, null, null, null, 0, 10);

        assertEquals(1, page.content().size());
        assertEquals(10L, page.content().getFirst().id());
        assertEquals(0, new BigDecimal("50.00").compareTo(page.content().getFirst().amount()));
        assertEquals(com.minibanco.account.domain.MovementType.DEPOSIT, page.content().getFirst().type());
        assertEquals(1, page.totalElements());
        assertEquals(0, page.page());
    }

    @Test
    void shouldRejectInvalidMovementPagination() {
        assertThrows(InvalidMovementQueryException.class,
                () -> accountService.movements(1L, null, null, null, -1, 10));
        assertThrows(InvalidMovementQueryException.class,
                () -> accountService.movements(1L, null, null, null, 0, 0));
        assertThrows(InvalidMovementQueryException.class,
                () -> accountService.movements(1L, null, null, null, 0, 101));
        assertThrows(InvalidMovementQueryException.class,
                () -> accountService.movements(1L, null,
                        Instant.parse("2026-12-20T00:00:00Z"),
                        Instant.parse("2026-12-19T00:00:00Z"), 0, 10));
        verifyNoInteractions(accountMovementRepository);
    }

    @Test
    void shouldRejectMovementsOfSomeoneElsesAccount() {
        Account account = new Account("Paulo Gustavo", "user-2");
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThrows(AccountForbiddenException.class,
                () -> accountService.movements(1L, null, null, null, 0, 10));
        verify(accountMovementRepository, never())
                .findAll(any(Specification.class), any(PageRequest.class));
    }

    @Test
    void shouldReturnCachedAccountWhenOpeningForOwnerWithoutQueryingDatabase() {
        AccountResponse cached = new AccountResponse(1L, "Paulo Gustavo", OWNER,
                new BigDecimal("50.00"), AccountStatus.ACTIVE, Instant.parse("2026-01-01T00:00:00Z"));
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountCache.findByOwner(OWNER)).thenReturn(Optional.of(cached));

        AccountResponse response = accountService.openForCurrentUser();

        assertSame(cached, response);
        verifyNoInteractions(accountRepository);
    }

    @Test
    void shouldReturnCachedAccountFromFindByIdWhenOwnerMatches() {
        AccountResponse cached = new AccountResponse(1L, "Paulo Gustavo", OWNER,
                new BigDecimal("50.00"), AccountStatus.ACTIVE, Instant.parse("2026-01-01T00:00:00Z"));
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountCache.findById(1L)).thenReturn(Optional.of(cached));

        AccountResponse response = accountService.findById(1L);

        assertSame(cached, response);
        verifyNoInteractions(accountRepository);
    }

    @Test
    void shouldRejectCachedAccountOfSomeoneElse() {
        AccountResponse cached = new AccountResponse(1L, "Maria Silva", "user-2",
                new BigDecimal("50.00"), AccountStatus.ACTIVE, Instant.parse("2026-01-01T00:00:00Z"));
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountCache.findById(1L)).thenReturn(Optional.of(cached));

        assertThrows(AccountForbiddenException.class, () -> accountService.findById(1L));
        verifyNoInteractions(accountRepository);
    }

    @Test
    void shouldFreezeAndActivateOwnAccountAndEvictCache() {
        Account account = new Account("Paulo Gustavo", OWNER);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        AccountResponse frozen = accountService.freeze(1L);

        assertEquals(AccountStatus.FROZEN, frozen.status());
        assertEquals(AccountStatus.FROZEN, account.getStatus());
        verify(accountCache).evict(1L);

        AccountResponse active = accountService.activate(1L);

        assertEquals(AccountStatus.ACTIVE, active.status());
        assertEquals(AccountStatus.ACTIVE, account.getStatus());
    }

    @Test
    void shouldRejectFreezeOfSomeoneElsesAccount() {
        Account account = new Account("Maria Silva", "user-2");
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThrows(AccountForbiddenException.class, () -> accountService.freeze(1L));
        assertEquals(AccountStatus.ACTIVE, account.getStatus());
        verifyNoInteractions(accountCache);
    }

    @Test
    void shouldRejectWithdrawWhenAccountIsFrozen() {
        runIdempotentOperation();
        Account account = new Account("Paulo Gustavo", OWNER);
        account.credit(new BigDecimal("100.00"));
        account.freeze();
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThrows(AccountFrozenException.class,
                () -> accountService.withdraw(1L, new BigDecimal("10.00"), "withdraw-frozen"));
        assertEquals(0, new BigDecimal("100.00").compareTo(account.getBalance()));
        // Conta congelada tem precedencia sobre limites e saldo.
        verify(cashLimits, never()).checkWithdrawalPerOperation(any());
        verify(cashLimits, never()).checkWithdrawalDaily(any(), any());
        verify(accountMovementRepository, never()).save(any(AccountMovement.class));
    }

    @Test
    void shouldCacheAccountLoadedFromDatabase() {
        Account account = new Account("Paulo Gustavo", OWNER);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
        account.credit(new BigDecimal("20.00"));
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountCache.findById(1L)).thenReturn(Optional.empty());
        when(accountCache.readStamp()).thenReturn(7L);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        AccountResponse response = accountService.findById(1L);

        assertEquals(0, new BigDecimal("20.00").compareTo(response.balance()));
        verify(accountCache).putIfFresh(response, 7L);
    }
}
