# Feature Specification: Menu de Configuração

**Feature Branch**: `madruga665/feat-settings-menu`  
**Spec Directory**: `specs/012-settings-menu`  
**Created**: 2026-12-12  
**Status**: Clarified  
**Harness**: `agy`  
**Porte**: `media`  
**Input**: PRD "Menu de Configuração (`madruga665-pdf-reader`)"

---

## Clarifications

### Session 2026-12-12

Auditoria técnica da especificação frente ao código real do repositório (`MainActivity`, `AppScreen`, `HomeScreen`, `HomeViewModel`, `HomeViewState`, `HomeIntent`, `PdfReaderTheme`, `PdfReaderDatabaseSchema`, `SqlitePdfDocumentStore`, `PdfReaderAppStorage`, `BackupModels`, `BackupMerger`, `SqliteBackupValidator`, `SqliteBackupRepository`, `BackupDialogs`). Todas as decisões abaixo são estritamente técnicas e preservam 100% das decisões de produto aprovadas no PRD (1A, 2B, 3A):

- Q: É necessário alterar a versão do esquema SQLite (`PRAGMA user_version`) para salvar a preferência de tema em `app_settings`? → A: Não. A tabela `app_settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)` já existe desde `SCHEMA_VERSION = 1` (esquema atual `SCHEMA_VERSION = 2`). Basta registrar a constante `SETTING_THEME_MODE = "theme_mode"` em `PdfReaderDatabaseSchema`, armazenando os valores canônicos `"system"`, `"light"` ou `"dark"`. Isso evita qualquer migração destrutiva e mantém compatibilidade nativa com bancos existentes e backups `.db` das versões `1` e `2`.
- Q: Como garantir leitura segura e fallback contra valores ausentes, vazios ou corrompidos em `app_settings`? → A: O enum puro Kotlin `AppThemeMode` (`SYSTEM`, `LIGHT`, `DARK`) fornece `fromStorageValue(raw: String?): AppThemeMode` com normalização `trim().lowercase()`, retornando `AppThemeMode.SYSTEM` para `null`, vazio ou qualquer valor desconhecido (`RN-01`, `RN-04`, `CA-06`). A resolução booleana de modo escuro é encapsulada na função pura `resolveDarkTheme(isSystemInDarkTheme: Boolean): Boolean` (`RN-02`, `RN-03`, `RNF-06`).
- Q: Como propagar a troca de tema imediatamente para todo o app (Configurações, Home, Leitor, diálogos, snackbars e barras de status/navegação do Android) sem reiniciar a Activity? → A: `SqlitePdfDocumentStore` expõe `observeThemeMode(): Flow<AppThemeMode>` apoiado no seu `changeSignal` interno (atualizado tanto em `setThemeMode` quanto em `replaceDatabaseSnapshot`) e encapsulado por `ThemePreferencesRepository` / `SqliteThemePreferencesRepository`. O `SettingsViewModel` (escopo de Activity em `MainActivity`) mantém `themeMode` reativo em `SettingsViewState` (com atualização otimista imediata na seleção + gravação em `Dispatchers.IO`). O root do `MainActivity` aplica `PdfReaderTheme(themeMode = settingsViewState.themeMode)` envolvendo todas as telas e diálogos; como `isSystemInDarkTheme()` é consultado exclusivamente em `Theme.kt`, todas as telas (incluindo `AdaptiveReaderScaffold` e todos os diálogos/snackbars) e as barras do sistema (via `SideEffect` com `WindowCompat.getInsetsController` e `window.decorView.setBackgroundColor`) atualizam imediatamente sem recriar a Activity (`RN-02`, `RN-03`, `RF-04`).
- Q: Onde deve residir o fluxo MVI e os launchers SAF de Backup e Restauração após a migração da barra superior da Home para Configurações? → A: O estado e os handlers de Backup e Restauração (`isBackupDialogVisible`, `isBackupInProgress`, `pendingRestorePreview`, `OpenBackupDialog`, `DismissBackupDialog`, `ExportBackupToUri`, `InspectBackupUri`, `SelectRestoreMode`, `ConfirmRestore`, `DismissRestorePreview`, além da revalidação de disponibilidade pós-restauração) migram para o `SettingsViewModel` (`ui/settings/`), mantendo os mesmos diálogos Neo-Brutalism (`BackupActionsDialog`, `RestorePreviewDialog`) e a mesma estrutura de feedback (`Toast`/`Snackbar`) sem degradação (`RN-06`, `RF-07`). No `MainActivity`, os `ActivityResultLauncher` existentes (`createBackupLauncher` e `openBackupLauncher`) passam a encaminhar as URIs selecionadas diretamente para `settingsViewModel.onIntent(...)`, e `HomeScreen` tem o botão de Backup removido da `TopAppBar` e substituído pelo botão **Configurações** (`Icons.Default.Settings`), preservando **Fixar pasta** e **Abrir PDF** (`RN-05`, `RF-01`, `RF-06`).
- Q: Como garantir que a Tela Inicial reflita imediatamente os dados restaurados via Configurações ao retornar? → A: `SqlitePdfDocumentStore.replaceDatabaseSnapshot(...)` grava documentos, pastas favoritas, anotações, velocidade padrão global e `theme_mode` na mesma transação atômica e aciona `notifyChanged()`. Isso atualiza imediatamente os fluxos `observeRecents()`, `observeFavoriteFolders()` (já coletados pelo `HomeViewModel`) e `observeThemeMode()` (coletado pelo `SettingsViewModel`), além de `SettingsViewModel.confirmRestore()` revalidar a disponibilidade dos PDFs restaurados e `MainActivity` disparar `HomeIntent.Refresh` ao retornar de `AppScreen.Settings` para `AppScreen.Home` (`RN-06`, `RF-07`, `CA-07`).
- Q: Como preservar a tela de Configurações e diálogos abertos durante troca de tema, rotação ou recriação da Activity? → A: `AppScreen` recebe a rota `data object Settings : AppScreen`. `MainActivity` já declara `android:configChanges="orientation|screenSize|smallestScreenSize|screenLayout|uiMode"` e passa a persistir `KEY_ACTIVE_SCREEN` em `onSaveInstanceState` / restaurá-lo em `onCreate` (diferenciando `Home`, `Settings` e `Reader` sem reabrir o leitor indevidamente). Como `SettingsViewModel` é retido por `by viewModels`, o estado da tela e de eventuais diálogos abertos (`BackupActionsDialog`, `RestorePreviewDialog`) permanece intacto tanto em trocas de tema quanto em rotações (`RN-08`, `RNF-05`).
- Q: Como integrar o tema ao Backup e Restauração `.db` com compatibilidade retroativa? → A: `BackupPayload` e `BackupSummary` recebem `val themeMode: AppThemeMode = AppThemeMode.SYSTEM` como último parâmetro com default (zero quebra de chamadores). Na exportação, `SqliteBackupRepository` grava `SETTING_THEME_MODE` com o valor atual antes de exportar o `.db` e inclui `themeMode` no `BackupSummary`. Na importação, `SqliteBackupValidator` lê `settings[SETTING_THEME_MODE]` via `AppThemeMode.fromStorageValue(...)` (backups antigos v1/v2 sem a chave ou com valor inválido assumem `SYSTEM` sem erro — `RF-09`, `CA-10`). `BackupMerger.merge` aplica exatamente `RN-07`: em `REPLACE` retorna `incoming.themeMode`; em `MERGE` adota `incoming.themeMode` apenas quando `local.themeMode == AppThemeMode.SYSTEM && incoming.themeMode != AppThemeMode.SYSTEM`, preservando o tema local caso contrário (`CA-08`, `CA-09`). `RestorePreviewDialog` passa a exibir a linha `"Tema do aplicativo"` no resumo.

---

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Acesso ao Menu de Configurações com Barra Superior Enxuta na Tela Inicial (Priority: P1)

Como usuário do `madruga665-pdf-reader`, quero encontrar um botão de **Configurações** (ícone de engrenagem) na barra superior da Tela Inicial — no lugar do antigo botão de Backup e Restauração — para abrir uma tela dedicada e organizada por seções extensíveis (**Aparência** e **Dados e Backup**) e retornar facilmente à Tela Inicial pelo botão Voltar ou gesto do sistema.

**Why this priority**: Estabelece o ponto de entrada principal da funcionalidade, limpa a `TopAppBar` da Tela Inicial e cria a estrutura extensível de Configurações necessária para o tema e futuras preferências (`RN-05`, `RN-08`, `RF-01`, `RF-02`, `RF-06`, `CA-01`, `CA-02`).

**Independent Test**: Abrir a Tela Inicial, confirmar ausência do botão de Backup na `TopAppBar`, presença do ícone de engrenagem (**Configurações**) ao lado de **Fixar pasta** e **Abrir PDF**, tocar em Configurações para verificar título `"Configurações"`, botão voltar e seções **Aparência** e **Dados e Backup**, rotacionar a tela confirmando permanência em Configurações e retornar à Tela Inicial tanto pelo botão superior quanto pelo botão/gesto Voltar do Android.

**Acceptance Scenarios**:

1. **Given** o usuário abre o aplicativo na Tela Inicial (`HomeScreen`) (`CA-01`, `RN-05`, `RF-01`, `RF-06`), **When** visualiza a barra superior (`TopAppBar`), **Then** o ícone de **Backup e Restauração** não é mais exibido na `TopAppBar`, o botão de **Configurações** (ícone de engrenagem) está visível e acessível, e as ações de **Fixar pasta** e **Abrir PDF** permanecem presentes e funcionais.
2. **Given** o usuário na Tela Inicial (`CA-02`, `RF-02`), **When** toca no ícone de **Configurações**, **Then** abre a tela dedicada com barra superior contendo título **"Configurações"** e botão de voltar, exibindo as seções extensíveis **Aparência** (com seletor de tema) e **Dados e Backup** (com acesso a Backup e Restauração).
3. **Given** o usuário na tela de Configurações (`CA-02`, `RN-08`, `RNF-05`), **When** rotaciona o dispositivo, **Then** permanece na tela de Configurações sem perder estado nem abrir o leitor indevidamente; **When** toca no botão de voltar da barra superior ou usa o botão/gesto Voltar do sistema Android, **Then** retorna à Tela Inicial sem erro.

---

### User Story 2 - Seleção Manual de Tema, Aplicação Imediata Global e Persistência Local em SQLite (Priority: P1)

Como leitor que prefere definir manualmente o tema claro ou escuro no aplicativo (ou acompanhar automaticamente o tema do sistema Android), quero selecionar entre **Seguir o sistema**, **Claro** e **Escuro** na seção **Aparência** das Configurações, ver a mudança aplicada instantaneamente em todas as telas, diálogos e barras de sistema sem reiniciar o app, e ter minha escolha salva automaticamente no banco local com fallback seguro para **Seguir o sistema**.

**Why this priority**: Entrega o valor central de personalização visual do produto sem depender das configurações globais do Android (`RN-01`, `RN-02`, `RN-03`, `RN-04`, `RF-03`, `RF-04`, `RF-05`, `CA-03`, `CA-04`, `CA-05`, `CA-06`).

**Independent Test**: Em instalação limpa, validar **Seguir o sistema** ativo e acompanhando alternância claro/escuro do Android; alternar entre **Escuro**, **Claro** e **Seguir o sistema** verificando resposta imediata em Configurações, barras de sistema, Home, Leitor de PDF e diálogos; rotacionar e reiniciar o app validando persistência no SQLite (`app_settings`); simular chave ausente ou corrompida em `app_settings` confirmando fallback seguro para **Seguir o sistema** sem crash.

**Acceptance Scenarios**:

1. **Given** uma instalação limpa sem preferência de tema salva (`CA-03`, `RN-01`, `RN-03`), **When** o aplicativo inicia e o usuário abre Configurações, **Then** a opção **Seguir o sistema** está ativa e selecionada na seção **Aparência**, e o aplicativo acompanha automaticamente alterações entre tema claro e escuro do sistema Android.
2. **Given** o usuário na seção **Aparência** da tela de Configurações (`CA-04`, `RN-02`, `RF-03`, `RF-04`), **When** seleciona **Escuro**, depois **Claro** e depois **Seguir o sistema**, **Then** cada escolha é refletida visualmente como opção selecionada e aplicada imediatamente (sem reiniciar o app) na tela de Configurações e nas cores/ícones das barras de status e navegação do sistema; ao retornar à Tela Inicial e abrir um PDF no Leitor, o tema selecionado permanece aplicado consistentemente em todas as telas, diálogos e snackbars.
3. **Given** que o usuário selecionou **Escuro** (ou **Claro**) nas Configurações (`CA-05`, `RN-08`, `RF-05`), **When** rotaciona o dispositivo ou fecha completamente o aplicativo e o reabre, **Then** o aplicativo restaura a escolha salva na tabela `app_settings` do SQLite local e mantém o tema aplicado e selecionado nas Configurações.
4. **Given** um banco SQLite local sem chave de tema ou contendo valor vazio/corrompido/desconhecido para a chave de tema em `app_settings` (`CA-06`, `RN-04`, `RF-05`), **When** o aplicativo lê a preferência de tema, **Then** nenhum erro ou crash ocorre e o aplicativo utiliza **Seguir o sistema**.

---

### User Story 3 - Backup e Restauração Completos em Configurações com Política Determinística de Tema e Retrocompatibilidade (Priority: P1)

Como usuário que faz backup local `.db` dos seus dados de leitura, quero acessar **Backup e Restauração** dentro da seção **Dados e Backup** das Configurações mantendo 100% dos recursos existentes (exportar `.db`, importar `.db` com validação/prévia, modos Substituir e Mesclar, e atualização imediata da Tela Inicial), com minha preferência de tema incluída no backup segundo regras determinísticas e compatível com backups antigos que não possuem chave de tema.

**Why this priority**: Garante zero regressão na migração do ponto de entrada de Backup/Restauração e entrega portabilidade completa da preferência de tema no arquivo `.db` (`RN-06`, `RN-07`, `RF-06`, `RF-07`, `RF-08`, `RF-09`, `CA-07`, `CA-08`, `CA-09`, `CA-10`).

**Independent Test**: A partir de Configurações → **Dados e Backup** → **Backup e Restauração**, exportar backup `.db` com tema **Escuro**, mudar tema local para **Claro**, importar o backup verificando prévia (incluindo tema) e testar: (1) **Substituir** (tema volta imediatamente para **Escuro** e dados da Home atualizam ao voltar), (2) **Mesclar** com local em **Seguir o sistema** vs. local em **Claro** (adota **Escuro** no primeiro caso, preserva **Claro** no segundo), e (3) importação de backup `.db` antigo sem chave de tema em ambos os modos sem erro.

**Acceptance Scenarios**:

1. **Given** o usuário na tela de Configurações (`CA-07`, `RN-06`, `RF-06`, `RF-07`), **When** aciona **Backup e Restauração** na seção **Dados e Backup**, **Then** consegue exportar um backup `.db`, importar um backup `.db` com validação e prévia (`RestorePreviewDialog`), escolher entre **Substituir** ou **Mesclar**, receber confirmações/mensagens de erro claras e, ao retornar à Tela Inicial após restaurar, visualizar imediatamente os documentos recentes, pastas favoritas e demais dados atualizados.
2. **Given** um backup `.db` exportado enquanto o tema estava configurado como **Escuro** e o aplicativo local posteriormente alterado para **Claro** (`CA-08`, `RN-07`, `RF-08`), **When** o usuário importa esse backup via Configurações escolhendo **Substituir**, **Then** a preferência de tema volta para **Escuro** e a interface muda imediatamente para o tema escuro.
3. **Given** um aplicativo local em **Seguir o sistema** e um backup `.db` com tema **Escuro** (`CA-09`, `RN-07`, `RF-08`), **When** o usuário importa em modo **Mesclar**, **Then** o tema passa imediatamente para **Escuro**; inversamente, dado o aplicativo local em **Claro** e o mesmo backup `.db` com tema **Escuro**, **When** importa em modo **Mesclar**, **Then** o tema local **Claro** é preservado.
4. **Given** um arquivo de backup `.db` válido gerado por uma versão anterior sem chave de tema em `app_settings` (`CA-10`, `RN-07`, `RF-09`), **When** o usuário importa esse backup via Configurações em modo **Substituir** ou **Mesclar**, **Then** o backup é validado e restaurado sem falhas, assumindo **Seguir o sistema** como valor do backup (aplicando **Seguir o sistema** em Substituir e preservando o tema local personalizado em Mesclar).

---

### User Story 4 - Identidade Visual Neo-Brutalism, Responsividade Celular/Tablet e Qualidade de Build (Priority: P2)

Como usuário em smartphone, dobrável ou tablet (retrato ou paisagem), quero que a tela de Configurações apresente estética Neo-Brutalism consistente nos modos claro e escuro (Catppuccin Mocha), layout responsivo sem cortes ou sobreposições com rolagem vertical fluida, e qualidade assegurada por testes unitários JVM e build debug limpo.

**Why this priority**: Assegura excelência visual, ergonomia adaptativa e conformidade com os portões de qualidade do projeto (`RNF-01`, `RNF-02`, `RNF-03`, `RNF-04`, `RNF-05`, `RNF-06`, `CA-11`).

**Independent Test**: Renderizar a tela de Configurações em celular (retrato/paisagem) e tablet (retrato/paisagem) nos temas Claro e Catppuccin Mocha Escuro verificando bordas, sombras deslocadas, contraste WCAG e rolagem vertical sem cortes; executar `./gradlew testDebugUnitTest` e `./gradlew assembleDebug` com JDK 21 validando 100% de sucesso.

**Acceptance Scenarios**:

1. **Given** um dispositivo compacto (celular) ou expandido (tablet/dobrável) em retrato ou paisagem nos temas claro e escuro Catppuccin Mocha (`CA-11`, `RNF-01`, `RNF-02`), **When** o usuário abre a tela de Configurações e rola seu conteúdo, **Then** cabeçalhos de seção, opções de tema e item de Backup e Restauração respeitam fielmente o tema Neo-Brutalism (bordas, sombras deslocadas, tipografia e contraste WCAG) sem cortes, sobreposições ou elementos inacessíveis.
2. **Given** o repositório com a funcionalidade implementada (`CA-11`, `RNF-06`), **When** são executados `./gradlew testDebugUnitTest` e `./gradlew assembleDebug` (com JDK 21 executando Gradle), **Then** todos os testes unitários JVM (incluindo modelo de tema, fallback seguro, resolução `darkTheme`, persistência em `app_settings`, regras de backup Substituir/Mesclar, política de layout e `SettingsViewModel`) e a compilação do APK debug concluem com 100% de sucesso.

---

### Edge Cases

- **Valor ausente, vazio, com espaços ou desconhecido em `app_settings.theme_mode` (`RN-04`, `CA-06`)**: `AppThemeMode.fromStorageValue(...)` normaliza com `trim().lowercase()` e faz fallback silencioso para `AppThemeMode.SYSTEM` sem lançar exceção ou crash.
- **Alteração do tema do sistema operacional enquanto o app está em **Seguir o sistema** vs. tema manual (`RN-02`, `RN-03`)**: quando em `SYSTEM`, a mudança de `uiMode` do Android recompõe imediatamente `PdfReaderTheme` para o novo tema; quando em `LIGHT` ou `DARK`, o tema manual escolhido permanece travado ignorando alterações do sistema.
- **Rotação de tela ou troca de tema com diálogo de Backup/Prévia aberto (`RN-08`, `RNF-05`)**: rotacionar o dispositivo ou alternar o tema dentro de Configurações preserva `AppScreen.Settings`, a posição da tela e o estado de diálogos abertos (`BackupActionsDialog`, `RestorePreviewDialog`) no `SettingsViewModel`, sem retornar à Home nem reabrir o leitor.
- **Cancelamento do seletor SAF de Exportar/Importar Backup ou erro de E/S (`RN-06`)**: cancelar o seletor do sistema (`uri == null`) não dispara erro nem altera dados; erros de arquivo vazio, não SQLite, corrompido, versão de esquema incompatível ou falha de escrita exibem mensagem clara na tela de Configurações sem crash nem perda de dados locais.
- **Backup `.db` v1 (sem tabela `pdf_annotations` e sem chave `theme_mode`) ou v2 antigo (sem chave `theme_mode`) (`RF-09`, `CA-10`)**: validado e restaurado sem erro, tratando `themeMode = AppThemeMode.SYSTEM` como valor do backup.
- **Restauração em modo Mesclar para todas as 9 combinações de `(tema local, tema do backup)` (`RN-07`, `CA-09`)**: somente `(SYSTEM, LIGHT) -> LIGHT` e `(SYSTEM, DARK) -> DARK` alteram o tema local; todas as demais combinações preservam o tema local.
- **Backup exportado de instalação limpa antes de qualquer troca manual de tema (`RN-07`)**: a exportação inclui explicitamente a chave `theme_mode = "system"` em `app_settings`, garantindo consistência na prévia e na restauração em outros dispositivos.
- **Telas pequenas em modo paisagem (`RNF-02`, `CA-11`)**: todo o conteúdo da tela de Configurações suporta rolagem vertical fluida (`verticalScroll`) para que nenhuma opção fique cortada ou inacessível em janelas de altura reduzida.

---

## Requirements *(mandatory)*

### Regras de Negócio

- **RN-01 (Opções válidas e padrão inicial de tema)**: O tema do aplicativo possui exatamente 3 modos válidos: **Seguir o sistema**, **Claro** e **Escuro**. Em instalações novas ou quando não houver registro válido salvo, o padrão obrigatório é **Seguir o sistema**.
- **RN-02 (Aplicação global e imediata)**: Selecionar qualquer modo de tema deve atualizar a aparência do app imediatamente (sem reiniciar) em todas as telas (`HomeScreen`, tela de Configurações, `ReaderScreen`, diálogos, snackbars e cores/ícones das barras de status e navegação do sistema).
- **RN-03 (Reatividade no modo Seguir o sistema)**: Enquanto **Seguir o sistema** estiver ativo, alterações no tema claro/escuro do sistema operacional Android devem continuar refletindo automaticamente no aplicativo.
- **RN-04 (Fallback seguro contra valor inválido)**: Se o registro salvo em `app_settings` estiver ausente, vazio ou contiver valor desconhecido, o aplicativo deve assumir **Seguir o sistema** sem gerar erro ou crash.
- **RN-05 (Barra superior da Tela Inicial enxuta)**: A barra superior da Tela Inicial deixa de exibir o botão de Backup e Restauração e passa a exibir o botão de **Configurações**, preservando as ações de **Fixar pasta** e **Abrir PDF**.
- **RN-06 (Paridade funcional de Backup e Restauração)**: Mover o ponto de entrada de Backup e Restauração para dentro da tela de Configurações não pode remover nem degradar nenhuma funcionalidade já existente (exportação `.db`, validação/prévia na importação, modos Substituir/Mesclar, mensagens de erro/sucesso e atualização imediata dos dados na Tela Inicial após a restauração).
- **RN-07 (Política determinística de tema no Backup/Restauração `.db`)**:
  - **Exportação**: o arquivo `.db` exportado inclui a preferência de tema atualmente salva.
  - **Importação em modo Substituir**: aplica o tema presente no backup imediatamente após a restauração; se o backup não contiver preferência de tema (versão anterior), aplica **Seguir o sistema**.
  - **Importação em modo Mesclar**: se o tema local estiver no padrão (**Seguir o sistema**) e o backup trouxer um tema explicitamente personalizado (**Claro** ou **Escuro**), adota o tema do backup e aplica imediatamente; caso o usuário já possua um tema local personalizado (ou o backup esteja no padrão/sem chave de tema), preserva o tema local.
- **RN-08 (Preservação do estado de navegação e rotação)**: Rotacionar o dispositivo ou alternar o tema enquanto estiver na tela de Configurações deve manter o usuário na tela de Configurações sem perder estado nem fechar diálogos abertos indevidamente.

### Functional Requirements

- **RF-01 [Essencial] — Botão de Configurações na barra superior da Tela Inicial**: A `TopAppBar` da Tela Inicial (`HomeScreen`) DEVE exibir um botão acessível com ícone de engrenagem (**Configurações**) que navega para a tela dedicada de Configurações. *(Aceite: CA-01, CA-02)*
- **RF-02 [Essencial] — Tela dedicada de Configurações com navegação de retorno e estrutura por seções**: O aplicativo DEVE oferecer uma tela dedicada de Configurações contendo barra superior com título **"Configurações"** e botão de voltar para a Tela Inicial (suportando também o botão/gesto Voltar do sistema Android), exibindo o conteúdo organizado em seções claras e extensíveis (**Aparência** e **Dados e Backup**). *(Aceite: CA-02)*
- **RF-03 [Essencial] — Seletor de Tema com 3 opções na seção Aparência**: Dentro da seção **Aparência** da tela de Configurações, o usuário DEVE visualizar qual opção de tema está ativa e alternar livremente entre as 3 opções mutuamente exclusivas: **Seguir o sistema**, **Claro** e **Escuro**. *(Aceite: CA-03, CA-04)*
- **RF-04 [Essencial] — Aplicação imediata e global do tema**: Ao escolher **Claro**, **Escuro** ou **Seguir o sistema**, o sistema DEVE aplicar imediatamente o tema Neo-Brutalism correspondente (claro, Catppuccin Mocha escuro ou acompanhamento dinâmico do sistema Android) em toda a interface do app (incluindo tela de Configurações, Tela Inicial, Leitor de PDF, diálogos e barras de status/navegação do sistema), sem reiniciar o aplicativo. *(Aceite: CA-03, CA-04)*
- **RF-05 [Essencial] — Persistência local da preferência de tema no SQLite**: Ao alterar o tema, o sistema DEVE persistir automaticamente a escolha na tabela `app_settings` do banco SQLite local (`pdf_reader.db`) e restaurá-la na abertura seguinte do aplicativo, aplicando **Seguir o sistema** como fallback seguro caso o valor esteja ausente ou inválido. *(Aceite: CA-05, CA-06)*
- **RF-06 [Essencial] — Migração do botão de Backup e Restauração da Tela Inicial para Configurações**: O botão de **Backup e Restauração** DEVE ser removido da `TopAppBar` da Tela Inicial (`HomeScreen`) e disponibilizado como ação clara dentro da seção **Dados e Backup** da tela de Configurações. *(Aceite: CA-01, CA-07)*
- **RF-07 [Essencial] — Preservação completa dos fluxos de Backup e Restauração via Configurações**: A partir da opção **Backup e Restauração** na tela de Configurações, o usuário DEVE conseguir exportar backup `.db`, importar backup `.db`, visualizar a prévia validada, escolher entre **Substituir** ou **Mesclar**, receber confirmações/erros claros e, ao retornar à Tela Inicial após uma restauração, ver os documentos recentes, pastas favoritas e demais dados já atualizados. *(Aceite: CA-07)*
- **RF-08 [Essencial] — Inclusão da preferência de tema no Backup e Restauração `.db`**: O fluxo de exportação DEVE incluir a preferência de tema atual no backup `.db`; o fluxo de restauração DEVE ler e aplicar a preferência conforme a política determinística de `RN-07` (modos **Substituir** e **Mesclar**), refletindo imediatamente eventual mudança de tema na interface após confirmar a restauração. *(Aceite: CA-08, CA-09)*
- **RF-09 [Importante] — Compatibilidade retroativa com backups `.db` sem chave de tema**: Ao importar um arquivo `.db` válido gerado por uma versão anterior do app (que não possua a chave de tema em `app_settings`), o sistema DEVE validar e restaurar o backup normalmente sem erro, tratando a preferência ausente com fallback seguro para **Seguir o sistema**. *(Aceite: CA-10)*

### Non-Functional Requirements

- **RNF-01 (Identidade visual Neo-Brutalism nos temas claro e escuro)**: A tela de Configurações, seus cabeçalhos de seção, opções selecionáveis de tema e item de Backup e Restauração devem seguir fielmente o sistema visual Neo-Brutalism (bordas, sombras deslocadas, contraste WCAG e tipografia) tanto no tema claro quanto no tema escuro (Catppuccin Mocha).
- **RNF-02 (Responsividade celular e tablet)**: A tela de Configurações deve adaptar-se com legibilidade e conforto ergonômico em telas compactas (celulares) e telas médias/expandidas (tablets e dobráveis, retrato e paisagem), com rolagem vertical fluida caso o conteúdo exceda a altura da tela.
- **RNF-03 (Execução fora da main thread e resposta imediata)**: Leitura e gravação da preferência de tema no SQLite e operações de backup/restauração devem executar em `Dispatchers.IO`, sem travamentos visuais na troca de tema nem bloqueios na UI.
- **RNF-04 (Privacidade e funcionamento 100% offline)**: Todas as preferências e operações de backup permanecem estritamente locais no dispositivo, sem tráfego de rede ou telemetria.
- **RNF-05 (Estabilidade de configuração e rotação)**: Alternar o tema ou rotacionar a tela dentro de Configurações não pode gerar crash, perda da tela atual ou reabertura indesejada do leitor.
- **RNF-06 (Arquitetura desacoplada e testabilidade JVM)**: O modelo/enum de preferência de tema, parsing com fallback seguro, resolução de modo escuro (`darkTheme` a partir do modo + estado do sistema), persistência em `app_settings` e regras de mesclagem/substituição no backup devem ser cobertos por testes unitários na JVM via `./gradlew testDebugUnitTest`, e o build deve passar sem erros via `./gradlew assembleDebug` (JDK 21 executando Gradle, alvo Java 17, `minSdk 26`, `targetSdk 35`).

### Key Entities

- **AppThemeMode**: Enumeração imutável de domínio (`SYSTEM`, `LIGHT`, `DARK`) representando o modo de tema escolhido pelo usuário, com chave de armazenamento canônica (`"system"`, `"light"`, `"dark"`), parsing tolerante com fallback seguro para `SYSTEM` e função pura de resolução booleana de modo escuro (`resolveDarkTheme`).
- **ThemePreferencesRepository**: Contrato de leitura reativa (`Flow<AppThemeMode>`), leitura pontual e gravação persistente da preferência de tema em `app_settings` (`pdf_reader.db`).
- **SettingsViewState / SettingsIntent / SettingsSideEffect**: Modelo MVI imutável da tela dedicada de Configurações, concentrando o `themeMode` ativo e o estado do fluxo de Backup e Restauração (`isBackupDialogVisible`, `isBackupInProgress`, `pendingRestorePreview`, `errorMessage`).
- **BackupPayload / BackupSummary**: Representação do snapshot de backup local `.db`, expandida com `themeMode: AppThemeMode` (default `SYSTEM`) para transporte, prévia e mesclagem determinística.
- **AppScreen**: Hierarquia selada de rotas principais do aplicativo (`Home`, `Settings`, `Reader`), garantindo navegação segura e preservação de estado em rotação/recriação.

---

## Success Criteria *(mandatory)*

### Measurable Outcomes & Critérios de Aceite

- **CA-01 (Barra superior da Tela Inicial atualizada)**: Dado que o usuário abre o aplicativo na Tela Inicial (`HomeScreen`), então o ícone de **Backup e Restauração** não aparece mais na `TopAppBar`, o ícone de engrenagem (**Configurações**) está visível e clicável na `TopAppBar`, e as ações de **Fixar pasta** e **Abrir PDF** permanecem presentes e funcionais.
- **CA-02 (Abertura, estrutura e retorno da tela de Configurações)**: Dado o usuário na Tela Inicial, quando toca no ícone de **Configurações**, então abre a tela dedicada com título **"Configurações"**, botão de voltar e as seções **Aparência** (com seleção de tema) e **Dados e Backup** (com Backup e Restauração); quando toca no botão de voltar ou usa o gesto/botão Voltar do Android, retorna à Tela Inicial sem erro.
- **CA-03 (Padrão inicial e modo Seguir o sistema)**: Dado uma instalação limpa (sem tema salvo), quando o aplicativo inicia, então o tema ativo é **Seguir o sistema** (exibido como selecionado nas Configurações) e o app acompanha automaticamente o tema claro ou escuro configurado no sistema operacional Android.
- **CA-04 (Troca imediata entre Claro, Escuro e Seguir o sistema)**: Dado o usuário na tela de Configurações, quando seleciona **Escuro**, depois **Claro** e depois **Seguir o sistema**, então cada mudança é aplicada imediatamente na tela de Configurações e nas barras de sistema sem reiniciar o app; ao voltar à Tela Inicial e abrir um PDF no Leitor, o tema escolhido permanece aplicado de forma consistente em todas as telas e diálogos.
- **CA-05 (Persistência do tema entre reinicializações e rotações)**: Dado que o usuário selecionou **Escuro** (ou **Claro**) nas Configurações, quando rotaciona o dispositivo ou fecha completamente o aplicativo e o reabre, então o aplicativo mantém a opção escolhida selecionada nas Configurações e aplicada em toda a interface.
- **CA-06 (Fallback seguro para valor ausente ou inválido)**: Dado um banco SQLite sem chave de tema ou com um valor corrompido/desconhecido para a chave de tema em `app_settings`, quando o aplicativo lê a preferência, então nenhum erro ou crash ocorre e o app utiliza **Seguir o sistema**.
- **CA-07 (Backup e Restauração completos dentro de Configurações)**: Dado o usuário na tela de Configurações, quando aciona **Backup e Restauração** na seção **Dados e Backup**, então consegue exportar um backup `.db`, importar um backup `.db` com validação/prévia e restaurar (Substituir ou Mesclar); ao concluir a restauração e voltar à Tela Inicial, os documentos recentes e pastas favoritas restaurados estão imediatamente visíveis.
- **CA-08 (Tema incluído no Backup em modo Substituir)**: Dado um backup `.db` exportado enquanto o tema estava definido como **Escuro** e o app local posteriormente alterado para **Claro**, quando o usuário importa esse backup selecionando **Substituir**, então a preferência de tema volta para **Escuro** e a interface muda imediatamente para o tema escuro.
- **CA-09 (Tema no Backup em modo Mesclar)**: Dado um app local configurado em **Seguir o sistema** (padrão) e um backup `.db` com tema **Escuro**, quando o usuário importa em modo **Mesclar**, então o tema passa a ser **Escuro** imediatamente; inversamente, dado um app local configurado em **Claro** e um backup `.db` com tema **Escuro**, quando o usuário importa em modo **Mesclar**, então a preferência local **Claro** é preservada.
- **CA-10 (Compatibilidade com backup `.db` de versão anterior)**: Dado um arquivo de backup `.db` válido gerado antes desta funcionalidade (sem chave de tema em `app_settings`), quando o usuário importa esse backup via Configurações em modo **Substituir** ou **Mesclar**, então o backup é validado e restaurado sem falhas, assumindo **Seguir o sistema** como valor do backup.
- **CA-11 (Responsividade, testes e build)**: A tela de Configurações renderiza sem cortes ou sobreposições em telas compactas (celular) e expandidas (tablet, retrato/paisagem) nos temas claro e escuro, e os comandos `./gradlew testDebugUnitTest` e `./gradlew assembleDebug` executam com sucesso sem erros ou falhas de teste.

---

## Fora de Escopo (v1)

- Seleção de idioma do aplicativo (português/inglês) — será implementada em entrega futura dedicada, aproveitando a estrutura extensível de seções da tela de Configurações criada nesta entrega.
- Botão de acesso às Configurações dentro da barra superior do Leitor de PDF (`ReaderScreen`).
- Criação de novos temas ou paletas de cores além dos temas Neo-Brutalism claro e escuro (Catppuccin Mocha) já existentes.
- Configurações adicionais de leitura, velocidade padrão global editável na tela de Configurações, limpeza de cache ou gestão avançada de armazenamento.
- Sincronização de preferências em nuvem ou entre dispositivos sem uso do arquivo de backup local `.db`.

---

## Assumptions

- A tabela `app_settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)` já existe no banco local `pdf_reader.db` desde `SCHEMA_VERSION = 1` (atual `SCHEMA_VERSION = 2`), dispensando alteração de DDL ou migração de versão de esquema.
- Toda a interface existente (`HomeScreen`, `AdaptiveReaderScaffold`, diálogos e snackbars) já consome exclusivamente `NeobrutalismTheme.colors` e `MaterialTheme.colorScheme` providos pelo `PdfReaderTheme` raiz em `MainActivity`, sem chamadas avulsas a `isSystemInDarkTheme()` em telas filhas.
- O aplicativo permanece 100% nativo em Android (`minSdk = 26`, `targetSdk = 35`) e 100% offline, utilizando apenas as dependências já presentes no projeto.
