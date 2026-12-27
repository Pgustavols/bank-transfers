# Kubernetes local (kind) — Etapa 13

Manifestos para rodar a aplicação completa no Kubernetes local com
[`kind`](https://kind.sigs.k8s.io/): SQL Server, Kafka, Keycloak, `account-service`
e `notification-service`. Os dois microsserviços usam as sondas de
liveness/readiness do Actuator (`/actuator/health/liveness` e
`/actuator/health/readiness`).

Pré-requisitos: Docker em execução, `kind` e `kubectl`. Reserve pelo menos
~4 GB de memória para o Docker (no Docker Desktop: Settings → Resources).

## 1. Criar o cluster

```bash
kind create cluster --config k8s/kind/cluster.yaml
```

## 2. Construir e carregar as imagens

O kind não tem registry: as imagens são construídas na máquina e copiadas para
o nó do cluster. Os Deployments usam `imagePullPolicy: IfNotPresent` para
aproveitar a imagem carregada.

```bash
docker compose build account-service notification-service
kind load docker-image minibanco/account-service:local minibanco/notification-service:local --name minibanco
```

## 3. Criar o namespace e o Secret (a partir do `.env`)

Nenhuma senha vai para o repositório: o Secret é criado lendo o `.env` local.

Bash:

```bash
kubectl apply -f k8s/00-namespace.yaml
set -a; . ./.env; set +a
kubectl -n minibanco create secret generic minibanco-secrets \
  --from-literal=MSSQL_SA_PASSWORD="$MSSQL_SA_PASSWORD" \
  --from-literal=KEYCLOAK_ADMIN_PASSWORD="$KEYCLOAK_ADMIN_PASSWORD"
```

PowerShell:

```powershell
$envMap = @{}
Get-Content .env | ForEach-Object { if ($_ -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=(.*)$') { $envMap[$matches[1]] = $matches[2].Trim() } }
kubectl apply -f k8s/00-namespace.yaml
kubectl -n minibanco create secret generic minibanco-secrets `
  --from-literal="MSSQL_SA_PASSWORD=$($envMap['MSSQL_SA_PASSWORD'])" `
  --from-literal="KEYCLOAK_ADMIN_PASSWORD=$($envMap['KEYCLOAK_ADMIN_PASSWORD'])"
```

## 4. ConfigMap com o realm do Keycloak

```bash
kubectl -n minibanco create configmap keycloak-realm \
  --from-file=minibanco-realm.json=keycloak/minibanco-realm.json
```

## 5. Aplicar os manifestos

```bash
kubectl apply -f k8s/
kubectl -n minibanco wait --for=condition=complete job/sqlserver-init --timeout=300s
kubectl -n minibanco get pods
```

Todos os pods devem ficar `1/1 Running` (o job `sqlserver-init` termina como
`Completed`). A primeira subida demora alguns minutos: o SQL Server e o
Keycloak (que faz o build do Quarkus em `start-dev`) são os mais lentos.

> O Job `sqlserver-init` é imutável. Se precisar reaplicá-lo depois de mudar o
> manifesto: `kubectl -n minibanco delete job sqlserver-init --ignore-not-found`
> antes do `kubectl apply`.

## 6. Acessar os serviços (port-forward)

O cluster é local e as portas dos Services são `ClusterIP`; o acesso da máquina
é por `port-forward` (um terminal para cada, ou em background com `&`):

```bash
kubectl -n minibanco port-forward svc/account-service 8080:8080
kubectl -n minibanco port-forward svc/notification-service 8081:8081
kubectl -n minibanco port-forward svc/keycloak 8082:8080
```

Swagger UI: http://localhost:8080/swagger-ui.html  
Keycloak: http://localhost:8082 (usuário `admin`, senha do `.env`)  
Notification service: http://localhost:8081/notifications

## 7. Validar as sondas

```bash
curl http://localhost:8080/actuator/health/liveness
curl http://localhost:8080/actuator/health/readiness
curl http://localhost:8081/actuator/health/liveness
curl http://localhost:8081/actuator/health/readiness
```

Resposta esperada: `{"status":"UP"}`. O readiness dos serviços inclui o banco
(`readinessState,db`): se o banco cair, o pod sai do Service; a liveness não
reinicia o pod por causa do banco.

## 8. Fluxo real

O realm versionado não tem usuários. Crie **dois** usuários no console do
Keycloak (realm `minibanco`) ou pela Admin API e pegue um token para cada um
com o client público `minibanco-cli` (fluxo password, só para desenvolvimento).
Cada usuário tem uma conta única, criada automaticamente no primeiro acesso.
Depois:

```bash
TOKEN_A=...   # usuário A
TOKEN_B=...   # usuário B

# cada chamada devolve a conta do usuário (id + titular); anote os ids
curl -X POST http://localhost:8080/accounts/me -H "Authorization: Bearer $TOKEN_A"
curl -X POST http://localhost:8080/accounts/me -H "Authorization: Bearer $TOKEN_B"

# depósito e transferência com o token do usuário A (dono da conta de origem)
curl -X POST http://localhost:8080/accounts/1/deposits \
  -H "Authorization: Bearer $TOKEN_A" -H "Idempotency-Key: k8s-dep-1" \
  -H "Content-Type: application/json" -d '{"amount":250.00}'

curl -X POST http://localhost:8080/transfers \
  -H "Authorization: Bearer $TOKEN_A" -H "Idempotency-Key: k8s-trf-1" \
  -H "Content-Type: application/json" \
  -d '{"fromAccountId":1,"toAccountId":2,"amount":100.00}'

# busca pontual de destinatário pela chave (e-mail ou username; só id + titular)
curl "http://localhost:8080/accounts/lookup?key=maria@exemplo.com" \
  -H "Authorization: Bearer $TOKEN_A"

curl http://localhost:8081/notifications -H "Authorization: Bearer $TOKEN_A"
```

Sem token, `GET http://localhost:8080/accounts` e `GET http://localhost:8081/notifications` devolvem `401`.

## 9. Encerrar

```bash
kind delete cluster --name minibanco
```

Zerar o cluster apaga tudo (o armazenamento é temporário, `emptyDir`).

## Arquivos

| Arquivo | Conteúdo |
|---|---|
| `00-namespace.yaml` | namespace `minibanco` |
| `10-configmap.yaml` | endereços internos (DB, Kafka, Keycloak) e `DB_USERNAME` |
| `20-sqlserver.yaml` | SQL Server + Service |
| `21-kafka.yaml` | Kafka (KRaft, 1 nó) + Service |
| `22-keycloak.yaml` | Keycloak (`start-dev`, realm importado do ConfigMap) |
| `30-sqlserver-init-job.yaml` | cria `minibanco` e `minibanco_notifications` (idempotente) |
| `40-account-service.yaml` | Deployment + Service com sondas do Actuator |
| `41-notification-service.yaml` | Deployment + Service com sondas do Actuator |
| `kind/cluster.yaml` | configuração do cluster kind (fora do `kubectl apply -f k8s/`) |

O Secret `minibanco-secrets` (chaves `MSSQL_SA_PASSWORD` e
`KEYCLOAK_ADMIN_PASSWORD`) e o ConfigMap `keycloak-realm` são criados nos
passos 3 e 4; não existe arquivo com eles no repositório.

## Observações

- **Memória:** o stack completo pede ~4 GB. Se algum pod ficar `Pending` ou
  `OOMKilled`, aumente a memória do Docker Desktop ou rode só os manifestos que
  precisar. Os limites de memória estão nos Deployments.
- **Sondas:** veja o ADR 0009 para o porquê de cada sonda e dos limites.
- **Sem persistência:** SQL Server e Keycloak usam o filesystem do container
  (`emptyDir`/camada gravável). Reiniciar o pod do SQL Server recria os bancos
  vazios e o Flyway roda de novo; o Job `sqlserver-init` precisa ser recriado se
  o banco subir do zero (`kubectl -n minibanco delete job sqlserver-init`).
- **Keycloak:** o issuer é `http://localhost:8082/realms/minibanco` (o que o
  token carrega); as chaves públicas são buscadas pelo DNS interno
  `http://keycloak:8080/...` (ver ADR 0005).
