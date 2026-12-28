# CLAUDE.md

Este arquivo orienta agentes de IA (como o Claude Code) a trabalhar neste repositório.

## Sobre o projeto

**bank-transfers** é um sistema de transferências bancárias em microsserviços, construído para estudar e demonstrar boas práticas de back-end num domínio financeiro: consistência transacional, concorrência, mensageria, segurança e containers. O objetivo principal é **aprender e demonstrar** essas técnicas, não só entregar funcionalidades.

Dois microsserviços, que se comunicam por eventos, e um frontend:

- **account-service**: API REST para contas, saldo e transferências bancárias.
- **notification-service** (Etapa 8): consome do Kafka os eventos de transferência concluída, registra as notificações e as expõe em `GET /notifications` (usado pelo frontend).
- **frontend** (Etapa 15, depois do README): Angular mínimo consumindo a API.

## Stack

- Java 21, Maven (usar sempre o wrapper `./mvnw`)
- Spring Boot 4.2 (Web, Data JPA, Validation, Actuator, Security OAuth2 Resource Server)
- SQL Server 2022 + Flyway para migrations
- Kafka (mensageria entre os serviços)
- Keycloak (OAuth2/OIDC)
- Caffeine (cache de saldo, opcional)
- springdoc-openapi (OpenAPI/Swagger UI)
- JUnit (Jupiter) + Mockito + Testcontainers (testes)
- Docker, Docker Compose e Kubernetes local (kind ou minikube)
- Angular + TypeScript (frontend mínimo, Etapa 15)
- Git com Conventional Commits e GitHub Actions (CI com `./mvnw verify`)

## Estrutura planejada do repositório

```
bank-transfers/
├── account-service/       # API REST de contas e transferências (Etapas 1–8)
├── notification-service/  # consome transfer-completed e expõe GET /notifications (Etapa 8)
├── frontend/              # Angular (Etapa 15)
├── k8s/                   # manifestos Kubernetes (Etapa 13)
├── .github/workflows/     # CI no GitHub Actions
├── docker-compose.yml
├── CLAUDE.md
└── README.md              # mínimo (Etapa 7); completo na Etapa 14
```

> Nomes herdados do início do projeto: pacote base `com.minibanco`, database `minibanco` e container `minibanco-sqlserver`. Não precisam seguir o nome do repositório; não renomear sem necessidade.

## Comandos úteis

```bash
# Primeira vez: criar o .env a partir do exemplo e preencher as senhas
cp .env.example .env

# Aplicacao completa em containers (Etapa 12): build + SQL Server + Kafka +
# Keycloak + account-service + notification-service, respeitando healthchecks.
docker compose up -d --build
docker compose ps
docker compose down

# So a infraestrutura, para rodar os servicos na maquina via ./mvnw:
# O sqlserver-init cria os dois bancos (minibanco e minibanco_notifications)
# de forma idempotente e sai; os apps locais usam localhost:1433/9092/8082.
docker compose up -d sqlserver sqlserver-init kafka keycloak

# Aplicação (dentro de account-service/ ou notification-service/)
# Testes de integração sobem SQL Server e Kafka efêmeros via Testcontainers;
# Docker precisa estar rodando e a primeira execução baixa as imagens.
./mvnw spring-boot:run
./mvnw test
./mvnw clean verify

# Health checks
curl http://localhost:8080/actuator/health   # account-service
curl http://localhost:8081/actuator/health   # notification-service
curl http://localhost:8081/notifications

# Kubernetes local com kind (Etapa 13): passos completos em k8s/README.md
kind create cluster --config k8s/kind/cluster.yaml
docker compose build account-service notification-service
kind load docker-image minibanco/account-service:local minibanco/notification-service:local --name minibanco
# criar o namespace/Secret a partir do .env e o ConfigMap do realm, depois:
kubectl apply -f k8s/
kubectl -n minibanco wait --for=condition=complete job/sqlserver-init --timeout=300s
kubectl -n minibanco get pods
# acesso: kubectl -n minibanco port-forward svc/account-service 8080:8080 (idem 8081 e 8082)
# sondas: /actuator/health/liveness e /actuator/health/readiness
kind delete cluster --name minibanco

# Frontend Angular (Etapa 15): http://localhost:4200
# Precisa do Keycloak (para o login) e dos dois servicos em 8080/8081.
# O login usa o client publico minibanco-web (Authorization Code + PKCE).
cd frontend
npm install
npm start
npm run build
```

## Convenções de código

- **Arquitetura em camadas:** `controller` → `service` → `repository`, com regras de domínio nas entidades (ex.: `Account.debit`). Regras de negócio ficam no domínio/serviço, nunca no controller.
- **Injeção por construtor**, sem `@Autowired` em campos.
- **DTOs** (preferir `record`) na entrada e saída da API. Nunca expor entidades JPA nos endpoints.
- **Dinheiro sempre em `BigDecimal`**, nunca `double` ou `float`.
- **Transações** com `@Transactional` na camada de serviço. Transferência debita e credita na mesma transação.
- **Concorrência:** usar lock otimista (`@Version`) nas contas para evitar saldo inconsistente.
- **Idempotência (Etapa 10):** POSTs que movimentam dinheiro exigem `Idempotency-Key`, única por usuário e gravada na mesma transação da operação. Repetir a chave devolve o resultado original; reutilizá-la com outro corpo é erro.
- **Validação** com Bean Validation (`@Valid`, `@NotNull`, `@Positive` etc.).
- **Erros** padronizados com `ProblemDetail` (RFC 7807) e um `@RestControllerAdvice` global.
- **Banco de dados:** o schema é controlado só pelo Flyway (`src/main/resources/db/migration`, nomes `V1__descricao.sql`). `ddl-auto` fica em `validate`. Escrever SQL o mais próximo possível do **ANSI SQL**, evitando recursos exclusivos do SQL Server quando houver alternativa padrão.
- **Nunca editar uma migration já aplicada.** Criar uma nova versão.
- **Nomes** de classes, métodos e variáveis em inglês. Mensagens ao usuário e comentários podem ser em português.
- **Segredos:** nenhuma senha, token ou chave no código nem neste arquivo. Valores sensíveis ficam em `.env` (ignorado pelo Git) e são lidos por variável de ambiente (`${VAR}` no Compose e no `application.properties`). O `.env.example` documenta as variáveis com valores falsos. Nunca commitar credenciais reais.
- **Rede local:** portas de infraestrutura no Compose presas a `127.0.0.1` (ex.: `"127.0.0.1:1433:1433"`), para não expor o banco à rede.
- **CORS:** liberar apenas a origem do frontend (`http://localhost:4200` em desenvolvimento), nunca `*`.
- **Autorização (Etapa 9):** a conta tem `owner_subject` (claim `sub` do token JWT). Operar a conta de outra pessoa retorna 403.
- **Conta única (Etapa 17):** cada usuário tem uma conta, criada no primeiro acesso por `POST /accounts/me` com o titular vindo do token (`name`). Não existe endpoint para criar outra conta. Saque em `POST /accounts/{id}/withdrawals` (com `Idempotency-Key`).
- **Transferência por chave (Etapa 18):** a conta guarda `transfer_key` normalizada (claim `email` ou, sem ele, `preferred_username`; índice único filtrado). `GET /accounts/lookup?key=...` busca pontualmente um destinatário e devolve apenas `id` e `holderName` (`404` se não existir, `422` para a própria conta); não existe listagem pública de contas.
- **Cache (Etapa 16):** cache local Caffeine de `AccountResponse` por id e dono em `AccountCache`, com TTL curto e geração contra leitura velha. Toda escrita que altera saldo (depósito, saque, transferência) chama `accountCache.evict(id)` depois do commit; leitura em cache ainda valida o dono contra o token (ADR 0014).
- **Correlation ID (Etapa 19):** `X-Correlation-Id` gerado no Angular, normalizado no `CorrelationIdFilter` dos dois serviços e colocado no MDC (`correlationId`); a transferência grava em `outbox_event.correlation_id`, o publicador repassa como header Kafka e o consumidor devolve ao MDC. Padrão de log usa `%X{correlationId}` (ADR 0016).
- **Limites e status (Etapa 20):** `TransferLimits` valida valor máximo por transferência e soma diária (`sumOutgoingBetween`) antes de debitar; `CashLimits` faz o mesmo para depósito e saque usando `sumAmountByAccountAndTypeBetween`, com o mesmo fuso configurável. `Account.status` (`ACTIVE`/`FROZEN`) é regra de domínio: `Account.debit` chama `assertNotFrozen()`; congelada recusa saque/transferência enviada com 422 (com precedência sobre limites e saldo), mas aceita depósito/recebimento. O dono usa `POST /accounts/{id}/freeze` e `/activate` (ADR 0017).
- **Ledger e conciliação (Etapa 21):** `ledger_entry` é append-only (`@Immutable`) e cada operação grava duas linhas com o mesmo `transaction_ref` e soma zero via `LedgerService` (`Propagation.MANDATORY`, mesma transação do saldo). O saldo em `account` continua sendo leitura rápida; `GET /accounts/{id}/reconciliation` e `ReconciliationJob` comparam saldo × soma do ledger e logam divergências sem corrigir (ADR 0018).

## Testes

- Regras de negócio com teste unitário (JUnit Jupiter + Mockito), seguindo o padrão Given/When/Then.
- Testes de integração com Testcontainers (SQL Server e Kafka). Exigem Docker rodando; a primeira execução baixa as imagens.
- Concorrência e idempotência são provadas com banco real, não com mocks.
- Segurança tem teste: sem token retorna 401; conta de outra pessoa retorna 403.
- Todo código novo de regra de negócio deve vir com teste. Rodar `./mvnw test` antes de commitar.

## Git

- **Mensagens de commit sempre em inglês**, no imperativo e no padrão Conventional Commits: `feat:`, `fix:`, `test:`, `docs:`, `chore:`, `refactor:`, `ci:`, `build:`, `perf:`.
  - Exemplos: `chore: initial account-service setup`, `feat: add account creation endpoint`, `fix: prevent negative balance on transfer`.
- Commits pequenos e frequentes, com assunto de até ~72 caracteres e sem ponto final.
- Uma branch por etapa quando fizer sentido (ex.: `feature/transfers`).
- Não commitar `target/`, `.env` ou arquivos de IDE.

## Roadmap

Marcar cada etapa ao concluir. Itens "Opcional" só entram depois do núcleo estar pronto.

Ordem deliberada:

- O Kafka (Etapa 8) vem antes de Keycloak e idempotência por ser requisito central do projeto e a área menos conhecida.
- A idempotência (Etapa 10) vem depois do Keycloak porque a chave é única por usuário, e isso exige o usuário identificado.
- O frontend (Etapa 15) fica depois do README para não competir com o que é central; ao terminá-lo, atualizar o README com um GIF do fluxo.

**Núcleo**

- [x] 1. Setup do projeto, Git e SQL Server no Docker
- [x] 2. Contas: entidade, migrations e CRUD
- [x] 3. Transferência com transação, validações e tratamento de erros
- [x] 4. Testes unitários
- [x] 4.1 Migration `V3`: `CHECK (balance >= 0)` na tabela `account` (defesa em profundidade)
- [x] 4.2 Segurança básica: senha fora do Git (`.env` + `.env.example`), porta do banco em `127.0.0.1`, `mvnw` executável
- [x] 5. Documentação OpenAPI/Swagger
- [x] 6. Testcontainers (SQL Server) e teste de concorrência: duas transferências simultâneas, uma concluída, um 409, saldo íntegro
- [x] 7. CI no GitHub Actions: `./mvnw verify` em cada push/PR, com badge no README
- [x] 8. Kafka: publicar evento `transfer-completed` e criar o notification-service (versão simples, publicação direta)
- [x] 9. OAuth2 com Keycloak, **com autorização por dono** (`owner_subject`, 403 em conta de outra pessoa)
- [x] 10. `Idempotency-Key` nos POSTs que movimentam dinheiro, com teste de requisição repetida e simultânea
- [x] 11. Outbox + consumer idempotente, depois retry com backoff e DLQ
- [x] 12. Dockerfiles (multi-stage, usuário não-root, healthcheck) e aplicação completa no Docker Compose
- [x] 13. Deploy no Kubernetes local (liveness/readiness com o Actuator)
- [x] 14. README (diagrama de arquitetura, tabela de erros, como rodar) + ADRs curtos + seção "o que eu faria diferente"
- [x] 15. Frontend Angular mínimo: login pelo Keycloak, contas, depósito e transferência (mostrando os erros `ProblemDetail` da API) e lista de notificações. Exige CORS no Spring e `GET /notifications` no notification-service. Depois, atualizar o README com um GIF
- [x] 17. Cadastro self-service no Keycloak, conta única automática, saque e diretório de destinos (pós-Etapa 15)
- [x] 18. Transferência por chave/e-mail: chave na conta, busca pontual `GET /accounts/lookup` e campo de destinatário por e-mail/usuário no frontend (substitui o diretório público)
- [x] 18.1 Comprovante de transferência, extrato paginado/filtrado, notificações em tempo real (SSE) e leitura por usuário
- [x] 19. Correlation ID ponta a ponta (HTTP, outbox, Kafka e logs)
- [x] 20. Limites de transferência (por operação e diário) e status da conta `ACTIVE`/`FROZEN`
- [x] 21. Ledger de partidas dobradas imutável, conciliação por conta e job periódico

**Opcional (se sobrar tempo)**

- [x] 16. Cache no saldo

## Decisões de arquitetura (ADRs)

Registrar em `docs/adr/` um arquivo curto por decisão relevante (contexto, decisão, trade-offs). Previstos:

1. Lock otimista (`@Version`) em vez de lock pessimista
2. SQL Server como banco
3. Saldo direto na conta (ADR 0003), complementado depois pelo ledger de partidas dobradas e conciliação (ADR 0018)
4. Kafka para notificações e por que outbox
5. Keycloak para OAuth2 e autorização por dono
6. Idempotência nas operações que movimentam dinheiro
7. Correlation ID ponta a ponta (ADR 0016), limites/status da conta (ADR 0017) e ledger/conciliação (ADR 0018)

## Fora do escopo (deliberado)

Métricas avançadas (Micrometer/Prometheus/OpenTelemetry), testes de contrato, fechamento diário e plano de contas completo do ledger. Citar na seção "o que eu faria diferente" do README, sem implementar.

## Como o Claude deve trabalhar aqui

O objetivo do projeto é **aprendizado**: quem o mantém quer entender cada peça, não só ter o código pronto. Por isso:

1. **Ensinar, não só entregar.** Explicar brevemente o porquê de cada decisão e o que cada anotação ou configuração faz.
2. **Uma etapa por vez**, seguindo o roadmap. Não antecipar etapas futuras nem adicionar tecnologias fora do stack sem perguntar.
3. **Mudanças pequenas e revisáveis.** Evitar gerar grandes volumes de código de uma vez; preferir passos que o dono consiga entender e executar.
4. **Mostrar como validar:** ao final de cada passo, indicar o comando ou a requisição para testar que funcionou.
5. **Quando houver erro,** explicar a causa antes de propor a correção.
6. **Manter a simplicidade.** É um projeto didático: evitar abstrações e padrões que não agreguem ao aprendizado.
7. **Perguntar** antes de decisões que mudem a arquitetura ou o stack.
8. **Sugerir um ADR curto** ao fim de uma etapa em que houve decisão relevante, explicando o trade-off.
9. **Nunca escrever senhas ou segredos** em arquivos versionados, exemplos ou comandos.
10. **Mostrar o diff antes de commitar** e só commitar quando o dono conseguir explicar o que mudou.
