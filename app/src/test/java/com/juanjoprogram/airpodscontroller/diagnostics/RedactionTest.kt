package com.juanjoprogram.airpodscontroller.diagnostics

import com.juanjoprogram.airpodscontroller.protocol.hexBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Las direcciones de estas pruebas son inventadas.
class RedactionTest {
    @Test
    fun macsKeepOnlyThreeBytes() {
        assertEquals("a AA:BB:CC:XX:XX:XX b", Redaction.redactMacs("a AA:BB:CC:11:22:33 b"))
        assertEquals("aa-bb-cc-XX-XX-XX", Redaction.redactMacs("aa-bb-cc-11-22-33"))
        assertEquals("XX:XX:XX:XX:XX:XX", Redaction.redactMacs("XX:XX:XX:XX:22:33"))
        assertEquals(
            "AA:BB:CC:XX:XX:XX, DD:EE:FF:XX:XX:XX",
            Redaction.redactMacs("AA:BB:CC:11:22:33, DD:EE:FF:44:55:66"),
        )
    }

    @Test
    fun otherTextIsUntouched() {
        val text = "12:30:45.123 74ec2172-0bad-4d01-8f77-997b2be0722a 04 00 04 00"
        assertEquals(text, Redaction.redactMacs(text))
    }

    @Test
    fun informationPacketHidesContent() {
        val text = Redaction.describePacket(hexBytes("04000400 1D00 53455249414C"))
        assertEquals("opcode 1D, 12 bytes (contenido omitido)", text)
    }

    @Test
    fun unknownOpcodesHideContent() {
        assertFalse(Redaction.describePacket(hexBytes("04000400 3100 DEADBEEF")).contains("DE AD"))
    }

    @Test
    fun knownPacketsShowHex() {
        assertEquals("04 00 04 00 06 00 00 01", Redaction.describePacket(hexBytes("04000400 0600 00 01")))
    }

    @Test
    fun readableRunsAreMasked() {
        assertEquals("FE ** ** ** ** 00 41", Redaction.maskedHex(hexBytes("FE 41424344 00 41")))
    }

    @Test
    fun logIsCircularAndRedacts() {
        val log = DiagnosticLog(capacity = 3) { 0L }
        repeat(5) { log.add("línea $it AA:BB:CC:11:22:33") }
        assertEquals(3, log.lines.value.size)
        assertTrue(log.lines.value.first().contains("línea 2"))
        assertFalse(log.text().contains("11:22:33"))
    }
}
