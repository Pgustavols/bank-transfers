# ADR 0004 — Kafka para notificações e outbox para publicar

## Contexto

O `notification-service` precisa saber que uma transferência foi concluída,
sem que o `account-service` dependa dele. Publicar direto no Kafka é simples,
mas não é atômico com o banco: se o broker estiver fora do ar depois do
commit, o evento se perde e o saldo muda sem notificação.

## Decisão

Na Etapa 8 o evento era publicado direto com
`@TransactionalEventListener(phase = AFTER_COMMIT)`: resolvia o rollback, mas
não a queda do broker. Na Etapa 11 o fluxo passou para o padrão **Outbox**:

- **Escrita atômica:** o `TransferService` grava `transfer-completed` na
  tabela `outbox_event` (migração `V6`, uma linha por transferência, com
  `UNIQUE (event_type, aggregate_id)`) na **mesma transação** do débito e do
  crédito. Se o commit falhar, a linha some junto; nenhum evento é emitido.
- **Publicação:** o `OutboxPublisher` roda a cada segundo
  (`outbox.publish-interval-ms`), lê até 50 linhas com `published_at IS NULL`
  em ordem de `id`, envia a chave `aggregate_id` e o `payload` JSON ao Kafka e
  marca `published_at` só depois do `send(...).get(timeout)`. Se o broker
  falhar, a linha continua pendente e é tentada de novo no próximo ciclo.
  Entrega **at-least-once**.
- **Consumidor idempotente:** o `notification-service` verifica
  `notification.transfer_id` antes de gravar (`UNIQUE (transfer_id)` na
  migração `V2`). Evento reentregue devolve a notificação existente sem criar
  outra; a constraint cobre duas instâncias consumindo ao mesmo tempo (a
  perdedora falha, o retry tenta de novo e encontra a linha).
- **Retry e DLQ:** o listener usa `@RetryableTopic` (3 tentativas, backoff
  1s → 2s) em `transfer-completed-retry-0/1` e, se todas falharem, publica em
  `transfer-completed-dlt`, onde o `@DltHandler` registra o erro para
  alerta/reprocessamento manual.
- **JSON malformado não trava o consumidor:** o desserializador JSON é
  embrulhado em `ErrorHandlingDeserializer`, então um payload inválido vira
  erro de registro e vai direto para a DLT em vez de o `poll` falhar para
  sempre no mesmo offset. O produtor de retry/DLT usa
  `DelegatingByTypeSerializer` (`byte[]` → `ByteArraySerializer` para o JSON
  cru; objeto → `JacksonJsonSerializer` para eventos já desserializados que
  falharam no listener). Provado por
  `NotificationPoisonMessageIntegrationTest`.

## Alternativas consideradas

- **Chamada HTTP síncrona** do account para o notification: acopla
  disponibilidade e latência; se o notification cair, a transferência falha
  ou perde a notificação.
- **Publicar antes do commit**: o evento pode sair para uma transferência
  que depois sofre rollback.
- **Publicar direto com `AFTER_COMMIT` e retry em memória**: simples, mas o
  retry morre se o processo reiniciar e continua perdendo o evento quando o
  broker está indisponível no commit.
- **Outbox desde o início**: correto, mas a Etapa 8 tinha o objetivo de
  entender o Kafka primeiro; o outbox entrou depois, com o problema na mão.
- **`SELECT ... FOR UPDATE SKIP LOCKED` no publicador**: evita dois pods
  publicarem a mesma linha e escala horizontalmente; deixado para quando
  houver mais de uma instância, já que o consumidor é idempotente.

## Consequências

- Bom: nenhuma janela entre commit e intenção de publicar; falha do broker
  atrasa a notificação, não a perde.
- Bom: entrega at-least-once + consumidor idempotente = efeito exactly-once
  na prática, com testes em SQL Server e Kafka reais.
- Bom: falhas persistentes ficam na DLT em vez de travar a partição para
  sempre.
- Ruim: mais uma tabela (`outbox_event`), um publicador agendado e tópicos
  extras (`-retry-*`, `-dlt`) para operar e monitorar.
- Ruim: a tabela cresce sem limite; produção exige expurgo das linhas já
  publicadas. Com várias instâncias do account-service, o publicador atual
  pode enviar a mesma linha duas vezes (aceitável graças à idempotência).
- Ruim: `outbox_event` e `notification` crescem sem limite; produção exige
  expurgo/arquivamento das linhas antigas.
- Ruim: não há teste de contrato ligando `account-service` e
  `notification-service`. Se o JSON do evento mudar de um lado só, nenhum
  teste avisa; por isso ficou fora do escopo (ver "o que eu faria diferente"
  no README).
