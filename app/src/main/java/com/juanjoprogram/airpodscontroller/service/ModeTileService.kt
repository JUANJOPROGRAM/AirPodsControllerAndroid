package com.juanjoprogram.airpodscontroller.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.TileService
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.ui.ControlActivity
import com.juanjoprogram.airpodscontroller.ui.connectionText
import com.juanjoprogram.airpodscontroller.ui.modeIcon
import com.juanjoprogram.airpodscontroller.ui.modeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Azulejo de Ajustes rápidos: cancelación, ambiente y adaptativo en rotación.
 * Al mantenerlo pulsado se abre [ControlActivity].
 */
class ModeTileService : TileService() {
    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        airPodsRepository.refresh()
        scope?.cancel()
        scope = MainScope().also { scope ->
            scope.launch { airPodsRepository.state.collect { render(it) } }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val state = airPodsRepository.state.value
        when (tileAction(state.connection)) {
            TileAction.CAMBIAR_MODO ->
                airPodsRepository.setMode(nextTileMode(state.pendingMode ?: state.currentMode))
            TileAction.ABRIR_PANEL -> if (isLocked) unlockAndRun { openPanel() } else openPanel()
            TileAction.CONECTAR -> {
                airPodsRepository.connect()
                AirPodsService.start(this)
            }
        }
    }

    // La versión con Intent solo se usa antes de Android 14, donde la otra no existe.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openPanel() {
        val intent = Intent(this, ControlActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun render(state: AirPodsUiState) {
        val tile = qsTile ?: return
        val connected = state.connection == ConnectionState.Conectado
        val detail = if (connected) modeText(this, state) else connectionText(this, state.connection)
        val name = getString(R.string.tile_label)
        tile.state = tileState(state.connection)
        tile.icon = Icon.createWithResource(this, modeIcon(tileMode(state)))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.label = name
            tile.subtitle = detail
        } else {
            tile.label = detail
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tile.contentDescription = name
            tile.stateDescription = detail
        } else {
            // Sin stateDescription, el modo se lee junto al nombre.
            tile.contentDescription = "$name, $detail"
        }
        tile.updateTile()
    }
}
