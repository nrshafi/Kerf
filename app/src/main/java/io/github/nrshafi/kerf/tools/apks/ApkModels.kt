package io.github.nrshafi.kerf.tools.apks

enum class ApkInstallStatus(val label: String) {
    ALREADY_INSTALLED("Installed"),
    OLDER_STALE("Older copy"),
    NEWER_UPDATE("Newer update"),
    NOT_INSTALLED("Not installed"),
    CORRUPT("Unreadable"),
}

enum class ApkManagerTab(val label: String) {
    LOCAL_APKS("Local APKs"),
    EXPORT_INSTALLED("Export installed"),
}

enum class ApkLocalFilter(val label: String) {
    ALL("All"),
    STALE_OR_INSTALLED("Stale / installed"),
    NOT_INSTALLED("Not installed"),
}

data class ApkFileItem(
    val path: String,
    val fileName: String,
    val packageName: String?,
    val appLabel: String,
    val versionName: String?,
    val versionCode: Long?,
    val installedVersionCode: Long?,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val status: ApkInstallStatus,
)

data class InstalledAppItem(
    val packageName: String,
    val appLabel: String,
    val versionName: String?,
    val versionCode: Long,
    val sourcePath: String,
    val splitPaths: List<String>,
    val totalSizeBytes: Long,
    val isSystemApp: Boolean,
)

data class ExportedApkResult(
    val appLabel: String,
    val outputPath: String,
    val isSplitBundle: Boolean,
    val sizeBytes: Long,
)

data class ApkManagerUiState(
    val activeTab: ApkManagerTab = ApkManagerTab.LOCAL_APKS,
    val hasAllFilesAccess: Boolean = false,
    val isScanningLocal: Boolean = false,
    val localApks: List<ApkFileItem> = emptyList(),
    val localFilter: ApkLocalFilter = ApkLocalFilter.ALL,
    val selectedLocalPaths: Set<String> = emptySet(),
    val showConfirmTrashDialog: Boolean = false,
    val isDeleting: Boolean = false,
    val isLoadingInstalled: Boolean = false,
    val installedApps: List<InstalledAppItem> = emptyList(),
    val showSystemApps: Boolean = false,
    val searchQuery: String = "",
    val exportingPackage: String? = null,
    val lastExport: ExportedApkResult? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
) {
    val filteredLocalApks: List<ApkFileItem>
        get() = when (localFilter) {
            ApkLocalFilter.ALL -> localApks
            ApkLocalFilter.STALE_OR_INSTALLED -> localApks.filter {
                it.status == ApkInstallStatus.ALREADY_INSTALLED || it.status == ApkInstallStatus.OLDER_STALE
            }
            ApkLocalFilter.NOT_INSTALLED -> localApks.filter { it.status == ApkInstallStatus.NOT_INSTALLED }
        }

    val filteredInstalledApps: List<InstalledAppItem>
        get() {
            val q = searchQuery.trim()
            return installedApps.filter { app ->
                (showSystemApps || !app.isSystemApp) &&
                    (q.isEmpty() || app.appLabel.contains(q, ignoreCase = true) || app.packageName.contains(q, ignoreCase = true))
            }
        }
}
