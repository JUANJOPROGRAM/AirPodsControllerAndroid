package com.juanjoprogram.airpodscontroller.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.core.content.edit
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.diagnostics.DiagnosticLog
import com.juanjoprogram.airpodscontroller.diagnostics.Diagnostics
import com.juanjoprogram.airpodscontroller.protocol.AapEvent
import com.juanjoprogram.airpodscontroller.protocol.AapPackets
import com.juanjoprogram.airpodscontroller.protocol.AapParser
import com.juanjoprogram.airpodscontroller.protocol.BatteryState
import com.juanjoprogram.airpodscontroller.protocol.ListeningMode
import com.juanjoprogram.airpodscontroller.protocol.ProximityParser
import com.juanjoprogram.airpodscontroller.protocol.ProximityReading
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
    private val chooser = ProximityChooser()
    private val sides = SideResolver()
    private val scanner by lazy { ProximityScanner(this.context, finder.adapter, log, ::onAdvert) }

    private val _state = MutableStateFlow(AirPodsUiState())
    val state: StateFlow<AirPodsUiState> = _state.asStateFlow()

    // Todo lo siguiente se protege con [lock]. [generation] descarta sesiones antiguas.
    private val lock = Any()
    private var generation = 0
    private var session: Job? = null
    private var connection: AapConnection? = null
    private var pendingTimeout: Job? = null
    private var sideTimeout: Job? = null
    private var targetAddress: String? = null
    private var userDisconnected = false
    private val aclConnected = mutableSetOf<String>()
    private var loggedReading: Any? = null

    /**
     * Versión del sistema en la que el canal de control no se pudo abrir. Mientras no cambie se
     * muestra el modo limitado desde el principio y el intento se hace sin hacer esperar.
     */
    private val prefs = this.context.getSharedPreferences("conexion", Context.MODE_PRIVATE)
    private var blockedSystem: String?
        get() = prefs.getString("sistema_bloqueado", null)
        set(value) = prefs.edit { putString("sistema_bloqueado", value) }

    fun refresh() {
        synchronized(lock) {
            if (_state.value.diagnosticsRunning) return
            val problem = availabilityProblem()
            if (problem != null) {
                stopSessionLocked()
                _state.value = AirPodsUiState(connection = problem)
                syncScannerLocked()
                return
            }
            val devices = finder.find(aclConnected)
            val active = session?.isActive == true
            val selected = devices.firstOrNull { it.address == targetAddress } ?: devices.firstOrNull()
            if (devices.isEmpty()) {
                stopSessionLocked()
                _state.value = AirPodsUiState(connection = ConnectionState.SinDispositivo)
                syncScannerLocked()
                return
            }
            val current = _state.value.connection
            val keep = active || current is ConnectionState.Error ||
                (current == ConnectionState.Limitado && selected?.isConnected == true)
            if (!keep && current == ConnectionState.Limitado) setIdleLocked(ConnectionState.Desconectado)
            _state.update {
                it.copy(
                    connection = if (keep) it.connection else ConnectionState.Desconectado,
                    deviceName = selected?.name,
                    candidates = devices,
                )
            }
            syncScannerLocked()
        }
    }

    /** Conecta con [device] o, si es null, con el elegido antes o el que esté conectado. */
    fun connect(device: AirPodsDevice? = null) {
        synchronized(lock) {
            userDisconnected = false
            startSessionLocked(device?.address, initialDelayMs = 0)
        }
    }

    /** Reintento pedido por el usuario: empieza de cero, aunque ya se supiera bloqueado. */
    fun retry() {
        synchronized(lock) {
            userDisconnected = false
            blockedSystem = null
            stopSessionLocked()
            startSessionLocked(null, initialDelayMs = 0)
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
            val wasActive = previous?.isActive == true || _state.value.connection == ConnectionState.Limitado
            stopSessionLocked()
            val device = selectDeviceLocked(null)
            val adapter = finder.adapter
            if (device == null || adapter == null) {
                log.add("Diagnóstico: no hay AirPods emparejados")
                setIdleLocked(ConnectionState.SinDispositivo)
                return
            }
            _state.update { it.copy(diagnosticsRunning = true) }
            setIdleLocked(ConnectionState.Desconectado)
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
            if (session?.isActive == true && targetAddress == address) {
                syncScannerLocked()
                return
            }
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
        setIdleLocked(waitingState())
        session = scope.launch {
            delay(initialDelayMs)
            sessionLoop(gen, device, factory.strategies(adapter, device))
        }
    }

    private fun waitingState(): ConnectionState =
        if (blockedSystem == Build.FINGERPRINT) ConnectionState.Limitado else ConnectionState.Conectando

    private fun stopSessionLocked() {
        generation++
        session?.cancel()
        session = null
        pendingTimeout?.cancel()
        pendingTimeout = null
        connection?.close()
        connection = null
        _state.update { if (it.sidePositions != null) it.copy(battery = BatteryState(), sidePositions = null) else it }
    }

    /** Cambia el estado de conexión y borra los datos de la sesión anterior. */
    private fun setIdleLocked(newState: ConnectionState) {
        sideTimeout?.cancel()
        sides.reset()
        _state.update {
            // Lo leído por BLE sigue valiendo mientras se reintenta o se queda en limitado.
            val keepBle = it.sidePositions != null &&
                (newState == ConnectionState.Conectando || newState == ConnectionState.Limitado)
            it.copy(
                connection = newState,
                currentMode = null,
                pendingMode = null,
                unconfirmedMode = null,
                battery = if (keepBle) it.battery else BatteryState(),
                sidePositions = it.sidePositions.takeIf { keepBle },
                ear = null,
                earPositions = null,
                conversationalAwareness = null,
            )
        }
        syncScannerLocked()
    }

    /** Escucha BLE solo con el auricular conectado al sistema y sin canal AAP. */
    private fun syncScannerLocked() {
        if (scanWantedLocked()) {
            scanner.start()
        } else {
            scanner.stop()
            chooser.reset()
            loggedReading = null
        }
    }

    private fun scanWantedLocked(): Boolean {
        val current = _state.value
        val waiting = current.connection == ConnectionState.Conectando ||
            current.connection == ConnectionState.Limitado
        if (!waiting || connection != null || current.diagnosticsRunning) return false
        val address = targetAddress ?: return false
        val device = finder.device(address) ?: return false
        return finder.isSystemConnected(device) ?: (address in aclConnected)
    }

    private fun onAdvert(id: String, rssi: Int, data: ByteArray) {
        val reading = ProximityParser.parse(data) ?: return
        synchronized(lock) {
            if (!scanWantedLocked()) return
            if (!chooser.offer(id, rssi, SystemClock.elapsedRealtime())) return
            _state.update {
                it.copy(battery = it.battery.mergedWith(reading.battery), sidePositions = reading.positions)
            }
            logReadingLocked(reading)
        }
    }

    /** Solo la primera vez y cuando cambian batería o posición. */
    private fun logReadingLocked(reading: ProximityReading) {
        val battery = reading.battery.copy(primary = null)
        val summary = battery to reading.positions
        if (summary == loggedReading) return
        loggedReading = summary
        log.add(
            "BLE: batería izq ${battery.left?.level}, der ${battery.right?.level}, " +
                "estuche ${battery.caseBattery?.level}; " +
                "posición izq ${reading.positions.left}, der ${reading.positions.right}",
        )
    }

    private fun updateIfCurrent(gen: Int, transform: (AirPodsUiState) -> AirPodsUiState) {
        synchronized(lock) { if (gen == generation) _state.update(transform) }
    }

    private suspend fun sessionLoop(gen: Int, device: BluetoothDevice, strategies: List<L2capStrategy>) {
        var retries = 0
        var everOpened = false
        while (true) {
            synchronized(lock) {
                if (gen != generation) return
                setIdleLocked(waitingState())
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
                    // Los datos AAP mandan: fuera lo leído por BLE.
                    _state.update {
                        if (it.sidePositions != null) it.copy(battery = BatteryState(), sidePositions = null) else it
                    }
                    syncScannerLocked()
                }
                everOpened = true
                blockedSystem = null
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
            // Si el canal nunca se abrió, basta un reintento para saber que no se va a abrir.
            val maxRetries = if (everOpened) MAX_RETRIES else FIRST_OPEN_RETRIES
            val retry = problem == null && systemConnected && !userDisconnected && retries < maxRetries
            if (!retry) {
                val end = problem ?: when {
                    systemConnected && !everOpened -> ConnectionState.Limitado
                    systemConnected -> ConnectionState.Error(context.getString(R.string.error_connection), detail)
                    everOpened -> ConnectionState.Desconectado
                    else -> ConnectionState.Error(context.getString(R.string.error_not_connected), detail)
                }
                if (end == ConnectionState.Limitado) blockedSystem = Build.FINGERPRINT
                synchronized(lock) { if (gen == generation) setIdleLocked(end) }
                return
            }
            synchronized(lock) { if (gen == generation) setIdleLocked(waitingState()) }
            delay(RETRY_BASE_MS shl retries)
            retries++
            log.add("Reintento $retries de $maxRetries")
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
            is AapEvent.Battery -> synchronized(lock) {
                if (gen != generation) return
                val merged = _state.value.battery.mergedWith(event.state)
                sides.onBattery(merged, SystemClock.elapsedRealtime())
                _state.update { it.copy(battery = merged, earPositions = resolveSidesLocked()) }
            }
            is AapEvent.EarDetection -> synchronized(lock) {
                if (gen != generation) return
                val changed = event.state != _state.value.ear
                sides.onEar(event.state, SystemClock.elapsedRealtime())
                _state.update { it.copy(ear = event.state, earPositions = resolveSidesLocked()) }
                if (!changed) return
                // Si la batería no aclara el lado a tiempo, se decide con lo que haya.
                sideTimeout?.cancel()
                sideTimeout = scope.launch {
                    delay(SideResolver.WAIT_MS + 100)
                    updateIfCurrent(gen) { it.copy(earPositions = resolveSidesLocked()) }
                }
            }
            is AapEvent.ConversationalAwareness ->
                updateIfCurrent(gen) { it.copy(conversationalAwareness = event.enabled) }
            is AapEvent.Other -> Unit
        }
    }

    private fun resolveSidesLocked() = sides.resolve(SystemClock.elapsedRealtime())

    private fun ConnectionState.isLive() =
        this == ConnectionState.Conectado || this == ConnectionState.Conectando ||
            this == ConnectionState.Limitado || this is ConnectionState.Error

    private companion object {
        const val CONFIRM_TIMEOUT_MS = 2_000L
        const val ACL_SETTLE_MS = 1_500L
        const val RETRY_BASE_MS = 2_000L
        const val STABLE_MS = 30_000L
        const val MAX_RETRIES = 3
        const val FIRST_OPEN_RETRIES = 1
    }
}
