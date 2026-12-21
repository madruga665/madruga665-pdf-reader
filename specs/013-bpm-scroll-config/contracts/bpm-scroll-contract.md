# Contract: Rolagem por BPM por PDF

**Feature**: `013-bpm-scroll-config` | **Date**: 2026-12-21

Contratos públicos entre as fatias. Assinaturas são normativas; corpos ficam a cargo de cada fatia.

---

## 1. Motor puro (`core/music`, sem `android.*`)

```kotlin
object ScrollableDistanceCalculator {
    fun contentHeightPx(geometry: ScrollGeometry): Double
    fun scrollableDistancePx(geometry: ScrollGeometry): Double
}

object MusicScrollCalculator {
    fun effectiveTotalBars(config: PdfMusicConfig, pageCount: Int): Double?
    fun durationSeconds(config: PdfMusicConfig, mode: MusicScrollMode, pageCount: Int): Double?
    fun compute(config: PdfMusicConfig, mode: MusicScrollMode, pageCount: Int, distancePx: Double): MusicScrollResult?
}

object TapTempoCalculator {
    fun tap(state: TapTempoState, nowMillis: Long): TapTempoState
}

object MusicConfigValidator {
    fun validate(draft: MusicConfigDraft): Map<MusicConfigField, MusicConfigError>
    fun toConfig(draft: MusicConfigDraft, documentId: String, existing: PdfMusicConfig?, nowMillis: Long): PdfMusicConfig?
}

object MusicConfigFormatter {
    fun formatDuration(seconds: Double): String
    fun badgeText(config: PdfMusicConfig, appliedSpeedPxPerSec: Float?): String?
}
```

### Semântica normativa

| Função | Regra | Exemplos obrigatórios em teste |
|--------|-------|-------------------------------|
| `contentHeightPx` | `Σ (w / ratio_i.coerceIn(0.2, 5.0) + spacing)`; ratio não finito → `0.75` | 3 páginas `ratio 0.75`, `w 600`, `spacing 0` → `2400.0` |
| `scrollableDistancePx` | `max(0.0, content − h)`; `!isMeasured` → `0.0` | content `2400`, `h 2400` → `0.0` |
| `effectiveTotalBars` | `TOTAL_BARS → totalBars`; `BARS_PER_PAGE → barsPerPage × pageCount` | `16 × 3 = 48.0` |
| `durationSeconds` | `BPM → total × beats / bpm × 60`; `DURATION → durationSeconds`; parâmetros ausentes ou `MANUAL` → `null` | `90 × 4 / 120 × 60 = 180.0`; `48 × 4 / 120 × 60 = 96.0` |
| `compute` | `distance <= 0` → `applied = null`, `NO_SCROLL_NEEDED`; senão `raw = distance / duration`, `applied = raw.coerceIn(1.0, 500.0)`, aviso `CLAMPED_MIN/MAX` se clampado | `4800/180 = 26.67`; `3600/96 = 37.5`; `5400/180 = 30.0`; `100/10800 → 1.0 CLAMPED_MIN`; `100000/5 → 500.0 CLAMPED_MAX`; `120 → 60 BPM ⇒ applied / 2` |
| `TapTempoCalculator.tap` | ver R-06; nunca lança | `0, 500, 1000, 1500 → 120`; `... + 5000 → reinicia, bpm = null`; 12 toques → usa os 8 últimos intervalos; `60 ms → 300` (clamp); `2900 ms → 21` |
| `validate` | só valida campos do `selectedMode`; ponto ou vírgula decimal | `bpm "10" → OUT_OF_RANGE`; `totalBars "0" → OUT_OF_RANGE`; `00:04 → OUT_OF_RANGE`; `"abc" → NOT_A_NUMBER`; vazio → `REQUIRED` |
| `toConfig` | `null` se houver erro; preserva parâmetros do outro modo vindos de `existing` e `createdAt`; `activeMode = selectedMode`; `updatedAt = now` | — |
| `formatDuration` | `mm:ss`, arredonda segundos; minutos podem passar de 59 | `180.0 → "03:00"`, `96.0 → "01:36"`, `10800.0 → "180:00"` |
| `badgeText` | `BPM → "<bpm> BPM · <px> px/s"`; `DURATION → "<mm:ss> · <px> px/s"`; `MANUAL` ou `applied == null` → `null` | `"120 BPM · 28 px/s"`, `"03:45 · 28 px/s"` |

## 2. Mesclagem de backup (`core/backup`, puro)

```kotlin
object MusicConfigMergePolicy {
    fun merge(local: List<PdfMusicConfig>, incoming: List<PdfMusicConfig>): List<PdfMusicConfig>
    fun remapAndFilter(configs: List<PdfMusicConfig>, idRemap: Map<String, String>, validDocumentIds: Set<String>): List<PdfMusicConfig>
}
```

- `merge`: chave `documentId`; único lado → mantém; ambos → maior `updatedAt`; empate → local; saída sem duplicatas.
- `remapAndFilter`: aplica `idRemap` (transitivo, como `BackupMerger.resolveDocumentId`), descarta IDs fora de `validDocumentIds`; em colisão após remapeamento, mantém maior `updatedAt`.
- `BackupMerger.merge(local, incoming, mode)`:
  - `REPLACE` → `musicConfigs = remapAndFilter(incoming.musicConfigs, idRemap, validDocIds)`.
  - `MERGE` → `merge(remapAndFilter(local...), remapAndFilter(incoming...))`.

## 3. Persistência (`core/music/MusicConfigRepository` + `core/storage/SqliteMusicConfigRepository`)

```kotlin
interface MusicConfigRepository {
    suspend fun get(documentId: String): PdfMusicConfig?
    suspend fun upsert(config: PdfMusicConfig)
    suspend fun setActiveMode(documentId: String, mode: MusicScrollMode, nowMillis: Long)
    suspend fun delete(documentId: String)
    suspend fun getAllSnapshot(): List<PdfMusicConfig>
}
```

- Todas as operações via `SqliteAppDatabase.withConnection` (driver em `Dispatchers.IO`).
- `upsert` = `INSERT OR REPLACE INTO pdf_music_configs`: `ON CONFLICT ... DO UPDATE` exige SQLite `>= 3.24`, ausente em parte dos aparelhos do `minSdk 26`. O `REPLACE` (delete + insert da linha) é seguro porque `pdf_music_configs` não tem tabelas filhas, então nada é apagado em cascata; falha de FK (documento inexistente) continua sendo lançada como exceção — o VM só chama com `activeDocumentId` válido.
- `setActiveMode` sem linha → no-op; mudar para `BPM`/`DURATION` sem parâmetros do modo → no-op (invariante de §3 do data-model).
- Leitura descarta linhas inválidas (`PdfMusicConfig.sanitizeOrNull`).
- `PdfDocumentStore` ganha `suspend fun getAllMusicConfigsSnapshot(): List<PdfMusicConfig> = emptyList()` e o parâmetro `musicConfigs: List<PdfMusicConfig> = emptyList()` em `replaceDatabaseSnapshot` (default preserva chamadores existentes).
- `PdfReaderAppStorage` expõe `val musicConfigRepository: MusicConfigRepository`.

## 4. Backup SQLite

- `SqliteBackupValidator`: `user_version !in 1..3` → `UNSUPPORTED_SCHEMA_VERSION`; `v >= 3` exige a tabela e `REQUIRED_PDF_MUSIC_CONFIGS_COLUMNS`; lê linhas com `sanitizeOrNull`; `v < 3` → `musicConfigs = emptyList()`.
- `SqliteBackupRepository.captureLocalPayload` inclui `documentStore.getAllMusicConfigsSnapshot()`; `restoreBackup` repassa `merged.musicConfigs` para `replaceDatabaseSnapshot`.
- Exportação: arquivo `.db` copiado inteiro (`exportToStagingFile`) já contém a tabela.

## 5. Motor de auto-scroll

```kotlin
interface AutoScrollEngine {
    fun setComputedVelocity(pixelsPerSec: Float)
}
```

- Clamp `[ScrollConfiguration.MIN_COMPUTED_VELOCITY_PX_PER_SEC (1.0), MAX_VELOCITY_PX_PER_SEC (500.0)]`, `activePreset = CUSTOM`, não altera `isScrolling`.
- `ScrollConfiguration.init` aceita `[1.0, 500.0]`; `stepVelocity`, `setVelocity`, `setPreset` mantêm `[10, 500]`.

## 6. MVI do leitor

```kotlin
sealed interface ReaderIntent {
    data object OpenMusicConfig : ReaderIntent
    data object DismissMusicConfig : ReaderIntent
    data class UpdateMusicConfigDraft(val draft: MusicConfigDraft) : ReaderIntent
    data object TapTempo : ReaderIntent
    data object SaveMusicConfig : ReaderIntent
    data class ReactivateMusicMode(val mode: MusicScrollMode) : ReaderIntent
    data object ClearMusicConfig : ReaderIntent
    data class ViewportGeometryChanged(val widthPx: Float, val heightPx: Float, val pageSpacingPx: Float) : ReaderIntent
}

sealed interface ReaderSideEffect {
    data object MusicConfigSaved : ReaderSideEffect
    data object MusicConfigCleared : ReaderSideEffect
}
```

Comportamento normativo do `ReaderViewModel`:

| Evento | Efeito |
|--------|--------|
| Abrir documento | carrega `musicConfigRepository.get(id)`; se modo musical e geometria medida → aplica `setComputedVelocity`; senão fluxo atual |
| `ViewportGeometryChanged` / `SetZoomScale` / `pageCount` mudou | atualiza `geometry`; se `activeMode != MANUAL` → `compute` → `setComputedVelocity(applied)` quando não nulo; atualiza `appliedResult` |
| `OpenMusicConfig` | `isSheetOpen = true`; `draft` preenchido a partir de `savedConfig` (ou padrão `4/4`, `TOTAL_BARS`); recalcula `preview` |
| `UpdateMusicConfigDraft` | valida, recalcula `preview` (sem aplicar ao motor) |
| `TapTempo` | `tap(state, clock())`; se `bpm != null` → `draft.bpmText = bpm` + prévia |
| `SaveMusicConfig` | erros → bloqueia; senão `upsert` (IO), `savedConfig`, aplica velocidade, fecha, `MusicConfigSaved` |
| `ReactivateMusicMode(mode)` | `setActiveMode(mode)` e aplica velocidade |
| `ClearMusicConfig` | `delete`, `savedConfig = null`, velocidade volta a `documentSavedSpeed ?: global`, `MusicConfigCleared` |
| `SetSpeed` / `SelectPreset` / `ResetDocumentSpeedToDefault` com modo musical | ação manual atual + `setActiveMode(MANUAL)` preservando parâmetros |
| `DismissMusicConfig` | fecha sem persistir; página/posição intactas |

## 7. UI (`ui/components`, `ui/reader`)

```kotlin
@Composable fun PdfMusicConfigSheet(
    state: ReaderMusicConfigState,
    fileName: String,
    pageCount: Int,
    metrics: PdfMusicConfigLayoutMetrics,
    onIntent: (ReaderIntent) -> Unit
)

@Composable fun MusicModeBadge(text: String, modifier: Modifier = Modifier)

object PdfMusicConfigLayoutSpec {
    fun metricsFor(windowWidthSizeClass: WindowWidthSizeClass): PdfMusicConfigLayoutMetrics
}
```

- Tags de teste: `pdf_music_config_button`, `pdf_music_config_sheet`, `music_mode_bpm`, `music_mode_duration`, `music_bpm_field`, `music_tap_tempo`, `music_preview_speed`, `music_warning`, `music_save`, `music_clear`, `music_reactivate`, `music_mode_badge`.
