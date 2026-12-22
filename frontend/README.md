# Mini Banco — frontend Angular

SPA mínimo para o `bank-transfers` com Angular Material: login pelo Keycloak
(Authorization Code + PKCE, client público `minibanco-web`), contas, depósito,
transferência e notificações. Os erros da API (`ProblemDetail`, RFC 7807)
aparecem na tela.

## Rodar

Pré-requisitos: Node 22+, Keycloak e os dois serviços no ar (`docker compose up
-d --build` ou a infraestrutura no Compose + `./mvnw spring-boot:run`).

```bash
npm install
npm start        # http://localhost:4200
npm run build
```

O realm versionado não tem usuários: crie um no console do Keycloak
(http://localhost:8082, realm `minibanco`). Se o container do Keycloak já
existia antes da Etapa 15, recrie-o para importar o client `minibanco-web`:
`docker compose up -d --force-recreate keycloak`.

## Estrutura

- `src/app/core/` — configuração de OIDC/API, `AuthService`, interceptor que
  anexa o Bearer, guard de rota e tradução de `ProblemDetail`.
- `src/app/accounts/`, `transfers/`, `notifications/` — páginas (Material) e
  serviços HTTP, carregadas sob demanda pelas rotas.
- `src/material-theme.scss` e `src/styles.css` — tema Material 3 e layout.

Detalhes das decisões em `docs/adr/0010-frontend-angular-pkce.md`.
