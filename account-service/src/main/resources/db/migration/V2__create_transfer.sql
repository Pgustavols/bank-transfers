-- Historico de transferencias entre contas.
-- As CHECK constraints reforcam no banco as mesmas regras validadas no dominio.
CREATE TABLE transfer (
    id              BIGINT IDENTITY (1, 1) NOT NULL,
    from_account_id BIGINT                 NOT NULL,
    to_account_id   BIGINT                 NOT NULL,
    amount          DECIMAL(19, 2)         NOT NULL,
    created_at      DATETIMEOFFSET(6)      NOT NULL,
    CONSTRAINT pk_transfer PRIMARY KEY (id),
    CONSTRAINT fk_transfer_from_account FOREIGN KEY (from_account_id) REFERENCES account (id),
    CONSTRAINT fk_transfer_to_account FOREIGN KEY (to_account_id) REFERENCES account (id),
    CONSTRAINT ck_transfer_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_transfer_accounts_different CHECK (from_account_id <> to_account_id)
);

CREATE INDEX ix_transfer_from_account ON transfer (from_account_id);
CREATE INDEX ix_transfer_to_account ON transfer (to_account_id);
