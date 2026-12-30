package io.github.nrshafi.kerf.tools.light.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.shell.KerfApplication
import io.github.nrshafi.kerf.tools.light.engine.TorchState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class KerfTorchTileService : TileService() {
    private var scope: CoroutineScope? = null
    private var observeJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        val appContainer = (applicationContext as? KerfApplication)?.appContainer ?: return
        appContainer.torchController.refreshCapabilities()
        val currentScope = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
        observeJob?.cancel()
        observeJob = currentScope.launch {
            appContainer.torchController.state.collect { torchState ->
                applyTileState(torchState)
            }
        }
    }

    override fun onStopListening() {
        observeJob?.cancel()
        observeJob = null
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val appContainer = (applicationContext as? KerfApplication)?.appContainer ?: return
        val currentScope = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
        currentScope.launch {
            val savedStrength = withTimeoutOrNull(250L) {
                appContainer.preferencesRepository.preferencesFlow.first().light.defaultLedStrength
            } ?: 0
            appContainer.torchController.toggle(savedStrength)
            applyTileState(appContainer.torchController.state.value)
        }
    }

    private fun applyTileState(torchState: TorchState) {
        qsTile?.apply {
            label = getString(R.string.tile_torch)
            state = when {
                !torchState.isAvailable || torchState.isBusyOrUnavailable -> Tile.STATE_UNAVAILABLE
                torchState.isOn -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            updateTile()
        }
    }
}
