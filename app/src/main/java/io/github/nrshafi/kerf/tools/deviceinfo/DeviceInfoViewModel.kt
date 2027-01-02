package io.github.nrshafi.kerf.tools.deviceinfo

import android.app.Application
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DeviceInfoViewModel(
    private val application: Application,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DeviceInfoUiState())
    val uiState: StateFlow<DeviceInfoUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null

    init {
        loadSnapshot()
    }

    fun loadSnapshot() {
        viewModelScope.launch {
            val snap = withContext(dispatchers.io) {
                DeviceInfoCollector.collectSnapshot(application)
            }
            _uiState.update { it.copy(isLoading = false, snapshot = snap) }
        }
    }

    fun startLivePolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch {
            while (isActive) {
                val (soc, memory) = withContext(dispatchers.io) {
                    DeviceInfoCollector.collectSocCpuInfo() to DeviceInfoCollector.collectMemoryStorage(application)
                }
                _uiState.update { state ->
                    val current = state.snapshot ?: return@update state
                    state.copy(snapshot = current.copy(soc = soc, memory = memory))
                }
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    fun stopLivePolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun onBatteryChanged(intent: Intent?) {
        val parsed = DeviceInfoCollector.parseBatteryIntent(application, intent)
        _uiState.update { it.copy(battery = parsed) }
    }

    fun setSelectedSection(section: DeviceInfoSection) {
        _uiState.update { it.copy(selectedSection = section) }
    }

    fun toggleSensorMonitor() {
        _uiState.update {
            val next = !it.sensorMonitorExpanded
            it.copy(
                sensorMonitorExpanded = next,
                liveSensorReadings = if (next) it.liveSensorReadings else emptyMap(),
            )
        }
    }

    fun updateSensorReading(type: Int, values: FloatArray) {
        val reading = LiveSensorReading(
            type = type,
            label = DeviceInfoFormatter.sensorLabelForType(type),
            formattedValue = DeviceInfoFormatter.formatSensorValues(type, values),
            unit = DeviceInfoFormatter.sensorUnitForType(type),
        )
        _uiState.update { state ->
            state.copy(liveSensorReadings = state.liveSensorReadings + (type to reading))
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    override fun onCleared() {
        stopLivePolling()
    }

    private companion object {
        const val POLL_INTERVAL_MS = 2_000L
    }

    class Factory(
        private val application: Application,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DeviceInfoViewModel(application, dispatchers) as T
        }
    }
}
