-- Notificacoes de transferencias concluidas, consumidas do Kafka.
-- Tabela em banco proprio do notification-service (minibanco_notifications);
-- por isso nao ha FK para account, que vive em outro banco.
CREATE TABLE notification (
    id              BIGINT IDENTITY (1, 1) NOT NULL,
    transfer_id     BIGINT                 NOT NULL,
    from_account_id BIGINT                 NOT NULL,
    to_account_id   BIGINT                 NOT NULL,
    amount          DECIMAL(19, 2)         NOT NULL,
    occurred_at     DATETIMEOFFSET(6)      NOT NULL,
    received_at     DATETIMEOFFSET(6)      NOT NULL,
    CONSTRAINT pk_notification PRIMARY KEY (id),
    CONSTRAINT ck_notification_amount_positive CHECK (amount > 0)
);
