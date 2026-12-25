package com.juanjoprogram.airpodscontroller.ui

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.juanjoprogram.airpodscontroller.audio.SoundPrefs
import com.juanjoprogram.airpodscontroller.audio.SoundPreset
import com.juanjoprogram.airpodscontroller.audio.SoundStatus
import com.juanjoprogram.airpodscontroller.audio.SoundSupport
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Dibuja la pestaña «Sonido» con datos simulados.
 * Para verla: -e holdSeconds 30 la mantiene abierta y usable.
 */
@RunWith(AndroidJUnit4::class)
class SoundTabTest {
    private var prefs by mutableStateOf(
        SoundPrefs(eqEnabled = true, preset = SoundPreset.ROCK, right = 70, connectVolumeEnabled = true),
    )
    private var volume by mutableStateOf(0.6f)

    @Test
    fun laPestanaSeDibuja() = mostrar(SoundStatus(connected = true, active = true, support = SoundSupport.FULL))

    @Test
    fun apagadaYSinSoporteSeDibuja() {
        prefs = SoundPrefs()
        mostrar(SoundStatus(support = SoundSupport.NONE))
    }

    private fun mostrar(status: SoundStatus) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val hold = InstrumentationRegistry.getArguments().getString("holdSeconds")?.toLong() ?: 1
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as MainActivity
        val actions = SoundActions(
            setEqEnabled = { prefs = prefs.copy(eqEnabled = it) },
            setPreset = { prefs = prefs.withPreset(it) },
            setBand = { band, gain -> prefs = prefs.withBand(band, gain) },
            setLeft = { prefs = prefs.copy(left = it) },
            setRight = { prefs = prefs.copy(right = it) },
            matchEars = { prefs = prefs.copy(left = 100, right = 100) },
            setConnectEnabled = { prefs = prefs.copy(connectVolumeEnabled = it) },
            setConnectPercent = { prefs = prefs.copy(connectVolumePercent = it) },
        )
        instrumentation.runOnMainSync {
            activity.setContent {
                AirPodsTheme {
                    SoundContent(prefs, status, MediaVolume(volume, 15) { volume = it }, actions, PaddingValues())
                }
            }
        }
        Thread.sleep(hold * 1000)
        assertFalse(activity.isFinishing)
        instrumentation.runOnMainSync { activity.finish() }
    }
}
