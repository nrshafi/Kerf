# Progress tracker

Update this file after every meaningful implementation change with the current date and time.

## Project status

- Status: In progress
- Last updated: 2026-12-29 15:47 (+06)

Valid statuses are `Template (uninitialized)`, `Initialized, awaiting approval`, `In progress`, `Paused`, and `Complete`.

## Current phase

- Phase 4 (v0.6.0 Media Pipeline Upgrade): Ready to execute Commit 4.1 (target-size video presets)

## Current goal

- Complete Phase 4 (`v0.6.0`) autonomously.

## Completed

- 2026-12-29 07:40 (+06): Completed product discovery and architecture lock-in (`context/*` and `specs/*` populated and approved by user for autonomous execution).
- 2026-12-29 08:12 (+06): Completed Unit 1 (`d884eb9`) — Gradle 9.6.0 wrapper, AGP 9.5.3 + Kotlin 2.5.0 built-in Kotlin, `compileSdk` 37.1, Compose BOM 2026.12.00 / Material 3 1.5.0, Navigation 3 1.2.2, Apache-2.0 `LICENSE`, Fastlane metadata, `signing/dev-debug.keystore`, GitHub Actions CI, Core plugin/designsystem/storage, expressive Hub with edit mode + start-tool pinning, Settings with OLED black + diagnostics crash logs.
- 2026-12-29 08:16 (+06): Completed Unit 2 (`171f754`) — Storage space treemap: symlink-safe `StorageScanner`, pure Kotlin `SquarifiedTreemapLayout`, `TreemapViewModel` with in-memory pruning, interactive Canvas `TreemapScreen` with breadcrumbs, FileProvider preview, and confirmed deletion.
- 2026-12-29 08:19 (+06): Completed Unit 3 (`565705b`) — Downloads & Screenshots auto-sorter: default rules, atomic JSON rules + 25-batch Undo journal stores (API-29-safe `Files.readAllBytes`/`Collectors.toList()`), `SortPlanner`, `SortExecutor`, `QuickSortTileService`, `SorterViewModel`, `SorterScreen` with Dry-Run & Undo sheets.
- 2026-12-29 08:22 (+06): Completed Unit 4 (`7718ef5`) — Offline media converter & EXIF stripper: `MediaPathPolicy`, `ExifPrivacyCatalog` preserving `TAG_ORIENTATION`, `ImageProcessor` with lossless JPEG EXIF strip + `ImageDecoder` conversion, `MediaTransformerEngine` using Media3 1.11.2 `WebmMuxer`/`OggMuxer`/`DefaultMuxer` on main Looper with 250ms polling & cancel cleanup, `ACTION_SEND`/`ACTION_SEND_MULTIPLE` Share Sheet routing.
- 2026-12-29 08:25 (+06): Completed Unit 5 (`e909ff9`) — Optional Shizuku cache cleaner: `ICacheCleanerService.aidl`, `@Keep` `CacheCleanerUserService`, `PublicCachePathValidator`, `ShizukuBridge` wired into Settings & `CacheCleanerScreen`, `QUERY_ALL_PACKAGES` disclosed.
- 2026-12-29 08:32 (+06): Completed Unit 6 (`5809267`) — Static & dynamic App Shortcuts (`res/xml/shortcuts.xml`, `ShortcutSyncHelper`), explicit `rikka.shizuku.ShizukuProvider` registration, removed unused `ToolPlaceholderScreen.kt`, compressed DEX packaging (`useLegacyPackaging = true`), clean `testDebugUnitTest` (27/27 passing), `lintDebug`, `assembleDebug -PkerfArm64Only=true`, `assembleRelease`, zero forbidden permissions via `aapt2 dump permissions`.
- 2026-12-29 08:55 (+06): Fixed CI runner setup (`af341eb`, `f45c08a`). Green GitHub Actions run `52436114668`.
- 2026-12-29 09:35 (+06): Dogfood polish, zero-warning hardening, and Node-24-native CI modernization (`f5d4831`). Green GitHub Actions run `52442261479`.
- 2026-12-29 09:47 (+06): Added `.kotlin/` to `.gitignore` and tag-triggered release publishing in `.github/workflows/android-ci.yml` (`225f55f`). Published `v0.1.0-dogfood.1` via green CI run `52443679592` (`42s`).
- 2026-12-29 10:53 (+06): Completed Phase 2 (`v0.2.0-dogfood.1`, `versionCode = 2`) — benchmark-audited upgrades across all 4 tools + shell:
  - `SafeFileOps.moveWithFallback`: overwrite guard + FUSE copy fallback without `COPY_ATTRIBUTES`.
  - `tools/media/`: pure Kotlin `LosslessMetadataScrubber` (JPEG APP1/IFD1/XMP/ExtendedXMP/IPTC/COM/optional ICC/trailing Motion Photo bytes preserving Orientation & APP14; PNG `eXIf`/`tEXt`/`zTXt`/`iTXt`/`tIME`/optional `iCCP`/trailing bytes keeping safe ancillary chunks; WebP RFC 9649 `VP8X` flag clearing, Simple WebP downgrade, optional ICC), SAF `primary:` URI resolution in `MediaPathPolicy`, `WEBP_LOSSY` fallback, `MediaTransformerEngine` HDR-to-SDR tone mapping with `MediaMetadataRetriever` silent-video audio-track probing (`withAudioAndVideoFrom` / `withVideoFrom`), `ExportException.errorCode` mapping, and `OggMuxer` close guard.
  - `tools/treemap/`: `StorageInsights` (category breakdown, top largest files, filter & 4 sort orders), hardlink dedup via `attrs.fileKey()`, view tabs, category bar, responsive Canvas aspect ratio, row size bar, Share/Copy path, skipped-entry dialog.
  - `tools/sorter/`: `nameContains` custom keyword rules (add/edit/delete, prioritized ahead of generic extension rules), scrollable dry-run buckets, Select all/Clear, throttled Undo journal flushes, API-29-safe `!findAny().isPresent`.
  - `core/shizuku/` & `tools/cache/`: `ShizukuBridge` cleanup (`didBind`, `CancellationException` rethrow), `CacheCleanerUserService` 45s timeout + bounded 4KB stdout drain + `9999999999999` fallback, `PublicCachePathValidator` `cache` + `code_cache` support, off-main `ImageBitmap` icon decoding, `isInstalled` / Uninstalled badge & filter, search bar, total reclaimable chip, and `Sui / Root (uid 0)` labeling.
  - Shell: `android:enableOnBackInvokedCallback="true"`, `predictivePopTransitionSpec`, `pushUnique` duplicate-route guard, 400ms DataStore cold-launch timeout, `HubScreen` `ON_RESUME` storage refresh, memoized `SimpleDateFormat` in `SettingsScreen`, `changelogs/2.txt`.
  - Verified locally: `38/38` unit tests passing, `0` Kotlin compiler warnings (debug and release), `0` lint errors (`7` warnings, `1` hint), signed `arm64-v8a` debug APK `18,376,602` bytes, unsigned R8 release APK `2,525,520` bytes, zero forbidden permissions on both APKs, zero `!!`, zero cross-tool imports, zero proprietary deps.
- 2026-12-29 13:39 (+06): Completed v0.3.0 Task 1.1 — Added minified `dogfood` build type (`initWith(release)`, signed with `signing/dev-debug.keystore`, no `applicationIdSuffix`), hardened `app/proguard-rules.pro` (`* implements KerfRoute`, `@Serializable`, `LosslessMetadataScrubber`, `ICacheCleanerService`, `CacheCleanerUserService`, `QuickSortTileService`), and updated `.github/workflows/android-ci.yml` to build and verify `assembleDogfood -PkerfArm64Only=true` (~2.45 MB signed `arm64-v8a` APK, zero forbidden permissions).
- 2026-12-29 13:44 (+06): Completed v0.3.0 Task 1.2 — Refactored `LosslessMetadataScrubber` to stream JPEG, PNG, and WebP incrementally with 16 KB buffers and in-place WebP `RandomAccessFile` header/VP8X patching, removed the 24 MB inspection cap in `ImageProcessor`, and added 4 hostile-input & file-streaming batch JVM unit tests (truncated headers, malformed/oversized lengths, corrupt `VP8X` flags, zero-byte files, multi-file batches).
- 2026-12-29 13:47 (+06): Completed v0.3.0 Task 1.3 — Added `FileStatProvider` (`core/storage/FileStatProvider.kt`) with `AndroidOsFileStatProvider` (`Os.lstat` allocated 512-byte blocks with inline zero-block fallback and `(st_dev, st_ino)` hardlink dedup) and `JvmFileStatProvider` (`NOFOLLOW_LINKS`), wired into `StorageScanner`, with 2 new unit tests.
- 2026-12-29 13:51 (+06): Completed v0.3.0 Task 1.4 — Added `MediaShareHelper` (`tools/media/MediaShareHelper.kt`) with `FileProvider` + `FLAG_GRANT_READ_URI_PERMISSION` single (`ACTION_SEND`) / batch (`ACTION_SEND_MULTIPLE`) chooser builder, MIME resolver (`image/*`, `video/*`, `audio/*`, `*/*`), and `Open folder` intent; upgraded `MediaScreen` `SummaryCard` with primary "Share cleaned" alongside "Open folder", plus 3 unit tests in `MediaShareHelperTest`.
- 2026-12-29 13:58 (+06): Completed v0.3.0 Task 1.5 — Zeroed out all Android Lint warnings (`0` errors, `0` warnings, `0` hints): bumped `targetSdk = 37`, upgraded Gradle wrapper to `9.9.4`, added `READ_MEDIA_VISUAL_USER_SELECTED` (API 34+ Selected Photos Access) in manifest & `StoragePermissionHelper`, added `tools:targetApi="tiramisu"`, wired `ShortcutSyncHelper.reportToolUsed` in `KerfNavHost`, documented `ChromeOsAbiSupport` on mobile ARM64 splits, disclosed `QUERY_ALL_PACKAGES` in `full_description.txt`, `SettingsScreen`, and `README.md`, bumped to `0.3.0` (`versionCode = 3`), created `changelogs/3.txt`. Final gate verified: `47/47` unit tests, `0` Kotlin warnings, `0` Lint issues, signed `arm64-v8a` `dogfood` APK `2,450,164` bytes (`da9fcb0db058ed4b575dedc3380a3514c5b1ba15d5ebedbb913a6a4a294d3aba`), unsigned release APK `2,541,940` bytes, zero forbidden permissions.
- 2026-12-29 15:05 (+06): Pushed `main` (`3c9512a`) and annotated tag `v0.3.0-dogfood.1` to GitHub.
- 2026-12-29 15:10 (+06): Completed Phase 2 Commit 2.1 — Added `specs/v2-tool-specs.md`, updated `context/project-overview.md` and `context/architecture.md`, built `TrashManager` (`core/storage/TrashManager.kt` with same-volume `.KerfTrash/items/<uuid>/`, `.nomedia`, non-overwriting restore, symlink/ancestor rejection, confirmed permanent delete, 30-day auto-purge on `MainActivity.onCreate`), `tools/trash/` UI + `TrashRoute`, routed Treemap deletes through Trash (leaving Cache Cleaner permanent), updated `ToolRegistryTest`, and added `TrashManagerTest`. Verified: `testDebugUnitTest`, `lintDebug` (0 issues), `assembleDebug -PkerfArm64Only=true`, 0 Kotlin warnings.
- 2026-12-29 15:13 (+06): Completed Phase 2 Commit 2.2 — Added `tools/duplicates/` (`DuplicateModels.kt`, `DuplicateScanner.kt`, `DuplicatesViewModel.kt`, `DuplicatesScreen.kt`), `DuplicatesRoute`, `ToolIds.DUPLICATES`, `ic_duplicates.xml`, 3-stage pipeline (size → partial 8 KB head/tail hash → full streaming SHA-256), `DuplicateSelectionGuard` preventing selecting every copy in a group, API-29 `Paths.get`, Trash delete routing, updated `ToolRegistryTest`, and added `DuplicateScannerTest`. Verified: `testDebugUnitTest`, `lintDebug` (0 issues), `assembleDebug -PkerfArm64Only=true`, 0 Kotlin warnings.
- 2026-12-29 15:17 (+06): Completed Phase 2 Commit 2.3 — Added `tools/whatsapp/` (`WhatsAppModels.kt`, `WhatsAppScanner.kt`, `WhatsAppViewModel.kt`, `WhatsAppScreen.kt`), `WhatsAppRoute`, `ToolIds.WHATSAPP`, `ic_chat_clean.xml`, modern + legacy WhatsApp & WhatsApp Business discovery, grouping tabs (`Sent copies`, `Large videos`, `Voice notes`, `By age`), `.nomedia` preservation, empty default selection, Trash delete routing, `WhatsAppScannerTest`, `ToolRegistryTest`, bumped to `0.4.0` (`versionCode = 4`), added `changelogs/4.txt`, updated `full_description.txt` and `README.md`. Final Phase 2 gate verified: `56/56` unit tests, `0` Kotlin warnings, `0` Lint issues, `0` cross-tool imports, `0` `!!`, R8 survival confirmed for `TrashRoute`, `DuplicatesRoute`, `WhatsAppRoute`, `TrashManifest`, `TrashEntry`, signed `arm64-v8a` `dogfood` APK `2,502,136` bytes (`64fd12ff018ba3969af82a9e604d8967c804eb5eed735bd8a3831637c7cd0f13`), debug APK `18,479,426` bytes (`3dffef209590bc5efab776f1007eb18fb4d68a01b56d7d1bf021abe8d1c93329`), zero forbidden permissions.
- 2026-12-29 15:29 (+06): Pushed `main` (`f41800d`) and annotated tag `v0.4.0-dogfood.1` to GitHub.
- 2026-12-29 15:32 (+06): Completed Phase 3 Commit 3.1 — Added `tools/swipe/` (`SwipeModels.kt`, `SwipePhotoScanner.kt`, `SwipeViewModel.kt`, `SwipeScreen.kt`), `SwipeRoute`, `ToolIds.SWIPE`, `ic_swipe_photos.xml`, left/right gesture triage with Undo, confirm-before-move summary screen routing to `TrashManager`, bounded EXIF-rotated preview decoding, `SwipeReviewTest`, and updated `ToolRegistryTest`. Verified: `testDebugUnitTest`, `lintDebug` (0 issues), `assembleDebug -PkerfArm64Only=true`, 0 Kotlin warnings.
- 2026-12-29 15:38 (+06): Completed Phase 3 Commit 3.2 (`3d2dfed`) — Extended uninstalled-app leftover detection across `Android/data`, `Android/obb`, `Android/media`, and top-level folders via `LeftoverFolderScanner` (`core/shizuku/LeftoverFolderScanner.kt`), `ICacheCleanerService.aidl` (`scanLeftoverFoldersJson`, `deleteShizukuLeftoverPaths`), `CacheCleanerUserService`, `CacheCleanerScreen` (`App caches` / `Leftover folders` tabs usable without Shizuku, `BlockedPathsBanner`, `Uncertain` & `Shizuku` badges, empty default selection, Trash vs Shizuku confirm dialog), and `LeftoverFolderScannerTest`. Verified: `testDebugUnitTest`, `lintDebug` (0 issues), `assembleDebug -PkerfArm64Only=true`, 0 Kotlin warnings.
- 2026-12-29 15:47 (+06): Completed Phase 3 Commit 3.3 (`v0.5.0-dogfood.1`, `versionCode = 5`) — Added `ExclusionMatcher` & `ExclusionRegistry` (`core/storage/ExclusionMatcher.kt`), `SafTreePathResolver` (`core/storage/SafTreePathResolver.kt`), persisted `excluded_folder_paths` in DataStore (`AppPreferencesRepository`), synced globally in `KerfApplication`, enforced across `TrashManager` (with descendant protection), `SortPlanner`, `TreemapViewModel`, `DuplicateScanner`, `WhatsAppScanner`, `SwipePhotoScanner`, and `CacheCleanerViewModel` (both Trash and Shizuku paths); added `CustomSortSource` custom watched folders + Settings **Excluded folders** management UI; added `ExclusionMatcherTest` and expanded `SortPlannerTest`; bumped to `0.5.0` (`changelogs/5.txt`, `full_description.txt`, `README.md`). Verified: `67/67` unit tests, `0` Kotlin warnings, `0` Lint issues, `0` cross-tool imports, `0` `!!`, R8 survival confirmed for `SwipeRoute`, `LeftoverFolderRecord`, `CustomSortSource`, `TrashManifest`, signed `arm64-v8a` `dogfood` APK `2,552,248` bytes (`8e86b12f653c71d3bc4a263b17d346dce44bf33ebd5828f0b71891bfed944f3d`), debug APK `18,677,127` bytes (`ef79a06d148c0d77791cb15e187dac07c1f2ca3077bbf3bab9fd6d0b5932f3ea`), zero forbidden permissions.

## In progress

- None.

## Next up

- Phase 4 (`v0.6.0`): Commit 4.1 (target-size video presets + overshoot retry), Commit 4.2 (trim bar + mute toggle), Commit 4.3 (SAF SD-card EXIF write-back + final clean gate).

## Open questions

- None blocking v0.2.0.

## Architecture decisions

- 2026-12-29: App name set to **Kerf**, package ID `io.github.nrshafi.kerf`, license Apache-2.0, strict F-Droid Main Repo compliance (zero Google Play Services, zero `INTERNET` permission).
- 2026-12-29: Dropped QUANT's Windows desktop layout in favor of a native Android Material 3 Expressive customizable card Hub with reorder, hide/show, start-tool pinning, App Shortcuts, and Quick Settings Tile.
- 2026-12-29: Single `:app` Gradle module with `KerfTool` plugin interface, Navigation 3 (`1.2.2`), one isolated package per tool, and `minSdk = 29` to keep Antigravity remote builds fast while supporting future scaling to 50+ tools.
- 2026-12-29: Native Android media stack (`ImageDecoder`, `ExifInterface 1.4.2`, `Media3 Transformer 1.11.2`) chosen over FFmpeg to keep APK lean and F-Droid builds fast.
- 2026-12-29: Shizuku `UserService` (`13.1.5`) chosen for one-tap system-wide `trimCaches` plus per-app public `Android/data/*/{cache,code_cache}` cleanup; Accessibility UI scraping explicitly excluded.
- 2026-12-29: Committed dev-only keystore (`signing/dev-debug.keystore`) + GitHub Actions `arm64-v8a` APK workflow chosen so mobile dogfood installs upgrade cleanly in place without wiping DataStore or Undo history.
- 2026-12-29: Upgraded `compileSdk` to `37.1` (`release(37) { minorApiLevel = 1 }`) with Gradle `9.6.0`, AGP `9.5.3`, and Kotlin `2.5.0` because Compose `1.13.1` (BOM `2026.12.00`) requires `compileSdk >= 37.1`. `targetSdk` remains `36`.
- 2026-12-29: Used user-local `/home/antigravity/.gradle/init.d/maven-central-mirror.gradle` (outside repo) to route around VM HTTP 429 on `repo1.maven.org` while keeping `settings.gradle.kts` pure `google()` + `mavenCentral()` for F-Droid and CI.
- 2026-12-29: Added `tools:node="remove"` for `android.permission.ACCESS_NETWORK_STATE` (injected transitively by `media3-exoplayer` / `media3-common`) to keep the merged manifest strictly offline.
- 2026-12-29: `SafeFileOps.deleteRecursivelyNoFollow` catches `DirectoryNotEmptyException` and preserves skipped symlinks and their non-empty parent dirs.
- 2026-12-29: Explicitly declared `rikka.shizuku.ShizukuProvider` in `AndroidManifest.xml` after inspecting `dev.rikka.shizuku:provider:13.1.5` AAR manifest (which does not declare the provider automatically).
- 2026-12-29: Enabled `packaging.dex.useLegacyPackaging = true` in `app/build.gradle.kts` to keep the signed `arm64-v8a` debug APK around ~18.4 MB compressed DEX (`2.53 MB` R8 release APK).
- 2026-12-29: Excluded `ExifInterface.TAG_THUMBNAIL_ORIENTATION` from `ExifPrivacyCatalog.thumbnailTags` because it carries `@RestrictTo(LIBRARY)` in `androidx.exifinterface:exifinterface:1.4.2` (triggers Lint `[RestrictedApi]`).
- 2026-12-29 (Phase 2): Replaced `ExifInterface` tag-nulling as the primary JPEG/PNG/WebP stripper with clean-room pure Kotlin `LosslessMetadataScrubber.kt` (avoids Google Issue #263747161 `APP1 > 64KB` truncation, handles XMP/IPTC/COM/Motion Photo trailers, avoids lossy re-encoding PNG/WebP, preserves Orientation & APP14 & optional ICC).
- 2026-12-29 (Phase 2): Extended `PublicCachePathValidator` to scan and clean both `cache/` and `code_cache/` inside `Android/data/<pkg>/` while never touching `files/` or symlinks.
- 2026-12-29 (Phase 2): Used `MediaMetadataRetriever` off-main to probe `METADATA_KEY_HAS_AUDIO` before building HDR-to-SDR `EditedMediaItemSequence` (`withAudioAndVideoFrom` vs `withVideoFrom`) because Media3 `1.11.2` `EditedMediaItemSequence.<init>` sets `forceAudioTrack = true` when `C.TRACK_TYPE_AUDIO` is present, which would otherwise synthesize silent audio tracks on muted videos.

## Verified documentation references

- Jetpack Compose BOM `2026.12.00` (Compose `1.13.1`, Material 3 `1.5.0` stable, requires `compileSdk 37.1` and AGP 9.x; `rememberSliderState` uses `trackRange` parameter): `https://developer.android.com/develop/ui/compose/bom/bom-mapping` and `https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler`
- Android Gradle Plugin `9.5.3` built-in Kotlin & `minorApiLevel` DSL: `https://developer.android.com/build/releases/agp-9-5-0-release-notes` and `https://developer.android.com/build/releases/agp-9-0-0-release-notes`
- AndroidX Navigation 3 `1.2.2` stable (`navigation3-runtime`, `navigation3-ui`, `predictivePopTransitionSpec` verified via `javap`): `https://developer.android.com/jetpack/androidx/releases/navigation3`
- AndroidX Media3 Transformer `1.11.2` stable (`Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL`, `EditedMediaItemSequence.withAudioAndVideoFrom` / `withVideoFrom` verified via `javap`): `https://developer.android.com/jetpack/androidx/releases/media3` and `https://developer.android.com/media/media3/transformer/getting-started`
- WebP Container Specification (RFC 9649 `VP8X` chunk flags `I=0x20`, `L=0x10`, `E=0x08`, `X=0x04`, `A=0x02`): `https://developers.google.com/speed/webp/docs/riff_container`
- AndroidX DataStore `1.3.0` stable (`datastore-preferences`): `https://developer.android.com/jetpack/androidx/releases/datastore`
- AndroidX ExifInterface `1.4.2` stable: `https://developer.android.com/jetpack/androidx/releases/exifinterface`
- Shizuku API and Provider `13.1.5` (`UserService`, `destroy() = 16777114`, `constructor(context: Context)`): `https://github.com/RikkaApps/Shizuku-API`
- GitHub Actions Node-24-native versions in `.github/workflows/android-ci.yml`: `actions/checkout@v7` (`v7.0.1`), `actions/setup-java@v6` (`v6.3.0`), `gradle/actions/setup-gradle@v6` (`v6.5.0`), `actions/upload-artifact@v7` (`v7.0.2`).

## Session notes

- v0.2.0 signed `arm64-v8a` debug APK path: `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` (`18,376,602` bytes, SHA-256 `bbc56520105fb54b44b1dd0d3b403d228c5a925e506e97e8026d22872eca6c53`, V2 cert `CN=Kerf Dev Debug, OU=Dev, O=Kerf, C=BD`, cert SHA-256 `e5a69329ac578ba919451f041d461325ef32b760aed75532475fe4d5d3a61415`).
- v0.2.0 unsigned release APK path: `app/build/outputs/apk/release/app-release-unsigned.apk` (`2,525,520` bytes, SHA-256 `8e8cded684739a59e633405eefbf9590cc5839c4b26ba43969b5869d4116ce87`).
- Note: Device-side smoke testing on Android 14 to 16 hardware (runtime permission dialogs, HDR-to-SDR OpenGL tone mapping, Media3 WebM VP9 hardware encoder fallback, Shizuku/Sui `UserService` IPC) was not executed inside this headless container.
