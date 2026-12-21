# Data Model: Configuração de Rolagem por BPM por PDF

**Feature**: `013-bpm-scroll-config` | **Date**: 2026-12-21

Pacote dos modelos puros: `com.madruga665.pdfreader.core.music` (sem `android.*`).

---

## 1. Enums

```kotlin
enum class MusicScrollMode { MANUAL, BPM, DURATION }
enum class MeasureInputMode { TOTAL_BARS, BARS_PER_PAGE }
enum class MusicScrollWarning { NONE, NO_SCROLL_NEEDED, CLAMPED_MIN, CLAMPED_MAX }

enum class TimeSignaturePreset(val label: String, val beatsPerBar: Double) {
    TWO_FOUR("2/4", 2.0), THREE_FOUR("3/4", 3.0), FOUR_FOUR("4/4", 4.0),
    FIVE_FOUR("5/4", 5.0), SIX_EIGHT("6/8", 6.0), TWELVE_EIGHT("12/8", 12.0)
}
```

`storageValue` de cada enum persistido = `name`. Leitura desconhecida → `MANUAL` / `TOTAL_BARS` (fallback seguro).

## 2. Limites (`MusicScrollLimits`)

| Constante | Valor | Regra |
|-----------|-------|-------|
| `MIN_BPM` / `MAX_BPM` | `20.0` / `300.0` | RN-03 |
| `MIN_BEATS_PER_BAR` / `MAX_BEATS_PER_BAR` | `1.0` / `16.0` | RN-03 |
| `DEFAULT_BEATS_PER_BAR` | `4.0` (`4/4`) | RN-03 |
| `MIN_TOTAL_BARS` / `MAX_TOTAL_BARS` | `1` / `9999` | RN-03 |
| `MAX_BARS_PER_PAGE` | `500.0` (mínimo exclusivo `> 0`) | RN-03 |
| `MIN_DURATION_SECONDS` / `MAX_DURATION_SECONDS` | `5` / `10800` | RN-03 |
| `MIN_SPEED_PX_PER_SEC` / `MAX_SPEED_PX_PER_SEC` | `1.0` / `500.0` | RN-03 |
| `TAP_RESET_MS` | `3000` | RN-04 |
| `TAP_MAX_INTERVALS` | `8` | RN-04 |

## 3. `PdfMusicConfig` (persistido)

```kotlin
data class PdfMusicConfig(
    val documentId: String,
    val activeMode: MusicScrollMode = MusicScrollMode.MANUAL,
    val bpm: Double? = null,
    val beatsPerBar: Double? = null,
    val timeSignatureLabel: String? = null,
    val measureInputMode: MeasureInputMode? = null,
    val totalBars: Int? = null,
    val barsPerPage: Double? = null,
    val durationSeconds: Int? = null,
    val createdAt: Long,
    val updatedAt: Long
)
```

Invariantes (`init`):
- `documentId` não vazio; `createdAt > 0`, `updatedAt > 0`.
- Campos não nulos respeitam as faixas de §2.
- `activeMode == BPM` ⇒ `bpm`, `beatsPerBar`, `measureInputMode` não nulos e o campo do `measureInputMode` (`totalBars` ou `barsPerPage`) não nulo.
- `activeMode == DURATION` ⇒ `durationSeconds` não nulo.
- `activeMode == MANUAL` não exige nada (parâmetros preservados, C-02).

`companion fun sanitizeOrNull(...)`: usado pelo validador de backup e pela leitura SQLite para descartar linhas inválidas sem exceção.

## 4. Tabela SQLite `pdf_music_configs` (schema v3)

```sql
CREATE TABLE IF NOT EXISTS pdf_music_configs (
    document_id TEXT PRIMARY KEY NOT NULL,
    active_mode TEXT NOT NULL DEFAULT 'MANUAL' CHECK (active_mode IN ('MANUAL', 'BPM', 'DURATION')),
    bpm REAL NULL CHECK (bpm IS NULL OR (bpm >= 20.0 AND bpm <= 300.0)),
    beats_per_bar REAL NULL CHECK (beats_per_bar IS NULL OR (beats_per_bar >= 1.0 AND beats_per_bar <= 16.0)),
    time_signature_label TEXT NULL,
    measure_input_mode TEXT NULL CHECK (measure_input_mode IS NULL OR measure_input_mode IN ('TOTAL_BARS', 'BARS_PER_PAGE')),
    total_bars INTEGER NULL CHECK (total_bars IS NULL OR (total_bars >= 1 AND total_bars <= 9999)),
    bars_per_page REAL NULL CHECK (bars_per_page IS NULL OR (bars_per_page > 0.0 AND bars_per_page <= 500.0)),
    duration_seconds INTEGER NULL CHECK (duration_seconds IS NULL OR (duration_seconds >= 5 AND duration_seconds <= 10800)),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    FOREIGN KEY (document_id) REFERENCES pdf_documents(id) ON DELETE CASCADE
)
```

- `PdfReaderDatabaseSchema`: `SCHEMA_VERSION = 3`, `TABLE_PDF_MUSIC_CONFIGS`, `REQUIRED_PDF_MUSIC_CONFIGS_COLUMNS`, `V3_DDL_STATEMENTS`, `DDL_STATEMENTS = V1 + V2 + V3`, `migrateSchema` com ramo `oldVersion < 3 && targetVersion >= 3`, `requiredTablesForVersion(v)` inclui a tabela para `v >= 3`.
- Migração aditiva: nenhum dado existente é tocado (RN-08).
- Índice: a PK já indexa `document_id`; nenhum índice extra.

## 5. Geometria e resultado do cálculo (não persistidos)

```kotlin
data class ScrollGeometry(
    val viewportWidthPx: Float,
    val viewportHeightPx: Float,
    val pageSpacingPx: Float,
    val pageAspectRatios: List<Float>
) { val isMeasured: Boolean get() = viewportWidthPx > 0f && viewportHeightPx > 0f }

data class MusicScrollResult(
    val durationSeconds: Double,
    val effectiveTotalBars: Double?,
    val scrollableDistancePx: Double,
    val rawSpeedPxPerSec: Double?,
    val appliedSpeedPxPerSec: Float?,
    val warning: MusicScrollWarning
)

data class TapTempoState(val tapTimestampsMillis: List<Long> = emptyList(), val bpm: Int? = null)
```

## 6. Rascunho do formulário (`core/music`, puro) e estado de UI (`ui/reader/ReaderMusicConfigState.kt`)

O rascunho, os campos e os erros ficam em `core/music/MusicScrollModels.kt` porque o validador puro depende deles; apenas `ReaderMusicConfigState` vive em `ui/reader`.

```kotlin
enum class MusicConfigField { BPM, BEATS_PER_BAR, TOTAL_BARS, BARS_PER_PAGE, DURATION_MINUTES, DURATION_SECONDS }
enum class MusicConfigError { REQUIRED, NOT_A_NUMBER, OUT_OF_RANGE }

data class MusicConfigDraft(
    val selectedMode: MusicScrollMode = MusicScrollMode.BPM,
    val bpmText: String = "",
    val beatsPerBarText: String = "4",
    val timeSignatureLabel: String? = "4/4",
    val measureInputMode: MeasureInputMode = MeasureInputMode.TOTAL_BARS,
    val totalBarsText: String = "",
    val barsPerPageText: String = "",
    val durationMinutesText: String = "",
    val durationSecondsText: String = ""
)

data class ReaderMusicConfigState(
    val savedConfig: PdfMusicConfig? = null,
    val isSheetOpen: Boolean = false,
    val draft: MusicConfigDraft = MusicConfigDraft(),
    val fieldErrors: Map<MusicConfigField, MusicConfigError> = emptyMap(),
    val preview: MusicScrollResult? = null,
    val appliedResult: MusicScrollResult? = null,
    val tapTempo: TapTempoState = TapTempoState(),
    val geometry: ScrollGeometry? = null
) {
    val activeMode: MusicScrollMode get() = savedConfig?.activeMode ?: MusicScrollMode.MANUAL
}
```

`ReaderViewState` ganha `val musicConfig: ReaderMusicConfigState = ReaderMusicConfigState()`.

## 7. Backup

- `CURRENT_BACKUP_SCHEMA_VERSION = 3`.
- `BackupPayload.musicConfigs: List<PdfMusicConfig> = emptyList()`.
- `BackupSummary.musicConfigsCount: Int = 0`.

## 8. Transições de estado (`activeMode`)

```
(sem linha) ──Salvar BPM──▶ BPM ◀──Reativar BPM── MANUAL(com params)
(sem linha) ──Salvar Duração──▶ DURATION ◀──Reativar Duração── MANUAL(com params)
BPM|DURATION ──SetSpeed/SelectPreset/ResetDocumentSpeedToDefault/teclado──▶ MANUAL(com params)
BPM ⇄ DURATION  (Salvar no outro modo; parâmetros do modo anterior preservados)
qualquer ──Limpar configuração musical──▶ (sem linha) = MANUAL
documento excluído ──CASCADE──▶ (sem linha)
```
