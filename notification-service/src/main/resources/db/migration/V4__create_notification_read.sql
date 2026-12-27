-- Leitura de notificacao por usuario. A mesma linha de notification e vista
-- pelo pagador e pelo recebedor; cada um tem o proprio read_at.
CREATE TABLE notification_read (
    notification_id BIGINT       NOT NULL,
    owner_subject   VARCHAR(255) NOT NULL,
    read_at         DATETIMEOFFSET(6) NOT NULL,
    CONSTRAINT pk_notification_read PRIMARY KEY (notification_id, owner_subject),
    CONSTRAINT fk_notification_read_notification FOREIGN KEY (notification_id)
        REFERENCES notification (id)
);

CREATE INDEX ix_notification_read_owner ON notification_read (owner_subject);
