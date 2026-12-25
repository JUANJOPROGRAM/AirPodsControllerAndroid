package com.juanjoprogram.airpodscontroller.location

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// Modelo y reglas de guardado. Kotlin puro. Nunca escribir estas posiciones en un registro.

enum class SeenEvent { CONECTADO, DESCONECTADO, EN_USO }

/** Dónde estaba ESTE TELÉFONO mientras estaba conectado a los audífonos. */
data class LastSeen(
    val lat: Double,
    val lon: Double,
    val accuracyM: Float,
    val timeMs: Long,
    val event: SeenEvent,
) {
    // Sin coordenadas, por si acaba en un registro.
    override fun toString() = "LastSeen($event)"
}

/** Distancia en metros (fórmula del semiverseno). */
fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * 6_371_000.0 * asin(min(1.0, sqrt(a)))
}

/** Solo se conserva la última: guardar por dónde se ha ido no aporta nada aquí. */
object SeenHistory {
    const val MAX = 1
    const val MERGE_METERS = 60.0
    const val POOR_ACCURACY_M = 200f
    const val RECENT_MS = 10 * 60_000L

    /** Añade [new] a [history] (la más reciente primero) aplicando las reglas. */
    fun add(history: List<LastSeen>, new: LastSeen): List<LastSeen> {
        if (new.lat !in -90.0..90.0 || new.lon !in -180.0..180.0) return history
        val last = history.firstOrNull() ?: return listOf(new)
        // Un aviso más antiguo que lo guardado llegó tarde.
        if (new.timeMs < last.timeMs) return history
        // Una posición mala no sustituye a una reciente mejor.
        if (new.accuracyM > POOR_ACCURACY_M && last.accuracyM < new.accuracyM &&
            new.timeMs - last.timeMs < RECENT_MS
        ) {
            return history
        }
        if (distanceMeters(last.lat, last.lon, new.lat, new.lon) < MERGE_METERS) {
            // Mismo sitio: hora nueva y la posición más precisa de las dos.
            val merged = if (last.accuracyM < new.accuracyM) {
                new.copy(lat = last.lat, lon = last.lon, accuracyM = last.accuracyM)
            } else {
                new
            }
            return listOf(merged) + history.drop(1)
        }
        return (listOf(new) + history).take(MAX)
    }

    fun encode(history: List<LastSeen>): String = history.joinToString("\n") {
        "${it.lat};${it.lon};${it.accuracyM};${it.timeMs};${it.event.name}"
    }

    /** Las líneas dañadas se ignoran. */
    fun decode(text: String): List<LastSeen> = text.lineSequence().mapNotNull { line ->
        val parts = line.split(';')
        if (parts.size != 5) return@mapNotNull null
        LastSeen(
            lat = parts[0].toDoubleOrNull() ?: return@mapNotNull null,
            lon = parts[1].toDoubleOrNull() ?: return@mapNotNull null,
            accuracyM = parts[2].toFloatOrNull() ?: return@mapNotNull null,
            timeMs = parts[3].toLongOrNull() ?: return@mapNotNull null,
            event = SeenEvent.entries.firstOrNull { it.name == parts[4] } ?: return@mapNotNull null,
        )
    }.toList()
}

/** Cuánto hace de algo, sin texto: la pantalla pone las palabras. */
sealed interface Age {
    data object Now : Age
    data class Minutes(val value: Int) : Age
    data class Hours(val value: Int) : Age
    data class Days(val value: Int) : Age
}

fun ageOf(thenMs: Long, nowMs: Long): Age {
    val minutes = (nowMs - thenMs).coerceAtLeast(0) / 60_000
    return when {
        minutes < 1 -> Age.Now
        minutes < 60 -> Age.Minutes(minutes.toInt())
        minutes < 24 * 60 -> Age.Hours((minutes / 60).toInt())
        else -> Age.Days((minutes / (24 * 60)).toInt())
    }
}
