# Kerf

Offline, open-source Android file, storage, media, EXIF, and cache toolkit built with **Material 3 Expressive** and **Navigation 3**.

## Principles

- **100% offline**: Zero `android.permission.INTERNET`, zero ads, zero telemetry, zero accounts.
- **100% FOSS**: Built exclusively from verified Apache/BSD/MIT libraries on Google Maven and Maven Central. No Google Play Services, Firebase, ML Kit, or Play Billing.
- **Non-destructive by default**: Dry-run previews, explicit delete confirmations, atomic Undo history, and safe output folders (`Pictures/Kerf`, `Movies/Kerf`, `Music/Kerf`).
- **Modular plugin architecture**: Single `:app` module with isolated `tools/<name>` packages registered through `ToolRegistry`.

## v1 Tools

1. **Storage treemap**: Off-main-thread `java.nio.file` scanner (never follows symlinks) with interactive squarified treemap Canvas, breadcrumb drill-down, FileProvider preview, and confirmed deletion.
2. **Auto-sorter**: Organizes `/storage/emulated/0/Download` and `/storage/emulated/0/Pictures/Screenshots` with dry-run preview, collision-safe naming, persistent Undo journal (last 25 batches), and Quick Settings Tile.
3. **Media & EXIF**: Offline EXIF metadata inspection/stripping and format/compression conversion (images via `ImageDecoder` + `ExifInterface`, video/audio via `Media3 Transformer`) with Share Sheet intake.
4. **Cache cleaner**: Optional Shizuku `UserService` integration for system-wide `pm trim-caches` and per-app `/storage/emulated/0/Android/data/*/cache` cleanup with strict package validation.

## Permissions

- `MANAGE_EXTERNAL_STORAGE`: Optional, requested contextually only inside **Storage treemap** and **Auto-sorter** for full internal storage inspection and organization.
- `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` / `READ_MEDIA_AUDIO` (API 33+) and `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`): Graceful fallback for **Media & EXIF** when All Files Access is not granted.
- `QUERY_ALL_PACKAGES`: Used only to resolve human-readable app labels and icons for `Android/data/<pkg>/cache` entries in **Cache cleaner**.
- Optional **Shizuku** runtime permission (`moe.shizuku.manager.permission.API_V23`): Requested strictly inside **Cache cleaner**.
- **Explicitly absent**: `INTERNET`, `ACCESS_NETWORK_STATE`, `BIND_ACCESSIBILITY_SERVICE`, `FOREGROUND_SERVICE` (transitive `ACCESS_NETWORK_STATE` from Media3 is stripped via `tools:node="remove"`).

## Platform entry points

- **App Shortcuts**: Static (`res/xml/shortcuts.xml`) and dynamically synced (`ShortcutSyncHelper`) launcher shortcuts for all 4 tools.
- **Quick Settings Tile**: `QuickSortTileService` launches **Auto-sorter** straight into the dry-run preview sheet without silent background moves.
- **Share Sheet**: `ACTION_SEND` and `ACTION_SEND_MULTIPLE` filters (`image/*`, `video/*`, `audio/*`) open **Media & EXIF** with safe non-destructive copy defaults (`overwriteOriginal = false`).

## Building

Requires JDK 21 and Android SDK 37.1 (`platforms;android-37.1`, `build-tools;37.0.0`, `build-tools;36.0.0`).

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug -PkerfArm64Only=true
```

Verified v0.1.0 build metrics:
- Signed `arm64-v8a` debug APK (`app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`): ~18.1 MB (`18,132,251` bytes, compressed DEX)
- Unsigned R8-minified release APK (`app/build/outputs/apk/release/app-release-unsigned.apk`): ~2.49 MB (`2,492,052` bytes)

Dogfood debug builds are signed with the publicly documented dev-only key in `signing/dev-debug.keystore` so installs upgrade cleanly in place. See `signing/README.md` for details.

## License

Apache License 2.0 — see [LICENSE](LICENSE).
