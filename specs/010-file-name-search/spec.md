# Feature Specification: Busca por Nome de Arquivo (Recentes e Pasta Favoritada)

**Feature Branch**: `010-file-name-search`  
**Created**: 2026-12-01  
**Status**: Implemented  
**Input**: User description: "Add buca por nome do arquivo. 1 - Lupa de busca nos recentes, 2 - Lupa de busca nos arquivos da pasta favoritada"

---

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Busca por nome nos documentos recentes (Priority: P1)

Como usuário com diversos documentos no histórico recente, quero acionar um botão de lupa diretamente na seção de **Documentos Recentes** ("Jump Back In") para abrir um campo de busca e filtrar os documentos pelo nome do arquivo em tempo real, podendo limpar o texto ou fechar a busca facilmente e continuar interagindo normalmente com os resultados.

**Why this priority**: A seção de recentes acumula documentos ao longo do uso diário; permitir localizar um PDF pelo nome diretamente na lista de recentes elimina a necessidade de rolar extensivamente para retomar uma leitura.

**Independent Test**: Pode ser testada isoladamente exibindo a tela inicial com múltiplos documentos recentes, tocando na lupa da seção de recentes, digitando termos parciais (incluindo maiúsculas/minúsculas diferentes e palavras com/sem acentos), verificando a filtragem imediata da lista, o estado vazio quando não há correspondência, a limpeza/fechamento da busca e a abertura/remoção/restauração de um documento filtrado.

**Acceptance Scenarios**:

1. **Given** a tela inicial exibindo a seção de Documentos Recentes com ao menos um documento, **When** o usuário visualiza o cabeçalho da seção de recentes, **Then** um botão de busca com ícone de lupa está visível e acessível junto ao cabeçalho da seção.
2. **Given** o usuário visualizando a seção de recentes com múltiplos arquivos (ex.: `"Relatório Anual.pdf"`, `"Manual Kotlin.pdf"`, `"Contrato_2026.pdf"`), **When** o usuário toca na lupa e digita `"relatorio"`, **Then** o campo de busca é exibido e a lista de recentes mostra apenas `"Relatório Anual.pdf"` (correspondência parcial, sem distinção de maiúsculas/minúsculas ou acentos), preservando a ordem original dos itens correspondentes.
3. **Given** uma busca ativa nos recentes com termo que não corresponde a nenhum documento, **When** a filtragem é aplicada, **Then** a seção de recentes exibe uma mensagem clara indicando que nenhum documento foi encontrado para o termo pesquisado, mantendo o campo de busca visível e editável (sem exibir o estado vazio global da tela inicial).
4. **Given** uma busca ativa nos recentes exibindo um subconjunto filtrado, **When** o usuário limpa o texto ou fecha a busca, **Then** todos os documentos recentes voltam a ser exibidos na ordem original.
5. **Given** resultados filtrados na seção de recentes, **When** o usuário toca em um documento para abrir, aciona remover recente ou aciona restaurar um PDF indisponível, **Then** a ação funciona normalmente sobre o documento correspondente.
6. **Given** uma busca ativa na seção de recentes quando existem pastas favoritas acima, **When** o usuário digita na busca de recentes, **Then** a seção de Pastas Favoritas permanece inalterada e visível normalmente.

---

### User Story 2 - Busca por nome nos arquivos da pasta favoritada (Priority: P1)

Como usuário que abre uma pasta favoritada com muitos PDFs, quero acionar um botão de lupa no painel/diálogo de arquivos da pasta favoritada para filtrar os PDFs daquela pasta pelo nome do arquivo em tempo real, abrir qualquer arquivo encontrado e ter a busca reiniciada automaticamente ao fechar ou trocar de pasta.

**Why this priority**: Pastas favoritadas podem conter dezenas ou centenas de arquivos PDF (ex.: apostilas, livros, partituras ou faturas); localizar rapidamente um arquivo específico dentro da pasta é essencial para produtividade, especialmente em tablets.

**Independent Test**: Pode ser testada isoladamente abrindo uma pasta favoritada com múltiplos PDFs, tocando na lupa dentro do diálogo de conteúdo da pasta, digitando termos parciais com variações de caixa e acentuação, verificando a filtragem imediata, o estado de nenhum resultado encontrado, a abertura de um PDF filtrado e o reset do estado de busca ao fechar ou abrir outra pasta.

**Acceptance Scenarios**:

1. **Given** uma pasta favoritada aberta contendo um ou mais arquivos PDF carregados, **When** o usuário visualiza o painel da pasta, **Then** um botão de busca com ícone de lupa está visível e acessível na área superior do painel.
2. **Given** uma pasta favoritada com múltiplos PDFs (ex.: `"Álgebra Linear.pdf"`, `"Cálculo I.pdf"`, `"Física Clássica.pdf"`), **When** o usuário toca na lupa e digita `"calculo"`, **Then** o campo de busca é exibido e apenas `"Cálculo I.pdf"` é listado (busca parcial, sem distinção de maiúsculas/minúsculas ou acentos), preservando a ordem original dos arquivos.
3. **Given** uma busca ativa na pasta favoritada cujo termo não corresponde a nenhum arquivo da pasta, **When** a filtragem é aplicada, **Then** uma mensagem clara de nenhum arquivo encontrado para a busca é exibida (diferente da mensagem de pasta vazia), mantendo o campo de busca visível para editar ou limpar o termo.
4. **Given** uma busca ativa na pasta favoritada exibindo resultados filtrados, **When** o usuário toca em um arquivo PDF listado, **Then** o documento é aberto normalmente no leitor.
5. **Given** uma busca ativa em uma pasta favoritada, **When** o usuário limpa o termo, fecha o campo de busca, fecha o diálogo da pasta ou seleciona outra pasta favoritada, **Then** o filtro é limpo/reiniciado de modo que a lista completa ou a nova pasta abra sem resquício da pesquisa anterior.

---

### User Story 3 - Experiência consistente e responsiva em celulares e tablets (Priority: P2)

Como usuário que utiliza o leitor tanto em celular quanto em tablet (nos temas claro e escuro), quero que os controles de lupa e os campos de busca nos recentes e na pasta favoritada mantenham boa legibilidade, áreas de toque confortáveis, consistência visual com o restante do aplicativo e comportamento previsível em layouts de 1 coluna e 2 colunas.

**Why this priority**: O aplicativo atende smartphones, dobráveis e tablets; o campo de busca e o botão de lupa não podem quebrar o cabeçalho, causar sobreposição de elementos ou perder foco/usabilidade ao alternar orientações ou tamanhos de tela.

**Independent Test**: Pode ser testada renderizando a tela inicial e o diálogo da pasta favoritada em larguras compactas (celular) e expandidas (tablet), validando que o botão de lupa, o campo de busca, o botão de limpar/fechar e o estado vazio de busca ficam legíveis, clicáveis e sem cortes em 1 e 2 colunas.

**Acceptance Scenarios**:

1. **Given** a tela inicial em tela compacta (1 coluna) ou expandida/tablet (2 colunas), **When** o usuário ativa a busca nos recentes, **Then** o campo de busca ocupa toda a largura útil da seção sem empurrar ou cortar o título/contador e os resultados continuam respeitando o layout de colunas (1 coluna no celular, 2 colunas no tablet).
2. **Given** o diálogo de arquivos da pasta favoritada em celular ou tablet, **When** o usuário ativa a busca e o teclado virtual aparece, **Then** o campo de busca e a lista filtrada permanecem acessíveis e roláveis dentro do diálogo sem cortes nos botões de ação ("Unpin" / "Close").

---

### Edge Cases

- **Espaços em branco no termo de busca**: Digitar apenas espaços (`"   "`) deve ser tratado como consulta vazia, exibindo todos os itens sem filtrar indevidamente; espaços extras nas extremidades (`"  relatorio  "`) devem ser ignorados.
- **Busca com caracteres especiais ou extensão `.pdf`**: Termos contendo pontos, hífens, sublinhados ou parênteses (ex.: `"2026-01"`, `"_v2.pdf"`, `"(final)"`) devem ser tratados como texto literal, sem causar falhas de expressão regular.
- **Maiúsculas, minúsculas e acentos**: `"Relatório"`, `"relatorio"`, `"RELATÓRIO"` e `"ç"`/`"c"` devem produzir correspondência equivalente.
- **Remoção do último item correspondente durante busca nos recentes**: Se o usuário remover um documento filtrado e nenhum outro recente corresponder à consulta ativa, a seção exibe o estado de nenhum resultado encontrado (ou o estado vazio global caso a lista total de recentes e pastas favoritas fique vazia).
- **Pasta favoritada sem PDFs ou ainda carregando**: Enquanto a pasta estiver carregando ou não contiver nenhum arquivo PDF, a lupa não deve induzir o usuário a pesquisar em uma lista vazia (fica oculta ou inativa até haver arquivos carregados).
- **Lista grande de arquivos**: Filtrar dezenas ou centenas de nomes de arquivos em memória deve responder instantaneamente a cada caractere digitado sem travamentos na interface.
- **Independência entre buscas**: O termo pesquisado nos recentes não interfere na busca da pasta favoritada e vice-versa.

---

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: O sistema DEVE exibir um botão de busca com ícone de lupa na seção de Documentos Recentes sempre que houver ao menos um documento recente disponível.
- **FR-002**: Ao acionar a lupa na seção de Documentos Recentes, o sistema DEVE alternar a exibição de um campo de entrada de texto para busca por nome de arquivo na seção de recentes, com controle explícito para limpar o texto e fechar a busca.
- **FR-003**: O sistema DEVE filtrar os Documentos Recentes em tempo real à medida que o usuário digita, comparando o termo informado contra o nome do arquivo de cada documento recente.
- **FR-004**: O sistema DEVE exibir um botão de busca com ícone de lupa no diálogo de arquivos de uma Pasta Favoritada quando os arquivos da pasta estiverem carregados e houver ao menos um PDF listado.
- **FR-005**: Ao acionar a lupa no diálogo da Pasta Favoritada, o sistema DEVE alternar a exibição de um campo de entrada de texto para busca por nome de arquivo dos PDFs daquela pasta, com controle explícito para limpar o texto e fechar a busca.
- **FR-006**: O sistema DEVE filtrar os arquivos PDF da Pasta Favoritada em tempo real à medida que o usuário digita, comparando o termo informado contra o nome de cada arquivo PDF.
- **FR-007**: A correspondência de busca por nome de arquivo (tanto nos recentes quanto na pasta favoritada) DEVE ser por substring literal, insensível a maiúsculas/minúsculas, insensível a acentos/diacríticos, ignorar espaços iniciais/finais do termo e preservar a ordem original dos itens correspondentes.
- **FR-008**: Quando a busca estiver ativa com texto preenchido e nenhum item corresponder, o sistema DEVE exibir um estado informativo de "nenhum arquivo encontrado" no escopo pesquisado (recentes ou pasta favoritada), mantendo o campo de busca acessível para edição ou limpeza.
- **FR-009**: Quando o usuário limpar o texto da busca ou fechar o campo de busca, o sistema DEVE restaurar imediatamente a lista completa do respectivo escopo (recentes ou pasta favoritada).
- **FR-010**: Ao fechar o diálogo da pasta favoritada, desafixar a pasta ativa ou abrir outra pasta favoritada, o sistema DEVE reiniciar o estado da busca da pasta (fechando o campo e limpando o termo anterior).
- **FR-011**: O estado de busca dos Documentos Recentes e o estado de busca dos arquivos da Pasta Favoritada DEVEM ser independentes entre si.
- **FR-012**: Todas as ações existentes sobre os itens listados (abrir documento, remover recente, restaurar PDF indisponível, abrir PDF da pasta, desafixar pasta) DEVEM continuar funcionando integralmente sobre os itens filtrados.
- **FR-013**: A exibição do indicador de quantidade na seção de Documentos Recentes DEVE refletir claramente os resultados durante uma busca ativa (exibindo quantos itens correspondem ao filtro) e retornar à contagem total quando o filtro for limpo.

### Key Entities *(include if feature involves data)*

- **Consulta de Busca de Arquivo (File Search Query)**: Termo textual transitório de filtragem por escopo (Recentes ou Pasta Favoritada), composto por visibilidade do campo de busca e texto atual digitado; não requer persistência permanente entre reinícios do aplicativo.
- **Documento Recente**: Registro já existente de PDF acessado recentemente, cujo atributo principal pesquisável é o nome do arquivo.
- **Arquivo PDF de Pasta Favoritada**: Item já existente listado a partir de uma pasta fixada, cujo atributo principal pesquisável é o nome do arquivo.

---

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Usuários conseguem ativar a busca nos Documentos Recentes com 1 toque na lupa e visualizar a lista filtrada em tempo real em menos de 100 ms após cada tecla digitada para listas de até 500 itens.
- **SC-002**: Usuários conseguem ativar a busca nos arquivos de uma Pasta Favoritada com 1 toque na lupa e visualizar os PDFs filtrados em tempo real em menos de 100 ms após cada tecla digitada para pastas com até 500 arquivos.
- **SC-003**: 100% das consultas com variações de maiúsculas/minúsculas, acentuação, espaços nas extremidades e caracteres literais especiais (como `.`, `-`, `_`, `(` e `)`) retornam exatamente os arquivos esperados na ordem original, sem falhas.
- **SC-004**: 100% dos fluxos de limpeza, fechamento da busca e troca/fechamento de pasta restauram a exibição completa esperada sem resíduos de pesquisas anteriores.
- **SC-005**: 100% das interações existentes (abrir PDF, remover recente, restaurar PDF indisponível, abrir PDF da pasta e desafixar pasta) continuam funcionando sem regressão tanto em telas compactas (celular) quanto em telas expandidas (tablet).

---

## Assumptions

- A busca é exclusivamente pelo **nome do arquivo** (não inclui busca dentro do conteúdo textual interno das páginas dos PDFs).
- A busca nos Documentos Recentes filtra apenas os itens da seção de Documentos Recentes; a seção de Pastas Favoritas permanece inalterada acima.
- A busca na Pasta Favoritada filtra os arquivos PDF já carregados da pasta aberta atualmente (não faz varredura recursiva adicional no sistema de arquivos além do que já é carregado pela pasta).
- O termo digitado é transitório (estado de interface/sessão ativa), não sendo persistido em banco de dados ao fechar o aplicativo.
- O visual dos botões de lupa e campos de busca seguirá integralmente a identidade visual atual do aplicativo nos temas claro e escuro.
