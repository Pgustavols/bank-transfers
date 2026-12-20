# ADR 0001 — Lock otimista (`@Version`) nas contas

## Contexto

Duas transferências podem ler o mesmo saldo ao mesmo tempo. Sem controle de
concorrência, as duas debitam e o saldo final fica errado (lost update). O
sistema precisa garantir que débito e crédito de uma transferência sejam
consistentes mesmo com requisições simultâneas.

## Decisão

Usar **lock otimista** com `@Version` na entidade `Account`. O Hibernate
incrementa `version` em cada `UPDATE` e inclui `WHERE version = ?` na
instrução. Se a linha já foi alterada, o `UPDATE` afeta zero linhas e o
Hibernate lança `OptimisticLockingFailureException`, que o
`GlobalExceptionHandler` traduz para **409 Conflict**. O handler escuta
`ConcurrencyFailureException` (tipo-pai), então deadlock e lock timeout do SQL
Server também viram 409 em vez de 500.

Como defesa em profundidade, a migration `V3` adiciona
`CHECK (balance >= 0)`: nem um bug na aplicação consegue gravar saldo negativo.

## Alternativas consideradas

- **Lock pessimista** (`SELECT ... WITH (UPDLOCK)`): simples de raciocinar,
  mas mantém a linha travada durante toda a requisição, inclusive enquanto
  espera Kafka ou serialização. Menos vazão e mais risco de deadlock.
- **Nível SERIALIZABLE**: correto, porém caro e propenso a deadlock.
- **Retry automático**: mascararia o conflito em vez de expô-lo ao cliente;
  o chamador é quem sabe se deve repetir.

## Consequências

- Bom: sem bloqueio durante a leitura; o conflito aparece só na escrita.
- Bom: o teste de concorrência com SQL Server real prova o comportamento.
- Ruim: o cliente precisa tratar `409` e decidir se repete. Com
  `Idempotency-Key` (ADR 0006) repetir é seguro.
- Ruim: em disputa alta, muitas requisições falham e precisam de retry.
