# Quickstart & Validation Guide: Desenhar e Anotar no PDF com Caneta (S Pen e Outras)

**Feature**: `011-pdf-stylus-annotations`  
**Date**: 2026-12-10

---

## 1. Pré-requisitos de Ambiente

- **JDK 21 (validado no host)**: `/home/madruga665/.jdks/jbrsdk_jcef-21.0.11`
- **Alvo do build**: Kotlin `2.4.0`, JVM target `17`, `minSdk 26`, `compileSdk 35`, `targetSdk 35`
- **Sem dependências externas de rede**: 100% offline (`RNF-04`).

---

## 2. Comandos de Validação Automatizada (JVM + Build)

### 2.1 Suíte Completa de Testes Unitários JVM (`CA-15`, `RNF-07`)

```bash
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest --stacktrace
```

**Resultado esperado**: 100% dos testes passando (incluindo baseline de 128 testes + novas suítes de anotações, pressão, hit-testing, stylus/palma, Undo/Redo, migração SQLite v1→v2, persistência/relink, backup `.db` Substituir/Mesclar, política de exportação PDF e `ReaderViewModel`).

### 2.2 Suítes Focadas por Frente (para validação rápida de cada Wave)

```bash
# Wave 1 & 2A — Motor puro de anotações (modelos, codec, normalização, pressão, geometria, hit-testing, Undo/Redo, stylus/palma)
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest \
  --tests "com.madruga665.pdfreader.core.annotations.*" --stacktrace

# Wave 2B — SQLite v2, migração, persistência de anotações, relink e backup .db
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest \
  --tests "com.madruga665.pdfreader.core.database.*" \
  --tests "com.madruga665.pdfreader.core.storage.*" \
  --tests "com.madruga665.pdfreader.core.backup.*" --stacktrace

# Wave 3 — MVI ReaderViewModel + política de toolbar UI
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew testDebugUnitTest \
  --tests "com.madruga665.pdfreader.ui.reader.*" \
  --tests "com.madruga665.pdfreader.ui.components.*" --stacktrace
```

### 2.3 Compilação do APK de Depuração (`CA-15`)

```bash
JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11 ./gradlew assembleDebug --stacktrace
```

**Resultado esperado**: `BUILD SUCCESSFUL` com APK gerado em `app/build/outputs/apk/debug/app-debug.apk`.

---

## 3. Roteiro de Validação Manual em Aparelho / Tablet (S Pen + Celular)

1. **Desenho imediato & rejeição de palma (`CA-01`, `CA-02`)**:
   - Abrir um PDF multipágina com a barra de ferramentas recolhida.
   - Encostar a S Pen diretamente na página 1 e escrever apoiando a palma: traço opaco surge imediatamente, confinado à página, sem rabiscos da palma e sem saltos de rolagem.
   - Rolar verticalmente e dar pinça de zoom (`0.5x..4.0x`) com o dedo: nenhum traço é criado.
2. **Barra Neo-Brutalism & Modo "Desenhar com dedo" (`CA-03`, `RNF-05`)**:
   - Testar no tema Claro e no tema Escuro (Catppuccin Mocha), em celular (compacto) e tablet (expandido).
   - Abrir a barra pelo botão de desenho na `TopAppBar`: confirmar ausência de sobreposição com os controles de auto-scroll.
   - Ativar **"Desenhar com dedo"**: verificar badge indicador, desenhar com 1 dedo, rolar/dar zoom com 2 dedos, fechar e reabrir o leitor confirmando retorno ao estado desativado.
3. **Pausa automática do auto-scroll (`CA-04`)**:
   - Iniciar rolagem automática e encostar a caneta (ou 1 dedo no modo dedo): auto-scroll pausa imediatamente e permanece pausado após finalizar o gesto.
4. **Caneta com pressão, Marca-texto, Borracha, S Pen botão lateral e Hover (`CA-05`, `CA-06`, `RF-18`)**:
   - Alternar cores/espessuras na Caneta (variar pressão) e no Marca-texto sobre texto do PDF (confirmar legibilidade por baixo).
   - Aproximar a ponta da S Pen sem tocar: observar cursor discreto de hover (mudando ao segurar o botão lateral).
   - Segurar o botão lateral da S Pen (ou usar ponta borracha) e tocar um elemento: elemento completo é apagado e ferramenta anterior retorna ao soltar.
5. **Formas, Caixa de Texto, Undo/Redo e Limpar página (`CA-07`, `CA-08`, `CA-09`)**:
   - Desenhar Linha reta, Seta, Retângulo e Elipse com prévia ao vivo.
   - Criar nota de texto, tentar confirmar nota vazia (rejeitada), editar texto/cor/tamanho, arrastar para nova posição e excluir.
   - Acionar Desfazer/Refazer sequencialmente e testar "Limpar página" com diálogo de confirmação (outras páginas intactas + reversão via Desfazer).
6. **Persistência SQLite, Zoom/Rotação, "Restaurar PDF" e Backup `.db` (`CA-10`, `CA-11`, `CA-12`)**:
   - Aplicar zoom `0.5x..4.0x`, rotacionar tela, fechar o app à força e reabrir o PDF: anotações alinhadas sem deslocamento.
   - Mover/renomear o PDF fora do app e usar **"Restaurar PDF"**: anotações preservadas.
   - Exportar backup `.db`, verificar contagem `"Anotações salvas"` na prévia de restauração e testar modos **Mesclar** e **Substituir**.
7. **Exportação de Cópia `.pdf` Anotada (`CA-13`, `CA-14`)**:
   - Em PDF sem anotações, acionar "Exportar PDF anotado": aviso claro exibido sem abrir seletor SAF.
   - Em PDF anotado, acionar "Exportar PDF anotado", escolher destino via SAF, confirmar que o `.pdf` original permanece intacto e abrir a cópia exportada no app e em leitor externo validando todas as páginas, cores e transparência do Marca-texto.
   - Testar cancelamento do seletor SAF confirmando ausência de erro/crash.
