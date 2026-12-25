package com.juanjoprogram.airpodscontroller.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.juanjoprogram.airpodscontroller.AirPodsApp
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsUiState
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import com.juanjoprogram.airpodscontroller.bluetooth.hasBluetoothPermission
import com.juanjoprogram.airpodscontroller.location.LocationSaver
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import com.juanjoprogram.airpodscontroller.ui.MainActivity
import com.juanjoprogram.airpodscontroller.ui.connectionText
import com.juanjoprogram.airpodscontroller.ui.modeText
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Mantiene la conexión y la notificación mientras el auricular está conectado. */
class AirPodsService : Service() {
    private val scope = MainScope()
    private var observing = false
    private val volumeGuard get() = (application as AirPodsApp).volumeGuard
    private val soundEngine get() = (application as AirPodsApp).soundEngine

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_SET_MODE) {
            intent.getStringExtra(EXTRA_MODE)
                ?.let { name -> ListeningMode.entries.firstOrNull { it.name == name } }
                ?.let { airPodsRepository.setMode(it) }
        }
        if (intent?.action == ACTION_LOWER_VOLUME) volumeGuard.alert.lowerVolume()
        volumeGuard.start()
        soundEngine.start()
        observe()
        return START_NOT_STICKY
    }

    private fun enterForeground(): Boolean {
        if (!hasBluetoothPermission(this)) return false
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW),
        )
        return try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(airPodsRepository.state.value),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Sin permiso para el servicio en primer plano", e)
            false
        } catch (e: IllegalStateException) {
            // Incluye ForegroundServiceStartNotAllowedException (Android 12+).
            Log.w(TAG, "Inicio en primer plano no permitido", e)
            false
        }
    }

    private fun observe() {
        if (observing) return
        observing = true
        // Última ubicación cada 10 minutos mientras sigue conectado, sin wakelocks.
        scope.launch {
            while (true) {
                LocationSaver.saveConnected(this@AirPodsService)
                delay(LocationSaver.PERIOD_MS)
            }
        }
        scope.launch {
            val manager = getSystemService(NotificationManager::class.java)
            airPodsRepository.state
                .map { Summary(it) }
                .distinctUntilChanged()
                .collect { manager.notify(NOTIFICATION_ID, buildNotification(it.state)) }
        }
    }

    /** Compara solo lo que se ve en la notificación. */
    private class Summary(val state: AirPodsUiState) {
        private val key = listOf(
            state.connection, state.deviceName, state.currentMode, state.pendingMode,
            state.unconfirmedMode, state.battery,
        )

        override fun equals(other: Any?) = other is Summary && other.key == key
        override fun hashCode() = key.hashCode()
    }

    private fun buildNotification(state: AirPodsUiState): Notification {
        val battery = state.battery
        fun level(value: Int?) = value?.let { "$it %" } ?: getString(R.string.value_unknown)
        val batteryText = getString(
            R.string.notification_battery,
            level(battery.left?.level),
            level(battery.right?.level),
            level(battery.caseBattery?.level),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val limited = state.connection == ConnectionState.Limitado
        val status = connectionText(this, state.connection)
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_headphones)
            .setContentTitle(state.deviceName ?: getString(R.string.app_name))
            .setContentText(if (limited) status else "$status · ${modeText(this, state)}")
            .setSubText(batteryText)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        // Sin canal de control los botones de modo no harían nada.
        if (!limited) {
            listOf(ListeningMode.NOISE_CANCELLATION, ListeningMode.TRANSPARENCY, ListeningMode.ADAPTIVE)
                .forEach { builder.addAction(modeAction(it)) }
        }
        return builder.build()
    }

    private fun modeAction(mode: ListeningMode): NotificationCompat.Action {
        val intent = Intent(this, AirPodsService::class.java)
            .setAction(ACTION_SET_MODE)
            .putExtra(EXTRA_MODE, mode.name)
        val pending = PendingIntent.getService(
            this, mode.code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Action.Builder(0, modeText(this, mode), pending).build()
    }

    override fun onDestroy() {
        volumeGuard.stop()
        soundEngine.stop()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AirPodsService"
        private const val CHANNEL_ID = "airpods"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_SET_MODE = "com.juanjoprogram.airpodscontroller.SET_MODE"
        private const val EXTRA_MODE = "mode"
        const val ACTION_LOWER_VOLUME = "com.juanjoprogram.airpodscontroller.LOWER_VOLUME"

        fun start(context: Context) {
            if (!hasBluetoothPermission(context)) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, AirPodsService::class.java))
            } catch (e: SecurityException) {
                Log.w(TAG, "No se pudo iniciar el servicio", e)
            } catch (e: IllegalStateException) {
                // Incluye ForegroundServiceStartNotAllowedException.
                Log.w(TAG, "Android no permite iniciar el servicio ahora", e)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AirPodsService::class.java))
        }
    }
}
