-- Conta bancaria do Mini Banco.
-- BIGINT IDENTITY e DATETIMEOFFSET sao especificos do SQL Server;
-- o restante do DDL segue o padrao ANSI.
CREATE TABLE account (
    id          BIGINT IDENTITY (1, 1) NOT NULL,
    holder_name VARCHAR(100)           NOT NULL,
    balance     DECIMAL(19, 2)         NOT NULL,
    version     BIGINT                 NOT NULL DEFAULT 0,
    created_at  DATETIMEOFFSET(6)      NOT NULL,
    CONSTRAINT pk_account PRIMARY KEY (id)
);
