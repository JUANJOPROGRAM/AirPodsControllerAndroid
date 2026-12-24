package com.juanjoprogram.airpodscontroller.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.ui.MainActivity

/** Recibe el resultado de la sesión de instalación. No está exportado. */
class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.updateManager.onInstallStatus(intent)
    }
}

/** Tras instalar una actualización iniciada por la app, la reabre o avisa. */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val expected = UpdatePrefs(context).takeExpectedUpdate() ?: return
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (info.longVersionCode < expected) return
        updatesDir(context).deleteRecursively()

        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (Settings.canDrawOverlays(context)) {
            context.startActivity(open)
        } else {
            notifyUpdated(context, open, info.versionName.orEmpty())
        }
    }

    private fun notifyUpdated(context: Context, open: Intent, version: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.update_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val pending = PendingIntent.getActivity(
            context,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_headphones)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(context.getString(R.string.update_notification_text, version))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build(),
        )
    }

    private companion object {
        const val CHANNEL_ID = "updates"
        const val NOTIFICATION_ID = 2001
    }
}
