package com.juanjoprogram.airpodscontroller.bluetooth

import android.bluetooth.BluetoothSocket
import com.juanjoprogram.airpodscontroller.diagnostics.DiagnosticLog
import com.juanjoprogram.airpodscontroller.protocol.AapPackets
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Canal AAP ya conectado. */
class AapConnection(private val socket: BluetoothSocket, private val log: DiagnosticLog) {
    private val writeMutex = Mutex()
    private val closed = AtomicBoolean(false)

    /** Escrituras serializadas. */
    suspend fun send(packet: ByteArray) = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            if (closed.get()) throw IOException("Conexión cerrada")
            socket.outputStream.write(packet)
            socket.outputStream.flush()
            log.tx(packet)
        }
    }

    /** Lee hasta que el enlace se cierre. Al cancelar, cierra el socket para desbloquear read(). */
    suspend fun readLoop(onPacket: (ByteArray) -> Unit) {
        coroutineScope {
            val reader = launch(Dispatchers.IO) {
                val buffer = ByteArray(BUFFER_SIZE)
                try {
                    while (isActive) {
                        val read = socket.inputStream.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        val packet = buffer.copyOf(read)
                        log.rx(packet)
                        onPacket(packet)
                    }
                } catch (e: IOException) {
                    if (!closed.get()) log.add("Lectura interrumpida: $e")
                }
            }
            try {
                reader.join()
            } finally {
                close()
            }
        }
    }

    /** Secuencia inicial de AAP. */
    suspend fun initialize() {
        send(AapPackets.handshake())
        delay(HANDSHAKE_WAIT_MS)
        send(AapPackets.enableFeatures())
        delay(STEP_WAIT_MS)
        send(AapPackets.requestNotifications())
        delay(STEP_WAIT_MS)
        send(AapPackets.allowOffMode())
    }

    fun close() {
        if (closed.compareAndSet(false, true)) socket.closeQuietly()
    }

    private companion object {
        const val BUFFER_SIZE = 4096
        const val HANDSHAKE_WAIT_MS = 300L
        const val STEP_WAIT_MS = 100L
    }
}

class AapClient(private val log: DiagnosticLog) {
    // Se prueba primero la estrategia que funcionó la última vez.
    @Volatile
    private var preferred: String? = null

    /** Prueba las estrategias en orden hasta que una conecte o [StrategyPlan] se rinda. */
    suspend fun open(strategies: List<L2capStrategy>): AapConnection {
        val failures = mutableListOf<String>()
        val plan = StrategyPlan(strategies.sortedByDescending { it.name == preferred }) { it.secure }
        while (true) {
            val strategy = plan.next() ?: break
            var socket: BluetoothSocket? = null
            var connected = false
            try {
                socket = strategy.create()
                log.add("Conectando con ${strategy.name}")
                socket.connectWithTimeout()
                connected = true
                preferred = strategy.name
                log.add("Conectado con ${strategy.name}")
                return AapConnection(socket, log)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.add("Falló ${strategy.name}: $e")
                failures += "${strategy.name}: $e"
                if (socket != null) plan.connectFailed(strategy)
            } finally {
                if (!connected) socket?.closeQuietly()
            }
        }
        throw IOException(failures.joinToString("\n"))
    }
}
