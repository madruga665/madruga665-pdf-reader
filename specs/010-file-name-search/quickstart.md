# Quickstart Validation Guide: Busca por Nome de Arquivo

**Feature**: `010-file-name-search`  
**Date**: 2026-12-01

## Pré-requisitos
- JDK 17 configurado para Gradle (`./gradlew`).
- Dispositivo Android ou tablet conectado (opcional para validação manual e testes instrumentados).

## 1. Validação Automatizada na JVM (Unit Tests)

```bash
./gradlew testDebugUnitTest
```

**Resultados esperados**:
- `FileNameSearchFilterTest` valida correspondência parcial, insensibilidade a caixa e acentuação, trim de espaços, caracteres literais especiais, preservação de ordem e listas grandes (500+ itens).
- `HomeViewModelTest` valida toggles, digitação, limpeza/fechamento, independência entre buscas de recentes e pasta favoritada, reset ao fechar/trocar/desafixar pasta e reset quando recentes ficam vazios.
- Toda a suíte existente continua verde sem regressões.

## 2. Compilação do APK e Testes Instrumentados Compose

```bash
./gradlew assembleDebug compileDebugAndroidTestKotlin
```

**Resultados esperados**:
- Compilação do app de depuração e da suíte `HomeScreenTest` (incluindo os cenários de busca em recentes em Compact/Expanded e busca em `FolderContentsDialog`) concluída com código de saída `0`.

## 3. Verificação Manual no Dispositivo / Tablet

1. Instale o APK com `./gradlew installDebug` (ou `ANDROID_SERIAL=<serial> ./gradlew installDebug`).
2. **Recentes**: na tela inicial com 2+ PDFs recentes, toque na lupa ao lado de `"Jump Back In"`, digite parte do nome sem acentos/maiúsculas, confirme filtragem imediata e badge `X/Y`, teste termo sem resultado (mensagem + botão `"Limpar busca"`), limpe/feche a busca e abra um PDF filtrado.
3. **Pasta Favoritada**: toque em uma pasta favoritada com 2+ PDFs, toque na lupa no topo do diálogo, filtre por nome, teste termo sem resultado, abra um PDF filtrado, feche o diálogo e reabra a pasta confirmando que a busca iniciou limpa.
