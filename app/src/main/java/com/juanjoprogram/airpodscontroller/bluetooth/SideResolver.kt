package com.juanjoprogram.airpodscontroller.bluetooth

import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.EarPosition
import com.juanjoprogram.airpodscontroller.protocol.EarState
import com.juanjoprogram.airpodscontroller.protocol.Side
import com.juanjoprogram.airpodscontroller.protocol.SidePositions

/**
 * Decide qué audífono está en el estuche. El aviso de posición solo habla de principal y
 * secundario, y llega antes que la batería, que es la que nombra los lados. Con uno dentro y
 * otro fuera se espera a la carga (el que carga es el que está dentro) en vez de usar el
 * principal anterior, que puede haber cambiado y mostraría el lado contrario. Kotlin puro.
 */
class SideResolver {
    private var ear: EarState? = null
    private var earAt = 0L
    private var battery = BatteryState()
    private var batteryAt = Long.MIN_VALUE / 2

    fun onEar(state: EarState, nowMs: Long) {
        // Un aviso repetido no reinicia la espera.
        if (state == ear) return
        ear = state
        earAt = nowMs
    }

    /** [merged] es la batería ya combinada con los avisos anteriores. */
    fun onBattery(merged: BatteryState, nowMs: Long) {
        battery = merged
        batteryAt = nowMs
    }

    fun reset() {
        ear = null
        battery = BatteryState()
        batteryAt = Long.MIN_VALUE / 2
    }

    /** null mientras no se sepa: la animación conserva lo último. */
    fun resolve(nowMs: Long): SidePositions? {
        val current = ear ?: return null
        val inCase = listOf(current.primary, current.secondary).count { it == EarPosition.IN_CASE }
        val unknown = current.primary == EarPosition.UNKNOWN || current.secondary == EarPosition.UNKNOWN
        val waited = nowMs - earAt >= WAIT_MS
        if (inCase == 1 && !unknown) {
            val outside = if (current.primary == EarPosition.IN_CASE) current.secondary else current.primary
            val leftCharging = battery.left?.status == ChargeStatus.CHARGING
            val rightCharging = battery.right?.status == ChargeStatus.CHARGING
            val fresh = batteryAt >= earAt - RECENT_MS || waited
            if (fresh && leftCharging != rightCharging) {
                return if (leftCharging) {
                    SidePositions(EarPosition.IN_CASE, outside)
                } else {
                    SidePositions(outside, EarPosition.IN_CASE)
                }
            }
        }
        // Los dos dentro o los dos fuera: el orden no cambia lo que se dibuja.
        val sameForBoth = !unknown && inCase != 1
        if (!sameForBoth && !waited) return null
        return when (battery.primary) {
            Side.LEFT -> SidePositions(current.primary, current.secondary)
            Side.RIGHT -> SidePositions(current.secondary, current.primary)
            null -> if (sameForBoth) SidePositions(current.primary, current.secondary) else null
        }
    }

    companion object {
        /** Margen para que llegue la batería tras un cambio de posición. */
        const val WAIT_MS = 4_000L

        /** La batería puede llegar justo antes que el aviso de posición. */
        private const val RECENT_MS = 1_000L
    }
}
