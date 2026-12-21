# ADR 0005 — Keycloak (OAuth2) e autorização por dono

## Contexto

A API precisa saber quem é o usuário antes de deixar consultar saldo, depositar
ou transferir. Autenticação própria (senha na tabela, sessão, JWT emitido em
casa) traz risco e trabalho que não é o foco do projeto.

## Decisão

Delegar autenticação ao **Keycloak** (`quay.io/keycloak/keycloak`, realm
`minibanco`) e tratar o `account-service` como **resource server OAuth2**: ele
valida o JWT pelo `issuer-uri` e exige `Authorization: Bearer` em todo endpoint
de negócio. Swagger e Actuator ficam públicos.

A conta guarda `owner_subject` = claim `sub` do token. Quem cria a conta é o
dono, e qualquer operação em conta de outra pessoa retorna **403**; sem token
retorna **401**. A regra vive no serviço (`Account.isOwnedBy`), não no
controller.

Em Docker o endereço público do issuer (`http://localhost:8082/...`) não é o
mesmo que o container enxerga. Por isso o `account-service` aceita
`KEYCLOAK_JWK_SET_URI` (opcional, usado no Compose como
`http://keycloak:8080/...`) para buscar as chaves públicas pelo nome interno do
Keycloak, enquanto continua validando a claim `iss` contra o issuer público.

O client `minibanco-cli` é público (sem segredo), com *direct access grants*
para o Swagger em desenvolvimento. As *web origins* incluem
`localhost:4200` (futuro frontend) e `localhost:8080` (Swagger), porque o
navegador chama o endpoint de token direto.

## Alternativas consideradas

- **Spring Authorization Server** no próprio projeto: mais controle, mais
  código e configuração; o Keycloak já entrega login, console e tokens.
- **Sessão + formulário de login**: simples, mas não demonstra OAuth2 e
  acopla a API ao navegador.
- **Validar só a assinatura sem issuer**: aceitaria tokens de outro realm;
  o `issuer-uri` amarra o token a este Keycloak.

## Consequências

- Bom: a API não guarda senha; rotação e política ficam no Keycloak.
- Bom: testes de 401 e 403 com banco real (SecurityIntegrationTest).
- Ruim: mais um container para subir e esperar no dia a dia.
- Ruim: o Keycloak local usa `start-dev` (HTTP, sem TLS); produção exige
  HTTPS, realm versionado e usuários geridos fora do JSON de import.
