# Feature Specification: Configuração de Rolagem por BPM por PDF

**Feature Branch**: `madruga665/feat-bpm-scroll-config`  
**Spec Directory**: `specs/013-bpm-scroll-config`  
**Created**: 2026-12-21  
**Status**: Clarified  
**Harness**: `agy`  
**Porte**: `media`  
**Input**: PRD "Configuração de Rolagem Automática por BPM / Partitura por PDF (`madruga665-pdf-reader`)" — decisões de produto aprovadas `1A` (modos BPM + Duração com Tap Tempo) e `2A` (acesso no leitor, recálculo dinâmico, convivência não destrutiva com o modo Manual).

---

## Clarifications

### Session 2026-12-21

Auditoria técnica da especificação frente ao código real (`AdaptiveReaderScaffold`, `PdfDocumentViewport`, `PdfPageItem`, `ReaderViewModel`, `ReaderViewState`, `ReaderIntent`, `MainActivity.onKeyDown`, `AutoScrollEngine`/`DefaultAutoScrollEngine`, `ScrollConfiguration`, `SpeedSelectorControl`, `FloatingAutoScrollOverlay`, `PdfReaderDatabaseSchema`, `AndroidSqliteOpenHelperDriver`, `SqlitePdfDocumentStore`, `PdfReaderAppStorage`, `BackupModels`, `BackupMerger`, `SqliteBackupValidator`, `SqliteBackupRepository`, `DocumentRelinkPolicy`). Nenhuma lacuna de produto exigiu pergunta ao usuário; todas as decisões abaixo são técnicas e preservam as decisões `1A`/`2A`:

- **C-01** Q: Onde persistir a configuração musical? → A: Nova tabela `pdf_music_configs` (1 linha por documento, `document_id` PK + `FOREIGN KEY ... ON DELETE CASCADE` para `pdf_documents(id)`), introduzida pelo `SCHEMA_VERSION = 3`. Não se adicionam colunas em `pdf_documents`, o que mantém intactos `REQUIRED_PDF_DOCUMENTS_COLUMNS`, `insertDocumentRow` e a validação de backups v1/v2. A ausência de linha significa modo `MANUAL` (RN-06, CA-12).
- **C-02** Q: Os parâmetros de BPM e de Duração coexistem? → A: Sim. A linha guarda os dois blocos de parâmetros (BPM + estrutura e duração `mm:ss`) e o campo `active_mode ∈ {MANUAL, BPM, DURATION}`. Alternar de modo ou voltar a `MANUAL` só altera `active_mode`; somente **Limpar configuração musical** apaga a linha (RN-06, CA-09).
- **C-03** Q: Em que unidade a "distância rolável real" é medida, dado que o zoom do leitor é aplicado via `graphicsLayer(scaleX, scaleY)` sobre o `LazyColumn`? → A: Na mesma unidade consumida pelo motor (`AutoScrollEngine.onFrame` → `LazyListState.dispatchRawDelta`), isto é, pixels de layout do `LazyColumn`: `altura_total_conteudo_px = Σ (largura_viewport_px / aspectRatio_i.coerceIn(0.2, 5.0) + espaçamento_px)` (espelha `PdfPageItem.fillMaxWidth().aspectRatio(...)` + `Spacer(8.dp)`), `altura_viewport_px = altura medida do viewport`. Como o zoom por `graphicsLayer` escala apenas o desenho, a distância nessa unidade não muda com o zoom; mudanças de zoom ainda disparam o recálculo (RN-05), cujo resultado preserva exatamente a duração configurada — que é o objetivo de sincronia do PRD. Rotação e redimensionamento alteram largura/altura do viewport e, portanto, a distância e a velocidade (CA-08).
- **C-04** Q: Como aplicar velocidades calculadas abaixo de `10 px/s` se `ScrollConfiguration` e `DefaultAutoScrollEngine` hoje exigem `[10, 500]`? → A: O motor ganha `setComputedVelocity(pixelsPerSec)` com clamp `[1.0, 500.0]` (`activePreset = CUSTOM`), e `ScrollConfiguration` passa a aceitar `[1.0, 500.0]` (`MIN_COMPUTED_VELOCITY_PX_PER_SEC = 1.0f`). Os caminhos manuais (`setVelocity`, `setPreset`, `stepVelocity`, slider) continuam com clamp `[10, 500]` sem regressão (RN-03).
- **C-05** Q: A velocidade calculada sobrescreve a velocidade global ou a "velocidade salva do PDF"? → A: Não. `ReaderViewModel.persistSpeed` (que grava a velocidade global) só é chamado por ações manuais. A velocidade calculada vai direto para `setComputedVelocity`, nunca para `setGlobalDefaultSpeed` nem `saveCustomDocumentSpeed` (RN-07). `saveCurrentProgress` continua gravando `preferred_speed_px_per_sec` com clamp `[10, 500]`, sem efeito no modo musical.
- **C-06** Q: Quais ações disparam a transição para `MANUAL`? → A: Todas convergem para o `ReaderViewModel`: `ReaderIntent.SetSpeed` (slider, botões `−`/`+` via `ScrollConfiguration.stepVelocity`, atalhos `+`/`-` de `MainActivity.onKeyDown`), `ReaderIntent.SelectPreset` (`Slow`/`Medium`/`Fast`) e `ReaderIntent.ResetDocumentSpeedToDefault` (restaurar velocidade global). Se o modo ativo for `BPM`/`DURATION`, o VM aplica a ação manual e persiste `active_mode = MANUAL` preservando os parâmetros. `SaveCurrentSpeedAsDocumentDefault` não altera o modo (fora da lista do PRD).
- **C-07** Q: Como medir o Tap Tempo de forma determinística e testável? → A: Calculadora pura `TapTempoCalculator.tap(state, nowMillis)` recebendo o relógio injetado (`clock: () -> Long` já existente no VM). Janela de até 8 intervalos mais recentes, reset se `now - último > 3000 ms`, `bpm = round(60000 / média)` em inteiro, clamp `[20, 300]`.
- **C-08** Q: Onde fica o rascunho do formulário (antes de salvar)? → A: No `ReaderViewState` (`ReaderMusicConfigState.draft`), via intents MVI, para sobreviver a rotação com o modal aberto e manter a prévia calculada no VM com o mesmo motor puro do leitor.
- **C-09** Q: Quando `distancia_rolavel_px == 0`, que velocidade é aplicada? → A: Nenhuma: o resultado puro retorna `appliedSpeedPxPerSec = null` e aviso `NO_SCROLL_NEEDED`; o VM não chama o motor e mantém a velocidade vigente; a prévia exibe o aviso (RN-02, CA-06).
- **C-10** Q: Como mesclar no backup quando os IDs de documento são remapeados por URI? → A: Após `BackupMerger.mergeDocuments`, as configurações são remapeadas pelo mesmo `documentIdRemap`, descartadas se o documento não existir no resultado, e resolvidas pela política pura `MusicConfigMergePolicy` (só um lado → mantém; ambos → maior `updated_at`; empate → local).
- **C-11** Q: Como tratar backups antigos (`user_version` 1 ou 2)? → A: `SqliteBackupValidator` aceita `user_version ∈ [1, 3]`, só lê `pdf_music_configs` quando `user_version >= 3`, e retorna `musicConfigs = emptyList()` caso contrário — todos os documentos importados ficam em `MANUAL` (CA-12).
- **C-12** Q: Total de páginas para "Compassos por página" após **Restaurar PDF**? → A: A linha guarda `bars_per_page` (não o total). O total efetivo é sempre `bars_per_page × pageCount` do documento carregado, então a revinculação com outro nº de páginas recalcula automaticamente; `relinkDocument` mantém o mesmo `id` e não toca `pdf_music_configs` (RN-08, CA-10). Consolidação de conflito (`DELETE` do documento duplicado) remove a configuração do duplicado por cascata.

---

## User Scenarios & Testing *(mandatory)*

### User Story 1 — Configurar a velocidade por BPM + estrutura musical (Priority: P1)

Como músico lendo uma partitura, quero informar BPM, fórmula de compasso e total de compassos (ou compassos por página) para que o app calcule e aplique a velocidade em `px/s` sem tentativa e erro.

**Why this priority**: É o núcleo do valor do PRD (decisão `1A`).

**Independent Test**: Abrir um PDF, abrir **Configurações do PDF**, escolher BPM, preencher `120 / 4/4 / 90 compassos` com distância rolável `4800 px` e verificar prévia `03:00 · 26.7 px/s`; salvar e iniciar o auto-scroll.

**Acceptance Scenarios**:

1. **Given** um PDF de 4 páginas aberto, **When** o usuário toca no botão **Configurações do PDF**, **Then** abre a folha/modal com nome do arquivo, `4` páginas, modo atual, seletor **BPM**/**Duração** e prévia; cancelar fecha sem alterar a página atual (CA-01).
2. **Given** distância rolável `4800 px`, **When** BPM `120`, `4/4`, `90` compassos totais, **Then** prévia `03:00` e `26.7 px/s` (±0.1) e, ao salvar e iniciar, o motor roda a essa velocidade (CA-02).
3. **Given** PDF de `3` páginas e distância `3600 px`, **When** `16` compassos/página, `4/4`, `120 BPM`, **Then** `48` compassos, `01:36` e `37.5 px/s` (CA-03).
4. **Given** modo BPM, **When** 4 toques em **Tap Tempo** a cada `500 ms`, **Then** BPM `120` e prévia atualizada; **When** pausa `> 3 s` e novo toque, **Then** a medição reinicia sem misturar o intervalo longo (CA-04).

---

### User Story 2 — Configurar pela duração total `mm:ss` (Priority: P1)

Como músico que sabe a duração da gravação, quero informar `mm:ss` e obter a velocidade correspondente.

**Independent Test**: Distância `5400 px`, duração `03:00` → `30.0 px/s`; salvar e iniciar.

**Acceptance Scenarios**:

1. **Given** distância `5400 px`, **When** modo **Duração** com `03:00`, **Then** prévia `30.0 px/s` e o auto-scroll usa `30.0 px/s` após salvar (CA-05).

---

### User Story 3 — Validação, avisos e casos-limite (Priority: P1)

**Independent Test**: Preencher valores fora de faixa e combinações extremas; verificar bloqueio de salvamento, mensagens junto ao campo e avisos de clamp / documento sem rolagem.

**Acceptance Scenarios**:

1. **Given** o formulário aberto, **When** `BPM = 10`, `0` compassos ou duração `< 5 s`, **Then** o salvamento é bloqueado e a mensagem aparece junto ao campo (CA-06).
2. **Given** combinação que gera `< 1.0` ou `> 500.0 px/s`, **Then** a velocidade aplicada é o limite e um aviso visível é exibido (CA-06).
3. **Given** PDF de 1 página que cabe no viewport, **Then** não há divisão por zero nem crash e aparece aviso "não há área para rolar no zoom atual" (CA-06).

---

### User Story 4 — Persistência, recálculo dinâmico e convivência com o modo Manual (Priority: P1)

**Independent Test**: Salvar `100 BPM / 3/4 / 64` no PDF A, matar o app e reabrir A (modo BPM restaurado) e B (manual); girar o dispositivo; mudar zoom; arrastar o slider; reativar; limpar.

**Acceptance Scenarios**:

1. **Given** configuração salva no PDF A, **When** o app é fechado e A é reaberto, **Then** modo BPM ativo com os mesmos valores e velocidade aplicada; PDF B sem configuração continua manual (CA-07).
2. **Given** modo BPM a `120 BPM`, **When** zoom `1.0x → 2.0x` ou rotação, **Then** a velocidade é recalculada a partir da nova distância rolável (C-03) sem pausar nem perder a posição; **When** muda para `60 BPM` e salva, **Then** a velocidade cai exatamente pela metade (CA-08).
3. **Given** modo BPM ativo, **When** o usuário arrasta o slider, usa `−`/`+`, teclado `+`/`-` ou o preset **Fast**, **Then** o badge musical some, o leitor usa a nova velocidade em modo **Manual** e os dados `120 BPM` continuam salvos, podendo ser reativados com 1 ação ou removidos por **Limpar configuração musical** (CA-09).
4. **Given** o modo musical ativo, **Then** o painel de auto-scroll exibe o badge `120 BPM · 28 px/s` ou `03:45 · 28 px/s` (RF-09).

---

### User Story 5 — Migração, Restaurar PDF e Backup `.db` (Priority: P2)

**Independent Test**: Testes JVM com `JdbcSqliteDriver` cobrindo migração v2→v3, revinculação, exclusão em cascata e restauração Substituir/Mesclar/retrocompatível.

**Acceptance Scenarios**:

1. **Given** um banco v2 com documentos, velocidades, anotações e tema, **When** o app atualizado abre, **Then** nenhum dado é perdido e a tabela nova existe vazia (CA-10).
2. **Given** um PDF com configuração por compassos/página, **When** revinculado via **Restaurar PDF** a um arquivo com outro nº de páginas, **Then** a configuração permanece ativa e o total de compassos usa o novo nº de páginas (CA-10).
3. **Given** configurações musicais locais, **When** exportar, alterar e importar em **Substituir**, **Then** tudo volta ao estado do backup; **When** importar em **Mesclar**, **Then** prevalece o lado único ou o `updated_at` mais recente, sem duplicação (CA-11).
4. **Given** um `.db` de versão anterior, **When** importado em Substituir ou Mesclar, **Then** a restauração conclui e os documentos ficam em `MANUAL` (CA-12).

---

### User Story 6 — Qualidade visual, responsividade e build (Priority: P2)

**Acceptance Scenarios**:

1. **Given** temas Claro e Escuro (Catppuccin Mocha) em celular e tablet, retrato e paisagem, com teclado aberto, **Then** botão, modal, Tap Tempo, badge e avisos seguem o Neo-Brutalism sem cortes, com rolagem interna (CA-13).
2. `./gradlew testDebugUnitTest` e `./gradlew assembleDebug` passam (CA-13).

### Edge Cases

- `distancia_rolavel_px == 0` (documento cabe na tela) → aviso, sem aplicar velocidade (C-09).
- Viewport ainda não medido (`0×0`) → recálculo adiado até a primeira medição válida; nenhuma velocidade aplicada.
- Campos vazios / texto não numérico / `NaN` → erro de validação de campo, salvamento bloqueado.
- Compassos por página fracionário (`12.5`) × páginas → total efetivo decimal permitido no cálculo; exibido com 1 casa.
- Tap Tempo com 1 toque → BPM inalterado; intervalos `> 3000 ms` → reset.
- PDF revinculado com mesmo `id` mas outro `pageCount` → recalcula (C-12).
- Documento removido definitivamente (`removeFromRecents(deleteIfUnavailable)`, `clearAllRecents`, consolidação no relink, `replaceDatabaseSnapshot`) → configuração removida por cascata / limpeza explícita, sem órfãos.
- Backup v3 contendo configuração para documento inexistente → descartada na restauração.
- Rotação com o modal aberto → rascunho preservado no `ReaderViewState` (C-08).
- Auto-scroll ativo durante recálculo → nova velocidade aplicada sem pausa nem salto (RN-05).

---

## Requirements *(mandatory)*

### Business Rules

- **RN-01** Duração no modo BPM: `total = total_compassos` ou `compassos_por_pagina × total_paginas`; `duracao_s = (total × tempos_por_compasso / bpm) × 60.0`.
- **RN-02** `distancia = max(0.0, altura_total_conteudo_px − altura_viewport_px)` (unidade definida em C-03); `velocidade_bruta = distancia / duracao` se ambos `> 0`; `distancia == 0` → aviso, sem divisão por zero.
- **RN-03** Faixas: BPM `[20.0, 300.0]`; tempos/compasso `[1.0, 16.0]` (presets `2/4→2`, `3/4→3`, `4/4→4` padrão, `5/4→5`, `6/8→6`, `12/8→12`); total de compassos inteiro `[1, 9999]`; compassos/página `(0, 500]`; duração `[5, 10800] s`; velocidade efetiva musical `[1.0, 500.0] px/s` com aviso de clamp. Controles manuais (`Slow 40`, `Medium 90`, `Fast 180`, slider `[10, 500]`, `−`/`+`) sem regressão.
- **RN-04** Tap Tempo: média dos últimos até 8 intervalos `<= 3000 ms`, `bpm = 60000 / média`, arredondado para inteiro, clamp `[20, 300]`; pausa `> 3000 ms` reinicia.
- **RN-05** Com modo `BPM`/`DURATION`, mudança de zoom (`0.5x..4.0x`), orientação, dimensões do viewport ou parâmetros recalcula e aplica a velocidade imediatamente, sem pausar, sem reiniciar e sem saltos.
- **RN-06** Modo por PDF `MANUAL` (padrão) / `BPM` / `DURATION`; ações manuais (C-06) mudam para `MANUAL` preservando parâmetros; reativar ou **Limpar configuração musical** na Configuração do PDF.
- **RN-07** Configuração isolada por `id` do PDF; nunca altera velocidade global nem outros PDFs (C-05).
- **RN-08** Migração v2→v3 sem perda; **Restaurar PDF** preserva a configuração e recalcula por nº de páginas; exclusão definitiva remove a configuração sem órfãos.
- **RN-09** Backup: Exportar inclui a tabela; Substituir troca todas as configurações; Mesclar resolve por presença/`updated_at` sem duplicação; backups antigos importam em `MANUAL`.

### Functional Requirements

- **FR-001 (RF-01)**: O leitor DEVE oferecer um botão **Configurações do PDF** (ícone na `TopAppBar` do `AdaptiveReaderScaffold`, visível em celular e tablet) que abre o modal do documento aberto sem conflitar com anotação e auto-scroll.
- **FR-002 (RF-02)**: O modal DEVE exibir nome do documento, total de páginas, distância rolável atual, modo ativo e prévia ao vivo (`px/s`, duração e total efetivo de compassos no modo BPM).
- **FR-003 (RF-03)**: O modo **BPM** DEVE aceitar BPM, preset de fórmula de compasso ou tempos/compasso personalizado e entrada por **Total de compassos** ou **Compassos por página**, calculando conforme RN-01..RN-03.
- **FR-004 (RF-04)**: O modo BPM DEVE oferecer **Tap Tempo** conforme RN-04, atualizando BPM e prévia a cada toque.
- **FR-005 (RF-05)**: O modo **Duração** DEVE aceitar minutos e segundos (`[5 s, 180:00]`) e calcular conforme RN-02/RN-03.
- **FR-006 (RF-06)**: O formulário DEVE validar RN-03, bloquear o salvamento com mensagem junto ao campo, sinalizar `distancia == 0` e avisar clamp `1.0`/`500.0`.
- **FR-007 (RF-07)**: Salvar DEVE persistir parâmetros e modo no SQLite (`Dispatchers.IO`) vinculados ao `id` do PDF, aplicar imediatamente a velocidade e restaurá-los ao reabrir o PDF/app.
- **FR-008 (RF-08)**: Com modo musical ativo, zoom, rotação, redimensionamento e edição de parâmetros DEVEM recalcular e aplicar a velocidade (RN-05).
- **FR-009 (RF-09)**: O painel de auto-scroll DEVE exibir badge do modo musical; ações manuais DEVEM mudar o PDF para `MANUAL` preservando dados; o modal DEVE permitir reativar (1 ação) e **Limpar configuração musical**.
- **FR-010 (RF-10)**: A migração DEVE preservar todos os dados; **Restaurar PDF** DEVE manter a configuração; exclusão definitiva DEVE limpar a configuração.
- **FR-011 (RF-11)**: Backup `.db` DEVE incluir a tabela; Substituir/Mesclar DEVEM seguir RN-09; backups de versões anteriores DEVEM importar sem falhas.

### Non-Functional Requirements

- **NFR-001 (RNF-01)**: Cálculo de duração, distância rolável, velocidade, clamp, Tap Tempo, validação e mesclagem em Kotlin puro (`core/music`, `core/backup/MusicConfigMergePolicy`) sem `android.*`, cobertos por testes JVM.
- **NFR-002 (RNF-02)**: SQLite apenas via `SqliteAppDatabase.withConnection` (driver em `Dispatchers.IO`); recálculo O(n páginas) com resultado memoizado por geometria; sem bloqueio da main thread; 60fps preservados.
- **NFR-003 (RNF-03)**: Componentes novos usam exclusivamente `NeobrutalistPrimitives` e `MaterialTheme.colorScheme` do tema Neo-Brutalism (Claro e Escuro Catppuccin Mocha).
- **NFR-004 (RNF-04)**: Modal com `verticalScroll` + `imePadding`, política de layout pura por `WindowWidthSizeClass` (compacto: largura total; médio/expandido: largura máxima limitada), utilizável com teclado aberto em retrato e paisagem.
- **NFR-005 (RNF-05)**: 100% offline; nenhuma permissão de rede.
- **NFR-006 (RNF-06)**: `testDebugUnitTest`, `assembleDebug`, `compileDebugAndroidTestKotlin` e `lintDebug` com JDK 21, alvo Java 17, `minSdk 26`, `targetSdk 35`, sem regressões.

### Key Entities

- **PdfMusicConfig**: configuração musical de um documento (`documentId`, `activeMode`, BPM, tempos/compasso, rótulo de fórmula, modo de entrada de compassos, total de compassos, compassos/página, duração em segundos, `createdAt`, `updatedAt`).
- **MusicScrollMode**: `MANUAL`, `BPM`, `DURATION`.
- **MeasureInputMode**: `TOTAL_BARS`, `BARS_PER_PAGE`.
- **ScrollGeometry**: largura/altura do viewport, espaçamento entre páginas e proporções das páginas.
- **MusicScrollResult**: duração, total efetivo de compassos, distância, velocidade bruta, velocidade aplicada e aviso.
- **TapTempoState**: instantes dos toques recentes e BPM resultante.

---

## Success Criteria *(mandatory)*

- **SC-001**: CA-01..CA-13 do PRD verificados (testes JVM para CA-02..CA-12; instrumentação/manual para CA-01, CA-08 visual e CA-13).
- **SC-002**: 100% das fórmulas de RN-01..RN-04 cobertas por testes JVM com os valores numéricos do PRD.
- **SC-003**: Nenhuma regressão: os 342 testes JVM do baseline continuam passando.

---

## Traceability Matrix (PRD → Spec)

| PRD | Spec | Critérios |
|-----|------|-----------|
| RN-01 | RN-01, FR-003, C-12 | CA-02, CA-03, CA-10 |
| RN-02 | RN-02, C-03, C-09 | CA-02, CA-05, CA-06 |
| RN-03 | RN-03, FR-006, C-04 | CA-06 |
| RN-04 | RN-04, FR-004, C-07 | CA-04 |
| RN-05 | RN-05, FR-008, C-03 | CA-08 |
| RN-06 | RN-06, FR-009, C-02, C-06 | CA-09 |
| RN-07 | RN-07, C-05 | CA-07 |
| RN-08 | RN-08, FR-010, C-01, C-12 | CA-10 |
| RN-09 | RN-09, FR-011, C-10, C-11 | CA-11, CA-12 |
| RF-01..RF-11 | FR-001..FR-011 | CA-01..CA-12 |
| RNF-01..RNF-06 | NFR-001..NFR-006 | CA-13 |

---

## Out of Scope (v1)

Preservado integralmente da seção 7 do PRD:

- Detecção automática por visão computacional/OMR de pautas, barras, fórmula de compasso, BPM ou margens.
- Extração de texto/metadados do PDF (`♩ = 120`, números de compasso).
- Metrônomo sonoro/visual e contagem regressiva (*count-in*).
- Curvas de velocidade variável por trecho/página (*accelerando*, *ritardando*, ritornelos, *D.C.*/*D.S.*).
- Configuração musical fora do leitor (Tela Inicial) ou sincronização em nuvem fora do backup `.db` local.

## Assumptions

- O leitor continua usando zoom por `graphicsLayer` (C-03). Se um dia o zoom passar a afetar o layout, basta a viewport reportar as dimensões em unidade de layout; o motor puro não muda.
- `pageAspectRatios` de `PdfDocument` são largura/altura, como já usado por `PdfPageItem`.
- O espaçamento entre páginas permanece `8.dp` (convertido em px pela viewport).
