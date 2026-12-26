package com.minibanco.notification.service;

import com.minibanco.notification.api.dto.NotificationResponse;
import com.minibanco.notification.domain.Notification;
import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.repository.NotificationRepository;
import com.minibanco.notification.security.CurrentUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private CurrentUser currentUser;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void shouldRecordNotificationFromTransferCompletedEvent() {
        // Given
        Instant occurredAt = Instant.parse("2026-12-17T12:00:00Z");
        TransferCompletedEvent event = new TransferCompletedEvent(
                42L, 1L, 2L, "user-1", "user-2", new BigDecimal("30.00"), occurredAt);
        when(notificationRepository.findByTransferId(42L)).thenReturn(Optional.empty());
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
        assertEquals("user-1", notification.getFromOwnerSubject());
        assertEquals("user-2", notification.getToOwnerSubject());
        assertEquals(0, new BigDecimal("30.00").compareTo(notification.getAmount()));
        assertEquals(occurredAt, notification.getOccurredAt());
        assertNotNull(notification.getReceivedAt());

        assertEquals(42L, response.transferId());
        assertEquals(0, new BigDecimal("30.00").compareTo(response.amount()));
        assertEquals(occurredAt, response.occurredAt());
    }

    @Test
    void shouldReturnExistingNotificationWhenSameEventIsDeliveredAgain() {
        // Given: a transferencia 42 ja foi notificada (reentrega do evento)
        Instant occurredAt = Instant.parse("2026-12-17T12:00:00Z");
        TransferCompletedEvent event = new TransferCompletedEvent(
                42L, 1L, 2L, "user-1", "user-2", new BigDecimal("30.00"), occurredAt);
        Notification existing = new Notification(
                42L, 1L, 2L, "user-1", "user-2", new BigDecimal("30.00"), occurredAt);
        ReflectionTestUtils.setField(existing, "id", 5L);
        when(notificationRepository.findByTransferId(42L)).thenReturn(Optional.of(existing));

        // When
        NotificationResponse response = notificationService.record(event);

        // Then: devolve a notificacao existente sem gravar uma segunda linha
        verify(notificationRepository, never()).save(any(Notification.class));
        assertEquals(5L, response.id());
        assertEquals(42L, response.transferId());
    }

    @Test
    void shouldListOnlyNotificationsWhereCurrentUserIsFromOrToOwner() {
        // Given
        Instant occurredAt = Instant.parse("2026-12-17T12:00:00Z");
        Notification visible = new Notification(
                42L, 1L, 2L, "user-1", "user-2", new BigDecimal("30.00"), occurredAt);
        ReflectionTestUtils.setField(visible, "id", 5L);
        when(currentUser.subject()).thenReturn("user-1");
        when(notificationRepository.findByFromOwnerSubjectOrToOwnerSubjectOrderByIdDesc("user-1", "user-1"))
                .thenReturn(List.of(visible));

        // When
        List<NotificationResponse> notifications = notificationService.findForCurrentUser();

        // Then
        assertEquals(1, notifications.size());
        assertEquals(5L, notifications.getFirst().id());
        assertEquals(42L, notifications.getFirst().transferId());
        verify(notificationRepository)
                .findByFromOwnerSubjectOrToOwnerSubjectOrderByIdDesc("user-1", "user-1");
    }

    @Test
    void shouldRejectInvalidEventBeforePersisting() {
        TransferCompletedEvent invalid = new TransferCompletedEvent(
                null, 1L, 2L, "user-1", "user-2", new BigDecimal("10.00"), Instant.now());

        assertThrows(IllegalArgumentException.class, () -> notificationService.record(invalid));
        verify(notificationRepository, never()).save(any());
    }
}
