package com.juanjoprogram.airpodscontroller.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AapParserTest {
    private fun parse(hex: String) = AapParser.parse(hexBytes(hex))

    @Test
    fun modeNotifications() {
        ListeningMode.entries.forEach { mode ->
            assertEquals(AapEvent.ModeChanged(mode), AapParser.parse(AapPackets.setListeningMode(mode)))
        }
    }

    @Test
    fun unknownModeIsOther() {
        assertTrue(parse("04000400 0900 0D 09 000000") is AapEvent.Other)
    }

    @Test
    fun conversationalAwareness() {
        assertEquals(AapEvent.ConversationalAwareness(true), parse("04000400 0900 28 01 000000"))
        assertEquals(AapEvent.ConversationalAwareness(false), parse("04000400 0900 28 02 000000"))
    }

    @Test
    fun batteryExample() {
        val expected = BatteryState(
            right = BudBattery(100, ChargeStatus.DISCHARGING),
            left = BudBattery(99, ChargeStatus.CHARGING),
            caseBattery = BudBattery(17, ChargeStatus.DISCHARGING),
            primary = Side.RIGHT,
        )
        assertEquals(AapEvent.Battery(expected), parse("04000400040003020164020104016301010801110201"))
    }

    @Test
    fun batteryCountLargerThanDataKeepsCompleteEntries() {
        assertEquals(
            AapEvent.Battery(BatteryState(right = BudBattery(50, ChargeStatus.DISCHARGING), primary = Side.RIGHT)),
            parse("04000400 0400 FF 02 01 32 02 01 04 01"),
        )
        assertTrue(parse("04000400 0400 03") is AapEvent.Other)
    }

    @Test
    fun batteryImpossibleLevelIsNull() {
        val event = parse("04000400 0400 01 08 01 FF 04 01") as AapEvent.Battery
        assertNull(event.state.caseBattery?.level)
        assertEquals(ChargeStatus.DISCONNECTED, event.state.caseBattery?.status)
    }

    @Test
    fun batteryMergeKeepsPreviousComponents() {
        val old = BatteryState(left = BudBattery(10, ChargeStatus.DISCHARGING))
        val new = BatteryState(right = BudBattery(20, ChargeStatus.CHARGING))
        assertEquals(BatteryState(left = old.left, right = new.right), old.mergedWith(new))
    }

    @Test
    fun firstListedPodIsPrimary() {
        val leftFirst = parse("04000400 0400 02 04 01 63 02 01 02 01 64 02 01") as AapEvent.Battery
        assertEquals(Side.LEFT, leftFirst.state.primary)
        val caseFirst = parse("04000400 0400 02 08 01 11 02 01 02 01 64 02 01") as AapEvent.Battery
        assertEquals(Side.RIGHT, caseFirst.state.primary)
        val onlyCase = parse("04000400 0400 01 08 01 11 02 01") as AapEvent.Battery
        assertNull(onlyCase.state.primary)
    }

    @Test
    fun batteryMergeKeepsOrUpdatesPrimary() {
        val old = BatteryState(primary = Side.LEFT)
        assertEquals(Side.LEFT, old.mergedWith(BatteryState()).primary)
        assertEquals(Side.RIGHT, old.mergedWith(BatteryState(primary = Side.RIGHT)).primary)
    }

    @Test
    fun earDetection() {
        assertEquals(
            AapEvent.EarDetection(EarState(EarPosition.IN_EAR, EarPosition.IN_CASE)),
            parse("04000400 0600 00 02"),
        )
        assertEquals(
            AapEvent.EarDetection(EarState(EarPosition.OUT_OF_EAR, EarPosition.UNKNOWN)),
            parse("04000400 0600 01 07"),
        )
    }

    @Test
    fun emptyAndTruncatedPacketsDoNotFail() {
        assertEquals(AapEvent.Other(null, 0), AapParser.parse(ByteArray(0)))
        val full = hexBytes("04000400040003020164020104016301010801110201")
        for (size in 0 until 12) assertTrue(AapParser.parse(full.copyOf(size)) is AapEvent.Other)
        for (size in 0..full.size) AapParser.parse(full.copyOf(size))
        assertTrue(parse("04000400 0900 0D") is AapEvent.Other)
        assertTrue(parse("04000400 0600 00") is AapEvent.Other)
        assertEquals(AapEvent.Other(null, 6), parse("FFFFFFFFFFFF"))
        assertEquals(AapEvent.Other(0x1D, 8), parse("04000400 1D00 4142"))
    }
}
