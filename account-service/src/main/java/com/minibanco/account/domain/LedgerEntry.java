package com.minibanco.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Lancamento imutavel do ledger de partidas dobradas.
 *
 * <p>O valor e assinado: positivo credita a conta, negativo debita. Cada
 * operacao financeira gera duas linhas com o mesmo {@code transactionRef}
 * (conta e contraparte, ou origem e destino) cuja soma e zero. O saldo
 * materializado em {@code account} continua existindo por performance, mas
 * passa a ser reconciliado contra a soma destes lancamentos.
 *
 * <p>{@link Immutable} impede o Hibernate de gerar UPDATE; a entidade nao tem
 * setters nem operacoes de alteracao. A tabela {@code ledger_entry} so recebe
 * INSERT (e o backfill da migration).
 */
@Entity
@Table(name = "ledger_entry")
@Immutable
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_ref", nullable = false, updatable = false, length = 64)
    private String transactionRef;

    /** Conta dona do lancamento; {@code null} representa a contraparte externa. */
    @Column(name = "account_id", updatable = false)
    private Long accountId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation_type", nullable = false, updatable = false, length = 20)
    private LedgerOperation operationType;

    @Column(name = "correlation_id", updatable = false, length = 64)
    private String correlationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Construtor exigido pelo JPA. */
    protected LedgerEntry() {
    }

    public LedgerEntry(String transactionRef,
                       Long accountId,
                       BigDecimal amount,
                       LedgerOperation operationType,
                       String correlationId,
                       Instant createdAt) {
        if (transactionRef == null || transactionRef.isBlank()) {
            throw new IllegalArgumentException("transactionRef is required");
        }
        if (transactionRef.length() > 64) {
            throw new IllegalArgumentException("transactionRef must be at most 64 characters");
        }
        if (amount == null || amount.signum() == 0) {
            throw new IllegalArgumentException("amount must be non-zero");
        }
        if (operationType == null) {
            throw new IllegalArgumentException("operationType is required");
        }
        this.transactionRef = transactionRef;
        this.accountId = accountId;
        // Escala fixa de dinheiro; valores com mais de 2 casas sao invalidos.
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.operationType = operationType;
        this.correlationId = correlationId;
        this.createdAt = createdAt == null ? Instant.now() : createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getTransactionRef() {
        return transactionRef;
    }

    public Long getAccountId() {
        return accountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LedgerOperation getOperationType() {
        return operationType;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
