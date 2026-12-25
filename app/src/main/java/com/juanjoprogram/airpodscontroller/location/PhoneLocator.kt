package com.juanjoprogram.airpodscontroller.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.os.SystemClock
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Posición del teléfono con LocationManager, sin servicios de Google. */
object PhoneLocator {
    private const val MAX_LAST_AGE_MS = 2 * 60_000L

    /** Posición nueva o, si no llega, la última conocida de hace menos de 2 minutos; si no, null. */
    // El permiso se comprueba con locationAccess y SecurityException.
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context, timeoutMs: Long = 6_000): Location? {
        if (locationAccess(context) == LocationAccess.NINGUNO) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        return try {
            val fresh = provider(manager)?.let { name ->
                withTimeoutOrNull(timeoutMs) { request(context, manager, name) }
            }
            fresh ?: lastKnown(manager)
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun provider(manager: LocationManager): String? {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
        }
        val all = manager.allProviders
        return wanted.firstOrNull { it in all && manager.isProviderEnabled(it) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun request(context: Context, manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signal = CancellationSignal()
                continuation.invokeOnCancellation { signal.cancel() }
                manager.getCurrentLocation(provider, signal, context.mainExecutor) { continuation.resume(it) }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (continuation.isActive) continuation.resume(location)
                    }

                    // Antes de Android 11 estos métodos no tienen implementación por defecto.
                    override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) = Unit

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                }
                continuation.invokeOnCancellation { manager.removeUpdates(listener) }
                @Suppress("DEPRECATION")
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
        }

    @SuppressLint("MissingPermission")
    private fun lastKnown(manager: LocationManager): Location? {
        val now = SystemClock.elapsedRealtimeNanos()
        return manager.allProviders.mapNotNull { name ->
            try {
                manager.getLastKnownLocation(name)
            } catch (_: SecurityException) {
                null
            }
        }
            .filter { (now - it.elapsedRealtimeNanos) / 1_000_000 < MAX_LAST_AGE_MS }
            .minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE }
    }
}
