# Research: Desenhar e Anotar no PDF com Caneta (S Pen e Outras)

**Feature**: `011-pdf-stylus-annotations`  
**Date**: 2026-12-10  
**Spec**: [spec.md](spec.md)

---

## 1. Evolução do Banco SQLite (`pdf_reader.db`) v1 → v2 e Cascata

- **Decision**: Elevar `PdfReaderDatabaseSchema.SCHEMA_VERSION` de `1` para `2`, adicionar a tabela `pdf_annotations` com `FOREIGN KEY (document_id) REFERENCES pdf_documents(id) ON DELETE CASCADE`, índices `(document_id, page_index, z_order ASC, created_at ASC)` e `(document_id)`, e implementar `PdfReaderDatabaseSchema.migrateSchema(connection, oldVersion, newVersion)` invocado por `AndroidSqliteOpenHelperDriver.onUpgrade`.
- **Rationale**: O repositório já opera com `SQLiteOpenHelper` nativo encapsulado por `SqliteDriver` (`AndroidSqliteOpenHelperDriver` em produção e `JdbcSqliteDriver` via `org.xerial:sqlite-jdbc` nos testes JVM), com `db.setForeignKeyConstraintsEnabled(true)` ativo em `onConfigure` e `PRAGMA foreign_keys = ON` em `JdbcSqliteDriver`. Essa abordagem mantém zero dependências novas de runtime, evita incompatibilidades de Room/KSP com Kotlin `2.4.0`, preserva 100% dos dados v1 (`pdf_documents`, `favorite_folders`, `app_settings`) em `onUpgrade`, garante exclusão em cascata automática (`RN-10`) e permite testar a migração `v1 -> v2` com banco SQLite real na JVM.
- **Alternatives considered**:
  - *Armazenar anotações em arquivos sidecar JSON no `filesDir`*: rejeitado porque quebraria o backup unificado `.db` (`RN-11`), perderia integridade referencial/transacional (`RN-10`) e duplicaria mecanismos de persistência.
  - *Adicionar Room/SQLDelight*: rejeitado por introduzir plugins/processadores incompatíveis ou pesados para Kotlin `2.4.0` e contrariar a decisão consolidada na spec `008-local-sqlite-database`.

---

## 2. Backup `.db`, Compatibilidade v1 e Remapeamento no Modo Mesclar

- **Decision**: Atualizar `CURRENT_BACKUP_SCHEMA_VERSION = 2`. Em `SqliteBackupValidator`, manter aceitação de `PRAGMA user_version in 1..2`: backups `v1` são aceitos sem exigir `pdf_annotations` (retornando `annotations = emptyList()`), enquanto backups `v2` exigem a tabela `pdf_annotations` e suas colunas obrigatórias. Em `BackupMerger.merge`, durante `MERGE`, registrar um mapa `documentIdRemap: Map<String, String>` quando documentos local e importado colidem pela mesma `document_uri` com `id`s distintos, remapeando `annotation.documentId` para o `stableId` vencedor antes de deduplicar anotações por `annotation.id` (preferindo `updatedAt` mais recente, desempate local). Em `REPLACE`, limpar e gravar documentos, pastas e anotações na mesma transação atômica em `SqlitePdfDocumentStore.replaceDatabaseSnapshot`. Atualizar `BackupSummary` com `annotationsCount` e exibir `"Anotações salvas"` em `RestorePreviewDialog`.
- **Rationale**: Impede corrupção de chave estrangeira ou perda silenciosa de anotações quando dois dispositivos anotaram o mesmo PDF sob UUIDs diferentes e depois mesclam backups `.db`, além de preservar retrocompatibilidade total com backups exportados antes desta versão.
- **Alternatives considered**:
  - *Descartar anotações cujo `document_id` não bata exatamente com o local*: rejeitado porque causaria perda de dados do usuário no modo `MERGE` em colisão de URI.
  - *Rejeitar backups `user_version = 1`*: rejeitado porque usuários atualizando o app precisam continuar restaurando backups antigos.

---

## 3. Coordenadas Normalizadas, Confinamento por Página e Precisão de Zoom

- **Decision**: Hospedar o `AnnotationPageOverlay` **dentro** de cada `PdfPageItem` (no mesmo `BoxWithConstraints` com `.aspectRatio(safeRatio)` e `.clipToBounds()`). Armazenar todos os pontos `(x, y)` normalizados em `[0.0f, 1.0f]` relativos a `(pageWidthPx, pageHeightPx)`, e `strokeWidthRatio` / `fontSizeRatio` relativos a `pageWidthPx` (no leitor) e `pageWidthPt` (na exportação PDF).
- **Rationale**: Como `PdfDocumentViewport` aplica `.graphicsLayer(scaleX = zoomScale, scaleY = zoomScale)` no `LazyColumn`, o Jetpack Compose inverte automaticamente a matriz de escala ao entregar eventos de ponteiro ao `AnnotationPageOverlay` filho. Assim, o sistema obtém: (1) alinhamento exato sob qualquer zoom `0.5x..4.0x` e rotação (`RN-06`, `RNF-03`), (2) confinamento estrito por página sem invadir o `Spacer(8.dp)` ou páginas vizinhas (`RN-07`), e (3) virtualização integral do `LazyColumn` a 60fps (`RNF-01`), pois apenas páginas visíveis compõem overlays.
- **Alternatives considered**:
  - *Um único `Canvas` gigante sobre o `PdfDocumentViewport` inteiro*: rejeitado porque quebraria a virtualização, exigiria conversão frágil de scroll offsets + escalas variáveis entre páginas de diferentes `aspectRatio`s e facilitaria vazamento de traços entre páginas.

---

## 4. Separação Caneta vs. Dedo, Rejeição de Palma, Botão Lateral S Pen e Hover

- **Decision**: Implementar o motor puro `StylusInputPolicy` em Kotlin (100% testável na JVM) consumido pelo `AnnotationPageOverlay` em `PointerEventPass.Initial`:
  1. `PointerType.Stylus` e `PointerType.Eraser` sempre têm prioridade para anotação, mesmo com barra recolhida (`RN-02`) e mesmo com `isFingerDrawingEnabled == false` (`RN-01`).
  2. Quando `PointerType.Stylus`/`Eraser` inicia contato, marca `isStylusActive = true` (compartilhado com `PdfDocumentViewport` para suspender rolagem/pinça de dedos) e ativa janela de amortecimento de `150ms` ao levantar a ponta, rejeitando qualquer `PointerType.Touch` simultâneo (palma) sem interromper o traço nem deslocar o scroll (`RN-03`).
  3. Detectar botão lateral da S Pen / stylus (`MotionEvent.BUTTON_STYLUS_PRIMARY` refletido via `PointerEvent.buttons.isSecondaryPressed` e/ou `PointerEvent.nativeEvent` seguro) e `PointerType.Eraser` para acionar modo `TemporaryEraser` durante o gesto (e no indicador de hover), retornando automaticamente à ferramenta selecionada ao encerrar o gesto/soltar botão (`RN-08`, `RF-09`).
  4. No modo `isFingerDrawingEnabled == true` (sempre reiniciado para `false` em `ReaderIntent.OpenDocument`, `RN-04`), 1 dedo consome e desenha; ao detectar 2º dedo (`activeTouchCount >= 2`), cancela o gesto inacabado de desenho e libera rolagem/pinça de 2 dedos (`RF-04`).
  5. Eventos `PointerEventType.Enter`/`Move`/`Exit` sem contato de stylus atualizam apenas um `MutableState` local no `AnnotationPageOverlay` para renderizar o indicador discreto de hover (`RF-18`) sem recompor o `ReaderViewModel` nem a árvore do leitor.
  6. Qualquer transição para início de anotação dispara `onPauseAutoScroll()` sincronamente antes do primeiro ponto (`RN-05`, `RF-05`).
- **Rationale**: Isolar a máquina de estados de roteamento de ponteiro em `StylusInputPolicy` garante cobertura unitária exaustiva na JVM para cenários complexos (palma durante traço, botão lateral, ponta borracha, transição 1→2 dedos, hover) que seriam difíceis de reproduzir deterministicamente apenas em testes instrumentados.
- **Alternatives considered**:
  - *Usar `detectDragGestures` padrão do Compose*: rejeitado porque `detectDragGestures` não diferencia `PointerType.Stylus` de `PointerType.Touch` antes do consumo de slop, conflitando com o scroll do `LazyColumn` e quebrando a rejeição de palma.

---

## 5. Sensibilidade à Pressão e Hit-Testing da Borracha

- **Decision**:
  - **Pressão (`PressureStrokeCalculator`)**: se a fonte for stylus e os pontos tiverem pressão válida finita em `(0.001f, 1.0f]` com variação real (diferença entre mín/máx > `0.02f` ou pressão única válida < `0.99f` de stylus), aplicar filtro exponencial EMA (`alpha = 0.35f`) e mapear para multiplicador `[0.45f, 1.65f]` via `0.45f + 1.20f * smoothedP.pow(0.85f)`; caso contrário (dedo, pressão nula/constante de fallback), usar fator uniforme `1.0f`. Gerar segmentos suaves com interpolação de largura reutilizáveis no Compose `DrawScope` e no `android.graphics.Canvas`.
  - **Hit-testing (`AnnotationHitTester`)**: avaliar distância ponto-a-segmento (e segmento-a-segmento entre posição anterior e atual da borracha para varreduras rápidas) em espaço normalizado corrigido pelo `aspectRatio` da página (garantindo raio circular físico), cobrindo `Stroke`, `LINE`, `ARROW` (haste + asas da seta), `RECTANGLE` (4 arestas), `ELLIPSE` (perímetro com tratamento seguro para elipse degenerada) e `TextNote` (retângulo envolvente estimado). Agrupar todos os elementos apagados em um único gesto em um comando `AnnotationCommand.Remove` atômico na pilha de Undo/Redo.
- **Rationale**: Garante consistência geométrica idêntica entre visualização interativa e PDF exportado, resposta orgânica à S Pen com degradação graciosa em hardware sem pressão e apagamento confiável mesmo em gestos rápidos.
- **Alternatives considered**:
  - *Renderização via `androidx.ink` (Jetpack Ink alpha)*: rejeitado por estar em estágio instável/experimental e exigir dependências pesadas extras com risco de compatibilidade com Kotlin `2.4.0` e `compileSdk 35`, além de dificultar compartilhamento de renderização vetorial com `android.graphics.pdf.PdfDocument`.

---

## 6. Exportação Offline de Cópia `.pdf` Anotada (`android.graphics.pdf.PdfDocument`)

- **Decision**: Implementar `AndroidAnnotatedPdfExporter` usando exclusivamente APIs nativas do Android SDK (`android.graphics.pdf.PdfRenderer` aberto em modo `"r"` + `android.graphics.pdf.PdfDocument` + `android.graphics.Canvas`/`Paint`/`StaticLayout`), executando em `Dispatchers.IO`:
  1. Verificar previamente via `AnnotatedPdfExportPolicy.hasExportableAnnotations(annotationsByPage)` antes de abrir o seletor SAF (`RN-12`, `CA-14`).
  2. Abrir o PDF original apenas em modo leitura (`"r"`) para garantir preservação integral (`RN-09`).
  3. Iterar cada página `0 until renderer.pageCount` verificando cancelamento cooperativo (`coroutineContext.ensureActive()`): renderizar a página original em bitmap temporário com fator de escala de alta legibilidade (`2.0x` limitado a `2480px` no maior lado para evitar OOM), desenhar no `PdfDocument.Page.canvas` na dimensão original em pontos (`page.width x page.height`), desenhar as anotações da página vetorialmente via `AndroidCanvasAnnotationRenderer` (com Marca-texto usando `SRC_OVER` alfa `0.35f` para garantir legibilidade universal `RN-14`), finalizar a página e chamar `bitmap.recycle()` imediatamente.
  4. Gravar o `PdfDocument` em arquivo temporário de staging (`cacheDir/export-annotated-<uuid>.pdf`), validar tamanho > 0 e cabeçalho `%PDF-`, transferir para a URI escolhida no SAF (`CreateDocument("application/pdf")`) via `BackupFileGateway.writeFileToUri` e remover o staging no bloco `finally`.
- **Rationale**: Solução 100% offline (`RNF-04`), zero dependências de terceiros, compatível desde `minSdk = 26`, pico de memória limitado a 1 bitmap de página por vez (`RNF-06`), preservando integralmente o arquivo original (`RN-09`) e produzindo um `.pdf` padrão legível em qualquer leitor externo (`CA-13`).
- **Alternatives considered**:
  - *PdfBox-Android / iText / MuPDF*: rejeitados pelo peso elevado no APK (+5–15 MB), licenciamento restritivo (AGPL no iText/MuPDF) ou manutenção fragmentada, sem necessidade funcional dado o escopo v1 (sem edição de texto nativo ou AcroForm).

---

## 7. Posicionamento Ergonômico da Barra Neo-Brutalism (Compacto e Expandido)

- **Decision**:
  - **Botão de ativação**: adicionar `NeobrutalistIconButton` com ícone de desenho (`Icons.Default.Edit`) na `TopAppBar` de `AdaptiveReaderScaffold` (ao lado do badge de página e botão abrir PDF), acompanhado de um `NeobrutalistBadge("Modo dedo")` quando `isFingerDrawingEnabled == true`.
  - **Layout Compacto (Celular)**: posicionar `AnnotationToolbar` ancorada no **topo do conteúdo** (imediatamente abaixo da `TopAppBar`, em strip horizontal rolável + linha expansível de cores/espessura), mantendo a parte inferior 100% livre para `FloatingAutoScrollOverlay` (`Alignment.BottomCenter`).
  - **Layout Expandido (Tablet/Dobrável)**: posicionar `AnnotationToolbar` no **topo da coluna direita do viewport** (acima do `PdfDocumentViewport`, à direita do painel lateral fixo `ExpandedReaderRailWidth` de auto-scroll), sem nunca sobrepor os controles de velocidade/play-pause.
  - **Estilização**: utilizar exclusivamente `NeobrutalismTheme.colors` (Claro + Catppuccin Mocha Escuro), `NeobrutalismMetrics`, `NeobrutalistIconButton`, `NeobrutalistButton`, `NeobrutalistDialog` e `NeobrutalistBadge`.
- **Rationale**: Resolve completamente o risco de colisão visual com o auto-scroll tanto em celulares quanto em tablets (`RF-03`, `RNF-05`, `CA-03`), preservando a área central de escrita da caneta desobstruída.

---

## 8. Baseline Validado no Ambiente Local

- **`JAVA_HOME` (JDK 21) validado**: `/home/madruga665/.jdks/jbrsdk_jcef-21.0.11` (`OpenJDK 21.0.11+10-1163.116-jcef`)
- **Comando baseline**: `JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace`
- **Resultado baseline (pré-feature)**: **18 suites, 128 testes, 0 falhas, 0 erros, 0 ignorados — BUILD SUCCESSFUL**.
