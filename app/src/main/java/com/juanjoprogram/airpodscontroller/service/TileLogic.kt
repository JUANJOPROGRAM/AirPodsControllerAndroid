package com.juanjoprogram.airpodscontroller.service

import android.service.quicksettings.Tile
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode

/** Lógica pura del azulejo, separada para poder probarla en la JVM. */

internal enum class TileAction { CAMBIAR_MODO, ABRIR_PANEL, CONECTAR }

/** Qué hace un toque en el azulejo. */
internal fun tileAction(connection: ConnectionState): TileAction = when (connection) {
    ConnectionState.Conectado -> TileAction.CAMBIAR_MODO
    ConnectionState.Limitado -> TileAction.ABRIR_PANEL
    else -> TileAction.CONECTAR
}

/** Encendido solo con control. En limitado queda apagado, pero se puede tocar. */
internal fun tileState(connection: ConnectionState): Int =
    if (connection == ConnectionState.Conectado) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE

/** Modo que muestra el azulejo, o null si no se sabe. */
internal fun tileMode(state: AirPodsUiState): ListeningMode? =
    if (state.connection == ConnectionState.Conectado) state.pendingMode ?: state.currentMode else null

/** Rotación al tocar: cancelación, ambiente, adaptativo. */
internal fun nextTileMode(mode: ListeningMode?): ListeningMode = when (mode) {
    ListeningMode.NOISE_CANCELLATION -> ListeningMode.TRANSPARENCY
    ListeningMode.TRANSPARENCY -> ListeningMode.ADAPTIVE
    else -> ListeningMode.NOISE_CANCELLATION
}
