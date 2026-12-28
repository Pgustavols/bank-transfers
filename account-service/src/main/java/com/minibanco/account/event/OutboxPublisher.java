package com.minibanco.account.event;

import com.minibanco.account.domain.OutboxEvent;
import com.minibanco.account.logging.CorrelationId;
import com.minibanco.account.repository.OutboxEventRepository;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Publicador do outbox: le os eventos pendentes e envia ao Kafka.
 *
 * <p>Diferente da publicacao {@code AFTER_COMMIT} da Etapa 8, o evento ja esta
 * no banco, gravado na mesma transacao da transferencia. Se o Kafka cair, a
 * linha continua com {@code published_at} nulo e e tentada de novo no proximo
 * ciclo. A entrega e, portanto, <b>at-least-once</b>: o consumidor precisa ser
 * idempotente (ver Etapa 11 no notification-service).
 *
 * <p>O {@code correlation_id} gravado no outbox viaja como header Kafka
 * {@code X-Correlation-Id}, mantendo o mesmo cupom ate o notification-service.
 *
 * <p>Nao e {@code @Transactional} de proposito: segurar transacao e lock
 * enquanto espera o broker deixaria as linhas travadas. Cada evento e marcado
 * como publicado logo depois que o envio e confirmado.
 */
@Component
@ConditionalOnProperty(name = "outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final long SEND_TIMEOUT_SECONDS = 5;

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    public OutboxPublisher(OutboxEventRepository outboxEventRepository,
                           KafkaTemplate<String, String> kafkaTemplate) {
        this.outboxEventRepository = outboxEventRepository;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(fixedDelayString = "${outbox.publish-interval-ms:1000}")
    public void publishPending() {
        List<OutboxEvent> pending = outboxEventRepository.findTop50ByPublishedAtIsNullOrderByIdAsc();
        for (OutboxEvent event : pending) {
            if (!publish(event)) {
                // Evita bloquear 50 x timeout sequenciais quando o broker esta indisponivel
                // e preserva a ordem de entrega dos eventos pendentes.
                break;
            }
        }
    }

    private boolean publish(OutboxEvent event) {
        String correlationId = event.getCorrelationId();
        String previousCorrelationId = CorrelationId.current();
        if (correlationId != null) {
            CorrelationId.set(correlationId);
        }
        try {
            ProducerRecord<String, String> record = new ProducerRecord<>(
                    event.getEventType(), String.valueOf(event.getAggregateId()), event.getPayload());
            if (correlationId != null) {
                record.headers().add(CorrelationId.HEADER, correlationId.getBytes(StandardCharsets.UTF_8));
            }
            kafkaTemplate.send(record).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            event.markPublished(Instant.now());
            outboxEventRepository.save(event);
            log.info("Outbox event {} published to {} (correlationId={})",
                    event.getId(), event.getEventType(), correlationId);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Interrupted while publishing outbox event {}", event.getId(), ex);
            return false;
        } catch (Exception ex) {
            // Fica pendente de proposito: a proxima rodada tenta de novo.
            log.error("Failed to publish outbox event {}; will retry", event.getId(), ex);
            return false;
        } finally {
            if (correlationId != null) {
                if (previousCorrelationId != null) {
                    CorrelationId.set(previousCorrelationId);
                } else {
                    CorrelationId.clear();
                }
            }
        }
    }
}
