package com.juanjoprogram.airpodscontroller.scene

import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.EarPosition
import com.juanjoprogram.airpodscontroller.protocol.EarState
import com.juanjoprogram.airpodscontroller.protocol.Side

enum class PodSlot { IN_CASE, OUT, UNKNOWN }

data class PodPlacement(
    val left: PodSlot = PodSlot.UNKNOWN,
    val right: PodSlot = PodSlot.UNKNOWN,
)

/**
 * Traduce el paquete de oreja (principal/secundario) a izquierdo/derecho.
 * UNKNOWN significa que no se puede saber: la escena conserva la última posición.
 */
fun podPlacement(ear: EarState?, battery: BatteryState): PodPlacement {
    if (ear == null) return PodPlacement(slotOf(battery.left), slotOf(battery.right))
    val primary = slotOf(ear.primary)
    val secondary = slotOf(ear.secondary)
    return when {
        battery.primary == Side.LEFT -> PodPlacement(primary, secondary)
        battery.primary == Side.RIGHT -> PodPlacement(secondary, primary)
        primary == secondary -> PodPlacement(primary, secondary)
        else -> byCharging(primary, secondary, battery)
    }
}

/** Sin saber cuál es el principal, el que está cargando es el que está en el estuche. */
private fun byCharging(first: PodSlot, second: PodSlot, battery: BatteryState): PodPlacement {
    val oneInOneOut = setOf(first, second) == setOf(PodSlot.IN_CASE, PodSlot.OUT)
    val leftCharging = battery.left?.status == ChargeStatus.CHARGING
    val rightCharging = battery.right?.status == ChargeStatus.CHARGING
    return when {
        !oneInOneOut || leftCharging == rightCharging -> PodPlacement()
        leftCharging -> PodPlacement(PodSlot.IN_CASE, PodSlot.OUT)
        else -> PodPlacement(PodSlot.OUT, PodSlot.IN_CASE)
    }
}

/** Sin detección de oreja: dentro del estuche se carga y fuera se descarga. */
private fun slotOf(battery: BudBattery?) = when (battery?.status) {
    ChargeStatus.CHARGING -> PodSlot.IN_CASE
    ChargeStatus.DISCHARGING -> PodSlot.OUT
    ChargeStatus.UNKNOWN, ChargeStatus.DISCONNECTED, null -> PodSlot.UNKNOWN
}

private fun slotOf(position: EarPosition) = when (position) {
    EarPosition.IN_EAR, EarPosition.OUT_OF_EAR -> PodSlot.OUT
    EarPosition.IN_CASE -> PodSlot.IN_CASE
    EarPosition.UNKNOWN -> PodSlot.UNKNOWN
}
