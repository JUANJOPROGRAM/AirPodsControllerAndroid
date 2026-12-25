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
import com.juanjoprogram.airpodscontroller.protocol.EarPosition
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import com.juanjoprogram.airpodscontroller.protocol.SidePositions
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * La ventana que sale al conectar, con datos simulados: ambos dentro, sale el izquierdo,
 * sale el derecho y vuelven los dos. Para verla despacio: -e stepSeconds 4
 */
@RunWith(AndroidJUnit4::class)
class PopupActivityTest {
    private var limitado = false
    private var state by mutableStateOf(state(leftOut = false, rightOut = false))

    private fun state(leftOut: Boolean, rightOut: Boolean) = AirPodsUiState(
        connection = if (limitado) ConnectionState.Limitado else ConnectionState.Conectado,
        deviceName = "AirPods Pro",
        currentMode = ListeningMode.NOISE_CANCELLATION.takeUnless { limitado },
        sidePositions = if (limitado) SidePositions(side(leftOut), side(rightOut)) else null,
        battery = BatteryState(
            left = BudBattery(100, if (leftOut) ChargeStatus.DISCHARGING else ChargeStatus.CHARGING),
            right = BudBattery(96, if (rightOut) ChargeStatus.DISCHARGING else ChargeStatus.CHARGING),
            caseBattery = BudBattery(54, ChargeStatus.DISCHARGING),
        ),
    )

    private fun side(out: Boolean) = if (out) EarPosition.OUT_OF_EAR else EarPosition.IN_CASE

    @Test
    fun laVentanaSigueALosAudifonos() = recorrer()

    /** Como en una tablet que no abre el canal de control: la posición llega por los anuncios BLE. */
    @Test
    fun laVentanaTambienSeAnimaEnModoLimitado() {
        limitado = true
        state = state(leftOut = false, rightOut = false)
        recorrer()
    }

    /** Se cierra el estuche: la hoja baja sola, pero no si vuelven a conectarse enseguida. */
    @Test
    fun laVentanaSeCierraSolaAlDesconectar() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, PopupActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as PopupActivity
        val connected = state
        instrumentation.runOnMainSync {
            activity.setContent { AirPodsTheme { PopupScreen(state, 0, activity.window) { activity.finish() } } }
        }
        Thread.sleep(3_000)
        instrumentation.runOnMainSync { state = connected.copy(connection = ConnectionState.Desconectado) }
        Thread.sleep(600)
        instrumentation.runOnMainSync { state = connected }
        Thread.sleep(3_000)
        assertFalse(activity.isFinishing)
        instrumentation.runOnMainSync { state = connected.copy(connection = ConnectionState.Desconectado) }
        Thread.sleep(4_000)
        assertTrue(activity.isFinishing || activity.isDestroyed)
    }

    private fun recorrer() {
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
