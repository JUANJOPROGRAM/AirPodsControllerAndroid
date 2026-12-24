package com.juanjoprogram.airpodscontroller.protocol

/** Interpreta un paquete recibido. Nunca lanza excepciones. */
object AapParser {
    private const val HEADER_SIZE = 6
    private const val BATTERY_ENTRY_SIZE = 5

    /** Opcode (16 bits, little endian) o null si no tiene cabecera AAP de datos. */
    fun opcode(packet: ByteArray): Int? {
        if (packet.size < HEADER_SIZE) return null
        if (packet.u(0) != 0x04 || packet.u(1) != 0x00 || packet.u(2) != 0x04 || packet.u(3) != 0x00) return null
        return packet.u(4) or (packet.u(5) shl 8)
    }

    fun parse(packet: ByteArray): AapEvent {
        val opcode = opcode(packet)
        val event = when (opcode) {
            AapPackets.OPCODE_CONTROL -> parseControl(packet)
            AapPackets.OPCODE_BATTERY -> parseBattery(packet)
            AapPackets.OPCODE_EAR_DETECTION -> parseEar(packet)
            else -> null
        }
        return event ?: AapEvent.Other(opcode, packet.size)
    }

    private fun parseControl(packet: ByteArray): AapEvent? {
        if (packet.size < 8) return null
        val value = packet.u(7)
        return when (packet.u(6)) {
            AapPackets.ID_LISTENING_MODE -> ListeningMode.fromCode(value)?.let { AapEvent.ModeChanged(it) }
            AapPackets.ID_CONVERSATIONAL_AWARENESS -> when (value) {
                0x01 -> AapEvent.ConversationalAwareness(true)
                0x02 -> AapEvent.ConversationalAwareness(false)
                else -> null
            }
            else -> null
        }
    }

    // Si n es mayor que los datos, solo se leen las entradas completas.
    private fun parseBattery(packet: ByteArray): AapEvent? {
        if (packet.size < 7) return null
        val count = minOf(packet.u(6), (packet.size - 7) / BATTERY_ENTRY_SIZE)
        var state = BatteryState()
        repeat(count) { index ->
            val offset = 7 + index * BATTERY_ENTRY_SIZE
            if (packet.u(offset + 1) != 0x01 || packet.u(offset + 4) != 0x01) return@repeat
            val battery = BudBattery(
                level = packet.u(offset + 2).takeIf { it <= 100 },
                status = when (packet.u(offset + 3)) {
                    0x01 -> ChargeStatus.CHARGING
                    0x02 -> ChargeStatus.DISCHARGING
                    0x04 -> ChargeStatus.DISCONNECTED
                    else -> ChargeStatus.UNKNOWN
                },
            )
            state = when (packet.u(offset)) {
                0x02 -> state.copy(right = battery, primary = state.primary ?: Side.RIGHT)
                0x04 -> state.copy(left = battery, primary = state.primary ?: Side.LEFT)
                0x08 -> state.copy(caseBattery = battery)
                else -> state
            }
        }
        return if (state == BatteryState()) null else AapEvent.Battery(state)
    }

    private fun parseEar(packet: ByteArray): AapEvent? {
        if (packet.size < 8) return null
        return AapEvent.EarDetection(EarState(earPosition(packet.u(6)), earPosition(packet.u(7))))
    }

    private fun earPosition(value: Int) = when (value) {
        0x00 -> EarPosition.IN_EAR
        0x01 -> EarPosition.OUT_OF_EAR
        0x02 -> EarPosition.IN_CASE
        else -> EarPosition.UNKNOWN
    }

    private fun ByteArray.u(index: Int) = this[index].toInt() and 0xFF
}
