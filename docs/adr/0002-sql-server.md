# ADR 0002 — SQL Server 2022 como banco

## Contexto

O projeto precisa de um banco relacional com transações ACID, constraints de
verdade e suporte a concorrência — o objetivo é demonstrar consistência em
operações financeiras, não só CRUD.

## Decisão

Usar **SQL Server 2022** no Docker Compose (`mcr.microsoft.com/mssql/server`),
com schema controlado só pelo **Flyway** (`ddl-auto=validate`) e SQL o mais
próximo possível do ANSI, para não amarrar o código a detalhes do fornecedor.

Cada microsserviço tem seu próprio banco no mesmo servidor:
`minibanco` e `minibanco_notifications`. A porta fica presa em
`127.0.0.1:1433`.

## Alternativas consideradas

- **PostgreSQL**: mais leve para Testcontainers e mais comum em projetos
  pessoais; descartado por ser o banco que o autor quer praticar.
- **H2/SQLite**: não exercitam locks, deadlock e constraints como um banco
  real; o teste de concorrência perderia valor.
- **Um banco só para os dois serviços**: acoplaria os serviços pelo schema e
  quebraria a ideia de banco por serviço.

## Consequências

- Bom: constraints e locks reais nos testes de concorrência e idempotência.
- Bom: `CHECK (balance >= 0)` e índice único provam a defesa em profundidade.
- Ruim: imagem pesada (~1,5 GB), Testcontainers demoram mais no CI.
- Ruim: licença comercial em produção; fora do escopo deste projeto.
- Ruim: alguns recursos (ex.: `MERGE`, tipos JSON) são específicos; evitados
  por enquanto.
