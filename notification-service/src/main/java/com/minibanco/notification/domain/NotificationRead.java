package com.minibanco.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Registro de que um usuario leu uma notificacao.
 *
 * <p>A notificacao e compartilhada entre pagador e recebedor, mas o estado de
 * leitura e individual: cada subject tem sua propria linha com read_at.
 */
@Entity
@Table(name = "notification_read")
public class NotificationRead {

    @EmbeddedId
    private NotificationReadId id;

    @Column(name = "read_at", nullable = false)
    private Instant readAt;

    /** Construtor exigido pelo JPA. */
    protected NotificationRead() {
    }

    public NotificationRead(Long notificationId, String ownerSubject, Instant readAt) {
        this.id = new NotificationReadId(notificationId, ownerSubject);
        this.readAt = readAt;
    }

    public NotificationReadId getId() {
        return id;
    }

    public Long getNotificationId() {
        return id.getNotificationId();
    }

    public String getOwnerSubject() {
        return id.getOwnerSubject();
    }

    public Instant getReadAt() {
        return readAt;
    }
}
