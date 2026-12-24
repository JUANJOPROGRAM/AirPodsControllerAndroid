package com.juanjoprogram.airpodscontroller.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context

/** Auricular candidato. [address] sirve solo para identificarlo: no mostrar ni registrar. */
data class AirPodsDevice(val address: String, val name: String, val isConnected: Boolean) {
    override fun toString() = "AirPodsDevice(isConnected=$isConnected)"
}

// Cada función comprueba el permiso con hasBluetoothPermission antes de usar la API.
@SuppressLint("MissingPermission")
class AirPodsFinder(private val context: Context) {
    val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter

    fun isEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    fun isAirPods(device: BluetoothDevice): Boolean {
        if (!hasBluetoothPermission(context)) return false
        return try {
            device.name?.contains("AirPods", ignoreCase = true) == true ||
                device.uuids?.any { it.uuid == L2capSocketFactory.AAP_UUID } == true
        } catch (_: SecurityException) {
            false
        }
    }

    /** Emparejados que parecen AirPods; los conectados primero. */
    fun find(connectedHints: Set<String>): List<AirPodsDevice> {
        if (!hasBluetoothPermission(context)) return emptyList()
        return try {
            adapter?.bondedDevices.orEmpty()
                .filter { isAirPods(it) }
                .map {
                    AirPodsDevice(
                        address = it.address,
                        name = it.name ?: "AirPods",
                        isConnected = isSystemConnected(it) ?: (it.address in connectedHints),
                    )
                }
                .sortedByDescending { it.isConnected }
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    fun device(address: String): BluetoothDevice? = try {
        adapter?.getRemoteDevice(address)
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Método oculto BluetoothDevice.isConnected(); null si no se puede consultar. */
    fun isSystemConnected(device: BluetoothDevice): Boolean? = try {
        BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as? Boolean
    } catch (_: ReflectiveOperationException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
