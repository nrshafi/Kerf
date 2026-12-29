# Progress tracker

Update this file after every meaningful implementation change with the current date and time.

## Project status

- Status: In progress
- Last updated: 2026-12-29 08:25 (+06)

Valid statuses are `Template (uninitialized)`, `Initialized, awaiting approval`, `In progress`, `Paused`, and `Complete`.

## Current phase

- Phase 1: Autonomous v1 build (Units 1 through 6)

## Current goal

- Execute Unit 6 (App Shortcuts, compressed DEX packaging, release R8 verification, manifest/FOSS audit, and final documentation).

## Completed

- 2026-12-29 07:40 (+06): Completed product discovery and architecture lock-in (`context/*` and `specs/*` populated and approved by user for autonomous execution).
- 2026-12-29 08:12 (+06): Completed Unit 1 (Gradle 9.6.0 wrapper, AGP 9.5.3 + Kotlin 2.5.0 built-in Kotlin, compileSdk 37.1, Compose BOM 2026.12.00 / Material 3 1.5.0, Navigation 3 1.2.2, Apache-2.0 LICENSE, Fastlane metadata, `signing/dev-debug.keystore`, GitHub Actions CI, Core plugin/designsystem/storage, expressive Hub with edit mode + start-tool pinning, Settings with OLED black + diagnostics crash logs, 14/14 unit tests + lintDebug + signed arm64-v8a APK passing).
- 2026-12-29 08:16 (+06): Completed Unit 2 (Storage space treemap: symlink-safe `StorageScanner`, pure Kotlin `SquarifiedTreemapLayout`, `TreemapViewModel` with in-memory pruning, interactive Canvas `TreemapScreen` with breadcrumbs, FileProvider preview, and confirmed deletion, plus unit tests passing with zero warnings).
- 2026-12-29 08:19 (+06): Completed Unit 3 (Downloads & Screenshots auto-sorter: default rules, atomic JSON rules + 25-batch Undo journal stores using API-29-safe `Files.readAllBytes`/`Collectors.toList()`, `SortPlanner`, `SortExecutor`, `QuickSortTileService`, `SorterViewModel`, `SorterScreen` with Dry-Run & Undo sheets, 21/21 unit tests + lintDebug + signed arm64-v8a APK passing).
- 2026-12-29 08:22 (+06): Completed Unit 4 (Offline media converter & EXIF stripper: `MediaPathPolicy`, `ExifPrivacyCatalog` preserving `TAG_ORIENTATION`, `ImageProcessor` with lossless JPEG EXIF strip + `ImageDecoder` conversion, `MediaTransformerEngine` using Media3 1.11.2 `WebmMuxer`/`OggMuxer`/`DefaultMuxer` on main Looper with 250ms polling & cancel cleanup, `ACTION_SEND`/`ACTION_SEND_MULTIPLE` Share Sheet routing, unit tests + lintDebug + signed arm64-v8a APK passing).
- 2026-12-29 08:25 (+06): Completed Unit 5 (Optional Shizuku cache cleaner: `ICacheCleanerService.aidl`, `@Keep` `CacheCleanerUserService`, `PublicCachePathValidator`, `ShizukuBridge` wired into Settings & `CacheCleanerScreen`, `QUERY_ALL_PACKAGES` disclosed, unit tests + `lintDebug` + signed `arm64-v8a` APK passing).

## In progress

- Unit 6: App Shortcuts, compressed DEX packaging, manifest/FOSS audit, APK size check, and final verification.

## Next up

- None — ready for final audit and v1 completion.

## Open questions

- None blocking v1. All product, UX, permission, licensing, and architecture decisions are settled.

## Architecture decisions

- 2026-12-29: App name set to **Kerf**, package ID `io.github.nrshafi.kerf`, license Apache-2.0, strict F-Droid Main Repo compliance (zero Google Play Services, zero `INTERNET` permission).
- 2026-12-29: Dropped QUANT's Windows desktop layout in favor of a native Android Material 3 Expressive customizable card Hub with reorder, hide/show, start-tool pinning, App Shortcuts, and Quick Settings Tile.
- 2026-12-29: Single `:app` Gradle module with `KerfTool` plugin interface, Navigation 3 (`1.2.2`), one isolated package per tool, and `minSdk = 29` to keep Antigravity remote builds fast while supporting future scaling to 50+ tools.
- 2026-12-29: Native Android media stack (`ImageDecoder`, `ExifInterface 1.4.2`, `Media3 Transformer 1.11.2`) chosen over FFmpeg to keep APK lean (10 to 15 MB) and F-Droid builds fast.
- 2026-12-29: Shizuku `UserService` (`13.1.5`) chosen for one-tap system-wide `trimCaches` plus per-app public `Android/data/*/cache` cleanup; Accessibility UI scraping explicitly excluded.
- 2026-12-29: Committed dev-only keystore (`signing/dev-debug.keystore`) + GitHub Actions `arm64-v8a` APK workflow chosen so mobile dogfood installs upgrade cleanly in place without wiping DataStore or Undo history.
- 2026-12-29: Upgraded `compileSdk` to `37.1` (`release(37) { minorApiLevel = 1 }`) with Gradle `9.6.0`, AGP `9.5.3`, and Kotlin `2.5.0` because Compose `1.13.1` (BOM `2026.12.00`) requires `compileSdk >= 37.1`. `targetSdk` remains `36`.
- 2026-12-29: Used user-local `/home/antigravity/.gradle/init.d/maven-central-mirror.gradle` (outside repo) to route around VM HTTP 429 on `repo1.maven.org` while keeping `settings.gradle.kts` pure `google()` + `mavenCentral()` for F-Droid and CI.
- 2026-12-29: Added `tools:node="remove"` for `android.permission.ACCESS_NETWORK_STATE` (injected transitively by `media3-exoplayer` / `media3-common`) to keep the merged manifest strictly offline.
- 2026-12-29: `SafeFileOps.deleteRecursivelyNoFollow` catches `DirectoryNotEmptyException` and preserves skipped symlinks and their non-empty parent dirs.

## Verified documentation references

- Jetpack Compose BOM `2026.12.00` (Compose `1.13.1`, Material 3 `1.5.0` stable, requires `compileSdk 37.1` and AGP 9.x): `https://developer.android.com/develop/ui/compose/bom/bom-mapping` and `https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler`
- Android Gradle Plugin `9.5.3` built-in Kotlin & `minorApiLevel` DSL: `https://developer.android.com/build/releases/agp-9-5-0-release-notes` and `https://developer.android.com/build/releases/agp-9-0-0-release-notes`
- AndroidX Navigation 3 `1.2.2` stable (`navigation3-runtime`, `navigation3-ui`): `https://developer.android.com/jetpack/androidx/releases/navigation3`
- AndroidX Media3 Transformer `1.11.2` stable (`media3-transformer`, `media3-effect`, `media3-common`, `media3-muxer`): `https://developer.android.com/jetpack/androidx/releases/media3` and `https://developer.android.com/media/media3/transformer/getting-started`
- AndroidX DataStore `1.3.0` stable (`datastore-preferences`): `https://developer.android.com/jetpack/androidx/releases/datastore`
- AndroidX ExifInterface `1.4.2` stable: `https://developer.android.com/jetpack/androidx/releases/exifinterface`
- Shizuku API and Provider `13.1.5` (`UserService`, `destroy() = 16777114`, `constructor(context: Context)`): `https://github.com/RikkaApps/Shizuku-API`

## Session notes

- User is building Kerf from Antigravity Mobile over the next 4 to 5 days before returning to PC. Prioritize clean, installable `arm64-v8a` APK artifacts after every unit and zero runtime crashes on Android 14 to 16 devices.
