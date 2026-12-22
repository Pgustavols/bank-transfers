# Nexo — frontend Angular

SPA do `bank-transfers` com Angular Material: login e **cadastro** pelo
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

O realm já tem **registro habilitado**: na tela do Keycloak, use o link
**Register** para criar um usuário. Se o container do Keycloak já existia antes
desta mudança, recrie-o para importar o realm novo:
`docker compose up -d --force-recreate keycloak`.

No primeiro acesso, o app chama `POST /accounts/me`: o backend cria a conta
única do usuário com o nome do token. Não existe tela para criar outra conta.

## Estrutura

- `src/app/core/` — configuração de OIDC/API, `AuthService`, interceptor que
  anexa o Bearer, guard de rota e tradução de `ProblemDetail`.
- `src/app/accounts/` — conta única, depósito e saque.
- `src/app/transfers/` — origem fixa na conta logada e destino escolhido no
  diretório de contas de outros usuários.
- `src/app/notifications/` — lista de transferências concluídas.
- `src/material-theme.scss` e `src/styles.css` — tema Material 3 e layout.

Detalhes das decisões em `docs/adr/0010-frontend-angular-pkce.md` e
`docs/adr/0011-self-service-single-account.md`.
