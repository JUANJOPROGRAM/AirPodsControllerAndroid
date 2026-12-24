package com.juanjoprogram.airpodscontroller.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothSocket
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

const val CONNECT_TIMEOUT_MS = 10_000L

/** connect() es bloqueante: la única forma de cancelarlo es cerrar el socket. */
// Quien llama comprueba el permiso; un SecurityException se trata como fallo de conexión.
@SuppressLint("MissingPermission")
suspend fun BluetoothSocket.connectWithTimeout(timeoutMs: Long = CONNECT_TIMEOUT_MS) {
    val socket = this
    coroutineScope {
        val attempt = async(Dispatchers.IO) { runCatching { socket.connect() } }
        try {
            val result = withTimeoutOrNull(timeoutMs) { attempt.await() }
            if (result == null) {
                socket.closeQuietly()
                throw IOException("Tiempo de espera agotado (${timeoutMs / 1000} s)")
            }
            result.getOrThrow()
        } catch (e: CancellationException) {
            socket.closeQuietly()
            throw e
        }
    }
}

fun BluetoothSocket.closeQuietly() {
    try {
        close()
    } catch (_: IOException) {
        // Ya estaba cerrado o el enlace se perdió.
    }
}
