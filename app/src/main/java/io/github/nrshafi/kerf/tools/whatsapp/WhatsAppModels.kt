package io.github.nrshafi.kerf.tools.whatsapp

enum class WhatsAppAccount(val label: String) {
    PERSONAL("WhatsApp"),
    BUSINESS("WhatsApp Business"),
}

enum class WhatsAppCleanupTab(val label: String) {
    SENT_COPIES("Sent copies"),
    LARGE_VIDEOS("Large videos"),
    VOICE_NOTES("Voice notes"),
    BY_AGE("By age"),
}

enum class WhatsAppAgeBucket(val label: String, val minDaysInclusive: Int) {
    OVER_1_YEAR("> 1 year", 365),
    SIX_TO_TWELVE_MONTHS("6–12 months", 180),
    THREE_TO_SIX_MONTHS("3–6 months", 90),
    ONE_TO_THREE_MONTHS("1–3 months", 30),
    UNDER_30_DAYS("Last 30 days", 0),
    ;

    companion object {
        private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

        fun fromTimestamp(lastModifiedMillis: Long, nowMillis: Long): WhatsAppAgeBucket {
            val ageDays = ((nowMillis - lastModifiedMillis).coerceAtLeast(0L)) / DAY_MILLIS
            return when {
                ageDays >= OVER_1_YEAR.minDaysInclusive -> OVER_1_YEAR
                ageDays >= SIX_TO_TWELVE_MONTHS.minDaysInclusive -> SIX_TO_TWELVE_MONTHS
                ageDays >= THREE_TO_SIX_MONTHS.minDaysInclusive -> THREE_TO_SIX_MONTHS
                ageDays >= ONE_TO_THREE_MONTHS.minDaysInclusive -> ONE_TO_THREE_MONTHS
                else -> UNDER_30_DAYS
            }
        }
    }
}

data class WhatsAppMediaItem(
    val path: String,
    val name: String,
    val parentPath: String,
    val account: WhatsAppAccount,
    val folderCategory: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val isSentCopy: Boolean,
    val isVideo: Boolean,
    val isVoiceNote: Boolean,
    val ageBucket: WhatsAppAgeBucket,
)

data class WhatsAppScanResult(
    val items: List<WhatsAppMediaItem>,
    val detectedAccounts: Set<WhatsAppAccount>,
    val scannedRoots: List<String>,
    val skippedCount: Int,
) {
    val totalBytes: Long
        get() = items.sumOf { it.sizeBytes.coerceAtLeast(0L) }
}

object WhatsAppCleanupFilters {
    val videoSizeThresholdsMb: List<Int> = listOf(5, 10, 25, 50)
    const val DEFAULT_LARGE_VIDEO_MIN_BYTES: Long = 10L * 1024L * 1024L

    fun filterItems(
        items: List<WhatsAppMediaItem>,
        accountFilter: WhatsAppAccount?,
        tab: WhatsAppCleanupTab,
        largeVideoMinBytes: Long = DEFAULT_LARGE_VIDEO_MIN_BYTES,
        ageBucketFilter: WhatsAppAgeBucket? = null,
    ): List<WhatsAppMediaItem> {
        val byAccount = if (accountFilter == null) {
            items
        } else {
            items.filter { it.account == accountFilter }
        }
        val filtered = when (tab) {
            WhatsAppCleanupTab.SENT_COPIES -> byAccount.filter { it.isSentCopy }
            WhatsAppCleanupTab.LARGE_VIDEOS -> byAccount.filter { it.isVideo && it.sizeBytes >= largeVideoMinBytes }
            WhatsAppCleanupTab.VOICE_NOTES -> byAccount.filter { it.isVoiceNote }
            WhatsAppCleanupTab.BY_AGE -> if (ageBucketFilter == null) {
                byAccount
            } else {
                byAccount.filter { it.ageBucket == ageBucketFilter }
            }
        }
        return when (tab) {
            WhatsAppCleanupTab.BY_AGE -> filtered.sortedWith(
                compareBy<WhatsAppMediaItem>({ it.lastModifiedMillis }).thenByDescending { it.sizeBytes },
            )
            else -> filtered.sortedByDescending { it.sizeBytes }
        }
    }
}

sealed interface WhatsAppUiState {
    data object NeedsPermission : WhatsAppUiState
    data object Idle : WhatsAppUiState
    data class Scanning(val scannedFiles: Int, val currentFolder: String) : WhatsAppUiState
    data class Loaded(
        val allItems: List<WhatsAppMediaItem>,
        val detectedAccounts: Set<WhatsAppAccount>,
        val scannedRoots: List<String>,
        val skippedCount: Int,
        val accountFilter: WhatsAppAccount? = null,
        val activeTab: WhatsAppCleanupTab = WhatsAppCleanupTab.SENT_COPIES,
        val largeVideoMinBytes: Long = WhatsAppCleanupFilters.DEFAULT_LARGE_VIDEO_MIN_BYTES,
        val ageBucketFilter: WhatsAppAgeBucket? = null,
        val selectedPaths: Set<String> = emptySet(),
        val showConfirmTrashDialog: Boolean = false,
        val isMovingToTrash: Boolean = false,
        val statusMessage: String? = null,
    ) : WhatsAppUiState {
        val totalBytes: Long
            get() = allItems.sumOf { it.sizeBytes.coerceAtLeast(0L) }

        val visibleItems: List<WhatsAppMediaItem>
            get() = WhatsAppCleanupFilters.filterItems(
                items = allItems,
                accountFilter = accountFilter,
                tab = activeTab,
                largeVideoMinBytes = largeVideoMinBytes,
                ageBucketFilter = ageBucketFilter,
            )

        val selectedBytes: Long
            get() = allItems.filter { it.path in selectedPaths }.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }

    data class Error(val message: String) : WhatsAppUiState
}
