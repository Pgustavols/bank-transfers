-- Status operacional da conta: ACTIVE ou FROZEN.
-- Contas existentes nascem ACTIVE; FROZEN bloqueia saque e transferencia enviada.
ALTER TABLE account ADD status VARCHAR(20) NOT NULL
    CONSTRAINT df_account_status DEFAULT 'ACTIVE';

-- O SQL Server compila o batch inteiro antes de executar; o CHECK que cita a
-- coluna nova precisa ser compilado depois do ALTER (mesma tecnica da V8).
EXEC('ALTER TABLE account ADD CONSTRAINT ck_account_status CHECK (status IN (''ACTIVE'', ''FROZEN''));');
