-- Chave de idempotencia das operacoes que movimentam dinheiro (deposito e transferencia).
-- O registro nasce e comita na mesma transacao da operacao: se o debito/credito
-- falhar, o registro tambem e desfeito e a chave pode ser tentada de novo.
CREATE TABLE idempotency_record (
    id              BIGINT IDENTITY (1, 1) NOT NULL,
    owner_subject   VARCHAR(255)           NOT NULL,
    idempotency_key VARCHAR(255)           NOT NULL,
    request_hash    VARCHAR(64)            NOT NULL,
    response_body   VARCHAR(MAX)           NOT NULL,
    created_at      DATETIMEOFFSET(6)      NOT NULL,
    CONSTRAINT pk_idempotency_record PRIMARY KEY (id),
    -- A chave e unica por usuario, nao global: dois usuarios podem usar "pedido-1".
    CONSTRAINT uq_idempotency_owner_key UNIQUE (owner_subject, idempotency_key)
);
