package com.minibanco.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

/**
 * Chave composta (notificacao, dono) da leitura de notificacao.
 */
@Embeddable
public class NotificationReadId implements Serializable {

    @Column(name = "notification_id", nullable = false)
    private Long notificationId;

    @Column(name = "owner_subject", nullable = false, length = 255)
    private String ownerSubject;

    protected NotificationReadId() {
    }

    public NotificationReadId(Long notificationId, String ownerSubject) {
        this.notificationId = notificationId;
        this.ownerSubject = ownerSubject;
    }

    public Long getNotificationId() {
        return notificationId;
    }

    public String getOwnerSubject() {
        return ownerSubject;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof NotificationReadId that)) {
            return false;
        }
        return Objects.equals(notificationId, that.notificationId)
                && Objects.equals(ownerSubject, that.ownerSubject);
    }

    @Override
    public int hashCode() {
        return Objects.hash(notificationId, ownerSubject);
    }
}
