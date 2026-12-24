package com.juanjoprogram.airpodscontroller.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import com.juanjoprogram.airpodscontroller.diagnostics.DiagnosticLog
import com.juanjoprogram.airpodscontroller.protocol.ProximityParser

/**
 * Escucha los anuncios BLE de proximidad. Solo Android 12+ (no necesita ubicación).
 * [onAdvert] llega por el hilo principal; [id] sirve solo para distinguir emisores.
 */
class ProximityScanner(
    private val context: Context,
    private val adapter: BluetoothAdapter?,
    private val log: DiagnosticLog,
    private val onAdvert: (id: String, rssi: Int, data: ByteArray) -> Unit,
) {
    private var callback: ScanCallback? = null

    /** Devuelve true si queda escuchando. Llamarlo de nuevo no hace nada. */
    // El permiso se comprueba con hasScanPermission.
    @SuppressLint("MissingPermission")
    @Synchronized
    fun start(): Boolean {
        if (callback != null) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !hasScanPermission(context)) return false
        return try {
            val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return false
            val filter = ScanFilter.Builder()
                .setManufacturerData(
                    ProximityParser.APPLE_COMPANY_ID,
                    byteArrayOf(ProximityParser.TYPE.toByte(), ProximityParser.LENGTH.toByte()),
                    byteArrayOf(-1, -1),
                )
                .build()
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build()
            val created = newCallback()
            callback = created
            scanner.startScan(listOf(filter), settings, created)
            true
        } catch (e: SecurityException) {
            fail(e)
        } catch (e: IllegalStateException) {
            fail(e)
        }
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun stop() {
        val active = callback ?: return
        callback = null
        try {
            adapter?.bluetoothLeScanner?.stopScan(active)
        } catch (e: SecurityException) {
            log.add("BLE: no se pudo detener la escucha: $e")
        } catch (e: IllegalStateException) {
            // Bluetooth ya apagado.
            log.add("BLE: no se pudo detener la escucha: $e")
        }
    }

    private fun fail(e: Exception): Boolean {
        callback = null
        log.add("BLE: no se pudo escuchar: $e")
        return false
    }

    private fun newCallback() = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val data = result.scanRecord?.getManufacturerSpecificData(ProximityParser.APPLE_COMPANY_ID) ?: return
            onAdvert(result.device.address, result.rssi, data)
        }

        override fun onScanFailed(errorCode: Int) {
            synchronized(this@ProximityScanner) { if (callback === this) callback = null }
            log.add("BLE: la escucha falló (código $errorCode)")
        }
    }
}
