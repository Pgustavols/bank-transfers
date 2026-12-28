# ADR 0017 — Limites de transferência, depósito e saque e status da conta

## Contexto

Um banco digital precisa recusar transferências, depósitos e saques acima de
limites de negócio e permitir bloquear temporariamente as saídas de uma conta
(suspeita de fraude, pedido do cliente etc.) sem apagar o histórico nem
impedir entradas.

## Decisão

- **Limites de transferência** em `TransferLimits` (padrão: R$ 5.000,00 por
  transferência e R$ 10.000,00 por dia civil em `America/Sao_Paulo`). São
  valores padrão sobrescritos por variáveis de ambiente, o que permite mudar
  a política sem recompilar e testar com valores específicos.
- **Limites de depósito e saque** em `CashLimits` (padrões: depósito
  R$ 50.000,00 por operação e R$ 100.000,00 por dia; saque R$ 5.000,00 por
  operação e R$ 10.000,00 por dia), também configuráveis por ambiente e usando
  o mesmo fuso do dia civil.
- O limite diário de transferência soma as transferências **enviadas** pela
  conta dentro do dia civil no fuso configurado (`sumOutgoingBetween` no
  `TransferRepository`). Depósitos e transferências recebidas não consomem o
  limite. O limite diário de depósito soma as movimentações `DEPOSIT` e o de
  saque soma `WITHDRAWAL` (`sumAmountByAccountAndTypeBetween` no
  `AccountMovementRepository`).
- A validação de transferência acontece no `TransferService`, antes de debitar
  as contas; a de depósito e saque acontece no `AccountService`, antes de
  creditar/debitar. Ambas rodam dentro da mesma transação e da idempotência.
  Repetir a `Idempotency-Key` devolve o resultado original sem reavaliar
  limites.
- **Status da conta** `ACTIVE`/`FROZEN` (migration V10). A regra fica no domínio
  (`Account.debit` chama `assertNotFrozen`): conta `FROZEN` recusa saque e
  transferência enviada com `422 Account frozen`, mas continua aceitando
  depósito e transferência recebida. No saque a checagem de conta congelada
  vem antes de limites e saldo, então uma conta `FROZEN` sempre responde
  `Account frozen`.
- O dono pode congelar e reativar a própria conta por
  `POST /accounts/{id}/freeze` e `POST /accounts/{id}/activate` (idempotentes).
  Administração por papel do Keycloak ficaria para uma evolução de back-office.

## Alternativas consideradas

- **Limite só no frontend:** facilmente burlado; a regra precisa ficar no
  servidor.
- **Dia UTC:** mais simples, mas erraria a virada do dia para usuários no
  Brasil; por isso o fuso é configurável.
- **Rolagem de limites em tabela própria por dia/conta:** mais eficiente para
  escala; a soma na tabela de transferências é suficiente e evita mais uma
  fonte de verdade a manter consistente.
- **Conta congelada apenas com flag no controller:** espalharia a regra; no
  domínio, saque e transferência herdam a mesma proteção.

## Consequências

- Bom: limites e bloqueio são auditáveis e consistentes com a idempotência e o
  lock otimista existentes.
- Bom: a conta congelada não perde saldo nem deixa de receber dinheiro.
- Ruim: o limite diário faz uma query de agregação por operação; em
  produção valeria um índice/consulta otimizada ou contador materializado.
- Ruim: depósito e saque duplicam a estrutura de `TransferLimits` em
  `CashLimits`; se surgir mais uma operação limitada, vale extrair um tipo
  comum de limite por operação.
- Ruim: o próprio usuário consegue reativar a conta congelada; um fluxo real
  separaria bloqueio preventivo (cliente) de bloqueio administrativo.
