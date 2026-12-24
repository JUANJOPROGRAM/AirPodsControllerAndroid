package com.juanjoprogram.airpodscontroller.audio

import android.media.AudioManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** El límite de volumen sobre el AudioManager real, fingiendo que la salida es Bluetooth. */
@RunWith(AndroidJUnit4::class)
class VolumeGuardTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val audio = context.getSystemService(AudioManager::class.java)

    private fun volume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    private fun setVolume(index: Int) = audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)

    @Test
    fun bajaElVolumenMientrasEstaEnMarcha() {
        val settings = context.hearingSettings
        val previousLimit = settings.limit.value
        val previousVolume = volume()
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val expected = VolumeLimit.maxIndex(max, 50)
        val guard = VolumeGuard(context, settings, isBluetoothOutput = { true })
        try {
            settings.setEnabled(true)
            settings.setPercent(50)
            instrumentation.runOnMainSync {
                guard.start()
                guard.start()
            }

            setVolume(max)
            val deadline = SystemClock.elapsedRealtime() + 3_000
            while (volume() != expected && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
            assertEquals(expected, volume())

            setVolume(expected - 1)
            SystemClock.sleep(1_000)
            assertEquals(expected - 1, volume())

            instrumentation.runOnMainSync {
                guard.stop()
                guard.stop()
            }
            setVolume(max)
            val afterStop = volume()
            assertTrue(afterStop > expected)
            SystemClock.sleep(1_000)
            assertEquals(afterStop, volume())
        } finally {
            instrumentation.runOnMainSync { guard.stop() }
            settings.setEnabled(previousLimit.enabled)
            settings.setPercent(previousLimit.percent)
            setVolume(previousVolume)
        }
    }
}
