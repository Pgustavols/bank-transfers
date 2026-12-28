package com.minibanco.account.domain;

import com.minibanco.account.exception.AccountFrozenException;
import com.minibanco.account.exception.InsufficientFundsException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;

/**
 * Conta bancaria.
 *
 * <p>Entidade JPA mapeada para a tabela {@code account}. O schema e criado
 * apenas pelo Flyway; aqui so declaramos o mapeamento.
 */
@Entity
@Table(name = "account")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "holder_name", nullable = false, length = 100)
    private String holderName;

    /**
     * Dono da conta: claim {@code sub} do JWT. Quem opera a conta precisa
     * ser este subject; caso contrario a operacao e recusada com 403.
     */
    @Column(name = "owner_subject", nullable = false, length = 255)
    private String ownerSubject;

    /**
     * Chave de transferencia (e-mail ou username normalizado). Fica separada
     * do subject para o usuario informar algo que conhece ao transferir.
     */
    @Column(name = "transfer_key", length = 255)
    private String transferKey;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    /**
     * Situacao operacional: ACTIVE ou FROZEN. Conta congelada recusa saidas
     * (saque e transferencia enviada), mas continua aceitando entradas.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status = AccountStatus.ACTIVE;

    /**
     * Lock otimista: o Hibernate incrementa este valor a cada UPDATE e falha
     * se outro processo alterou a mesma linha antes.
     */
    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static final int MAX_HOLDER_NAME_LENGTH = 100;

    /** Construtor exigido pelo JPA. */
    protected Account() {
    }

    public Account(String holderName, String ownerSubject) {
        this(holderName, ownerSubject, null);
    }

    public Account(String holderName, String ownerSubject, String transferKey) {
        if (holderName == null || holderName.isBlank()) {
            throw new IllegalArgumentException("holderName is required");
        }
        String normalizedHolderName = holderName.trim();
        if (normalizedHolderName.length() > MAX_HOLDER_NAME_LENGTH) {
            throw new IllegalArgumentException(
                    "holderName must be at most " + MAX_HOLDER_NAME_LENGTH + " characters");
        }
        if (ownerSubject == null || ownerSubject.isBlank()) {
            throw new IllegalArgumentException("ownerSubject is required");
        }
        this.holderName = normalizedHolderName;
        this.ownerSubject = ownerSubject;
        this.transferKey = normalizeTransferKey(transferKey);
        // Escala 2 fixa: dinheiro sempre com dois centavos (0.00, nao 0)
        this.balance = BigDecimal.ZERO.setScale(2);
        this.createdAt = Instant.now();
    }

    /**
     * Normaliza a chave para comparacao: remove espacos nas pontas e ignora
     * maiusculas. Chave vazia (ou nula) vira {@code null}.
     */
    public static String normalizeTransferKey(String rawKey) {
        if (rawKey == null) {
            return null;
        }
        String normalized = rawKey.trim().toLowerCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }

    /**
     * Preenche a chave em contas criadas antes desta funcionalidade (backfill).
     * Se a conta ja tiver chave, mantem a existente.
     */
    public void assignTransferKeyIfAbsent(String candidate) {
        if (transferKey == null || transferKey.isBlank()) {
            this.transferKey = normalizeTransferKey(candidate);
        }
    }

    /** O subject do token e exatamente o dono gravado na conta. */
    public boolean isOwnedBy(String subject) {
        return ownerSubject.equals(subject);
    }

    /**
     * Debita o valor da conta.
     *
     * <p>A regra de saldo fica no dominio, nao no controller: se nao houver
     * saldo suficiente, lanca {@link InsufficientFundsException} e a
     * transacao inteira e desfeita.
     */
    public void debit(BigDecimal amount) {
        requirePositive(amount);
        assertNotFrozen();
        if (balance.compareTo(amount) < 0) {
            throw new InsufficientFundsException(id, balance, amount);
        }
        this.balance = this.balance.subtract(amount);
    }

    /** Recusa qualquer saida (saque/transferencia enviada) de conta congelada. */
    public void assertNotFrozen() {
        if (status == AccountStatus.FROZEN) {
            throw new AccountFrozenException(id);
        }
    }

    /** Congela a conta. Idempotente: chamar novamente mantem o estado. */
    public void freeze() {
        this.status = AccountStatus.FROZEN;
    }

    /** Reativa a conta. Idempotente: chamar novamente mantem o estado. */
    public void activate() {
        this.status = AccountStatus.ACTIVE;
    }

    public boolean isFrozen() {
        return status == AccountStatus.FROZEN;
    }

    /** Credita o valor da conta. */
    public void credit(BigDecimal amount) {
        requirePositive(amount);
        this.balance = this.balance.add(amount);
    }

    private static void requirePositive(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
    }

    public Long getId() {
        return id;
    }

    public String getHolderName() {
        return holderName;
    }

    public String getOwnerSubject() {
        return ownerSubject;
    }

    public String getTransferKey() {
        return transferKey;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
