# Kerf

Offline, open-source Android file, storage, media, EXIF, and cache toolkit built with **Material 3 Expressive** and **Navigation 3**.

## Principles

- **100% offline**: Zero `android.permission.INTERNET`, zero ads, zero telemetry, zero accounts.
- **100% FOSS**: Built exclusively from verified Apache/BSD/MIT libraries on Google Maven and Maven Central. No Google Play Services, Firebase, ML Kit, or Play Billing.
- **Non-destructive by default**: Dry-run previews, explicit delete confirmations, atomic Undo history, and safe output folders (`Pictures/Kerf`, `Movies/Kerf`, `Music/Kerf`).
- **Modular plugin architecture**: Single `:app` module with isolated `tools/<name>` packages registered through `ToolRegistry`.

## Tools (v0.7.0)

1. **Storage treemap**: Off-main-thread scanner using real allocated disk blocks via `Os.lstat` (`st_blocks * 512` with inline zero-block fallback, `(st_dev, st_ino)` hardlink deduplication, never follows symlinks) with interactive squarified treemap Canvas, breadcrumb drill-down, **Largest files** tab, category breakdown bar, search & 4 sort orders, proportional row size bars, Share/Copy path actions, skipped-entry details dialog, FileProvider preview, and confirmed **Move to Trash** (protected by global Excluded folders).
2. **Auto-sorter**: Organizes `/storage/emulated/0/Download`, `/storage/emulated/0/Pictures/Screenshots`, and user-added custom watched folders (via SAF folder picker or relative path) with customizable extension and keyword (`nameContains`) rules (add/edit/delete), dry-run preview with scrollable destination buckets and Select all/Clear, collision-safe naming, throttled persistent Undo journal (last 25 batches), and Quick Settings Tile.
3. **Media & EXIF**: Clean-room pure Kotlin streaming binary lossless metadata scrubbers (`LosslessMetadataScrubber` and `IsoBmffMetadataScrubber`) with bounded ~16 KB buffers (no 24 MB inspection cap) for JPEG (EXIF, IFD1 thumbnail, XMP/ExtendedXMP, IPTC, COM, optional ICC, trailing Motion Photo bytes while preserving Orientation & APP14), PNG (`eXIf`, `tEXt`, `zTXt`, `iTXt`, `tIME`, optional `iCCP`, trailing bytes), WebP (RFC 9649 `VP8X` flag clearing, Simple WebP downgrade, optional ICC, in-place RIFF/VP8X header patching), HEIC/HEIF/AVIF (non-shifting `iloc`-safe `Exif`/XMP payload wiping and `void` neutralization preserving pixels & properties), and MP4/MOV/M4V/3GP/M4A (equal-size zeroed `free` boxes for `udta`/`meta`/XMP `uuid` plus `mvhd`/`tkhd`/`mdhd` timestamp zeroing preserving `stco`/`co64` offsets), plus **SAF SD-card write-back** for writable `externalstorage.documents` images (safe fallback to `Pictures/Kerf/`). Also supports `ImageDecoder` conversion, `Media3 Transformer` video/audio conversion with optional HDR-to-SDR tone mapping, approximate target-size video presets (`~8 MB`, `~25 MB`, `~50 MB`) with overshoot **Retry smaller**, video trim `RangeSlider`, one-tap **Mute audio** toggle, Share Sheet intake, and one-tap **Share cleaned** / **Open folder** on completion.
4. **Cache & leftovers**: Optional Shizuku / Sui (`uid 0`) `UserService` integration for system-wide `pm trim-caches` (with 45s timeout and bounded stdout drain) and per-app `/storage/emulated/0/Android/data/*/{cache,code_cache}` cleanup, plus uninstalled-app leftover detection across `Android/media`, `Android/obb`, `Android/data`, and top-level folders (usable without Shizuku for accessible scopes, showing explicit blocked-path notices, labeling uncertain matches, and never preselecting anything). App cache cleanup remains permanent; accessible leftovers move to Trash.
5. **Trash**: App-managed same-volume Trash (`.KerfTrash/items/<uuid>/`, hidden from gallery apps with `.nomedia`), non-overwriting restore (`name (1).ext` on collision), Trash size summary, confirmed permanent delete / Empty Trash, and 30-day auto-purge when Kerf opens (no background service).
6. **Duplicate finder**: 3-stage offline pipeline (exact size → partial 8 KB head/tail hash → full streaming SHA-256), symlink/Trash/hardlink/exclusion safety, **Keep oldest** / **Keep newest** presets, strict keep-at-least-one guard (never allows selecting every copy in a group), and Trash deletion.
7. **WhatsApp cleanup**: Covers modern and legacy **WhatsApp** and **WhatsApp Business** media folders, grouped by **Sent copies**, **Large videos** (5/10/25/50 MB), **Voice notes**, and **By age** buckets. Nothing is preselected; `.nomedia` files are preserved; deletions move to Trash.
8. **Swipe photo review**: Offline gesture triage (**Swipe left** to stage for Trash, **Swipe right** to keep) with Undo and a confirm-before-move summary screen routing confirmed items to Trash.
9. **URL sanitizer**: Offline `ACTION_SEND text/plain` Share Sheet and clipboard cleaner stripping tracking query parameters (`utm_*`, `fbclid`, `gclid`, `si`, `igsh`, `spm`, Amazon affiliate tags and `/ref=` path suffixes), unwrapping redirect wrappers (`l.facebook.com`, `l.instagram.com`, `google.com/url`, `out.reddit.com`, `youtube.com/redirect`, `safelinks.protection.outlook.com`), preserving functional params and fragments, with removed-item diff chips, **Link only / Keep text** toggle, **Copy clean**, and **Share clean**.
10. **File locker**: Local streaming chunked AES-256-GCM encryption and unlock with `PBKDF2WithHmacSHA256` (210,000 iterations) built purely on standard JDK crypto APIs (zero third-party crypto blobs). Produces portable `.kerfvault` files in `Documents/KerfVault` (with `.nomedia`) or via SAF `CreateDocument`/`OpenDocument` without All Files Access, wipes key/passphrase buffers, verifies encrypted output before optionally moving originals to Trash, and protects Excluded folders.

## Permissions

- `MANAGE_EXTERNAL_STORAGE`: Optional, requested contextually inside storage tools (**Storage treemap**, **Auto-sorter**, **Trash**, **Duplicate finder**, **WhatsApp cleanup**, **Swipe photo review**, and optionally **File locker** for `Documents/KerfVault`) for full internal storage inspection and organization.
- `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` / `READ_MEDIA_AUDIO` (API 33+), `READ_MEDIA_VISUAL_USER_SELECTED` (API 34+ Selected Photos Access), and `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`): Graceful fallback for **Media & EXIF** when All Files Access is not granted.
- `QUERY_ALL_PACKAGES`: Used strictly locally to resolve human-readable app labels, icons, and install state for `Android/data`, `obb`, and `media` entries in **Cache & leftovers**. Kerf has no `INTERNET` permission and never transmits data off-device.
- Optional **Shizuku / Sui** runtime permission (`moe.shizuku.manager.permission.API_V23`): Requested strictly inside **Cache & leftovers**.
- **Explicitly absent**: `INTERNET`, `ACCESS_NETWORK_STATE`, `BIND_ACCESSIBILITY_SERVICE`, `FOREGROUND_SERVICE` (transitive `ACCESS_NETWORK_STATE` from Media3 is stripped via `tools:node="remove"`).

## Platform entry points

- **Predictive back**: `android:enableOnBackInvokedCallback="true"` with Navigation 3 `predictivePopTransitionSpec` and duplicate-route guards.
- **App Shortcuts**: Static (`res/xml/shortcuts.xml`) and dynamically synced (`ShortcutSyncHelper` with `reportShortcutUsed` tracking) launcher shortcuts.
- **Quick Settings Tile**: `QuickSortTileService` launches **Auto-sorter** straight into the dry-run preview sheet without silent background moves.
- **Share Sheet**: `ACTION_SEND` and `ACTION_SEND_MULTIPLE` filters (`image/*`, `video/*`, `audio/*`) open **Media & EXIF** with safe non-destructive copy defaults (`overwriteOriginal = false`), and `ACTION_SEND` (`text/plain`) opens **URL sanitizer** (media+caption shares still route to **Media & EXIF**).

## Building

Requires JDK 21 and Android SDK 37.1 (`platforms;android-37.1`, `build-tools;37.0.0`, `build-tools;36.0.0`).

```bash
./gradlew clean testDebugUnitTest lintDebug assembleDogfood -PkerfArm64Only=true
```

Verified v0.7.0 build metrics:
- Unit tests: `91/91` passed (`0` failures, `0` errors, `0` skipped) across `25` test files
- Kotlin compiler warnings: `0` (debug, dogfood, and release); Android Lint: `0` errors, `0` warnings, `0` hints
- Signed R8-minified `arm64-v8a` dogfood APK (`app/build/outputs/apk/dogfood/app-arm64-v8a-dogfood.apk`): `2,726,264` bytes (~2.73 MB), SHA-256 `73470421a739f03e0e78aee1f7776a5640252c9a8efcf0616d6067960ed254b4`
- Signed `arm64-v8a` debug APK (`app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`): `18,875,889` bytes (~18.88 MB), SHA-256 `fb4b7d03a80a3bf9e3025ed9f09ffae419a8198656ef77b3bac1c475acf19fdc`
- Unsigned universal R8 release APK (`app/build/outputs/apk/release/app-release-unsigned.apk`): `2,818,040` bytes (~2.82 MB), SHA-256 `b3c68e1cc442bcef3ea8fd7280de5eb0ec77c64e8098e5b48ce51028cd1216b7`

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
