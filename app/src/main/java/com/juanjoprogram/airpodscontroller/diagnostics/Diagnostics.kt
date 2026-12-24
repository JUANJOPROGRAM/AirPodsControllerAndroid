package com.juanjoprogram.airpodscontroller.diagnostics

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import com.juanjoprogram.airpodscontroller.bluetooth.AapConnection
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsFinder
import com.juanjoprogram.airpodscontroller.bluetooth.L2capSocketFactory
import com.juanjoprogram.airpodscontroller.bluetooth.L2capStrategy
import com.juanjoprogram.airpodscontroller.bluetooth.ProximityScanner
import com.juanjoprogram.airpodscontroller.bluetooth.closeQuietly
import com.juanjoprogram.airpodscontroller.bluetooth.connectWithTimeout
import com.juanjoprogram.airpodscontroller.bluetooth.hasBluetoothPermission
import com.juanjoprogram.airpodscontroller.bluetooth.hasScanPermission
import com.juanjoprogram.airpodscontroller.protocol.AapEvent
import com.juanjoprogram.airpodscontroller.protocol.AapPackets
import com.juanjoprogram.airpodscontroller.protocol.AapParser
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import com.juanjoprogram.airpodscontroller.protocol.ProximityParser
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Informe de compatibilidad. Las líneas van al registro, que luego se comparte. */
// Cada función que usa Bluetooth se llama tras comprobar el permiso en run().
@SuppressLint("MissingPermission")
class Diagnostics(
    private val context: Context,
    private val log: DiagnosticLog,
    private val factory: L2capSocketFactory,
) {
    suspend fun run(adapter: BluetoothAdapter, device: BluetoothDevice) {
        if (!hasBluetoothPermission(context)) {
            log.add("Diagnóstico: falta el permiso de Bluetooth")
            return
        }
        log.add("=== INICIO DEL DIAGNÓSTICO ===")
        log.add("Fabricante: ${Build.MANUFACTURER} | Modelo: ${Build.MODEL}")
        log.add("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), parche ${Build.VERSION.SECURITY_PATCH}")
        log.add("Compilación: ${Build.DISPLAY}")
        log.add("Conectado según el sistema: ${AirPodsFinder(context).isSystemConnected(device) ?: "desconocido"}")
        log.add("Permiso BLUETOOTH_SCAN: ${if (hasScanPermission(context)) "sí" else "no"}")
        log.add("UUID del auricular: ${device.uuids?.joinToString { it.uuid.toString() } ?: "ninguno"}")
        factory.availableConstructors().forEach { log.add("Constructor BluetoothSocket$it") }

        listenAdverts(adapter)

        var working: L2capStrategy? = null
        for (strategy in factory.strategies(adapter, device)) {
            if (tryStrategy(strategy) && working == null) working = strategy
            delay(PAUSE_MS)
        }

        val selected = working
        if (selected != null) testProtocol(selected) else probeRfcomm(device)
        log.add("=== FIN DEL DIAGNÓSTICO ===")
    }

    /** Anuncios BLE de proximidad: solo bytes sin cifrar y señal, nunca la dirección. */
    private suspend fun listenAdverts(adapter: BluetoothAdapter) {
        val adverts = mutableListOf<Pair<String, Int>>()
        val scanner = ProximityScanner(context, adapter, log) { _, rssi, data ->
            if (data.size >= 2 && data[0].toInt() == ProximityParser.TYPE) {
                val visible = data.copyOfRange(2, minOf(data.size, 2 + ProximityParser.PUBLIC_BYTES))
                synchronized(adverts) { adverts += Redaction.hex(visible) to rssi }
            }
        }
        if (!scanner.start()) {
            log.add("BLE: escucha no disponible (requiere Android 12 y el permiso de dispositivos cercanos)")
            return
        }
        log.add("BLE: escuchando ${SCAN_MS / 1000} s")
        try {
            delay(SCAN_MS)
        } finally {
            scanner.stop()
        }
        val received = synchronized(adverts) { adverts.toList() }
        log.add("BLE: ${received.size} anuncios 0x07")
        received.groupBy({ it.first }, { it.second }).entries.take(MAX_ADVERT_LINES).forEach { (bytes, rssi) ->
            log.add("BLE ${bytes} | ${rssi.size} veces, RSSI ${rssi.min()} a ${rssi.max()} dBm")
        }
    }

    private suspend fun tryStrategy(strategy: L2capStrategy): Boolean {
        var socket: BluetoothSocket? = null
        return try {
            socket = strategy.create()
            socket.connectWithTimeout()
            log.add("L2CAP ${strategy.name}: CONECTA")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.add("L2CAP ${strategy.name}: $e")
            false
        } finally {
            socket?.closeQuietly()
        }
    }

    private suspend fun testProtocol(strategy: L2capStrategy) {
        val mode = MutableStateFlow<ListeningMode?>(null)
        val received = MutableStateFlow(0)
        var connection: AapConnection? = null
        try {
            val socket = strategy.create()
            try {
                socket.connectWithTimeout()
            } catch (e: Exception) {
                socket.closeQuietly()
                throw e
            }
            val active = AapConnection(socket, log)
            connection = active
            coroutineScope {
                val reader = launch {
                    active.readLoop { packet ->
                        received.value++
                        val event = AapParser.parse(packet)
                        if (event is AapEvent.ModeChanged) mode.value = event.mode
                    }
                }
                active.initialize()
                delay(RESPONSE_WAIT_MS)
                log.add("Respuesta al saludo: ${if (received.value > 0) "${received.value} paquetes" else "ninguna"}")
                testModes(active, mode)
                active.close()
                reader.join()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.add("Prueba del protocolo interrumpida: $e")
        } finally {
            connection?.close()
        }
    }

    private suspend fun testModes(active: AapConnection, mode: MutableStateFlow<ListeningMode?>) {
        val initial = mode.value
        log.add("Modo inicial: ${initial ?: "desconocido"}")
        for (target in ListeningMode.entries) {
            // Si ya estaba en ese modo no habría notificación nueva que distinguir.
            val already = mode.value == target
            mode.value = null
            active.send(AapPackets.setListeningMode(target))
            val confirmed = withTimeoutOrNull(MODE_WAIT_MS) { mode.first { it == target } } != null
            val result = when {
                confirmed -> "confirmado"
                already -> "sin notificación (ya estaba activo)"
                else -> "sin confirmación"
            }
            log.add("Modo $target: $result")
            if (confirmed) delay(MODE_WAIT_MS)
        }
        if (initial != null) {
            active.send(AapPackets.setListeningMode(initial))
            delay(PAUSE_MS)
            log.add("Vuelta al modo inicial enviada: $initial")
        } else {
            log.add("No se restaura el modo: el inicial es desconocido")
        }
    }

    private suspend fun probeRfcomm(device: BluetoothDevice) {
        for (uuid in RFCOMM_UUIDS) {
            var socket: BluetoothSocket? = null
            try {
                socket = device.createInsecureRfcommSocketToServiceRecord(uuid)
                socket.connectWithTimeout()
                log.add("RFCOMM $uuid: abierto, escuchando ${LISTEN_MS / 1000} s")
                listen(socket)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.add("RFCOMM $uuid: $e")
            } finally {
                socket?.closeQuietly()
            }
        }
    }

    // Primero solo escucha; después envía una vez el saludo AAP por si el canal lo habla.
    private suspend fun listen(socket: BluetoothSocket) = coroutineScope {
        var total = 0
        val reader = launch(Dispatchers.IO) {
            val buffer = ByteArray(1024)
            try {
                while (true) {
                    val read = socket.inputStream.read(buffer)
                    if (read < 0) break
                    total += read
                    log.add("RFCOMM RX ${Redaction.maskedHex(buffer.copyOf(read))}")
                }
            } catch (_: IOException) {
                // Se cierra el socket al terminar la escucha.
            }
        }
        delay(LISTEN_MS)
        val before = total
        try {
            withContext(Dispatchers.IO) {
                socket.outputStream.write(AapPackets.handshake())
                socket.outputStream.flush()
            }
            log.add("RFCOMM TX saludo AAP")
            delay(RESPONSE_WAIT_MS)
            val answer = total - before
            // Algún clon devuelve lo mismo que recibe: eso no es una respuesta.
            val echo = answer == AapPackets.handshake().size
            log.add("RFCOMM: respuesta al saludo: ${if (answer > 0) "$answer bytes" else "ninguna"}${if (echo) " (parece un eco)" else ""}")
        } catch (e: IOException) {
            log.add("RFCOMM: no se pudo enviar el saludo: $e")
        }
        socket.closeQuietly()
        reader.join()
        log.add("RFCOMM: $total bytes recibidos")
    }

    private companion object {
        const val PAUSE_MS = 1_000L
        const val RESPONSE_WAIT_MS = 2_000L
        const val MODE_WAIT_MS = 3_000L
        const val LISTEN_MS = 3_000L
        const val SCAN_MS = 8_000L
        const val MAX_ADVERT_LINES = 20
        val RFCOMM_UUIDS: List<UUID> = listOf(
            UUID.fromString("00001101-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("fe010000-1234-5678-abcd-00805f9b34fb"),
        )
    }
}
