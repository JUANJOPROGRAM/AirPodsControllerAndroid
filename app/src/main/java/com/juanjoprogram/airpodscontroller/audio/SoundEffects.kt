package com.juanjoprogram.airpodscontroller.audio

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.util.Log
import kotlin.math.roundToInt

/** Valores leídos de vuelta del efecto, para las pruebas. Las listas van por canal. */
internal class EffectReadback(val bandGains: List<List<Float>>, val inputGains: List<Float>)

/** Un efecto de Android sobre una sesión de audio. */
internal abstract class SoundEffect(private val effect: AudioEffect) {
    /** true si puede poner un volumen distinto a cada audífono. */
    abstract val perEar: Boolean

    protected abstract fun write(plan: SoundPlan)

    /** Solo para DynamicsProcessing. */
    open fun readback(): EffectReadback? = null

    /** false si el efecto ya no sirve (otro programa tiene el control o el audio falló). */
    fun apply(plan: SoundPlan): Boolean = try {
        if (!effect.hasControl()) {
            false
        } else {
            write(plan)
            effect.setEnabled(true)
            effect.enabled
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "No se pudo aplicar el efecto", e)
        false
    }

    fun onControlLost(action: () -> Unit) {
        effect.setControlStatusListener { _, granted -> if (!granted) action() }
    }

    fun release() {
        try {
            effect.setControlStatusListener(null)
            effect.setEnabled(false)
        } catch (e: RuntimeException) {
            Log.w(TAG, "No se pudo apagar el efecto", e)
        }
        effect.release()
    }

    companion object {
        private const val TAG = "SoundEffect"

        /** Más que un ecualizador corriente (0), sin acaparar. */
        private const val PRIORITY = 100

        /** El mejor efecto que admita la sesión, ya aplicado; null si no admite ninguno. */
        fun create(session: Int, plan: SoundPlan): SoundEffect? =
            attempt(plan) { Dynamics(dynamics(session)) }
                ?: attempt(plan) { Simple(Equalizer(PRIORITY, session)) }

        private fun attempt(plan: SoundPlan, build: () -> SoundEffect): SoundEffect? {
            val created = try {
                build()
            } catch (e: RuntimeException) {
                // Muchos dispositivos no admiten la sesión 0.
                Log.w(TAG, "Efecto no disponible", e)
                return null
            }
            if (created.apply(plan)) return created
            created.release()
            return null
        }

        private fun dynamics(session: Int): DynamicsProcessing {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                CHANNELS,
                true, SoundMath.BANDS.size, // pre-EQ
                false, 0, // compresor multibanda
                false, 0, // post-EQ
                true, // limitador
            ).build()
            return DynamicsProcessing(PRIORITY, session, config)
        }

        private const val CHANNELS = 2
    }

    private class Dynamics(private val dynamics: DynamicsProcessing) : SoundEffect(dynamics) {
        override val perEar = true

        override fun write(plan: SoundPlan) {
            for (channel in 0 until CHANNELS) {
                SoundMath.CUTOFFS.forEachIndexed { band, cutoff ->
                    dynamics.setPreEqBandByChannelIndex(
                        channel, band, DynamicsProcessing.EqBand(true, cutoff, plan.gains[band]),
                    )
                }
                dynamics.setInputGainbyChannel(channel, plan.inputGain(channel))
                dynamics.setLimiterByChannelIndex(
                    channel,
                    // En uso, activo, grupo 0, ataque 1 ms, relajación 60 ms, 10:1, desde -1 dB.
                    DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f),
                )
            }
        }

        override fun readback() = EffectReadback(
            bandGains = List(CHANNELS) { channel ->
                SoundMath.BANDS.indices.map { dynamics.getPreEqBandByChannelIndex(channel, it).gain }
            },
            inputGains = List(CHANNELS) { dynamics.getInputGainByChannelIndex(it) },
        )
    }

    /** Respaldo: las bandas propias del dispositivo, iguales en los dos lados. */
    private class Simple(private val equalizer: Equalizer) : SoundEffect(equalizer) {
        override val perEar = false

        override fun write(plan: SoundPlan) {
            val range = equalizer.bandLevelRange // en milibelios
            val preamp = SoundMath.preamp(plan.gains)
            for (band in 0 until equalizer.numberOfBands) {
                val hz = equalizer.getCenterFreq(band.toShort()) / 1_000f // llega en mHz
                val level = ((SoundMath.gainAt(hz, plan.gains) + preamp) * 100).roundToInt()
                    .coerceIn(range[0].toInt(), range[1].toInt())
                equalizer.setBandLevel(band.toShort(), level.toShort())
            }
        }
    }
}
