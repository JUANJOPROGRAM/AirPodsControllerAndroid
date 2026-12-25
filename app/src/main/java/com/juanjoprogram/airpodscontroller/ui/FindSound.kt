package com.juanjoprogram.airpodscontroller.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

internal const val RING_MS = 30_000L
private const val SAMPLE_RATE = 44_100
private const val START_LEVEL = 0.008
private const val PEAK_LEVEL = 0.35

/** Nivel de los pitidos (0..1): empieza muy suave y sube en 10 s hasta un nivel moderado. */
internal fun ringLevel(seconds: Double): Double =
    START_LEVEL * (PEAK_LEVEL / START_LEVEL).pow(min(seconds.coerceAtLeast(0.0), 10.0) / 10.0)

/** Muestra [index]: grupos de tres pitidos cortos cada 1,2 s, sin chasquidos. */
internal fun ringSample(index: Int): Double {
    val time = index.toDouble() / SAMPLE_RATE
    val inCycle = time % 1.2
    val beep = (inCycle / 0.2).toInt()
    val inBeep = inCycle - beep * 0.2
    if (beep > 2 || inBeep > 0.12) return 0.0
    val fade = min(1.0, min(inBeep, 0.12 - inBeep) / 0.012)
    val frequency = if (beep == 1) 2_093.0 else 2_637.0
    return sin(2 * PI * frequency * time) * fade * ringLevel(time)
}

/** La salida Bluetooth de los audífonos, si están conectados como salida. */
internal fun airPodsOutput(context: Context, address: String?, name: String?): AudioDeviceInfo? {
    val audio = context.getSystemService(AudioManager::class.java) ?: return null
    val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
    }
    return outputs.firstOrNull { address != null && it.address == address }
        ?: outputs.firstOrNull {
            val product = it.productName?.toString().orEmpty()
            product == name || product.contains("AirPods", ignoreCase = true)
        }
}

/** Pitidos para encontrar los audífonos. No toca el volumen del sistema. Usar desde el hilo principal. */
internal class FindSound(context: Context, private val onStopped: () -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var playing: Playback? = null

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ if (it < 0) stop() }, main)
        .build()

    private class Playback(val target: Int) {
        @Volatile
        var stopped = false
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            if (removed.any { it.id == playing?.target }) stop()
        }
    }

    /** true si empezó a sonar. */
    fun start(output: AudioDeviceInfo): Boolean {
        stop()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        val track = try {
            createTrack().apply {
                preferredDevice = output
                play()
            }
        } catch (_: IllegalStateException) {
            audio.abandonAudioFocusRequest(focus)
            return false
        } catch (_: UnsupportedOperationException) {
            audio.abandonAudioFocusRequest(focus)
            return false
        }
        val playback = Playback(output.id)
        playing = playback
        audio.registerAudioDeviceCallback(devices, main)
        Thread({ write(track, playback) }, "pitidos").start()
        return true
    }

    fun stop() {
        val active = playing ?: return
        playing = null
        active.stopped = true
        audio.unregisterAudioDeviceCallback(devices)
        audio.abandonAudioFocusRequest(focus)
        onStopped()
    }

    private fun createTrack(): AudioTrack {
        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val minimum = AudioTrack.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        return AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minimum, SAMPLE_RATE / 5 * 2))
            .build()
    }

    /** Hilo propio: genera y escribe hasta que se para o pasan 30 s. */
    private fun write(track: AudioTrack, playback: Playback) {
        val chunk = ShortArray(SAMPLE_RATE / 20)
        val start = SystemClock.elapsedRealtime()
        var index = 0
        var pending = 0
        try {
            while (!playback.stopped && SystemClock.elapsedRealtime() - start < RING_MS) {
                // Si el sonido pasa a otra salida (p. ej. el altavoz), se corta.
                val routed = track.routedDevice
                if (routed != null && routed.id != playback.target &&
                    SystemClock.elapsedRealtime() - start > 1_000
                ) {
                    break
                }
                if (pending == 0) {
                    for (i in chunk.indices) chunk[i] = (ringSample(index++) * Short.MAX_VALUE).toInt().toShort()
                    pending = chunk.size
                }
                val written = track.write(chunk, chunk.size - pending, pending, AudioTrack.WRITE_NON_BLOCKING)
                if (written < 0) break
                pending -= written
                if (pending > 0) Thread.sleep(20)
            }
        } finally {
            track.pause()
            track.flush()
            track.release()
            main.post { if (playing === playback) stop() }
        }
    }
}
