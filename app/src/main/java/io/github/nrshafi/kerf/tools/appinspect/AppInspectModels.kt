package io.github.nrshafi.kerf.tools.appinspect

enum class AppInspectTab(val label: String) {
    OVERVIEW("Overview"),
    PERMISSIONS("Permissions"),
    COMPONENTS("Components"),
}

data class InstalledAppSummary(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val isSystemApp: Boolean,
    val isDebuggable: Boolean,
    val allowBackup: Boolean,
    val splitCount: Int,
    val apkSizeBytes: Long,
)

data class AppPermissionEntry(
    val name: String,
    val shortName: String,
    val isDangerous: Boolean,
    val isGranted: Boolean,
)

data class AppComponentEntry(
    val kind: String,
    val name: String,
    val exported: Boolean,
    val requiredPermission: String?,
) {
    val isUnguardedExported: Boolean
        get() = AppInspectorLogic.classifyUnguardedExported(exported, requiredPermission)
}

data class AppInspectDetail(
    val summary: InstalledAppSummary,
    val permissions: List<AppPermissionEntry>,
    val components: List<AppComponentEntry>,
    val signingCertSha256List: List<String>,
    val hasMultipleSigners: Boolean,
    val dangerousCount: Int,
    val grantedDangerousCount: Int,
    val unguardedExportedCount: Int,
)

data class AppInspectorUiState(
    val isLoadingList: Boolean = true,
    val apps: List<InstalledAppSummary> = emptyList(),
    val searchQuery: String = "",
    val includeSystemApps: Boolean = false,
    val isLoadingDetail: Boolean = false,
    val selectedDetail: AppInspectDetail? = null,
    val activeTab: AppInspectTab = AppInspectTab.OVERVIEW,
    val exportedOnly: Boolean = true,
    val statusMessage: String? = null,
) {
    val visibleApps: List<InstalledAppSummary>
        get() {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) return apps
            return apps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
}
