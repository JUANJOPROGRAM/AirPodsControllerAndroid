package com.juanjoprogram.airpodscontroller.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Test

fun hexBytes(hex: String): ByteArray {
    val clean = hex.replace(" ", "")
    return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

class AapPacketsTest {
    private fun check(expected: String, actual: ByteArray) = assertArrayEquals(hexBytes(expected), actual)

    @Test
    fun initializationPackets() {
        check("00 00 04 00 01 00 02 00 00 00 00 00 00 00 00 00", AapPackets.handshake())
        check("04 00 04 00 4D 00 FF 00 00 00 00 00 00 00", AapPackets.enableFeatures())
        check("04 00 04 00 0F 00 FF FF FF FF", AapPackets.requestNotifications())
        check("04 00 04 00 09 00 34 01 00 00 00", AapPackets.allowOffMode())
    }

    @Test
    fun listeningModes() {
        check("04 00 04 00 09 00 0D 01 00 00 00", AapPackets.setListeningMode(ListeningMode.OFF))
        check("04 00 04 00 09 00 0D 02 00 00 00", AapPackets.setListeningMode(ListeningMode.NOISE_CANCELLATION))
        check("04 00 04 00 09 00 0D 03 00 00 00", AapPackets.setListeningMode(ListeningMode.TRANSPARENCY))
        check("04 00 04 00 09 00 0D 04 00 00 00", AapPackets.setListeningMode(ListeningMode.ADAPTIVE))
    }

    @Test
    fun conversationalAwareness() {
        check("04 00 04 00 09 00 28 01 00 00 00", AapPackets.setConversationalAwareness(true))
        check("04 00 04 00 09 00 28 02 00 00 00", AapPackets.setConversationalAwareness(false))
    }
}
