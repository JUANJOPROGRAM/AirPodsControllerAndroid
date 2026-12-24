package com.juanjoprogram.airpodscontroller.bluetooth

import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.EarState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import com.juanjoprogram.airpodscontroller.protocol.SidePositions

sealed interface ConnectionState {
    data object SinPermiso : ConnectionState
    data object BluetoothApagado : ConnectionState
    data object SinDispositivo : ConnectionState
    data object Desconectado : ConnectionState
    data object Conectando : ConnectionState
    data object Conectado : ConnectionState

    /** Conectado al sistema, pero este Android no abre el canal de control. */
    data object Limitado : ConnectionState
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
    /** [ear] por lado; null mientras no se sepa cuál es cuál. */
    val earPositions: SidePositions? = null,
    /** Posición por lado leída por BLE; solo sin canal AAP. */
    val sidePositions: SidePositions? = null,
    val conversationalAwareness: Boolean? = null,
    val diagnosticsRunning: Boolean = false,
)
