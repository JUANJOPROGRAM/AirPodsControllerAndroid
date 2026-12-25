package com.juanjoprogram.airpodscontroller.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.MainThread
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Mientras está en marcha, baja el volumen multimedia si pasa del límite (nunca lo sube) y avisa
 * si se escucha muy alto durante un rato.
 */
@MainThread
class VolumeGuard(
    private val context: Context,
    private val settings: HearingSettings,
    private val isBluetoothOutput: () -> Boolean = { isBluetoothMediaOutput(context) },
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val reapply = Runnable { apply() }
    private val loudCheck = Runnable { apply() }
    private val monitor = LoudVolumeMonitor()
    val alert = LoudVolumeAlert(context)
    private var settingsJob: Job? = null

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = apply()
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = applyNowAndLater()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = applyNowAndLater()
    }

    // La música puede empezar con el volumen ya alto, sin ningún cambio de volumen.
    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) =
            applyNowAndLater()
    }

    fun start() {
        if (settingsJob != null) return
        ContextCompat.registerReceiver(
            context,
            volumeReceiver,
            IntentFilter(VOLUME_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        audio.registerAudioDeviceCallback(deviceCallback, handler)
        audio.registerAudioPlaybackCallback(playbackCallback, handler)
        // El flujo entrega el valor actual al empezar: el límite se aplica de inmediato.
        settingsJob = CoroutineScope(Dispatchers.Main.immediate).launch {
            settings.limit.collect { apply() }
        }
    }

    fun stop() {
        val job = settingsJob ?: return
        settingsJob = null
        job.cancel()
        context.unregisterReceiver(volumeReceiver)
        audio.unregisterAudioDeviceCallback(deviceCallback)
        audio.unregisterAudioPlaybackCallback(playbackCallback)
        handler.removeCallbacks(reapply)
        handler.removeCallbacks(loudCheck)
        // Como si el volumen hubiera bajado; se recuerda cuándo fue el último aviso.
        monitor.update(SystemClock.elapsedRealtime(), current = 0, max = 0, musicActive = false)
        alert.dismiss()
    }

    private fun applyNowAndLater() {
        apply()
        // La ruta del audio y el estado de la música tardan un poco en cambiar.
        handler.removeCallbacks(reapply)
        handler.postDelayed(reapply, ROUTE_DELAY_MS)
    }

    private fun apply() {
        // Puede llegar un aviso pendiente después de stop().
        if (settingsJob?.isCancelled == true) return
        applyLimit()
        checkLoudness()
    }

    private fun applyLimit() {
        val limit = settings.limit.value
        val target = VolumeLimit.target(
            enabled = limit.enabled,
            current = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
            max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
            percent = limit.percent,
        ) ?: return
        if (!isBluetoothOutput()) return
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (e: SecurityException) {
            Log.w(TAG, "Android no permite cambiar el volumen", e)
        }
    }

    private fun checkLoudness() {
        handler.removeCallbacks(loudCheck)
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val loud = settings.limit.value.warnLoud &&
            LoudVolumeMonitor.isLoud(current, max) &&
            isBluetoothOutput()
        val check = monitor.update(
            nowMs = SystemClock.elapsedRealtime(),
            current = if (loud) current else 0,
            max = max,
            musicActive = loud && audio.isMusicActive,
        )
        if (!loud) alert.dismiss()
        if (check.alert) alert.show()
        check.waitMs?.let { handler.postDelayed(loudCheck, it) }
    }

    private companion object {
        const val TAG = "VolumeGuard"
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val ROUTE_DELAY_MS = 500L
    }
}

/** true si la música sale ahora por Bluetooth. */
internal fun isBluetoothMediaOutput(context: Context): Boolean {
    val audio = context.getSystemService(AudioManager::class.java)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
    }
    val music = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    return audio.getAudioDevicesForAttributes(music).any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
    }
}
