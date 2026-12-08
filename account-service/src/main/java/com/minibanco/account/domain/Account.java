package com.minibanco.account.domain;

import com.minibanco.account.exception.InsufficientFundsException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;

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

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    /**
     * Lock otimista: o Hibernate incrementa este valor a cada UPDATE e falha
     * se outro processo alterou a mesma linha antes.
     */
    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Construtor exigido pelo JPA. */
    protected Account() {
    }

    public Account(String holderName) {
        this.holderName = holderName;
        // Escala 2 fixa: dinheiro sempre com dois centavos (0.00, nao 0)
        this.balance = BigDecimal.ZERO.setScale(2);
        this.createdAt = Instant.now();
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
        if (balance.compareTo(amount) < 0) {
            throw new InsufficientFundsException(id, balance, amount);
        }
        this.balance = this.balance.subtract(amount);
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

    public BigDecimal getBalance() {
        return balance;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
