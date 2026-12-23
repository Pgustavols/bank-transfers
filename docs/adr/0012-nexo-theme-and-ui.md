# ADR 0012 — Tema de login Nexo e shell Angular com Reactive Forms

## Contexto

A interface anterior usava Angular Material 21 (tema `azure-blue`) e o login
abria com o tema padrão do Keycloak. O projeto passou a querer a identidade
visual **Nexo** já na tela de login e no app, com menos dependências no
frontend e um fluxo de transferência em duas etapas (dados → revisão) em que a
API só é chamada depois da confirmação do usuário.

## Decisão

- **Tema de login `keycloak/themes/nexo/login`:** `theme.properties` herda de
  `parent=keycloak`, adiciona `resources/css/nexo.css` e mensagens próprias em
  `pt-BR`/`en`. Os templates `login/template.ftl` e `login/login.ftl` são
  sobrescritos apenas para o layout visual (painel esquerdo com marca, chamada
  e selo; painel direito com o formulário e a dica de demonstração) e reutilizam
  o markup e os atributos do formulário original do Keycloak — validação, botão
  de exibir senha, link de cadastro e redirecionamento para o Angular continuam
  sendo os do Keycloak. O Compose monta `./keycloak/themes/nexo` em
  `/opt/keycloak/themes/nexo:ro`; o realm `minibanco` define `displayName:
  Nexo`, `loginTheme: nexo`, internacionalização habilitada (`pt-BR` como padrão
  e `en` como alternativa).
- **Shell Nexo sem biblioteca de UI:** `NexoShellComponent`
  (`frontend/src/app/nexo/nexo-shell.component.*`) é standalone, usa
  Reactive Forms e `CurrencyPipe` em `pt-BR`, e apresenta navegação lateral
  (Minha conta, Transferência, Notificações), saldo com opção de ocultar,
  ações de depósito/saque e seletor de destinatários. Não há Angular Material
  nem Tailwind.
- **Operações delegadas ao componente pai:** o shell só emite eventos
  (`transferRequested`, `cashRequested`, `notificationsOpened`,
  `logoutRequested`). `DashboardPage` mantém o estado dos dados, chama os
  serviços HTTP e devolve o resultado para o shell; clicar em **Revisar** não
  chama a API.
- **Transferência em duas etapas:** a revisão valida destinatário, valor e
  saldo localmente; a confirmação emite `transferRequested` e só volta para a
  conta após o sucesso da API. Depósito e saque usam `FormGroup` próprio e
  `Idempotency-Key` gerada no serviço.
- **Remoção do Material:** `@angular/material` e `@angular/cdk` saíram do
  `package.json`, `material-theme.scss` e as páginas antigas foram removidas e
  `registerLocaleData(localePt, 'pt-BR')` foi registrado uma vez em `main.ts`.

## Alternativas consideradas

- **Manter Angular Material:** traria componentes prontos, mas aumentava o
  bundle, dependia de fontes externas e ficava distante do visual proposto para
  a Nexo. O CSS escopado do shell cobre o escopo mínimo com menos dependências.
- **Copiar o template HTML/Freemarker do Keycloak:** permitiria um layout mais
  livre, porém exigiria manter validação, erros, cadastro e fluxos do Keycloak
  manualmente a cada atualização; herdar de `keycloak` é mais seguro.
- **Tailwind no frontend:** exigiria mais uma dependência e etapa de build; um
  CSS pequeno no componente já resolve o layout.

## Consequências

- Bom: login e aplicação compartilham a identidade Nexo; o bundle inicial do
  Angular caiu de cerca de 448 kB (com Material) para cerca de 304 kB e não
  depende mais das fontes do Google.
- Bom: o fluxo de revisão evita transferências acidentais e mantém a API como
  única fonte de verdade para saldo e erros (`ProblemDetail`).
- Ruim: o CSS do tema depende dos seletores do tema clássico `keycloak` do
  Keycloak 26; se a instalação usar só `keycloak.v2` ou o HTML base mudar, os
  seletores precisam ser conferidos na tela.
- Ruim: sem biblioteca de componentes, acessibilidade e estilos do shell são
  responsabilidade do projeto.
- Ruim: o tema extra é montado no Compose local; os manifestos Kubernetes do
  kind precisam de ConfigMap/volume próprio se o mesmo visual for desejado lá.
- Ruim: o realm versionado continua sem usuários; recriar o container do
  Keycloak apaga os usuários de dev e eles precisam se cadastrar de novo.
