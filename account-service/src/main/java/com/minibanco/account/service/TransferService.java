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

/**
 * Transferencia entre contas.
 *
 * <p>Debito e credito acontecem na mesma transacao: se qualquer passo falhar
 * (saldo insuficiente, conta inexistente), nada e gravado.
 */
@Service
public class TransferService {

    private final AccountRepository accountRepository;
    private final TransferRepository transferRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final CurrentUser currentUser;
    private final IdempotencyService idempotencyService;

    public TransferService(AccountRepository accountRepository,
                           TransferRepository transferRepository,
                           ApplicationEventPublisher eventPublisher,
                           CurrentUser currentUser,
                           IdempotencyService idempotencyService) {
        this.accountRepository = accountRepository;
        this.transferRepository = transferRepository;
        this.eventPublisher = eventPublisher;
        this.currentUser = currentUser;
        this.idempotencyService = idempotencyService;
    }

    public TransferResponse transfer(CreateTransferRequest request, String idempotencyKey) {
        String fingerprint = "POST /transfers|fromAccountId=" + request.fromAccountId()
                + "|toAccountId=" + request.toAccountId()
                + "|amount=" + AccountService.canonicalAmount(request.amount());
        return idempotencyService.execute(idempotencyKey, fingerprint, TransferResponse.class, () -> {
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
            // Evento de dominio: o listener com @TransactionalEventListener so
            // publica no Kafka depois que esta transacao fizer commit.
            eventPublisher.publishEvent(TransferCompletedEvent.from(transfer));
            return TransferResponse.from(transfer);
        });
    }
}
