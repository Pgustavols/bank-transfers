package com.minibanco.notification.messaging;

import com.minibanco.notification.api.dto.NotificationResponse;
import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.logging.CorrelationId;
import com.minibanco.notification.service.NotificationService;
import com.minibanco.notification.service.NotificationStreamService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Consome o evento {@code transfer-completed} do Kafka.
 *
 * <p>A gravacao e idempotente (ver {@link NotificationService#record}). Falhas
 * temporarias, como o banco fora do ar, sao reprocessadas com backoff
 * exponencial em topicos de retry ({@code transfer-completed-retry-0/1}); se
 * as tentativas se esgotarem, a mensagem vai para {@code transfer-completed-dlt}.
 */
@Component
public class TransferCompletedConsumer {

    private static final Logger log = LoggerFactory.getLogger(TransferCompletedConsumer.class);

    private final NotificationService notificationService;
    private final NotificationStreamService notificationStreamService;

    public TransferCompletedConsumer(NotificationService notificationService,
                                     NotificationStreamService notificationStreamService) {
        this.notificationService = notificationService;
        this.notificationStreamService = notificationStreamService;
    }

    /**
     * 3 tentativas no total: a original + 2 retries (1s e 2s de espera).
     *
     * <p>Os topicos de retry e a DLT sao criados automaticamente pelo Spring
     * Kafka; o nome da DLT e {@code transfer-completed-dlt}.
     */
    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            exclude = {IllegalArgumentException.class},
            topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE)
    @KafkaListener(topics = TransferCompletedEvent.TOPIC,
            groupId = "${spring.kafka.consumer.group-id}")
    public void onTransferCompleted(
            TransferCompletedEvent event,
            @Header(name = CorrelationId.HEADER, required = false) byte[] correlationHeader) {
        String correlationId = correlationHeader == null || correlationHeader.length == 0
                ? "transfer-" + event.transferId()
                : new String(correlationHeader, StandardCharsets.UTF_8);
        CorrelationId.set(correlationId);
        try {
            NotificationResponse saved = notificationService.record(event);
            notificationStreamService.publish(saved);
            log.info("Notification {} recorded for transfer {} (correlationId={})",
                    saved.id(), saved.transferId(), correlationId);
        } finally {
            CorrelationId.clear();
        }
    }

    /**
     * Chamado depois que a mensagem ja foi publicada na DLT. Aceita qualquer
     * payload (incluindo {@code byte[]} ou {@code null} de poison messages que
     * falharam na desserializacao) sem lancar nova excecao.
     */
    @DltHandler
    public void onTransferCompletedDeadLetter(
            Object payload,
            @Header(value = KafkaHeaders.DLT_EXCEPTION_MESSAGE, required = false) String exceptionMessage) {
        if (payload instanceof TransferCompletedEvent event) {
            log.error("Transfer-completed event moved to DLT after retries: transfer {} (reason: {})",
                    event.transferId(), exceptionMessage);
            return;
        }
        if (payload instanceof byte[] bytes) {
            log.error("Unparseable transfer-completed payload moved to DLT ({} bytes, reason: {}): {}",
                    bytes.length, exceptionMessage, new String(bytes, StandardCharsets.UTF_8));
            return;
        }
        log.error("Transfer-completed message moved to DLT (payload={}, reason={})",
                payload, exceptionMessage);
    }
}
