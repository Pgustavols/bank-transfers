package com.minibanco.account.event;

import com.minibanco.account.domain.OutboxEvent;
import com.minibanco.account.repository.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @InjectMocks
    private OutboxPublisher outboxPublisher;

    @Test
    void shouldPublishPendingEventAndMarkItPublished() {
        // Given
        String payload = "{\"transferId\":7}";
        OutboxEvent event = new OutboxEvent(TransferCompletedEvent.TOPIC, 7L, payload);
        when(outboxEventRepository.findTop50ByPublishedAtIsNullOrderByIdAsc()).thenReturn(List.of(event));
        when(kafkaTemplate.send(TransferCompletedEvent.TOPIC, "7", payload))
                .thenReturn(CompletableFuture.completedFuture(null));

        // When
        outboxPublisher.publishPending();

        // Then: envia com a chave da agregacao e marca a linha como publicada
        verify(kafkaTemplate).send(TransferCompletedEvent.TOPIC, "7", payload);
        verify(outboxEventRepository).save(event);
        assertTrue(event.isPublished());
        assertNotNull(event.getPublishedAt());
    }

    @Test
    void shouldLeaveEventPendingWhenKafkaSendFails() {
        // Given: broker fora do ar
        String payload = "{\"transferId\":8}";
        OutboxEvent first = new OutboxEvent(TransferCompletedEvent.TOPIC, 8L, payload);
        OutboxEvent second = new OutboxEvent(TransferCompletedEvent.TOPIC, 9L, "{\"transferId\":9}");
        when(outboxEventRepository.findTop50ByPublishedAtIsNullOrderByIdAsc()).thenReturn(List.of(first, second));
        when(kafkaTemplate.send(TransferCompletedEvent.TOPIC, "8", payload))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

        // When
        outboxPublisher.publishPending();

        // Then: continua pendente e interrompe o lote para nao bloquear nem furar a ordem
        assertFalse(first.isPublished());
        assertNull(first.getPublishedAt());
        verify(kafkaTemplate, never()).send(TransferCompletedEvent.TOPIC, "9", "{\"transferId\":9}");
        verify(outboxEventRepository, never()).save(any());
    }

    @Test
    void shouldDoNothingWhenThereAreNoPendingEvents() {
        // Given
        when(outboxEventRepository.findTop50ByPublishedAtIsNullOrderByIdAsc()).thenReturn(List.of());

        // When
        outboxPublisher.publishPending();

        // Then
        verifyNoInteractions(kafkaTemplate);
        verify(outboxEventRepository, never()).save(any());
    }
}
