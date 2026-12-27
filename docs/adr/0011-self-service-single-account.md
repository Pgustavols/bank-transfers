# ADR 0011 — Cadastro self-service, conta única e diretório de destinos

> **Nota (ADR 0015):** o diretório público `GET /accounts/directory` foi
> removido e substituído pela busca pontual por chave (`GET /accounts/lookup`).
> O cadastro self-service e a conta única continuam valendo.

## Contexto

Até a Etapa 15, qualquer usuário autenticado podia criar quantas contas
quisesse em `POST /accounts` e só enxergava as próprias. Para o produto ficar
mais próximo de um banco digital, o dono pediu:

- cadastro (criação de usuário) na própria tela de login do Keycloak;
- **uma conta por usuário**, sem botão de "criar outra conta";
- depósito **e saque** na tela da conta;
- transferência com a conta de origem fixa na conta do usuário logado e o
  destino escolhido entre as contas de todos os usuários.

## Decisão

- **Cadastro habilitado no realm** (`registrationAllowed: true`), com
  `loginWithEmailAllowed: true` e `verifyEmail: false` no ambiente local (sem
  SMTP configurado). `resetPasswordAllowed` fica `false`: o link de recuperação
  não teria como enviar e-mail e viraria um beco sem saída. O Keycloak mostra
  o link **Register** na tela de login e cria o usuário; o app não tem tela de
  cadastro própria.
- **Conta única criada automaticamente** em `POST /accounts/me`:
  - é idempotente: se já existe, devolve a mesma conta;
  - o titular vem do token (`name`; fallback `given_name`/`family_name`,
    `preferred_username` e por fim o `sub`), nunca do body;
  - a transação usa `Isolation.SERIALIZABLE` e lock pessimista na leitura
    (`PESSIMISTIC_WRITE`, que o Hibernate traduz para `WITH (UPDLOCK)` no SQL
    Server) sobre o índice `idx_account_owner_subject` (V4): dois primeiros
    acessos simultâneos serializam na leitura e o segundo encontra a conta
    criada pelo primeiro, em vez de duplicar ou dar deadlock;
  - `POST /accounts` foi removido: usuário logado não escolhe titular nem
    abre outra conta. Dados antigos com mais de uma conta para o mesmo
    subject continuam no banco; a API usa a mais antiga.
- **Saque** em `POST /accounts/{id}/withdrawals`, com `Idempotency-Key` e a
  mesma regra de saldo do domínio (`Account.debit`), devolvendo **422** para
  saldo insuficiente.
- **Diretório de destinos** em `GET /accounts/directory`: devolve apenas
  `id` e `holderName` das contas de **outros** usuários. Saldo e
  `owner_subject` não saem; a transferência continua validando que a origem
  pertence a quem está autenticado.
- **Frontend**: a tela "Minha conta" só mostra a conta e os formulários de
  depósito/saque; a tela de transferência exibe a origem fixa e um select com
  o diretório de destinos. `POST /accounts/me` é chamado no carregamento das
  duas telas, então o usuário recém-cadastrado já cai com conta criada.

## Alternativas consideradas

- **Tela única de "abrir conta" após o cadastro:** mais explícita, porém mais
  uma tela e um estado "usuário sem conta" para tratar. A criação automática
  elimina esse estado e mantém o fluxo de login curto.
- **Manter `POST /accounts` e só esconder o botão:** não atende ao requisito;
  qualquer cliente poderia criar contas extras.
- **Constraint `UNIQUE (owner_subject)`:** seria a defesa em profundidade
  ideal, mas o banco de desenvolvimento já tem contas antigas com o mesmo
  subject (de execuções anteriores) e a migration falharia. Ficou o
  `SERIALIZABLE` + índice; em um banco limpo, a unique constraint é o próximo
  passo natural.
- **Criar conta para todo usuário do Keycloak via Admin API:** exigiria o
  `account-service` falar com a Admin API e guardar credencial de admin;
  desnecessário para o escopo. A conta nasce no primeiro acesso do usuário.
- **Listar todas as contas com saldo no destino:** vazaria saldo de terceiros;
  id + titular é suficiente para escolher o destino.

## Consequências

- Bom: cadastro e conta única sem tela extra; o nome do titular não depende
  do cliente; saque reaproveita a idempotência e as regras de saldo.
- Bom: o diretório limita a exposição a id e nome, e a origem da transferência
  continua presa ao `sub` do token (403 para conta de outra pessoa).
- Ruim: contas antigas de um mesmo subject ficam inacessíveis pela UI (a API
  devolve a mais antiga); um banco de desenvolvimento limpo evita confusão.
- Ruim: o diretório revela os nomes dos titulares para qualquer usuário
  autenticado; é o trade-off aceito para permitir transferência entre pessoas.
- Ruim: sem `UNIQUE (owner_subject)`, a garantia de conta única depende do
  isolamento `SERIALIZABLE` e do lock pessimista no provisionamento; vale
  revisar ao limpar dados antigos (a constraint única é o próximo passo).
