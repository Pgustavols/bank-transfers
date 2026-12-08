# CLAUDE.md

Este arquivo orienta o Claude Code a trabalhar neste repositório.

## Sobre o projeto

**Mini Banco** é um projeto de portfólio para praticar o stack de uma vaga de desenvolvedor Java júnior no mercado financeiro. O objetivo principal é **aprender e demonstrar** as tecnologias, não só entregar funcionalidades.

Dois microsserviços que se comunicam por eventos:

- **account-service**: API REST para contas, saldo e transferências bancárias.
- **notification-service**: consome do Kafka os eventos de transferência concluída e registra/envia notificações.
- **frontend** (opcional, última etapa): Angular consumindo a API.

## Stack

- Java 21, Maven (usar sempre o wrapper `./mvnw`)
- Spring Boot (Web, Data JPA, Validation, Actuator, Security OAuth2 Resource Server)
- SQL Server 2022 + Flyway para migrations
- Kafka (mensageria entre os serviços)
- Keycloak (OAuth2/OIDC)
- Redis ou Caffeine (cache de saldo)
- springdoc-openapi (OpenAPI/Swagger UI)
- JUnit 5, Mockito e Testcontainers (testes)
- Docker, Docker Compose e Kubernetes local (kind ou minikube)
- Git com Conventional Commits

## Estrutura do repositório

```
mini-banco/
├── account-service/
├── notification-service/
├── frontend/              # opcional (Angular)
├── k8s/                   # manifestos Kubernetes
├── docker-compose.yml
├── CLAUDE.md
└── README.md
```

## Comandos úteis

```bash
# Infraestrutura local
docker compose up -d
docker compose down

# Criar o database (apenas na primeira vez)
docker exec -it minibanco-sqlserver /opt/mssql-tools18/bin/sqlcmd \
  -C -S localhost -U sa -P 'MinibancoDev#2026' \
  -Q "CREATE DATABASE minibanco"

# Aplicação (dentro de account-service/)
./mvnw spring-boot:run
./mvnw test
./mvnw clean verify

# Health check
curl http://localhost:8080/actuator/health
```

## Convenções de código

- **Arquitetura em camadas:** `controller` → `service` → `repository`. Regras de negócio ficam no `service`, nunca no controller.
- **Injeção por construtor**, sem `@Autowired` em campos.
- **DTOs** (preferir `record`) na entrada e saída da API. Nunca expor entidades JPA nos endpoints.
- **Dinheiro sempre em `BigDecimal`**, nunca `double` ou `float`.
- **Transações** com `@Transactional` na camada de serviço. Transferência debita e credita na mesma transação.
- **Concorrência:** usar lock otimista (`@Version`) nas contas para evitar saldo inconsistente.
- **Validação** com Bean Validation (`@Valid`, `@NotNull`, `@Positive` etc.).
- **Erros** padronizados com `ProblemDetail` (RFC 7807) e um `@RestControllerAdvice` global.
- **Banco de dados:** o schema é controlado só pelo Flyway (`src/main/resources/db/migration`, nomes `V1__descricao.sql`). `ddl-auto` fica em `validate`. Escrever SQL o mais próximo possível do **ANSI SQL**, evitando recursos exclusivos do SQL Server quando houver alternativa padrão.
- **Nunca editar uma migration já aplicada.** Criar uma nova versão.
- **Nomes** de classes, métodos e variáveis em inglês. Mensagens ao usuário e comentários podem ser em português.
- **Segredos:** senhas do `docker-compose.yml` são apenas de desenvolvimento. Nunca commitar credenciais reais.

## Testes

- Regras de negócio com teste unitário (JUnit 5 + Mockito), seguindo o padrão Given/When/Then.
- Testes de integração com Testcontainers (SQL Server e Kafka) quando chegar às etapas correspondentes.
- Todo código novo de regra de negócio deve vir com teste. Rodar `./mvnw test` antes de commitar.

## Git

- **Mensagens de commit sempre em inglês**, no imperativo e no padrão Conventional Commits: `feat:`, `fix:`, `test:`, `docs:`, `chore:`, `refactor:`.
  - Exemplos: `chore: initial account-service setup`, `feat: add account creation endpoint`, `fix: prevent negative balance on transfer`.
- Commits pequenos e frequentes, com assunto de até ~72 caracteres e sem ponto final.
- Uma branch por etapa quando fizer sentido (ex.: `feature/transferencias`).
- Não commitar `target/`, `.env` ou arquivos de IDE.

## Roadmap

Marcar cada etapa ao concluir.

- [x] 1. Setup do projeto, Git e SQL Server no Docker
- [x] 2. Contas: entidade, migrations e CRUD
- [x] 3. Transferência com transação, validações e tratamento de erros
- [ ] 4. Testes unitários
- [ ] 5. Documentação OpenAPI/Swagger
- [ ] 6. Kafka: publicar evento e criar o notification-service
- [ ] 7. OAuth2 com Keycloak
- [ ] 8. Cache no saldo
- [ ] 9. Dockerfiles e deploy no Kubernetes local
- [ ] 10. README com diagrama e instruções
- [ ] 11. (Opcional) Frontend Angular

## Como o Claude deve trabalhar aqui

O dono do projeto é um desenvolvedor de nível **intermediário** que está **aprendendo**. Por isso:

1. **Ensinar, não só entregar.** Explicar brevemente o porquê de cada decisão e o que cada anotação ou configuração faz.
2. **Uma etapa por vez**, seguindo o roadmap. Não antecipar etapas futuras nem adicionar tecnologias fora do stack sem perguntar.
3. **Mudanças pequenas e revisáveis.** Evitar gerar grandes volumes de código de uma vez; preferir passos que o dono consiga entender e executar.
4. **Mostrar como validar:** ao final de cada passo, indicar o comando ou a requisição para testar que funcionou.
5. **Quando houver erro,** explicar a causa antes de propor a correção.
6. **Manter a simplicidade.** É um projeto didático: evitar abstrações e padrões que não agreguem ao aprendizado.
7. **Perguntar** antes de decisões que mudem a arquitetura ou o stack.
