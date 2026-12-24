package com.juanjoprogram.airpodscontroller.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode

fun modeText(context: Context, mode: ListeningMode): String = context.getString(
    when (mode) {
        ListeningMode.OFF -> R.string.mode_off
        ListeningMode.NOISE_CANCELLATION -> R.string.mode_cancellation
        ListeningMode.TRANSPARENCY -> R.string.mode_transparency
        ListeningMode.ADAPTIVE -> R.string.mode_adaptive
    },
)

fun modeText(context: Context, state: AirPodsUiState): String = when {
    state.pendingMode != null -> context.getString(R.string.mode_pending, modeText(context, state.pendingMode))
    state.unconfirmedMode != null ->
        context.getString(R.string.mode_unconfirmed, modeText(context, state.unconfirmedMode))
    state.currentMode != null -> modeText(context, state.currentMode)
    else -> context.getString(R.string.mode_unknown)
}

fun connectionText(context: Context, state: ConnectionState): String = when (state) {
    ConnectionState.SinPermiso -> context.getString(R.string.state_no_permission)
    ConnectionState.BluetoothApagado -> context.getString(R.string.state_bluetooth_off)
    ConnectionState.SinDispositivo -> context.getString(R.string.state_no_device)
    ConnectionState.Desconectado -> context.getString(R.string.state_disconnected)
    ConnectionState.Conectando -> context.getString(R.string.state_connecting)
    ConnectionState.Conectado -> context.getString(R.string.state_connected)
    ConnectionState.Limitado -> context.getString(R.string.state_limited)
    is ConnectionState.Error -> state.mensaje
}

fun Context.safeStartActivity(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Algunos dispositivos carecen de pantalla para la acción solicitada.
    }
}
