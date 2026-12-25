package com.juanjoprogram.airpodscontroller.scene

import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus

enum class PodSlot { IN_CASE, OUT, UNKNOWN }

data class PodPlacement(
    val left: PodSlot = PodSlot.UNKNOWN,
    val right: PodSlot = PodSlot.UNKNOWN,
    /** Tapa del estuche; null conserva como estaba. */
    val open: Boolean? = true,
)

/**
 * Posición según la carga, que nombra cada lado.
 * UNKNOWN significa que no se puede saber: la escena conserva la última posición.
 */
fun podPlacement(battery: BatteryState) = PodPlacement(slotOf(battery.left), slotOf(battery.right))

/** Sin detección de oreja: dentro del estuche se carga y fuera se descarga. */
private fun slotOf(battery: BudBattery?) = when (battery?.status) {
    ChargeStatus.CHARGING -> PodSlot.IN_CASE
    ChargeStatus.DISCHARGING -> PodSlot.OUT
    ChargeStatus.UNKNOWN, ChargeStatus.DISCONNECTED, null -> PodSlot.UNKNOWN
}
