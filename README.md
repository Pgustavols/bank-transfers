# bank-transfers

[![CI](https://github.com/Pgustavols/bank-transfers/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Pgustavols/bank-transfers/actions/workflows/ci.yml)

Sistema de transferências bancárias em microsserviços para estudar e demonstrar
boas práticas de back-end: **consistência transacional, concorrência,
mensageria, segurança e containers**.

O projeto tem dois microsserviços Spring Boot que se comunicam por eventos no
Kafka, um frontend Angular com a interface **Nexo**, Keycloak para autenticação
OAuth2/OIDC, SQL Server como banco e deploy local via **Docker Compose** ou
**Kubernetes (kind)**. O foco é aprender e mostrar o porquê de cada decisão —
os trade-offs estão registrados nos [ADRs](docs/adr/README.md).

## Arquitetura

```text
┌──────────────────┐   Authorization Code + PKCE   ┌──────────────────┐
│  Angular :4200   │ ────────────────────────────▶ │ Keycloak :8082   │
│  interface Nexo  │ ◀──── access_token (JWT) ──── │ realm minibanco  │
└────────┬─────────┘                               └────────┬─────────┘
         │ Bearer JWT (CORS só para localhost:4200)         │ issuer / JWKS
         │                                                  │
         ├───────────────────────────┐                      │
         ▼                           ▼                      │
┌──────────────────────┐   ┌──────────────────────────┐    │
│ account-service      │   │ notification-service     │◀───┘
│ :8080                │   │ :8081                    │
│ contas, saldo,       │   │ GET /notifications       │
│ depósito, saque,     │   │ (só do usuário logado)   │
│ transferência,       │   └────────────▲─────────────┘
│ extrato, busca chave │                │
└──────┬───────┬───────┘                │
       │       │ outbox_event           │ transfer-completed
       ▼       └────────▶ Kafka :9092 ─┘ (retry com backoff → DLT)
┌──────────────────────┐
│ SQL Server           │  minibanco             (account-service)
│ :1433                │  minibanco_notifications (notification-service)
└──────────────────────┘
```

**Fluxo de uma transferência:**

1. O Angular obtém um JWT do Keycloak (client público `minibanco-web`) e o
   envia como `Authorization: Bearer` para os dois serviços.
2. `POST /transfers` valida o dono da conta de origem, debita a origem e
   credita o destino **na mesma transação**, grava as duas movimentações, a
   transferência e um registro em `outbox_event`.
3. O `OutboxPublisher` publica o evento `transfer-completed` no Kafka. Se o
   broker cair, o registro continua pendente e é reenviado no próximo ciclo
   (entrega **at-least-once**).
4. O `notification-service` consome o evento, grava a notificação de forma
   **idempotente** (`UNIQUE (transfer_id)`) e tenta de novo com backoff
   exponencial (0/1); após 3 tentativas vai para `transfer-completed-dlt`.
5. `GET /notifications` devolve apenas as notificações em que o `sub` do token
   é dono da conta de origem ou de destino.

## Stack

| Camada | Tecnologia |
|---|---|
| Backend | Java 21, Spring Boot 4.2 (Web, Data JPA, Validation, Actuator, Security OAuth2 Resource Server), Maven Wrapper |
| Banco | SQL Server 2022 + Flyway (`ddl-auto=validate`) |
| Cache | Caffeine (cache local de contas/saldo na JVM do `account-service`) |
| Mensageria | Kafka 4.4 em modo KRaft |
| Autenticação | Keycloak 26.4 (realm `minibanco`) |
| Documentação da API | springdoc-openapi (Swagger UI) |
| Frontend | Angular 21 standalone, Reactive Forms, Authorization Code + PKCE (`angular-oauth2-oidc`), tema de login Nexo |
| Testes | JUnit Jupiter, Mockito, Testcontainers (SQL Server e Kafka) |
| Infra | Docker multi-stage, Docker Compose, Kubernetes local (kind) |
| CI | GitHub Actions (`./mvnw verify` nos dois serviços e build do Angular) |

## Funcionalidades

- **Conta única por usuário:** `POST /accounts/me` é idempotente e cria a conta
  com saldo zero no primeiro acesso; o titular vem do token (`name`), nunca do
  corpo. Não existe endpoint para criar outra conta.
- **Cadastro self-service:** o realm tem `registrationAllowed=true`; o usuário
  cria a conta pelo link **Cadastre-se** na tela de login do Keycloak.
- **Depósito, saque e transferência** com valores em `BigDecimal`, lock
  otimista (`@Version`) nas contas e `Idempotency-Key` obrigatória nos POSTs
  que movimentam dinheiro.
- **Autorização por dono:** operar ou consultar a conta de outra pessoa
  devolve `403`.
- **Cache local de saldo (Caffeine):** `POST /accounts/me` e `GET /accounts/{id}`
  leem o saldo do cache na JVM; depósito, saque e transferência invalidam as
  contas afetadas depois do commit (ADR 0014).
- **Movimentações recentes:** `GET /accounts/{id}/movements` lista as 10
  últimas entradas e saídas da conta.
- **Destinatário por chave:** cada conta recebe a chave de transferência
  (`email` ou, sem ele, `preferred_username` do token, normalizada em
  minúsculas). `GET /accounts/lookup?key=...` busca pontualmente uma conta de
  outro usuário e devolve apenas `id` e `holderName`; chave inexistente dá
  `404` e a própria conta dá `422`. Não existe listagem pública de contas.
- **Notificações por usuário:** `GET /notifications` exige token e filtra pelo
  dono no servidor.
- **Três telas no frontend:** **Minha conta** (saldo, ações rápidas, depósito,
  saque e movimentações recentes), **Transferência** (e-mail ou usuário do
  destinatário, valor e revisão com o nome do titular) e **Notificações**.
  Erros da API (`ProblemDetail`) são exibidos na tela.

## Como rodar

### Pré-requisitos

- Docker (com Compose) — obrigatório para SQL Server, Kafka, Keycloak e para os
  testes de integração com Testcontainers
- Java 21 (ou o JDK configurado para o Maven Wrapper) — só para rodar os
  serviços fora de containers
- Node 22+ — só para o frontend
- Opcional: `kind` e `kubectl` para Kubernetes local

No Windows, troque `./mvnw` por `.\mvnw.cmd`.

### 1. Configurar o `.env`

O repositório não contém segredos. Copie o exemplo e preencha com valores
locais (o `.env` é ignorado pelo Git):

```bash
cp .env.example .env
```

Variáveis usadas:

| Variável | Obrigatória | Uso |
|---|---|---|
| `MSSQL_SA_PASSWORD` | sim | senha do `sa` no SQL Server, usada pelo Compose, pelos serviços e pelos testes locais |
| `KEYCLOAK_ADMIN_USERNAME` / `KEYCLOAK_ADMIN_PASSWORD` | sim (Compose/K8s) | usuário admin do console do Keycloak |
| `DB_URL`, `NOTIFICATION_DB_URL`, `DB_USERNAME` | não | sobrescrevem as URLs/padrões dos bancos (os serviços já usam `localhost:1433` por padrão) |
| `KAFKA_BOOTSTRAP_SERVERS` | não | padrão `localhost:9092` |
| `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI`, `KEYCLOAK_TOKEN_URI` | não | padrões apontam para `http://localhost:8082/realms/minibanco`; no Compose/K8s o JWK set usa o DNS interno |
| `CORS_ALLOWED_ORIGINS` | não | padrão `http://localhost:4200`; nunca use `*` |
| `ACCOUNT_CACHE_MAX_SIZE`, `ACCOUNT_CACHE_TTL_SECONDS` | não | cache local Caffeine do `account-service`: padrões `1000` contas e `60` segundos |

### 2. Aplicação completa no Docker Compose

Sobe SQL Server, criação dos bancos, Kafka, Keycloak, `account-service` e
`notification-service` respeitando os healthchecks:

```bash
docker compose up -d --build
docker compose ps
```

Serviços e portas (presas a `127.0.0.1`):

| Serviço | URL |
|---|---|
| Frontend (dev server local, passo 3) | http://localhost:4200 |
| account-service | http://localhost:8080 |
| notification-service | http://localhost:8081 |
| Keycloak (realm `minibanco`) | http://localhost:8082 |
| SQL Server | `localhost:1433` |
| Kafka | `localhost:9092` |

O frontend roda fora do Compose, com `npm start`. Para o cadastro/login, use o
realm `minibanco`; o tema de login Nexo é montado de `keycloak/themes/nexo`.
Os usuários do Keycloak ficam no volume `keycloak-data` e sobrevivem a
recriações do container e a `docker compose down` sem `-v`. Se o container já
existia antes de mudanças de tema/realm ou da criação do volume, recrie-o uma
vez:

```bash
docker compose up -d --force-recreate keycloak
```

Esse primeiro start com o volume ainda começa vazio: se você vinha de um
container sem volume, os usuários anteriores já se perderam e é preciso
cadastrar de novo. Depois que o volume existe, mudanças futuras no JSON do
realm não são reaplicadas pelo `--import-realm` (ele ignora realm existente);
para resetar realm e usuários, remova o volume com `docker compose down -v`.

Para parar tudo: `docker compose down` (adicione `-v` se quiser apagar também
os volumes do SQL Server e do Keycloak, incluindo usuários).

### 3. Desenvolvimento local (sem containers para os apps Java)

Suba só a infraestrutura — o `sqlserver-init` cria os bancos `minibanco` e
`minibanco_notifications` de forma idempotente e termina:

```bash
docker compose up -d sqlserver sqlserver-init kafka keycloak
```

Em três terminais:

```bash
# account-service (:8080)
cd account-service
./mvnw spring-boot:run

# notification-service (:8081)
cd notification-service
./mvnw spring-boot:run

# frontend (:4200)
cd frontend
npm install
npm start
```

Health checks:

```bash
curl http://localhost:8080/actuator/health
curl http://localhost:8081/actuator/health
```

### 4. Kubernetes local (kind)

O passo a passo completo está em [`k8s/README.md`](k8s/README.md): criação do
cluster com `kind`, build e carga das imagens, Secret a partir do `.env`,
ConfigMap do realm, aplicação dos manifestos, port-forwards e validação das
sondas de liveness/readiness do Actuator.

### 5. Testes e build

Docker precisa estar rodando: os testes de integração sobem SQL Server e Kafka
efêmeros via Testcontainers (a primeira execução baixa as imagens).

```bash
# account-service
cd account-service
./mvnw test
./mvnw clean verify

# notification-service
cd notification-service
./mvnw test
./mvnw clean verify

# frontend
cd frontend
npm run build
```

Os testes cobrem, com banco real quando necessário: regras de negócio
(unitários com Mockito), concorrência (duas transferências simultâneas → uma
concluída, um `409`, saldo íntegro), idempotência (repetição e requisições
simultâneas), segurança (sem token → `401`; conta de outrem → `403`), fluxo
Kafka/outbox/notificação, retry/DLT, isolamento das notificações por usuário e
cache de saldo (acerto, `403` no acerto e invalidação em depósito, saque e
transferência).

## API

**Bases:** `account-service` em `http://localhost:8080`,
`notification-service` em `http://localhost:8081`.

**Autenticação:** todas as rotas exigem `Authorization: Bearer <jwt>` do
Keycloak, exceto `/actuator/health/**` e a documentação do Swagger. O token é
validado como resource server (`issuer` + chaves públicas do Keycloak).

**Erros:** respostas de erro seguem `application/problem+json`
(`ProblemDetail`, RFC 7807) com `type`, `title`, `status`, `detail` e
`instance`, além de propriedades específicas quando faz sentido.

### account-service

| Método | Rota | Descrição |
|---|---|---|
| `POST` | `/accounts/me` | Abre ou devolve a conta única do usuário autenticado (idempotente) |
| `GET` | `/accounts` | Lista apenas as contas do usuário autenticado |
| `GET` | `/accounts/{id}` | Busca a conta do usuário (`403` para conta de outra pessoa) |
| `GET` | `/accounts/{id}/movements` | Últimas 10 movimentações da conta, mais recentes primeiro |
| `GET` | `/accounts/lookup?key=...` | Busca pontual de destinatário por e-mail/usuário (`id` + `holderName`); `404` se não existir, `422` para a própria conta |
| `POST` | `/accounts/{id}/deposits` | Deposita `amount`; exige `Idempotency-Key` |
| `POST` | `/accounts/{id}/withdrawals` | Saca `amount`; exige `Idempotency-Key` |
| `POST` | `/transfers` | Transfere `amount` de `fromAccountId` para `toAccountId`; exige `Idempotency-Key` |
| `GET` | `/actuator/health` | Health check (liveness/readiness em `/actuator/health/liveness` e `/readiness`) |
| `GET` | `/swagger-ui.html` | Swagger UI (login de desenvolvimento via client `minibanco-cli`) |

**`Idempotency-Key`:** header obrigatório nos POSTs de depósito, saque e
transferência. É única por usuário (`owner_subject`), tem até 255 caracteres e
é gravada na mesma transação da operação. Repetir a mesma chave com o mesmo
corpo devolve o resultado original sem movimentar o saldo de novo; reutilizá-la
com outro corpo/endpoint devolve `409`. No caso de duas requisições simultâneas
com a mesma chave, a constraint única do banco decide a vencedora e a perdedora
lê o resultado já commitado.

**Corpos e respostas principais:**

- `POST /accounts/{id}/deposits` e `POST /accounts/{id}/withdrawals`
  - corpo: `{"amount": 100.00}`
  - resposta `200`: `AccountResponse` (`id`, `holderName`, `ownerSubject`,
    `balance`, `createdAt`)
- `POST /transfers`
  - corpo: `{"fromAccountId": 1, "toAccountId": 2, "amount": 30.00}`
  - resposta `201`: `TransferResponse` (`id`, `fromAccountId`,
    `toAccountId`, `amount`, `createdAt`)
- `GET /accounts/{id}/movements`
  - resposta `200`: lista de `MovementResponse` (`id`, `type`, `amount`,
    `counterpartyAccountId`, `counterpartyName`, `createdAt`), com `type` em
    `DEPOSIT`, `WITHDRAWAL`, `TRANSFER_OUT`, `TRANSFER_IN`
- `GET /accounts/lookup?key=...`
  - resposta `200`: `{"id": 2, "holderName": "..."}`
  - `400` chave vazia, `404` nenhuma conta com a chave, `422` própria conta

### notification-service

| Método | Rota | Descrição |
|---|---|---|
| `GET` | `/notifications` | Notificações em que o usuário autenticado é dono da conta de origem ou destino |
| `GET` | `/actuator/health` | Health check (liveness/readiness em `/actuator/health/liveness` e `/readiness`) |

`NotificationResponse`: `id`, `transferId`, `fromAccountId`, `toAccountId`,
`amount`, `occurredAt`, `receivedAt`.

### Exemplo de uso com `curl`

Crie um usuário pelo cadastro do Keycloak (ou pelo console em
`http://localhost:8082`). Para automação/desenvolvimento, o client público
`minibanco-cli` aceita password flow; o app usa `minibanco-web` com PKCE.

```bash
# token de desenvolvimento (substitua usuário e senha)
TOKEN=$(curl -s -X POST http://localhost:8082/realms/minibanco/protocol/openid-connect/token \
  -d grant_type=password -d client_id=minibanco-cli \
  -d username=SEU_USUARIO -d password=SUA_SENHA | jq -r .access_token)

# conta única (criada no primeiro acesso; anote o id devolvido)
curl -X POST http://localhost:8080/accounts/me -H "Authorization: Bearer $TOKEN"

# depósito
curl -X POST http://localhost:8080/accounts/1/deposits \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: dep-2026-0001" \
  -H "Content-Type: application/json" \
  -d '{"amount":250.00}'

# busca pontual do destinatário pela chave (e-mail ou username); anote o id
curl "http://localhost:8080/accounts/lookup?key=maria@exemplo.com" \
  -H "Authorization: Bearer $TOKEN"

# transferência de 100.00 para a conta 2
curl -X POST http://localhost:8080/transfers \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: trf-2026-0001" \
  -H "Content-Type: application/json" \
  -d '{"fromAccountId":1,"toAccountId":2,"amount":100.00}'

# movimentações e notificações do usuário
curl http://localhost:8080/accounts/1/movements -H "Authorization: Bearer $TOKEN"
curl http://localhost:8081/notifications -H "Authorization: Bearer $TOKEN"
```

## Tabela de erros

Todos os erros saem em `ProblemDetail` (RFC 7807). Exemplos de propriedades
extras: `errors` (mapa campo → mensagem em erros de validação), `accountId`,
`balance` e `requestedAmount` (saldo insuficiente).

| Status | `title` / situação | Quando acontece |
|---|---|---|
| `400` | `Invalid request` | Bean Validation falhou (`amount` ausente, `<= 0` ou com mais de 2 casas; campos obrigatórios ausentes) ou JSON malformado |
| `400` | `Invalid idempotency key` | `Idempotency-Key` ausente, em branco ou com mais de 255 caracteres em depósito, saque ou transferência |
| `400` | `Invalid transfer key` | `key` ausente ou em branco em `GET /accounts/lookup` |
| `401` | `Unauthorized` | Token ausente, expirado ou inválido (header `WWW-Authenticate: Bearer`) |
| `403` | `Forbidden` | Conta de outra pessoa em `GET`, movimentações, depósito, saque ou origem da transferência |
| `404` | `Account not found` | Conta de origem/destino ou `id` informado não existe |
| `404` | `Recipient not found` | Nenhuma conta tem a chave informada em `GET /accounts/lookup` |
| `409` | `Concurrent modification` | Lock otimista (`@Version`) detectou que outra operação alterou a conta; basta tentar de novo |
| `409` | `Idempotency key conflict` | Mesma `Idempotency-Key` reutilizada com outro corpo/endpoint |
| `422` | `Insufficient funds` | Saldo menor que o valor do saque ou da transferência (inclui `balance` e `requestedAmount`) |
| `422` | `Invalid transfer` | `fromAccountId` igual a `toAccountId` ou busca pela própria chave em `GET /accounts/lookup` |

## Decisões de arquitetura (ADRs)

Todas as decisões relevantes estão em [`docs/adr/`](docs/adr/README.md), uma
por arquivo, com contexto, decisão e trade-offs:

- **Consistência:** lock otimista (`@Version`) nas contas (ADR 0001), saldo
  direto na conta em vez de ledger de dupla entrada (ADR 0003) e idempotência
  por chave nos POSTs que movimentam dinheiro (ADR 0006).
- **Banco e mensageria:** SQL Server (ADR 0002), Kafka para notificações com
  outbox transacional (ADR 0004), consumidor idempotente com retry e DLT
  (Etapa 11).
- **Segurança:** Keycloak/OAuth2 com autorização por dono (ADR 0005), login do
  Swagger por password flow só em desenvolvimento (ADR 0007), frontend com
  Authorization Code + PKCE e CORS restrito (ADR 0010).
- **Produto:** conta única self-service (ADR 0011), transferência por chave
  com busca pontual de destinatário (ADR 0015), tema Nexo e shell Angular
  (ADR 0012), notificações filtradas pelo dono e histórico de movimentações
  (ADR 0013).
- **Desempenho:** cache local de saldo com Caffeine e invalidação nas escritas
  (ADR 0014).
- **Infra:** imagens multi-stage e Compose (ADR 0008), Kubernetes local com
  sondas do Actuator (ADR 0009).

## Estrutura do repositório

```text
bank-transfers/
├── account-service/        # API de contas, saldo, movimentações e transferências
│   └── src/main/resources/db/migration/   # Flyway V1..V8
├── notification-service/   # consumidor Kafka e GET /notifications
│   └── src/main/resources/db/migration/   # Flyway V1..V3
├── frontend/               # SPA Angular 21 com a interface Nexo
├── keycloak/               # realm minibanco + tema de login Nexo
├── k8s/                    # manifestos Kubernetes (kind) + README
├── docs/adr/               # Architecture Decision Records
├── docker-compose.yml
├── .env.example
├── CLAUDE.md               # convenções e roadmap
└── README.md
```

## Frontend (Angular)

O app tem três telas: **Minha conta** (saldo, depósito, saque e movimentações
recentes), **Transferência** (destinatário, valor, revisão e confirmação) e
**Notificações**. A transferência usa a conta logada como origem e busca o
destinatário por e-mail ou usuário antes de mostrar a revisão com o nome do
titular. Detalhes de estrutura e scripts em
[`frontend/README.md`](frontend/README.md).

O login usa Authorization Code + PKCE pelo client público `minibanco-web`
(`docs/adr/0010-frontend-angular-pkce.md`) e o tema de login **Nexo**
(`keycloak/themes/nexo`, `docs/adr/0012-nexo-theme-and-ui.md`). O realm
versionado não tem usuários, mas o **registro está habilitado**: na tela do
Keycloak, use o link **Cadastre-se** para criar o seu. Se o container do
Keycloak já existia antes destas mudanças, recrie-o para montar o tema e
importar o realm novo:
`docker compose up -d --force-recreate keycloak` (os usuários já cadastrados
ficam no volume `keycloak-data`; se o container antigo não usava volume, será
preciso cadastrar novamente uma vez).

No primeiro acesso, o backend cria automaticamente a **conta única** do
usuário com o nome do token (ver `docs/adr/0011-self-service-single-account.md`).
O histórico de movimentações sai de `GET /accounts/{id}/movements` (só o dono
da conta). `GET /notifications` exige token do Keycloak e devolve apenas as
notificações em que o `sub` autenticado é dono da conta de origem ou de destino
(ver `docs/adr/0013-notifications-by-owner-and-movements.md`).

## Limitações conhecidas e o que eu faria diferente

- **Ledger de dupla entrada:** o saldo fica direto na conta e as movimentações
  são um histórico simples. Em um banco real, eu usaria um ledger de dupla
  entrada (lançamentos imutáveis com partidas dobradas), conciliação e
  fechamento diário; aqui foi escolha deliberada de escopo (ADR 0003).
- **Job de reconciliação:** não há processo periódico comparando saldo,
  lançamentos, transferências e eventos para detectar divergências.
- **Correlation id e observabilidade:** não há correlation id propagado entre
  HTTP, Kafka e banco nem métricas avançadas (latência por endpoint, taxa de
  retry/DLT, filas do outbox). O Actuator expõe apenas health/info; em produção
  entrariam Micrometer/Prometheus, tracing distribuído e alertas.
- **Crescimento das tabelas:** `outbox_event`, `account` e
  `account_movement` (account-service) e `notification` (notification-service)
  crescem sem limite; em produção precisariam de expurgo/arquivamento
  periódico.
- **Notificações legadas:** linha gravada antes da coluna de owners ficar
  disponível tem subjects nulos e não aparece para ninguém; em produção um
  backfill consultaria os serviços de origem.
- **Teste de contrato entre serviços:** não há teste que ligue o JSON escrito
  pelo `account-service` ao formato lido pelo `notification-service`; uma
  mudança de schema de um lado só seria detectada em execução. O ideal seria um
  teste de contrato (ex.: Pact ou Schema Registry) compartilhado entre os
  módulos.
- **Idempotência do consumidor:** a garantia depende do índice único
  `UNIQUE (transfer_id)` e do retry; não há limpeza das chaves processadas.
- **Cache local por instância:** o saldo fica em cache Caffeine na JVM do
  `account-service` por até 60 segundos e é invalidado nas escritas (ADR 0014),
  mas cada réplica teria sua própria cópia; com escala horizontal seria preciso
  um cache distribuído (Redis) ou invalidação entre instâncias. Além disso, um
  caminho novo de escrita que esqueça de invalidar serviria saldo defasado até
  o TTL expirar.
- **GIF do fluxo:** a demonstração visual do fluxo no README ainda está
  pendente.
