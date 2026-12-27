# ADR 0003 — Saldo na conta, sem ledger de dupla entrada

> Atualização: a decisão de manter o saldo em `account` continua, mas o ledger
> de partidas dobradas foi adicionado depois na ADR 0018 para auditoria e
> conciliação.

## Contexto

Toda movimentação de dinheiro precisa ser registrada de forma auditável e
consistente. Em bancos reais, o padrão é um ledger de dupla entrada: cada
transação gera lançamentos que somam zero (débito em uma conta, crédito em
outra), e o saldo é derivado do histórico.

## Decisão

Guardar o **saldo diretamente na tabela `account`** (`balance DECIMAL(19,2)`)
e registrar cada transferência em `transfer` (origem, destino, valor, data).
Débito e crédito acontecem na mesma transação: `Account.debit` e
`Account.credit` alteram o saldo, e o `UPDATE` do Hibernate é protegido pelo
`@Version` (ADR 0001).

## Alternativas consideradas

- **Ledger de dupla entrada**: correto para produção, permite reconstruir
  saldo, detectar inconsistência e auditar. Exige mais tabelas, cálculo de
  saldo e job de reconciliação — complexidade que desviaria do foco
  didático (concorrência, idempotência, mensageria).
- **Saldo calculado on-the-fly** a partir de `transfer`: simples, mas fica
  lento e não representa depósitos/ajustes com a mesma naturalidade.

## Consequências

- Bom: leitura de saldo é uma coluna, sem agregação.
- Bom: o `CHECK (balance >= 0)` protege o invariante no banco.
- Ruim: sem histórico contábil completo; o saldo pode divergir do histórico
  de transferências se houver bug ou alteração manual.
- Ruim: sem trilha de auditoria por lançamento — citado no README como
  "o que eu faria diferente".
