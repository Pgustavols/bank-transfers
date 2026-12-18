package com.minibanco.account.event;

import com.minibanco.account.domain.Transfer;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Evento publicado quando uma transferencia e concluida.
 *
 * <p>Este record e o contrato JSON enviado ao topico {@value #TOPIC}. O
 * {@code notification-service} tem um record com os mesmos campos para
 * desserializar a mensagem, sem compartilhar classes entre os servicos.
 */
public record TransferCompletedEvent(
        Long transferId,
        Long fromAccountId,
        Long toAccountId,
        BigDecimal amount,
        Instant occurredAt) {

    /** Nome do topico Kafka onde o evento e publicado. */
    public static final String TOPIC = "transfer-completed";

    public static TransferCompletedEvent from(Transfer transfer) {
        return new TransferCompletedEvent(
                transfer.getId(),
                transfer.getFromAccountId(),
                transfer.getToAccountId(),
                transfer.getAmount(),
                transfer.getCreatedAt());
    }
}
