package com.minibanco.account.service;

import com.minibanco.account.api.dto.CreateTransferRequest;
import com.minibanco.account.api.dto.TransferResponse;
import com.minibanco.account.domain.Account;
import com.minibanco.account.domain.Transfer;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.exception.InsufficientFundsException;
import com.minibanco.account.exception.InvalidTransferException;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.repository.TransferRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransferRepository transferRepository;

    @InjectMocks
    private TransferService transferService;

    private static Account accountWithBalance(String holderName, String balance) {
        Account account = new Account(holderName);
        if (new BigDecimal(balance).signum() > 0) {
            account.credit(new BigDecimal(balance));
        }
        return account;
    }

    @Test
    void shouldTransferAmountBetweenAccounts() {
        // Given: origem com 100.00 e destino com 0.00
        Account from = accountWithBalance("From", "100.00");
        Account to = accountWithBalance("To", "0.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));
        when(accountRepository.findById(2L)).thenReturn(Optional.of(to));
        when(transferRepository.save(any(Transfer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // When
        TransferResponse response = transferService.transfer(
                new CreateTransferRequest(1L, 2L, new BigDecimal("30.00")));

        // Then: saldos atualizados e transferencia registrada
        assertEquals(0, new BigDecimal("70.00").compareTo(from.getBalance()));
        assertEquals(0, new BigDecimal("30.00").compareTo(to.getBalance()));
        assertEquals(0, new BigDecimal("30.00").compareTo(response.amount()));
        verify(transferRepository).save(any(Transfer.class));
    }

    @Test
    void shouldTransferEntireBalance() {
        Account from = accountWithBalance("From", "50.00");
        Account to = accountWithBalance("To", "0.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));
        when(accountRepository.findById(2L)).thenReturn(Optional.of(to));
        when(transferRepository.save(any(Transfer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        transferService.transfer(new CreateTransferRequest(1L, 2L, new BigDecimal("50.00")));

        assertEquals(0, BigDecimal.ZERO.compareTo(from.getBalance()));
        assertEquals(0, new BigDecimal("50.00").compareTo(to.getBalance()));
    }

    @Test
    void shouldRejectTransferWithInsufficientFunds() {
        // Given: origem com 50.00 e tentativa de transferir 100.00
        Account from = accountWithBalance("From", "50.00");
        Account to = accountWithBalance("To", "0.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));
        when(accountRepository.findById(2L)).thenReturn(Optional.of(to));

        // When / Then
        assertThrows(InsufficientFundsException.class, () -> transferService.transfer(
                new CreateTransferRequest(1L, 2L, new BigDecimal("100.00"))));

        // Nada deve ser gravado quando a regra falha
        verify(transferRepository, never()).save(any(Transfer.class));
    }

    @Test
    void shouldRejectTransferToSameAccount() {
        assertThrows(InvalidTransferException.class, () -> transferService.transfer(
                new CreateTransferRequest(1L, 1L, new BigDecimal("10.00"))));

        verifyNoInteractions(accountRepository, transferRepository);
    }

    @Test
    void shouldThrowWhenSourceAccountDoesNotExist() {
        when(accountRepository.findById(1L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> transferService.transfer(
                new CreateTransferRequest(1L, 2L, new BigDecimal("10.00"))));

        verify(transferRepository, never()).save(any(Transfer.class));
    }

    @Test
    void shouldThrowWhenTargetAccountDoesNotExist() {
        Account from = accountWithBalance("From", "100.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));
        when(accountRepository.findById(2L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> transferService.transfer(
                new CreateTransferRequest(1L, 2L, new BigDecimal("10.00"))));

        verify(transferRepository, never()).save(any(Transfer.class));
        // Origem nao pode ser debitada quando o destino nao existe
        assertEquals(0, new BigDecimal("100.00").compareTo(from.getBalance()));
    }
}
