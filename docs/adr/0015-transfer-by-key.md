# ADR 0015 — Transferência por chave e busca pontual de destinatário

## Contexto

Até aqui, a transferência no frontend escolhia o destino numa lista com todas
as contas de outros usuários (`GET /accounts/directory`). Isso diverge de um
banco digital: o usuário conhece a pessoa por e-mail ou nome de usuário, não
por um diretório aberto de clientes; além disso, o diretório expõe nomes de
titulares a qualquer usuário autenticado e devolve a lista inteira a cada
carregamento.

## Decisão

- **Chave de transferência na conta:** `account.transfer_key` (migration V8),
  preenchida em `POST /accounts/me` a partir do claim `email` do token ou, sem
  ele, `preferred_username`, normalizada (trim + minúsculas). Contas criadas
  antes da migration recebem a chave no próximo `POST /accounts/me`.
- **Índice único filtrado:** `UNIQUE (transfer_key) WHERE transfer_key IS NOT
  NULL` garante uma conta por chave sem impedir contas antigas sem chave (no
  SQL Server um índice único comum aceitaria apenas um `NULL`).
- **Busca pontual:** `GET /accounts/lookup?key=...` devolve apenas `id` e
  `holderName` de uma conta de outro usuário. Chave vazia → `400`, chave não
  encontrada → `404`, própria conta → `422`. Não há listagem pública de contas.
  `GET /accounts/directory` foi removido.
- **Frontend:** o formulário de transferência pede "E-mail ou usuário do
  destinatário"; ao revisar, chama o lookup e exibe o nome do titular antes da
  confirmação. O carregamento da dashboard não baixa mais a lista de contas.

## Alternativas consideradas

- **Manter o diretório e só adicionar um campo de busca:** continuaria
  expondo a lista de titulares; o campo de busca é o fluxo principal.
- **Resolver a chave direto no `POST /transfers`:** exigiria mudar o contrato
  da transferência e a tela não conseguiria mostrar o titular antes de
  confirmar; o lookup separado mantém a revisão da transferência.
- **Chave como `sub` do Keycloak:** é opaco e não é o que o usuário conhece;
  e-mail/username é o que ele compartilha para receber dinheiro.

## Consequências

- Bom: o usuário informa algo que conhece; a API não lista contas; a resposta
  do lookup continua mínima (`id` + titular).
- Bom: o índice único filtrado protege contra duas contas com a mesma chave e
  convive com o backlog existente.
- Ruim: contas antigas só ganham chave quando o dono faz novo `POST
  /accounts/me`; até lá não são encontradas pelo lookup.
- Ruim: mudar e-mail/username no Keycloak não atualiza a chave já gravada
  (`assignTransferKeyIfAbsent` só preenche quando ausente); uma etapa futura
  pode tratar alteração de chave.
