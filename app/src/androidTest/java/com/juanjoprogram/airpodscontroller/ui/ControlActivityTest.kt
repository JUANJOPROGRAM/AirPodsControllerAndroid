package com.juanjoprogram.airpodscontroller.ui

import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Dibuja el control rápido con datos simulados.
 * Para verlo: -e holdSeconds 30 lo mantiene abierto y usable.
 */
@RunWith(AndroidJUnit4::class)
class ControlActivityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var volume by mutableFloatStateOf(0.5f)
    private var state by mutableStateOf(
        AirPodsUiState(
            connection = ConnectionState.Conectado,
            deviceName = "AirPods Pro",
            currentMode = ListeningMode.OFF,
            battery = BatteryState(
                left = BudBattery(100, ChargeStatus.CHARGING),
                right = BudBattery(82, ChargeStatus.DISCHARGING),
                caseBattery = BudBattery(18, ChargeStatus.DISCHARGING),
            ),
        ),
    )

    @Test
    fun tocarUnModoLoCambia() = mostrar {
        val node = buscar(instrumentation.uiAutomation.rootInActiveWindow, "Ambiente")
        assertNotNull(arbol(instrumentation.uiAutomation.rootInActiveWindow), node)
        node!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        Thread.sleep(500)
        assertEquals(ListeningMode.TRANSPARENCY, state.currentMode)
    }

    @Test
    fun elModoLimitadoSeDibuja() {
        state = state.copy(connection = ConnectionState.Limitado, currentMode = null)
        mostrar()
    }

    @Test
    fun desconectadoSeDibuja() {
        state = AirPodsUiState(connection = ConnectionState.Desconectado, deviceName = "AirPods Pro")
        mostrar()
    }

    /** Lo que ve la accesibilidad, para entender un fallo. */
    private fun arbol(node: AccessibilityNodeInfo?): String = if (node == null) "nada" else
        "[${node.packageName} ${node.text} ${node.contentDescription} ${node.isClickable}" +
            (0 until node.childCount).joinToString("") { arbol(node.getChild(it)) } + "]"

    private fun buscar(node: AccessibilityNodeInfo?, description: String): AccessibilityNodeInfo? {
        if (node == null) return null
        // Compose pone la descripción en un hijo del botón.
        if (node.contentDescription?.toString() == description) return node.takeIf { it.isClickable } ?: node.parent
        for (i in 0 until node.childCount) {
            buscar(node.getChild(i), description)?.let { return it }
        }
        return null
    }

    private fun mostrar(comprobar: () -> Unit = {}) {
        val hold = InstrumentationRegistry.getArguments().getString("holdSeconds")?.toLong() ?: 1
        // Activa la accesibilidad antes de dibujar para poder buscar los botones.
        instrumentation.uiAutomation
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, ControlActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as ControlActivity
        instrumentation.runOnMainSync {
            activity.setContent {
                AirPodsTheme {
                    SheetScreen(0, activity.window, onClosed = {}) {
                        ControlContent(
                            state = state,
                            volume = MediaVolume(volume, 15) { volume = it },
                            onSelectMode = { state = state.copy(currentMode = it) },
                            onConnect = {},
                            onOpenApp = {},
                        )
                    }
                }
            }
        }
        Thread.sleep(hold * 1000)
        comprobar()
        assertFalse(activity.isFinishing)
        instrumentation.runOnMainSync { activity.finish() }
    }
}
