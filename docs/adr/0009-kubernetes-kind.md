# ADR 0009 — Aplicação completa no Kubernetes local com kind e sondas do Actuator

## Contexto

Até a Etapa 12 a aplicação subia inteira no Docker Compose. A Etapa 13 pede
o deploy em Kubernetes local com liveness/readiness vindas do Actuator. Era
preciso escolher a distribuição de Kubernetes, o que colocar no cluster, como
os pods esperam a infraestrutura e como entregar imagens e segredos sem um
registry nem credenciais no repositório — tudo numa máquina com pouca memória
para o stack completo (SQL Server + Kafka + Keycloak + dois serviços).

## Decisão

- **kind** em vez de minikube: sobe um nó (container Docker) em segundos, usa
  o Docker que já estava no projeto e dispensa driver de virtualização extra.
- **Aplicação completa no cluster** (SQL Server, Kafka, Keycloak e os dois
  microsserviços), sem depender do Compose. O endereço interno de cada
  dependência é o nome do Service (`sqlserver:1433`, `kafka:9092`,
  `keycloak:8080`), configurado num ConfigMap (`minibanco-config`).
- **Sondas do Actuator** nos dois serviços, habilitadas em
  `application.properties` com `management.endpoint.health.probes.enabled=true`:
  - `livenessProbe` → `/actuator/health/liveness` (só a JVM/aplicação; reinicia
    o container se travar);
  - `readinessProbe` → `/actuator/health/readiness`, com o grupo incluindo o
    banco (`management.endpoint.health.group.readiness.include=readinessState,db`):
    se o banco cair, o pod sai do Service;
  - `startupProbe` para dar tempo ao Flyway/JVM antes de a liveness valer.
  - Keycloak usa `/health/live` e `/health/ready` na porta de management 9000
    (`KC_HEALTH_ENABLED=true`); SQL Server usa `sqlcmd SELECT 1` no readiness;
    Kafka usa `tcpSocket` (o script `kafka-broker-api-versions.sh` subiria uma
    JVM a cada sonda e pesaria no nó).
- **Bancos criados por um Job** `sqlserver-init` (mesma lógica idempotente do
  Compose) e **`initContainer` `wait-for-db`** nos serviços: o Flyway falha se
  a database ainda não existir, então o pod espera o banco aparecer em vez de
  entrar em `CrashLoopBackOff`.
- **Segurança dos pods:** `runAsNonRoot`/`runAsUser` `10001` (o mesmo UID do
  Dockerfile), `seccompProfile: RuntimeDefault`, `allowPrivilegeEscalation:
  false` e `drop: ALL`.
- **Sem registry e sem segredos versionados:** imagens construídas com o
  Compose e carregadas no nó com `kind load docker-image` (`imagePullPolicy:
  IfNotPresent`); o Secret `minibanco-secrets` é criado com `kubectl` lendo o
  `.env` local; o realm do Keycloak vira ConfigMap a partir de
  `keycloak/minibanco-realm.json`.
- **Sem persistência (`emptyDir`/filesystem do container):** é um cluster de
  desenvolvimento; reiniciar o SQL Server ou o Keycloak recria o estado e o
  Flyway roda de novo. Em produção seriam `StatefulSet`/PVC e Keycloak com
  banco externo.
- **Acesso por `port-forward`** dos Services `ClusterIP`, mantendo o issuer
  público `http://localhost:8082/realms/minibanco` (ver ADR 0005) e o JWKS
  interno `http://keycloak:8080/...`.

## Alternativas consideradas

- **minikube:** mais recursos e drivers a instalar; o kind atende com menos
  peso e já usa o Docker existente.
- **Só os apps no kind e infraestrutura no Compose:** economizaria pods, mas
  exigiria expor a infraestrutura no host e misturar dois modelos de rede;
  como a memória total é parecida (SQL Server domina), o cluster completo é
  mais simples de explicar e usar.
- **Ingress/NodePort em vez de port-forward:** mais parecido com produção,
  porém exige um ingress controller e mapeamento de portas no kind; fora do
  escopo didático da etapa. Dá para trocar depois sem mudar os Deployments.
- **Helm/kustomize:** úteis para parametrizar vários ambientes, mas
  abstrairiam os manifestos que são o objeto de estudo; YAML puro e poucos
  arquivos numerados são mais legíveis aqui.
- **Sonda de readiness incluindo Kafka e Keycloak:** derrubar o pod do Service
  por causa de uma dependência que não está atendendo o request confundiria
  liveness com readiness e geraria indisponibilidade em cascata; o banco
  ficou no readiness por ser a dependência direta de cada request.

## Consequências

- Bom: `kind create cluster` + `kubectl apply -f k8s/` sobe o stack inteiro
  sem passo manual de banco; as sondas do Actuator realmente controlam o
  tráfego e o restart dos pods.
- Bom: nenhuma senha no Git, pods sem root e imagens reutilizadas do Compose.
- Ruim: o stack completo exige ~4 GB livres no Docker; abaixo disso os pods
  podem ficar `Pending`/`OOMKilled` e é preciso ajustar limites ou aumentar a
  memória do Docker Desktop.
- Ruim: a primeira subida é lenta (SQL Server, Keycloak em `start-dev` com
  build do Quarkus e pull das imagens); o `startupProbe` do Keycloak foi
  dimensionado para ~6 min.
- Ruim: sem registry, PVC e Ingress; promover para um cluster real exigiria
  registry de imagens, secrets gerenciados, armazenamento persistente e
  Ingress/TLS.
