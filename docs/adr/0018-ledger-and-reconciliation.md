# ADR 0018 — Ledger de partidas dobradas e conciliação

## Contexto

Até aqui o saldo ficava direto em `account` e as operações geravam apenas
linhas de histórico em `account_movement`. Isso atende bem a leitura, mas não
permite provar que o saldo materializado corresponde às operações nem
detectar uma escrita que tenha esquecido de atualizar o histórico (ADR 0003).

## Decisão

- Criar `ledger_entry`, uma tabela **append-only** com lançamentos imutáveis:
  `transaction_ref`, `account_id` (nulo para a contraparte externa), `amount`
  assinado (positivo = crédito, negativo = débito), `operation_type`,
  `correlation_id` e `created_at`.
- Toda operação financeira grava **duas linhas com o mesmo
  `transaction_ref`** cuja soma é zero, na mesma transação do saldo:
  - depósito: conta `+amount`, contraparte externa `-amount`;
  - saque: conta `-amount`, contraparte externa `+amount`;
  - transferência: origem `-amount`, destino `+amount`.
- A gravação fica em `LedgerService` com `Propagation.MANDATORY`: só roda
  dentro da transação da operação; se o ledger falhar, o saldo também
  sofre rollback.
- A entidade `LedgerEntry` é anotada com `@Immutable` e não expõe setters; a
  aplicação só insere.
- A migration V11 faz o backfill do histórico existente e, se sobrar diferença
  entre saldo e lançamentos antigos, cria um lançamento `OPENING_BALANCE` para
  que todas as contas comecem conciliadas.
- `GET /accounts/{id}/reconciliation` compara saldo de `account` com a soma do
  ledger (apenas o dono). Um job periódico (`ReconciliationJob`) faz a mesma
  conferência para todas as contas e registra divergências em log sem
  corrigi-las automaticamente.
- O saldo em `account` continua sendo a leitura rápida (cache e listagens); o
  ledger é a fonte auditável. Essa duplicidade é deliberada e protegida pela
  conciliação.

## Alternativas consideradas

- **Derivar o saldo sempre do ledger:** elimina duplicidade, mas exige
  agregação em toda leitura e muda o desenho do lock otimista e do cache.
- **Só manter `account_movement`:** é um histórico, não um livro de partidas
  dobradas; não garante soma zero nem distingue contraparte externa.
- **Job que corrige divergências sozinho:** perigoso; divergência é incidente
  para investigar, não algo para mascarar.

## Consequências

- Bom: cada centavo movimentado tem lastro em lançamentos equilibrados e
  rastreáveis pelo `correlation_id`.
- Bom: o endpoint e o job permitem detectar divergências sem parar o serviço.
- Ruim: mais uma escrita por operação (duas linhas) e mais uma tabela crescendo
  sem expurgo; em produção entrariam particionamento/arquivamento.
- Ruim: a conciliação compara saldo × ledger da conta, não confere eventos,
  notificações ou fechamento diário; isso continuaria como evolução.
