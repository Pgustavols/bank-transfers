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
        BigDecimal amount,
        Instant occurredAt,
        Instant receivedAt) {

    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getTransferId(),
                notification.getFromAccountId(),
                notification.getToAccountId(),
                notification.getAmount(),
                notification.getOccurredAt(),
                notification.getReceivedAt());
    }
}
