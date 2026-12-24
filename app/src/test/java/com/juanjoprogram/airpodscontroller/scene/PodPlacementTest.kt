package com.juanjoprogram.airpodscontroller.scene

import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.EarPosition
import com.juanjoprogram.airpodscontroller.protocol.EarState
import com.juanjoprogram.airpodscontroller.protocol.Side
import org.junit.Assert.assertEquals
import org.junit.Test

class PodPlacementTest {
    private val charging = BudBattery(80, ChargeStatus.CHARGING)
    private val discharging = BudBattery(80, ChargeStatus.DISCHARGING)
    private val mixed = EarState(EarPosition.IN_CASE, EarPosition.IN_EAR)

    @Test
    fun noEarDataIsUnknown() {
        assertEquals(PodPlacement(), podPlacement(null, BatteryState(primary = Side.LEFT)))
    }

    @Test
    fun primarySideDecidesOrder() {
        assertEquals(
            PodPlacement(PodSlot.IN_CASE, PodSlot.OUT),
            podPlacement(mixed, BatteryState(primary = Side.LEFT)),
        )
        assertEquals(
            PodPlacement(PodSlot.OUT, PodSlot.IN_CASE),
            podPlacement(mixed, BatteryState(primary = Side.RIGHT)),
        )
    }

    @Test
    fun withoutPrimaryEqualPositionsStillWork() {
        val both = EarState(EarPosition.OUT_OF_EAR, EarPosition.IN_EAR)
        assertEquals(PodPlacement(PodSlot.OUT, PodSlot.OUT), podPlacement(both, BatteryState()))
    }

    @Test
    fun withoutPrimaryChargingBreaksTheTie() {
        assertEquals(
            PodPlacement(PodSlot.OUT, PodSlot.IN_CASE),
            podPlacement(mixed, BatteryState(left = discharging, right = charging)),
        )
        assertEquals(
            PodPlacement(PodSlot.IN_CASE, PodSlot.OUT),
            podPlacement(mixed, BatteryState(left = charging, right = discharging)),
        )
    }

    @Test
    fun undecidableIsUnknown() {
        assertEquals(PodPlacement(), podPlacement(mixed, BatteryState()))
        assertEquals(PodPlacement(), podPlacement(mixed, BatteryState(left = charging, right = charging)))
        val partial = EarState(EarPosition.UNKNOWN, EarPosition.IN_EAR)
        assertEquals(PodPlacement(), podPlacement(partial, BatteryState(left = charging)))
    }

    @Test
    fun sinDeteccionDeOrejaDecideLaCarga() {
        val battery = BatteryState(
            left = BudBattery(100, ChargeStatus.CHARGING),
            right = BudBattery(100, ChargeStatus.DISCHARGING),
        )
        assertEquals(PodPlacement(PodSlot.IN_CASE, PodSlot.OUT), podPlacement(null, battery))
    }
}
