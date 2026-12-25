package com.juanjoprogram.airpodscontroller.location

import android.content.BroadcastReceiver
import android.content.Context
import com.juanjoprogram.airpodscontroller.airPodsRepository
import com.juanjoprogram.airpodscontroller.bluetooth.AirPodsFinder
import com.juanjoprogram.airpodscontroller.bluetooth.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Guarda la posición del teléfono para unos audífonos. No registra nada. */
object LocationSaver {
    const val PERIOD_MS = 10 * 60_000L
    private const val RECEIVER_LIMIT_MS = 8_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun wanted(context: Context) =
        LocationStore.get(context).data.value.enabled && locationAccess(context) != LocationAccess.NINGUNO

    /** Desde un aviso del sistema: mantiene vivo el proceso hasta guardar, como mucho 8 s. */
    fun saveFromReceiver(
        receiver: BroadcastReceiver,
        context: Context,
        address: String,
        name: String?,
        event: SeenEvent,
    ) {
        val app = context.applicationContext
        if (!wanted(app)) return
        val time = System.currentTimeMillis()
        val pending = receiver.goAsync()
        scope.launch {
            try {
                withTimeoutOrNull(RECEIVER_LIMIT_MS) { save(app, mapOf(address to name), event, time) }
            } finally {
                pending?.finish()
            }
        }
    }

    /** Para los audífonos conectados en este momento. */
    suspend fun saveConnected(context: Context, event: SeenEvent = SeenEvent.EN_USO) {
        val app = context.applicationContext
        if (!wanted(app)) return
        val devices = connectedDevices(app)
        if (devices.isNotEmpty()) save(app, devices, event, System.currentTimeMillis())
    }

    private fun connectedDevices(context: Context): Map<String, String?> {
        val state = context.airPodsRepository.state.value
        val found = AirPodsFinder(context).find(emptySet())
        val connected = found.filter { it.isConnected }.ifEmpty {
            // Algunos sistemas no dejan preguntar si está conectado: vale el canal de la app.
            val live = state.connection == ConnectionState.Conectado || state.connection == ConnectionState.Limitado
            found.filter { live && it.name == state.deviceName }.take(1)
        }
        return connected.associate { it.address to it.name }
    }

    private suspend fun save(context: Context, devices: Map<String, String?>, event: SeenEvent, timeMs: Long) {
        val store = LocationStore.get(context)
        val generation = store.generation
        val location = PhoneLocator.current(context) ?: return
        val seen = LastSeen(
            lat = location.latitude,
            lon = location.longitude,
            accuracyM = if (location.hasAccuracy()) location.accuracy else SeenHistory.POOR_ACCURACY_M * 2,
            timeMs = timeMs,
            event = event,
        )
        devices.forEach { (address, name) -> store.add(address, name, seen, generation) }
    }
}
