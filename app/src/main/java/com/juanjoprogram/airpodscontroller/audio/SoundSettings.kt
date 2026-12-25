package com.juanjoprogram.airpodscontroller.audio

import android.content.Context
import androidx.core.content.edit
import com.juanjoprogram.airpodscontroller.AirPodsApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

val Context.soundSettings: SoundSettings
    get() = (applicationContext as AirPodsApp).soundSettings

val Context.soundEngine: SoundEngine
    get() = (applicationContext as AirPodsApp).soundEngine

/** Preajustes del ecualizador. CUSTOM no tiene curva propia: usa la del usuario. */
enum class SoundPreset(val gains: List<Float>) {
    FLAT(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    BASS(listOf(7f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f)),
    VOICE(listOf(-4f, -3f, -2f, 0f, 2f, 4f, 4f, 3f, 1f, 0f)),
    TREBLE(listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f)),
    ROCK(listOf(5f, 4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 4f)),
    POP(listOf(-1f, 0f, 2f, 3f, 4f, 3f, 2f, 0f, -1f, -1f)),
    ELECTRONIC(listOf(5f, 4f, 2f, 0f, -2f, 1f, 1f, 2f, 4f, 5f)),
    ACOUSTIC(listOf(3f, 3f, 2f, 1f, 1f, 1f, 2f, 3f, 2f, 1f)),
    NIGHT(listOf(-9f, -8f, -6f, -4f, -3f, -3f, -3f, -4f, -5f, -5f)),
    CUSTOM(emptyList()),
}

data class SoundPrefs(
    val eqEnabled: Boolean = false,
    val preset: SoundPreset = SoundPreset.FLAT,
    /** Curva del usuario; se conserva aunque se elija otro preajuste. */
    val custom: List<Float>? = null,
    /** Nivel de cada audífono, de 0 a 100. */
    val left: Int = 100,
    val right: Int = 100,
    val connectVolumeEnabled: Boolean = false,
    val connectVolumePercent: Int = DEFAULT_CONNECT_PERCENT,
) {
    /** Las 10 ganancias que suenan ahora. */
    val gains: List<Float>
        get() = if (preset == SoundPreset.CUSTOM) custom ?: SoundPreset.FLAT.gains else preset.gains

    fun withBand(band: Int, gain: Float): SoundPrefs {
        val value = SoundMath.sanitizeGain(gain)
        if (band !in SoundMath.BANDS.indices || gains[band] == value) return this
        return copy(preset = SoundPreset.CUSTOM, custom = gains.toMutableList().also { it[band] = value })
    }

    fun withPreset(new: SoundPreset): SoundPrefs =
        copy(preset = new, custom = if (new == SoundPreset.CUSTOM) custom ?: gains else custom)

    companion object {
        const val DEFAULT_CONNECT_PERCENT = 50

        /** Construye unos ajustes válidos a partir de lo guardado, sea lo que sea. */
        fun read(
            eqEnabled: Boolean,
            preset: String?,
            custom: String?,
            left: Int,
            right: Int,
            connectEnabled: Boolean,
            connectPercent: Int,
        ): SoundPrefs {
            val curve = custom?.split(';')?.mapNotNull { it.toFloatOrNull() }
                ?.takeIf { it.size == SoundMath.BANDS.size }
                ?.map(SoundMath::sanitizeGain)
            return SoundPrefs(
                eqEnabled = eqEnabled,
                preset = SoundPreset.entries.firstOrNull { it.name == preset } ?: SoundPreset.FLAT,
                custom = curve,
                left = left.coerceIn(0, 100),
                right = right.coerceIn(0, 100),
                connectVolumeEnabled = connectEnabled,
                connectVolumePercent = connectPercent.coerceIn(0, 100),
            )
        }
    }
}

/** Ajustes de la pestaña «Sonido». */
class SoundSettings(context: Context) {
    private val prefs = context.getSharedPreferences("sonido", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        SoundPrefs.read(
            eqEnabled = prefs.getBoolean(EQ, false),
            preset = prefs.getString(PRESET, null),
            custom = prefs.getString(CUSTOM, null),
            left = prefs.getInt(LEFT, 100),
            right = prefs.getInt(RIGHT, 100),
            connectEnabled = prefs.getBoolean(CONNECT, false),
            connectPercent = prefs.getInt(CONNECT_PERCENT, SoundPrefs.DEFAULT_CONNECT_PERCENT),
        ),
    )
    val state: StateFlow<SoundPrefs> = _state.asStateFlow()

    fun setEqEnabled(enabled: Boolean) = save { it.copy(eqEnabled = enabled) }

    fun setPreset(preset: SoundPreset) = save { it.withPreset(preset) }

    fun setBand(band: Int, gain: Float) = save { it.withBand(band, gain) }

    fun setLeft(percent: Int) = save { it.copy(left = percent.coerceIn(0, 100)) }

    fun setRight(percent: Int) = save { it.copy(right = percent.coerceIn(0, 100)) }

    /** Los dos lados al nivel del más alto. */
    fun matchEars() = save { maxOf(it.left, it.right).let { top -> it.copy(left = top, right = top) } }

    fun setConnectVolumeEnabled(enabled: Boolean) = save { it.copy(connectVolumeEnabled = enabled) }

    fun setConnectVolumePercent(percent: Int) =
        save { it.copy(connectVolumePercent = percent.coerceIn(0, 100)) }

    /** Cambia todo de una vez. Con [commit] queda escrito antes de volver. */
    internal fun replace(value: SoundPrefs, commit: Boolean = false) {
        _state.value = value
        write(value, commit)
    }

    private fun save(change: (SoundPrefs) -> SoundPrefs) {
        val old = _state.getAndUpdate(change)
        val new = _state.value
        if (new != old) write(new, commit = false)
    }

    private fun write(value: SoundPrefs, commit: Boolean) {
        prefs.edit(commit = commit) {
            putBoolean(EQ, value.eqEnabled)
            putString(PRESET, value.preset.name)
            putString(CUSTOM, value.custom?.joinToString(";"))
            putInt(LEFT, value.left)
            putInt(RIGHT, value.right)
            putBoolean(CONNECT, value.connectVolumeEnabled)
            putInt(CONNECT_PERCENT, value.connectVolumePercent)
        }
    }

    private companion object {
        const val EQ = "ecualizador"
        const val PRESET = "preajuste"
        const val CUSTOM = "curva_propia"
        const val LEFT = "izquierdo"
        const val RIGHT = "derecho"
        const val CONNECT = "volumen_al_conectar"
        const val CONNECT_PERCENT = "volumen_al_conectar_porcentaje"
    }
}
