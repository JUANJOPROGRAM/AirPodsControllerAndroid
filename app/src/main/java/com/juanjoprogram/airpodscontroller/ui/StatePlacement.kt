package com.juanjoprogram.airpodscontroller.ui

import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.EarPosition
import com.juanjoprogram.airpodscontroller.scene.PodPlacement
import com.juanjoprogram.airpodscontroller.scene.PodSlot
import com.juanjoprogram.airpodscontroller.scene.podPlacement

/** Dónde dibujar cada audífono: primero lo que diga BLE de cada lado y, si no, los datos AAP. */
fun AirPodsUiState.podPlacement(): PodPlacement {
    val known = when {
        ear == null -> podPlacement(battery)
        else -> PodPlacement(
            left = earPositions?.left?.toSlot() ?: PodSlot.UNKNOWN,
            right = earPositions?.right?.toSlot() ?: PodSlot.UNKNOWN,
        )
    }
    val placement = PodPlacement(
        left = sidePositions?.left?.toSlot() ?: known.left,
        right = sidePositions?.right?.toSlot() ?: known.right,
    )
    // En modo limitado están conectados y en uso: sin más datos se dibujan fuera.
    return if (connection == ConnectionState.Limitado && placement == PodPlacement()) {
        PodPlacement(PodSlot.OUT, PodSlot.OUT)
    } else {
        placement
    }
}

private fun EarPosition.toSlot(): PodSlot? = when (this) {
    EarPosition.IN_EAR, EarPosition.OUT_OF_EAR -> PodSlot.OUT
    EarPosition.IN_CASE -> PodSlot.IN_CASE
    EarPosition.UNKNOWN -> null
}
