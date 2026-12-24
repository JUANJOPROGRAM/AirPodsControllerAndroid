package com.juanjoprogram.airpodscontroller.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Test

class StrategyPlanTest {
    private data class Fake(val name: String, val secure: Boolean = true, val creates: Boolean = true)

    /** Nombres intentados cuando ninguna conecta. */
    private fun attempts(vararg strategies: Fake): List<String> {
        val plan = StrategyPlan(strategies.toList()) { it.secure }
        return generateSequence { plan.next() }
            .onEach { if (it.creates) plan.connectFailed(it) }
            .map { it.name }
            .toList()
    }

    @Test
    fun onlyTwoSocketsAreConnected() {
        assertEquals(listOf("a", "b"), attempts(Fake("a", secure = false), Fake("b"), Fake("c")))
    }

    @Test
    fun secondAttemptPrefersTheSecureOne() {
        assertEquals(
            listOf("a", "c"),
            attempts(Fake("a", secure = false), Fake("b", secure = false), Fake("c")),
        )
    }

    @Test
    fun uncreatableSocketsDoNotCount() {
        assertEquals(
            listOf("x", "a", "y", "b"),
            attempts(Fake("x", creates = false), Fake("a"), Fake("y", creates = false), Fake("b"), Fake("c")),
        )
    }

    @Test
    fun keepsOrderWhenThereIsNoSecureLeft() {
        assertEquals(listOf("a", "b"), attempts(Fake("a", secure = false), Fake("b", secure = false)))
    }
}
