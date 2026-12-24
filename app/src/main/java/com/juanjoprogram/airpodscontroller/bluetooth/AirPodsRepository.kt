package com.juanjoprogram.airpodscontroller.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.SystemClock
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.diagnostics.DiagnosticLog
import com.juanjoprogram.airpodscontroller.diagnostics.Diagnostics
import com.juanjoprogram.airpodscontroller.protocol.AapEvent
import com.juanjoprogram.airpodscontroller.protocol.AapPackets
import com.juanjoprogram.airpodscontroller.protocol.AapParser
import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Único punto de acceso al auricular. Los métodos pueden llamarse desde el hilo principal. */
class AirPodsRepository(context: Context, val log: DiagnosticLog) {
    private val context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val finder = AirPodsFinder(this.context)
    private val factory by lazy { L2capSocketFactory(log) }
    private val client = AapClient(log)

    private val _state = MutableStateFlow(AirPodsUiState())
    val state: StateFlow<AirPodsUiState> = _state.asStateFlow()

    // Todo lo siguiente se protege con [lock]. [generation] descarta sesiones antiguas.
    private val lock = Any()
    private var generation = 0
    private var session: Job? = null
    private var connection: AapConnection? = null
    private var pendingTimeout: Job? = null
    private var targetAddress: String? = null
    private var userDisconnected = false
    private val aclConnected = mutableSetOf<String>()

    fun refresh() {
        synchronized(lock) {
            if (_state.value.diagnosticsRunning) return
            val problem = availabilityProblem()
            if (problem != null) {
                stopSessionLocked()
                _state.value = AirPodsUiState(connection = problem)
                return
            }
            val devices = finder.find(aclConnected)
            val active = session?.isActive == true
            val selected = devices.firstOrNull { it.address == targetAddress } ?: devices.firstOrNull()
            if (devices.isEmpty()) {
                stopSessionLocked()
                _state.value = AirPodsUiState(connection = ConnectionState.SinDispositivo)
                return
            }
            _state.update {
                val keep = active || it.connection is ConnectionState.Error
                it.copy(
                    connection = if (keep) it.connection else ConnectionState.Desconectado,
                    deviceName = selected?.name,
                    candidates = devices,
                )
            }
        }
    }

    /** Conecta con [device] o, si es null, con el elegido antes o el que esté conectado. */
    fun connect(device: AirPodsDevice? = null) {
        synchronized(lock) {
            userDisconnected = false
            startSessionLocked(device?.address, initialDelayMs = 0)
        }
    }

    fun disconnect() {
        synchronized(lock) {
            userDisconnected = true
            stopSessionLocked()
            if (_state.value.connection.isLive()) setIdleLocked(ConnectionState.Desconectado)
        }
    }

    /** No cambia [AirPodsUiState.currentMode] hasta que el auricular lo confirme. */
    fun setMode(mode: ListeningMode) {
        synchronized(lock) {
            val active = connection ?: return
            if (_state.value.connection != ConnectionState.Conectado) return
            val current = _state.value
            // El modo ya está confirmado y no hay otra orden en curso.
            if (mode == current.currentMode && current.pendingMode == null && current.unconfirmedMode == null) return
            val gen = generation
            pendingTimeout?.cancel()
            _state.update { it.copy(pendingMode = mode, unconfirmedMode = null) }
            pendingTimeout = scope.launch {
                launch {
                    try {
                        active.send(AapPackets.setListeningMode(mode))
                    } catch (e: IOException) {
                        log.add("No se pudo enviar la orden: $e")
                        active.close()
                    }
                }
                delay(CONFIRM_TIMEOUT_MS)
                updateIfCurrent(gen) {
                    if (it.pendingMode == mode) it.copy(pendingMode = null, unconfirmedMode = mode) else it
                }
            }
        }
    }

    fun runDiagnostics() {
        synchronized(lock) {
            if (_state.value.diagnosticsRunning) return
            val problem = availabilityProblem()
            if (problem != null) {
                log.add("Diagnóstico no disponible: $problem")
                stopSessionLocked()
                setIdleLocked(problem)
                return
            }
            val previous = session
            val wasActive = previous?.isActive == true
            stopSessionLocked()
            val device = selectDeviceLocked(null)
            val adapter = finder.adapter
            if (device == null || adapter == null) {
                log.add("Diagnóstico: no hay AirPods emparejados")
                setIdleLocked(ConnectionState.SinDispositivo)
                return
            }
            setIdleLocked(ConnectionState.Desconectado)
            _state.update { it.copy(diagnosticsRunning = true) }
            scope.launch {
                try {
                    previous?.join()
                    Diagnostics(context, log, factory).run(adapter, device)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log.add("El diagnóstico terminó con error: $e")
                } finally {
                    synchronized(lock) {
                        _state.update { it.copy(diagnosticsRunning = false) }
                        if (wasActive && !userDisconnected) startSessionLocked(device.address, initialDelayMs = 1_000)
                    }
                }
            }
        }
    }

    /** Aviso ACL_CONNECTED del sistema. */
    fun onSystemConnected(device: BluetoothDevice) {
        synchronized(lock) {
            val address = device.address
            aclConnected += address
            userDisconnected = false
            if (session?.isActive == true && targetAddress == address) return
            startSessionLocked(address, initialDelayMs = ACL_SETTLE_MS)
        }
    }

    /** Aviso ACL_DISCONNECTED. Devuelve true si era el auricular en uso. */
    fun onSystemDisconnected(device: BluetoothDevice): Boolean {
        synchronized(lock) {
            val address = device.address
            aclConnected -= address
            if (targetAddress != null && targetAddress != address) return false
            if (_state.value.diagnosticsRunning) return true
            stopSessionLocked()
            setIdleLocked(ConnectionState.Desconectado)
            return true
        }
    }

    private fun availabilityProblem(): ConnectionState? = when {
        !hasBluetoothPermission(context) -> ConnectionState.SinPermiso
        !finder.isEnabled() -> ConnectionState.BluetoothApagado
        else -> null
    }

    private fun selectDeviceLocked(address: String?): BluetoothDevice? {
        val devices = finder.find(aclConnected)
        val wanted = address ?: targetAddress
        val chosen = devices.firstOrNull { it.address == wanted && (address != null || it.isConnected) }
            ?: devices.firstOrNull { it.isConnected }
            ?: devices.firstOrNull { it.address == wanted }
            ?: devices.firstOrNull()
        _state.update { it.copy(candidates = devices, deviceName = chosen?.name) }
        targetAddress = chosen?.address
        return chosen?.let { finder.device(it.address) }
    }

    private fun startSessionLocked(address: String?, initialDelayMs: Long) {
        if (_state.value.diagnosticsRunning) return
        val problem = availabilityProblem()
        if (problem != null) {
            stopSessionLocked()
            setIdleLocked(problem)
            return
        }
        val sameTarget = address == null || address == targetAddress
        if (sameTarget && session?.isActive == true) return
        stopSessionLocked()
        val device = selectDeviceLocked(address)
        val adapter = finder.adapter
        if (device == null || adapter == null) {
            setIdleLocked(ConnectionState.SinDispositivo)
            return
        }
        val gen = generation
        setIdleLocked(ConnectionState.Conectando)
        session = scope.launch {
            delay(initialDelayMs)
            sessionLoop(gen, device, factory.strategies(adapter, device))
        }
    }

    private fun stopSessionLocked() {
        generation++
        session?.cancel()
        session = null
        pendingTimeout?.cancel()
        pendingTimeout = null
        connection?.close()
        connection = null
    }

    /** Cambia el estado de conexión y borra los datos de la sesión anterior. */
    private fun setIdleLocked(newState: ConnectionState) {
        _state.update {
            it.copy(
                connection = newState,
                currentMode = null,
                pendingMode = null,
                unconfirmedMode = null,
                battery = BatteryState(),
                ear = null,
                conversationalAwareness = null,
            )
        }
    }

    private fun updateIfCurrent(gen: Int, transform: (AirPodsUiState) -> AirPodsUiState) {
        synchronized(lock) { if (gen == generation) _state.update(transform) }
    }

    private suspend fun sessionLoop(gen: Int, device: BluetoothDevice, strategies: List<L2capStrategy>) {
        var retries = 0
        while (true) {
            synchronized(lock) {
                if (gen != generation) return
                setIdleLocked(ConnectionState.Conectando)
            }
            var connectedAt = 0L
            var detail = "El canal AAP se cerró"
            try {
                val opened = client.open(strategies)
                synchronized(lock) {
                    if (gen != generation) {
                        opened.close()
                        return
                    }
                    connection = opened
                }
                connectedAt = SystemClock.elapsedRealtime()
                runConnection(gen, opened)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                detail = e.message ?: e.toString()
                log.add("Sesión terminada: $e")
            }
            // Solo una conexión estable reinicia el contador, para no reintentar sin fin.
            if (connectedAt != 0L && SystemClock.elapsedRealtime() - connectedAt > STABLE_MS) retries = 0

            val systemConnected = synchronized(lock) {
                if (gen != generation) return
                connection = null
                pendingTimeout?.cancel()
                finder.isSystemConnected(device) ?: (device.address in aclConnected)
            }
            val problem = availabilityProblem()
            val retry = problem == null && systemConnected && !userDisconnected && retries < MAX_RETRIES
            if (!retry) {
                val end = problem ?: if (connectedAt != 0L && !systemConnected) {
                    ConnectionState.Desconectado
                } else {
                    ConnectionState.Error(context.getString(R.string.error_connection), detail)
                }
                synchronized(lock) { if (gen == generation) setIdleLocked(end) }
                return
            }
            synchronized(lock) { if (gen == generation) setIdleLocked(ConnectionState.Conectando) }
            delay(RETRY_BASE_MS shl retries)
            retries++
            log.add("Reintento $retries de $MAX_RETRIES")
        }
    }

    private suspend fun runConnection(gen: Int, active: AapConnection) = coroutineScope {
        val reader = launch { active.readLoop { onPacket(gen, it) } }
        try {
            active.initialize()
            updateIfCurrent(gen) { it.copy(connection = ConnectionState.Conectado) }
        } catch (e: IOException) {
            log.add("Falló la inicialización: $e")
            active.close()
        }
        reader.join()
    }

    private fun onPacket(gen: Int, packet: ByteArray) {
        when (val event = AapParser.parse(packet)) {
            is AapEvent.ModeChanged -> updateIfCurrent(gen) {
                it.copy(
                    currentMode = event.mode,
                    pendingMode = it.pendingMode.takeIf { pending -> pending != event.mode },
                    unconfirmedMode = null,
                )
            }
            is AapEvent.Battery -> updateIfCurrent(gen) { it.copy(battery = it.battery.mergedWith(event.state)) }
            is AapEvent.EarDetection -> updateIfCurrent(gen) { it.copy(ear = event.state) }
            is AapEvent.ConversationalAwareness ->
                updateIfCurrent(gen) { it.copy(conversationalAwareness = event.enabled) }
            is AapEvent.Other -> Unit
        }
    }

    private fun ConnectionState.isLive() =
        this == ConnectionState.Conectado || this == ConnectionState.Conectando || this is ConnectionState.Error

    private companion object {
        const val CONFIRM_TIMEOUT_MS = 2_000L
        const val ACL_SETTLE_MS = 1_500L
        const val RETRY_BASE_MS = 2_000L
        const val STABLE_MS = 30_000L
        const val MAX_RETRIES = 3
    }
}
