# ADR 0014 — Cache local de saldo com Caffeine

## Contexto

As telas do app chamam `POST /accounts/me` e `GET /accounts/{id}` com
frequência para exibir o saldo. Cada leitura vai ao SQL Server e hidrata a
entidade, embora o saldo mude apenas em depósito, saque e transferência. O
roadmap previa Caffeine como item opcional para demonstrar cache sem subir
outra infraestrutura.

O cache precisa conviver com garantias que já existem: o saldo oficial é o do
banco (ADR 0003), a alteração concurrente é protegida por lock otimista
(ADR 0001) e as operações que movimentam dinheiro são idempotentes (ADR 0006).
Um valor defasado no cache não pode virar saldo errado nem furar a
autorização por dono.

## Decisão

- **Cache local na JVM com Caffeine:** um bean `AccountCache` guarda o
  `AccountResponse` (id, titular, dono, saldo e data) por `id` e um índice por
  `ownerSubject`, com limite de 1000 contas e TTL de 60 segundos configuráveis
  por `ACCOUNT_CACHE_MAX_SIZE` e `ACCOUNT_CACHE_TTL_SECONDS`.
- **Leitura cache-aside:** `openForCurrentUser()` e `findById(id)` consultam o
  cache antes do repositório. `findById` continua checando o `ownerSubject`
  contra o `sub` do token mesmo no acerto de cache, então conta de outra pessoa
  segue respondendo `403`.
- **Invalidação após o commit:** depósito e saque invalidam a conta depois que
  `IdempotencyService.execute` retorna; transferência invalida origem e
  destino. As escritas não gravam o saldo novo no cache: apenas o removem, para
  que a próxima leitura traga o estado já commitado. Cadastro de conta só entra
  no cache depois do commit.
- **Proteção contra leitura velha:** cada invalidação incrementa uma geração.
  Uma leitura captura a geração antes de consultar o banco e só grava o
  resultado se nada foi invalidado nesse meio-tempo (`putIfFresh`). Isso
  impede que uma leitura lenta, iniciada antes de uma escrita, recoloque o
  saldo antigo no cache depois da invalidação.
- **TTL como rede de segurança:** se algum caminho novo de escrita esquecer de
  invalidar, a entrada expira em no máximo 60 segundos.

## Alternativas consideradas

- **Não ter cache:** mais simples e sempre lê o banco; perdia a oportunidade
  didática de discutir consistência de cache.
- **Redis (cache distribuído):** compartilharia o cache entre réplicas, mas
  adicionaria mais um container, healthcheck, configuração no Compose/K8s e
  mais um ponto de falha. Hoje o Compose e o kind rodam uma instância de cada
  serviço; Redis faria sentido ao escalar o `account-service` horizontalmente.
- **Atualizar o cache na escrita (write-through):** evitaria um miss na
  leitura seguinte, mas exigiria serializar escritas concorrentes no cache para
  não sobrescrever um saldo mais novo com um mais antigo. Invalidar é mais
  simples e seguro.
- **Spring Cache (`@Cacheable`/`@CacheEvict`):** reduziria código, porém
  esconderia o controle de geração e a invalidação pós-commit em anotações;
  aqui o bean explícito deixa o fluxo visível para estudo.
- **Cache no frontend:** não ajudaria outras instâncias nem chamadas diretas à
  API e poderia exibir saldo velho sem controle do servidor.

## Consequências

- Bom: leituras repetidas de saldo não vão ao banco; o teste de integração
  cobre acerto de cache, `403` no acerto e invalidação nas três escritas.
- Bom: a geração fecha a janela clássica de leitura lenta repovoar o cache com
  valor antigo; o saldo oficial continua no SQL Server.
- Ruim: o cache é local por instância. Com várias réplicas do
  `account-service`, cada uma teria uma cópia e poderia servir saldo defasado
  por até o TTL; para escala horizontal seria preciso Redis ou invalidação
  entre instâncias.
- Ruim: todo caminho novo que altere saldo precisa lembrar de chamar
  `accountCache.evict(id)`; o TTL limita o estrago, mas não substitui a
  invalidação.
- Ruim: em reinício da JVM o cache começa vazio (apenas perde desempenho, não
  consistência).
