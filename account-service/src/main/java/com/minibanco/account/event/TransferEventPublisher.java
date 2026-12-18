package com.minibanco.account.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Publica o evento {@code transfer-completed} no Kafka.
 *
 * <p>O metodo roda somente depois do commit da transacao
 * ({@link TransactionPhase#AFTER_COMMIT}): se o debito/credito falhar ou o
 * commit for recusado pelo lock otimista, nenhum evento e enviado. Ainda
 * assim, publicacao direta nao e atomica com o banco: se o Kafka estiver
 * fora do ar depois do commit, o evento se perde. E essa falha que motiva o
 * padrao Outbox na Etapa 11.
 */
@Component
public class TransferEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(TransferEventPublisher.class);

    private final KafkaTemplate<String, TransferCompletedEvent> kafkaTemplate;

    public TransferEventPublisher(KafkaTemplate<String, TransferCompletedEvent> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(TransferCompletedEvent event) {
        kafkaTemplate.send(TransferCompletedEvent.TOPIC, String.valueOf(event.transferId()), event)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish transfer-completed for transfer {}",
                                event.transferId(), ex);
                    } else {
                        log.info("Published transfer-completed for transfer {}", event.transferId());
                    }
                });
    }
}
