# ADR 0017 — Limites de transferência e status da conta

## Contexto

Um banco digital precisa recusar transferências acima de limites de negócio e
permitir bloquear temporariamente as saídas de uma conta (suspeita de fraude,
pedido do cliente etc.) sem apagar o histórico nem impedir entradas.

## Decisão

- **Limites configuráveis** em `TransferLimits` (padrão: R$ 5.000,00 por
  transferência e R$ 10.000,00 por dia civil em `America/Sao_Paulo`). São
  valores padrão sobrescritos por variáveis de ambiente, o que permite mudar
  a política sem recompilar e testar com valores específicos.
- O limite diário soma as transferências **enviadas** pela conta dentro do dia
  civil no fuso configurado (`sumOutgoingBetween` no `TransferRepository`).
  Depósitos e transferências recebidas não consomem o limite.
- A validação acontece no `TransferService`, antes de debitar as contas, dentro
  da mesma transação e da idempotência. Repetir a `Idempotency-Key` devolve o
  resultado original sem reavaliar limites.
- **Status da conta** `ACTIVE`/`FROZEN` (migration V10). A regra fica no domínio
  (`Account.debit` chama `assertNotFrozen`): conta `FROZEN` recusa saque e
  transferência enviada com `422 Account frozen`, mas continua aceitando
  depósito e transferência recebida.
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
- Ruim: o limite diário faz uma query de agregação por transferência; em
  produção valeria um índice/consulta otimizada ou contador materializado.
- Ruim: o próprio usuário consegue reativar a conta congelada; um fluxo real
  separaria bloqueio preventivo (cliente) de bloqueio administrativo.
