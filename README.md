# bank-transfers

[![CI](https://github.com/Pgustavols/bank-transfers/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Pgustavols/bank-transfers/actions/workflows/ci.yml)

Sistema de transferências bancárias em microsserviços para estudar e demonstrar
boas práticas de back-end: consistência transacional, concorrência, mensageria,
segurança e containers.

O projeto está em construção seguindo o roadmap em [`CLAUDE.md`](CLAUDE.md).
A documentação completa (arquitetura, como rodar, tabela de erros e ADRs) será
escrita na Etapa 14.

## Limitações conhecidas e o que eu faria diferente

- **Crescimento das tabelas:** `outbox_event` (account-service) e
  `notification` (notification-service) crescem sem limite; em produção
  precisariam de expurgo/arquivamento periódico.
- **Teste de contrato entre serviços:** não há teste que ligue o JSON escrito
  pelo `account-service` ao formato lido pelo `notification-service`; uma
  mudança de schema de um lado só seria detectada em execução. Ficou fora do
  escopo (ver `CLAUDE.md`); o ideal seria um teste de contrato (ex.: Pact ou
  Schema Registry) compartilhado entre os módulos.
- **Idempotência do consumidor:** a garantia depende do índice único
  `UNIQUE (transfer_id)` e do retry; não há limpeza das chaves processadas.
