package com.juanjoprogram.airpodscontroller.ui

import android.content.Context
import androidx.compose.ui.util.lerp
import androidx.core.content.edit
import com.juanjoprogram.airpodscontroller.AirPodsApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal val Context.glassSettings: GlassSettings
    get() = (applicationContext as AirPodsApp).glassSettings

/** Cuánto se ve a través del cristal: 0 muy opaco, 50 equilibrado, 100 muy translúcido. */
class GlassSettings(context: Context) {
    private val prefs = context.getSharedPreferences("apariencia", Context.MODE_PRIVATE)
    private val _clarity = MutableStateFlow(saved())
    val clarity: StateFlow<Int> = _clarity.asStateFlow()

    /** Cambia el cristal sin guardarlo: es para mientras se arrastra. */
    fun preview(clarity: Int) {
        _clarity.value = clarity.coerceIn(0, 100)
    }

    fun set(clarity: Int) {
        preview(clarity)
        prefs.edit { putInt(CLARITY, _clarity.value) }
    }

    /** Vuelve a lo guardado si se interrumpe el arrastre. */
    fun restore() {
        _clarity.value = saved()
    }

    private fun saved() = prefs.getInt(CLARITY, DEFAULT).coerceIn(0, 100)

    private companion object {
        const val CLARITY = "cristal"
        const val DEFAULT = 50
    }
}

/** Ajustes del cristal en un nivel. [blur] en dp; [tone] es la claridad del velo: 0 negro, 1 blanco. */
internal data class GlassMaterial(val blur: Float, val veil: Float, val dim: Float, val power: Float, val tone: Float) {
    /** Sin lente (Android 12) hace falta algo más de velo para que se lea. */
    val plainVeil: Float get() = (0.45f + 0.6f * veil).coerceAtMost(0.95f)

    companion object {
        // Tres puntos de referencia; entre ellos se pasa de forma continua.
        private val Opaque = GlassMaterial(blur = 14f, veil = 0.88f, dim = 0.72f, power = 0.6f, tone = 0.27f)
        private val Balanced = GlassMaterial(blur = 3f, veil = 0.17f, dim = 0.62f, power = 1f, tone = 0.27f)
        // El más translúcido lleva un velo blanco suave, medido en el cristal de iOS.
        private val Clear = GlassMaterial(blur = 0.5f, veil = 0.15f, dim = 0.57f, power = 1.1f, tone = 1f)

        fun at(clarity: Int): GlassMaterial {
            val level = clarity.coerceIn(0, 100) / 50f
            return if (level < 1f) mix(Opaque, Balanced, level) else mix(Balanced, Clear, level - 1f)
        }

        private fun mix(a: GlassMaterial, b: GlassMaterial, f: Float) = GlassMaterial(
            blur = lerp(a.blur, b.blur, f),
            veil = lerp(a.veil, b.veil, f),
            dim = lerp(a.dim, b.dim, f),
            power = lerp(a.power, b.power, f),
            tone = lerp(a.tone, b.tone, f),
        )
    }
}
