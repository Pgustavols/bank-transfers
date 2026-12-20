# ADR 0007 — Login do Swagger UI com password flow (só em dev)

## Contexto

Os endpoints exigem Bearer JWT (ADR 0005). O Swagger UI só tinha o esquema
`http bearer`, que obriga colar o token à mão — e o token do Keycloak expira em
5 minutos, então testar virava uma sequência de copiar/colar.

## Decisão

Declarar no OpenAPI um esquema **OAuth2 com fluxo `password`**, apontando para
o endpoint de token do realm (`keycloak.token-uri`). O botão **Authorize** do
Swagger UI mostra usuário e senha, chama o Keycloak e aplica o token como
`Bearer`. O `client_id` vem de `springdoc.swagger-ui.oauth.client-id`
(`minibanco-cli`).

Como o navegador chama o Keycloak diretamente, o client precisa aceitar a
origem do Swagger: `webOrigins` inclui `http://localhost:8080` e
`http://127.0.0.1:8080`, além de `http://localhost:4200` (frontend).

**Restrito a desenvolvimento local.** Em produção o fluxo correto é
`authorization code + PKCE`, com a senha digitada apenas na tela do Keycloak.

## Alternativas consideradas

- **Colar o token manualmente** (esquema anterior): funciona, mas o token
  expira em 5 min e cada teste exige um `curl` antes.
- **Authorization code + PKCE**: mais seguro e o padrão para produção; exige
  redirect URI configurado e uma tela a mais no fluxo local.
- **Desabilitar segurança no perfil dev**: simples, mas cria um caminho que
  não existe em produção e esconde erros de autorização.

## Consequências

- Bom: um clique para autenticar; trocar de usuário é só refazer o login.
- Bom: o fluxo usa o mesmo client e o mesmo token que o frontend usará.
- Ruim: a senha do usuário trafega para o próprio Swagger UI; inaceitável
  fora de `localhost`.
- Ruim: exige CORS liberado no Keycloak para a origem do Swagger.
- Produção: trocar por authorization code + PKCE e remover o password flow.
