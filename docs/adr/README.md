# Architecture Decision Records

Cada arquivo registra uma decisão de arquitetura: o contexto, o que foi
decidido, as alternativas descartadas e as consequências. O objetivo é
guardar o **porquê** — o código já mostra o **como**.

| ADR | Decisão | Status |
|---|---|---|
| [0001](0001-optimistic-locking.md) | Lock otimista (`@Version`) nas contas | Aceito |
| [0002](0002-sql-server.md) | SQL Server 2022 como banco | Aceito |
| [0003](0003-balance-on-account.md) | Saldo na conta, sem ledger de dupla entrada | Aceito |
| [0004](0004-kafka-and-outbox.md) | Kafka para notificações e outbox para publicar | Aceito |
| [0005](0005-keycloak-oauth2-ownership.md) | Keycloak (OAuth2) e autorização por dono | Aceito |
| [0006](0006-idempotency-keys.md) | `Idempotency-Key` nas operações que movimentam dinheiro | Aceito |
| [0007](0007-swagger-password-flow.md) | Login do Swagger UI com password flow (só em dev) | Aceito |
| [0008](0008-docker-multistage-and-compose.md) | Imagens multi-stage e aplicação completa no Compose | Aceito |
| [0009](0009-kubernetes-kind.md) | Aplicação completa no Kubernetes local (kind) com sondas do Actuator | Aceito |
| [0010](0010-frontend-angular-pkce.md) | Frontend Angular com Authorization Code + PKCE e CORS restrito | Aceito |
| [0011](0011-self-service-single-account.md) | Cadastro self-service, conta única e diretório de destinos (diretório substituído pelo ADR 0015) | Aceito |
| [0012](0012-nexo-theme-and-ui.md) | Tema de login Nexo e shell Angular com Reactive Forms | Aceito |
| [0013](0013-notifications-by-owner-and-movements.md) | Notificações filtradas pelo dono e histórico de movimentações | Aceito |
| [0014](0014-local-cache-caffeine.md) | Cache local de saldo com Caffeine e invalidação nas escritas | Aceito |
| [0015](0015-transfer-by-key.md) | Transferência por chave (e-mail/username) e busca pontual de destinatário | Aceito |
| [0016](0016-correlation-id.md) | Correlation ID ponta a ponta (HTTP, outbox, Kafka e logs) | Aceito |
| [0017](0017-transfer-limits-and-account-status.md) | Limites de transferência configuráveis e status `ACTIVE`/`FROZEN` | Aceito |
| [0018](0018-ledger-and-reconciliation.md) | Ledger de partidas dobradas imutável e conciliação saldo × ledger | Aceito |
