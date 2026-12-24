package com.juanjoprogram.airpodscontroller.bluetooth

/**
 * Decide qué estrategia probar. Todas llegan a la misma pila: si una crea el socket y no
 * conecta, solo se prueba una más que también lo cree (a ser posible la segura si la primera
 * era insegura). Las que no se pueden ni crear no cuentan. Kotlin puro.
 */
class StrategyPlan<T>(strategies: List<T>, private val isSecure: (T) -> Boolean) {
    private val pending = strategies.toMutableList()
    private var failedConnections = 0
    private var preferSecure = false

    fun next(): T? {
        if (failedConnections >= MAX_FAILED_CONNECTIONS || pending.isEmpty()) return null
        val index = if (preferSecure) pending.indexOfFirst(isSecure).coerceAtLeast(0) else 0
        return pending.removeAt(index)
    }

    /** El socket de [strategy] se creó, pero no conectó. */
    fun connectFailed(strategy: T) {
        if (failedConnections++ == 0) preferSecure = !isSecure(strategy)
    }

    private companion object {
        const val MAX_FAILED_CONNECTIONS = 2
    }
}
