package com.juanjoprogram.airpodscontroller.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.juanjoprogram.airpodscontroller.bluetooth.ProximityChooser
import com.juanjoprogram.airpodscontroller.bluetooth.hasScanPermission
import com.juanjoprogram.airpodscontroller.location.NearnessMeter
import com.juanjoprogram.airpodscontroller.protocol.ProximityParser

internal const val NEARBY_LIMIT_MS = 3 * 60_000L

/** Escucha BLE rápida para medir la cercanía. Solo mientras se ve. Hilo principal. */
internal class FindNearby(context: Context) {
    private val context = context.applicationContext
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val chooser = ProximityChooser(minRssi = -100, settleMs = 1_500)
    var meter = NearnessMeter()
        private set
    private var callback: ScanCallback? = null

    val running get() = callback != null

    // El permiso se comprueba con hasScanPermission.
    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (callback != null) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !hasScanPermission(context)) return false
        val created = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val data = result.scanRecord?.getManufacturerSpecificData(ProximityParser.APPLE_COMPANY_ID)
                if (data == null || ProximityParser.parse(data) == null) return
                val now = SystemClock.elapsedRealtime()
                if (chooser.offer(result.device.address, result.rssi, now)) meter.offer(result.rssi, now)
            }

            override fun onScanFailed(errorCode: Int) {
                if (callback === this) callback = null
            }
        }
        return try {
            val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return false
            val filter = ScanFilter.Builder()
                .setManufacturerData(
                    ProximityParser.APPLE_COMPANY_ID,
                    byteArrayOf(ProximityParser.TYPE.toByte(), ProximityParser.LENGTH.toByte()),
                    byteArrayOf(-1, -1),
                )
                .build()
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            chooser.reset()
            meter = NearnessMeter()
            callback = created
            scanner.startScan(listOf(filter), settings, created)
            true
        } catch (_: SecurityException) {
            callback = null
            false
        } catch (_: IllegalStateException) {
            callback = null
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        val active = callback ?: return
        callback = null
        try {
            adapter?.bluetoothLeScanner?.stopScan(active)
        } catch (_: SecurityException) {
            // Permiso retirado.
        } catch (_: IllegalStateException) {
            // Bluetooth apagado.
        }
    }
}
