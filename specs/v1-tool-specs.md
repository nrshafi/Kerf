# Kerf v1 detailed engineering specifications

This document defines the exact behavior, data models, algorithms, edge cases, and acceptance tests for the Hub, Settings, and all 4 v1 tools so implementation can run autonomously without ambiguity.

## 0. Expressive Hub, Navigation 3, and Settings

### Routes (`core/plugin/KerfRoute.kt`)

```kotlin
@Serializable sealed interface KerfRoute : NavKey

@Serializable data object HubRoute : KerfRoute
@Serializable data object SettingsRoute : KerfRoute
@Serializable data object TreemapRoute : KerfRoute
@Serializable data class SorterRoute(val autoPreview: Boolean = false) : KerfRoute
@Serializable data class MediaRoute(val sharedUris: List<String> = emptyList()) : KerfRoute
@Serializable data object CacheCleanerRoute : KerfRoute
```

### Hub behavior (`shell/hub/`)

- Displays a `LargeTopAppBar` ("Kerf") with an "Edit" toggle icon button and a "Settings" icon button.
- Compact storage summary card at the top computed via `StatFs(Environment.getExternalStorageDirectory().path)` on `Dispatchers.IO`, showing `Used / Total GB`, `Free GB`, and a linear progress bar. Tapping it opens `TreemapRoute`.
- Normal mode renders `LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 164.dp))` for all non-hidden tools in the user's saved `toolOrderIds` order. Each expressive card (`20.dp` corner radius) displays an icon inside a tonal container, tool title, 1-line summary, and a small badge if it is pinned as start tool or requires Shizuku.
- Edit mode switches to a clean vertical list showing ALL registered tools (including hidden ones). Each row provides:
  - Move Up / Move Down icon buttons (minimum `48.dp` targets) updating `toolOrderIds`.
  - Visibility `Switch` updating `hiddenToolIds` (prevent hiding all 4 tools at once; keep at least 1 visible).
  - Pin-as-start-tool toggle icon updating `pinnedStartToolId` (tapping an already-pinned tool unpins it so Kerf starts on Hub).
- Start-tool pinning behavior. On cold launch with no Share/Shortcut/Tile intent extras, if `pinnedStartToolId` matches a valid non-hidden tool, initialize the Navigation 3 back stack as `[HubRoute, pinnedTool.route]` so pressing Back naturally returns to the Hub.

### Settings screen (`shell/settings/`)

- Appearance section. Theme mode segmented selector (`System`, `Light`, `Dark`), Dynamic Color switch (shown on API 31+, disabled note on API 29 to 30), OLED Pure Black switch (enabled whenever Dark or System mode can render dark).
- Permissions and Access section. Live read-only indicators with quick-action buttons for All Files Access (`Environment.isExternalStorageManager()`), Media Read permission, and Shizuku status (`Not installed` / `Not running` / `Permission needed` / `Ready`).
- Diagnostics section. Local crash log viewer (reads last 5 crash files from `filesDir/crash_logs/`) with "Copy log" and "Clear logs" actions. Install an `UncaughtExceptionHandler` in `KerfApplication` that writes timestamp + stack trace to `filesDir/crash_logs/crash_<epoch>.txt` before delegating to the default handler.
- About section. App version (`BuildConfig.VERSION_NAME`), package ID (`io.github.nrshafi.kerf`), Apache-2.0 license summary, and benchmark acknowledgements note.

---

## 1. Tool 1: Storage space treemap (`tools/treemap/`)

### Data model

```kotlin
data class StorageNode(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val fileCount: Int,
    val lastModifiedMillis: Long,
    val extension: String,
    val children: List<StorageNode> = emptyList()
)

data class TreemapRect(
    val node: StorageNode,
    val left: Float,   // normalized 0f..1f
    val top: Float,    // normalized 0f..1f
    val right: Float,  // normalized 0f..1f
    val bottom: Float  // normalized 0f..1f
)
```

### Scanner algorithm (`StorageScanner.kt`)

- Default root is `/storage/emulated/0` (`Environment.getExternalStorageDirectory()`).
- Use `Files.walkFileTree(rootPath, emptySet(), Int.MAX_VALUE, visitor)` on `Dispatchers.IO`. Passing `emptySet()` ensures symlinks are NEVER followed (`FileVisitOption.FOLLOW_LINKS` omitted).
- Inside `preVisitDirectory` and `visitFile`, skip symbolic links (`attrs.isSymbolicLink`) and skip inaccessible restricted paths (`/Android/data`, `/Android/obb` if `AccessDeniedException` occurs) cleanly inside `visitFileFailed` by returning `FileVisitResult.CONTINUE` and incrementing `skippedCount`.
- Check `coroutineContext.ensureActive()` every 250 visited entries so user cancellation is instant.
- Emit throttled scan progress updates (every 150 ms) with `scannedFiles`, `scannedBytes`, and `currentDirName`.
- Aggregate directory `sizeBytes` and `fileCount` bottom-up; sort every directory's `children` descending by `sizeBytes`.

### Squarified treemap layout (`SquarifiedTreemapLayout.kt`)

- Implement Bruls-Huizing-van Wijk squarified treemap layout in pure Kotlin (zero Android dependencies, 100% JVM unit-testable).
- Take sorted non-zero `children` (cap visual tiles at top 24 items, grouping remaining tail items into a synthetic `"Other (N items)"` tile if `children.size > 24`, while the scrollable list below still displays all children).
- Normalize item areas to the target rectangle (`width * height`) and greedily lay out rows along the shorter remaining side while worst aspect ratio `max(w/h, h/w)` improves.
- Output `List<TreemapRect>` in normalized `0f..1f` coordinates so Compose `Canvas` scales smoothly to any viewport width/height without recomputing layout on simple redraws.

### Interaction and safety

- Interactive Canvas (`height = 280.dp` to `320.dp` on portrait, rounded container):
  - Draw each `TreemapRect` inset by `2.dp` with `6.dp` corner radius, colored by category (directory, video, image, audio, archive/APK, document/other).
  - Draw `name` + formatted byte size only when tile width >= `64.dp` and height >= `34.dp` to avoid clipped text.
  - Detect taps via `pointerInput(rects) { detectTapGestures { offset -> ... } }`. Tapping a directory tile pushes it onto the drill-down stack; tapping a file tile opens a File Detail modal bottom sheet. Tapping the synthetic `"Other"` tile scrolls/focuses the item list below.
- Breadcrumb row above Canvas (`Internal` > `Download` > `...`) allows jumping back to any ancestor directory.
- Synchronized item list below Canvas shows all children of the current directory with icon, name, file count (for dirs) or extension, human-readable size (decimal `MB`/`GB` matching Android Settings), and overflow actions.
- File Detail bottom sheet shows full path (monospace), exact byte count, modified date, "Open" button (via `FileProvider` + `ACTION_VIEW` with MIME lookup and `FLAG_GRANT_READ_URI_PERMISSION`, catching `ActivityNotFoundException`), and "Delete" button.
- Delete confirmation dialog requires an explicit second tap ("Delete permanently") showing exact filename and size. Never delete directories recursively without explicitly showing child count and total size in a red warning dialog. After deletion, prune the node in memory and recalculate parent sizes immediately without forcing a full rescan.

---

## 2. Tool 2: Downloads and Screenshots auto-sorter (`tools/sorter/`)

### Target folders and default rules

Default watched source roots (toggled individually by the user, both enabled by default):
1. `Downloads` (`/storage/emulated/0/Download`, non-recursive by default: only sorts top-level files directly inside `Download`, never touching existing user subfolders).
2. `Screenshots` (`/storage/emulated/0/Pictures/Screenshots`, non-recursive: sorts top-level screenshot image files into `YYYY-MM` subfolders such as `Pictures/Screenshots/2026-12/`).

Default rule table for `Downloads` (all toggleable and editable in-app, stored in `filesDir/sorter_rules.json`):

| Rule ID | Name | Match criteria (case-insensitive) | Destination subfolder inside `Download` |
| --- | --- | --- | --- |
| `dl_docs` | Documents | `pdf`, `doc`, `docx`, `xls`, `xlsx`, `ppt`, `pptx`, `txt`, `md`, `csv`, `epub`, `odt` | `Documents/` |
| `dl_images` | Images | `jpg`, `jpeg`, `png`, `webp`, `gif`, `heic`, `svg`, `bmp` | `Images/` |
| `dl_video` | Videos | `mp4`, `mkv`, `webm`, `mov`, `avi`, `3gp` | `Videos/` |
| `dl_audio` | Audio | `mp3`, `m4a`, `aac`, `ogg`, `opus`, `wav`, `flac` | `Audio/` |
| `dl_archives` | Archives | `zip`, `7z`, `rar`, `tar`, `gz`, `bz2`, `xz` | `Archives/` |
| `dl_apks` | Installers | `apk`, `apks`, `xapk`, `apkm` | `Installers/` |

Optional rule setting `groupByYearMonth: Boolean` (default `false` for Downloads, `true` for Screenshots) appends `YYYY-MM/` using the file's `lastModified` timestamp.
Skip rules (always enforced) skip hidden dotfiles (`.nomedia`, `.tmp`), partial browser downloads (`.crdownload`, `.part`, `.download`), directories, and symlinks.

### Dry-run planner and collision safety (`SortPlanner.kt`)

- `plan(sources, rules)` scans only top-level regular files in enabled source folders and produces a `SortPlan(items: List<PlannedMove>, skippedCount: Int)`.
- If the destination file already exists, resolve collision deterministically before moving: `report.pdf` -> `report (1).pdf` -> `report (2).pdf`. Also track planned destinations in a `MutableSet<String>` during planning so two files in the same batch never collide.
- Present the `SortPlan` inside a modal Dry-Run Preview sheet listing total files to move, grouped counts per destination folder, and expandable exact `source -> destination` rows with individual checkboxes to exclude any file before tapping "Apply sort".

### Execution and atomic Undo journal (`SortExecutor.kt` + `UndoJournalStore.kt`)

- Every applied run creates a `SortBatchRecord(batchId: String, timestampMillis: Long, moves: List<CompletedMove>)` where `CompletedMove(originalPath: String, newPath: String, sizeBytes: Long)`.
- Execute each move via `Files.move(src, dst)` on `Dispatchers.IO`; if cross-volume `AtomicMoveNotSupportedException` occurs, fall back to copy + verify size + delete source.
- Record each succeeded move immediately; persist the updated `UndoJournal` atomically to `filesDir/sorter_undo_journal.json` (retain the latest 25 batches).
- Call `MediaScannerConnection.scanFile(...)` on moved source and destination paths so Gallery and Files reflect the moves immediately.
- Undo flow reverses `moves` in reverse order. For each item:
  - Verify `newPath` still exists; if missing, record as `skippedMissing` without failing the rest of the batch.
  - Ensure `originalPath` parent exists; if `originalPath` is now occupied by a new unrelated file, restore to a non-clobbering suffix `name (restored).ext` and report it clearly.
  - Remove now-empty auto-created destination subfolders only if empty.
  - Mark the batch as `reverted = true` (or remove it from active undo list) and show exact restored/skipped summary.

### Quick Settings Tile (`QuickSortTileService.kt`)

- Declare `QuickSortTileService` extending `android.service.quicksettings.TileService` in `AndroidManifest.xml` with `android.permission.BIND_QUICK_SETTINGS_TILE`, label `"Sort Downloads"`, and crisp vector icon.
- On `onClick()`, launch `MainActivity` via `startActivityAndCollapse(PendingIntent)` (using the API 34+ `PendingIntent` overload with `FLAG_IMMUTABLE`, and `startActivityAndCollapse(Intent)` fallback on API 29 to 33) passing extra `EXTRA_START_TOOL = "sorter"` and `EXTRA_AUTO_PREVIEW = true`.
- When `SorterRoute(autoPreview = true)` opens, immediately run the dry-run scan and open the Dry-Run Preview sheet so the user confirms with one tap. This avoids silent background moves and persistent background services.

---

## 3. Tool 3: Offline media converter and EXIF stripper (`tools/media/`)

### Supported modes and formats

1. **Images (via `ImageDecoder` + `ExifInterface 1.4.2`)**
   - Strip EXIF only (lossless where supported, or re-encode). Wipe GPS (`TAG_GPS_*`), camera make/model/software/lens, artist/copyright, serial numbers, thumbnails, and capture timestamps (`TAG_DATETIME*`, `TAG_OFFSET_TIME*`) while explicitly preserving `TAG_ORIENTATION` so photos never rotate sideways. For PNG/WebP or when format conversion is requested, decode via `ImageDecoder` (which auto-applies EXIF orientation) and re-encode via `Bitmap.compress`, writing clean pixel data with zero EXIF metadata.
   - Convert and compress. Target format `JPEG`, `WebP (Lossy)`, `WebP (Lossless)` (API 30+ `Bitmap.CompressFormat.WEBP_LOSSY`/`WEBP_LOSSLESS`; API 29 fallback `WEBP`), or `PNG`. Quality slider `10..100` (default `85`). Optional max-edge resize (`Original`, `2048 px`, `1440 px`, `1080 px`).
   - Show an inline EXIF Privacy Preview before running that counts detected sensitive tags (such as GPS coordinates, device model, and capture timestamp).

2. **Video and Audio (via `Media3 Transformer 1.11.2`)**
   - Target presets:
     - `MP4 (H.264 + AAC)` for maximum compatibility (`MimeTypes.VIDEO_H264`, `MimeTypes.AUDIO_AAC`, default MP4 muxer).
     - `MP4 (HEVC + AAC)` for smaller file sizes (`MimeTypes.VIDEO_H265`, `MimeTypes.AUDIO_AAC`).
     - `WebM (VP9 + Opus)` for open web output (`MimeTypes.VIDEO_VP9`, `MimeTypes.AUDIO_OPUS`, using Media3 muxer/WebM support; if the device lacks a VP9 encoder or WebM muxer rejects the track, surface `"Device encoder does not support WebM VP9; try MP4 H.264"` cleanly).
     - `Audio only: AAC (.m4a)` strips video (`EditedMediaItem.Builder(mediaItem).setRemoveVideo(true)`) and outputs AAC.
     - `Audio only: Opus (.ogg / .webm)` strips video and outputs Opus (`MimeTypes.AUDIO_OPUS`).
   - Optional video resolution cap (`Original`, `1080p`, `720p`) via `Presentation.createForHeight(...)` in `media3-effect`.
   - Progress reporting polls `transformer.getProgress(progressHolder)` every 250 ms on the main Looper while running, updating `StateFlow` with percent progress and active file index (`2 of 5`), plus a working Cancel button that calls `transformer.cancel()` and deletes the partial temp file.

### Output path and overwrite policy

- Default mode is non-destructive copy (`overwriteOriginal = false`):
  - Images -> `/storage/emulated/0/Pictures/Kerf/`
  - Videos -> `/storage/emulated/0/Movies/Kerf/`
  - Audio -> `/storage/emulated/0/Music/Kerf/`
  - Filename pattern is `<stem>_kerf.<ext>` (with `(1)`, `(2)` collision suffix if needed).
- Explicit Overwrite original toggle (off by default, resets to off on every new Share Sheet launch for safety):
  - Requires either All Files Access or write access to the original file path. If input is a read-only `content://` URI from another app whose filesystem path cannot be safely resolved, disable the overwrite toggle with `"Read-only shared URI; saving copy to Kerf folder"`.
  - Always write to a temp file in `cacheDir` first, verify non-zero output bytes, then atomically replace the original only after full success.
- After every batch, display a summary card showing total input size, total output size, exact bytes saved (and percentage), and a "Share outputs" / "Open folder" action.

### Android Share Sheet integration

- Register `<intent-filter>` on `MainActivity` (or a thin transparent `ShareReceiverActivity` forwarding into `MainActivity` with `FLAG_ACTIVITY_SINGLE_TOP` / `NEW_TASK`) for:
  - `ACTION_SEND` with `image/*`, `video/*`, `audio/*`
  - `ACTION_SEND_MULTIPLE` with `image/*`, `video/*`, `audio/*`
- Persist read URI permission cleanly for the session (`Intent.FLAG_GRANT_READ_URI_PERMISSION`), extract `Uri` list safely (using `IntentCompat.getParcelableExtra` / `getParcelableArrayListExtra`), and navigate directly to `MediaRoute(sharedUris)`.

---

## 4. Tool 4: Optional Shizuku app cache cleaner (`tools/cache/` + `core/shizuku/`)

### Shizuku integration contract

- Dependencies are `dev.rikka.shizuku:api:13.1.5` and `dev.rikka.shizuku:provider:13.1.5`.
- `app/build.gradle.kts` enables `buildFeatures { aidl = true; buildConfig = true }`.
- `AndroidManifest.xml` ensures `rikka.shizuku.ShizukuProvider` is properly configured (verify merged manifest or declare `tools:replace` only if needed so duplicate provider merges never fail).
- `ShizukuBridge` exposes `StateFlow<ShizukuState>`:
  - `NotInstalled` (neither `moe.shizuku.privileged.api` installed nor binder available)
  - `NotRunning` (installed, `!Shizuku.pingBinder()`)
  - `PermissionRequired` (binder alive, `Shizuku.checkSelfPermission() != PERMISSION_GRANTED`)
  - `Ready(uid: Int, version: Int)`
- Guard all `Shizuku.*` calls in try/catch because Shizuku 13 throws `RuntimeException` when the binder disconnects unexpectedly.

### AIDL `UserService` contract (`app/src/main/aidl/io/github/nrshafi/kerf/core/shizuku/ICacheCleanerService.aidl`)

```aidl
package io.github.nrshafi.kerf.core.shizuku;

interface ICacheCleanerService {
    void destroy() = 16777114;
    long trimSystemCaches(long targetFreeBytes) = 1;
    String scanPublicAppCachesJson() = 2;
    long deletePublicAppCaches(in String[] packageNames) = 3;
}
```

### `CacheCleanerUserService` implementation rules

- Must define both default `constructor()` and `constructor(context: Context) : this()` (Shizuku 13+ invokes the `Context` constructor first).
- `destroy()` calls `kotlin.system.exitProcess(0)`.
- `trimSystemCaches(targetFreeBytes: Long)`:
  - Measures available internal storage bytes (`StatFs("/data").availableBytes`) before and after running `pm trim-caches <targetFreeBytes> internal` (using `ProcessBuilder("pm", "trim-caches", "$targetFreeBytes", "internal")` with fallback `pm trim-caches 999999999999` if the Android build rejects the volume argument) inside the shell-privileged `UserService` process.
  - Returns `(afterBytes - beforeBytes).coerceAtLeast(0L)` so the UI can show real reclaimed space (or `"System caches trimmed"` if delta is 0).
- `scanPublicAppCachesJson()`:
  - Walks `/storage/emulated/0/Android/data` inside the `UserService` process (which has shell access to `Android/data` on Android 14 to 16).
  - For every package folder `<pkg>`, checks `<pkg>/cache` (never following symlinks). Computes total `sizeBytes` and `fileCount` for caches > 0 bytes.
  - Returns a compact JSON array of `{"packageName":"...","cacheBytes":12345,"fileCount":12}` (avoiding complex custom Parcelables across AIDL).
- `deletePublicAppCaches(packageNames: Array<String>)`:
  - Strictly validates every `packageName` against `^[a-zA-Z0-9._]+$` (rejecting `..`, `/`, or whitespace so path traversal is impossible).
  - Deletes ONLY contents inside `/storage/emulated/0/Android/data/<pkg>/cache`, leaving the `<pkg>/cache` directory itself intact and never touching `files/` or sibling directories.
  - Skips symlinks and returns total bytes reclaimed.

### UI flow (`CacheCleanerScreen.kt`)

- When `ShizukuState` is not `Ready`, display a calm M3 Expressive status card explaining what Shizuku is, how to start it via Android Wireless Debugging, and a button to open Shizuku or request permission (when running). Zero crashes, zero Accessibility prompts.
- When `Ready`:
  1. Top hero card for System-wide cache trim with a single `"Trim all app caches"` button, progress state, and reclaimed-space badge.
  2. Below it, Public app caches (`Android/data`) with a `"Scan"` button, sorted largest-first list displaying app name + icon (resolved via `PackageManager` when available, falling back to package ID), cache size, file count, Select All / Clear Selection chips, and a bottom action bar `"Clean selected (X MB)"` with confirmation dialog.
