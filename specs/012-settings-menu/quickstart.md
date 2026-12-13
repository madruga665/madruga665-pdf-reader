# Quickstart & Validation Guide: Menu de Configuração

**Feature**: `012-settings-menu`  
**Date**: 2026-12-12  
**Plan**: [plan.md](plan.md) | **Contracts**: [contracts/settings-contract.md](contracts/settings-contract.md) | **Data Model**: [data-model.md](data-model.md)

---

## 1. Pré-requisitos de Ambiente

- **JDK 21 (validado no host)**: `/home/madruga665/.jdks/jbrsdk_jcef-21.0.11` (`OpenJDK 21.0.11+10-1163.116-jcef`)
- **Alvo do build**: Kotlin `2.4.0`, JVM target `17`, `minSdk 26`, `compileSdk 35`, `targetSdk 35`
- **Operação 100% offline**: nenhuma dependência ou chamada de rede (`RNF-04`).

---

## 2. Comandos de Validação Automatizada (JVM + Build)

### 2.1 Suíte Completa de Testes Unitários JVM (`CA-11`, `RNF-06`)

```bash
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace
```

**Resultado esperado**: 100% dos testes verdes (baseline de **29 suites / 285 testes** + novas suítes de `AppThemeMode`, `SqliteThemePreferencesRepository`, persistência/fallback em `app_settings`, backup `.db` com tema em Substituir/Mesclar/legado, `SettingsLayoutPolicy`, `SettingsViewModel` e contrato de `PdfReaderTheme`).

### 2.2 Suítes Focadas por Onda (Wave Verification)

```bash
# Wave 1 — Modelo puro AppThemeMode
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest \
  --tests "com.madruga665.pdfreader.core.model.AppThemeModeTest" --stacktrace

# Wave 2A — SQLite theme_mode + Backup .db (Substituir, Mesclar, Retrocompatibilidade)
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest \
  --tests "com.madruga665.pdfreader.core.storage.SqlitePdfDocumentStoreTest" \
  --tests "com.madruga665.pdfreader.core.storage.SqliteThemePreferencesRepositoryTest" \
  --tests "com.madruga665.pdfreader.core.backup.*" --stacktrace

# Wave 2B — Política de layout e MVI SettingsViewModel
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest \
  --tests "com.madruga665.pdfreader.ui.settings.*" --stacktrace

# Wave 2C — Contrato do tema Neo-Brutalism (Claro + Catppuccin Mocha Escuro)
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest \
  --tests "com.madruga665.pdfreader.ui.theme.NeobrutalismThemeContractTest" --stacktrace

# Wave 3A — Home + Suíte Completa
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest \
  --tests "com.madruga665.pdfreader.ui.home.*" --stacktrace
```

### 2.3 Compilação do APK de Depuração (`CA-11`)

```bash
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew assembleDebug --stacktrace
```

**Resultado esperado**: `BUILD SUCCESSFUL` com APK gerado em `app/build/outputs/apk/debug/app-debug.apk`.

---

## 3. Roteiro de QA Passo a Passo (`CA-01` – `CA-11`)

### 3.1 `CA-01` — Barra superior da Tela Inicial atualizada
1. Abrir o aplicativo na Tela Inicial (`HomeScreen`).
2. Confirmar que o botão de **Backup e Restauração** não aparece mais na `TopAppBar`.
3. Confirmar que o ícone de engrenagem (**Configurações**) está visível e clicável na `TopAppBar`.
4. Testar as ações **Fixar pasta** e **Abrir PDF** confirmando funcionamento normal.

### 3.2 `CA-02` — Abertura, estrutura e retorno da tela de Configurações
1. Na Tela Inicial, tocar no ícone de engrenagem (**Configurações**).
2. Confirmar exibição da tela dedicada com `TopAppBar` contendo título **"Configurações"** e botão Voltar.
3. Confirmar presença das duas seções organizadas: **Aparência** (com seletor de tema) e **Dados e Backup** (com **Backup e Restauração**).
4. Tocar no botão Voltar da barra superior → confirmar retorno limpo à Tela Inicial.
5. Abrir Configurações novamente e acionar o botão/gesto Voltar do sistema Android → confirmar retorno limpo à Tela Inicial.

### 3.3 `CA-03` — Padrão inicial e modo Seguir o sistema
1. Em uma instalação limpa (limpar dados do app nas configurações do Android), abrir o aplicativo e acessar **Configurações**.
2. Confirmar que **Seguir o sistema** está selecionado em **Aparência**.
3. Alternar o Modo Escuro global nas configurações rápidas do Android (Claro ↔ Escuro) e retornar ao app.
4. Confirmar que o app acompanha automaticamente o tema Claro Neo-Brutalism e Catppuccin Mocha Escuro.

### 3.4 `CA-04` — Troca imediata entre Claro, Escuro e Seguir o sistema
1. Em **Configurações → Aparência**, selecionar **Escuro**:
   - Confirmar mudança imediata da tela de Configurações e dos ícones/cores das barras de status e navegação sem reiniciar o app.
2. Selecionar **Claro**:
   - Confirmar mudança imediata para o tema Claro Neo-Brutalism e barras de sistema claras.
3. Voltar à Tela Inicial, abrir um diálogo (ex.: conteúdo de pasta favorita ou Backup em Configurações) e abrir um PDF no Leitor:
   - Confirmar tema consistente em Home, Leitor de PDF, diálogos e snackbars.
4. Retornar a **Configurações** e selecionar **Seguir o sistema**:
   - Confirmar retorno imediato ao acompanhamento dinâmico do sistema Android.

### 3.5 `CA-05` — Persistência do tema entre reinicializações e rotações
1. Selecionar **Escuro** nas Configurações.
2. Rotacionar o aparelho (retrato ↔ paisagem): confirmar permanência na tela de Configurações com **Escuro** aplicado e selecionado (sem retornar à Home nem reabrir o leitor).
3. Fechar completamente o aplicativo (swipe dos apps recentes / force-stop) e reabrir.
4. Confirmar que o app abre em tema **Escuro** e que **Escuro** permanece selecionado em **Configurações**.
5. Repetir o teste com **Claro**.

### 3.6 `CA-06` — Fallback seguro para valor ausente ou inválido
1. Validado automaticamente em `AppThemeModeTest`, `SqliteThemePreferencesRepositoryTest` e `SqliteBackupValidatorTest`:
   - Chave `"theme_mode"` ausente em `app_settings` → assume `SYSTEM` sem erro.
   - Valor `""`, `"   "` ou `"tema_invalido"` em `app_settings` → assume `SYSTEM` sem crash.

### 3.7 `CA-07` — Backup e Restauração completos dentro de Configurações
1. Na tela de Configurações, tocar em **Backup e Restauração** dentro da seção **Dados e Backup**.
2. Tocar em **Exportar backup (.db)** e salvar via seletor SAF → confirmar barra de progresso e Toast de sucesso com resumo.
3. Alterar a biblioteca local (ex.: remover um recente ou pasta favorita).
4. Tocar em **Backup e Restauração → Importar backup (.db)** e selecionar o arquivo exportado.
5. Confirmar exibição de `RestorePreviewDialog` com resumo validado (incluindo tema, PDFs, velocidades, recentes, pastas e anotações) e seleção de modo **Mesclar** / **Substituir**.
6. Testar cancelamento do seletor SAF e importação de arquivo inválido (ex.: `.txt`/vazio) confirmando mensagem clara sem crash.
7. Confirmar restauração e voltar à Tela Inicial → confirmar que documentos recentes e pastas favoritas restaurados já aparecem imediatamente.

### 3.8 `CA-08` — Tema incluído no Backup em modo Substituir
1. Definir o tema como **Escuro** e exportar um backup `.db` via Configurações.
2. Alterar o tema local para **Claro**.
3. Importar o backup `.db` via Configurações, verificar `"Tema do aplicativo: Escuro"` na prévia, escolher **Substituir tudo** e confirmar.
4. Confirmar que o tema volta imediatamente para **Escuro** na tela de Configurações e em todo o app.

### 3.9 `CA-09` — Tema no Backup em modo Mesclar
1. **Caso 1 (local no padrão)**: definir tema local como **Seguir o sistema**, importar o backup `.db` com tema **Escuro** escolhendo **Mesclar** e confirmar → confirmar mudança imediata para **Escuro**.
2. **Caso 2 (local personalizado)**: definir tema local como **Claro**, importar o mesmo backup `.db` com tema **Escuro** escolhendo **Mesclar** e confirmar → confirmar preservação do tema local **Claro**.

### 3.10 `CA-10` — Compatibilidade com backup `.db` de versão anterior
1. Importar um arquivo `.db` válido gerado antes desta funcionalidade (sem a chave `theme_mode` em `app_settings`) via Configurações.
2. Confirmar validação bem-sucedida exibindo `"Tema do aplicativo: Seguir o sistema"` na prévia.
3. Testar restauração em modo **Substituir** (aplica **Seguir o sistema**) e em modo **Mesclar** com tema local **Escuro** (preserva **Escuro**), ambos sem erro.

### 3.11 `CA-11` — Responsividade, testes e build
1. Abrir **Configurações** em celular (`Compact`) retrato e paisagem e em tablet (`Medium`/`Expanded`) retrato e paisagem, nos temas Claro e Catppuccin Mocha Escuro.
2. Confirmar ausência de textos cortados, sobreposições ou controles inacessíveis, verificando rolagem vertical fluida e fidelidade Neo-Brutalism (bordas, sombras deslocadas, contraste).
3. Executar os comandos da Seção 2.1 e 2.3 confirmando 0 falhas de teste e `BUILD SUCCESSFUL`.
