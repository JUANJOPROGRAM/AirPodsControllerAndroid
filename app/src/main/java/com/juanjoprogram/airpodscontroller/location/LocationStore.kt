package com.juanjoprogram.airpodscontroller.location

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Todo lo guardado. Las claves de los mapas son direcciones: no mostrar ni registrar. */
data class LocationData(
    val enabled: Boolean = false,
    val history: Map<String, List<LastSeen>> = emptyMap(),
    val names: Map<String, String> = emptyMap(),
) {
    /** La de [address] o, si no tiene ninguna, la más reciente de cualquiera. */
    fun latest(address: String?): Pair<String, LastSeen>? {
        history[address]?.firstOrNull()?.let { return address!! to it }
        return history.entries
            .mapNotNull { (key, list) -> list.firstOrNull()?.let { key to it } }
            .maxByOrNull { it.second.timeMs }
    }

    override fun toString() = "LocationData(enabled=$enabled)"
}

/** Últimas ubicaciones, solo en este teléfono (las copias de seguridad excluyen las preferencias). */
class LocationStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("ubicacion_audifonos", Context.MODE_PRIVATE)

    private val _data = MutableStateFlow(load())
    val data: StateFlow<LocationData> = _data.asStateFlow()

    /** Cambia al borrar: descarta las búsquedas de posición que ya estaban en marcha. */
    var generation = 0
        private set

    /** Si ya se pidió cada permiso, para mandar a los ajustes la siguiente vez. */
    var askedForeground: Boolean
        get() = prefs.getBoolean(ASKED_FOREGROUND, false)
        set(value) = prefs.edit { putBoolean(ASKED_FOREGROUND, value) }
    var askedBackground: Boolean
        get() = prefs.getBoolean(ASKED_BACKGROUND, false)
        set(value) = prefs.edit { putBoolean(ASKED_BACKGROUND, value) }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(ENABLED, enabled) }
        _data.value = _data.value.copy(enabled = enabled)
    }

    @Synchronized
    fun add(address: String, name: String?, seen: LastSeen, startedIn: Int = generation) {
        val current = _data.value
        if (!current.enabled || startedIn != generation) return
        val list = SeenHistory.add(current.history[address].orEmpty(), seen)
        if (list.isEmpty()) return
        prefs.edit {
            putString(HISTORY + address, SeenHistory.encode(list))
            if (name != null) putString(NAME + address, name)
        }
        _data.value = current.copy(
            history = current.history + (address to list),
            names = if (name != null) current.names + (address to name) else current.names,
        )
    }

    @Synchronized
    fun clear() {
        generation++
        val keys = prefs.all.keys.filter { it.startsWith(HISTORY) || it.startsWith(NAME) }
        prefs.edit { keys.forEach { remove(it) } }
        _data.value = LocationData(enabled = _data.value.enabled)
    }

    private fun load(): LocationData {
        val all = prefs.all
        fun strings(prefix: String) = all.entries
            .filter { it.key.startsWith(prefix) }
            .mapNotNull { (key, value) -> (value as? String)?.let { key.removePrefix(prefix) to it } }
            .toMap()
        return LocationData(
            enabled = prefs.getBoolean(ENABLED, false),
            history = strings(HISTORY).mapValues { SeenHistory.decode(it.value) }.filterValues { it.isNotEmpty() },
            names = strings(NAME),
        )
    }

    companion object {
        private const val ENABLED = "activado"
        private const val HISTORY = "historial_"
        private const val NAME = "nombre_"
        private const val ASKED_FOREGROUND = "pedido_primer_plano"
        private const val ASKED_BACKGROUND = "pedido_segundo_plano"

        @Volatile
        private var instance: LocationStore? = null

        fun get(context: Context): LocationStore = instance ?: synchronized(this) {
            instance ?: LocationStore(context.applicationContext).also { instance = it }
        }
    }
}
