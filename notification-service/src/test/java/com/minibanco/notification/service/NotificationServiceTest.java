package com.minibanco.notification.service;

import com.minibanco.notification.api.dto.NotificationResponse;
import com.minibanco.notification.domain.Notification;
import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void shouldRecordNotificationFromTransferCompletedEvent() {
        // Given
        Instant occurredAt = Instant.parse("2026-12-17T12:00:00Z");
        TransferCompletedEvent event = new TransferCompletedEvent(
                42L, 1L, 2L, new BigDecimal("30.00"), occurredAt);
        when(notificationRepository.save(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // When
        NotificationResponse response = notificationService.record(event);

        // Then: os dados do evento viram uma notificacao persistida
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        Notification notification = captor.getValue();
        assertEquals(42L, notification.getTransferId());
        assertEquals(1L, notification.getFromAccountId());
        assertEquals(2L, notification.getToAccountId());
        assertEquals(0, new BigDecimal("30.00").compareTo(notification.getAmount()));
        assertEquals(occurredAt, notification.getOccurredAt());
        assertNotNull(notification.getReceivedAt());

        assertEquals(42L, response.transferId());
        assertEquals(0, new BigDecimal("30.00").compareTo(response.amount()));
        assertEquals(occurredAt, response.occurredAt());
    }
}
