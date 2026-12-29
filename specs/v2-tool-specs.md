# Kerf v2 Tool Specifications

This specification covers the 6 approved v2 features ordered across Phase 2 (`v0.4.0`) and Phase 3 (`v0.5.0`). All features obey Kerf's non-negotiable invariants: zero `INTERNET` / `ACCESS_NETWORK_STATE` / `BIND_ACCESSIBILITY_SERVICE` / `FOREGROUND_SERVICE` permissions, zero proprietary dependencies, Apache-2.0 clean-room Kotlin, zero cross-tool imports, zero main-thread I/O, and symlink safety (`LinkOption.NOFOLLOW_LINKS` / `Files.isSymbolicLink`).

---

## 1. Trash and restore (`core/storage/TrashManager.kt` + `tools/trash/`)

### Behavior & Invariants
- All user-file deletions (Treemap, Duplicate Finder, WhatsApp Cleanup, and Phase 3 Swipe Review / user-accessible Leftovers) move items into an app-managed Trash directory on the **same storage volume** (`.KerfTrash/items/<uuid>/<name>`).
- A `.nomedia` marker file is created inside `.KerfTrash/` so Android Gallery apps never index trashed media. `.nomedia` is preserved during `permanentlyDelete` and `emptyTrash`.
- App cache cleanup (`tools/cache/` via Shizuku `pm trim-caches` and `Android/data/*/{cache,code_cache}`) remains permanent.
- Manifest persisted atomically at `filesDir/trash_manifest.json` (`TrashManifest(version = 1, entries: List<TrashEntry>)`).
- Refuses to trash symlinks (`SkippedSymlink`), non-existent paths, anything already inside `.KerfTrash`, `.KerfTrash` itself, or any ancestor directory of `.KerfTrash` (such as `/storage/emulated/0`).
- **Non-overwriting restore**: Restores to `entry.originalPath` if unused; if a file/directory already exists at the original path, resolves a unique name (`name (1).ext`) via `SafeFileOps.resolveUniquePath` without overwriting.
- **Trash UI**: Displays total item count, total trash size, days remaining before auto-purge, per-item Restore, multi-select (nothing preselected), confirmed permanent delete for selected items, and confirmed Empty Trash.
- **30-day auto-purge**: Executed off the main thread (`Dispatchers.IO`) when Kerf opens (`MainActivity.onCreate`), deleting entries with `now - deletedAtMillis >= 30 days`. No background service or WorkManager job is used.

### Data Models
```kotlin
@Serializable
data class TrashEntry(
    val id: String,
    val originalPath: String,
    val trashedPath: String,
    val displayName: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val fileCount: Int,
    val deletedAtMillis: Long,
)

@Serializable
data class TrashManifest(
    val version: Int = 1,
    val entries: List<TrashEntry> = emptyList(),
)
```

### Acceptance Tests (`TrashManagerTest`)
- Move regular file and directory to same-volume `.KerfTrash/items/<id>/`, verifying `.nomedia` exists and total size matches.
- Restore to exact original path.
- Restore with existing file at original path preserves existing file byte-for-byte and restores as `name (1).ext` with `renamedDueToCollision = true`.
- Symlinks (file and directory) are rejected and never followed or deleted.
- `.KerfTrash` itself and volume root ancestors are rejected.
- Permanent delete selected and `emptyTrash()` remove payloads and preserve `.nomedia`.
- 30-day auto-purge keeps 29-day-old items and purges 30/31-day-old items using a deterministic clock.

---

## 2. Exact duplicate finder (`tools/duplicates/`)

### Algorithm
3-stage pipeline on `Dispatchers.IO`:
1. **Stage 1 — Size bucketing**: Recursive `Files.walkFileTree` (no symlink following, skips `.KerfTrash` and optional `isPathExcluded` predicate, deduplicates hardlinks via `FileStatProvider` identity key / `fileKey()`). Keeps regular files `>= 1 byte` where size bucket count `>= 2`.
2. **Stage 2 — Partial hash**: SHA-256 over first `8 KB` + last `8 KB` (`partialChunkBytes = 8192`). Files `<= 16 KB` are fully hashed directly and cached to avoid re-reading in Stage 3. Keeps buckets with count `>= 2`.
3. **Stage 3 — Full SHA-256**: Streams candidates in `64 KB` chunks into `MessageDigest.getInstance("SHA-256")`. Keeps groups with count `>= 2`. Files within each group are sorted by `(lastModifiedMillis, path)` ascending; groups are sorted descending by `reclaimableBytes`.

### Safety Invariants (`DuplicateSelectionGuard`)
- Nothing is preselected after scanning.
- Users can **never** select every copy in a group; when `selectedInGroup >= files.size - 1`, the remaining unselected copy is protected (`"Kept"` badge, disabled checkbox).
- Convenience presets: **Keep oldest**, **Keep newest**, **Clear**.
- `sanitizeForDeletion` defensively enforces keep-at-least-one right before Trash moves.
- All deletions route to `TrashManager`.

### Acceptance Tests (`DuplicateScannerTest`)
- Exact size bucketing, partial hash rejection (head/tail differ), full SHA-256 disambiguation (identical size + identical 8 KB head and tail + 1 differing middle byte).
- Symlinks and `.KerfTrash` skipped; hardlinks deduplicated.
- `DuplicateSelectionGuard` prevents selecting all copies; `selectKeepOldest`, `selectKeepNewest`, and `sanitizeForDeletion` preserve at least 1 copy per group.
- Integration with `TrashManager` confirms kept copy remains intact while duplicates move to Trash.

---

## 3. WhatsApp cleanup view (`tools/whatsapp/`)

### Discovered Roots
- **WhatsApp (Personal)**: `Android/media/com.whatsapp/WhatsApp/Media`, `WhatsApp/Media`
- **WhatsApp Business**: `Android/media/com.whatsapp.w4b/WhatsApp Business/Media`, `WhatsApp Business/Media`

### Grouping & Filtering
- Skips symlinks, `.KerfTrash`, `.nomedia` files (never listed for deletion), and optional `isPathExcluded` paths.
- Tabs:
  - **Sent copies**: relative path segment equals `"Sent"` (case-insensitive).
  - **Large videos**: video segment or extension (`mp4`, `mkv`, `3gp`, `mov`, `webm`) with configurable size threshold (`5 MB`, `10 MB` default, `25 MB`, `50 MB`).
  - **Voice notes**: path segment contains `"Voice Notes"` (case-insensitive) or extension is `"opus"`.
  - **By age**: `> 1 year` (365d+), `6–12 months` (180–364d), `3–6 months` (90–179d), `1–3 months` (30–89d), `Last 30 days` (<30d).
- Account filter chips: `All`, `WhatsApp`, `WhatsApp Business`.
- **Nothing is preselected by default.** Explicit `"Select visible"` / `"Clear"` controls.
- Deletes route to `TrashManager` after confirmation dialog.

### Acceptance Tests (`WhatsAppScannerTest`)
- Discovers both Personal and Business modern (`Android/media/...`) and legacy roots.
- Classifies Sent copies, Large videos (across thresholds), Voice notes, and all 5 age buckets using deterministic clock.
- Skips `.nomedia` files and symlinks.
- Defaults to empty selection; selected deletions move cleanly to `TrashManager` and restore.

---

## 4. Swipe review for photos (`tools/swipe/` — Phase 3, Complete)

- Card-stack triage UI: swipe left marks for Trash, swipe right keeps, with instant Undo stack.
- Source folder presets (Camera, Screenshots, Downloads, custom folder).
- Non-destructive staging: nothing moves until user confirms a summary screen showing count and total size to move to Trash.

---

## 5. Leftover folders from uninstalled apps (Phase 3, Complete)

- Extend uninstalled-app detection beyond `Android/data` to `Android/media`, `Android/obb`, and top-level storage folders via `LeftoverFolderScanner` and `ICacheCleanerService.aidl`.
- Label uncertain/heuristic matches clearly (especially top-level folders) and never preselect any item.
- When Android blocks direct access to a path, use Shizuku if available or skip it and report the blocked path and reason explicitly.

---

## 6. Custom sorter folders and global exclusions (Phase 3, Complete)

- Allow users to add/remove custom Auto-Sorter source folders (`CustomSortSource`, persisted locally via `sorter_rules.json`).
- Maintain a global **Excluded folders** list (`ExclusionMatcher` / `ExclusionRegistry`, persisted in DataStore) enforced across every tool (Auto-Sorter, Treemap delete, TrashManager + descendant protection, Duplicate Finder, WhatsApp Cleanup, Swipe Review, Leftover Scanner) so excluded paths and descendants are never sorted or deleted.

---

## 7. Media pipeline upgrade (`tools/media/` — Phase 4, v0.6.0, Complete)

- **Target-size video presets**: Approximate `~8 MB`, `~25 MB`, and `~50 MB` presets via `VideoBitrateCalculator` and Media3 `VideoEncoderSettings` / `DefaultEncoderFactory` with progressive safety factors (`0.90`, `0.72`, `0.55`) and a **Retry smaller** action on `SummaryCard` when output exceeds `1.05x` the target budget.
- **Trim & Mute**: `VideoTrimValidator` (500 ms minimum clip) driving `MediaItem.ClippingConfiguration` and Material 3 `RangeSliderState` `RangeSlider`, plus one-tap `setRemoveAudio(true)` mute toggle fed into both HDR sequence selection and bitrate calculation.
- **SAF SD-card write-back**: `MediaPathPolicy.resolveWriteRoute` + `ImageProcessor.tryWriteBackViaSaf` streams scrubbed images back to writable `externalstorage.documents` URIs (such as SD cards) without requiring `MANAGE_EXTERNAL_STORAGE`, verifying exact written byte count and falling back cleanly to `Pictures/Kerf/` on write failure. `MediaShareHelper` handles `content://` outputs directly with URL-decoded MIME resolution.
