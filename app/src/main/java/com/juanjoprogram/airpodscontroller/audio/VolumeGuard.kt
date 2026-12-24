package com.juanjoprogram.airpodscontroller.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.MainThread
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Mientras está en marcha, baja el volumen multimedia si pasa del límite. Nunca lo sube. */
@MainThread
class VolumeGuard(
    private val context: Context,
    private val settings: HearingSettings,
    private val isBluetoothOutput: () -> Boolean = { isBluetoothMediaOutput(context) },
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val reapply = Runnable { apply() }
    private var settingsJob: Job? = null

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = apply()
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = onDevicesChanged()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = onDevicesChanged()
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
        handler.removeCallbacks(reapply)
    }

    private fun onDevicesChanged() {
        apply()
        // La ruta del audio tarda un poco en cambiar.
        handler.removeCallbacks(reapply)
        handler.postDelayed(reapply, ROUTE_DELAY_MS)
    }

    private fun apply() {
        // Puede llegar un aviso pendiente después de stop().
        if (settingsJob?.isCancelled == true) return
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

    private companion object {
        const val TAG = "VolumeGuard"
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val ROUTE_DELAY_MS = 500L
    }
}

/** true si la música sale ahora por Bluetooth. */
private fun isBluetoothMediaOutput(context: Context): Boolean {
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
