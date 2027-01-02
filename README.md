# Kerf

Offline, open-source Android file, storage, media, EXIF, and cache toolkit built with **Material 3 Expressive** and **Navigation 3**.

## Principles

- **100% offline**: Zero `android.permission.INTERNET`, zero ads, zero telemetry, zero accounts.
- **100% FOSS**: Built exclusively from verified Apache/BSD/MIT libraries on Google Maven and Maven Central. No Google Play Services, Firebase, ML Kit, or Play Billing.
- **Non-destructive by default**: Dry-run previews, explicit delete confirmations, atomic Undo history, and safe output folders (`Pictures/Kerf`, `Movies/Kerf`, `Music/Kerf`).
- **Modular plugin architecture**: Single `:app` module with isolated `tools/<name>` packages registered through `ToolRegistry`.

## Tools (v0.11.0 — 34 Offline Tools)

1. **Storage treemap**: Off-main-thread scanner using real allocated disk blocks via `Os.lstat` (`st_blocks * 512` with inline zero-block fallback, `(st_dev, st_ino)` hardlink deduplication, never follows symlinks) with interactive squarified treemap Canvas, breadcrumb drill-down, **Largest files** tab, category breakdown bar, search & 4 sort orders, proportional row size bars, Share/Copy path actions, skipped-entry details dialog, FileProvider preview, cross-tool handoffs, and confirmed **Move to Trash** (protected by global Excluded folders).
2. **Auto-sorter**: Organizes `/storage/emulated/0/Download`, `/storage/emulated/0/Pictures/Screenshots`, and user-added custom watched folders (via SAF folder picker or relative path) with customizable extension and keyword (`nameContains`) rules (add/edit/delete), dry-run preview with scrollable destination buckets and Select all/Clear, collision-safe naming, throttled persistent Undo journal (last 25 batches), Treemap handoff, and Quick Settings Tile.
3. **Media & EXIF**: Clean-room pure Kotlin streaming binary lossless metadata scrubbers (`LosslessMetadataScrubber` and `IsoBmffMetadataScrubber`) with bounded ~16 KB buffers for JPEG, PNG, WebP, HEIC/HEIF/AVIF, and MP4/MOV/M4V/3GP/M4A, **Edit / Shift** mode tab (single-image EXIF/GPS editor with one-tap Clear GPS + signed/fixed batch date-time shifter with `before -> after` previews), **SAF SD-card write-back** for writable `externalstorage.documents` images, `ImageDecoder` conversion, `Media3 Transformer` video/audio conversion with optional HDR-to-SDR tone mapping, approximate target-size video presets (`~8 MB`, `~25 MB`, `~50 MB`) with overshoot **Retry smaller**, video trim `RangeSlider`, one-tap **Mute audio** toggle, Share Sheet intake, and one-tap **Share cleaned** / **Open folder** on completion.
4. **Cache & leftovers**: Optional Shizuku / Sui (`uid 0`) `UserService` integration for system-wide `pm trim-caches` and per-app `/storage/emulated/0/Android/data/*/{cache,code_cache}` cleanup, plus uninstalled-app leftover detection across `Android/media`, `Android/obb`, `Android/data`, and top-level folders (usable without Shizuku for accessible scopes, showing explicit blocked-path notices, labeling uncertain matches, and never preselecting anything).
5. **Trash**: App-managed same-volume Trash (`.KerfTrash/items/<uuid>/`, hidden from gallery apps with `.nomedia`), non-overwriting restore (`name (1).ext` on collision), Trash size summary, confirmed permanent delete / Empty Trash, Treemap handoff, and 30-day auto-purge when Kerf opens.
6. **Duplicate finder**: 3-stage offline pipeline (exact size → partial 8 KB head/tail hash → full streaming SHA-256), symlink/Trash/hardlink/exclusion safety, **Keep oldest** / **Keep newest** presets, strict keep-at-least-one guard, and Trash deletion.
7. **WhatsApp cleanup**: Covers modern and legacy **WhatsApp** and **WhatsApp Business** media folders, grouped by **Sent copies**, **Large videos** (5/10/25/50 MB), **Voice notes**, and **By age** buckets. Nothing is preselected; `.nomedia` files are preserved; deletions move to Trash.
8. **Swipe photo review**: Offline gesture triage (**Swipe left** to stage for Trash, **Swipe right** to keep) with Undo and a confirm-before-move summary screen routing confirmed items to Trash.
9. **URL sanitizer**: Rule-driven offline `ACTION_SEND text/plain` Share Sheet and clipboard cleaner with path-scoped allowlists and rotating-token heuristics (X `EC=`/`WB=`/`a=`/`t=`/`s=`, Instagram `srtk`/`stkn`/`igsi`/`igsh`, Threads `xmt`/`slof`), expanded redirect unwrappers, `#Echobox=` fragment stripping, bare social URLs, removal reasons, `Strip all params` mode, and tappable kept-parameter chips.
10. **File locker**: Local streaming chunked AES-256-GCM encryption and unlock with `PBKDF2WithHmacSHA256` (210,000 iterations) built purely on JDK crypto APIs, portable `.kerfvault` files in `Documents/KerfVault`, and SAF fallback.
11. **Empty sweeper**: Bottom-up symlink-safe scanner reporting top-most empty folder trees and 0-byte orphan files while preserving `.nomedia`/`.keep`/`.gitkeep`, `.KerfTrash`, and excluded folders; deletions move to Trash.
12. **APK manager**: Scans `Download`, `Documents`, and `Android/media` for stale/already-installed APKs (Trash delete), exports installed base APKs or split-APK `.zip` bundles to `Documents/KerfAPKs/`, and hands off directly to App Inspector and Checksum Inspector.
13. **Batch renamer**: Prefix/suffix, literal or regex find/replace, case transforms, `{n}`/`{00n}` counters, `{date}` tokens, live diff preview with conflict blocking, 2-phase cycle-safe swap execution, and atomic 20-batch Undo journal.
14. **ZIP studio**: Inspects ZIP entries without extracting, validates Zip-Slip traversal paths with a 2 GB bomb guard, extracts selected or all entries safely, and creates ZIP archives (`Normal` / `Store`).
15. **Images to PDF**: Multi-image picker with page reordering, A4 / Letter / Fit-image presets, margin options, JPEG quality slider, native `PdfDocument` generation, and one-tap Open/Share.
16. **PDF to PNG**: Native `PdfRenderer` exporter with custom page ranges (`1-3, 5`), opaque white backing, 4096 px side cap, and `1x`/`2x`/`3x` scale options.
17. **Privacy redactor**: Interactive drag-to-redact image overlay (`Solid black`, `Pixelate`, `Blur`) exporting a clean EXIF-free PNG copy without modifying the original, with one-tap Export to PDF handoff.
18. **Checksum inspector**: Single-pass streaming `SHA-256`, `SHA-512`, `SHA-1`, `MD5`, and `CRC-32`, instant hash verifier, and 64-byte magic-byte file type detection flagging extension mismatches.
19. **Data formatter**: Clean-room JSON, XML (tag-balanced with CDATA/comments/line:col errors), and RFC 4180 CSV pretty-printer, minifier, validator, and CSV → JSON converter.
20. **Encoder & JWT**: Base64 (standard/URL-safe/no-padding), RFC 3986 URL (`%20`/`+`), Hex (`AA BB` spaced), and offline JWT header/payload/expiry inspector.
21. **Age radar**: Finds large untouched files by configurable MB (`10/25/50/100/250`) and age (`30/90/180/365` days) thresholds with category filters, `Size × Age` impact sort, symlink/hardlink safety, detail-sheet handoffs, and Trash deletion.
22. **`.nomedia` manager**: Scans media folders and safely toggles `.nomedia` markers (plus SAF folder picker to hide new folders) while protecting storage root, `.KerfTrash`, `Documents/KerfVault`, `Android/data`, `Android/obb`, symlinks, and oversized files.
23. **Folder diff**: Compares two local folders recursively (`Fast size+time` or `Deep SHA-256`) reporting `Added`, `Removed`, `Modified`, and `Identical` files with Copy/Share text reports.
24. **Near-duplicate photos**: Software-decoded `9×8` 64-bit dHash perceptual clustering (`Strict ≤4`, `Balanced ≤8`, `Loose ≤12`) with **Keep best** / **Keep newest** presets, strict keep-at-least-one guard, and Trash deletion.
25. **Image stitcher**: EXIF-orientation-aware vertical/horizontal screenshot and photo stitcher with width/height alignment, gap/padding/background presets, PNG/JPEG export, dimension/32 MP safety caps, and handoffs to Privacy Redactor / Media & EXIF.
26. **Frame grabber**: Native `MediaMetadataRetriever` video scrubber with fine nudges (`-1s`/`-100ms`/`+100ms`/`+1s`) exporting exact full-resolution lossless PNG stills to `Pictures/Kerf/` with handoffs to Privacy Redactor / Media & EXIF.
27. **Markdown to PDF**: Clean-room Markdown parser with Edit/Preview tabs, conservative line wrapping/pagination, and native `PdfDocument` export (`A4`/`Letter`, `Compact`/`Standard`/`Large`, page footers) to `Documents/KerfPDF/`.
28. **Text diff**: O(N) prefix/suffix-trimmed LCS line diff (with OOM-safe linear fallback), ignore case/spaces, changes-only view, file loading, and Copy/Share unified diff.
29. **Regex tester**: Live match highlighting, capture-group table, `i`/`m`/`s` flags, built-in presets, zero-length safety, 500-match cap, syntax error index reporting, and replace preview.
30. **App inspector**: Local `PackageManager` auditor showing SDKs, debuggable/backup flags, splits, dangerous permissions (granted/denied), unguarded exported components, and SHA-256 signing certs with Copy/Share report.
31. **Counter**: Clean-room tally and habit counter with atomic `counters_v1.json` persistence, 1,000-event history log, lazy daily/weekly/monthly auto-reset, analytics (Today/Yesterday/7d/30d/max/min/streak + Canvas bar chart), lossless JSON & permissive RFC 4180 / `gentlecat/counter` CSV import/export, Board & Focus modes (`CircularWavyProgressIndicator`, immersive tap, swipe gestures, lock, stay-awake, haptics, lifecycle-scoped volume-key counting, undo/redo), and a lean native `AppWidgetProvider` + `RemoteViews` home widget.
32. **Torch & light**: Hardware rear LED torch (API 33+ variable strength via `turnOnTorchWithStrengthLevel`, API 29–32 fallback, `TorchCallback` sync, zero `CAMERA`/`WRITE_SETTINGS`), `1800K–9000K` Planckian Kelvin screen light with HSV picker, favorites, candle/beacon ambient, and full-screen immersive overlay, strobe (`10–600 BPM` / `0.5–20 Hz` + duty cycle + `>3 Hz` per-session photosensitive warning), ITU Morse/SOS with live symbol highlight, auto-off & low-battery cutoff, DataStore defaults, and two Quick Settings Tiles (`Kerf Torch`, `Screen Light`).
33. **Auto clicker**: Strictly **Shizuku-only** (`0` `BIND_ACCESSIBILITY_SERVICE`, `0` `SYSTEM_ALERT_WINDOW` — sideload-friendly with Play Protect) with interactive drag-and-drop phone-aspect visual target canvas, live Shizuku `screencap -p` backdrop capture (+ Gallery screenshot picker fallback), 6 one-tap starter templates, per-profile Target App auto-launch, human-friendly units/presets (`ms`/`sec`/`min` + `<50 ms` shell-overhead note), D-pad fine nudging, live humanization scatter preview, animated sequence preview, cooperative non-overlapping `ClickScheduler`, screen-off & in-app Volume Down stops, SAF JSON profiles, and API 33+ one-tap Quick Settings stop tile pinning.
34. **Device info**: Clean-room offline hardware & codec inspector requiring zero new permissions — SoC/CPU clocks (with graceful SELinux sysfs fallback), live RAM & internal storage, live battery telemetry (`ACTION_BATTERY_CHANGED` active-only), display resolution/dp/DPI/refresh rates/HDR/wide-color gamut, all sensors + expandable live monitor, `MediaCodecList` hardware/software matrix (`H.264`, `HEVC`, `VP9`, `AV1`, `AAC`, `Opus`), and Copy/Share plain-text spec report.

## Permissions

- `MANAGE_EXTERNAL_STORAGE`: Optional, requested contextually inside storage tools (**Storage treemap**, **Auto-sorter**, **Trash**, **Duplicate finder**, **WhatsApp cleanup**, **Swipe photo review**, **Empty sweeper**, **APK manager**, **Batch renamer**, **Age radar**, **`.nomedia` manager**, **Folder diff**, **Near-duplicate photos**, and optionally **File locker**).
- `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` / `READ_MEDIA_AUDIO` (API 33+), `READ_MEDIA_VISUAL_USER_SELECTED` (API 34+ Selected Photos Access), and `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`): Graceful fallback for **Media & EXIF** when All Files Access is not granted.
- `QUERY_ALL_PACKAGES`: Used strictly locally to resolve human-readable app labels, icons, install state, and manifest audits in **Cache & leftovers**, **APK manager**, **App inspector**, and **Auto clicker** target-app picker. Kerf has no `INTERNET` permission and never transmits data off-device.
- `VIBRATE`: Tactile haptics for **Counter** ticks/milestones and **Torch & light** Morse signaling.
- `<uses-feature android:name="android.hardware.camera.flash" android:required="false" />`: Optional rear flash hardware via `CameraManager` torch mode with zero `CAMERA` or `WRITE_SETTINGS` permissions.
- Optional **Shizuku / Sui** runtime permission (`moe.shizuku.manager.permission.API_V23`): Requested strictly inside **Cache & leftovers** and **Auto clicker** (shell input injection & validated cache-only `screencap -p` backdrop capture).
- **Explicitly absent (enforced in CI & live Settings audit)**: `INTERNET`, `ACCESS_NETWORK_STATE`, `BIND_ACCESSIBILITY_SERVICE`, `CAMERA`, `WRITE_SETTINGS`, `FOREGROUND_SERVICE`, `SYSTEM_ALERT_WINDOW` (transitive `ACCESS_NETWORK_STATE` from Media3 is stripped via `tools:node="remove"`).

## Platform entry points & Settings

- **Opaque transitions & Dark/OLED polish**: Matched light/night `windowBackground`, synchronized `enableEdgeToEdge(SystemBarStyle)` and `decorView` background with `KerfTheme`, opaque `Surface` wrapper, explicit `Scaffold` backgrounds, and edge-to-edge slide transitions without translucent ghosting or white bar bleed.
- **Hub v2 & Cross-Tool Handoffs**: Keyword-ranked inline search (`prefix > contains > keyword > summary`), category `FilterChip`s (`All`, `Storage`, `Media`, `Documents`, `Text`, `System`, `Utilities`), **Pinned & Recent** quick-launch row, **Grid / Compact list** density toggle, and isolated `ToolHandoff` pipelines connecting 8 emitting tools directly to target workflows.
- **Unified Backup, Self-Test & Permission Audit (Settings)**: Versioned `kerf_backup_v1.json` export/import via SAF (dry-run item counts + `Merge` / `Replace`; excludes `.kerfvault`, `.KerfTrash`, and crash logs), on-device hardware self-test (`Os.lstat`, `FileProvider`, `MediaCodecList`, rear torch, Shizuku, Auto Clicker safety, live 7-permission audit) with `"Copy QA report"`, and an `"Offline verified: 0 network permissions"` transparency panel.
- **Predictive back**: `android:enableOnBackInvokedCallback="true"` with Navigation 3 `predictivePopTransitionSpec` and duplicate-route guards.
- **App Shortcuts**: Static (`res/xml/shortcuts.xml`) and dynamically synced (`ShortcutSyncHelper` with `reportShortcutUsed` tracking) launcher shortcuts.
- **Home Screen Widget**: Native `AppWidgetProvider` + `RemoteViews` **Counter** widget (`CounterAppWidgetProvider`, `CounterWidgetConfigActivity`) with off-main `goAsync()` updates and day/night semantic colors.
- **Quick Settings Tiles**: `QuickSortTileService` (**Auto-sorter** dry-run preview), `KerfTorchTileService` (**Kerf Torch** direct LED toggle at saved strength), `KerfScreenLightTileService` (**Screen Light** full-screen launch), and `KerfAutoClickerTileService` (**Auto clicker** start/stop tile with API 33+ one-tap pinning).
- **Share Sheet**: `ACTION_SEND` and `ACTION_SEND_MULTIPLE` filters (`image/*`, `video/*`, `audio/*`) open **Media & EXIF** with safe non-destructive copy defaults (`overwriteOriginal = false`), and `ACTION_SEND` (`text/plain`) opens **URL sanitizer** (media+caption shares still route to **Media & EXIF**).

## Installation (Obtainium & F-Droid)

- **Obtainium (GitHub Releases)**: Add `https://github.com/nrshafi/Kerf` as a source in Obtainium. Enable *Include prereleases* to track `*-dogfood` tags (signed with `signing/dev-debug.keystore` so builds upgrade in place). Choose the `arm64-v8a` APK asset (or `universal` if unsure).
- **F-Droid compliance**: Fastlane metadata under `fastlane/metadata/android/en-US/`, reproducible pure `google()` + `mavenCentral()` dependencies, `dependenciesInfo` disabled in APKs, and zero forbidden permissions or proprietary SDKs.

## Building

Requires JDK 21 and Android SDK 37.1 (`platforms;android-37.1`, `build-tools;37.0.0`, `build-tools;36.0.0`).

```bash
./gradlew clean testDebugUnitTest lintDebug assembleDogfood -PkerfArm64Only=true
```

Verified v0.11.0 (`versionCode = 12`) build metrics:
- Unit tests: `195/195` passed (`0` failures, `0` errors, `0` skipped) across `60` test files
- Kotlin compiler warnings: `0` (debug, dogfood, and release); Android Lint: `0` errors, `0` warnings, `0` hints
- R8 survival audit: `14/14` key route, handoff, backup, EXIF, device info, widget, tile, runner, and Shizuku symbols kept verbatim; `0` `!!`, `0` cross-tool imports, `0` `core->tools` imports
- Forbidden permissions (all 7: `INTERNET`, `ACCESS_NETWORK_STATE`, `BIND_ACCESSIBILITY_SERVICE`, `CAMERA`, `WRITE_SETTINGS`, `FOREGROUND_SERVICE`, `SYSTEM_ALERT_WINDOW`): strictly absent in both merged manifests and `aapt2 dump permissions` (`has_accessibility_component = False`)
- Signed R8-minified `arm64-v8a` dogfood APK (`app/build/outputs/apk/dogfood/app-arm64-v8a-dogfood.apk`): `3,437,000` bytes (~3.44 MB), SHA-256 `abaa2112f8b2c199eb7ab9d746dda2ee6c7eaa1d594e347a4de8fbad3c118a65` (V2 cert `CN=Kerf Dev Debug`, SHA-256 `e5a69329ac578ba919451f041d461325ef32b760aed75532475fe4d5d3a61415`)
- Unsigned R8 `arm64-v8a` release APK (`app/build/outputs/apk/release/app-arm64-v8a-release-unsigned.apk`): `3,432,904` bytes (~3.43 MB), SHA-256 `1bf402b9a6503d2eca61513b115801db7df2ccd676824fb9083c7befa1db5975`

Dogfood builds are R8-minified and signed with the publicly documented dev-only key in `signing/dev-debug.keystore` (with no `applicationIdSuffix`) so installs upgrade cleanly in place without wiping DataStore or Undo history. See `signing/README.md` for details.

## Known limitations

- **Cache cleaner scope**: No root `/data/data` private cache cleaning and no Accessibility UI automation by design; public cleaning covers `Android/data/*/{cache,code_cache}` plus `pm trim-caches` via Shizuku/Sui.
- **Lossless ISO BMFF scope**: `IsoBmffMetadataScrubber` covers JPEG, PNG, WebP, HEIC/HEIF/AVIF, and MP4/MOV/M4V/3GP/M4A losslessly, but rejects `iloc` construction method `2` (item-offset), overlapping/corrupt extents, and WebM/MKV containers (use transcode mode for WebM/MKV).
- **File locker passphrases**: Passphrases are never stored or recoverable by design; losing the passphrase permanently prevents decrypting a `.kerfvault` file.
- **Hardware bitrate targeting**: Android `MediaCodec` bitrate targeting for `~8 MB` / `~25 MB` / `~50 MB` presets is approximate; OEM encoders may overshoot slightly, so use **Retry smaller** when offered.
- **Video codecs & device testing**: Media3 WebM VP9 / Opus export depends on device encoders/muxers; automated verification runs in headless JVM/CI without physical Android 14–16 hardware testing.
- **Filesystem paths**: Non-UTF-8 raw Linux filenames remain unhandled by `java.nio.file`.

## License

Apache License 2.0 — see [LICENSE](LICENSE).
