# ADR 0006 — `Idempotency-Key` nas operações que movimentam dinheiro

## Contexto

Redes e clientes falham no meio de um POST: o cliente não sabe se o depósito
ou a transferência foi processado e tende a repetir. Sem proteção, a repetição
debita duas vezes. O `POST /transfers` também pode ser disparado duas vezes
em paralelo (retry do usuário, duas abas).

## Decisão

Exigir o header **`Idempotency-Key`** em `POST /accounts/{id}/deposits` e
`POST /transfers`. A chave é única por usuário: tabela `idempotency_record`
com `UNIQUE (owner_subject, idempotency_key)`.

O registro guarda um *fingerprint* SHA-256 da operação + corpo e o JSON da
resposta original. Chave, operação e efeito rodam na **mesma transação**:

- chave nova → executa a operação e grava o registro;
- chave repetida com o mesmo corpo → devolve a resposta original (sem
  debitar de novo);
- chave repetida com outro corpo → **409** (`IdempotencyKeyConflictException`);
- duas requisições simultâneas com a mesma chave → a constraint única decide
  a vencedora; a perdedora relê o resultado commitado e o devolve;
- chave ausente/inválida → **400**.

O `IdempotencyService` usa `TransactionTemplate` programático para capturar a
violação de unicidade fora da transação e conseguir reler o resultado.

## Alternativas consideradas

- **Só retry no cliente**: não resolve duplicidade; piora.
- **Chave global (não por usuário)**: permitiria a um usuário bloquear a chave
  de outro; e a chave é um conceito do cliente.
- **Redis com TTL**: mais uma infraestrutura e perde a atomicidade com o
  banco; o registro no banco garante "efeito e chave juntos".
- **Chave só no header sem fingerprint**: a mesma chave com outro corpo
  devolveria a resposta errada silenciosamente.

## Consequências

- Bom: repetir é seguro; o cliente pode tentar de novo com a mesma chave.
- Bom: testado com SQL Server real, inclusive repetição e corrida simultânea.
- Ruim: a tabela cresce sem limite; produção exige expiração/limpeza.
- Ruim: o corpo da resposta fica gravado em claro (dados de negócio no banco).
