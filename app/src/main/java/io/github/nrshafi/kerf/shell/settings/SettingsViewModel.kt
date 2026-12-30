package io.github.nrshafi.kerf.shell.settings

import android.app.Application
import android.content.ComponentName
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.designsystem.ThemeMode
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import io.github.nrshafi.kerf.core.storage.AppPreferencesRepository
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.CrashLogEntry
import io.github.nrshafi.kerf.core.storage.CrashLogStore
import io.github.nrshafi.kerf.core.storage.ExclusionRegistry
import io.github.nrshafi.kerf.core.storage.SafTreePathResolver
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PermissionsSnapshot(
    val allFilesAccess: Boolean = false,
    val mediaReadAccess: Boolean = false,
    val shizukuStatusLabel: String = "Not installed",
    val autoClickerServiceEnabled: Boolean = false,
)

data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = true,
    val dynamicColorSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    val oledBlackEnabled: Boolean = false,
    val permissions: PermissionsSnapshot = PermissionsSnapshot(),
    val recentCrashLogs: List<CrashLogEntry> = emptyList(),
    val excludedFolders: List<String> = emptyList(),
)

class SettingsViewModel(
    private val application: Application,
    private val preferencesRepository: AppPreferencesRepository,
    private val exclusionRegistry: ExclusionRegistry,
    private val crashLogStore: CrashLogStore,
    private val shizukuBridge: ShizukuBridge,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val permissions = MutableStateFlow(PermissionsSnapshot())
    private val crashLogs = MutableStateFlow<List<CrashLogEntry>>(emptyList())

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferencesFlow,
        permissions,
        crashLogs,
        shizukuBridge.state,
    ) { prefs, perms, logs, shizukuState ->
        exclusionRegistry.update(prefs.excludedFolderPaths)
        SettingsUiState(
            themeMode = prefs.themeMode,
            dynamicColorEnabled = prefs.dynamicColorEnabled,
            dynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            oledBlackEnabled = prefs.oledBlackEnabled,
            permissions = perms.copy(shizukuStatusLabel = shizukuState.shortLabel),
            recentCrashLogs = logs,
            excludedFolders = exclusionRegistry.currentPaths(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(excludedFolders = exclusionRegistry.currentPaths()),
    )

    init {
        refreshDiagnostics()
    }

    fun refreshDiagnostics() {
        shizukuBridge.refresh()
        viewModelScope.launch {
            val perms = withContext(dispatchers.io) {
                PermissionsSnapshot(
                    allFilesAccess = StoragePermissionHelper.hasAllFilesAccess(),
                    mediaReadAccess = StoragePermissionHelper.hasMediaReadPermission(application),
                    shizukuStatusLabel = shizukuBridge.state.value.shortLabel,
                    autoClickerServiceEnabled = isAutoClickerServiceEnabled(),
                )
            }
            val logs = withContext(dispatchers.io) {
                crashLogStore.readRecentLogs(limit = 5)
            }
            permissions.value = perms
            crashLogs.value = logs
        }
    }

    private fun isAutoClickerServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            application.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val target = ComponentName(
            application.packageName,
            "${application.packageName}.tools.autoclicker.service.KerfAutoClickerService",
        )
        val fullName = target.flattenToString()
        val shortName = target.flattenToShortString()
        return enabledServices.split(':').any {
            it.equals(fullName, ignoreCase = true) || it.equals(shortName, ignoreCase = true)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setDynamicColorEnabled(enabled) }
    }

    fun setOledBlackEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setOledBlackEnabled(enabled) }
    }

    fun addExcludedFolder(rawInput: String): String? {
        val externalRoot = Environment.getExternalStorageDirectory().toPath()
        val resolved = SafTreePathResolver.resolveUserFolderInput(rawInput, externalRoot)
            ?: return "Enter a valid folder inside internal storage (e.g. Documents/Private)"
        val updated = (exclusionRegistry.currentPaths() + resolved).toSet()
        exclusionRegistry.update(updated)
        viewModelScope.launch { preferencesRepository.addExcludedFolder(resolved) }
        return null
    }

    fun removeExcludedFolder(path: String) {
        val updated = exclusionRegistry.currentPaths().filterNot { it == path }
        exclusionRegistry.update(updated)
        viewModelScope.launch { preferencesRepository.removeExcludedFolder(path) }
    }

    fun clearCrashLogs() {
        viewModelScope.launch {
            withContext(dispatchers.io) { crashLogStore.clearLogs() }
            crashLogs.value = emptyList()
        }
    }

    class Factory(
        private val application: Application,
        private val preferencesRepository: AppPreferencesRepository,
        private val exclusionRegistry: ExclusionRegistry,
        private val crashLogStore: CrashLogStore,
        private val shizukuBridge: ShizukuBridge,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                application = application,
                preferencesRepository = preferencesRepository,
                exclusionRegistry = exclusionRegistry,
                crashLogStore = crashLogStore,
                shizukuBridge = shizukuBridge,
                dispatchers = dispatchers,
            ) as T
        }
    }
}
