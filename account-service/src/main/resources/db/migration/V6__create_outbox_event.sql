-- Outbox transacional: o evento e gravado na mesma transacao da transferencia.
-- O publicador le as linhas ainda nao enviadas, publica no Kafka e marca
-- published_at. Se o Kafka estiver fora do ar, a linha continua pendente e
-- e reenviada na proxima rodada (at-least-once; o consumidor e idempotente).
CREATE TABLE outbox_event (
    id           BIGINT IDENTITY (1, 1) NOT NULL,
    event_type   VARCHAR(100)           NOT NULL,
    aggregate_id BIGINT                 NOT NULL,
    payload      VARCHAR(MAX)           NOT NULL,
    created_at   DATETIMEOFFSET(6)      NOT NULL,
    published_at DATETIMEOFFSET(6)      NULL,
    CONSTRAINT pk_outbox_event PRIMARY KEY (id),
    -- Uma transferencia gera exatamente um evento; defesa contra duplicidade.
    CONSTRAINT uq_outbox_event_type_aggregate UNIQUE (event_type, aggregate_id)
);

-- Busca das proximas linhas pendentes em ordem de insercao.
CREATE INDEX ix_outbox_event_pending ON outbox_event (published_at, id);
