package io.github.nrshafi.kerf.tools.vault

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import io.github.nrshafi.kerf.core.storage.TrashManager
import io.github.nrshafi.kerf.core.storage.TrashMoveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.file.Path

class VaultViewModel(
    private val repository: VaultRepository,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        VaultUiState(hasAllFilesAccess = StoragePermissionHelper.hasAllFilesAccess()),
    )
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    init {
        refreshEntries()
    }

    fun onResumeCheckPermission() {
        val granted = StoragePermissionHelper.hasAllFilesAccess()
        _uiState.update { it.copy(hasAllFilesAccess = granted) }
        if (granted) {
            refreshEntries()
        }
    }

    fun setActiveTab(tab: VaultTab) {
        _uiState.update { it.copy(activeTab = tab, lastResult = null) }
        if (tab == VaultTab.UNLOCK) {
            refreshEntries()
        }
    }

    fun refreshEntries() {
        viewModelScope.launch {
            val granted = StoragePermissionHelper.hasAllFilesAccess()
            val list = if (granted) {
                withContext(dispatchers.io) { repository.listVaultEntries() }
            } else {
                emptyList()
            }
            _uiState.update { it.copy(hasAllFilesAccess = granted, vaultEntries = list) }
        }
    }

    fun onSourcePicked(uriString: String) {
        viewModelScope.launch {
            val source = withContext(dispatchers.io) { repository.resolveSource(uriString) }
            _uiState.update {
                it.copy(
                    selectedSource = source,
                    moveOriginalToTrash = false,
                    lastResult = null,
                    statusMessage = if (source == null) "Could not open selected file" else null,
                )
            }
        }
    }

    fun setMoveOriginalToTrash(enabled: Boolean) {
        _uiState.update { state ->
            val src = state.selectedSource
            val allowed = src != null && !src.writableLocalPath.isNullOrBlank() && !src.isProtectedByExclusion && state.hasAllFilesAccess
            state.copy(moveOriginalToTrash = if (allowed) enabled else false)
        }
    }

    fun lockSelectedToVaultFolder(passphrase: CharArray) {
        val state = _uiState.value
        val source = state.selectedSource ?: run {
            java.util.Arrays.fill(passphrase, '\u0000')
            return
        }
        if (state.isBusy) {
            java.util.Arrays.fill(passphrase, '\u0000')
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = "Encrypting with AES-256-GCM...", lastResult = null) }
            try {
                val result = withContext(dispatchers.io) {
                    repository.lockToVaultFolder(
                        source = source,
                        passphrase = passphrase,
                        moveOriginalToTrash = state.moveOriginalToTrash,
                    )
                }
                val entries = if (result is VaultCryptoResult.Locked) {
                    withContext(dispatchers.io) { repository.listVaultEntries() }
                } else {
                    state.vaultEntries
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = null,
                        lastResult = result,
                        vaultEntries = entries,
                        selectedSource = if (result is VaultCryptoResult.Locked) null else it.selectedSource,
                        moveOriginalToTrash = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                _uiState.update { it.copy(isBusy = false, busyMessage = null) }
                throw cancelled
            } finally {
                java.util.Arrays.fill(passphrase, '\u0000')
            }
        }
    }

    fun lockSelectedToSafUri(destinationUriString: String, passphrase: CharArray) {
        val state = _uiState.value
        val source = state.selectedSource ?: run {
            java.util.Arrays.fill(passphrase, '\u0000')
            return
        }
        if (state.isBusy) {
            java.util.Arrays.fill(passphrase, '\u0000')
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = "Encrypting to selected location...", lastResult = null) }
            try {
                val result = withContext(dispatchers.io) {
                    repository.lockToSafUri(
                        source = source,
                        destinationUriString = destinationUriString,
                        passphrase = passphrase,
                    )
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = null,
                        lastResult = result,
                        selectedSource = if (result is VaultCryptoResult.Locked) null else it.selectedSource,
                    )
                }
            } catch (cancelled: CancellationException) {
                _uiState.update { it.copy(isBusy = false, busyMessage = null) }
                throw cancelled
            } finally {
                java.util.Arrays.fill(passphrase, '\u0000')
            }
        }
    }

    fun unlockToFolder(sourceUriOrPath: String, passphrase: CharArray) {
        if (_uiState.value.isBusy) {
            java.util.Arrays.fill(passphrase, '\u0000')
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = "Decrypting and verifying tags...", lastResult = null) }
            try {
                val result = withContext(dispatchers.io) {
                    repository.unlockLocalOrUriToFolder(sourceUriOrPath, passphrase)
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = null,
                        lastResult = result,
                    )
                }
            } catch (cancelled: CancellationException) {
                _uiState.update { it.copy(isBusy = false, busyMessage = null) }
                throw cancelled
            } finally {
                java.util.Arrays.fill(passphrase, '\u0000')
            }
        }
    }

    fun unlockToSafUri(sourceUriOrPath: String, destinationUriString: String, passphrase: CharArray) {
        if (_uiState.value.isBusy) {
            java.util.Arrays.fill(passphrase, '\u0000')
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = "Decrypting to selected location...", lastResult = null) }
            try {
                val result = withContext(dispatchers.io) {
                    repository.unlockToSafUri(sourceUriOrPath, destinationUriString, passphrase)
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = null,
                        lastResult = result,
                    )
                }
            } catch (cancelled: CancellationException) {
                _uiState.update { it.copy(isBusy = false, busyMessage = null) }
                throw cancelled
            } finally {
                java.util.Arrays.fill(passphrase, '\u0000')
            }
        }
    }

    fun requestTrashEntry(entry: VaultEntryItem) {
        _uiState.update { it.copy(pendingTrashEntry = entry) }
    }

    fun dismissTrashDialog() {
        _uiState.update { it.copy(pendingTrashEntry = null) }
    }

    fun confirmTrashEntry() {
        val entry = _uiState.value.pendingTrashEntry ?: return
        _uiState.update { it.copy(pendingTrashEntry = null, isBusy = true, busyMessage = "Moving to Trash...") }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { repository.moveVaultEntryToTrash(entry) }
            val updated = withContext(dispatchers.io) { repository.listVaultEntries() }
            val msg = when (result) {
                is TrashMoveResult.Moved -> "Moved ${entry.fileName} to Trash"
                is TrashMoveResult.Rejected -> result.reason
                is TrashMoveResult.SkippedSymlink -> "Skipped symbolic link"
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    busyMessage = null,
                    vaultEntries = updated,
                    statusMessage = msg,
                )
            }
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val application: Application,
        private val trashManager: TrashManager,
        private val mediaScanHelper: MediaScanHelper,
        private val dispatchers: CoroutineDispatchers,
        private val isPathProtectedForDeletion: (Path) -> Boolean,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return VaultViewModel(
                repository = VaultRepository(
                    application = application,
                    trashManager = trashManager,
                    mediaScanHelper = mediaScanHelper,
                    isPathProtectedForDeletion = isPathProtectedForDeletion,
                ),
                dispatchers = dispatchers,
            ) as T
        }
    }
}
