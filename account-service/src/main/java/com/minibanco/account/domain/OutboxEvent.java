package com.minibanco.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Evento guardado no outbox para ser publicado no Kafka.
 *
 * <p>E gravado na mesma transacao da transferencia: o debito/credito e a
 * intencao de publicar viram um ato atomico. O {@code OutboxPublisher} le as
 * linhas com {@code published_at} nulo, envia ao Kafka e marca a data.
 */
@Entity
@Table(name = "outbox_event")
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Topico de destino no Kafka (ex.: {@code transfer-completed}). */
    @Column(name = "event_type", nullable = false, length = 100)
    private String eventType;

    /** Id da transferencia; usado como chave da mensagem para manter a ordem. */
    @Column(name = "aggregate_id", nullable = false)
    private Long aggregateId;

    /** Corpo JSON exatamente como sera enviado ao topico. */
    @Lob
    @Column(nullable = false)
    private String payload;

    /** Cupom de rastreio da requisicao que originou a transferencia. */
    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Nulo enquanto o evento ainda nao foi confirmado pelo Kafka. */
    @Column(name = "published_at")
    private Instant publishedAt;

    /** Construtor exigido pelo JPA. */
    protected OutboxEvent() {
    }

    public OutboxEvent(String eventType, Long aggregateId, String payload) {
        this(eventType, aggregateId, payload, null);
    }

    public OutboxEvent(String eventType, Long aggregateId, String payload, String correlationId) {
        this.eventType = eventType;
        this.aggregateId = aggregateId;
        this.payload = payload;
        this.correlationId = correlationId;
        this.createdAt = Instant.now();
    }

    public void markPublished(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public boolean isPublished() {
        return publishedAt != null;
    }

    public Long getId() {
        return id;
    }

    public String getEventType() {
        return eventType;
    }

    public Long getAggregateId() {
        return aggregateId;
    }

    public String getPayload() {
        return payload;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }
}
