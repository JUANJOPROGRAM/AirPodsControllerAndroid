package com.juanjoprogram.airpodscontroller.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.sin

/** El motor sobre los efectos reales, fingiendo que la salida es Bluetooth. */
@RunWith(AndroidJUnit4::class)
class SoundEngineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun aplicaElPreajusteYLoLiberaAlParar() {
        val settings = context.soundSettings
        val previous = settings.state.value
        val engine = SoundEngine(context, settings, context.hearingSettings, isBluetoothOutput = { true })
        val prefs = SoundPrefs(eqEnabled = true, preset = SoundPreset.ROCK, left = 100, right = 50)
        try {
            instrumentation.runOnMainSync {
                settings.replace(prefs)
                engine.start()
                engine.start()
            }
            instrumentation.runOnMainSync {
                val status = engine.status.value
                assertTrue(status.connected)
                if (status.support == SoundSupport.NONE) {
                    assertFalse(status.active)
                } else {
                    assertTrue(status.active)
                    assertTrue(engine.hasEffect)
                }
                if (status.support == SoundSupport.FULL) {
                    val plan = SoundPlan.from(prefs)
                    val values = engine.readback()!!
                    for (channel in 0..1) {
                        assertEquals(plan.inputGain(channel), values.inputGains[channel], 0.1f)
                        values.bandGains[channel].forEachIndexed { band, gain ->
                            assertEquals(plan.gains[band], gain, 0.1f)
                        }
                    }
                }
            }
            playTone()
            instrumentation.runOnMainSync {
                engine.stop()
                engine.stop()
                assertFalse(engine.hasEffect)
                assertFalse(engine.status.value.active)
                assertNull(engine.readback())
            }
        } finally {
            instrumentation.runOnMainSync {
                engine.stop()
                settings.replace(previous, commit = true)
            }
        }
    }

    /** Un segundo de tono de 440 Hz, bajito. */
    private fun playTone() {
        val rate = 44_100
        val samples = ShortArray(rate) { (sin(2 * PI * 440 * it / rate) * 3_000).toInt().toShort() }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        try {
            assertEquals(samples.size, track.write(samples, 0, samples.size))
            track.play()
            SystemClock.sleep(1_100)
            assertTrue(track.playbackHeadPosition > 0)
            track.stop()
        } finally {
            track.release()
        }
    }
}
