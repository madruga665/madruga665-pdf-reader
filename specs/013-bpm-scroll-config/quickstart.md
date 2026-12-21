# Quickstart: Configuração de Rolagem por BPM por PDF

**Feature**: `013-bpm-scroll-config` | **Date**: 2026-12-21

## 1. Ambiente

```bash
export JAVA_HOME=/home/madruga665/.jdks/jbrsdk_jcef-21.0.11
./gradlew --version   # JVM: 21.0.11
```

Baseline antes da feature: `testDebugUnitTest` → 33 suítes, 342 testes, 0 falhas, 0 erros, 0 ignorados.

## 2. Validação automatizada (Quality Gate)

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew compileDebugAndroidTestKotlin
./gradlew lintDebug
```

Suítes JVM esperadas após a feature (novas ou ampliadas):

| Suíte | Cobre |
|-------|-------|
| `core/music/ScrollableDistanceCalculatorTest` | RN-02, CA-06 (distância 0) |
| `core/music/MusicScrollCalculatorTest` | RN-01, RN-02, RN-03, CA-02, CA-03, CA-05, CA-06, CA-08 |
| `core/music/TapTempoCalculatorTest` | RN-04, CA-04 |
| `core/music/MusicConfigValidatorTest` | RN-03, RF-06, CA-06 |
| `core/music/MusicConfigFormatterTest` | RF-02, RF-09 |
| `core/music/PdfMusicConfigTest` | invariantes do modelo |
| `core/engine/AutoScrollEngineTest` | `setComputedVelocity [1, 500]`, manual `[10, 500]` sem regressão |
| `core/database/PdfReaderDatabaseSchemaTest` | migração v2→v3 sem perda, cascata |
| `core/storage/SqliteMusicConfigRepositoryTest` | CRUD, `setActiveMode`, cascata, relink, CA-07, CA-10 |
| `core/backup/MusicConfigMergePolicyTest` | RN-09 |
| `core/backup/BackupMergerTest`, `SqliteBackupValidatorTest`, `SqliteBackupRepositoryTest` | CA-11, CA-12 |
| `ui/reader/PdfMusicConfigLayoutPolicyTest` | RNF-04 |
| `ui/reader/ReaderMusicConfigViewModelTest` | RF-07..RF-09, CA-07, CA-08, CA-09 |

## 3. Roteiro manual (dispositivo / emulador)

1. `./gradlew installDebug`; abrir um PDF de 4 páginas.
2. **CA-01**: tocar no ícone de nota musical na barra superior → modal mostra nome, `4` páginas, distância rolável, modo `Manual`, seletor BPM/Duração. Cancelar → mesma página.
3. **CA-02/CA-03**: modo BPM, `120`, `4/4`, `90` compassos → prévia `03:00` e px/s = distância/180. Alternar para "Compassos por página" `16` → total `16 × páginas`.
4. **CA-04**: tocar Tap Tempo 4× em ~500 ms → BPM ≈ `120`; esperar 4 s e tocar → contagem reinicia.
5. **CA-05**: modo Duração `03:00` → px/s = distância/180.
6. **CA-06**: `BPM 10` → erro no campo, Salvar desabilitado; duração `00:04` → erro; PDF de 1 página que cabe na tela → aviso "não há área para rolar".
7. **CA-07**: salvar `100 BPM`, `3/4`, `64`; matar o app; reabrir → modo BPM e badge `100 BPM · N px/s`. Abrir outro PDF → manual.
8. **CA-08**: com auto-scroll rodando, pinçar zoom e girar o aparelho → rolagem continua sem pausa nem salto; editar para `60 BPM` → px/s cai pela metade.
9. **CA-09**: tocar preset **Fast** → badge some, `180 px/s`; reabrir modal → `120 BPM` preservado; "Reativar BPM" (1 toque) volta; "Limpar configuração musical" apaga.
10. **CA-10**: mover/renomear o arquivo fora do app → **Restaurar PDF** → configuração mantida.
11. **CA-11/CA-12**: Configurações → Backup → Exportar; alterar BPM; Importar em Substituir → volta ao backup; importar um `.db` antigo (v2) → sucesso, documentos em manual.
12. **CA-13**: repetir 2–9 em tema Claro e Escuro, celular e tablet, retrato e paisagem, com teclado aberto nos campos numéricos.
