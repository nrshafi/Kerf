package io.github.nrshafi.kerf.tools.sorter

object DefaultSortRules {
    val ignoredPartialExtensions: Set<String> = setOf(
        "crdownload",
        "part",
        "download",
        "tmp",
    )

    fun downloadsRules(): List<SortRule> = listOf(
        SortRule(
            id = "dl_docs",
            name = "Documents",
            source = SortSourceId.DOWNLOADS,
            extensions = listOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "epub", "odt"),
            destinationSubfolder = "Documents",
            enabled = true,
            groupByYearMonth = false,
        ),
        SortRule(
            id = "dl_images",
            name = "Images",
            source = SortSourceId.DOWNLOADS,
            extensions = listOf("jpg", "jpeg", "png", "webp", "gif", "heic", "svg", "bmp"),
            destinationSubfolder = "Images",
            enabled = true,
            groupByYearMonth = false,
        ),
        SortRule(
            id = "dl_video",
            name = "Videos",
            source = SortSourceId.DOWNLOADS,
            extensions = listOf("mp4", "mkv", "webm", "mov", "avi", "3gp"),
            destinationSubfolder = "Videos",
            enabled = true,
            groupByYearMonth = false,
        ),
        SortRule(
            id = "dl_audio",
            name = "Audio",
            source = SortSourceId.DOWNLOADS,
            extensions = listOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac"),
            destinationSubfolder = "Audio",
            enabled = true,
            groupByYearMonth = false,
        ),
        SortRule(
            id = "dl_archives",
            name = "Archives",
            source = SortSourceId.DOWNLOADS,
            extensions = listOf("zip", "7z", "rar", "tar", "gz", "bz2", "xz"),
            destinationSubfolder = "Archives",
            enabled = true,
            groupByYearMonth = false,
        ),
        SortRule(
            id = "dl_apks",
            name = "Installers",
            source = SortSourceId.DOWNLOADS,
            extensions = listOf("apk", "apks", "xapk", "apkm"),
            destinationSubfolder = "Installers",
            enabled = true,
            groupByYearMonth = false,
        ),
    )

    fun screenshotsRules(): List<SortRule> = listOf(
        SortRule(
            id = "ss_monthly",
            name = "Screenshots by month",
            source = SortSourceId.SCREENSHOTS,
            extensions = listOf("png", "jpg", "jpeg", "webp", "heic"),
            destinationSubfolder = "",
            enabled = true,
            groupByYearMonth = true,
        ),
    )

    fun allRules(): List<SortRule> = downloadsRules() + screenshotsRules()
}
