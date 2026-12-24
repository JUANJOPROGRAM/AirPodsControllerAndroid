package com.juanjoprogram.airpodscontroller.diagnostics

import com.juanjoprogram.airpodscontroller.protocol.AapPackets
import com.juanjoprogram.airpodscontroller.protocol.AapParser

/** Reglas de privacidad del registro. Kotlin puro. */
object Redaction {
    private val mac = Regex("(?i)(?<![0-9A-FX])((?:[0-9A-FX]{2}[:-]){3})(?:[0-9A-FX]{2}[:-]){2}[0-9A-FX]{2}(?![0-9A-FX])")

    // Solo estos opcodes se sabe que no llevan nombre ni número de serie.
    private val safeOpcodes = setOf(
        AapPackets.OPCODE_BATTERY,
        AapPackets.OPCODE_EAR_DETECTION,
        AapPackets.OPCODE_CONTROL,
        AapPackets.OPCODE_NOTIFICATIONS,
        AapPackets.OPCODE_FEATURES,
    )

    /** Deja visibles solo los 3 primeros bytes de cada dirección MAC. */
    fun redactMacs(text: String): String = mac.replace(text) { match ->
        val prefix = match.groupValues[1]
        val s = prefix.last()
        "${prefix}XX${s}XX${s}XX"
    }

    fun hex(data: ByteArray): String = data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    /** Texto de un paquete AAP para el registro. */
    fun describePacket(data: ByteArray): String {
        val opcode = AapParser.opcode(data)
        return when {
            opcode != null && opcode in safeOpcodes -> hex(data)
            opcode != null -> "opcode %02X, %d bytes (contenido omitido)".format(opcode, data.size)
            // Saludo y su respuesta
            isHandshake(data) -> maskedHex(data)
            else -> "sin cabecera AAP, ${data.size} bytes: ${maskedHex(data.copyOf(minOf(8, data.size)))}"
        }
    }

    /** Hexadecimal ocultando tramos de texto legible (podrían ser nombres o series). */
    fun maskedHex(data: ByteArray): String {
        val hidden = BooleanArray(data.size)
        var start = 0
        for (i in 0..data.size) {
            val printable = i < data.size && data[i].toInt() in 0x20..0x7E
            if (!printable) {
                if (i - start >= 4) hidden.fill(true, start, i)
                start = i + 1
            }
        }
        return data.indices.joinToString(" ") { if (hidden[it]) "**" else "%02X".format(data[it].toInt() and 0xFF) }
    }

    private fun isHandshake(data: ByteArray) =
        data.size >= 4 && (data[0].toInt() == 0x00 || data[0].toInt() == 0x01) &&
            data[1].toInt() == 0x00 && data[2].toInt() == 0x04 && data[3].toInt() == 0x00
}
