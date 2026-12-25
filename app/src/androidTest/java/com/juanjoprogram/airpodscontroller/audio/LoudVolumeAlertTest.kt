package com.juanjoprogram.airpodscontroller.audio

import android.media.AudioManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Muestra el cartel de volumen alto sin audio Bluetooth; necesita la pantalla desbloqueada.
 * Para verlo: -e holdSeconds 30 lo mantiene en pantalla (se va solo a los 8 s).
 */
@RunWith(AndroidJUnit4::class)
class LoudVolumeAlertTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val audio = context.getSystemService(AudioManager::class.java)

    private fun volume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    private fun setVolume(index: Int) = audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)

    private fun overlayPermission(mode: String) {
        val output = instrumentation.uiAutomation.executeShellCommand(
            "appops set ${context.packageName} SYSTEM_ALERT_WINDOW $mode",
        )
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    @Test
    fun bajarVolumenDejaEl70PorCiento() {
        val hold = InstrumentationRegistry.getArguments().getString("holdSeconds")?.toLong() ?: 1
        val previousVolume = volume()
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val hadPermission = Settings.canDrawOverlays(context)
        val alert = LoudVolumeAlert(context)
        try {
            if (!hadPermission) overlayPermission("allow")
            val deadline = SystemClock.elapsedRealtime() + 3_000
            while (!Settings.canDrawOverlays(context) && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(50)
            }
            setVolume(max)
            instrumentation.runOnMainSync {
                alert.show()
                assertTrue(alert.isOverlayShowing)
            }
            SystemClock.sleep(hold * 1000)

            instrumentation.runOnMainSync { alert.lowerVolume() }
            assertEquals(max * 70 / 100, volume())
            SystemClock.sleep(1_500)
            instrumentation.runOnMainSync { assertFalse(alert.isOverlayShowing) }
        } finally {
            instrumentation.runOnMainSync { alert.dismiss() }
            setVolume(previousVolume)
            if (!hadPermission) overlayPermission("default")
        }
    }
}
