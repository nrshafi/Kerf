# Kerf

## Overview

Kerf is a free, open-source, 100% offline Android file and media utility toolkit built with Kotlin, Jetpack Compose, and Material 3 Expressive. It gives Android power users and everyday users a fast, modular hub of focused storage, sorting, media conversion, metadata scrubbing, and cache-cleaning tools without cloud uploads, trackers, ads, or proprietary Google Play Services dependencies. Kerf is designed first for personal daily dogfooding and later for public distribution via GitHub Releases and the F-Droid Main Repo under the Apache-2.0 license.

## Project type and target platforms

- Type. Native Android utility application with a modular plugin-style tool architecture.
- Target platforms. Android 10+ (`minSdk = 29`, `targetSdk = 36` or `37`, `compileSdk = 37`), primary binary ABI `arm64-v8a` for mobile dogfooding and CI artifacts (universal APK optional for F-Droid release builds).
- Distribution. GitHub Releases (`arm64-v8a` APK) and F-Droid Main Repo (100% FOSS, reproducible builds). Completely free with no paid tiers; an optional donation link may be added later only if the app gains adoption.

## Goals

1. Ship a polished, daily-usable v1 APK containing the customizable Material 3 Expressive Hub, Settings, and 4 complete offline tools built autonomously over a 5-day mobile sprint (Units 1 through 6). *(Expanded through **v0.11.0** to **34 offline FOSS tools**, including EXIF Editor & Batch Date-Time Shifter, Device & Hardware Info, cross-tool handoffs, Hub v2, unified local backup/restore, hardware self-test, and a visual Shizuku-only Auto Clicker with zero `BIND_ACCESSIBILITY_SERVICE` or `SYSTEM_ALERT_WINDOW`.)*
2. Keep the installed `arm64-v8a` APK lean (target 10 to 15 MB) by relying on native Android APIs (`java.nio.file`, `ImageDecoder`, `ExifInterface`, `Media3 Transformer`) instead of heavy native binaries like FFmpeg.
3. Maintain strict F-Droid Main Repo compliance and Apache-2.0 clean-room licensing from commit 1, with zero proprietary binaries or GPL-derived code.
4. Establish a clean `KerfTool` plugin contract and single-module package isolation so Kerf scales cleanly from 4 tools in v1 to 50+ tools in future releases without refactoring the shell.
5. Guarantee safe in-place APK upgrades during dogfooding via a committed dev-only debug keystore and automated GitHub Actions CI builds.

## Core user flow

1. User launches Kerf and lands on the customizable Hub (or straight into a pinned default start tool if configured in Settings).
2. On the Hub, user sees expressive cards for enabled tools, can reorder or hide tools in Edit mode, tap a tool card, or launch tools via Android App Shortcuts, Quick Settings Tile (Auto-Sorter), or Android Share Sheet (Media Converter and EXIF Stripper).
3. Inside a tool that needs broad filesystem access (Treemap or Auto-Sorter), Kerf checks `Environment.isExternalStorageManager()` and presents a clean, non-blocking M3 Expressive permission banner directing the user to Android's All Files Access toggle if not yet granted.
4. For destructive or file-moving actions (Treemap delete, Auto-Sorter move, Media overwrite, Shizuku cache cleanup), Kerf previews impact first or defaults to non-destructive output/Undo so user files are never silently lost.
5. Tool operations run off the main thread with live progress indicators, clear byte-savings or item-count summaries, and immediate recovery actions (such as Auto-Sorter Undo).

## Features

### Expressive shell and platform entry points

- Customizable Hub displaying enabled `KerfTool` cards with reorder (move up/down or drag), hide/show visibility toggles, category labels, and pin-as-start-tool support persisted in DataStore.
- Dynamic Color theme (Android 12+) with fallback geometric palette, Light/Dark/System mode selector, and an OLED pure-black dark mode toggle.
- Android App Shortcuts (`shortcuts.xml` + dynamic pinned shortcuts) for jumping straight into v1 tools.
- Settings screen with appearance controls, default output folder summary, permissions/Shizuku status panel, local crash-log viewer/export, About section (Apache-2.0 license notice), and an optional placeholder toggle for future donation info (disabled by default in v1).

### Tool 1: Storage space treemap

- Fast recursive storage scanner over `/storage/emulated/0` using `java.nio.file.Files.walkFileTree` on `Dispatchers.IO` (skipping symbolic links to prevent loops).
- Interactive squarified Canvas treemap showing proportional directory/file tiles with tap-to-drill-down navigation, breadcrumb trail, and synchronized sorted item list below.
- File actions including open via `FileProvider` intent, inspect path/size/modified timestamp, and delete with an explicit confirmation dialog showing exact file size and path.

### Tool 2: Downloads and Screenshots auto-sorter

- Rule-based organizer targeting `/storage/emulated/0/Download` and `/storage/emulated/0/Pictures/Screenshots` with built-in customizable rules (file extension categories like Documents, Archives, APKs, Audio, Video, Images; filename prefixes; optional `YYYY-MM` date subfolders).
- Mandatory dry-run preview sheet showing exact source-to-destination move count and itemized paths before any file moves.
- Persistent atomic Undo journal (JSON stored in app-private storage) recording every batch run so the user can revert the most recent or any recent sort batch in one tap, handling name conflicts safely.
- Android Quick Settings Tile (`TileService`) to trigger the Auto-Sorter flow (launching directly into the dry-run preview or one-tap sort confirmation) with zero background battery drain.

### Tool 3: Offline media converter and EXIF stripper

- Image pipeline powered by Android `ImageDecoder` and `ExifInterface`. Strip EXIF/GPS/camera metadata from JPEG/PNG/WebP and convert between JPEG, PNG, and WebP with quality slider (10 to 100) and optional max-dimension downscaling.
- Video and audio pipeline powered by `Media3 Transformer`. Convert or re-encode video/audio to MP4 (H.264/HEVC + AAC), WebM (VP9/VP8 + Opus when supported by device encoder), or extract/convert audio to AAC (`.m4a`) or Opus (`.ogg`/`.webm`), showing live progress and before/after byte delta.
- Non-destructive output by default, writing processed files to `/storage/emulated/0/Pictures/Kerf` (images), `/storage/emulated/0/Movies/Kerf` (videos), or `/storage/emulated/0/Music/Kerf` (audio) and registering via `MediaScannerConnection`, paired with an explicit opt-in "Overwrite original" toggle (off by default, disabled for format changes where extensions differ unless confirmed).
- Android Share Sheet integration (`ACTION_SEND` and `ACTION_SEND_MULTIPLE` for `image/*`, `video/*`, `audio/*`) launching directly into the Media Converter pre-loaded with shared URIs.

### Tool 4: Optional Shizuku app cache cleaner

- Graceful optional integration with Shizuku (`dev.rikka.shizuku` 13.1.5) via an AIDL `UserService` running at shell (`uid 2000`) privilege.
- When Shizuku is not installed or not running, displays a clear status card with setup guidance and never crashes or blocks the rest of Kerf.
- One-tap system-wide cache trim invoking Android's shell `pm trim-caches` mechanism (reclaiming reclaimable system/app caches cleanly without Accessibility automation).
- Per-app public cache scanner and cleaner inspecting `/storage/emulated/0/Android/data/<pkg>/cache` via the Shizuku `UserService`, displaying reclaimable bytes per package sorted largest-first with checkbox selection and confirmation before deletion.

## Scope

### In scope (v1)

- Single `:app` Gradle module with `KerfTool` plugin architecture and strict package isolation
- Material 3 Expressive Hub, Navigation 3 routing, Settings, OLED black theme, App Shortcuts
- All 4 v1 offline tools (Treemap, Auto-Sorter + Quick Settings Tile + Undo journal, Media Converter + EXIF Stripper + Share Sheet, Shizuku Cache Cleaner)
- Dev-only committed debug keystore + GitHub Actions CI workflow building signed `arm64-v8a` APKs
- Unit tests for pure domain logic (treemap layout math, sorter rule engine + undo journal, filename/EXIF helpers, plugin registry) and Android Lint passing cleanly
- Apache-2.0 `LICENSE`, `README.md`, and initial F-Droid Fastlane metadata scaffolding

### Out of scope (v1)

- Replicating QUANT's Windows desktop layout, global hotkeys, or desktop visual theme
- Paid Pro unlocks, Google Play Billing, ads, analytics, crash telemetry, or any proprietary Google Play Services / ML Kit / Firebase libraries
- Bundling FFmpeg or other large native C/C++ codec libraries
- Accessibility-based UI scraping for per-app private cache clearing
- Persistent foreground services, WorkManager background polling, or live `FileObserver` watchers
- System-tweak features already covered by apps like Essentials (Dynamic Island, app freezing, system UI mods)
- The 50 future tools cataloged in `specs/roadmap-50-tools.md` (reserved for v2+)

## Constraints and assumptions

- Completely offline runtime. `android.permission.INTERNET` must NOT be declared in `AndroidManifest.xml` in v1.
- 100% FOSS dependencies verifiable from Maven Central and Google Maven (AndroidX) only, satisfying F-Droid Main Repo rules.
- Clean-room Apache-2.0 implementation. Benchmark apps in `specs/benchmark-references.md` serve only as UX and architecture inspiration; zero GPL code may be copied.
- Package ID is `io.github.nrshafi.kerf`.
- Dev-only debug keystore (`signing/dev-debug.keystore`) is intentionally committed for consistent in-place APK upgrades during dogfooding and CI testing; production release signing will use an offline keystore when preparing F-Droid / public releases.

## Success criteria

1. `./gradlew testDebugUnitTest lintDebug assembleDebug` completes with exit code 0 in a clean CI container and produces a signed `arm64-v8a` APK under 15 to 20 MB.
2. Installing a newer CI-built APK over an earlier build upgrades in place without uninstalling or wiping DataStore preferences or the Auto-Sorter Undo journal.
3. User can reorder, hide/show, and pin any of the 4 tools on the Hub, toggle OLED pure-black mode, and launch directly into the pinned start tool.
4. Storage Treemap scans internal storage off the main thread without ANR, renders an interactive squarified treemap with drill-down, and confirms before deleting any file.
5. Auto-Sorter previews exact moves on `Download` and `Pictures/Screenshots`, executes moves cleanly, logs them to the Undo journal, restores every moved file on Undo, and launches from its Quick Settings Tile.
6. Media Converter strips EXIF tags and converts images/videos/audio offline from both in-app picker and Android Share Sheet without touching originals unless the user explicitly enables overwrite.
7. Shizuku Cache Cleaner detects Shizuku presence gracefully without crashing when absent, binds `UserService` when authorized, trims system caches, and lists/cleans per-app public `Android/data/*/cache` directories safely.

## Approved v2 expansion (`v0.4.0`–`v0.5.0`)

Following the completed v1 release and `v0.3.0` hardening pass, six additional offline capabilities are approved (detailed in `specs/v2-tool-specs.md`):

1. **Trash and restore** (`core/storage/TrashManager.kt` + `tools/trash/`): Same-volume `.KerfTrash/` hidden with `.nomedia`, non-overwriting restore, trash size display, confirmed permanent delete, and 30-day auto-purge on app open (no background service). All user-file deletes route here; Shizuku app cache cleanup remains permanent.
2. **Exact duplicate finder** (`tools/duplicates/`): 3-stage pipeline (size → partial 8 KB head/tail hash → full SHA-256) with strict keep-at-least-one guard; deletes route to Trash.
3. **WhatsApp cleanup view** (`tools/whatsapp/`): Covers WhatsApp and WhatsApp Business media folders grouped by sent copies, large videos, voice notes, and age buckets; nothing preselected; deletes route to Trash.
4. **Swipe review for photos** (`tools/swipe/`, Phase 3): Left marks for Trash, right keeps, Undo, confirmed summary before any move.
5. **Leftover folders from uninstalled apps** (Phase 3): Extends detection to `Android/media`, `Android/obb`, and top-level folders with explicit uncertain labels, never preselected, using Shizuku or explicit skip on blocked paths.
6. **Sorter source folders and global exclusions** (Phase 3): Custom Auto-Sorter source folders plus global excluded folders never sorted or deleted by any tool.

No Accessibility Service, no background services, no WorkManager polling, and no `INTERNET` permission are permitted in v2.

## Approved v0.10.0 utility expansion

Following `v0.9.0` (30 tools), three offline FOSS clean-room Apache-2.0 utility tools expand Kerf to **33 tools** (detailed in `specs/v010-utility-tools.md`):

1. **Tool #31 — Counter** (`tools/counter/`): Tally/habit counter replacing `me.tsukanov.counter` (`gentlecat/counter`) and Thing Count with atomic `counters_v1.json` persistence, lazy daily/weekly/monthly auto-reset, 1,000-event log cap, analytics & 7d/30d Canvas bar chart, lossless JSON & `gentlecat/counter` CSV import/export, Board & Focus modes, hardware volume-key counting, and a native `AppWidgetProvider` + `RemoteViews` home widget.
2. **Tool #32 — Torch & light** (`tools/light/`): Rear LED torch (API 33+ variable strength, API 29–32 fallback, `TorchCallback` sync, zero `CAMERA`/`WRITE_SETTINGS`), 1800K–9000K Kelvin screen light with full-screen immersive overlay, strobe (BPM/Hz + duty cycle + `>3 Hz` photosensitive warning), ITU Morse/SOS, ambient modes, auto-off & battery guard, DataStore defaults, and 2 Quick Settings Tiles.
3. **Tool #33 — Auto clicker** (`tools/autoclicker/`): Shizuku-only automation runner (`ShizukuAutoClickerRunner` via `ICacheCleanerService.aidl` shell input injection; zero `BIND_ACCESSIBILITY_SERVICE`, zero `SYSTEM_ALERT_WINDOW`), normalized coordinates with orientation guard, PRNG-injectable `Humanizer`, cooperative non-overlapping `ClickScheduler`, start countdown (`0s`/`3s`/`5s`/`10s`), screen-off & in-app Volume Down stops, step timeline editor, legacy JSON migration, and Quick Settings Tile.

**Permissions invariant restored (`v0.10.1`)**: Zero `BIND_ACCESSIBILITY_SERVICE` anywhere in the merged manifest or APK. `INTERNET`, `ACCESS_NETWORK_STATE`, `BIND_ACCESSIBILITY_SERVICE`, `CAMERA`, `WRITE_SETTINGS`, `FOREGROUND_SERVICE`, and `SYSTEM_ALERT_WINDOW` are all strictly forbidden.
