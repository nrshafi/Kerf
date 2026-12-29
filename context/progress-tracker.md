# Progress tracker

Update this file after every meaningful implementation change with the current date and time.

## Project status

- Status: Complete
- Last updated: 2026-12-29 08:32 (+06)

Valid statuses are `Template (uninitialized)`, `Initialized, awaiting approval`, `In progress`, `Paused`, and `Complete`.

## Current phase

- Phase 1: Autonomous v1 build (Units 1 through 6) — complete

## Current goal

- All 6 v1 units completed, audited, and committed locally on `main`. Ready for push to GitHub Actions CI or direct device dogfooding.

## Completed

- 2026-12-29 07:40 (+06): Completed product discovery and architecture lock-in (`context/*` and `specs/*` populated and approved by user for autonomous execution).
- 2026-12-29 08:12 (+06): Completed Unit 1 (`d884eb9`) — Gradle 9.6.0 wrapper, AGP 9.5.3 + Kotlin 2.5.0 built-in Kotlin, `compileSdk` 37.1, Compose BOM 2026.12.00 / Material 3 1.5.0, Navigation 3 1.2.2, Apache-2.0 `LICENSE`, Fastlane metadata, `signing/dev-debug.keystore`, GitHub Actions CI, Core plugin/designsystem/storage, expressive Hub with edit mode + start-tool pinning, Settings with OLED black + diagnostics crash logs.
- 2026-12-29 08:16 (+06): Completed Unit 2 (`171f754`) — Storage space treemap: symlink-safe `StorageScanner`, pure Kotlin `SquarifiedTreemapLayout`, `TreemapViewModel` with in-memory pruning, interactive Canvas `TreemapScreen` with breadcrumbs, FileProvider preview, and confirmed deletion.
- 2026-12-29 08:19 (+06): Completed Unit 3 (`565705b`) — Downloads & Screenshots auto-sorter: default rules, atomic JSON rules + 25-batch Undo journal stores (API-29-safe `Files.readAllBytes`/`Collectors.toList()`), `SortPlanner`, `SortExecutor`, `QuickSortTileService`, `SorterViewModel`, `SorterScreen` with Dry-Run & Undo sheets.
- 2026-12-29 08:22 (+06): Completed Unit 4 (`7718ef5`) — Offline media converter & EXIF stripper: `MediaPathPolicy`, `ExifPrivacyCatalog` preserving `TAG_ORIENTATION`, `ImageProcessor` with lossless JPEG EXIF strip + `ImageDecoder` conversion, `MediaTransformerEngine` using Media3 1.11.2 `WebmMuxer`/`OggMuxer`/`DefaultMuxer` on main Looper with 250ms polling & cancel cleanup, `ACTION_SEND`/`ACTION_SEND_MULTIPLE` Share Sheet routing.
- 2026-12-29 08:25 (+06): Completed Unit 5 (`e909ff9`) — Optional Shizuku cache cleaner: `ICacheCleanerService.aidl`, `@Keep` `CacheCleanerUserService`, `PublicCachePathValidator`, `ShizukuBridge` wired into Settings & `CacheCleanerScreen`, `QUERY_ALL_PACKAGES` disclosed.
- 2026-12-29 08:32 (+06): Completed Unit 6 — Static & dynamic App Shortcuts (`res/xml/shortcuts.xml`, `ShortcutSyncHelper`), explicit `rikka.shizuku.ShizukuProvider` registration, removed unused `ToolPlaceholderScreen.kt`, compressed DEX packaging (`useLegacyPackaging = true`), clean `testDebugUnitTest` (27/27 passing), `lintDebug`, `assembleDebug -PkerfArm64Only=true` (18,132,251 bytes / ~18.1 MB, V2 signed `CN=Kerf Dev Debug`), `assembleRelease` (2,492,052 bytes / ~2.49 MB unsigned R8), zero forbidden permissions via `aapt2 dump permissions`, zero proprietary deps, zero cross-tool imports, zero `!!`.

## In progress

- None.

## Next up

- Push local `main` commits to GitHub to trigger `.github/workflows/android-ci.yml` and download/dogfood on Android 14 to 16 hardware.

## Open questions

- None blocking v1. All product, UX, permission, licensing, and architecture decisions are settled.

## Architecture decisions

- 2026-12-29: App name set to **Kerf**, package ID `io.github.nrshafi.kerf`, license Apache-2.0, strict F-Droid Main Repo compliance (zero Google Play Services, zero `INTERNET` permission).
- 2026-12-29: Dropped QUANT's Windows desktop layout in favor of a native Android Material 3 Expressive customizable card Hub with reorder, hide/show, start-tool pinning, App Shortcuts, and Quick Settings Tile.
- 2026-12-29: Single `:app` Gradle module with `KerfTool` plugin interface, Navigation 3 (`1.2.2`), one isolated package per tool, and `minSdk = 29` to keep Antigravity remote builds fast while supporting future scaling to 50+ tools.
- 2026-12-29: Native Android media stack (`ImageDecoder`, `ExifInterface 1.4.2`, `Media3 Transformer 1.11.2`) chosen over FFmpeg to keep APK lean and F-Droid builds fast.
- 2026-12-29: Shizuku `UserService` (`13.1.5`) chosen for one-tap system-wide `trimCaches` plus per-app public `Android/data/*/cache` cleanup; Accessibility UI scraping explicitly excluded.
- 2026-12-29: Committed dev-only keystore (`signing/dev-debug.keystore`) + GitHub Actions `arm64-v8a` APK workflow chosen so mobile dogfood installs upgrade cleanly in place without wiping DataStore or Undo history.
- 2026-12-29: Upgraded `compileSdk` to `37.1` (`release(37) { minorApiLevel = 1 }`) with Gradle `9.6.0`, AGP `9.5.3`, and Kotlin `2.5.0` because Compose `1.13.1` (BOM `2026.12.00`) requires `compileSdk >= 37.1`. `targetSdk` remains `36`.
- 2026-12-29: Used user-local `/home/antigravity/.gradle/init.d/maven-central-mirror.gradle` (outside repo) to route around VM HTTP 429 on `repo1.maven.org` while keeping `settings.gradle.kts` pure `google()` + `mavenCentral()` for F-Droid and CI.
- 2026-12-29: Added `tools:node="remove"` for `android.permission.ACCESS_NETWORK_STATE` (injected transitively by `media3-exoplayer` / `media3-common`) to keep the merged manifest strictly offline.
- 2026-12-29: `SafeFileOps.deleteRecursivelyNoFollow` catches `DirectoryNotEmptyException` and preserves skipped symlinks and their non-empty parent dirs.
- 2026-12-29: Explicitly declared `rikka.shizuku.ShizukuProvider` in `AndroidManifest.xml` after inspecting `dev.rikka.shizuku:provider:13.1.5` AAR manifest (which does not declare the provider automatically).
- 2026-12-29: Enabled `packaging.dex.useLegacyPackaging = true` in `app/build.gradle.kts` so the signed `arm64-v8a` debug APK shrinks from ~43 MB uncompressed to 18.1 MB (`18,132,251` bytes). R8 release APK is 2.49 MB (`2,492,052` bytes).

## Verified documentation references

- Jetpack Compose BOM `2026.12.00` (Compose `1.13.1`, Material 3 `1.5.0` stable, requires `compileSdk 37.1` and AGP 9.x): `https://developer.android.com/develop/ui/compose/bom/bom-mapping` and `https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler`
- Android Gradle Plugin `9.5.3` built-in Kotlin & `minorApiLevel` DSL: `https://developer.android.com/build/releases/agp-9-5-0-release-notes` and `https://developer.android.com/build/releases/agp-9-0-0-release-notes`
- AndroidX Navigation 3 `1.2.2` stable (`navigation3-runtime`, `navigation3-ui`): `https://developer.android.com/jetpack/androidx/releases/navigation3`
- AndroidX Media3 Transformer `1.11.2` stable (`media3-transformer`, `media3-effect`, `media3-common`, `media3-muxer`): `https://developer.android.com/jetpack/androidx/releases/media3` and `https://developer.android.com/media/media3/transformer/getting-started`
- AndroidX DataStore `1.3.0` stable (`datastore-preferences`): `https://developer.android.com/jetpack/androidx/releases/datastore`
- AndroidX ExifInterface `1.4.2` stable: `https://developer.android.com/jetpack/androidx/releases/exifinterface`
- Shizuku API and Provider `13.1.5` (`UserService`, `destroy() = 16777114`, `constructor(context: Context)`): `https://github.com/RikkaApps/Shizuku-API`

## Session notes

- Signed `arm64-v8a` debug APK path: `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` (`18,132,251` bytes, V2 cert `CN=Kerf Dev Debug, OU=Dev, O=Kerf, C=BD`).
- Unsigned release APK path: `app/build/outputs/apk/release/app-release-unsigned.apk` (`2,492,052` bytes).
- Note: Device-side smoke testing on Android 14 to 16 hardware (runtime permission dialogs, Media3 WebM VP9 hardware encoder fallback, Shizuku `UserService` IPC) was not executed inside this headless container.
