package com.minibanco.account.service;

import com.minibanco.account.api.dto.AccountDirectoryEntry;
import com.minibanco.account.api.dto.AccountResponse;
import com.minibanco.account.api.dto.MovementResponse;
import com.minibanco.account.domain.Account;
import com.minibanco.account.domain.AccountMovement;
import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.exception.InsufficientFundsException;
import com.minibanco.account.repository.AccountMovementRepository;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.security.CurrentUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
    void shouldListOtherAccountsInDirectoryWithoutOwnAccount() {
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findByOwnerSubjectNotOrderByHolderNameAsc(OWNER))
                .thenReturn(List.of(new Account("Maria Silva", "user-2")));

        List<AccountDirectoryEntry> directory = accountService.directory();

        assertEquals(1, directory.size());
        assertEquals("Maria Silva", directory.getFirst().holderName());
    }

    @Test
    void shouldReturnRecentMovementsOnlyForOwnedAccount() {
        Account account = new Account("Paulo Gustavo", OWNER);
        org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
        AccountMovement movement = AccountMovement.deposit(1L, new BigDecimal("50.00"));
        org.springframework.test.util.ReflectionTestUtils.setField(movement, "id", 10L);
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(accountMovementRepository.findTop10ByAccountIdOrderByCreatedAtDescIdDesc(1L))
                .thenReturn(List.of(movement));

        List<MovementResponse> movements = accountService.movements(1L);

        assertEquals(1, movements.size());
        assertEquals(10L, movements.getFirst().id());
        assertEquals(0, new BigDecimal("50.00").compareTo(movements.getFirst().amount()));
        assertEquals(com.minibanco.account.domain.MovementType.DEPOSIT, movements.getFirst().type());
    }

    @Test
    void shouldRejectMovementsOfSomeoneElsesAccount() {
        Account account = new Account("Paulo Gustavo", "user-2");
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThrows(AccountForbiddenException.class, () -> accountService.movements(1L));
        verify(accountMovementRepository, never())
                .findTop10ByAccountIdOrderByCreatedAtDescIdDesc(any());
    }
}
