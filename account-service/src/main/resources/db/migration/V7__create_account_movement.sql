-- Historico de entradas e saidas da conta, usado em "Movimentacoes recentes".
-- Cada operacao grava a linha na mesma transacao do saldo. O nome do titular
-- da contraparte fica como snapshot para o historico nao mudar depois.
CREATE TABLE account_movement (
    id                      BIGINT IDENTITY (1, 1) NOT NULL,
    account_id              BIGINT                 NOT NULL,
    movement_type           VARCHAR(20)            NOT NULL,
    amount                  DECIMAL(19, 2)         NOT NULL,
    counterparty_account_id BIGINT                 NULL,
    counterparty_name       VARCHAR(100)           NULL,
    created_at              DATETIMEOFFSET(6)      NOT NULL,
    CONSTRAINT pk_account_movement PRIMARY KEY (id),
    CONSTRAINT fk_account_movement_account FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ck_account_movement_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_account_movement_type CHECK (
        movement_type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER_IN', 'TRANSFER_OUT')
    )
);

CREATE INDEX ix_account_movement_account ON account_movement (account_id, created_at);
