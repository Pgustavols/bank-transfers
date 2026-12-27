package com.minibanco.account.event;

import com.minibanco.account.domain.OutboxEvent;
import com.minibanco.account.logging.CorrelationId;
import com.minibanco.account.repository.OutboxEventRepository;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @SuppressWarnings("unchecked")
    private void stubSend() {
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(null));
    }

    @Test
    void shouldPublishPendingEventWithCorrelationHeaderAndMarkItPublished() {
        // Given
        String payload = "{\"transferId\":7}";
        OutboxEvent event = new OutboxEvent(
                TransferCompletedEvent.TOPIC, 7L, payload, "corr-123");
        when(outboxEventRepository.findTop50ByPublishedAtIsNullOrderByIdAsc()).thenReturn(List.of(event));
        stubSend();

        // When
        outboxPublisher.publishPending();

        // Then: envia com chave, cupom de rastreio e marca a linha como publicada
        ArgumentCaptor<ProducerRecord<String, String>> captor =
                ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(captor.capture());
        ProducerRecord<String, String> record = captor.getValue();
        assertEquals(TransferCompletedEvent.TOPIC, record.topic());
        assertEquals("7", record.key());
        assertEquals(payload, record.value());
        assertNotNull(record.headers().lastHeader(CorrelationId.HEADER));
        assertEquals("corr-123", new String(
                record.headers().lastHeader(CorrelationId.HEADER).value(), StandardCharsets.UTF_8));
        verify(outboxEventRepository).save(event);
        assertTrue(event.isPublished());
        assertNotNull(event.getPublishedAt());
    }

    @Test
    void shouldLeaveEventPendingWhenKafkaSendFails() {
        // Given: broker fora do ar
        String payload = "{\"transferId\":8}";
        OutboxEvent first = new OutboxEvent(
                TransferCompletedEvent.TOPIC, 8L, payload, "corr-fail");
        OutboxEvent second = new OutboxEvent(
                TransferCompletedEvent.TOPIC, 9L, "{\"transferId\":9}", "corr-9");
        when(outboxEventRepository.findTop50ByPublishedAtIsNullOrderByIdAsc()).thenReturn(List.of(first, second));
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

        // When
        outboxPublisher.publishPending();

        // Then: continua pendente e interrompe o lote para nao bloquear nem furar a ordem
        assertFalse(first.isPublished());
        assertNull(first.getPublishedAt());
        ArgumentCaptor<ProducerRecord<String, String>> captor =
                ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(captor.capture());
        assertEquals("8", captor.getValue().key());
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
