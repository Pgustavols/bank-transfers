# ADR 0016 — Correlation ID ponta a ponta

## Contexto

Uma requisição de transferência atravessa o Angular, o `account-service`, o
outbox, o Kafka e o `notification-service`. Sem um identificador comum fica
difícil ligar os logs das diferentes peças quando algo falha ou atrasa.

## Decisão

- O Angular gera um `X-Correlation-Id` (UUID) por requisição HTTP/SSE no
  interceptor.
- O `account-service` lê o header em um filtro de alta precedência, aceita
  apenas caracteres seguros (`[A-Za-z0-9._-]{1,64}`), gera outro quando ausente
  ou inválido, coloca no MDC (`correlationId`) e devolve o valor no response.
- A transferência grava o `correlation_id` na linha do `outbox_event` dentro da
  mesma transação do saldo.
- O `OutboxPublisher` envia o valor como header Kafka `X-Correlation-Id`.
- O consumidor do `notification-service` recupera o header, coloca no MDC e
  registra nos logs; o filtro HTTP do notification-service faz o mesmo para as
  chamadas do frontend.

## Alternativas consideradas

- **Só no HTTP:** simples, mas perde o rastro quando o evento é publicado
  assincronamente pelo outbox ou consumido minutos depois.
- **Guardar apenas no payload JSON:** exigiria mudar o contrato desserializado
  por todos os consumidores; o header Kafka carrega o dado sem alterar o
  payload da transferência.
- **Contexto de observabilidade completo (Micrometer Tracing/OpenTelemetry):**
  seria o próximo passo em produção, com span/trace id; aqui o cupom simples
  resolve o diagnóstico didático sem adicionar infraestrutura.

## Consequências

- Bom: o mesmo id aparece nos logs dos três componentes e no banco, permitindo
  `grep` por uma transferência específica.
- Bom: não muda o contrato do evento (`TransferCompletedEvent`).
- Ruim: eventos antigos de outbox têm `correlation_id` nulo; o consumidor usa
  `transfer-<id>` como fallback.
- Ruim: ainda não há exportação para um APM; o correlation id sozinho não
  substitui métricas, tracing e alertas.
