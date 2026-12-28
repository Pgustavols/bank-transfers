package com.minibanco.notification.api.dto;

import com.minibanco.notification.domain.Notification;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Notificacao exposta pela API.
 */
public record NotificationResponse(
        Long id,
        Long transferId,
        Long fromAccountId,
        Long toAccountId,
        String fromOwnerSubject,
        String toOwnerSubject,
        BigDecimal amount,
        Instant occurredAt,
        Instant receivedAt,
        Instant readAt) {

    public static NotificationResponse from(Notification notification) {
        return from(notification, null);
    }

    public static NotificationResponse from(Notification notification, Instant readAt) {
        return new NotificationResponse(
                notification.getId(),
                notification.getTransferId(),
                notification.getFromAccountId(),
                notification.getToAccountId(),
                notification.getFromOwnerSubject(),
                notification.getToOwnerSubject(),
                notification.getAmount(),
                notification.getOccurredAt(),
                notification.getReceivedAt(),
                readAt);
    }
}
