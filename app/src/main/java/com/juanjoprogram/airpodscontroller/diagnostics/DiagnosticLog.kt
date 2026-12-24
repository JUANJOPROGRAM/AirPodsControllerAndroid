package com.juanjoprogram.airpodscontroller.diagnostics

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Registro circular en memoria. Toda línea pasa por el filtro de direcciones MAC. */
class DiagnosticLog(
    private val capacity: Int = 1000,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val buffer = ArrayDeque<String>()
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    @Synchronized
    fun add(message: String) {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date(clock()))
        buffer.addLast("$time ${Redaction.redactMacs(message)}")
        while (buffer.size > capacity) buffer.removeFirst()
        _lines.value = buffer.toList()
    }

    fun tx(data: ByteArray) = add("TX ${Redaction.describePacket(data)}")

    fun rx(data: ByteArray) = add("RX ${Redaction.describePacket(data)}")

    fun text(): String = _lines.value.joinToString("\n")
}
