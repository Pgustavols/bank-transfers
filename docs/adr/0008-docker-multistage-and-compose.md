# ADR 0008 — Imagens multi-stage e aplicação completa no Compose

## Contexto

Até a Etapa 11 o Docker Compose subia só a infraestrutura (SQL Server, Kafka e
Keycloak) e os dois microsserviços rodavam na máquina com `./mvnw`. Para a
aplicação subir inteira em containers era preciso: gerar imagens pequenas e
sem root, criar os dois bancos automaticamente, fazer os containers se
encontrarem pelos nomes dos serviços e continuar permitindo o
desenvolvimento local na máquina.

## Decisão

- **Dockerfile em dois estágios** em cada serviço: `maven:3.9-eclipse-temurin-21`
  compila e empacota o fat jar (com cache das dependências a partir do
  `pom.xml`); o estágio final é `eclipse-temurin:21-jre-alpine`, copia só o jar
  com `--chown=10001:10001` e roda como usuário sem privilégios (`UID/GID`
  fixos, para o Kubernetes reutilizar depois).
- **Healthcheck na imagem** usando `wget` do Alpine em `/actuator/health`.
  Em container a aplicação escuta em `0.0.0.0` (`SERVER_ADDRESS`), enquanto o
  padrão local continua `127.0.0.1`.
- **`sqlserver-init` como serviço one-shot no Compose:** a imagem do SQL Server
  não cria bancos; um serviço com o mesmo `sqlcmd` roda depois do SQL Server
  ficar saudável, cria `minibanco` e `minibanco_notifications` somente se não
  existirem e sai com código 0. Os apps esperam `service_completed_successfully`.
- **Kafka com dois listeners:** `PLAINTEXT` em `localhost:9092` (serviços
  rodando na máquina) e `INTERNAL` em `kafka:29092` (containers do Compose).
  O endereço anunciado precisa ser alcançável por quem consome.
- **Keycloak com healthcheck via bash** (`/dev/tcp` + `/health/ready` na porta
  de management 9000, pois a imagem não traz `curl`/`wget`). O `account-service`
  nos containers separa `KEYCLOAK_ISSUER_URI` (público, valida `iss`) de
  `KEYCLOAK_JWK_SET_URI` (interno, busca as chaves) — ver ADR 0005.
- Portas publicadas presas a `127.0.0.1`; credenciais continuam só no `.env`.

## Alternativas consideradas

- **Jib/buildpacks/single-stage:** funcionam, mas o Dockerfile multi-stage é
  mais explícito para quem está aprendendo o que cada camada faz. Single-stage
  levaria o Maven e o JDK inteiro para a imagem final.
- **Imagem distroless:** menor e sem shell, porém não tem `wget`/`curl` para o
  `HEALTHCHECK` do Docker; seria preciso um healthcheck externo ou sonda do
  Kubernetes (Etapa 13 cobre as sondas do Actuator).
- **Script de init dentro da imagem do SQL Server:** exige Dockerfile próprio
  da imagem da Microsoft; o serviço one-shot é mais simples e idempotente.
- **`localhost` como endereço anunciado do Kafka:** só funciona para processos
  no host; containers resolveriam `localhost` para si mesmos.
- **Depender só de `service_started`:** os apps poderiam subir antes do banco,
  do Kafka ou do Keycloak; os healthchecks deixam a ordem explícita.

## Consequências

- Bom: `docker compose up -d --build` sobe a aplicação completa sem passo
  manual de banco; o mesmo Compose continua servindo para desenvolvimento local
  (subindo só a infraestrutura).
- Bom: imagens rodam sem root, com healthcheck embutido e build em cache.
- Ruim: o build das imagens precisa de acesso ao Maven Central para baixar
  dependências (e demora na primeira vez).
- Ruim: o Keycloak continua sem volume e sem usuários de teste no realm
  versionado; um container novo importa o realm vazio de usuários e exige
  criar usuários via console/API (documentado na Etapa 14).
- Ruim: as imagens são taggeadas como `:local` e o `sqlserver-init` roda a cada
  `up`; em produção usariam tags imutáveis/digest, `read_only` filesystem,
  secrets fora do `.env` e migração com controle de versão.
