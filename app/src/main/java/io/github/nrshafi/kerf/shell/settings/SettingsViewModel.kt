package io.github.nrshafi.kerf.shell.settings

import android.app.Application
import android.os.Build
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.core.net.toUri
import io.github.nrshafi.kerf.BuildConfig
import io.github.nrshafi.kerf.core.designsystem.ThemeMode
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import io.github.nrshafi.kerf.core.storage.AppPreferencesRepository
import io.github.nrshafi.kerf.core.storage.BackupDryRunPreview
import io.github.nrshafi.kerf.core.storage.BackupRestoreMode
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.CrashLogEntry
import io.github.nrshafi.kerf.core.storage.CrashLogStore
import io.github.nrshafi.kerf.core.storage.ExclusionRegistry
import io.github.nrshafi.kerf.core.storage.KerfBackupManager
import io.github.nrshafi.kerf.core.storage.SafTreePathResolver
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.charset.StandardCharsets

data class PermissionsSnapshot(
    val allFilesAccess: Boolean = false,
    val mediaReadAccess: Boolean = false,
    val shizukuStatusLabel: String = "Not installed",
    val offlineVerified: Boolean = true,
    val forbiddenPermissionsFound: List<String> = emptyList(),
)

data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = true,
    val dynamicColorSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    val oledBlackEnabled: Boolean = false,
    val permissions: PermissionsSnapshot = PermissionsSnapshot(),
    val recentCrashLogs: List<CrashLogEntry> = emptyList(),
    val excludedFolders: List<String> = emptyList(),
    val backupBusy: Boolean = false,
    val pendingBackupPreview: BackupDryRunPreview? = null,
    val backupStatusMessage: String? = null,
    val isRunningSelfTest: Boolean = false,
    val selfTestChecks: List<SelfTestCheck> = emptyList(),
    val selfTestReport: String? = null,
)

private data class SettingsAsyncState(
    val permissions: PermissionsSnapshot = PermissionsSnapshot(),
    val crashLogs: List<CrashLogEntry> = emptyList(),
    val backupBusy: Boolean = false,
    val pendingBackupPreview: BackupDryRunPreview? = null,
    val backupStatusMessage: String? = null,
    val isRunningSelfTest: Boolean = false,
    val selfTestChecks: List<SelfTestCheck> = emptyList(),
    val selfTestReport: String? = null,
)

class SettingsViewModel(
    private val application: Application,
    private val preferencesRepository: AppPreferencesRepository,
    private val exclusionRegistry: ExclusionRegistry,
    private val crashLogStore: CrashLogStore,
    private val shizukuBridge: ShizukuBridge,
    private val backupManager: KerfBackupManager,
    private val isAutoClickerRunnerAttached: () -> Boolean,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val asyncState = MutableStateFlow(SettingsAsyncState())

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferencesFlow,
        asyncState,
        shizukuBridge.state,
    ) { prefs, aux, shizukuState ->
        exclusionRegistry.update(prefs.excludedFolderPaths)
        SettingsUiState(
            themeMode = prefs.themeMode,
            dynamicColorEnabled = prefs.dynamicColorEnabled,
            dynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            oledBlackEnabled = prefs.oledBlackEnabled,
            permissions = aux.permissions.copy(shizukuStatusLabel = shizukuState.shortLabel),
            recentCrashLogs = aux.crashLogs,
            excludedFolders = exclusionRegistry.currentPaths(),
            backupBusy = aux.backupBusy,
            pendingBackupPreview = aux.pendingBackupPreview,
            backupStatusMessage = aux.backupStatusMessage,
            isRunningSelfTest = aux.isRunningSelfTest,
            selfTestChecks = aux.selfTestChecks,
            selfTestReport = aux.selfTestReport,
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
                val audit = HardwareSelfTestRunner.auditManifestPermissions(application)
                PermissionsSnapshot(
                    allFilesAccess = StoragePermissionHelper.hasAllFilesAccess(),
                    mediaReadAccess = StoragePermissionHelper.hasMediaReadPermission(application),
                    shizukuStatusLabel = shizukuBridge.state.value.shortLabel,
                    offlineVerified = audit.isOfflineClean,
                    forbiddenPermissionsFound = audit.forbiddenFound,
                )
            }
            val logs = withContext(dispatchers.io) {
                crashLogStore.readRecentLogs(limit = 5)
            }
            asyncState.value = asyncState.value.copy(
                permissions = perms,
                crashLogs = logs,
            )
        }
    }

    fun runHardwareSelfTest() {
        if (asyncState.value.isRunningSelfTest) return
        asyncState.value = asyncState.value.copy(isRunningSelfTest = true)
        viewModelScope.launch {
            val checks = withContext(dispatchers.io) {
                HardwareSelfTestRunner.runAll(
                    context = application,
                    shizukuBridge = shizukuBridge,
                    isAutoClickerRunnerAttached = isAutoClickerRunnerAttached(),
                )
            }
            val report = HardwareSelfTestFormatter.formatReport(
                appVersionName = BuildConfig.VERSION_NAME,
                appVersionCode = BuildConfig.VERSION_CODE,
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                androidRelease = Build.VERSION.RELEASE ?: "unknown",
                sdkInt = Build.VERSION.SDK_INT,
                checks = checks,
            )
            asyncState.value = asyncState.value.copy(
                isRunningSelfTest = false,
                selfTestChecks = checks,
                selfTestReport = report,
            )
        }
    }

    fun exportBackupToUri(uriString: String) {
        if (asyncState.value.backupBusy) return
        asyncState.value = asyncState.value.copy(backupBusy = true, backupStatusMessage = null)
        viewModelScope.launch {
            val resultMessage = withContext(dispatchers.io) {
                try {
                    val jsonText = backupManager.buildBackupJson()
                    application.contentResolver.openOutputStream(uriString.toUri())?.use { out ->
                        out.write(jsonText.toByteArray(StandardCharsets.UTF_8))
                        out.flush()
                    } ?: throw IOException("Unable to open destination file")
                    "Backup exported cleanly (vault, trash, and logs excluded)"
                } catch (ex: IOException) {
                    "Backup export failed: ${ex.message ?: "I/O error"}"
                } catch (_: SecurityException) {
                    "Export denied for selected destination"
                }
            }
            asyncState.value = asyncState.value.copy(
                backupBusy = false,
                backupStatusMessage = resultMessage,
            )
        }
    }

    fun previewBackupFromUri(uriString: String) {
        if (asyncState.value.backupBusy) return
        asyncState.value = asyncState.value.copy(backupBusy = true, backupStatusMessage = null)
        viewModelScope.launch {
            val outcome = withContext(dispatchers.io) {
                try {
                    val raw = application.contentResolver.openInputStream(uriString.toUri())?.use { input ->
                        input.readBytes().toString(StandardCharsets.UTF_8)
                    } ?: return@withContext Result.failure<BackupDryRunPreview>(IOException("Unable to read selected file"))
                    backupManager.previewBackup(raw)
                } catch (ex: IOException) {
                    Result.failure(ex)
                } catch (_: SecurityException) {
                    Result.failure(SecurityException("Read permission denied for selected file"))
                }
            }
            outcome.fold(
                onSuccess = { preview ->
                    asyncState.value = asyncState.value.copy(
                        backupBusy = false,
                        pendingBackupPreview = preview,
                    )
                },
                onFailure = { ex ->
                    asyncState.value = asyncState.value.copy(
                        backupBusy = false,
                        backupStatusMessage = "Restore rejected: ${ex.message ?: "invalid backup"}",
                    )
                },
            )
        }
    }

    fun dismissBackupPreview() {
        asyncState.value = asyncState.value.copy(pendingBackupPreview = null)
    }

    fun applyPendingBackup(mode: BackupRestoreMode) {
        val preview = asyncState.value.pendingBackupPreview ?: return
        asyncState.value = asyncState.value.copy(
            backupBusy = true,
            pendingBackupPreview = null,
            backupStatusMessage = null,
        )
        viewModelScope.launch {
            val msg = withContext(dispatchers.io) {
                try {
                    val result = backupManager.applyBackup(preview, mode)
                    "Restored (${mode.label}): ${result.restoredCounters} counter(s), ${result.restoredClickProfiles} click profile(s), ${result.restoredSorterRules} sorter rule(s)"
                } catch (ex: Exception) {
                    "Restore failed: ${ex.message ?: ex.javaClass.simpleName}"
                }
            }
            asyncState.value = asyncState.value.copy(
                backupBusy = false,
                backupStatusMessage = msg,
            )
            refreshDiagnostics()
        }
    }

    fun clearBackupStatusMessage() {
        asyncState.value = asyncState.value.copy(backupStatusMessage = null)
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
            asyncState.value = asyncState.value.copy(crashLogs = emptyList())
        }
    }

    class Factory(
        private val application: Application,
        private val preferencesRepository: AppPreferencesRepository,
        private val exclusionRegistry: ExclusionRegistry,
        private val crashLogStore: CrashLogStore,
        private val shizukuBridge: ShizukuBridge,
        private val backupManager: KerfBackupManager,
        private val isAutoClickerRunnerAttached: () -> Boolean,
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
                backupManager = backupManager,
                isAutoClickerRunnerAttached = isAutoClickerRunnerAttached,
                dispatchers = dispatchers,
            ) as T
        }
    }
}
