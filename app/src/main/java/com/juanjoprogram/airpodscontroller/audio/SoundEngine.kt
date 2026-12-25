package com.juanjoprogram.airpodscontroller.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.MainThread
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Lo que se sabe de este dispositivo: se descubre al intentarlo. */
enum class SoundSupport { UNKNOWN, FULL, EQUALIZER_ONLY, NONE }

data class SoundStatus(
    /** En marcha y con la música saliendo por Bluetooth. */
    val connected: Boolean = false,
    /** Hay un efecto funcionando. */
    val active: Boolean = false,
    /** El efecto está solo en las apps que avisan de su sesión. */
    val sessionsOnly: Boolean = false,
    val support: SoundSupport = SoundSupport.UNKNOWN,
)

/**
 * Aplica el ecualizador y el nivel de cada audífono mientras la música sale por Bluetooth, y pone
 * el «volumen al conectar». Fuera de eso no deja ningún efecto puesto.
 */
@MainThread
class SoundEngine(
    private val context: Context,
    private val settings: SoundSettings,
    private val hearing: HearingSettings,
    private val isBluetoothOutput: () -> Boolean = { isBluetoothMediaOutput(context) },
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val reapply = Runnable { apply() }
    private val connectVolume = ConnectVolume()
    private val applyConnect = Runnable { applyConnectVolume() }
    private var settingsJob: Job? = null
    private var running = false
    private var recoveries = 0

    /** Efecto sobre la mezcla global (sesión 0). */
    private var global: SoundEffect? = null

    /** Sesiones abiertas por reproductores, con su efecto si hace falta. */
    private val sessions = LinkedHashMap<Int, SoundEffect?>()

    private val _status = MutableStateFlow(SoundStatus())
    val status: StateFlow<SoundStatus> = _status.asStateFlow()

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = onRouteChange()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = onRouteChange()
    }

    // Cambiar de salida no siempre añade ni quita aparatos; al sonar algo se comprueba otra vez.
    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) =
            applyNowAndLater()
    }

    // Lo envía cualquier app: se comprueba todo lo que trae.
    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val session = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
            if (session <= 0 || intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME).isNullOrEmpty()) return
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    if (session in sessions) return
                    if (sessions.size >= MAX_SESSIONS) {
                        val oldest = sessions.keys.first()
                        sessions.remove(oldest)?.release()
                    }
                    sessions[session] = null
                    apply()
                }
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                    sessions.remove(session)?.release()
                    apply()
                }
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        audio.registerAudioDeviceCallback(deviceCallback, handler)
        audio.registerAudioPlaybackCallback(playbackCallback, handler)
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        ContextCompat.registerReceiver(context, sessionReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        // El flujo entrega el valor actual al empezar: se aplica de inmediato.
        settingsJob = CoroutineScope(Dispatchers.Main.immediate).launch {
            settings.state.collect {
                recoveries = 0
                apply()
            }
        }
    }

    fun stop() {
        if (!running) return
        running = false
        settingsJob?.cancel()
        settingsJob = null
        audio.unregisterAudioDeviceCallback(deviceCallback)
        audio.unregisterAudioPlaybackCallback(playbackCallback)
        context.unregisterReceiver(sessionReceiver)
        handler.removeCallbacks(reapply)
        handler.removeCallbacks(applyConnect)
        releaseGlobal()
        releaseSessions()
        sessions.clear()
        connectVolume.reset()
        _status.value = SoundStatus(support = _status.value.support)
    }

    /** Valores del efecto global, para las pruebas. */
    internal fun readback(): EffectReadback? = global?.readback()

    internal val hasEffect: Boolean get() = global != null || sessions.values.any { it != null }

    private fun onRouteChange() {
        recoveries = 0
        applyNowAndLater()
    }

    private fun applyNowAndLater() {
        apply()
        // La ruta del audio tarda un poco en cambiar.
        handler.removeCallbacks(reapply)
        handler.postDelayed(reapply, ROUTE_DELAY_MS)
    }

    private fun apply() {
        if (!running) return
        val bluetooth = isBluetoothOutput()
        // Android recupera el volumen del aparato al cambiar de salida: se espera antes de ponerlo.
        if (connectVolume.shouldApply(bluetooth)) handler.postDelayed(applyConnect, CONNECT_DELAY_MS)

        val plan = SoundPlan.from(settings.state.value)
        var support = _status.value.support
        if (!bluetooth || plan.isNeutral) {
            releaseGlobal()
            releaseSessions()
        } else {
            if (global?.apply(plan) != true) {
                releaseGlobal()
                global = SoundEffect.create(GLOBAL_SESSION, plan)?.also(::watch)
            }
            val current = global
            if (current != null) {
                // Nunca dos veces sobre el mismo sonido.
                releaseSessions()
                support = if (current.perEar) SoundSupport.FULL else SoundSupport.EQUALIZER_ONLY
            } else {
                support = SoundSupport.NONE
                applySessions(plan)
            }
        }
        _status.value = SoundStatus(
            connected = bluetooth,
            active = hasEffect,
            sessionsOnly = global == null && hasEffect,
            support = support,
        )
    }

    private fun applySessions(plan: SoundPlan) {
        for (entry in sessions.entries) {
            if (entry.value?.apply(plan) == true) continue
            entry.value?.release()
            entry.setValue(SoundEffect.create(entry.key, plan)?.also(::watch))
        }
    }

    /** Si otro programa toma el control, se intenta recuperar unas pocas veces. */
    private fun watch(effect: SoundEffect) {
        effect.onControlLost {
            handler.post {
                if (running && recoveries < MAX_RECOVERIES) {
                    recoveries++
                    handler.removeCallbacks(reapply)
                    handler.postDelayed(reapply, RECOVERY_DELAY_MS)
                }
            }
        }
    }

    private fun releaseGlobal() {
        global?.release()
        global = null
    }

    private fun releaseSessions() {
        for (entry in sessions.entries) {
            entry.value?.release()
            entry.setValue(null)
        }
    }

    private fun applyConnectVolume() {
        if (!running || !isBluetoothOutput()) return
        val index = ConnectVolume.index(
            settings.state.value,
            hearing.limit.value,
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        ) ?: return
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        } catch (e: SecurityException) {
            Log.w(TAG, "Android no permite cambiar el volumen", e)
        }
    }

    private companion object {
        const val TAG = "SoundEngine"
        const val GLOBAL_SESSION = 0
        const val MAX_SESSIONS = 8
        const val MAX_RECOVERIES = 3
        const val ROUTE_DELAY_MS = 500L
        const val RECOVERY_DELAY_MS = 1_000L
        const val CONNECT_DELAY_MS = 1_000L
    }
}
