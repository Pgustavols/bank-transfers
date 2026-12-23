# ADR 0010 — Frontend Angular com Authorization Code + PKCE e CORS restrito

> **Atualização (ADR 0012):** a interface Angular Material descrita abaixo foi
> substituída pelo shell Nexo com Reactive Forms; o tema de login passou a ser
> o tema `nexo`. As decisões de PKCE, client público, CORS e `ProblemDetail`
> continuam valendo.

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
- **Angular Material 21** com tema Material 3 (`azure-blue` gerado por
  `ng add @angular/material`): toolbar, cards de conta com saldo em destaque,
  formulários (`mat-form-field`, `mat-select`), botões com ícones e banners de
  erro/sucesso. O CSS global ficou só com layout e utilitários.
- **Renovação de token** com `setupAutomaticSilentRefresh()`: em code flow a
  biblioteca usa o `refresh_token` (sem iframe).
- **Textos em pt-BR com acentuação** e valores formatados com `LOCALE_ID`
  `pt-BR` (`R$ 150,00`).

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
- **CSS artesanal sem framework de UI:** chegou a ser a primeira versão, mas
  o visual ficou cru; Angular Material entrega componentes acessíveis e um
  tema consistente sem CSS artesanal. O custo é mais uma dependência e um
  bundle inicial maior (~448 kB contra ~329 kB), aceitável para o projeto.

## Consequências

- Bom: o SPA autentica sem segredo embutido, renova o token e mostra os erros
  reais da API; CORS fica coberto por teste de integração no `account-service`
  (preflight da origem permitida e rejeição de outra origem).
- Bom: `npm ci && npm run build` no CI valida o frontend junto com o Maven.
- Ruim: o tema e os ícones do Material dependem das fontes do Google em
  `index.html`; sem internet a tipografia cai para a fonte do sistema e os
  ícones viram texto. Em produção as fontes seriam servidas localmente.
- Ruim: o Angular ficou preso à linha 21 enquanto o Node da máquina não for
  atualizado para 22.22+; atualizar o Node é pré-requisito para o Angular 22.
- Ruim: o realm versionado continua sem usuários e o Keycloak do Compose só
  importa o client novo em um container recriado (`--force-recreate`); quem já
  tinha o container antigo precisa recriá-lo ou cadastrar o client na mão.
- Ruim: URLs da API fixas em `frontend/src/app/core/config.ts`; em produção
  virariam configuração de ambiente.
