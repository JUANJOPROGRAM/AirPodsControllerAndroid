package com.juanjoprogram.airpodscontroller.audio

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.annotation.MainThread
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.service.AirPodsService
import com.juanjoprogram.airpodscontroller.ui.LoudVolumeOverlay
import com.juanjoprogram.airpodscontroller.ui.MainActivity

/**
 * Aviso de volumen alto: cartel flotante o, si no se puede (sin permiso, pantalla apagada o
 * bloqueada), una notificación.
 */
@MainThread
class LoudVolumeAlert(private val context: Context) {
    private val overlay = LoudVolumeOverlay(context, onLower = ::lowerVolume)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private var notified = false

    /** true mientras el cartel flotante está en pantalla. */
    val isOverlayShowing: Boolean get() = overlay.isShowing

    fun show() {
        if (canShowOverlay() && overlay.show()) return
        showNotification()
    }

    fun dismiss() {
        overlay.dismiss()
        if (notified) {
            notified = false
            notifications.cancel(NOTIFICATION_ID)
        }
    }

    /** Baja el volumen multimedia al 70 % del máximo (nunca lo sube) y quita el aviso. */
    fun lowerVolume() {
        val audio = context.getSystemService(AudioManager::class.java)
        val target = LoudVolumeMonitor.loweredIndex(
            current = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
            max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        )
        if (target != null) {
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            } catch (e: SecurityException) {
                Log.w(TAG, "Android no permite cambiar el volumen", e)
            }
        }
        // La notificación puede venir de un proceso anterior.
        notified = true
        dismiss()
    }

    private fun canShowOverlay(): Boolean =
        Settings.canDrawOverlays(context) &&
            context.getSystemService(PowerManager::class.java).isInteractive &&
            !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun showNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.hearing_alert_channel),
            NotificationManager.IMPORTANCE_HIGH,
        )
        channel.setSound(null, null)
        notifications.createNotificationChannel(channel)
        val lower = PendingIntent.getService(
            context,
            0,
            Intent(context, AirPodsService::class.java).setAction(AirPodsService.ACTION_LOWER_VOLUME),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val text = context.getString(R.string.hearing_alert_text)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_loud_volume)
            .setContentTitle(context.getString(R.string.hearing_alert_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.hearing_alert_lower), lower)
            .build()
        notifications.notify(NOTIFICATION_ID, notification)
        notified = true
    }

    private companion object {
        const val TAG = "LoudVolumeAlert"
        const val CHANNEL_ID = "audicion_alerta"
        const val NOTIFICATION_ID = 3
    }
}
