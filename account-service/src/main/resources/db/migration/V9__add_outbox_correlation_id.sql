-- Cupom de rastreio ponta a ponta: requisicao Angular -> account-service ->
-- outbox -> Kafka -> notification-service. Linhas antigas ficam nulas.
ALTER TABLE outbox_event ADD correlation_id VARCHAR(64) NULL;
