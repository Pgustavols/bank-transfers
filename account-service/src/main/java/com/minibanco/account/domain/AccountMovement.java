package com.minibanco.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Linha do historico de movimentacoes da conta.
 *
 * <p>E um registro imutavel: cada deposito, saque ou transferencia cria sua
 * propria linha na mesma transacao em que o saldo muda. Guarda o id e o nome
 * da contraparte (quando houver) como snapshot.
 */
@Entity
@Table(name = "account_movement")
public class AccountMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 20)
    private MovementType type;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "counterparty_account_id")
    private Long counterpartyAccountId;

    @Column(name = "counterparty_name", length = 100)
    private String counterpartyName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Construtor exigido pelo JPA. */
    protected AccountMovement() {
    }

    private AccountMovement(Long accountId,
                            MovementType type,
                            BigDecimal amount,
                            Long counterpartyAccountId,
                            String counterpartyName,
                            Instant createdAt) {
        if (accountId == null) {
            throw new IllegalArgumentException("accountId is required");
        }
        if (type == null) {
            throw new IllegalArgumentException("type is required");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
        this.accountId = accountId;
        this.type = type;
        this.amount = amount;
        this.counterpartyAccountId = counterpartyAccountId;
        this.counterpartyName = counterpartyName;
        this.createdAt = createdAt == null ? Instant.now() : createdAt;
    }

    public static AccountMovement deposit(Long accountId, BigDecimal amount) {
        return new AccountMovement(accountId, MovementType.DEPOSIT, amount, null, null, Instant.now());
    }

    public static AccountMovement withdrawal(Long accountId, BigDecimal amount) {
        return new AccountMovement(accountId, MovementType.WITHDRAWAL, amount, null, null, Instant.now());
    }

    public static AccountMovement transferOut(Long accountId,
                                              BigDecimal amount,
                                              Long toAccountId,
                                              String toHolderName,
                                              Instant createdAt) {
        return new AccountMovement(accountId, MovementType.TRANSFER_OUT, amount,
                toAccountId, toHolderName, createdAt);
    }

    public static AccountMovement transferIn(Long accountId,
                                             BigDecimal amount,
                                             Long fromAccountId,
                                             String fromHolderName,
                                             Instant createdAt) {
        return new AccountMovement(accountId, MovementType.TRANSFER_IN, amount,
                fromAccountId, fromHolderName, createdAt);
    }

    public Long getId() {
        return id;
    }

    public Long getAccountId() {
        return accountId;
    }

    public MovementType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Long getCounterpartyAccountId() {
        return counterpartyAccountId;
    }

    public String getCounterpartyName() {
        return counterpartyName;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
