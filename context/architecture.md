# Architecture context

## Stack

| Layer | Technology and version | Role |
| --- | --- | --- |
| Language / runtime | Kotlin 2.5.0 (via AGP 9.x built-in Kotlin) on Android ART (`minSdk = 29`, `compileSdk = 37.1`, `targetSdk = 37`) | Primary application runtime |
| Build system | Android Gradle Plugin `9.5.3`, Gradle `9.9.4`, Kotlin Compose Compiler plugin, Kotlinx Serialization plugin | Single-module Gradle build with version catalog (`gradle/libs.versions.toml`) |
| UI framework | Jetpack Compose via `androidx.compose:compose-bom:2026.12.00` (Compose `1.13.1`, Material 3 `1.5.0` stable with Material 3 Expressive) | Declarative UI, Canvas treemap, expressive motion and shapes |
| Navigation | `androidx.navigation3:navigation3-runtime:1.2.2`, `androidx.navigation3:navigation3-ui:1.2.2`, `org.jetbrains.kotlinx:kotlinx-serialization-json` | Type-safe `NavKey` back stack for Hub, Settings, and tools |
| Media & metadata | `androidx.media3:media3-transformer:1.11.2`, `media3-effect:1.11.2`, `media3-common:1.11.2`, `media3-muxer:1.11.2`, `androidx.exifinterface:exifinterface:1.4.2`, Android `ImageDecoder` | Offline video/audio transcoding, trim/mute/bitrate targeting, image conversion, EXIF stripping |
| Persistence | `androidx.datastore:datastore-preferences:1.3.0` + app-private JSON files (`kotlinx.serialization`) | Hub configuration, theme preferences, global excluded folders, Auto-Sorter rules and Undo journal, Trash manifest, local crash logs |
| Privileged bridge | `dev.rikka.shizuku:api:13.1.5`, `dev.rikka.shizuku:provider:13.1.5` (AIDL `UserService`) | Optional shell-privilege cache trim, `Android/data/*/cache` cleanup, and restricted leftover scanning/cleanup |
| Testing & lint | JUnit 4, Kotlinx Coroutines Test, Android Lint | Deterministic unit tests for pure domain logic and static checks |

Version compatibility note for autonomous builds. If the remote container only has Android SDK 36 and cannot download SDK 37 via `sdkmanager`, inspect the installed SDK via `ls $ANDROID_HOME/platforms`, install `platforms;android-37` if possible, and only fall back to `compileSdk = 36` with the latest SDK-36-compatible Compose BOM if SDK 37 installation is blocked by the environment. Always record any version adjustment in `context/progress-tracker.md`.

## System boundaries

Kerf uses a single `:app` Gradle module with strict package boundaries under `io.github.nrshafi.kerf`. Tools must never import classes from another tool package.

- `app/src/main/java/io/github/nrshafi/kerf/core/plugin/` owns the `KerfTool` interface (including `keywords`), `ToolCategory`, `ToolCapability`, `ToolRegistry`, `ToolHandoff` (`ToolHandoffMapper`), `HubSearchEngine`, `VolumeKeyRegistry`, and `KerfRoute` (`NavKey` definitions).
- `app/src/main/java/io/github/nrshafi/kerf/core/designsystem/` owns `MaterialExpressiveTheme`, Dynamic Color + OLED pure-black color schemes, typography, shapes, spacing tokens, and reusable expressive UI primitives (permission banners, file-size chips, confirmation sheets, empty/error states).
- `app/src/main/java/io/github/nrshafi/kerf/core/storage/` owns shared filesystem utilities (`StoragePermissionHelper`, `ByteFormatter`, `SafeFileOps`, `FileStatProvider`, `ExclusionMatcher`, `ExclusionRegistry`, `SafTreePathResolver`, `TrashManager`, `KerfBackupManager`, `MediaScanHelper`, `CrashLogStore`), DataStore `AppPreferencesRepository` (including `recentToolIds` and `hubCompactMode`), and `FileProvider` URI helpers.
- `app/src/main/java/io/github/nrshafi/kerf/core/shizuku/` owns Shizuku lifecycle observers, permission checking, `ICacheCleanerService.aidl` bindings, `CacheCleanerUserService`, `LeftoverFolderScanner`, `ScreenshotPathValidator`, and a clean `ShizukuBridge` facade that degrades gracefully when Shizuku is missing.
- `app/src/main/java/io/github/nrshafi/kerf/shell/` owns `MainActivity`, Navigation 3 `NavDisplay` host (`dispatchHandoff` cross-tool dispatcher), Share Sheet and App Shortcut intent routing, the customizable Hub v2 screen and ViewModel, and the Settings screen, `HardwareSelfTest`, and ViewModel.
- `app/src/main/java/io/github/nrshafi/kerf/tools/treemap/` owns the Storage Space Treemap scanner, squarified layout math, ViewModel, and Compose Canvas UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/sorter/` owns the Downloads, Screenshots, and custom watched folder rule engine, dry-run planner, atomic Undo journal store, `QuickSortTileService` (`TileService`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/media/` owns the offline Image/EXIF processor, EXIF Editor & Batch Date-Time Shifter (`ExifDateMath`, `ExifEditorEngine`), streaming `LosslessMetadataScrubber` and `IsoBmffMetadataScrubber`, `VideoBitrateCalculator`, `VideoTrimValidator`, Media3 Transformer pipeline, `MediaShareHelper`, SAF SD-card write-back policy, ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/cache/` owns the Shizuku Cache & Leftover Cleaner coordinator, package-cache model, leftover review UI, ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/trash/` owns the app-managed Trash browser UI and ViewModel backed by `core/storage/TrashManager`.
- `app/src/main/java/io/github/nrshafi/kerf/tools/duplicates/` owns the 3-stage exact duplicate finder (size → partial hash → full SHA-256), `DuplicateSelectionGuard`, ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/whatsapp/` owns the WhatsApp & WhatsApp Business media cleanup scanner, filter/grouping logic, ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/swipe/` owns swipe-to-triage photo review staging deletions into Trash after summary confirmation.
- `app/src/main/java/io/github/nrshafi/kerf/tools/urlclean/` owns the offline Share Sheet URL tracking-parameter stripper and redirect unwrapper, ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/vault/` owns the streaming chunked AES-256-GCM file locker (`VaultCryptoEngine`, `VaultRepository`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/sweeper/` owns the bottom-up empty folder and zero-byte orphan sweeper (`EmptySweeperScanner`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/apks/` owns the stale/installed APK archive scanner (`ApkScanner`), base/split-APK exporter (`ApkExporter`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/renamer/` owns the regex/token batch file renamer (`BatchRenameEngine`), atomic 20-batch `RenameUndoStore`, ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/archive/` owns the Zip-Slip-safe ZIP inspector, selective extractor, and archive creator (`ZipArchiveEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/img2pdf/` owns the offline Images-to-PDF layout calculator and `PdfDocument` builder (`ImagesToPdfEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/pdfrender/` owns the native `PdfRenderer` PDF-to-PNG renderer (`PdfPageRangeParser`, `PdfRenderEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/redact/` owns the offline image privacy redactor (`RedactionMath`, `ImageRedactorEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/checksum/` owns single-pass multi-hash verification and magic-byte inspection (`MagicByteDetector`, `ChecksumEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/formatter/` owns clean-room JSON/XML/CSV formatting, validation, and CSV→JSON conversion (`StructuredFormatterEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/codec/` owns Base64, URL, Hex codecs and offline JWT decoding (`CodecAndJwtEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/ageradar/` owns the symlink-safe, hardlink-deduping large-file age radar scanner (`AgeRadarScanner`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/nomedia/` owns the `.nomedia` scanner and safety-guarded toggle engine (`NoMediaEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/folderdiff/` owns the two-folder meta/SHA-256 diff comparator (`FolderDiffEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/neardupes/` owns the 64-bit dHash perceptual photo grouper (`DHashEngine`, `NearDuplicateScanner`, `NearDuplicateSelectionGuard`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/stitch/` owns the EXIF-aware vertical/horizontal image stitcher (`StitchLayoutEngine`, `ImageStitcherEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/framegrab/` owns the `MediaMetadataRetriever` video frame grabber (`VideoFrameTimeMath`, `VideoFrameExtractor`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/md2pdf/` owns the clean-room Markdown parser, PDF paginator, and `PdfDocument` exporter (`MarkdownParser`, `MarkdownPdfPaginator`, `MarkdownPdfExporter`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/textdiff/` owns the LCS + fallback line diff engine (`TextDiffEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/regexlab/` owns the local regex tester engine (`RegexLabEngine`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/appinspect/` owns the `PackageManager` permission, component, and signing-cert inspector (`AppInspectorLogic`, `AppInspectorRepository`), ViewModel, and Compose UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/counter/` owns the offline tally/habit counter (`CounterEngine`, `CounterAnalytics`, `CounterIo`, `CounterRepository`), Board/Focus Compose UI, and native `AppWidgetProvider` + `RemoteViews` home widget (`CounterAppWidgetProvider`, `CounterWidgetConfigActivity`).
- `app/src/main/java/io/github/nrshafi/kerf/tools/light/` owns the hardware rear LED torch (`TorchController`), `KelvinColorMath`, `SignalPatternEngine` (strobe, ITU Morse/SOS, beacon), `AutoOffTimerEngine`/`BatteryGuardPolicy`, `KerfTorchTileService`, `KerfScreenLightTileService`, and Compose UI including `FullScreenLightOverlay`.
- `app/src/main/java/io/github/nrshafi/kerf/tools/autoclicker/` owns the Shizuku-only `ShizukuAutoClickerRunner`, `AutoClickerRuntimeBridge`, `AutoClickerTemplates`, `ClickRateMath`, `CoordinateMapper`, `Humanizer`, `ClickScheduler`, `ClickProfileRepository`, `KerfAutoClickerTileService`, `VisualTargetCanvas`, and Compose visual editor UI.
- `app/src/main/java/io/github/nrshafi/kerf/tools/deviceinfo/` owns the clean-room offline hardware & codec inspector (`DeviceInfoModels`, `DeviceInfoCollector`, `DeviceInfoFormatter`, `DeviceInfoViewModel`, `DeviceInfoScreen`).

## Core plugin contract

```kotlin
enum class ToolCategory { STORAGE, MEDIA, SYSTEM, DOCUMENTS, TEXT, UTILITIES }

interface KerfRoute : NavKey

interface KerfTool {
    val id: String
    val title: String
    val summary: String
    val category: ToolCategory
    @get:DrawableRes val iconRes: Int
    val route: KerfRoute
    val requiresAllFiles: Boolean
    val requiresShizuku: Boolean
    val supportsQuickTile: Boolean
    val supportsShareIntent: Boolean
    val keywords: List<String> = emptyList()
}
```

`ToolRegistry` exposes an immutable ordered list of registered `KerfTool` instances. Adding a 5th or 50th tool requires only adding a new `tools.<name>` package, one `@Serializable` `KerfRoute`, one `KerfTool` descriptor in `ToolRegistry`, and one `entryProvider` branch in `KerfNavHost`. Cross-tool navigation flows exclusively through `ToolHandoff` and `KerfNavHost`.

## Data flow

1. Entry point. User opens `MainActivity` (launcher, App Shortcut deep link, Quick Settings Tile launch intent, or Share Sheet `ACTION_SEND`/`ACTION_SEND_MULTIPLE`).
2. Routing. `MainActivity` resolves any explicit launch extra or shared URIs first; otherwise it reads `pinnedStartToolId` from `AppPreferencesRepository` and initializes the Navigation 3 back stack (`[HubRoute]` or `[HubRoute, PinnedToolRoute]`).
3. Tool execution. Screen triggers an action on its ViewModel (manual Factory / AppContainer DI without heavy codegen frameworks). ViewModel validates permissions and dispatches I/O or CPU work to `Dispatchers.IO` or `Dispatchers.Default` with structured cancellation.
4. State emission. Domain layer returns typed `Result` or sealed state snapshots via `StateFlow` (`Idle`, `Scanning`/`Processing(progress)`, `Preview`, `Success`, `Error`).
5. Side effects. Disk writes go through `SafeFileOps` (conflict-safe copy/rename, Undo journal persistence before/during moves, `MediaScannerConnection.scanFile` on newly created media).

## Storage and persistence (optional)

Status: Active

- Jetpack DataStore Preferences (`kerf_prefs.preferences_pb`) holds theme mode (`SYSTEM`/`LIGHT`/`DARK`), `dynamicColorEnabled`, `oledBlackEnabled`, `toolOrderIds`, `hiddenToolIds`, `pinnedStartToolId`, `recentToolIds`, `hubCompactMode`, default media quality/format preferences, custom Auto-Sorter rule toggles, and `LightPreferences` (default LED strength, screen color/Kelvin, brightness, strobe BPM, Morse WPM, auto-off timer, battery guard).
- App-private JSON files (`filesDir/sorter_undo_journal.json`, `filesDir/sorter_rules.json`, `filesDir/trash_manifest.json`, `filesDir/counters_v1.json`, `filesDir/autoclicker_profiles_v1.json`, `filesDir/crash_logs/`) hold Auto-Sorter Undo batch history (capped at last 25 batches), user-editable sorter rules, app-managed Trash manifest metadata, Counter items & capped 1,000-event logs, Auto Clicker profiles, and local uncaught-exception logs for dogfood debugging. Unified backup/restore exports/imports versioned `kerf_backup_v1.json` via SAF (explicitly excluding `.kerfvault`, `.KerfTrash`, and crash logs).
- Same-volume Trash directories (`<volumeRoot>/.KerfTrash/items/<uuid>/<name>` with `.nomedia`) hold user-deleted files for 30 days until restored, permanently deleted after confirmation, or auto-purged on app open.
- Public shared storage output folders (`/storage/emulated/0/Pictures/Kerf`, `/storage/emulated/0/Movies/Kerf`, `/storage/emulated/0/Music/Kerf`) hold non-destructive Media Converter outputs so gallery apps index them immediately.

## Auth, permissions, and security (optional)

Status: Active

- Authentication. N/A (100% local offline utility with no accounts, servers, or login).
- Authorization and OS permissions.
  - `android.permission.MANAGE_EXTERNAL_STORAGE` (All Files Access) requested contextually only inside storage tools (Treemap, Auto-Sorter, Trash, Duplicate Finder, WhatsApp Cleanup, Swipe Review, Empty Sweeper, APK Manager, Batch Renamer, Age Radar, `.nomedia` Manager, Folder Diff, Near-Duplicate Photos, and optionally File Locker) via `Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`.
  - `android.permission.READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO` (API 33+), `READ_MEDIA_VISUAL_USER_SELECTED` (API 34+), and `READ_EXTERNAL_STORAGE` (`maxSdkVersion = 32`) as graceful fallback for Media Converter when All Files Access is not granted.
  - `android.permission.QUERY_ALL_PACKAGES` only locally for app labels/icons/install state/manifest audits in Cache & Leftovers, APK Manager, and App Inspector (F-Droid permits it; disclosed in `README.md`, Settings, and Fastlane metadata).
  - `android.permission.VIBRATE` for Counter ticks/milestones and Torch & Light Morse haptics; `<uses-feature android:name="android.hardware.camera.flash" android:required="false" />` uses `CameraManager` torch mode with zero `CAMERA` or `WRITE_SETTINGS` permissions.
  - Optional Shizuku runtime permission requested strictly inside Cache Cleaner and Auto Clicker via `Shizuku.requestPermission(...)` (shell input injection via `ICacheCleanerService.aidl`).
  - Explicitly forbidden permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `BIND_ACCESSIBILITY_SERVICE`, `CAMERA`, `WRITE_SETTINGS`, `FOREGROUND_SERVICE`, `SYSTEM_ALERT_WINDOW`.
- Secrets and sensitive data.
  - No API keys, user tokens, or telemetry exist.
  - `signing/dev-debug.keystore` uses publicly documented dev credentials (`storepass = kerfdev`, `keypass = kerfdev`, `alias = kerfdev`) strictly for non-production dogfooding builds. Production release keystores must never be committed.

## External integrations (optional)

Status: Active

- Android Storage and Media APIs (`java.nio.file`, `android.system.Os.lstat`, `StorageManager`, `MediaScannerConnection`, `ImageDecoder`, `ExifInterface`, `Media3 Transformer`). On codec or I/O error, cancel cleanly, remove any partial temp output file, and surface an actionable error message without touching the original file.
- Shizuku (`dev.rikka.shizuku:api` and `provider` `13.1.5`). Checked via `Shizuku.pingBinder()` before any permission or `bindUserService` call. If Shizuku is absent, outdated (`version < 11`), or unauthorized, fail fast to a clean onboarding card with zero crashes.

## Invariants

1. Zero network code and zero `INTERNET` / `ACCESS_NETWORK_STATE` permission in merged manifests.
2. Zero proprietary dependencies (no `com.google.android.gms.*`, no Firebase, no ML Kit, no Play Billing).
3. Zero cross-imports between `tools/<a/>` and `tools/<b/>`; shared helpers belong in `core/`.
4. No file I/O, filesystem traversal, bitmap decoding, EXIF parsing, hashing, or Media3 export may run on `Dispatchers.Main`.
5. All user-file deletions route through app-managed same-volume `TrashManager` (`.KerfTrash` + `.nomedia`, non-overwriting restore, 30-day purge on app open). Permanent deletion occurs only inside Trash after explicit confirmation, or in Shizuku Cache Cleaner (app caches).
6. No destructive file operation (Trash move, Auto-Sorter move, Media overwrite, Cache cleanup) executes without an explicit preview/confirmation or an active Undo journal entry.
7. Symlinks are never followed during recursive scans, hashing, Trash moves, or deletions (`LinkOption.NOFOLLOW_LINKS` / `Files.isSymbolicLink`), preventing traversal loops and unintended data loss.
8. Every tool degrades gracefully when optional permissions (All Files Access or Shizuku) are revoked at runtime.
9. No Accessibility Services (`BIND_ACCESSIBILITY_SERVICE`), no `SYSTEM_ALERT_WINDOW`, no foreground services, no background polling services, and no `FileObserver` watchers.
