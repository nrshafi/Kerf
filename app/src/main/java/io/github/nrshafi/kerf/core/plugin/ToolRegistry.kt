package io.github.nrshafi.kerf.core.plugin

import io.github.nrshafi.kerf.R

object ToolIds {
    const val TREEMAP = "treemap"
    const val SORTER = "sorter"
    const val MEDIA = "media"
    const val CACHE = "cache"
    const val TRASH = "trash"
    const val DUPLICATES = "duplicates"
    const val WHATSAPP = "whatsapp"
    const val SWIPE = "swipe"
    const val URL_CLEAN = "url_clean"
    const val VAULT = "vault"
    const val SWEEPER = "sweeper"
    const val APK_MANAGER = "apk_manager"
    const val RENAMER = "renamer"
    const val ARCHIVE = "archive"
    const val IMG_TO_PDF = "img_to_pdf"
    const val PDF_TO_PNG = "pdf_to_png"
    const val REDACTOR = "redactor"
    const val CHECKSUM = "checksum"
    const val FORMATTER = "formatter"
    const val CODEC = "codec"
    const val AGE_RADAR = "age_radar"
    const val NOMEDIA = "nomedia"
    const val FOLDER_DIFF = "folder_diff"
    const val NEAR_DUPES = "near_dupes"
    const val STITCH = "stitch"
    const val FRAME_GRAB = "frame_grab"
    const val MD_TO_PDF = "md_to_pdf"
    const val TEXT_DIFF = "text_diff"
    const val REGEX_LAB = "regex_lab"
    const val APP_INSPECT = "app_inspect"
    const val COUNTER = "counter"
    const val LIGHT = "light"
    const val AUTO_CLICKER = "auto_clicker"
    const val DEVICE_INFO = "device_info"
}

class ToolRegistry(
    val tools: List<KerfTool> = defaultTools(),
) {
    private val toolsById: Map<String, KerfTool> = tools.associateBy { it.id }

    init {
        require(toolsById.size == tools.size) { "Duplicate tool IDs registered in ToolRegistry" }
    }

    fun findById(id: String?): KerfTool? = if (id == null) null else toolsById[id]

    fun defaultOrderIds(): List<String> = tools.map { it.id }

    fun normalizeOrderIds(savedOrderIds: List<String>): List<String> {
        val validSaved = savedOrderIds.distinct().filter { it in toolsById }
        val missing = tools.map { it.id }.filter { it !in validSaved }
        return validSaved + missing
    }

    fun orderedTools(savedOrderIds: List<String>): List<KerfTool> {
        return normalizeOrderIds(savedOrderIds).mapNotNull { toolsById[it] }
    }

    fun visibleTools(savedOrderIds: List<String>, hiddenIds: Set<String>): List<KerfTool> {
        val ordered = orderedTools(savedOrderIds)
        val filtered = ordered.filter { it.id !in hiddenIds }
        return filtered.ifEmpty { ordered.take(1) }
    }

    fun moveTool(currentOrderIds: List<String>, toolId: String, delta: Int): List<String> {
        val normalized = normalizeOrderIds(currentOrderIds).toMutableList()
        val index = normalized.indexOf(toolId)
        if (index == -1) return normalized
        val targetIndex = (index + delta).coerceIn(0, normalized.lastIndex)
        if (targetIndex == index) return normalized
        val item = normalized.removeAt(index)
        normalized.add(targetIndex, item)
        return normalized
    }

    /**
     * Toggles visibility of [toolId], enforcing that at least one registered tool stays visible.
     */
    fun toggleVisibility(hiddenIds: Set<String>, toolId: String): Set<String> {
        if (toolId !in toolsById) return hiddenIds
        val validHidden = hiddenIds.intersect(toolsById.keys).toMutableSet()
        if (toolId in validHidden) {
            validHidden.remove(toolId)
        } else {
            val remainingVisible = tools.size - validHidden.size
            if (remainingVisible > 1) {
                validHidden.add(toolId)
            }
        }
        return validHidden
    }

    fun resolvePinnedStartTool(pinnedStartToolId: String?, hiddenIds: Set<String>): KerfTool? {
        if (pinnedStartToolId.isNullOrBlank()) return null
        val tool = toolsById[pinnedStartToolId] ?: return null
        return if (tool.id in hiddenIds) null else tool
    }

    companion object {
        fun defaultTools(): List<KerfTool> = listOf(
            SimpleKerfTool(
                id = ToolIds.TREEMAP,
                title = "Storage treemap",
                summary = "Inspect folders visually and remove large files",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_treemap,
                route = TreemapRoute(),
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("disk", "space", "size", "folder", "analyzer", "cleanup", "large", "heatmap", "storage"),
            ),
            SimpleKerfTool(
                id = ToolIds.SORTER,
                title = "Auto-sorter",
                summary = "Organize Downloads and Screenshots with Undo",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_sorter,
                route = SorterRoute(autoPreview = false),
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = true,
                supportsShareIntent = false,
                keywords = listOf("organize", "downloads", "screenshots", "rules", "move", "sort", "tidy", "undo"),
            ),
            SimpleKerfTool(
                id = ToolIds.MEDIA,
                title = "Media & EXIF",
                summary = "Strip, edit, shift metadata and convert media offline",
                category = ToolCategory.MEDIA,
                iconRes = R.drawable.ic_media,
                route = MediaRoute(sharedUris = emptyList()),
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = true,
                keywords = listOf("exif", "gps", "location", "metadata", "date", "shift", "compress", "convert", "webp", "heic", "mp4", "webm", "opus", "trim", "mute", "scrub", "privacy"),
            ),
            SimpleKerfTool(
                id = ToolIds.CACHE,
                title = "Cache cleaner",
                summary = "Trim app caches via optional Shizuku",
                category = ToolCategory.SYSTEM,
                iconRes = R.drawable.ic_cache,
                route = CacheCleanerRoute,
                requiresAllFiles = false,
                requiresShizuku = true,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("cache", "leftover", "junk", "trim", "shizuku", "adb", "data", "obb", "uninstalled"),
            ),
            SimpleKerfTool(
                id = ToolIds.TRASH,
                title = "Trash",
                summary = "Restore deleted files or purge permanently",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_restore,
                route = TrashRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("bin", "recycle", "restore", "undo", "purge", "deleted", "recover"),
            ),
            SimpleKerfTool(
                id = ToolIds.DUPLICATES,
                title = "Duplicate finder",
                summary = "Find exact SHA-256 duplicates safely",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_duplicates,
                route = DuplicatesRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("dup", "clones", "copies", "sha256", "hash", "dedupe", "identical"),
            ),
            SimpleKerfTool(
                id = ToolIds.WHATSAPP,
                title = "WhatsApp cleanup",
                summary = "Sort sent copies, large videos, and voice notes",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_chat_clean,
                route = WhatsAppRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("whatsapp", "chat", "sent", "voice", "status", "business", "media"),
            ),
            SimpleKerfTool(
                id = ToolIds.SWIPE,
                title = "Swipe photos",
                summary = "Triage photos left for Trash, right to keep",
                category = ToolCategory.MEDIA,
                iconRes = R.drawable.ic_swipe_photos,
                route = SwipeRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("triage", "gallery", "review", "keep", "trash", "photos", "declutter"),
            ),
            SimpleKerfTool(
                id = ToolIds.URL_CLEAN,
                title = "URL sanitizer",
                summary = "Strip tracking params and unwrap redirects offline",
                category = ToolCategory.TEXT,
                iconRes = R.drawable.ic_link_clean,
                route = UrlCleanerRoute(),
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = true,
                keywords = listOf("url", "link", "utm", "tracker", "instagram", "twitter", "threads", "redirect", "clean", "privacy", "share"),
            ),
            SimpleKerfTool(
                id = ToolIds.VAULT,
                title = "File locker",
                summary = "Encrypt and unlock files with AES-256-GCM",
                category = ToolCategory.DOCUMENTS,
                iconRes = R.drawable.ic_lock,
                route = VaultRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("vault", "encrypt", "decrypt", "aes", "gcm", "lock", "password", "secret", "secure"),
            ),
            SimpleKerfTool(
                id = ToolIds.SWEEPER,
                title = "Empty sweeper",
                summary = "Sweep empty folders and 0-byte orphan files",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_sweep,
                route = SweeperRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("empty", "zero", "0-byte", "orphan", "folders", "clean", "sweep"),
            ),
            SimpleKerfTool(
                id = ToolIds.APK_MANAGER,
                title = "APK manager",
                summary = "Clean stale installers and export installed APKs",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_apk,
                route = ApkManagerRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("apk", "installer", "split", "bundle", "backup", "export", "sideload", "apps"),
            ),
            SimpleKerfTool(
                id = ToolIds.RENAMER,
                title = "Batch renamer",
                summary = "Rename files with regex, dates, counters, and Undo",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_rename,
                route = RenamerRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("rename", "batch", "bulk", "regex", "prefix", "suffix", "sequence", "filename"),
            ),
            SimpleKerfTool(
                id = ToolIds.ARCHIVE,
                title = "ZIP studio",
                summary = "Inspect, safely extract, and create ZIP archives",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_archive,
                route = ArchiveRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("zip", "unzip", "extract", "archive", "compress", "tar", "pack"),
            ),
            SimpleKerfTool(
                id = ToolIds.IMG_TO_PDF,
                title = "Images to PDF",
                summary = "Combine and reorder photos into A4 or Letter PDF",
                category = ToolCategory.DOCUMENTS,
                iconRes = R.drawable.ic_pdf_add,
                route = ImagesToPdfRoute(),
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("pdf", "images", "photos", "scan", "document", "a4", "letter", "merge", "export"),
            ),
            SimpleKerfTool(
                id = ToolIds.PDF_TO_PNG,
                title = "PDF to PNG",
                summary = "Render selected PDF pages into crisp PNG images",
                category = ToolCategory.DOCUMENTS,
                iconRes = R.drawable.ic_pdf_image,
                route = PdfToPngRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("pdf", "png", "render", "pages", "extract", "image", "convert"),
            ),
            SimpleKerfTool(
                id = ToolIds.REDACTOR,
                title = "Privacy redactor",
                summary = "Blur, pixelate, or black out sensitive image regions",
                category = ToolCategory.MEDIA,
                iconRes = R.drawable.ic_redact,
                route = RedactorRoute(),
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("blur", "pixelate", "censor", "redact", "mask", "hide", "face", "receipt", "privacy", "blackout"),
            ),
            SimpleKerfTool(
                id = ToolIds.CHECKSUM,
                title = "Checksum inspector",
                summary = "Verify SHA/MD5/CRC hashes and true magic-byte type",
                category = ToolCategory.SYSTEM,
                iconRes = R.drawable.ic_checksum,
                route = ChecksumRoute(),
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("hash", "sha", "sha256", "md5", "crc", "checksum", "verify", "digest", "magic", "mime"),
            ),
            SimpleKerfTool(
                id = ToolIds.FORMATTER,
                title = "Data formatter",
                summary = "Format, validate, and convert JSON, XML, and CSV",
                category = ToolCategory.TEXT,
                iconRes = R.drawable.ic_code,
                route = FormatterRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("json", "xml", "csv", "pretty", "minify", "validate", "format", "convert"),
            ),
            SimpleKerfTool(
                id = ToolIds.CODEC,
                title = "Encoder & JWT",
                summary = "Base64, URL, Hex codec and offline JWT decoder",
                category = ToolCategory.TEXT,
                iconRes = R.drawable.ic_key_code,
                route = CodecRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("base64", "jwt", "token", "hex", "urlencode", "decode", "encode", "hash"),
            ),
            SimpleKerfTool(
                id = ToolIds.AGE_RADAR,
                title = "Age radar",
                summary = "Find large untouched files by size and age",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_age_radar,
                route = AgeRadarRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("old", "stale", "large", "untouched", "radar", "age", "big", "cleanup"),
            ),
            SimpleKerfTool(
                id = ToolIds.NOMEDIA,
                title = ".nomedia manager",
                summary = "Hide or show folders from Gallery with .nomedia",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_nomedia,
                route = NoMediaRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("nomedia", "hide", "gallery", "hidden", "media", "folder"),
            ),
            SimpleKerfTool(
                id = ToolIds.FOLDER_DIFF,
                title = "Folder diff",
                summary = "Compare two folders for added, removed, or changed files",
                category = ToolCategory.STORAGE,
                iconRes = R.drawable.ic_folder_diff,
                route = FolderDiffRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("compare", "diff", "folder", "sync", "changes", "sha256"),
            ),
            SimpleKerfTool(
                id = ToolIds.NEAR_DUPES,
                title = "Near-duplicate photos",
                summary = "Group visually similar burst shots and resized photos",
                category = ToolCategory.MEDIA,
                iconRes = R.drawable.ic_near_dupes,
                route = NearDuplicatesRoute,
                requiresAllFiles = true,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("similar", "burst", "dhash", "perceptual", "duplicate", "photos", "fuzzy"),
            ),
            SimpleKerfTool(
                id = ToolIds.STITCH,
                title = "Image stitcher",
                summary = "Join screenshots or photos vertically or horizontally",
                category = ToolCategory.MEDIA,
                iconRes = R.drawable.ic_stitch,
                route = StitchRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("stitch", "combine", "join", "collage", "longshot", "panorama", "screenshots", "merge"),
            ),
            SimpleKerfTool(
                id = ToolIds.FRAME_GRAB,
                title = "Frame grabber",
                summary = "Export full-resolution PNG stills from any video timestamp",
                category = ToolCategory.MEDIA,
                iconRes = R.drawable.ic_frame_grab,
                route = FrameGrabRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("frame", "video", "still", "snapshot", "capture", "png", "extract", "thumbnail"),
            ),
            SimpleKerfTool(
                id = ToolIds.MD_TO_PDF,
                title = "Markdown to PDF",
                summary = "Preview and export Markdown notes to A4 or Letter PDF",
                category = ToolCategory.DOCUMENTS,
                iconRes = R.drawable.ic_markdown_pdf,
                route = MarkdownToPdfRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("markdown", "md", "pdf", "notes", "export", "print", "document"),
            ),
            SimpleKerfTool(
                id = ToolIds.TEXT_DIFF,
                title = "Text diff",
                summary = "Compare two text blocks or files with unified diff",
                category = ToolCategory.TEXT,
                iconRes = R.drawable.ic_text_diff,
                route = TextDiffRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("diff", "compare", "text", "patch", "unified", "merge", "changes"),
            ),
            SimpleKerfTool(
                id = ToolIds.REGEX_LAB,
                title = "Regex tester",
                summary = "Test regexes live with highlights, groups, and replace",
                category = ToolCategory.TEXT,
                iconRes = R.drawable.ic_regex,
                route = RegexLabRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("regex", "regexp", "pattern", "match", "replace", "groups", "tester"),
            ),
            SimpleKerfTool(
                id = ToolIds.APP_INSPECT,
                title = "App inspector",
                summary = "Audit permissions, exported components, and signing certs",
                category = ToolCategory.SYSTEM,
                iconRes = R.drawable.ic_app_inspect,
                route = AppInspectorRoute(),
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("manifest", "permissions", "exported", "cert", "signature", "sha256", "audit", "apk", "package"),
            ),
            SimpleKerfTool(
                id = ToolIds.COUNTER,
                title = "Counter",
                summary = "Tally habits with goals, history, CSV/JSON, and widget",
                category = ToolCategory.UTILITIES,
                iconRes = R.drawable.ic_counter,
                route = CounterRoute(),
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("tally", "count", "habit", "goal", "streak", "widget", "csv", "tracker"),
            ),
            SimpleKerfTool(
                id = ToolIds.LIGHT,
                title = "Torch & light",
                summary = "Variable LED torch, Kelvin screen light, strobe, and Morse",
                category = ToolCategory.UTILITIES,
                iconRes = R.drawable.ic_flashlight,
                route = LightRoute(),
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = true,
                supportsShareIntent = false,
                keywords = listOf("flashlight", "torch", "led", "strobe", "morse", "sos", "kelvin", "lamp", "screen", "beacon"),
            ),
            SimpleKerfTool(
                id = ToolIds.AUTO_CLICKER,
                title = "Auto clicker",
                summary = "Shizuku-powered tap, hold, swipe, and sequence automation",
                category = ToolCategory.UTILITIES,
                iconRes = R.drawable.ic_autoclicker,
                route = AutoClickerRoute(),
                requiresAllFiles = false,
                requiresShizuku = true,
                supportsQuickTile = true,
                supportsShareIntent = false,
                keywords = listOf("tap", "click", "macro", "swipe", "hold", "auto", "repeat", "scroll", "shizuku", "automation"),
            ),
            SimpleKerfTool(
                id = ToolIds.DEVICE_INFO,
                title = "Device info",
                summary = "Inspect SoC, CPU clocks, RAM, battery, display, sensors, and codecs",
                category = ToolCategory.SYSTEM,
                iconRes = R.drawable.ic_device_info,
                route = DeviceInfoRoute,
                requiresAllFiles = false,
                requiresShizuku = false,
                supportsQuickTile = false,
                supportsShareIntent = false,
                keywords = listOf("cpu", "soc", "gpu", "ram", "memory", "battery", "temperature", "voltage", "display", "hz", "hdr", "sensor", "codec", "av1", "hevc", "hardware", "specs"),
            ),
        )
    }
}

private data class SimpleKerfTool(
    override val id: String,
    override val title: String,
    override val summary: String,
    override val category: ToolCategory,
    override val iconRes: Int,
    override val route: KerfRoute,
    override val requiresAllFiles: Boolean,
    override val requiresShizuku: Boolean,
    override val supportsQuickTile: Boolean,
    override val supportsShareIntent: Boolean,
    override val keywords: List<String> = emptyList(),
) : KerfTool
