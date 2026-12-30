package io.github.nrshafi.kerf.tools.autoclicker.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopReason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ExecutionMode {
    IDLE,
    RUNNING,
    PAUSED,
}

data class AutoClickerRuntimeState(
    val isServiceConnected: Boolean = false,
    val isOverlayVisible: Boolean = false,
    val executionMode: ExecutionMode = ExecutionMode.IDLE,
    val activeProfileId: String? = null,
    val completedCycles: Int = 0,
    val activeStepId: String? = null,
    val remainingMillis: Long? = null,
    val targetsVisible: Boolean = true,
    val lastStopReason: StopReason? = null,
    val orientationWarning: Boolean = false,
)

interface AutoClickerServiceHandle {
    fun showOverlay(profileId: String)
    fun hideOverlay()
    fun togglePlayPause()
    fun stopExecution(reason: StopReason)
    fun refreshActiveProfileFromRepository()
}

object AutoClickerRuntimeBridge {
    private val _state = MutableStateFlow(AutoClickerRuntimeState())
    val state: StateFlow<AutoClickerRuntimeState> = _state.asStateFlow()

    @Volatile
    private var serviceHandle: AutoClickerServiceHandle? = null

    fun attachService(handle: AutoClickerServiceHandle) {
        serviceHandle = handle
        _state.update { it.copy(isServiceConnected = true) }
    }

    fun detachService(handle: AutoClickerServiceHandle) {
        if (serviceHandle === handle) {
            serviceHandle = null
            _state.update {
                it.copy(
                    isServiceConnected = false,
                    isOverlayVisible = false,
                    executionMode = ExecutionMode.IDLE,
                    activeStepId = null,
                )
            }
        }
    }

    fun updateState(transform: (AutoClickerRuntimeState) -> AutoClickerRuntimeState) {
        _state.update(transform)
    }

    fun requestShowOverlay(profileId: String): Boolean {
        val handle = serviceHandle ?: return false
        handle.showOverlay(profileId)
        return true
    }

    fun requestHideOverlay() {
        serviceHandle?.hideOverlay()
    }

    fun requestTogglePlayPause() {
        serviceHandle?.togglePlayPause()
    }

    fun requestStop(reason: StopReason = StopReason.USER_STOPPED) {
        serviceHandle?.stopExecution(reason)
    }

    fun notifyProfileUpdated() {
        serviceHandle?.refreshActiveProfileFromRepository()
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, KerfAutoClickerService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabledServices
            .split(':')
            .any { token ->
                val parsed = ComponentName.unflattenFromString(token)
                parsed == expected
            }
    }
}
