# madruga665-pdf-reader

Leitor de PDF nativo **100% offline** para Android (smartphones, dobráveis e tablets), construído com **Kotlin**, **Jetpack Compose**, **Material 3** e arquitetura **Clean Architecture + MVI**. O aplicativo combina leitura fluida com rolagem automática ajustável, anotações com caneta stylus, banco local SQLite com backup portátil `.db` e identidade visual **Neo-Brutalism** nos temas **Claro** e **Escuro (Catppuccin Mocha)**.

---

## Capturas de tela

<table>
  <thead>
    <tr>
      <th align="center">Tema Claro (Neo-Brutalism)</th>
      <th align="center">Tema Escuro (Catppuccin Mocha)</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center">
        <img src="docs/screenshots/home-light.png" alt="Tela Inicial no tema claro Neo-Brutalism exibindo pastas favoritas e documentos recentes" width="280" /><br />
        <sub><strong>Tela Inicial — Tema Claro</strong><br />Pastas favoritas, documentos recentes com progresso de leitura e busca por nome.</sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/home-dark.png" alt="Tela Inicial no tema escuro Catppuccin Mocha exibindo pastas favoritas e documentos recentes" width="280" /><br />
        <sub><strong>Tela Inicial — Tema Escuro</strong><br />Mesma organização responsiva com contraste adaptado ao tema Catppuccin Mocha.</sub>
      </td>
    </tr>
    <tr>
      <td align="center">
        <img src="docs/screenshots/reader-light.png" alt="Leitor de PDF no tema claro Neo-Brutalism exibindo documento renderizado e painel de auto-scroll" width="280" /><br />
        <sub><strong>Leitor de PDF — Tema Claro</strong><br />Renderização nítida de páginas, painel de auto-scroll (px/s) e botão de anotações.</sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/reader-dark.png" alt="Leitor de PDF no tema escuro Catppuccin Mocha exibindo documento renderizado e painel de auto-scroll" width="280" /><br />
        <sub><strong>Leitor de PDF — Tema Escuro</strong><br />Controles flutuantes de rolagem automática e barra superior no modo escuro.</sub>
      </td>
    </tr>
    <tr>
      <td align="center">
        <img src="docs/screenshots/settings-light.png" alt="Tela de Configurações no tema claro Neo-Brutalism exibindo seleção de tema e acesso a Backup e Restauração" width="280" /><br />
        <sub><strong>Configurações — Tema Claro</strong><br />Seletor de tema (Seguir o sistema, Claro, Escuro) e seção Dados e Backup.</sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/settings-dark.png" alt="Tela de Configurações no tema escuro Catppuccin Mocha exibindo seleção de tema e acesso a Backup e Restauração" width="280" /><br />
        <sub><strong>Configurações — Tema Escuro</strong><br />Aplicação imediata do tema Catppuccin Mocha em toda a interface.</sub>
      </td>
    </tr>
    <tr>
      <td align="center">
        <img src="docs/screenshots/backup-dialog-light.png" alt="Diálogo de Backup e Restauração (.db) no tema claro Neo-Brutalism" width="280" /><br />
        <sub><strong>Backup e Restauração (.db) — Tema Claro</strong><br />Exportação e importação local do banco SQLite via Storage Access Framework.</sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/backup-dialog-dark.png" alt="Diálogo de Backup e Restauração (.db) no tema escuro Catppuccin Mocha" width="280" /><br />
        <sub><strong>Backup e Restauração (.db) — Tema Escuro</strong><br />Diálogo Neo-Brutalism de backup local adaptado ao modo escuro.</sub>
      </td>
    </tr>
  </tbody>
</table>

---

## Funcionalidades (`v1.1.0`)

### Biblioteca e Tela Inicial
- **Abertura via Storage Access Framework (SAF):** selecione PDFs diretamente pelo seletor do sistema (`OpenDocument`) com permissão persistente de leitura, ou abra arquivos PDF a partir de outros aplicativos (`ACTION_VIEW`).
- **Pastas favoritas (`Favorite Folders`):** fixe diretórios locais (`OpenDocumentTree`) para listar e abrir rapidamente seus PDFs, incluindo filtro de busca por nome de arquivo dentro da pasta.
- **Documentos recentes (`Jump Back In`):** retome a leitura da última página e posição salvas, filtre recentes por nome de arquivo e revincule PDFs movidos ou renomeados fora do app preservando histórico, velocidades e anotações (com resolução assistida em caso de conflito com arquivo já cadastrado).
- **Layout responsivo:** grade adaptativa orientada por `WindowWidthSizeClass` para telas compactas, dobráveis e tablets.

### Leitor adaptativo e Auto-Scroll
- **Renderização nativa e fluida:** páginas renderizadas com `android.graphics.pdf.PdfRenderer` fora da main thread (`Dispatchers.IO`), com cache de bitmaps e virtualização.
- **Rolagem automática configurável:** velocidade contínua em `px/s` (`10` a `500 px/s`), presets rápidos (**Slow** `40 px/s`, **Medium** `90 px/s` e **Fast** `180 px/s`), controle por slider/botões `−`/`+` e atalhos de teclado físico (`Espaço` para pausar/retomar, `+`/`=` e `-` para ajustar velocidade).
- **Velocidade salva por PDF:** salve uma velocidade padrão individual para cada documento ou restaure o padrão global do aplicativo.
- **Persistência de sessão:** memoriza página atual, posição de rolagem normalizada e nível de zoom (`0.5x` a `4.0x`).

### Anotações com caneta / stylus e exportação
- **Desenho imediato com stylus:** compatível com Samsung S Pen e outras canetas Android, mesmo com a barra de ferramentas recolhida, mantendo o dedo livre para rolar e dar zoom no modo padrão.
- **Sensibilidade à pressão e rejeição de palma:** variação de espessura por pressão com suavização exponencial (e fallback uniforme quando o hardware não informa pressão), rejeição de palma com janela de amortecimento de `150 ms`, indicador discreto de proximidade (*hover*) e atalho de borracha temporária pelo botão lateral ou ponta borracha da caneta.
- **Convivência com auto-scroll:** iniciar qualquer anotação pausa automaticamente a rolagem contínua em andamento.
- **Conjunto completo de ferramentas:** **Caneta**, **Marca-texto** (semitransparente sobre o conteúdo do PDF), **Borracha** (remoção por elemento), **Linha reta**, **Seta**, **Retângulo**, **Elipse** e **Texto** (criar, editar, mover e excluir), com paleta de cores e espessuras/tamanhos lembrados por ferramenta.
- **Modo opcional para uso sem caneta:** alternador **Desenhar com dedo** (1 dedo anota; 2 dedos mantêm rolagem e zoom por pinça), sempre redefinido para desativado ao reabrir o leitor.
- **Edição segura e persistente:** histórico sequencial de **Desfazer/Refazer**, ação **Limpar página** com diálogo de confirmação reversível e armazenamento em coordenadas normalizadas no SQLite local — preservando alinhamento em qualquer zoom/rotação sem modificar o arquivo PDF original.
- **Exportar PDF anotado:** gera uma nova cópia `.pdf` 100% offline com todas as anotações renderizadas sobre as páginas originais e salva no local escolhido via SAF.

### Configurações e Tema
- **Tela dedicada de Configurações:** acessível pelo ícone de engrenagem na barra superior da Tela Inicial, organizada nas seções **Aparência** e **Dados e Backup**.
- **Seleção de tema com aplicação imediata:** escolha entre **Seguir o sistema**, **Claro** (Neo-Brutalism) e **Escuro** (Catppuccin Mocha). A mudança é aplicada instantaneamente em todas as telas, diálogos, snackbars e barras de status/navegação do Android sem reiniciar o app, e fica salva no banco SQLite local (`app_settings`) com fallback seguro para **Seguir o sistema**.

### Backup e Restauração local (`.db`)
- **Portabilidade completa em SQLite:** em **Configurações → Dados e Backup → Backup e Restauração**, exporte e importe seu banco local (`pdf-reader-backup-YYYYMMDD-HHmm.db`) via SAF incluindo tema do aplicativo, velocidade global, metadados de PDFs, sessões de leitura, velocidades personalizadas, anotações, recentes e pastas favoritas.
- **Validação e prévia antes de restaurar:** verifica cabeçalho SQLite, integridade (`PRAGMA integrity_check`) e esquema, exibindo um resumo completo dos dados antes da confirmação.
- **Modos de restauração:**
  - **Mesclar (padrão):** preserva dados locais, mescla conflitos pela leitura mais recente mantendo velocidades personalizadas e anotações, e aplica o tema do backup quando o app local estiver em *Seguir o sistema*.
  - **Substituir tudo:** substitui integralmente as configurações, documentos, anotações, recentes e pastas locais pelos dados do arquivo `.db`.
- **Compatibilidade retroativa:** importa sem erros backups `.db` de versões anteriores (esquema v1 sem tabela de anotações e backups sem chave de tema salva), além de migrar automaticamente dados legados do DataStore para o SQLite local na primeira inicialização.

### Privacidade
- **100% offline:** o aplicativo não solicita permissão de internet (`AndroidManifest.xml` sem `INTERNET`), não coleta telemetria nem depende de serviços em nuvem.
- **Acesso restrito ao que você autoriza:** arquivos, pastas e backups são acessados exclusivamente via Storage Access Framework (SAF).

---

## Instalação

A forma mais rápida de instalar a versão **`v1.1.0`** em um dispositivo Android (Android 8.0 ou superior) é baixar o APK publicado na página de Releases do GitHub:

- **[Baixar última release (`v1.1.0`) no GitHub Releases](https://github.com/madruga665/madruga665-pdf-reader/releases/latest)**

Também é possível compilar e instalar o APK diretamente a partir do código-fonte seguindo as instruções abaixo.

---

## Como usar

1. **Abrir um PDF:** na tela inicial, toque no botão **Open PDF** (na barra superior ou no botão flutuante) e selecione o arquivo pelo seletor do sistema.
2. **Organizar pastas e recentes:** fixe pastas pelo ícone **Pin folder** para acessá-las em **Favorite Folders**, retome leituras em **Jump Back In** e use a lupa para filtrar documentos pelo nome.
3. **Controlar o auto-scroll:** no leitor, use o botão de play/pause, escolha um preset (**Slow**, **Medium**, **Fast**) ou ajuste a velocidade fina em `px/s`. Toque em **Salvar neste PDF** para gravar a velocidade daquele documento ou em **Restaurar** para voltar ao padrão global.
4. **Anotar com caneta ou dedo:** encoste a stylus diretamente sobre a página para desenhar ou abra a barra de anotações para alternar ferramentas, cores, espessuras, **Desenhar com dedo**, **Desfazer/Refazer**, **Limpar página** ou **Exportar PDF anotado**.
5. **Trocar tema e gerenciar backups:** toque no ícone de engrenagem (**Configurações**) na tela inicial para alternar entre **Seguir o sistema**, **Claro** e **Escuro**, ou abra **Backup e Restauração** para exportar/importar seu arquivo `.db`.

---

## Requisitos, build e testes locais

### Requisitos de ambiente
- **JDK 21** para executar o daemon do Gradle (definido em [`gradle/gradle-daemon-jvm.properties`](gradle/gradle-daemon-jvm.properties)); o código Kotlin (`2.4.0`) é compilado com alvo de bytecode **Java 17** (`JvmTarget.JVM_17`).
- **Android SDK 35** (`compileSdk = 35`, `targetSdk = 35`, `minSdk = 26` — Android 8.0+).
- **Android Studio** ou o Gradle Wrapper incluído no repositório (`./gradlew`).

### Comandos

Execute na raiz do repositório:

```bash
# Executar todos os testes unitários na JVM
./gradlew testDebugUnitTest

# Compilar o APK de depuração
./gradlew assembleDebug

# Executar verificações estáticas do Android Lint
./gradlew lintDebug

# Instalar o APK de depuração em um aparelho ou emulador conectado
./gradlew installDebug
```

### Integração Contínua (CI)

Todo pull request direcionado à branch `main` executa o workflow [`.github/workflows/ci.yml`](.github/workflows/ci.yml) em `ubuntu-latest` com **JDK 21** (Temurin), validando o Gradle Wrapper e rodando `./gradlew testDebugUnitTest --stacktrace` e `./gradlew assembleDebug --stacktrace` (com upload automático dos relatórios de teste em caso de falha).

---

## Arquitetura e estrutura de pastas

O projeto segue **Clean Architecture** com fluxo unidirecional **MVI** (`Intent` → `ViewModel` → `ViewState` / `SideEffect`), mantendo modelos de domínio, motor de rolagem, políticas de anotação/stylus e regras de banco/backup desacoplados para testes rápidos na JVM.

```text
.
├── .github/workflows/ci.yml          # Pipeline de CI (testes unitários + build debug)
├── docs/screenshots/                 # Capturas de tela exibidas neste README
├── specs/                            # Especificações, planos e tarefas por funcionalidade
├── gradle/
│   ├── gradle-daemon-jvm.properties  # Toolchain do Gradle (JDK 21)
│   └── libs.versions.toml            # Catálogo de versões (AGP 8.7.2, Kotlin 2.4.0, Compose BOM)
└── app/src/main/java/com/madruga665/pdfreader/
    ├── MainActivity.kt               # Ponto de entrada, launchers SAF e navegação raiz
    ├── core/
    │   ├── annotations/              # Modelos, pressão, rejeição de palma, hit-test, undo/redo e exportação PDF
    │   ├── backup/                   # Gateway SAF, validação SQLite, mesclagem (MERGE/REPLACE) e repositório .db
    │   ├── database/                 # Esquema SQLite (pdf_reader.db, user_version = 2), driver e migrações
    │   ├── documents/                # Verificação de disponibilidade e revinculação de arquivos movidos
    │   ├── engine/                   # Motor de cálculo de auto-scroll desacoplado (AutoScrollEngine)
    │   ├── home/                     # Repositórios de recentes, pastas favoritas e busca por nome
    │   ├── model/                    # Modelos Kotlin puros (AppThemeMode, ReadingSession, SpeedPreset, etc.)
    │   ├── repository/               # Acesso e renderização de páginas via PdfRenderer
    │   ├── settings/                 # Contrato de persistência de preferências de tema
    │   └── storage/                  # PdfReaderAppStorage, stores SQLite e migração legada de DataStore
    └── ui/
        ├── components/               # Viewport PDF, controles de auto-scroll, toolbar de anotações e diálogos
        ├── home/                     # Tela Inicial (HomeScreen, HomeViewModel, estado, intents e layout)
        ├── navigation/               # Rotas do aplicativo (AppScreen: Home, Reader, Settings)
        ├── reader/                   # Estado, intents, side effects e ViewModel do Leitor
        ├── settings/                 # Tela de Configurações (SettingsScreen, SettingsViewModel e layout)
        └── theme/                    # Tema Neo-Brutalism Claro, Catppuccin Mocha Escuro, tipografia e modificadores
```

---

## Documentação adicional

- [AGENTS.md](AGENTS.md) — contexto técnico, diretrizes de qualidade e comandos de validação do projeto.
- [specs/](specs/) — especificações detalhadas, planos técnicos e histórico de evolução das funcionalidades (`001` a `012`).
