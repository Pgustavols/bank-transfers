package com.minibanco.notification.messaging;

import com.minibanco.notification.api.dto.NotificationResponse;
import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consome o evento {@code transfer-completed} do Kafka.
 *
 * <p>Versao simples da Etapa 8: cada mensagem vira uma notificacao gravada.
 * Idempotencia do consumidor, retry com backoff e DLQ ficam para a Etapa 11.
 */
@Component
public class TransferCompletedConsumer {

    private static final Logger log = LoggerFactory.getLogger(TransferCompletedConsumer.class);

    private final NotificationService notificationService;

    public TransferCompletedConsumer(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @KafkaListener(topics = TransferCompletedEvent.TOPIC,
            groupId = "${spring.kafka.consumer.group-id}")
    public void onTransferCompleted(TransferCompletedEvent event) {
        NotificationResponse saved = notificationService.record(event);
        log.info("Notification {} recorded for transfer {}", saved.id(), saved.transferId());
    }
}
