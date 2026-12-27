# Nexo — frontend Angular

SPA do `bank-transfers` com a interface **Nexo** (componentes standalone e
Reactive Forms, sem Angular Material ou Tailwind): login e **cadastro** pelo
Keycloak (Authorization Code + PKCE, client público `minibanco-web`), conta
única criada automaticamente, depósito, saque, transferência e notificações.
Os erros da API (`ProblemDetail`, RFC 7807) aparecem na tela.

## Rodar

Pré-requisitos: Node 22+, Keycloak e os dois serviços no ar (`docker compose up
-d --build` ou a infraestrutura no Compose + `./mvnw spring-boot:run`).

```bash
npm install
npm start        # http://localhost:4200
npm run build
```

O realm já tem **registro habilitado** e o tema de login **Nexo**
(`keycloak/themes/nexo`). Na tela do Keycloak, use o link **Cadastre-se** para
criar um usuário. Se o container do Keycloak já existia antes destas mudanças,
recrie-o para montar o tema e importar o realm novo:
`docker compose up -d --force-recreate keycloak`.

No primeiro acesso, o app chama `POST /accounts/me`: o backend cria a conta
única do usuário com o nome do token. Não existe tela para criar outra conta.

## Estrutura

- `src/app/core/` — configuração de OIDC/API, `AuthService`, interceptor que
  anexa o Bearer, guard de rota e tradução de `ProblemDetail`.
- `src/app/dashboard/` — página logada que orquestra conta, movimentações,
  transferência e notificações e só chama a API quando o shell emite um evento.
- `src/app/nexo/` — shell visual da Nexo (`NexoShellComponent`): saldo, ações
  rápidas, movimentações recentes, formulários Reactive Forms, transferência
  por e-mail/usuário em duas etapas (com busca do titular) e central de
  notificações.
- `src/app/accounts/`, `src/app/transfers/` e `src/app/notifications/` —
  models e serviços HTTP de cada recurso.
- `src/styles.css` — estilos globais mínimos.

O tema de login fica em `keycloak/themes/nexo/login` (herda de `keycloak`,
adiciona `resources/css/nexo.css` e mensagens `pt-BR`/`en`; os templates
`template.ftl` e `login.ftl` trocam só o layout e preservam o formulário
original do Keycloak). O realm aponta `loginTheme: nexo`.

Detalhes das decisões em `docs/adr/0010-frontend-angular-pkce.md`,
`docs/adr/0011-self-service-single-account.md`,
`docs/adr/0012-nexo-theme-and-ui.md`,
`docs/adr/0013-notifications-by-owner-and-movements.md` e
`docs/adr/0015-transfer-by-key.md`.
