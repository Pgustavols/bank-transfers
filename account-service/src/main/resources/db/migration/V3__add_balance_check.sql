-- Defesa em profundidade: a regra de saldo continua no dominio (Account.debit),
-- mas o banco tambem recusa saldo negativo se algum bug, script ou caminho
-- novo escapar da validacao da aplicacao.
ALTER TABLE account
    ADD CONSTRAINT ck_account_balance_non_negative CHECK (balance >= 0);
