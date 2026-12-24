package com.juanjoprogram.airpodscontroller.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import com.juanjoprogram.airpodscontroller.ui.connectionText
import com.juanjoprogram.airpodscontroller.ui.modeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Azulejo de Ajustes rápidos: cancelación, ambiente y adaptativo en rotación. */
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
        if (state.connection != ConnectionState.Conectado) {
            airPodsRepository.connect()
            AirPodsService.start(this)
            return
        }
        val next = when (state.pendingMode ?: state.currentMode) {
            ListeningMode.NOISE_CANCELLATION -> ListeningMode.TRANSPARENCY
            ListeningMode.TRANSPARENCY -> ListeningMode.ADAPTIVE
            else -> ListeningMode.NOISE_CANCELLATION
        }
        airPodsRepository.setMode(next)
    }

    private fun render(state: AirPodsUiState) {
        val tile = qsTile ?: return
        val connected = state.connection == ConnectionState.Conectado
        val detail = if (connected) modeText(this, state) else connectionText(this, state.connection)
        tile.state = when {
            connected -> Tile.STATE_ACTIVE
            state.connection == ConnectionState.Limitado -> Tile.STATE_UNAVAILABLE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.label = getString(R.string.tile_label)
            tile.subtitle = detail
        } else {
            tile.label = detail
        }
        tile.updateTile()
    }
}
