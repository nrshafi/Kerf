package io.github.nrshafi.kerf.tools.vault

import kotlinx.serialization.Serializable

@Serializable
data class VaultFileMetadata(
    val originalName: String,
    val mimeType: String,
    val originalSizeBytes: Long,
    val lockedAtEpochMs: Long,
)

data class VaultEntryItem(
    val path: String,
    val fileName: String,
    val sizeBytes: Long,
    val modifiedEpochMs: Long,
)

data class SelectedVaultSource(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val writableLocalPath: String? = null,
    val isProtectedByExclusion: Boolean = false,
)

sealed interface VaultCryptoResult {
    data class Locked(
        val outputPathOrUri: String,
        val vaultFileName: String,
        val encryptedBytes: Long,
        val originalMovedToTrash: Boolean,
        val trashNote: String? = null,
    ) : VaultCryptoResult

    data class Unlocked(
        val outputPathOrUri: String,
        val originalName: String,
        val restoredBytes: Long,
    ) : VaultCryptoResult

    data class Error(val reason: String) : VaultCryptoResult
}

enum class VaultTab(val label: String) {
    LOCK("Lock file"),
    UNLOCK("Vault & unlock"),
}

data class VaultUiState(
    val activeTab: VaultTab = VaultTab.LOCK,
    val hasAllFilesAccess: Boolean = false,
    val selectedSource: SelectedVaultSource? = null,
    val moveOriginalToTrash: Boolean = false,
    val vaultEntries: List<VaultEntryItem> = emptyList(),
    val isBusy: Boolean = false,
    val busyMessage: String? = null,
    val lastResult: VaultCryptoResult? = null,
    val pendingTrashEntry: VaultEntryItem? = null,
    val statusMessage: String? = null,
)
