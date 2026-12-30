package io.github.nrshafi.kerf.tools.archive

enum class ArchiveTab(val label: String) {
    INSPECT_EXTRACT("Inspect & extract"),
    CREATE_ZIP("Create ZIP"),
}

data class ZipEntryInfo(
    val name: String,
    val compressedBytes: Long,
    val uncompressedBytes: Long,
    val isDirectory: Boolean,
    val lastModifiedMillis: Long,
    val isSuspiciousPath: Boolean,
)

data class ZipInspectionResult(
    val archiveName: String,
    val entries: List<ZipEntryInfo>,
    val totalCompressedBytes: Long,
    val totalUncompressedBytes: Long,
    val skippedUnsafeEntries: Int,
)

data class ZipExtractSummary(
    val outputDirPath: String,
    val extractedFiles: List<String>,
    val totalBytes: Long,
    val skippedUnsafe: Int,
)

data class ArchiveSourceFile(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
)

data class ArchiveUiState(
    val activeTab: ArchiveTab = ArchiveTab.INSPECT_EXTRACT,
    val selectedZipUri: String? = null,
    val inspection: ZipInspectionResult? = null,
    val entrySearchQuery: String = "",
    val selectedEntryNames: Set<String> = emptySet(),
    val isBusy: Boolean = false,
    val lastExtract: ZipExtractSummary? = null,
    val createSources: List<ArchiveSourceFile> = emptyList(),
    val outputArchiveName: String = "kerf_archive.zip",
    val storeOnly: Boolean = false,
    val lastCreatedZipPath: String? = null,
    val lastCreatedZipBytes: Long = 0L,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
) {
    val visibleEntries: List<ZipEntryInfo>
        get() {
            val all = inspection?.entries ?: return emptyList()
            val q = entrySearchQuery.trim()
            return if (q.isEmpty()) all else all.filter { it.name.contains(q, ignoreCase = true) }
        }
}
