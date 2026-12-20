# ADR 0004 — Kafka para notificações e outbox para publicar

## Contexto

O `notification-service` precisa saber que uma transferência foi concluída,
sem que o `account-service` dependa dele. Publicar direto no Kafka é simples,
mas não é atômico com o banco: se o broker estiver fora do ar depois do
commit, o evento se perde e o saldo muda sem notificação.

## Decisão

Publicar o evento `transfer-completed` no Kafka **depois do commit**, com
`@TransactionalEventListener(phase = AFTER_COMMIT)`. Se a transação falhar ou
o lock otimista recusar o commit, nada é publicado.

A publicação direta é uma etapa intermediária. A decisão de arquitetura é
migrar para o padrão **Outbox** na Etapa 11: gravar o evento na mesma
transação da transferência (`outbox_event`) e um publicador lê a tabela e
envia ao Kafka com retry e backoff. O consumidor também passa a ser
idempotente (chave do evento), e falhas persistentes vão para uma **DLQ**.

## Alternativas consideradas

- **Chamada HTTP síncrona** do account para o notification: acopla
  disponibilidade e latência; se o notification cair, a transferência falha
  ou perde a notificação.
- **Publicar antes do commit**: o evento pode sair para uma transferência
  que depois sofre rollback.
- **Outbox desde o início**: correto, mas a Etapa 8 tinha o objetivo de
  entender o Kafka primeiro; o outbox entra depois, com o problema na mão.

## Consequências

- Bom: hoje o fluxo é simples e o evento sai só de transações commitadas.
- Ruim (hoje): falha do broker após o commit perde o evento.
- Bom (Etapa 11): outbox fecha essa janela e permite retry/DLQ.
- Ruim (Etapa 11): mais uma tabela, um publicador agendado e um consumidor
  idempotente para manter.
