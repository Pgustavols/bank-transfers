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
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.exception.InvalidTransferException;
import com.minibanco.account.logging.CorrelationId;
import com.minibanco.account.repository.AccountMovementRepository;
import com.minibanco.account.repository.AccountRepository;
import com.minibanco.account.repository.OutboxEventRepository;
import com.minibanco.account.repository.TransferRepository;
import com.minibanco.account.security.CurrentUser;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Transferencia entre contas.
 *
 * <p>Debito e credito acontecem na mesma transacao: se qualquer passo falhar
 * (saldo insuficiente, conta inexistente), nada e gravado.
 */
@Service
public class TransferService {

    private final AccountRepository accountRepository;
    private final AccountMovementRepository accountMovementRepository;
    private final TransferRepository transferRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;
    private final IdempotencyService idempotencyService;
    private final AccountCache accountCache;

    public TransferService(AccountRepository accountRepository,
                           AccountMovementRepository accountMovementRepository,
                           TransferRepository transferRepository,
                           OutboxEventRepository outboxEventRepository,
                           JsonMapper jsonMapper,
                           CurrentUser currentUser,
                           IdempotencyService idempotencyService,
                           AccountCache accountCache) {
        this.accountRepository = accountRepository;
        this.accountMovementRepository = accountMovementRepository;
        this.transferRepository = transferRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
        this.idempotencyService = idempotencyService;
        this.accountCache = accountCache;
    }

    public TransferResponse transfer(CreateTransferRequest request, String idempotencyKey) {
        String fingerprint = "POST /transfers|fromAccountId=" + request.fromAccountId()
                + "|toAccountId=" + request.toAccountId()
                + "|amount=" + AccountService.canonicalAmount(request.amount());
        TransferResponse response = idempotencyService.execute(idempotencyKey, fingerprint,
                TransferResponse.class, () -> {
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
            // Historico das duas pontas na mesma transacao do saldo.
            accountMovementRepository.save(AccountMovement.transferOut(
                    from.getId(), request.amount(), to.getId(), to.getHolderName(), transfer.getCreatedAt()));
            accountMovementRepository.save(AccountMovement.transferIn(
                    to.getId(), request.amount(), from.getId(), from.getHolderName(), transfer.getCreatedAt()));
            // Outbox: o evento entra na MESMA transacao do debito/credito.
            // Se o commit falhar (ex.: lock otimista), a linha some junto e
            // nenhum evento e publicado. O OutboxPublisher envia depois e,
            // se o Kafka cair, reenvia na proxima rodada.
            outboxEventRepository.save(new OutboxEvent(
                    TransferCompletedEvent.TOPIC, transfer.getId(),
                    serialize(TransferCompletedEvent.from(transfer, from, to)),
                    CorrelationId.currentOrGenerate()));
            return TransferResponse.from(transfer, from.getHolderName(), to.getHolderName());
        });
        // execute() so retorna depois do commit: as duas contas mudaram de saldo.
        accountCache.evict(request.fromAccountId());
        accountCache.evict(request.toAccountId());
        return response;
    }

    private String serialize(TransferCompletedEvent event) {
        try {
            return jsonMapper.writeValueAsString(event);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize transfer-completed event", ex);
        }
    }
}
