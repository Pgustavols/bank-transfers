-- Dono da conta: claim "sub" do JWT emitido pelo Keycloak.
-- Contas que ja existiam recebem 'unassigned' so para a coluna nascer NOT NULL.
-- Nenhum token real tem esse subject, entao elas ficam inacessiveis.
-- O DEFAULT sai em seguida: conta nova tem que gravar o subject de verdade.
ALTER TABLE account ADD owner_subject VARCHAR(255) NOT NULL
    CONSTRAINT df_account_owner_subject DEFAULT 'unassigned';

ALTER TABLE account DROP CONSTRAINT df_account_owner_subject;

CREATE INDEX idx_account_owner_subject ON account (owner_subject);
