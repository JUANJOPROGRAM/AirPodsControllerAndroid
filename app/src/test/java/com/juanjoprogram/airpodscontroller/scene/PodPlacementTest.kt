package com.juanjoprogram.airpodscontroller.scene

import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.Side
import org.junit.Assert.assertEquals
import org.junit.Test

class PodPlacementTest {
    @Test
    fun noDataIsUnknown() {
        assertEquals(PodPlacement(), podPlacement(BatteryState(primary = Side.LEFT)))
    }

    @Test
    fun sinDeteccionDeOrejaDecideLaCarga() {
        val battery = BatteryState(
            left = BudBattery(100, ChargeStatus.CHARGING),
            right = BudBattery(100, ChargeStatus.DISCHARGING),
        )
        assertEquals(PodPlacement(PodSlot.IN_CASE, PodSlot.OUT), podPlacement(battery))
    }
}
