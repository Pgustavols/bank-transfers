package com.minibanco.account.service;

import com.minibanco.account.api.dto.CreateTransferRequest;
import com.minibanco.account.api.dto.TransferResponse;
import com.minibanco.account.cache.AccountCache;
import com.minibanco.account.domain.Account;
import com.minibanco.account.domain.AccountMovement;
import com.minibanco.account.domain.OutboxEvent;
import com.minibanco.account.domain.Transfer;
import com.minibanco.account.event.TransferCompletedEvent;
import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountFrozenException;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.exception.InsufficientFundsException;
import com.minibanco.account.exception.InvalidTransferException;
import com.minibanco.account.exception.TransferLimitExceededException;
import com.minibanco.account.repository.AccountMovementRepository;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.repository.OutboxEventRepository;
import com.minibanco.account.repository.TransferRepository;
import com.minibanco.account.security.CurrentUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
class TransferServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AccountMovementRepository accountMovementRepository;

    @Mock
    private TransferRepository transferRepository;

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private JsonMapper jsonMapper;

    @Mock
    private CurrentUser currentUser;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private AccountCache accountCache;

    @Mock
    private TransferLimits transferLimits;

    @Mock
    private LedgerService ledgerService;

    @InjectMocks
    private TransferService transferService;

    private static final String OWNER = "user-1";

    private void asOwner() {
        when(currentUser.subject()).thenReturn(OWNER);
    }

    @SuppressWarnings("unchecked")
    private void runIdempotentOperation() {
        when(idempotencyService.execute(anyString(), anyString(), eq(TransferResponse.class), any()))
                .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(3)).get());
    }

    private static Account accountWithBalance(String holderName, String balance) {
        return accountWithBalance(holderName, OWNER, balance);
    }

    private static Account accountWithBalance(String holderName, String owner, String balance) {
        Account account = new Account(holderName, owner);
        if (new BigDecimal(balance).signum() > 0) {
            account.credit(new BigDecimal(balance));
        }
        return account;
    }

    @Test
    void shouldTransferAmountBetweenAccounts() {
        // Given: origem do usuario autenticado; destino pode ser de outra pessoa.
        asOwner();
        runIdempotentOperation();
        Account from = accountWithBalance("From", "100.00");
        Account to = accountWithBalance("To", "other-user", "0.00");
        ReflectionTestUtils.setField(from, "id", 1L);
        ReflectionTestUtils.setField(to, "id", 2L);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));
        when(accountRepository.findById(2L)).thenReturn(Optional.of(to));
        when(transferRepository.save(any(Transfer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // When
        TransferResponse response = transferService.transfer(
                new CreateTransferRequest(1L, 2L, new BigDecimal("30.00")), "transfer-1");

        // Then: saldos atualizados e transferencia registrada
        assertEquals(0, new BigDecimal("70.00").compareTo(from.getBalance()));
        assertEquals(0, new BigDecimal("30.00").compareTo(to.getBalance()));
        assertEquals(0, new BigDecimal("30.00").compareTo(response.amount()));
        verify(transferRepository).save(any(Transfer.class));
        verify(accountCache).evict(1L);
        verify(accountCache).evict(2L);
    }

    @Test
    void shouldRecordTransferCompletedEventInOutbox() {
        // Given: no banco real as contas e a transferencia teriam id; aqui o mock nao gera id.
        asOwner();
        runIdempotentOperation();
        Account from = accountWithBalance("From", "100.00");
        Account to = accountWithBalance("To", "0.00");
        ReflectionTestUtils.setField(from, "id", 1L);
        ReflectionTestUtils.setField(to, "id", 2L);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));
        when(accountRepository.findById(2L)).thenReturn(Optional.of(to));
        when(transferRepository.save(any(Transfer.class))).thenAnswer(invocation -> {
            Transfer transfer = invocation.getArgument(0);
            ReflectionTestUtils.setField(transfer, "id", 7L);
            return transfer;
        });
        when(jsonMapper.writeValueAsString(any(TransferCompletedEvent.class)))
                .thenReturn("{\"transferId\":7}");

        // When
        transferService.transfer(new CreateTransferRequest(1L, 2L, new BigDecimal("30.00")), "transfer-2");

        // Then: o evento e serializado e gravado no outbox na mesma operacao
        ArgumentCaptor<TransferCompletedEvent> eventCaptor =
                ArgumentCaptor.forClass(TransferCompletedEvent.class);
        verify(jsonMapper).writeValueAsString(eventCaptor.capture());
        TransferCompletedEvent event = eventCaptor.getValue();
        assertEquals(7L, event.transferId());
        assertEquals(1L, event.fromAccountId());
        assertEquals(2L, event.toAccountId());
        assertEquals(OWNER, event.fromOwnerSubject());
        assertEquals(OWNER, event.toOwnerSubject());
        assertEquals(0, new BigDecimal("30.00").compareTo(event.amount()));
        assertNotNull(event.occurredAt());
        verify(accountMovementRepository, org.mockito.Mockito.times(2)).save(any(AccountMovement.class));

        ArgumentCaptor<OutboxEvent> outboxCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(outboxCaptor.capture());
        OutboxEvent outboxEvent = outboxCaptor.getValue();
        assertEquals(TransferCompletedEvent.TOPIC, outboxEvent.getEventType());
        assertEquals(7L, outboxEvent.getAggregateId());
        assertEquals("{\"transferId\":7}", outboxEvent.getPayload());
        assertNotNull(outboxEvent.getCorrelationId());
        assertFalse(outboxEvent.isPublished());
    }

    @Test
    void shouldTransferEntireBalance() {
        asOwner();
        runIdempotentOperation();
        Account from = accountWithBalance("From", "50.00");
        Account to = accountWithBalance("To", "0.00");
        ReflectionTestUtils.setField(from, "id", 1L);
        ReflectionTestUtils.setField(to, "id", 2L);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));
        when(accountRepository.findById(2L)).thenReturn(Optional.of(to));
        when(transferRepository.save(any(Transfer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        transferService.transfer(new CreateTransferRequest(1L, 2L, new BigDecimal("50.00")), "transfer-3");

        assertEquals(0, BigDecimal.ZERO.compareTo(from.getBalance()));
        assertEquals(0, new BigDecimal("50.00").compareTo(to.getBalance()));
    }

    @Test
    void shouldRejectTransferFromSomeoneElsesAccount() {
        // Given: a origem existe, mas pertence a outro usuario
        asOwner();
        runIdempotentOperation();
        Account from = accountWithBalance("From", "other-user", "100.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));

        // When / Then: a transferencia e recusada antes de debitar ou salvar
        assertThrows(AccountForbiddenException.class, () -> transferService.transfer(
                new CreateTransferRequest(1L, 2L, new BigDecimal("10.00")), "transfer-4"));

        verify(accountRepository, never()).findById(2L);
        verifyNoInteractions(transferRepository, accountMovementRepository, outboxEventRepository, jsonMapper);
        assertEquals(0, new BigDecimal("100.00").compareTo(from.getBalance()));
    }

    @Test
    void shouldRejectTransferWithInsufficientFunds() {
        // Given: origem com 50.00 e tentativa de transferir 100.00
        asOwner();
        runIdempotentOperation();
        Account from = accountWithBalance("From", "50.00");
        Account to = accountWithBalance("To", "0.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));
        when(accountRepository.findById(2L)).thenReturn(Optional.of(to));

        // When / Then
        assertThrows(InsufficientFundsException.class, () -> transferService.transfer(
                new CreateTransferRequest(1L, 2L, new BigDecimal("100.00")), "transfer-5"));

        // Nada deve ser gravado quando a regra falha
        verify(transferRepository, never()).save(any(Transfer.class));
        verifyNoInteractions(accountMovementRepository, outboxEventRepository, jsonMapper);
    }

    @Test
    void shouldRejectTransferToSameAccount() {
        runIdempotentOperation();
        assertThrows(InvalidTransferException.class, () -> transferService.transfer(
                new CreateTransferRequest(1L, 1L, new BigDecimal("10.00")), "transfer-6"));

        verifyNoInteractions(accountRepository, transferRepository, accountMovementRepository,
                outboxEventRepository, jsonMapper);
    }

    @Test
    void shouldRejectTransferFromFrozenAccountWithoutMovingMoney() {
        asOwner();
        runIdempotentOperation();
        Account from = accountWithBalance("From", "100.00");
        from.freeze();
        ReflectionTestUtils.setField(from, "id", 1L);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));

        assertThrows(AccountFrozenException.class, () -> transferService.transfer(
                new CreateTransferRequest(1L, 2L, new BigDecimal("10.00")), "transfer-frozen"));

        verify(accountRepository, never()).findById(2L);
        verify(transferRepository, never()).save(any(Transfer.class));
        verifyNoInteractions(accountMovementRepository, outboxEventRepository, jsonMapper, accountCache);
        assertEquals(0, new BigDecimal("100.00").compareTo(from.getBalance()));
    }

    @Test
    void shouldRejectTransferAboveDailyLimitAndPropagateLimitError() {
        asOwner();
        runIdempotentOperation();
        Account from = accountWithBalance("From", "1000.00");
        ReflectionTestUtils.setField(from, "id", 1L);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));
        doThrow(new TransferLimitExceededException("daily", new BigDecimal("100.00"),
                new BigDecimal("150.00")))
                .when(transferLimits).checkDaily(any(), any());

        TransferLimitExceededException ex = assertThrows(TransferLimitExceededException.class,
                () -> transferService.transfer(
                        new CreateTransferRequest(1L, 2L, new BigDecimal("50.00")), "transfer-daily"));

        assertEquals("daily", ex.getScope());
        verify(accountRepository, never()).findById(2L);
        verify(transferRepository, never()).save(any(Transfer.class));
        verifyNoInteractions(accountMovementRepository, outboxEventRepository, jsonMapper, accountCache);
        assertEquals(0, new BigDecimal("1000.00").compareTo(from.getBalance()));
    }

    @Test
    void shouldThrowWhenSourceAccountDoesNotExist() {
        runIdempotentOperation();
        when(accountRepository.findById(1L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> transferService.transfer(
                new CreateTransferRequest(1L, 2L, new BigDecimal("10.00")), "transfer-7"));

        verify(transferRepository, never()).save(any(Transfer.class));
        verifyNoInteractions(accountMovementRepository, outboxEventRepository, jsonMapper);
    }

    @Test
    void shouldThrowWhenTargetAccountDoesNotExist() {
        asOwner();
        runIdempotentOperation();
        Account from = accountWithBalance("From", "100.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(from));
        when(accountRepository.findById(2L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> transferService.transfer(
                new CreateTransferRequest(1L, 2L, new BigDecimal("10.00")), "transfer-8"));

        verify(transferRepository, never()).save(any(Transfer.class));
        verifyNoInteractions(accountMovementRepository, outboxEventRepository, jsonMapper);
        // Origem nao pode ser debitada quando o destino nao existe
        assertEquals(0, new BigDecimal("100.00").compareTo(from.getBalance()));
    }
}
