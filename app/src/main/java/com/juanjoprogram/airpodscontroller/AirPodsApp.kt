package com.juanjoprogram.airpodscontroller

import android.app.Application
import android.content.Context
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsRepository
import com.juanjoprogram.airpodscontroller.diagnostics.DiagnosticLog

class AirPodsApp : Application() {
    val repository: AirPodsRepository by lazy { AirPodsRepository(this, DiagnosticLog()) }
}

val Context.airPodsRepository: AirPodsRepository
    get() = (applicationContext as AirPodsApp).repository
