package com.minibanco.account.service;

import com.minibanco.account.domain.LedgerEntry;
import com.minibanco.account.domain.LedgerOperation;
import com.minibanco.account.logging.CorrelationId;
import com.minibanco.account.repository.LedgerEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Grava os lancamentos de partidas dobradas de cada operacao.
 *
 * <p>Roda obrigatoriamente dentro da transacao da operacao financeira
 * ({@link Propagation#MANDATORY}): se o saldo e o ledger nao puderem ser
 * gravados juntos, nada e commitado.
 *
 * <p>Convencao de sinal: credito positivo, debito negativo. A contraparte
 * externa (caixa do banco) aparece com {@code accountId = null}.
 */
@Service
public class LedgerService {

    private final LedgerEntryRepository ledgerEntryRepository;

    public LedgerService(LedgerEntryRepository ledgerEntryRepository) {
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    /** Deposito: credita a conta e debita a contraparte externa. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String recordDeposit(Long accountId, BigDecimal amount, Instant occurredAt) {
        String ref = UUID.randomUUID().toString();
        BigDecimal normalized = normalize(amount);
        String correlationId = CorrelationId.currentOrGenerate();
        save(ref, accountId, normalized, LedgerOperation.DEPOSIT, correlationId, occurredAt);
        save(ref, null, normalized.negate(), LedgerOperation.DEPOSIT, correlationId, occurredAt);
        return ref;
    }

    /** Saque: debita a conta e credita a contraparte externa. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String recordWithdrawal(Long accountId, BigDecimal amount, Instant occurredAt) {
        String ref = UUID.randomUUID().toString();
        BigDecimal normalized = normalize(amount);
        String correlationId = CorrelationId.currentOrGenerate();
        save(ref, accountId, normalized.negate(), LedgerOperation.WITHDRAWAL, correlationId, occurredAt);
        save(ref, null, normalized, LedgerOperation.WITHDRAWAL, correlationId, occurredAt);
        return ref;
    }

    /** Transferencia: debita a origem e credita o destino na mesma transacao. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String recordTransfer(Long fromAccountId, Long toAccountId, BigDecimal amount, Instant occurredAt) {
        String ref = UUID.randomUUID().toString();
        BigDecimal normalized = normalize(amount);
        String correlationId = CorrelationId.currentOrGenerate();
        save(ref, fromAccountId, normalized.negate(), LedgerOperation.TRANSFER, correlationId, occurredAt);
        save(ref, toAccountId, normalized, LedgerOperation.TRANSFER, correlationId, occurredAt);
        return ref;
    }

    private void save(String transactionRef,
                      Long accountId,
                      BigDecimal amount,
                      LedgerOperation operation,
                      String correlationId,
                      Instant occurredAt) {
        ledgerEntryRepository.save(new LedgerEntry(
                transactionRef, accountId, amount, operation, correlationId, occurredAt));
    }

    private static BigDecimal normalize(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
        return amount;
    }
}
