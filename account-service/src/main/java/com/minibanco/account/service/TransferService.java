package com.minibanco.account.service;

import com.minibanco.account.api.dto.CreateTransferRequest;
import com.minibanco.account.api.dto.TransferResponse;
import com.minibanco.account.domain.Account;
import com.minibanco.account.domain.Transfer;
import com.minibanco.account.event.TransferCompletedEvent;
import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.exception.InvalidTransferException;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.repository.TransferRepository;
import com.minibanco.account.security.CurrentUser;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transferencia entre contas.
 *
 * <p>Debito e credito acontecem na mesma transacao: se qualquer passo falhar
 * (saldo insuficiente, conta ienxistente), nada e gravado.
 */
@Service
public class TransferService {

    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final CurrentUser currentUser;

    public TransferService(AccountRepository accountRepository,
                           TransferRepository transferRepository,
                           ApplicationEventPublisher eventPublisher,
                           CurrentUser currentUser) {
        this.accountRepository = accountRepository;
        this.transferRepository = transferRepository;
        this.eventPublisher = eventPublisher;
        this.currentUser = currentUser;
    }

    @Transactional
    public TransferResponse transfer(CreateTransferRequest request) {
        if (request.fromAccountId().equals(request.toAccountId())) {
            throw new InvalidTransferException("fromAccountId and toAccountId must be different");
        }

        Account from = accountRepository.findById(request.fromAccountId())
                .orElseThrow(() -> new AccountNotFoundException(request.fromAccountId()));
        // So o dono da origem pode debitar. O destino pode ser de outra pessoa:
        // transferir para alguem e o objetivo da operacao.
        if (!from.isOwnedBy(currentUser.subject())) {
            throw new AccountForbiddenException(from.getId());
        }
        Account to = accountRepository.findById(request.toAccountId())
                .orElseThrow(() -> new AccountNotFoundException(request.toAccountId()));

        from.debit(request.amount());
        to.credit(request.amount());

        Transfer transfer = transferRepository.save(
                new Transfer(from.getId(), to.getId(), request.amount()));
        // Evento de dominio: o listener com @TransactionalEventListener só
        // publica no Kafka depois que esta transacao fizer commit.
        eventPublisher.publishEvent(TransferCompletedEvent.from(transfer));
        return TransferResponse.from(transfer);
    }
}
