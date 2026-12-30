# Kerf

Offline, open-source Android file, storage, media, EXIF, and cache toolkit built with **Material 3 Expressive** and **Navigation 3**.

## Principles

- **100% offline**: Zero `android.permission.INTERNET`, zero ads, zero telemetry, zero accounts.
- **100% FOSS**: Built exclusively from verified Apache/BSD/MIT libraries on Google Maven and Maven Central. No Google Play Services, Firebase, ML Kit, or Play Billing.
- **Non-destructive by default**: Dry-run previews, explicit delete confirmations, atomic Undo history, and safe output folders (`Pictures/Kerf`, `Movies/Kerf`, `Music/Kerf`).
- **Modular plugin architecture**: Single `:app` module with isolated `tools/<name>` packages registered through `ToolRegistry`.

## Tools (v0.8.0 — 20 Offline Tools)

1. **Storage treemap**: Off-main-thread scanner using real allocated disk blocks via `Os.lstat` (`st_blocks * 512` with inline zero-block fallback, `(st_dev, st_ino)` hardlink deduplication, never follows symlinks) with interactive squarified treemap Canvas, breadcrumb drill-down, **Largest files** tab, category breakdown bar, search & 4 sort orders, proportional row size bars, Share/Copy path actions, skipped-entry details dialog, FileProvider preview, and confirmed **Move to Trash** (protected by global Excluded folders).
2. **Auto-sorter**: Organizes `/storage/emulated/0/Download`, `/storage/emulated/0/Pictures/Screenshots`, and user-added custom watched folders (via SAF folder picker or relative path) with customizable extension and keyword (`nameContains`) rules (add/edit/delete), dry-run preview with scrollable destination buckets and Select all/Clear, collision-safe naming, throttled persistent Undo journal (last 25 batches), and Quick Settings Tile.
3. **Media & EXIF**: Clean-room pure Kotlin streaming binary lossless metadata scrubbers (`LosslessMetadataScrubber` and `IsoBmffMetadataScrubber`) with bounded ~16 KB buffers for JPEG, PNG, WebP, HEIC/HEIF/AVIF, and MP4/MOV/M4V/3GP/M4A, plus **SAF SD-card write-back** for writable `externalstorage.documents` images, `ImageDecoder` conversion, `Media3 Transformer` video/audio conversion with optional HDR-to-SDR tone mapping, approximate target-size video presets (`~8 MB`, `~25 MB`, `~50 MB`) with overshoot **Retry smaller**, video trim `RangeSlider`, one-tap **Mute audio** toggle, Share Sheet intake, and one-tap **Share cleaned** / **Open folder** on completion.
4. **Cache & leftovers**: Optional Shizuku / Sui (`uid 0`) `UserService` integration for system-wide `pm trim-caches` and per-app `/storage/emulated/0/Android/data/*/{cache,code_cache}` cleanup, plus uninstalled-app leftover detection across `Android/media`, `Android/obb`, `Android/data`, and top-level folders (usable without Shizuku for accessible scopes, showing explicit blocked-path notices, labeling uncertain matches, and never preselecting anything).
5. **Trash**: App-managed same-volume Trash (`.KerfTrash/items/<uuid>/`, hidden from gallery apps with `.nomedia`), non-overwriting restore (`name (1).ext` on collision), Trash size summary, confirmed permanent delete / Empty Trash, and 30-day auto-purge when Kerf opens.
6. **Duplicate finder**: 3-stage offline pipeline (exact size → partial 8 KB head/tail hash → full streaming SHA-256), symlink/Trash/hardlink/exclusion safety, **Keep oldest** / **Keep newest** presets, strict keep-at-least-one guard, and Trash deletion.
7. **WhatsApp cleanup**: Covers modern and legacy **WhatsApp** and **WhatsApp Business** media folders, grouped by **Sent copies**, **Large videos** (5/10/25/50 MB), **Voice notes**, and **By age** buckets. Nothing is preselected; `.nomedia` files are preserved; deletions move to Trash.
8. **Swipe photo review**: Offline gesture triage (**Swipe left** to stage for Trash, **Swipe right** to keep) with Undo and a confirm-before-move summary screen routing confirmed items to Trash.
9. **URL sanitizer**: Offline `ACTION_SEND text/plain` Share Sheet and clipboard cleaner stripping tracking query parameters (`utm_*`, `fbclid`, `gclid`, `si`, `igsh`, `spm`, Amazon `/ref=`) and unwrapping redirect wrappers.
10. **File locker**: Local streaming chunked AES-256-GCM encryption and unlock with `PBKDF2WithHmacSHA256` (210,000 iterations) built purely on JDK crypto APIs, portable `.kerfvault` files in `Documents/KerfVault`, and SAF fallback.
11. **Empty sweeper**: Bottom-up symlink-safe scanner reporting top-most empty folder trees and 0-byte orphan files while preserving `.nomedia`/`.keep`/`.gitkeep`, `.KerfTrash`, and excluded folders; deletions move to Trash.
12. **APK manager**: Scans `Download`, `Documents`, and `Android/media` for stale/already-installed APKs (Trash delete) and exports installed base APKs or split-APK `.zip` bundles to `Documents/KerfAPKs/`.
13. **Batch renamer**: Prefix/suffix, literal or regex find/replace, case transforms, `{n}`/`{00n}` counters, `{date}` tokens, live diff preview with conflict blocking, 2-phase cycle-safe swap execution, and atomic 20-batch Undo journal.
14. **ZIP studio**: Inspects ZIP entries without extracting, validates Zip-Slip traversal paths with a 2 GB bomb guard, extracts selected or all entries safely, and creates ZIP archives (`Normal` / `Store`).
15. **Images to PDF**: Multi-image picker with page reordering, A4 / Letter / Fit-image presets, margin options, JPEG quality slider, native `PdfDocument` generation, and one-tap Open/Share.
16. **PDF to PNG**: Native `PdfRenderer` exporter with custom page ranges (`1-3, 5`), opaque white backing, 4096 px side cap, and `1x`/`2x`/`3x` scale options.
17. **Privacy redactor**: Interactive drag-to-redact image overlay (`Solid black`, `Pixelate`, `Blur`) exporting a clean EXIF-free PNG copy without modifying the original.
18. **Checksum inspector**: Single-pass streaming `SHA-256`, `SHA-512`, `SHA-1`, `MD5`, and `CRC-32`, instant hash verifier, and 64-byte magic-byte file type detection flagging extension mismatches.
19. **Data formatter**: Clean-room JSON, XML (tag-balanced with CDATA/comments/line:col errors), and RFC 4180 CSV pretty-printer, minifier, validator, and CSV → JSON converter.
20. **Encoder & JWT**: Base64 (standard/URL-safe/no-padding), RFC 3986 URL (`%20`/`+`), Hex (`AA BB` spaced), and offline JWT header/payload/expiry inspector.

## Permissions

- `MANAGE_EXTERNAL_STORAGE`: Optional, requested contextually inside storage tools (**Storage treemap**, **Auto-sorter**, **Trash**, **Duplicate finder**, **WhatsApp cleanup**, **Swipe photo review**, **Empty sweeper**, **APK manager**, **Batch renamer**, and optionally **File locker**).
- `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` / `READ_MEDIA_AUDIO` (API 33+), `READ_MEDIA_VISUAL_USER_SELECTED` (API 34+ Selected Photos Access), and `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`): Graceful fallback for **Media & EXIF** when All Files Access is not granted.
- `QUERY_ALL_PACKAGES`: Used strictly locally to resolve human-readable app labels, icons, and install state in **Cache & leftovers** and **APK manager**. Kerf has no `INTERNET` permission and never transmits data off-device.
- Optional **Shizuku / Sui** runtime permission (`moe.shizuku.manager.permission.API_V23`): Requested strictly inside **Cache & leftovers**.
- **Explicitly absent**: `INTERNET`, `ACCESS_NETWORK_STATE`, `BIND_ACCESSIBILITY_SERVICE`, `FOREGROUND_SERVICE` (transitive `ACCESS_NETWORK_STATE` from Media3 is stripped via `tools:node="remove"`).

## Platform entry points

- **Opaque transitions & Dark/OLED polish**: Matched light/night `windowBackground`, synchronized `enableEdgeToEdge(SystemBarStyle)` and `decorView` background with `KerfTheme`, opaque `Surface` wrapper, explicit `Scaffold` backgrounds, and edge-to-edge slide transitions without translucent ghosting or white bar bleed.
- **Hub search & category filters**: Inline tool search and category `FilterChip`s (`All`, `Storage`, `Media`, `Documents`, `Text`, `System`).
- **Predictive back**: `android:enableOnBackInvokedCallback="true"` with Navigation 3 `predictivePopTransitionSpec` and duplicate-route guards.
- **App Shortcuts**: Static (`res/xml/shortcuts.xml`) and dynamically synced (`ShortcutSyncHelper` with `reportShortcutUsed` tracking) launcher shortcuts.
- **Quick Settings Tile**: `QuickSortTileService` launches **Auto-sorter** straight into the dry-run preview sheet without silent background moves.
- **Share Sheet**: `ACTION_SEND` and `ACTION_SEND_MULTIPLE` filters (`image/*`, `video/*`, `audio/*`) open **Media & EXIF** with safe non-destructive copy defaults (`overwriteOriginal = false`), and `ACTION_SEND` (`text/plain`) opens **URL sanitizer** (media+caption shares still route to **Media & EXIF**).

## Building

Requires JDK 21 and Android SDK 37.1 (`platforms;android-37.1`, `build-tools;37.0.0`, `build-tools;36.0.0`).

```bash
./gradlew clean testDebugUnitTest lintDebug assembleDogfood -PkerfArm64Only=true
```

Verified v0.8.0 build metrics:
- Unit tests: `117/117` passed (`0` failures, `0` errors, `0` skipped) across `36` test files
- Kotlin compiler warnings: `0` (debug, dogfood, and release); Android Lint: `0` errors, `0` warnings, `0` hints
- Signed R8-minified `arm64-v8a` dogfood APK (`app/build/outputs/apk/dogfood/app-arm64-v8a-dogfood.apk`): `2,899,080` bytes (~2.90 MB), SHA-256 `3fc4ec76edc06b1d713f57092544e0de24910f2c6d18c926463784a549c0f79a`
- Signed `arm64-v8a` debug APK (`app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`): `19,475,184` bytes (~19.48 MB), SHA-256 `5d0a58b2b651dc1b9af1dd584243116c013f68a4a3b7cc6a556bacdae32796c1`
- Unsigned R8 `arm64-v8a` release APK (`app/build/outputs/apk/release/app-arm64-v8a-release-unsigned.apk`): `2,894,984` bytes (~2.89 MB), SHA-256 `61ebd583d9c04d0b26da40d16a3b663f8f2202aad1041b155194f781c346fbd5`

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
