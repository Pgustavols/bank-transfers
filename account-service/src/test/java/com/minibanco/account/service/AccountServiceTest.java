package com.minibanco.account.service;

import com.minibanco.account.api.dto.AccountResponse;
import com.minibanco.account.api.dto.CreateAccountRequest;
import com.minibanco.account.domain.Account;
import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountNotFoundException;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    private static final String OWNER = "user-1";

    @Mock
    private AccountRepository accountRepository;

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
    void shouldCreateAccountWithZeroBalanceForTheAuthenticatedSubject() {
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.save(any(Account.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AccountResponse response = accountService.create(new CreateAccountRequest("Paulo Gustavo"));

        assertEquals("Paulo Gustavo", response.holderName());
        assertEquals(OWNER, response.ownerSubject());
        assertEquals(0, BigDecimal.ZERO.compareTo(response.balance()));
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
        when(currentUser.subject()).thenReturn(OWNER);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        // When
        AccountResponse response = accountService.deposit(1L, new BigDecimal("100.00"), "deposit-1");

        // Then
        assertEquals(0, new BigDecimal("100.00").compareTo(account.getBalance()));
        assertEquals(0, new BigDecimal("100.00").compareTo(response.balance()));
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
}
