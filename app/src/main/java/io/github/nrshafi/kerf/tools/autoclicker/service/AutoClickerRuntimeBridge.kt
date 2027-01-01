package io.github.nrshafi.kerf.tools.autoclicker.service

import io.github.nrshafi.kerf.tools.autoclicker.domain.StopReason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ExecutionMode {
    IDLE,
    COUNTDOWN,
    RUNNING,
    PAUSED,
}

data class AutoClickerRuntimeState(
    val executionMode: ExecutionMode = ExecutionMode.IDLE,
    val activeProfileId: String? = null,
    val completedCycles: Int = 0,
    val activeStepId: String? = null,
    val countdownSeconds: Int = 0,
    val remainingMillis: Long? = null,
    val lastStopReason: StopReason? = null,
    val orientationWarning: Boolean = false,
) {
    val isActive: Boolean
        get() = executionMode != ExecutionMode.IDLE
}

interface AutoClickerRunnerHandle {
    fun start(profileId: String): Boolean
    fun togglePlayPause()
    fun stop(reason: StopReason)
    fun refreshActiveProfileFromRepository()
}

object AutoClickerRuntimeBridge {
    private val _state = MutableStateFlow(AutoClickerRuntimeState())
    val state: StateFlow<AutoClickerRuntimeState> = _state.asStateFlow()

    @Volatile
    private var runnerHandle: AutoClickerRunnerHandle? = null

    fun attachRunner(handle: AutoClickerRunnerHandle) {
        runnerHandle = handle
    }

    fun detachRunner(handle: AutoClickerRunnerHandle) {
        if (runnerHandle === handle) {
            runnerHandle = null
            _state.update {
                it.copy(
                    executionMode = ExecutionMode.IDLE,
                    activeStepId = null,
                    countdownSeconds = 0,
                    remainingMillis = null,
                )
            }
        }
    }

    fun updateState(transform: (AutoClickerRuntimeState) -> AutoClickerRuntimeState) {
        _state.update(transform)
    }

    fun requestStart(profileId: String): Boolean {
        val handle = runnerHandle ?: return false
        return handle.start(profileId)
    }

    fun requestTogglePlayPause() {
        runnerHandle?.togglePlayPause()
    }

    fun requestStop(reason: StopReason = StopReason.USER_STOPPED) {
        runnerHandle?.stop(reason)
    }

    fun notifyProfileUpdated() {
        runnerHandle?.refreshActiveProfileFromRepository()
    }
}
