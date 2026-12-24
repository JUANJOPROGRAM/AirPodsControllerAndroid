package com.juanjoprogram.airpodscontroller.bluetooth

import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.EarState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode

sealed interface ConnectionState {
    data object SinPermiso : ConnectionState
    data object BluetoothApagado : ConnectionState
    data object SinDispositivo : ConnectionState
    data object Desconectado : ConnectionState
    data object Conectando : ConnectionState
    data object Conectado : ConnectionState
    data class Error(val mensaje: String, val detalle: String) : ConnectionState
}

data class AirPodsUiState(
    val connection: ConnectionState = ConnectionState.Desconectado,
    val deviceName: String? = null,
    val candidates: List<AirPodsDevice> = emptyList(),
    /** Último modo confirmado por el auricular. */
    val currentMode: ListeningMode? = null,
    /** Modo pedido y aún sin respuesta. */
    val pendingMode: ListeningMode? = null,
    /** Orden enviada sin confirmar tras 2 s. */
    val unconfirmedMode: ListeningMode? = null,
    val battery: BatteryState = BatteryState(),
    val ear: EarState? = null,
    val conversationalAwareness: Boolean? = null,
    val diagnosticsRunning: Boolean = false,
)
