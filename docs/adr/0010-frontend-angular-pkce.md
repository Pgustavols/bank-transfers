# ADR 0010 — Frontend Angular com Authorization Code + PKCE e CORS restrito

## Contexto

A Etapa 15 pede um frontend Angular mínimo: login pelo Keycloak, contas,
depósito, transferência (mostrando os erros `ProblemDetail` da API) e lista de
notificações. O Angular roda em outra origem (`http://localhost:4200`) e o
browser só entrega a resposta da API se o servidor responder os cabeçalhos de
CORS. Também era preciso escolher como o SPA obtém o token do Keycloak sem
guardar segredo no código.

## Decisão

- **Authorization Code + PKCE** com `angular-oauth2-oidc@21`, usando o
  `responseType: 'code'` e `requireHttps: false` só porque o Keycloak local é
  HTTP. É o fluxo recomendado para SPA: o app nunca vê a senha, o code é
  trocado direto do browser por token e o PKCE (`S256`) protege contra
  interceptação do code.
- **Client público `minibanco-web`** no realm, separado do `minibanco-cli` do
  Swagger: `publicClient` com `standardFlowEnabled`, `directAccessGrantsEnabled`
  desligado e `pkce.code.challenge.method: S256`. Redirect e pós-logout
  restritos a `http://localhost:4200/*`.
- **`angular-oauth2-oidc` na versão 21** acompanhando o Angular 21: o Node
  instalado é 22.17 e o CLI mais novo do Angular exige Node ≥ 22.22.
- **CORS restrito ao dev server** nos dois serviços
  (`app.cors.allowed-origins=${CORS_ALLOWED_ORIGINS:http://localhost:4200}`):
  - `account-service`: `CorsConfigurationSource` com origem explícita
    (nunca `*`), métodos `GET, POST, OPTIONS` e headers `Authorization`,
    `Content-Type`, `Idempotency-Key`, habilitado na cadeia do Spring Security
    com `.cors(withDefaults())` (o preflight `OPTIONS` não precisa de token);
  - `notification-service`: `WebMvcConfigurer` com a mesma origem e apenas
    `GET, OPTIONS`.
- **Interceptor HTTP** anexa `Authorization: Bearer <token>` em toda chamada;
  os serviços geram `Idempotency-Key` com `crypto.randomUUID()` em cada
  depósito/transferência.
- **`ProblemDetail` exibido ao usuário:** `describeError` lê `status`, `title`
  e `detail` do corpo RFC 7807 e mostra, por exemplo, `422 Insufficient
  funds: ...` em vez do erro genérico do `HttpClient`.
- **Páginas mínimas com rotas lazy e guard:** contas, transferência e
  notificações são componentes standalone carregados sob demanda; o guard
  exige `hasValidAccessToken()`. O bootstrap (`provideAppInitializer`) carrega
  o discovery e troca o `?code` antes da primeira navegação.
- **Sem framework de UI:** CSS simples para o foco ficar no fluxo OAuth e na
  integração com a API.
- **Renovação de token** com `setupAutomaticSilentRefresh()`: em code flow a
  biblioteca usa o `refresh_token` (sem iframe).

## Alternativas consideradas

- **Password flow no Angular:** mais simples e reaproveitaria o
  `minibanco-cli`, mas o app manipularia a senha do usuário e exige direct
  access grants — aceitável só para o Swagger em dev, não para um SPA.
- **OIDC implementado na mão:** didático, porém muito mais código e risco de
  erro em state/nonce/PKCE/refresh; a lib é o padrão de mercado.
- **Proxy do dev server (`proxy.conf.json`) em vez de CORS:** evitaria CORS no
  browser, mas esconderia o problema que existiria em produção com o front
  servido de outra origem; o roadmap pede CORS no Spring.
- **`*` no CORS:** inseguro e incompatível com credenciais; a origem do
  frontend é conhecida e fica configurável por variável de ambiente.
- **Angular Material:** mais bonito, porém mais uma dependência e mais peso
  para um frontend didático; CSS simples resolve.

## Consequências

- Bom: o SPA autentica sem segredo embutido, renova o token e mostra os erros
  reais da API; CORS fica coberto por teste de integração no `account-service`
  (preflight da origem permitida e rejeição de outra origem).
- Bom: `npm ci && npm run build` no CI valida o frontend junto com o Maven.
- Ruim: o Angular ficou preso à linha 21 enquanto o Node da máquina não for
  atualizado para 22.22+; atualizar o Node é pré-requisito para o Angular 22.
- Ruim: o realm versionado continua sem usuários e o Keycloak do Compose só
  importa o client novo em um container recriado (`--force-recreate`); quem já
  tinha o container antigo precisa recriá-lo ou cadastrar o client na mão.
- Ruim: URLs da API fixas em `frontend/src/app/core/config.ts`; em produção
  virariam configuração de ambiente.
