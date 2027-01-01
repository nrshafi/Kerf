package io.github.nrshafi.kerf.tools.autoclicker.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.plugin.ToolIds
import io.github.nrshafi.kerf.core.shizuku.ShizukuState
import io.github.nrshafi.kerf.shell.KerfApplication
import io.github.nrshafi.kerf.shell.KerfIntentExtras
import io.github.nrshafi.kerf.shell.MainActivity
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopReason
import io.github.nrshafi.kerf.tools.autoclicker.service.AutoClickerRuntimeBridge

class KerfAutoClickerTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val rt = AutoClickerRuntimeBridge.state.value
        qsTile?.apply {
            label = getString(R.string.tile_autoclicker)
            state = if (rt.isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val rt = AutoClickerRuntimeBridge.state.value
        if (rt.isActive) {
            AutoClickerRuntimeBridge.requestStop(StopReason.USER_STOPPED)
            qsTile?.apply {
                state = Tile.STATE_INACTIVE
                updateTile()
            }
            return
        }

        val appContainer = (applicationContext as? KerfApplication)?.appContainer
        if (appContainer?.shizukuBridge?.state?.value is ShizukuState.Ready) {
            val activeId = rt.activeProfileId
                ?: appContainer.clickProfileRepository.payload.value.activeProfileId
                ?: "starter-single-tap"
            val started = AutoClickerRuntimeBridge.requestStart(activeId)
            if (started) {
                qsTile?.apply {
                    state = Tile.STATE_ACTIVE
                    updateTile()
                }
                return
            }
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(KerfIntentExtras.EXTRA_START_TOOL, ToolIds.AUTO_CLICKER)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                REQUEST_CODE_AUTO_CLICKER_TILE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private companion object {
        const val REQUEST_CODE_AUTO_CLICKER_TILE = 4104
    }
}
