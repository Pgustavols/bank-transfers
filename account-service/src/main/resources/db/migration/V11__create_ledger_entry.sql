-- Ledger de partidas dobradas com lancamentos imutaveis.
-- Cada operacao grava duas linhas com o mesmo transaction_ref cuja soma e zero:
--   amount > 0  -> credito na conta
--   amount < 0  -> debito na conta
-- account_id NULL representa a contraparte externa (caixa do banco) usada em
-- depositos, saques e ajuste de saldo inicial.
CREATE TABLE ledger_entry (
    id              BIGINT IDENTITY (1, 1) NOT NULL,
    transaction_ref VARCHAR(64)            NOT NULL,
    account_id      BIGINT                 NULL,
    amount          DECIMAL(19, 2)         NOT NULL,
    operation_type  VARCHAR(20)            NOT NULL,
    correlation_id  VARCHAR(64)            NULL,
    created_at      DATETIMEOFFSET(6)      NOT NULL,
    CONSTRAINT pk_ledger_entry PRIMARY KEY (id),
    CONSTRAINT fk_ledger_entry_account FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ck_ledger_entry_amount_non_zero CHECK (amount <> 0),
    CONSTRAINT ck_ledger_entry_operation CHECK (
        operation_type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'OPENING_BALANCE')
    )
);

-- Uma linha por conta (ou pela contraparte externa) em cada operacao.
CREATE UNIQUE INDEX uq_ledger_entry_ref_account ON ledger_entry (transaction_ref, account_id);
CREATE INDEX ix_ledger_entry_account ON ledger_entry (account_id);

-- Backfill a partir das movimentacoes ja existentes (depositos e saques).
INSERT INTO ledger_entry (transaction_ref, account_id, amount, operation_type, correlation_id, created_at)
SELECT CONCAT('DEPOSIT:', m.id), m.account_id, m.amount, 'DEPOSIT', NULL, m.created_at
FROM account_movement m
WHERE m.movement_type = 'DEPOSIT';

INSERT INTO ledger_entry (transaction_ref, account_id, amount, operation_type, correlation_id, created_at)
SELECT CONCAT('DEPOSIT:', m.id), NULL, -m.amount, 'DEPOSIT', NULL, m.created_at
FROM account_movement m
WHERE m.movement_type = 'DEPOSIT';

INSERT INTO ledger_entry (transaction_ref, account_id, amount, operation_type, correlation_id, created_at)
SELECT CONCAT('WITHDRAWAL:', m.id), m.account_id, -m.amount, 'WITHDRAWAL', NULL, m.created_at
FROM account_movement m
WHERE m.movement_type = 'WITHDRAWAL';

INSERT INTO ledger_entry (transaction_ref, account_id, amount, operation_type, correlation_id, created_at)
SELECT CONCAT('WITHDRAWAL:', m.id), NULL, m.amount, 'WITHDRAWAL', NULL, m.created_at
FROM account_movement m
WHERE m.movement_type = 'WITHDRAWAL';

-- Backfill das transferencias: debito na origem e credito no destino.
INSERT INTO ledger_entry (transaction_ref, account_id, amount, operation_type, correlation_id, created_at)
SELECT CONCAT('TRANSFER:', t.id), t.from_account_id, -t.amount, 'TRANSFER', NULL, t.created_at
FROM transfer t;

INSERT INTO ledger_entry (transaction_ref, account_id, amount, operation_type, correlation_id, created_at)
SELECT CONCAT('TRANSFER:', t.id), t.to_account_id, t.amount, 'TRANSFER', NULL, t.created_at
FROM transfer t;

-- Qualquer diferenca residual (contas antigas anteriores as movimentacoes)
-- vira saldo inicial, garantindo saldo da conta == soma do ledger apos a V11.
;WITH ledger_diff AS (
    SELECT a.id AS account_id,
           a.created_at,
           a.balance - COALESCE(
               (SELECT SUM(l.amount) FROM ledger_entry l WHERE l.account_id = a.id), 0
           ) AS delta
    FROM account a
)
INSERT INTO ledger_entry (transaction_ref, account_id, amount, operation_type, correlation_id, created_at)
SELECT CONCAT('OPENING:', d.account_id), d.account_id, d.delta, 'OPENING_BALANCE', NULL, d.created_at
FROM ledger_diff d
WHERE d.delta <> 0
UNION ALL
SELECT CONCAT('OPENING:', d.account_id), NULL, -d.delta, 'OPENING_BALANCE', NULL, d.created_at
FROM ledger_diff d
WHERE d.delta <> 0;
