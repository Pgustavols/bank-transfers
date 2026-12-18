package com.minibanco.account.event;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferEventPublisherTest {

    @Mock
    private KafkaTemplate<String, TransferCompletedEvent> kafkaTemplate;

    @InjectMocks
    private TransferEventPublisher publisher;

    @Test
    void shouldSendEventToTransferCompletedTopicUsingTransferIdAsKey() {
        TransferCompletedEvent event = new TransferCompletedEvent(
                7L, 1L, 2L, new BigDecimal("30.00"), Instant.parse("2026-12-17T12:00:00Z"));
        when(kafkaTemplate.send(TransferCompletedEvent.TOPIC, "7", event))
                .thenReturn(CompletableFuture.completedFuture(null));

        publisher.publish(event);

        verify(kafkaTemplate).send(TransferCompletedEvent.TOPIC, "7", event);
    }
}
