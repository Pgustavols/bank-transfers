package com.minibanco.notification.messaging;

import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.service.NotificationService;
import com.minibanco.notification.service.NotificationStreamService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

@ExtendWith(MockitoExtension.class)
class TransferCompletedConsumerTest {

    @Mock
    private NotificationService notificationService;

    @Mock
    private NotificationStreamService notificationStreamService;

    @InjectMocks
    private TransferCompletedConsumer consumer;

    @Test
    void shouldHandleTypedEventInDltHandler() {
        TransferCompletedEvent event = new TransferCompletedEvent(
                10L, 1L, 2L, "user-1", "user-2", new BigDecimal("50.00"), Instant.now());

        assertDoesNotThrow(() -> consumer.onTransferCompletedDeadLetter(event, "boom"));
    }

    @Test
    void shouldHandleRawBytesPoisonMessageInDltHandler() {
        byte[] malformed = "{not-json".getBytes(StandardCharsets.UTF_8);

        assertDoesNotThrow(() -> consumer.onTransferCompletedDeadLetter(malformed, "JsonParseException"));
    }

    @Test
    void shouldHandleNullPayloadInDltHandler() {
        assertDoesNotThrow(() -> consumer.onTransferCompletedDeadLetter(null, null));
    }
}
