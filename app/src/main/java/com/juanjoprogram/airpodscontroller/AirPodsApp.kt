package com.juanjoprogram.airpodscontroller

import android.app.Application
import android.content.Context
import com.juanjoprogram.airpodscontroller.audio.HearingSettings
import com.juanjoprogram.airpodscontroller.audio.SoundEngine
import com.juanjoprogram.airpodscontroller.audio.SoundSettings
import com.juanjoprogram.airpodscontroller.audio.VolumeGuard
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsRepository
import com.juanjoprogram.airpodscontroller.diagnostics.DiagnosticLog
import com.juanjoprogram.airpodscontroller.ui.GlassSettings
import com.juanjoprogram.airpodscontroller.update.UpdateManager

class AirPodsApp : Application() {
    val repository: AirPodsRepository by lazy { AirPodsRepository(this, DiagnosticLog()) }
    val updateManager: UpdateManager by lazy { UpdateManager(this) }
    val hearingSettings: HearingSettings by lazy { HearingSettings(this) }
    val volumeGuard: VolumeGuard by lazy { VolumeGuard(this, hearingSettings) }
    val glassSettings: GlassSettings by lazy { GlassSettings(this) }
    val soundSettings: SoundSettings by lazy { SoundSettings(this) }
    val soundEngine: SoundEngine by lazy { SoundEngine(this, soundSettings, hearingSettings) }
}

val Context.airPodsRepository: AirPodsRepository
    get() = (applicationContext as AirPodsApp).repository
