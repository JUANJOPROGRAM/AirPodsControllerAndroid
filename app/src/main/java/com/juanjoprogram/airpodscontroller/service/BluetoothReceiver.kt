package com.juanjoprogram.airpodscontroller.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.core.content.IntentCompat
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsFinder
import com.juanjoprogram.airpodscontroller.bluetooth.hasBluetoothPermission
import com.juanjoprogram.airpodscontroller.location.LocationSaver
import com.juanjoprogram.airpodscontroller.location.SeenEvent
import com.juanjoprogram.airpodscontroller.ui.PopupActivity

/** Reacciona a la conexión y desconexión del auricular con la app cerrada. */
class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val connected = when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
            else -> return
        }
        if (!hasBluetoothPermission(context)) return
        val device = IntentCompat.getParcelableExtra(
            intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java,
        ) ?: return
        if (!AirPodsFinder(context).isAirPods(device)) return

        val event = if (connected) SeenEvent.CONECTADO else SeenEvent.DESCONECTADO
        LocationSaver.saveFromReceiver(this, context, device.address, deviceName(device), event)

        if (connected) {
            context.airPodsRepository.onSystemConnected(device)
            AirPodsService.start(context)
            showPopup(context)
        } else if (context.airPodsRepository.onSystemDisconnected(device)) {
            AirPodsService.stop(context)
        }
    }

    // El permiso ya se comprobó en onReceive.
    @SuppressLint("MissingPermission")
    private fun deviceName(device: BluetoothDevice): String? = try {
        device.name
    } catch (_: SecurityException) {
        null
    }

    // SYSTEM_ALERT_WINDOW permite abrir actividades desde segundo plano.
    private fun showPopup(context: Context) {
        if (!Settings.canDrawOverlays(context)) return
        try {
            context.startActivity(Intent(context, PopupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: SecurityException) {
            Log.w("BluetoothReceiver", "No se pudo abrir la ventana", e)
        }
    }
}
