package com.minibanco.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Notificacao registrada a partir de uma transferencia concluida.
 *
 * <p>Guarda os ids, os subjects dos donos e o valor do evento; nao acessa as
 * tabelas do account-service, porque cada servico tem o proprio banco. O
 * estado de leitura fica em {@link NotificationRead}, um por usuario.
 */
@Entity
@Table(name = "notification")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transfer_id", nullable = false)
    private Long transferId;

    @Column(name = "from_account_id", nullable = false)
    private Long fromAccountId;

    @Column(name = "to_account_id", nullable = false)
    private Long toAccountId;

    @Column(name = "from_owner_subject", length = 255)
    private String fromOwnerSubject;

    @Column(name = "to_owner_subject", length = 255)
    private String toOwnerSubject;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    /** Construtor exigido pelo JPA. */
    protected Notification() {
    }

    public Notification(Long transferId, Long fromAccountId, Long toAccountId,
                        String fromOwnerSubject, String toOwnerSubject,
                        BigDecimal amount, Instant occurredAt) {
        this.transferId = transferId;
        this.fromAccountId = fromAccountId;
        this.toAccountId = toAccountId;
        this.fromOwnerSubject = fromOwnerSubject;
        this.toOwnerSubject = toOwnerSubject;
        this.amount = amount;
        this.occurredAt = occurredAt;
        this.receivedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getTransferId() {
        return transferId;
    }

    public Long getFromAccountId() {
        return fromAccountId;
    }

    public Long getToAccountId() {
        return toAccountId;
    }

    public String getFromOwnerSubject() {
        return fromOwnerSubject;
    }

    public String getToOwnerSubject() {
        return toOwnerSubject;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public boolean belongsTo(String subject) {
        return subject != null
                && (subject.equals(fromOwnerSubject) || subject.equals(toOwnerSubject));
    }
}
