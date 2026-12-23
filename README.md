# bank-transfers

[![CI](https://github.com/Pgustavols/bank-transfers/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Pgustavols/bank-transfers/actions/workflows/ci.yml)

Sistema de transferências bancárias em microsserviços para estudar e demonstrar
boas práticas de back-end: consistência transacional, concorrência, mensageria,
segurança e containers.

O projeto está em construção seguindo o roadmap em [`CLAUDE.md`](CLAUDE.md).
A documentação completa (arquitetura, como rodar, tabela de erros e ADRs) será
escrita na Etapa 14.

## Frontend (Angular)

Com a infraestrutura e os dois serviços no ar (Compose ou `./mvnw`), suba o
dev server:

```bash
cd frontend
npm install
npm start          # http://localhost:4200
```

O login usa Authorization Code + PKCE pelo client público `minibanco-web`
(ver `docs/adr/0010-frontend-angular-pkce.md`) e o tema de login **Nexo**
(`keycloak/themes/nexo`, ver `docs/adr/0012-nexo-theme-and-ui.md`). O realm
versionado não tem usuários, mas o **registro está habilitado**: na tela do
Keycloak, use o link **Cadastre-se** para criar o seu. Se o container do
Keycloak já existia antes destas mudanças, recrie-o para montar o tema e
importar o realm novo:
`docker compose up -d --force-recreate keycloak`.

No primeiro acesso, o backend cria automaticamente a **conta única** do
usuário com o nome do token (ver `docs/adr/0011-self-service-single-account.md`).
O app tem três telas: **Minha conta** (saldo, depósito, saque e movimentações
recentes), **Transferência** (destinatário, valor, revisão e confirmação) e
**Notificações**. A transferência usa a conta logada como origem e o diretório
de contas de outros usuários como destino.

O histórico de movimentações sai de `GET /accounts/{id}/movements` (só o dono
da conta). `GET /notifications` exige token do Keycloak e devolve apenas as
notificações em que o `sub` autenticado é dono da conta de origem ou de
destino (ver `docs/adr/0013-notifications-by-owner-and-movements.md`).

## Limitações conhecidas e o que eu faria diferente

- **Crescimento das tabelas:** `outbox_event`, `account` e
  `account_movement` (account-service) e `notification` (notification-service)
  crescem sem limite; em produção precisariam de expurgo/arquivamento
  periódico.
- **Notificações legadas:** linha gravada antes da coluna de owners ficar
  disponível tem subjects nulos e não aparece para ninguém; em produção um
  backfill consultaria os serviços de origem.
- **Teste de contrato entre serviços:** não há teste que ligue o JSON escrito
  pelo `account-service` ao formato lido pelo `notification-service`; uma
  mudança de schema de um lado só seria detectada em execução. Ficou fora do
  escopo (ver `CLAUDE.md`); o ideal seria um teste de contrato (ex.: Pact ou
  Schema Registry) compartilhado entre os módulos.
- **Idempotência do consumidor:** a garantia depende do índice único
  `UNIQUE (transfer_id)` e do retry; não há limpeza das chaves processadas.
