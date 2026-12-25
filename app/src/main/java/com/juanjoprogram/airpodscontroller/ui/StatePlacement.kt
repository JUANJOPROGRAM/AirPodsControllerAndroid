package com.juanjoprogram.airpodscontroller.ui

import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.EarPosition
import com.juanjoprogram.airpodscontroller.scene.PodPlacement
import com.juanjoprogram.airpodscontroller.scene.PodSlot
import com.juanjoprogram.airpodscontroller.scene.podPlacement

/**
 * Dónde dibujar cada audífono: primero lo que diga BLE de cada lado y, si no, los datos AAP.
 * Desconectados, el estuche está cerrado con los dos dentro; mientras conecta sigue como estaba.
 */
fun AirPodsUiState.podPlacement(): PodPlacement {
    val open = when (connection) {
        ConnectionState.Conectado, ConnectionState.Limitado -> true
        ConnectionState.Conectando -> null
        else -> return PodPlacement(PodSlot.IN_CASE, PodSlot.IN_CASE, open = false)
    }
    val known = when {
        ear == null -> podPlacement(battery)
        else -> PodPlacement(
            left = earPositions?.left?.toSlot() ?: PodSlot.UNKNOWN,
            right = earPositions?.right?.toSlot() ?: PodSlot.UNKNOWN,
        )
    }
    return PodPlacement(
        left = sidePositions?.left?.toSlot() ?: known.left,
        right = sidePositions?.right?.toSlot() ?: known.right,
        open = open,
    )
}

private fun EarPosition.toSlot(): PodSlot? = when (this) {
    EarPosition.IN_EAR, EarPosition.OUT_OF_EAR -> PodSlot.OUT
    EarPosition.IN_CASE -> PodSlot.IN_CASE
    EarPosition.UNKNOWN -> null
}
