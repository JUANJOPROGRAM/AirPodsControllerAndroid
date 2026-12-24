package com.juanjoprogram.airpodscontroller.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Cabeceras sin cifrar de capturas publicadas; la parte cifrada se rellena con ceros.
class ProximityParserTest {
    private fun advert(status: String, pods: String, flagsAndCase: String) =
        hexBytes("07 19 01 0E 20 $status $pods $flagsAndCase 31 00 00" + " 00".repeat(16))

    private fun parse(status: String, pods: String, flagsAndCase: String) =
        ProximityParser.parse(advert(status, pods, flagsAndCase))!!

    @Test
    fun leftPrimaryUsesLowNibbleForLeft() {
        val reading = parse("2B", "89", "54")
        assertEquals(90, reading.battery.left?.level)
        assertEquals(80, reading.battery.right?.level)
        assertEquals(40, reading.battery.caseBattery?.level)
        assertEquals(Side.LEFT, reading.battery.primary)
        assertEquals(SidePositions(EarPosition.IN_EAR, EarPosition.IN_EAR), reading.positions)
    }

    @Test
    fun rightPrimarySwapsSides() {
        val reading = parse("0B", "98", "94")
        assertEquals(90, reading.battery.left?.level)
        assertEquals(80, reading.battery.right?.level)
        assertEquals(Side.RIGHT, reading.battery.primary)
    }

    @Test
    fun earBitsFollowThePrimary() {
        assertEquals(SidePositions(EarPosition.IN_EAR, EarPosition.OUT_OF_EAR), parse("22", "AA", "B5").positions)
        assertEquals(SidePositions(EarPosition.IN_EAR, EarPosition.OUT_OF_EAR), parse("09", "AA", "B5").positions)
    }

    @Test
    fun senderInCase() {
        // Principal derecho dentro del estuche y cargando.
        val right = parse("51", "89", "94")
        assertEquals(EarPosition.IN_CASE, right.positions.right)
        assertEquals(EarPosition.OUT_OF_EAR, right.positions.left)
        assertEquals(ChargeStatus.CHARGING, right.battery.right?.status)
        assertEquals(ChargeStatus.DISCHARGING, right.battery.left?.status)
        // Principal izquierdo dentro.
        val left = parse("71", "98", "94")
        assertEquals(EarPosition.IN_CASE, left.positions.left)
        assertEquals(ChargeStatus.CHARGING, left.battery.left?.status)
        assertEquals(ChargeStatus.DISCHARGING, left.battery.right?.status)
    }

    @Test
    fun otherPodInCase() {
        val reading = parse("31", "98", "A4")
        assertEquals(EarPosition.IN_CASE, reading.positions.right)
        assertEquals(EarPosition.OUT_OF_EAR, reading.positions.left)
        assertEquals(ChargeStatus.CHARGING, reading.battery.right?.status)
    }

    @Test
    fun bothInCaseAndCaseCharging() {
        val reading = parse("75", "A9", "F4")
        assertEquals(SidePositions(EarPosition.IN_CASE, EarPosition.IN_CASE), reading.positions)
        assertEquals(ChargeStatus.CHARGING, reading.battery.caseBattery?.status)
    }

    @Test
    fun unknownLevels() {
        val reading = parse("00", "F8", "8F")
        assertNull(reading.battery.left)
        assertEquals(80, reading.battery.right?.level)
        assertNull(reading.battery.caseBattery)
        assertEquals(SidePositions(EarPosition.UNKNOWN, EarPosition.OUT_OF_EAR), reading.positions)
    }

    @Test
    fun invalidDataIsIgnored() {
        assertNull(ProximityParser.parse(ByteArray(0)))
        assertNull(ProximityParser.parse(hexBytes("07 19 01 0E 20 2B")))
        assertNull(ProximityParser.parse(hexBytes("10 05 01 0E 20 2B 89 54 31 00 00")))
        assertNull(ProximityParser.parse(hexBytes("07 19 07 0E 20 2B 89 54 31 00 00")))
        val full = advert("2B", "89", "54")
        for (size in 0..full.size) ProximityParser.parse(full.copyOf(size))
    }

    /** Lecturas reales de la copia: los dos dentro, sale cada uno por separado, salen los dos. */
    @Test
    fun laCopiaSeSitúaPorLaCarga() {
        fun read(status: Int, levels: Int, flags: Int) = ProximityParser.parse(
            ByteArray(27).also { data ->
                listOf(0x07, 0x19, 0x01, 0x27, 0x20, status, levels, flags, 0x34, 0x00, 0x04)
                    .forEachIndexed { i, value -> data[i] = value.toByte() }
            },
        )!!
        val inside = EarPosition.IN_CASE
        val outside = EarPosition.OUT_OF_EAR

        val both = read(0x75, 0x9A, 0x33)
        assertEquals(SidePositions(inside, inside), both.positions)
        assertEquals(90, both.battery.left?.level)
        assertEquals(100, both.battery.right?.level)
        assertEquals(30, both.battery.caseBattery?.level)

        assertEquals("fuera el derecho", SidePositions(inside, outside), read(0x75, 0x9A, 0x11).positions)
        assertEquals("fuera el izquierdo", SidePositions(outside, inside), read(0x75, 0x9A, 0x21).positions)

        val none = read(0x71, 0x9A, 0x0C)
        assertEquals(SidePositions(outside, outside), none.positions)
        assertEquals(null, none.battery.caseBattery)
    }
}
