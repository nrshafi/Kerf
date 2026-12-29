# AI workflow rules

## Approach

Build Kerf autonomously and incrementally using this spec-driven layout. The files in `context/` and `specs/` are already approved by the user and define exact behavior, architecture, and verification gates. Execute Units 1 through 6 sequentially without pausing for user input, leaving a verified git commit and passing Gradle build after every unit.

## Autonomous execution units (Units 1 to 6)

Execute in this exact order:

- **Unit 1: Project scaffold, signing, CI, and Expressive Shell.**
  - Initialize Gradle wrapper, `gradle/libs.versions.toml`, `settings.gradle.kts`, root `build.gradle.kts`, `app/build.gradle.kts`, Apache-2.0 `LICENSE`, `README.md`, and `fastlane/metadata/android/en-US/` metadata.
  - Generate `signing/dev-debug.keystore` via `keytool` (see `specs/ci-signing-fdroid.md`) and wire `debug` signing + `arm64-v8a` packaging + `.github/workflows/android-ci.yml`.
  - Implement `KerfApplication`, `AppContainer`, `CrashLogStore`, `MaterialExpressiveTheme` (Dynamic Color + Light/Dark/System + OLED pure-black), `AppPreferencesRepository`, `KerfTool` plugin contract, `ToolRegistry`, Navigation 3 `KerfNavHost`, customizable Hub (reorder, hide/show, pin start tool, storage pill), Settings screen, and placeholder routes for the 4 tools.
  - Add unit tests for `ToolRegistry` and Hub customization logic. Verify with `./gradlew testDebugUnitTest lintDebug assembleDebug`.

- **Unit 2: Tool 1 - Storage space treemap.**
  - Implement All Files Access permission helper + banner, `java.nio.file` background scanner (`LinkOption.NOFOLLOW_LINKS`, progress callbacks, cancellation), squarified treemap layout engine, interactive Canvas treemap with tap-to-drill-down and breadcrumbs, sorted item list, open-via-`FileProvider`, and confirmed file deletion.
  - Add JVM unit tests for squarified treemap math and recursive scanner on `@TempDir`. Verify with `./gradlew testDebugUnitTest lintDebug assembleDebug`.

- **Unit 3: Tool 2 - Downloads and Screenshots auto-sorter + Quick Settings Tile.**
  - Implement default rule set and customizable rule toggles for `Download` and `Pictures/Screenshots`, `SortPlanner` (dry-run preview diff with collision-safe target naming), `SortExecutor` (atomic move/copy-delete fallback + `MediaScannerConnection`), persistent `UndoJournalStore` (last 25 batches, one-tap full batch restore), Auto-Sorter Compose screen + Dry-Run bottom sheet + Undo History sheet, and `QuickSortTileService` (`TileService`).
  - Add JVM unit tests for rule matching, collision handling, move execution, and Undo restoration on `@TempDir`. Verify with `./gradlew testDebugUnitTest lintDebug assembleDebug`.

- **Unit 4: Tool 3 - Offline media converter, EXIF stripper, and Share Sheet.**
  - Implement `ImageProcessor` (`ImageDecoder` + `ExifInterface` metadata inspection/stripping + JPEG/PNG/WebP conversion with quality/resize controls), `MediaTransformerEngine` (`Media3 Transformer` for MP4/WebM/AAC/Opus with progress + cancellation + codec fallback error reporting), non-destructive default output folders (`Pictures/Kerf`, `Movies/Kerf`, `Music/Kerf`) plus explicit opt-in overwrite toggle, and `ACTION_SEND` / `ACTION_SEND_MULTIPLE` Share Sheet routing in `MainActivity` + `AndroidManifest.xml`.
  - Add JVM unit tests for output path/conflict naming, MIME routing, and EXIF tag-scrubbing definitions. Verify with `./gradlew testDebugUnitTest lintDebug assembleDebug`.

- **Unit 5: Tool 4 - Optional Shizuku app cache cleaner.**
  - Enable `buildFeatures { aidl = true; buildConfig = true }`, define `ICacheCleanerService.aidl` (including `void destroy() = 16777114;`), implement `CacheCleanerUserService` (`constructor(context: Context) : this()`), register `ShizukuProvider` if not auto-merged, implement `ShizukuBridge` lifecycle/permission state flow, wire one-tap system-wide `pm trim-caches` execution plus per-app `/storage/emulated/0/Android/data/*/cache` scan and confirmed deletion, and build the Cache Cleaner Compose screen with graceful non-Shizuku onboarding.
  - Add JVM unit tests for safe `Android/data/*/cache` path validation, size aggregation, and sorting. Verify with `./gradlew testDebugUnitTest lintDebug assembleDebug`.

- **Unit 6: Integration polish, App Shortcuts, and release readiness audit.**
  - Wire static + dynamic Android App Shortcuts (`res/xml/shortcuts.xml`) for the 4 v1 tools, verify Share Sheet and Quick Settings Tile deep links end to end, verify `AndroidManifest.xml` contains zero `INTERNET` permission and zero proprietary dependencies, confirm local crash-log viewer/export works in Settings, audit APK size, and finalize `README.md` + `context/progress-tracker.md` with exact APK output path and build metrics.
  - Run full verification `./gradlew clean testDebugUnitTest lintDebug assembleDebug`.

## Scoping rules

- Complete and verify one unit fully before starting the next unit.
- Do not mix unrelated refactors or v2 tools from `specs/roadmap-50-tools.md` into v1 units.
- If a Gradle or dependency issue arises during Unit 1, fix it cleanly at the root (`libs.versions.toml` / SDK setup) before writing feature code.

## When to split work

Split a unit into sub-commits if:

- A tool's pure domain engine (scanner, planner, layout math) can be built and unit-tested independently before its Compose UI.
- A Gradle/AGP or Android SDK container adjustment is needed before feature code compiles.

## Handling missing or ambiguous requirements

- Do not invent extra v2 features outside `context/project-overview.md` and `specs/v1-tool-specs.md`.
- Because autonomous mode is active, resolve minor non-blocking ambiguities using the safest offline, non-destructive default and record the decision under `Architecture decisions` in `context/progress-tracker.md`.
- Only halt and notify the user if an external environment blocker prevents compiling or downloading verified FOSS dependencies.

## Protected files and paths

Do not modify or delete these paths unintentionally:

- `signing/dev-debug.keystore` once generated in Unit 1 (regenerating it breaks in-place APK upgrades on the user's phone).
- `LICENSE` (Apache-2.0 text must remain intact).
- `context/*` and `specs/*` except for intentional updates keeping specs in sync with verified implementation adjustments and progress logging.
- Third-party dependency internals.

## Git and change hygiene

- Make one clean, focused git commit per completed and verified unit (for example `feat(shell): initialize Kerf project, signing, CI, and expressive hub`).
- Never revert, reset, or overwrite unrelated uncommitted changes.
- Never run destructive git commands (`git reset --hard`, `git clean -fd`, force pushes).
- Never commit production release keystores, personal tokens, or `.env*` secrets (`signing/dev-debug.keystore` is explicitly exempted as a public dev-only debug key).

## Keeping context in sync

Update the relevant file before finishing a unit if implementation requires any change to:

- Feature scope or core user flow (`context/project-overview.md`)
- Stack versions, package boundaries, permissions, or invariants (`context/architecture.md`)
- Theme tokens or screen layouts (`context/ui-context.md`)
- Gradle commands or coding conventions (`context/code-standards.md`)

## Before moving to the next unit

Verify every item below before committing a unit and advancing:

1. The unit works end to end within its defined scope in `specs/v1-tool-specs.md`.
2. No invariant in `context/architecture.md` was violated (zero `INTERNET`, zero proprietary SDKs, zero cross-tool imports, zero main-thread I/O).
3. `./gradlew testDebugUnitTest lintDebug assembleDebug` exits 0 with all unit tests passing.
4. No stray debug prints, unused imports, or temp files remain in `git status`.
5. `context/progress-tracker.md` records the completed unit, date/time, any architecture decisions, and doc citations.
