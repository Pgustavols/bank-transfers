# ADR 0013 — Notificações por dono e histórico de movimentações

## Contexto

Duas necessidades surgiram junto com as telas finais do app:

1. `GET /notifications` devolvia todas as notificações gravadas. Com mais de um
   usuário no mesmo Keycloak, cada pessoa precisa ver apenas os avisos das
   transferências em que é dona da conta de origem ou de destino — e isso deve
   ser garantido no servidor, não só escondido na interface.
2. A tela **Minha conta** mostra "Movimentações recentes" (depósitos, saques e
   transferências), dados que a API de contas ainda não expunha.

O `notification-service` tem banco próprio e não pode consultar as tabelas do
`account-service`. Além disso, o projeto evita ledger de dupla entrada
(ADR 0003); o histórico aqui é apenas uma lista de conveniência para a tela.

## Decisão

- **O dono viaja no evento:** `TransferCompletedEvent` ganhou
  `fromOwnerSubject` e `toOwnerSubject`, preenchidos pelo `account-service`
  com o `owner_subject` das contas no momento da transferência. O
  `notification-service` mantém a própria cópia do contrato e grava esses
  subjects na tabela `notification` (migração `V3`, colunas anuláveis). O
  payload da API continua sem expor subjects.
- **Filtro no servidor por subject do JWT:** o `notification-service` virou
  um OAuth2 resource server (Spring Security + `spring-boot-starter-security-oauth2-resource-server`,
  igual ao `account-service`). Sem token a API responde 401;
  `GET /notifications` consulta
  `from_owner_subject = sub OR to_owner_subject = sub`, com o `sub` lido do
  token validado. O `service` recebe um `CurrentUser` e é testado com mock;
  a integração usa `jwt()`.
- **Notificações antigas:** linhas gravadas antes da migração ficam com
  subjects nulos e não aparecem para ninguém. É uma escolha segura (não vaza
  aviso de terceiros) e aceitável em um ambiente demonstrativo.
- **Histórico de movimentações no account-service:** nova entidade/tabela
  `account_movement` (migração `V7`) com tipo
  (`DEPOSIT`, `WITHDRAWAL`, `TRANSFER_IN`, `TRANSFER_OUT`), valor,
  contraparte (id e nome como snapshot) e data. Cada depósito, saque ou
  transferência grava a(s) linha(s) na **mesma transação** do saldo.
  `GET /accounts/{id}/movements` devolve as 10 mais recentes e passa pela
  mesma regra de dono das outras operações (401 sem token, 403 para conta de
  outro usuário).
- **Interface:** o shell Angular exibe as movimentações e as notificações já
  filtradas pelo back-end; a direção ("recebida"/"enviada") é derivada
  comparando a conta logada com `fromAccountId`/`toAccountId`.

## Alternativas consideradas

- **Filtrar apenas no frontend:** simples, mas qualquer chamada direta à API
  continuaria entregando notificações de outros usuários. Descartado.
- **Consultar o account-service a partir do notification-service:** exigiria
  chamada síncrona entre serviços e conhecimento de contas, acoplando os dois
  e adicionando latência/falha em cascata. Os subjects já são conhecidos na
  origem e viajam de graça no evento.
- **Publicar um evento por dono:** duplicaria o volume no Kafka e exigiria
  duas chaves de idempotência; o filtro por coluna resolve sem novo tópico.
- **Ledger de dupla entrada para as movimentações:** seria mais fiel a um
  banco real, mas está fora do escopo declarado do projeto; a tabela de
  histórico é apenas de leitura/UI e não participa do cálculo de saldo.

## Consequências

- Bom: isolamento entre usuários validado por testes de integração (401 sem
  token e cada subject vendo só as próprias transferências), sem chamada
  entre serviços.
- Bom: o histórico nasce transacional com o saldo; se a transferência falha,
  nenhuma movimentação é gravada.
- Ruim: o contrato do evento cresceu; versões antigas do notification-service
  não conhecem os campos novos, e o teste de contrato entre serviços segue
  fora do escopo (limitação registrada no README).
- Ruim: notificações anteriores à migração ficam invisíveis; em produção isso
  exigiria backfill consultando o account-service ou aceitar o histórico
  parcial, conforme a política do produto.
- Ruim: se um usuário mudar de subject no provedor de identidade, o histórico
  antigo não o acompanha; é o trade-off de guardar snapshot em vez de uma FK
  entre bancos.
