package com.juanjoprogram.airpodscontroller.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File

class ApkInstaller(private val context: Context) {
    private val installer get() = context.packageManager.packageInstaller

    /** Crea la sesión y copia el APK. Descarta las sesiones anteriores de la app. */
    fun prepare(apk: File): Int {
        installer.mySessions.forEach { abandon(it.sessionId) }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(apk.length())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
            }
        } catch (e: Exception) {
            abandon(sessionId)
            throw e
        }
        return sessionId
    }

    fun commit(sessionId: Int) {
        val intent = Intent(context, InstallStatusReceiver::class.java)
        // El sistema añade el estado a los extras, así que el PendingIntent debe ser mutable.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pending = PendingIntent.getBroadcast(
            context,
            sessionId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
        installer.openSession(sessionId).use { it.commit(pending.intentSender) }
    }

    fun abandon(sessionId: Int) {
        // Falla si la sesión ya terminó; en ese caso no hay nada que descartar.
        runCatching { installer.abandonSession(sessionId) }
    }
}
