package com.juanjoprogram.airpodscontroller.audio

import android.content.Context
import androidx.core.content.edit
import com.juanjoprogram.airpodscontroller.AirPodsApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet

val Context.hearingSettings: HearingSettings
    get() = (applicationContext as AirPodsApp).hearingSettings

data class HearingLimit(
    val enabled: Boolean = false,
    val percent: Int = VolumeLimit.DEFAULT_PERCENT,
)

/** Ajustes de «Cuidado de la audición». */
class HearingSettings(context: Context) {
    private val prefs = context.getSharedPreferences("audicion", Context.MODE_PRIVATE)

    private val _limit = MutableStateFlow(
        HearingLimit(
            enabled = prefs.getBoolean(ENABLED, false),
            percent = VolumeLimit.sanitizePercent(prefs.getInt(PERCENT, VolumeLimit.DEFAULT_PERCENT)),
        ),
    )
    val limit: StateFlow<HearingLimit> = _limit.asStateFlow()

    fun setEnabled(enabled: Boolean) = save { it.copy(enabled = enabled) }

    fun setPercent(percent: Int) = save { it.copy(percent = VolumeLimit.sanitizePercent(percent)) }

    private fun save(change: (HearingLimit) -> HearingLimit) {
        val new = _limit.updateAndGet(change)
        prefs.edit {
            putBoolean(ENABLED, new.enabled)
            putInt(PERCENT, new.percent)
        }
    }

    private companion object {
        const val ENABLED = "activado"
        const val PERCENT = "porcentaje"
    }
}
