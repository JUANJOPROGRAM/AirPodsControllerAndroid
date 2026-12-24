package com.juanjoprogram.airpodscontroller.protocol

/** Modos de escucha con el código que usa AAP. */
enum class ListeningMode(val code: Int) {
    OFF(0x01),
    NOISE_CANCELLATION(0x02),
    TRANSPARENCY(0x03),
    ADAPTIVE(0x04);

    companion object {
        fun fromCode(code: Int): ListeningMode? = entries.firstOrNull { it.code == code }
    }
}

enum class ChargeStatus { UNKNOWN, CHARGING, DISCHARGING, DISCONNECTED }

/** [level] es null si el valor recibido no tiene sentido. */
data class BudBattery(val level: Int?, val status: ChargeStatus)

enum class Side { LEFT, RIGHT }

data class BatteryState(
    val left: BudBattery? = null,
    val right: BudBattery? = null,
    val caseBattery: BudBattery? = null,
    /** Audífono principal: el primero listado en el paquete de batería. */
    val primary: Side? = null,
) {
    /** Las notificaciones pueden traer solo algunos componentes: se conserva lo anterior. */
    fun mergedWith(newer: BatteryState) = BatteryState(
        left = newer.left ?: left,
        right = newer.right ?: right,
        caseBattery = newer.caseBattery ?: caseBattery,
        primary = newer.primary ?: primary,
    )
}

enum class EarPosition { IN_EAR, OUT_OF_EAR, IN_CASE, UNKNOWN }

data class EarState(val primary: EarPosition, val secondary: EarPosition)

/** Posición ya resuelta por lado. */
data class SidePositions(val left: EarPosition, val right: EarPosition)

sealed interface AapEvent {
    data class ModeChanged(val mode: ListeningMode) : AapEvent
    data class Battery(val state: BatteryState) : AapEvent
    data class EarDetection(val state: EarState) : AapEvent
    data class ConversationalAwareness(val enabled: Boolean) : AapEvent

    /** Paquete desconocido, corto o corrupto. No guarda el contenido. */
    data class Other(val opcode: Int?, val length: Int) : AapEvent
}
