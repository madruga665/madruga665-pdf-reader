# Especificação Funcional: Reorganização da Tela Inicial (`HomeScreen`)

**Feature Branch**: `009-home-screen-reorganization`  
**Created**: 2026-12-01  
**Status**: Ready for Implementation  
**Porte**: `pequena`  
**Harness**: `agy`  
**Input**: PRD `/home/madruga665/OpenBot/Shared/prds-pessoal/madruga665-pdf-reader/reorganizacao-da-tela-inicial.md`

---

## User Scenarios & Testing *(mandatory)*

### User Story 1 — Pastas Favoritas no topo da tela inicial (Priority: P1)

Como usuário que organiza seus PDFs em pastas fixadas, quero visualizar a seção de **Pastas Favoritas** (`"Favorite Folders"`) sempre no topo da tela inicial, acima de **Documentos Recentes** (`"Jump Back In"`), tanto no celular quanto no tablet, mantendo o tratamento correto quando apenas uma seção ou nenhuma estiver populada.

**Why this priority**: Inverte diretamente a hierarquia atual onde os documentos recentes empurram as pastas favoritas para baixo, garantindo acesso imediato às coleções organizadas pelo usuário.

**Independent Test**: Renderizar `HomeScreen` com ao menos 1 pasta favorita e 2 documentos recentes em `WindowWidthSizeClass.Compact`, `WindowWidthSizeClass.Medium` e `WindowWidthSizeClass.Expanded`, verificando pela posição vertical (`boundsInRoot().top`) que a seção `"Favorite Folders"` aparece acima de `"Jump Back In"`, além de validar os cenários com apenas uma seção populada e o estado totalmente vazio (`HomeEmptyState`).

**Acceptance Scenarios**:

1. **Given** ao menos 1 pasta favorita e 2 documentos recentes em tela compacta (`WindowWidthSizeClass.Compact`), **When** o usuário abre a tela inicial, **Then** o cabeçalho e os cards de `"Favorite Folders"` são exibidos acima de `"Jump Back In"`. *(CA-01)*
2. **Given** ao menos 1 pasta favorita e 2 documentos recentes em tela de tablet (`WindowWidthSizeClass.Medium` ou `WindowWidthSizeClass.Expanded`), **When** o usuário abre a tela inicial, **Then** `"Favorite Folders"` é exibida acima de `"Jump Back In"`. *(CA-02)*
3. **Given** apenas documentos recentes (0 pastas favoritas) ou apenas pastas favoritas (0 recentes), **When** o usuário abre a tela inicial, **Then** somente a seção populada é renderizada, iniciando com o `topPadding` padrão da grade (`16.dp`), sem cabeçalho vazio nem espaçamento superior morto. *(CA-05)*
4. **Given** 0 pastas favoritas e 0 documentos recentes, **When** o usuário abre a tela inicial, **Then** `HomeEmptyState` é exibido normalmente e o botão flutuante (`FAB`) permanece oculto. *(CA-06)*

---

### User Story 2 — Documentos Recentes em rolagem vertical adaptativa (1 coluna no celular, 2 colunas no tablet) (Priority: P1)

Como leitor em celulares ou tablets, quero que a seção de **Documentos Recentes** (`"Jump Back In"`) deixe de ser um carrossel horizontal (`LazyRow`) e passe a integrar o fluxo de rolagem vertical único da tela inicial, exibindo **1 card por linha no celular** e **exatamente 2 cards por linha no tablet** (inclusive em modo paisagem).

**Why this priority**: Elimina a navegação lateral restrita item a item do carrossel horizontal, aproveita melhor a altura e a largura úteis em celulares e tablets e unifica o gesto de rolagem em um único contêiner vertical sem conflito de scroll aninhado.

**Independent Test**: Renderizar `HomeScreen` com 4 ou mais documentos recentes em `WindowWidthSizeClass.Compact` (verificando largura cheia útil, 1 item por linha e rolagem vertical sem rolagem horizontal) e com 5 documentos recentes em `WindowWidthSizeClass.Medium` e `WindowWidthSizeClass.Expanded` em viewport larga/paisagem (verificando exatamente 2 itens por linha nas duas primeiras linhas e o 5º item alinhado à esquerda na 3ª linha com largura igual à dos demais cards — meia linha).

**Acceptance Scenarios**:

1. **Given** 4 ou mais documentos recentes em tela compacta (`WindowWidthSizeClass.Compact`), **When** o usuário visualiza e rola a tela inicial verticalmente, **Then** todos os recentes são exibidos em uma coluna única (1 item por linha ocupando a largura útil) dentro do scroll vertical contínuo, sem `LazyRow` horizontal. *(CA-03)*
2. **Given** 5 documentos recentes em tela de tablet (`WindowWidthSizeClass.Medium` ou `WindowWidthSizeClass.Expanded`, retrato ou paisagem), **When** o usuário visualiza e rola a tela inicial verticalmente, **Then** são exibidos exatamente 2 cards por linha nas duas primeiras linhas e o 5º card aparece na primeira coluna da terceira linha com a mesma largura dos demais (meia linha, sem esticar). *(CA-04)*
3. **Given** alteração de orientação ou redimensionamento de janela (ex.: retrato ↔ paisagem ou dobrável `Compact` ↔ `Medium`/`Expanded`), **When** a composição é atualizada, **Then** a regra de colunas (`1` vs `2`) é aplicada imediatamente sem perda de estado de navegação/dados e sem crash.
4. **Given** documentos recentes e pastas favoritas carregados dos repositórios SQLite, **When** a tela inicial exibe as seções, **Then** a ordenação interna fornecida pelos repositórios permanece inalterada.

---

### User Story 3 — Integridade das interações, cards indisponíveis e área segura dos FABs (Priority: P2)

Como usuário da biblioteca local de PDFs, quero que todas as ações e estados visuais existentes nos cards de pastas e de recentes continuem funcionando sem cortes ou sobreposições no novo layout vertical em 1 e 2 colunas, e que o último card fique totalmente acessível acima dos botões flutuantes (`FAB`s).

**Why this priority**: Garante paridade funcional e visual completa (incluindo o fluxo crítico de recuperação `"Restaurar PDF"` para documentos indisponíveis e o tema Neo-Brutalism claro/Catppuccin Mocha escuro) sem regressões de acessibilidade ou toque.

**Independent Test**: Renderizar `HomeScreen` em 1 coluna (`Compact`) e 2 colunas (`Expanded`) contendo cards disponíveis, cards indisponíveis (`isAvailable = false`) e pastas favoritas, validar cliques de abrir PDF, remover recente, `"Restaurar PDF"`, abrir pasta e `"Unpin folder"`, e rolar até o fim da lista verificando que o botão `"Restaurar PDF"` do último card fica posicionado acima do `FAB` sem sobreposição.

**Acceptance Scenarios**:

1. **Given** documentos recentes disponíveis e indisponíveis (`isAvailable = false`) e pastas favoritas em layout de 1 coluna e de 2 colunas, **When** o usuário interage com abrir PDF, remover recente, acionar `"Restaurar PDF"`, abrir pasta ou `"Unpin folder"`, **Then** todos os `HomeIntent`s correspondentes são disparados corretamente e nenhum texto, badge (`"Arquivo indisponível"`) ou botão sofre corte ou sobreposição. *(CA-07)*
2. **Given** uma lista vertical de recentes que excede a altura visível da tela com o último item indisponível (exibindo `"Restaurar PDF"`), **When** o usuário rola até o final da lista, **Then** o último card e seu botão `"Restaurar PDF"` ficam completamente visíveis e clicáveis acima dos `FAB`s (`"Open PDF"`). *(CA-08)*
3. **Given** o código atualizado na branch da funcionalidade, **When** os comandos `./gradlew testDebugUnitTest` e `./gradlew assembleDebug` são executados, **Then** ambos concluem com sucesso sem erros de compilação ou falhas nos testes. *(CA-09)*

---

### Edge Cases

- **Biblioteca totalmente vazia**: `recentDocuments` e `favoriteFolders` vazios → exibe apenas `HomeEmptyState` (sem `FAB`).
- **Apenas uma seção populada**: se `favoriteFolders` estiver vazia, `"Jump Back In"` começa diretamente no topo sem espaçamento morto superior extra (`sectionTopSpacing` não é aplicado quando `index == 0`); o mesmo vale quando apenas `favoriteFolders` possui itens.
- **Quantidade ímpar de pastas favoritas no tablet com recentes abaixo**: ex.: 1 ou 3 pastas favoritas em `Medium`/`Expanded` → o cabeçalho `"Jump Back In"` usa `span = { GridItemSpan(maxLineSpan) }`, iniciando sempre em uma nova linha limpa abaixo das pastas, nunca ao lado de uma pasta favorita.
- **Quantidade ímpar de recentes no tablet**: ex.: 1, 3 ou 5 recentes em `Medium`/`Expanded` → `GridCells.Fixed(2)` posiciona o último item na coluna esquerda com largura exata de 1 coluna (meia linha útil), sem esticar para a largura total.
- **Linha mista no tablet (1 card disponível + 1 card indisponível)**: o card indisponível é mais alto (possui badge `"Arquivo indisponível"` e botão `"Restaurar PDF"`); os cards não devem cortar o botão nem sobrepor a barra de progresso.
- **Títulos longos ou fonte ampliada em 2 colunas**: `RecentDocumentCard` e `FavoriteFolderCard` devem manter `maxLines = 1` + `TextOverflow.Ellipsis` no título, legenda de páginas/progresso e rótulo do botão `"Restaurar PDF"` para evitar quebra inesperada.
- **Rotação e redimensionamento de janela**: ao alternar entre `Compact` (1 col) e `Medium`/`Expanded` (2 cols) ou rotacionar um tablet, uma única instância de `LazyVerticalGrid` com `rememberLazyGridState()` preserva o estado sem crash nem recriação destrutiva.
- **Lista longa com último item indisponível**: `contentPadding` inferior de `104.dp` mantém margem segura acima do `FAB` (`56.dp` de altura + `4.dp` de sombra + `16.dp` de margem do `Scaffold` = `76.dp`).

---

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001** *(RF-01, RN-01)*: O sistema DEVE renderizar a seção de Pastas Favoritas (`"Favorite Folders"`) sempre acima da seção de Documentos Recentes (`"Jump Back In"`) quando ambas possuírem itens, em todas as classes de largura (`Compact`, `Medium`, `Expanded`).
- **FR-002** *(RF-02, RN-05, RNF-01)*: O sistema DEVE substituir o carrossel horizontal (`LazyRow`) de Documentos Recentes por uma exibição com rolagem vertical contínua integrada ao contêiner rolável único da `HomeScreen` (`LazyVerticalGrid`), sem listas roláveis aninhadas na mesma orientação.
- **FR-003** *(RF-03, RN-03)*: Em `WindowWidthSizeClass.Compact` (celulares), o sistema DEVE exibir os Documentos Recentes com exatamente **1 card por linha**, ocupando toda a largura útil respeitando as margens laterais (`16.dp`).
- **FR-004** *(RF-04, RN-03, RN-04)*: Em `WindowWidthSizeClass.Medium` e `WindowWidthSizeClass.Expanded` (tablets e dobráveis expandidos, retrato ou paisagem), o sistema DEVE exibir os Documentos Recentes em grade fixa de **exatamente 2 colunas** (`GridCells.Fixed(2)`), sem expandir para 3+ colunas em telas largas e mantendo itens finais ímpares alinhados à esquerda com largura de 1 coluna (meia linha).
- **FR-005** *(RF-05, RN-06, RNF-02)*: O sistema DEVE preservar integralmente todas as ações existentes nos cards (`OpenDocument`, `RemoveRecent`, `RequestRelinkPdf` / `"Restaurar PDF"`, badge `"Arquivo indisponível"`, `SelectFolder`, `RemoveFolder` / `"Unpin folder"`), a ordenação interna retornada pelos repositórios e o sistema visual Neo-Brutalism nos temas claro e escuro (Catppuccin Mocha).
- **FR-006** *(RF-06, RN-02)*: O sistema DEVE continuar exibindo `HomeEmptyState` quando não houver pastas nem recentes, ocultar qualquer seção vazia sem renderizar cabeçalho órfão e aplicar espaçamento superior entre seções apenas quando houver uma seção anterior visível.
- **FR-007** *(RF-07)*: O sistema DEVE aplicar espaçamento inferior seguro (`bottom = 104.dp`) no `contentPadding` da grade vertical da `HomeScreen` para que o último card de Documentos Recentes — inclusive com o botão `"Restaurar PDF"` visível — possa ser rolado totalmente acima dos botões flutuantes (`FAB`s).
- **FR-008** *(RNF-03, RNF-04)*: A lógica pura de decisão de colunas, ordem das seções e métricas de espaçamento da `HomeScreen` DEVE ser extraída para módulo Kotlin puro testável na JVM e coberta por testes unitários, complementados por testes de interface Compose cobrindo `CA-01`..`CA-08`.

### Key Entities *(nenhuma alteração em entidades persistidas)*

- **`HomeSection` (UI Layout Enum)**: Representa as seções ordenadas da tela inicial (`FAVORITE_FOLDERS`, `RECENT_DOCUMENTS`).
- **`HomeLayoutMetrics` (UI Layout Spec)**: Encapsula a configuração responsiva por classe de largura (`columns`, `horizontalPadding`, `topPadding`, `bottomPadding`, `itemSpacing`, `sectionTopSpacing`).
- **`HomeViewState`, `RecentDocument`, `FavoriteFolder`**: Reutilizados sem qualquer alteração de contrato ou persistência.

---

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% dos cenários com pastas favoritas e documentos recentes exibem `"Favorite Folders"` em coordenada vertical estritamente menor (`top` menor) que `"Jump Back In"` em `Compact`, `Medium` e `Expanded`.
- **SC-002**: Em `Compact`, 100% dos cards de recentes compartilham a mesma posição horizontal inicial e ocupam 1 coluna por linha sem rolagem horizontal.
- **SC-003**: Em `Medium` e `Expanded` (incluindo larguras `>= 1000.dp` em paisagem), os cards de recentes organizam-se em exatamente 2 colunas por linha, com o 5º item alinhado à coluna esquerda mantendo largura equivalente a 1 coluna (diferença `<= 1.dp` em relação aos cards anteriores).
- **SC-004**: Com 0 pastas favoritas e >= 1 recente (ou vice-versa), a primeira seção visível inicia exatamente no `topPadding` base (`16.dp`) sem espaçamento extra entre seções.
- **SC-005**: Ao rolar até o fim da lista com último card indisponível, o limite inferior do botão `"Restaurar PDF"` permanece acima do topo do `FAB` (`Open PDF`) e clicável.
- **SC-006**: `./gradlew testDebugUnitTest`, `./gradlew assembleDebug` e `./gradlew compileDebugAndroidTestKotlin` executam com código de saída `0`.

---

## Matriz de Rastreabilidade (PRD → Spec)

| Origem PRD | Requisito/Critério na Spec | Verificação Planejada |
|---|---|---|
| `RF-01`, `RN-01`, `CA-01`, `CA-02` | `FR-001`, US1 AS1/AS2 | `HomeLayoutPolicyTest` + `HomeScreenTest` (`Compact`/`Medium`/`Expanded`) |
| `RF-02`, `RN-05`, `RNF-01` | `FR-002`, US2 | `HomeScreenTest` + inspeção sem `LazyRow`/`LazyColumn` |
| `RF-03`, `RN-03`, `CA-03` | `FR-003`, US2 AS1 | `HomeLayoutPolicyTest` + `HomeScreenTest` (1 coluna em `Compact`) |
| `RF-04`, `RN-03`, `RN-04`, `CA-04` | `FR-004`, US2 AS2 | `HomeLayoutPolicyTest` + `HomeScreenTest` (5 itens em 2 colunas `Expanded`) |
| `RF-05`, `RN-06`, `RNF-02`, `CA-07` | `FR-005`, US3 AS1 | `HomeScreenTest` (ações disponíveis/indisponíveis/pastas em 1 e 2 cols) + `NeobrutalismThemeContractTest` |
| `RF-06`, `RN-02`, `CA-05`, `CA-06` | `FR-006`, US1 AS3/AS4 | `HomeLayoutPolicyTest` + `HomeScreenTest` (seção única + `HomeEmptyState`) |
| `RF-07`, `CA-08` | `FR-007`, US3 AS2 | `HomeLayoutPolicyTest` (`bottomPadding`) + `HomeScreenTest` (scroll até o fim acima do FAB) |
| `RNF-03`, `RNF-04`, `CA-09` | `FR-008`, US2 AS3, US3 AS3 | `./gradlew testDebugUnitTest`, `./gradlew assembleDebug`, `./gradlew compileDebugAndroidTestKotlin` |

---

## Assumptions & Out of Scope (v1)

### Assumptions
- Os textos já presentes na UI de `HomeScreen.kt` (`"Favorite Folders"`, `"Jump Back In"`, `"Open PDF"`) e `RecentDocumentCard.kt` / `FavoriteFolderCard.kt` (`"Arquivo indisponível"`, `"Restaurar PDF"`, `"Unpin folder"`) devem ser preservados integralmente para não quebrar consistência visual nem testes existentes.
- No tablet (`Medium` e `Expanded`), `FavoriteFolderCard` acompanha a mesma grade fixa de 2 colunas do `LazyVerticalGrid` único da `HomeScreen` (com `SectionHeader` ocupando `maxLineSpan`), mantendo simetria e evitando listas aninhadas.

### Out of Scope (v1)
- Lupa/campo de busca nos recentes ou nas pastas favoritas.
- Alteração de ordenação, filtros, agrupamento ou reordenação manual (drag-and-drop).
- Alterações no SQLite, modelos de domínio (`RecentDocument`, `FavoriteFolder`), backup/restauração, `ReaderScreen` ou paleta/métricas base do tema Neo-Brutalism.
- Configuração manual de quantidade de colunas pelo usuário.
