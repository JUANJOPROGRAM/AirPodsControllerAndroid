package com.juanjoprogram.airpodscontroller.ui

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.BudBattery
import com.juanjoprogram.airpodscontroller.protocol.ChargeStatus
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * La ventana que sale al conectar, con datos simulados: ambos dentro, sale el izquierdo,
 * sale el derecho y vuelven los dos. Para verla despacio: -e stepSeconds 4
 */
@RunWith(AndroidJUnit4::class)
class PopupActivityTest {
    private var state by mutableStateOf(state(leftOut = false, rightOut = false))

    private fun state(leftOut: Boolean, rightOut: Boolean) = AirPodsUiState(
        connection = ConnectionState.Conectado,
        deviceName = "AirPods Pro",
        currentMode = ListeningMode.NOISE_CANCELLATION,
        battery = BatteryState(
            left = BudBattery(100, if (leftOut) ChargeStatus.DISCHARGING else ChargeStatus.CHARGING),
            right = BudBattery(96, if (rightOut) ChargeStatus.DISCHARGING else ChargeStatus.CHARGING),
            caseBattery = BudBattery(54, ChargeStatus.DISCHARGING),
        ),
    )

    @Test
    fun laVentanaSigueALosAudifonos() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val step = (InstrumentationRegistry.getArguments().getString("stepSeconds")?.toLong() ?: 1) * 1000
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, PopupActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as PopupActivity
        instrumentation.runOnMainSync {
            activity.setContent { AirPodsTheme { PopupScreen(state, 0, activity.window) {} } }
        }
        Thread.sleep(step)
        for ((left, right) in listOf(true to false, true to true, false to false)) {
            instrumentation.runOnMainSync { state = state(left, right) }
            Thread.sleep(step)
        }
        assertFalse(activity.isFinishing)
        instrumentation.runOnMainSync { activity.finish() }
    }
}
