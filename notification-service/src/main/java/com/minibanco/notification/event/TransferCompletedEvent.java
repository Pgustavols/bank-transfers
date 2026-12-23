package com.minibanco.notification.event;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Contrato JSON do evento consumido do topico {@code transfer-completed}.
 *
 * <p>Os campos espelham o record publicado pelo account-service. Cada
 * servico mantem a propria copia do contrato para nao compartilhar classes
 * nem depender do build um do outro.
 *
 * <p>Os subjects dos donos das contas chegam no evento para filtrar as
 * notificacoes pelo usuario autenticado sem consultar o banco do
 * account-service.
 */
public record TransferCompletedEvent(
        Long transferId,
        Long fromAccountId,
        Long toAccountId,
        String fromOwnerSubject,
        String toOwnerSubject,
        BigDecimal amount,
        Instant occurredAt) {

    public static final String TOPIC = "transfer-completed";
}
