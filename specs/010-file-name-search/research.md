# Research: Busca por Nome de Arquivo (Recentes e Pasta Favoritada)

**Feature**: `010-file-name-search`  
**Date**: 2026-12-01

## 1. Normalização de Busca por Nome de Arquivo (Pure Kotlin / JVM)

- **Decision**: Implementar um módulo Kotlin puro `FileNameSearchFilter` em `core/home/FileNameSearchFilter.kt` usando `java.text.Normalizer.normalize(input, Normalizer.Form.NFD)` seguido da remoção de caracteres combinantes (`Character.getType(ch) != Character.NON_SPACING_MARK`) e `lowercase(Locale.ROOT)`, com correspondência literal via `String.contains(...)`.
- **Rationale**:
  - Atende estritamente ao Princípio II da Constituição (lógica pura desacoplada do framework Android, 100% testável na JVM).
  - Resolve buscas em português com e sem acentuação (`"Relatório"` ↔ `"relatorio"`, `"Cálculo"` ↔ `"calculo"`, `"Ç"` ↔ `"c"`).
  - Usa `contains` literal em vez de regex, garantindo segurança contra caracteres especiais comuns em nomes de PDFs (`.`, `(`, `)`, `[`, `]`, `+`, `*`, `-`, `_`).
  - Executa em sub-milissegundo para centenas de arquivos em memória (muito abaixo do orçamento de 100 ms / 16 ms por frame).
- **Alternatives considered**:
  - Consulta `SQL LIKE` no SQLite apenas para recentes: rejeitada porque a pasta favoritada lista arquivos em memória via SAF (`FolderPdfItem`), o que duplicaria a semântica de busca entre SQLite (sem normalização Unicode/diacríticos consistente) e memória. A filtragem unificada em memória com `FileNameSearchFilter` garante comportamento 100% idêntico nos dois escopos e resposta imediata sem I/O a cada tecla.
  - `Regex` com `Regex.escape`: desnecessariamente mais lento que `String.contains` para substring literal.

## 2. Gestão de Estado MVI para Buscas Independentes

- **Decision**: Armazenar os estados transitórios de busca (`isRecentsSearchVisible`, `recentsSearchQuery`, `isFolderSearchVisible`, `folderSearchQuery`) diretamente em `HomeViewState` e gerenciá-los via `HomeIntent` em `HomeViewModel`, com listas filtradas derivadas (`filteredRecentDocuments`, `filteredActiveFolderPdfs`).
- **Rationale**:
  - Mantém Unidirectional Data Flow / MVI consistente com o restante da `HomeScreen`.
  - Sobrevive a rotações de tela e mudanças de `WindowWidthSizeClass` (celular/dobrável/tablet) sem perder o termo digitado.
  - Permite testes unitários determinísticos de todas as transições (toggle, digitação, limpeza, fechamento, troca de pasta, remoção de pasta e remoção do último recente) diretamente no `HomeViewModelTest` na JVM.
- **Alternatives considered**:
  - `rememberSaveable` local dentro dos Composables: rejeitada porque dificulta testar regras de reset ao trocar/desafixar pasta e fragmenta o estado da tela fora da fonte única de verdade (`HomeViewState`).

## 3. Posicionamento Visual dos Controles de Lupa e Campo de Busca (Neo-Brutalism)

- **Decision**:
  1. **Recentes ("Jump Back In")**: adicionar `NeobrutalistIconButton` com ícone `Icons.Default.Search` ao lado do badge de contagem no `SectionHeader` da seção de recentes; quando ativado, exibir um item full-span (`GridItemSpan(maxLineSpan)`) imediatamente abaixo do cabeçalho contendo o novo componente reutilizável `NeobrutalistSearchField`.
  2. **Pasta Favoritada (`FolderContentsDialog`)**: estender `NeobrutalistDialog` com slot opcional `headerAction: (@Composable () -> Unit)? = null` para posicionar o `NeobrutalistIconButton` de lupa no canto direito do cabeçalho do diálogo (visível quando `!isLoading && pdfList.isNotEmpty()`); quando ativado, exibir `NeobrutalistSearchField` fixo acima da `LazyColumn` filtrada dentro do diálogo.
- **Rationale**:
  - Preserva integralmente a reorganização da `HomeScreen` (Spec 009): Pastas Favoritas no topo, Recentes em `LazyVerticalGrid` único (1 coluna no Compact, 2 colunas no Medium/Expanded), sem scroll aninhado e sem quebrar testes existentes.
  - Mantém consistência total com o tema Neo-Brutalism (bordas sólidas, sombras rígidas, suporte a Light e Dark Catppuccin Mocha) e áreas de toque mínimas confortáveis (`40.dp` no botão de ícone, altura confortável no campo de texto).
  - Manter o campo de busca fixo fora da `LazyColumn` dentro do diálogo garante usabilidade mesmo com o teclado virtual aberto.
- **Alternatives considered**:
  - Barra de busca global na `TopAppBar`: rejeitada porque o requisito especifica explicitamente duas lupas dedicadas e independentes — (1) lupa nos recentes e (2) lupa nos arquivos da pasta favoritada.
  - `Material3 OutlinedTextField` padrão: rejeitada porque conflita visualmente com bordas/sombras rígidas do Neo-Brutalism; `BasicTextField` encapsulado em `NeobrutalistSearchField` mantém fidelidade total ao sistema de design.
