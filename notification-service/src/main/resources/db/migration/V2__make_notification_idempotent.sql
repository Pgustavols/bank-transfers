-- Idempotencia do consumidor: o evento pode ser reentregue (outbox at-least-once
-- + retry). Uma notificacao por transferencia; o servico verifica antes de gravar.
ALTER TABLE notification
    ADD CONSTRAINT uq_notification_transfer UNIQUE (transfer_id);
