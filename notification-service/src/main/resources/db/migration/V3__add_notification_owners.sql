-- Subjects donos das contas de origem e destino no momento da transferencia.
-- Sao nulos apenas em notificacoes antigas gravadas antes desta migracao:
-- esses registros nao aparecem para nenhum usuario (a consulta filtra por
-- subject e null nao casa com nenhum token).
ALTER TABLE notification ADD from_owner_subject VARCHAR(255) NULL;
ALTER TABLE notification ADD to_owner_subject VARCHAR(255) NULL;

CREATE INDEX ix_notification_from_owner ON notification (from_owner_subject);
CREATE INDEX ix_notification_to_owner ON notification (to_owner_subject);
