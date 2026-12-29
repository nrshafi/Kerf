# Code standards

## General principles

- Keep classes, composables, and functions small and focused on one responsibility.
- Fix root causes instead of adding silent catch-all workarounds.
- Preserve hard package boundaries: `tools/<x>` may depend on `core/*`, never on `tools/<y>` or `shell/*`.
- Prefer explicit, readable Kotlin over reflection-heavy DI or over-engineered frameworks (use a simple manual `AppContainer` attached to `KerfApplication` instead of Hilt/KSP to keep builds fast and F-Droid-friendly).
- Delete dead code, unused imports, and temporary debug logs before completing a unit.

## Language and typing rules

- Kotlin strictness. Target Kotlin `2.2+` / `2.5.0` with explicit return types on public functions, immutable `val` and `data class` UI state models, and sealed interfaces for screen states and domain results.
- Null safety. Never use `!!` in production code. Use safe calls, `requireNotNull` only at verified invariants, or explicit `when` error branches.
- Boundary validation. Validate every external input before domain logic runs: Android `Intent` extras, Share Sheet `Uri` MIME types, filesystem paths (canonicalize and reject path traversal), user rule strings, and Shizuku binder availability.
- Error handling. Catch specific exceptions (`IOException`, `SecurityException`, `RemoteException`, `ExportException`) at I/O boundaries, clean up any temporary files, and map to typed domain errors surfaced cleanly in UI state. Never swallow exceptions silently.

## Framework and runtime conventions

- AGP 9.x built-in Kotlin rule. Android Gradle Plugin 9.0+ enables built-in Kotlin by default. Do NOT apply `org.jetbrains.kotlin.android` in `app/build.gradle.kts` when using AGP 9.x. Apply `com.android.application`, `org.jetbrains.kotlin.plugin.compose`, and `org.jetbrains.kotlin.plugin.serialization` only.
- Compose state discipline. Pass immutable state and lambdas into stateless screen composables so UI stays previewable and testable. Use `collectAsStateWithLifecycle()` (from `androidx.lifecycle:lifecycle-runtime-compose`) to observe `StateFlow`.
- Coroutines and dispatchers. Inject `CoroutineDispatcher`s (`ioDispatcher`, `defaultDispatcher`) into repositories/engines so unit tests can use `StandardTestDispatcher`. Never run file walks, `ImageDecoder`, `ExifInterface`, or `Media3` prep on `Dispatchers.Main`.
- Media3 Transformer thread rule. `Media3 Transformer.start(...)` and `Transformer.getProgress(...)` MUST be called on a single thread with a `Looper` (typically `Dispatchers.Main` / main Looper), while Transformer itself executes transcoding asynchronously on internal worker threads. Wrap Transformer callbacks cleanly with `suspendCancellableCoroutine` and cancel export on coroutine cancellation.
- Clean-room Apache-2.0 IP discipline. Benchmark repositories in `specs/benchmark-references.md` may be studied for UX and architecture ideas only. Never copy-paste code from GPL-3.0 repositories (`unitto`, `sdmaid-se`, `Seal`, `MaterialFiles`). Write all Kotlin, Compose, AIDL, and XML resources clean-room under Apache-2.0.

## Interfaces, APIs, and state (optional)

Status: Active

- Every `KerfTool` registers metadata in `ToolRegistry` and owns a dedicated ViewModel factory via `AppContainer`.
- All destructive or mutating file engines accept a dry-run/plan step before commit (`SortPlanner.plan(...)` -> `SortExecutor.execute(plan)`).
- Side effects (filesystem, `ContentResolver`, `MediaScannerConnection`, Shizuku binder, system clock) sit behind small Kotlin interfaces so core algorithms (treemap squarification, sorter rules, Undo journal serialization, conflict-safe naming) run in fast JVM unit tests with zero Android device needed.

## Data and storage rules (optional)

Status: Active

- Store small preferences in Jetpack DataStore Preferences (`1.3.0`) using typed `Preferences.Key` constants inside `AppPreferencesRepository`.
- Store structured local records (Undo journal, custom sorter rules) as versioned `@Serializable` JSON files in `context.filesDir` written atomically (write to `.tmp` sibling file, flush, then `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)` with fallback to `REPLACE_EXISTING`).
- Never store media bytes or full directory trees in DataStore or SQLite; operate on paths/URIs and stream file operations.

## UI and styling rules (optional)

Status: Active

- Use `MaterialTheme.colorScheme`, `MaterialTheme.typography`, `MaterialTheme.shapes`, `MaterialTheme.motionScheme`, and `LocalKerfColors.current`; never hardcode raw colors inside screen composables.
- Keep business logic, file walking, and Media3/Shizuku calls out of `@Composable` functions.
- Use custom XML vector drawables in `res/drawable/` instead of `material-icons-extended`.

## Testing standards

- Write fast, deterministic JVM unit tests (`app/src/test/java/io/github/nrshafi/kerf/...`) covering:
  - `ToolRegistry` uniqueness, ordering, hide/show filtering, and start-tool pinning logic.
  - Squarified treemap layout algorithm (sum of areas, bounds containment, zero-byte files, deep nesting, symlink skip).
  - Auto-Sorter rule matching (extensions, screenshot prefixes, date subfolders), collision resolution, and full move + Undo round-trip on JUnit `@TempDir`.
  - Media output path and filename conflict generator and EXIF tag-stripping tag list.
  - Cache cleaner package-size sorting and safe `Android/data/*/cache` path validation.
- All unit tests must run offline on JVM with zero emulator requirement.

## Verification commands

Run these exact commands from the repository root after every unit:

- Install / resolve dependencies. `./gradlew --refresh-dependencies` (only when changing `libs.versions.toml`)
- Format check. `N/A` (keep consistent Kotlin official style; optionally add ktlint on PC later)
- Lint. `./gradlew lintDebug`
- Typecheck / compile. `./gradlew compileDebugKotlin`
- Unit tests. `./gradlew testDebugUnitTest`
- Build signed dogfood APK. `./gradlew assembleDebug` (produces `arm64-v8a` APK signed with `signing/dev-debug.keystore`)

Combined gate command for every unit:
`./gradlew testDebugUnitTest lintDebug assembleDebug`

## File organization

- `app/src/main/java/io/github/nrshafi/kerf/core/plugin/` holds `KerfTool`, `KerfRoute`, `ToolCategory`, and `ToolRegistry`.
- `app/src/main/java/io/github/nrshafi/kerf/core/designsystem/` holds M3 Expressive theme, OLED colors, typography, and reusable components.
- `app/src/main/java/io/github/nrshafi/kerf/core/storage/` holds DataStore preferences, filesystem helpers, Undo JSON atomic I/O, and crash logger.
- `app/src/main/java/io/github/nrshafi/kerf/core/shizuku/` holds Shizuku bridge, `CacheCleanerUserService`, and permission state flow.
- `app/src/main/aidl/io/github/nrshafi/kerf/core/shizuku/` holds `ICacheCleanerService.aidl`.
- `app/src/main/java/io/github/nrshafi/kerf/shell/` holds `KerfApplication`, `AppContainer`, `MainActivity`, `KerfNavHost`, Hub screen, and Settings screen.
- `app/src/main/java/io/github/nrshafi/kerf/tools/treemap/` holds Storage Space Treemap.
- `app/src/main/java/io/github/nrshafi/kerf/tools/sorter/` holds Auto-Sorter + `QuickSortTileService`.
- `app/src/main/java/io/github/nrshafi/kerf/tools/media/` holds Media Converter + EXIF Stripper.
- `app/src/main/java/io/github/nrshafi/kerf/tools/cache/` holds Shizuku Cache Cleaner.
- `signing/` holds `dev-debug.keystore` (dev-only dogfood signing key) and `README.md`.
- `.github/workflows/` holds `android-ci.yml`.
- `fastlane/metadata/android/en-US/` holds F-Droid metadata scaffolding.
