package io.github.nrshafi.kerf.tools.appinspect

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppInspectorViewModel(
    private val application: Application,
    private val dispatchers: CoroutineDispatchers,
    private val initialPackageName: String? = null,
) : ViewModel() {

    private val repo = AppInspectorRepository()
    private val _uiState = MutableStateFlow(AppInspectorUiState())
    val uiState: StateFlow<AppInspectorUiState> = _uiState.asStateFlow()

    init {
        loadApps()
        if (!initialPackageName.isNullOrBlank()) {
            openPackage(initialPackageName)
        }
    }

    fun loadApps() {
        val includeSystem = _uiState.value.includeSystemApps
        _uiState.update { it.copy(isLoadingList = true) }
        viewModelScope.launch {
            try {
                val list = withContext(dispatchers.io) {
                    repo.listInstalledApps(application.packageManager, includeSystem)
                }
                _uiState.update { it.copy(isLoadingList = false, apps = list) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update { it.copy(isLoadingList = false, statusMessage = ex.message ?: "Unable to list apps") }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleSystemApps() {
        _uiState.update { it.copy(includeSystemApps = !it.includeSystemApps) }
        loadApps()
    }

    fun openPackage(packageName: String) {
        _uiState.update { it.copy(isLoadingDetail = true, selectedDetail = null, activeTab = AppInspectTab.OVERVIEW) }
        viewModelScope.launch {
            try {
                val detail = withContext(dispatchers.io) {
                    repo.inspectPackage(application.packageManager, packageName)
                }
                _uiState.update {
                    it.copy(
                        isLoadingDetail = false,
                        selectedDetail = detail,
                        statusMessage = if (detail == null) "Unable to inspect $packageName" else null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update { it.copy(isLoadingDetail = false, statusMessage = ex.message ?: "Inspection failed") }
            }
        }
    }

    fun closeDetail() {
        _uiState.update { it.copy(selectedDetail = null, isLoadingDetail = false) }
    }

    fun setActiveTab(tab: AppInspectTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun toggleExportedOnly() {
        _uiState.update { it.copy(exportedOnly = !it.exportedOnly) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val application: Application,
        private val dispatchers: CoroutineDispatchers,
        private val initialPackageName: String? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppInspectorViewModel(
                application = application,
                dispatchers = dispatchers,
                initialPackageName = initialPackageName,
            ) as T
        }
    }
}
