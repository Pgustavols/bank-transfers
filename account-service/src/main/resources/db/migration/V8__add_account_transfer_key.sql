-- Chave de transferencia (e-mail ou username normalizado) para busca pontual de destinatario.
-- O indice unico filtrado permite varias contas antigas sem chave (NULL) e
-- garante que duas contas nao compartilhem a mesma chave.
ALTER TABLE account ADD transfer_key VARCHAR(255) NULL;

-- O SQL Server compila o batch inteiro antes de executar o ALTER TABLE, entao
-- um CREATE INDEX que referencia a coluna nova no mesmo batch falha com
-- "Invalid column name". O EXEC compila o indice somente depois do ALTER.
EXEC('CREATE UNIQUE INDEX uq_account_transfer_key ON account (transfer_key) WHERE transfer_key IS NOT NULL;');
