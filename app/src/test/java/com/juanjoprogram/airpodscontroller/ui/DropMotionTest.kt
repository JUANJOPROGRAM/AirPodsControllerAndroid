package com.juanjoprogram.airpodscontroller.ui

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DropMotionTest {
    private val frame = 1f / 60f

    @Test
    fun acompanaAlDedoAunqueNoPareDeMoverse() {
        val motion = DropMotion(0f)
        var previous = 0f
        var finger = 0f
        // Un segundo de lado a lado, con el dedo moviéndose en todos los fotogramas.
        repeat(60) { index ->
            finger = 3f * (index + 1) / 60f
            motion.step(finger, frame, following = true)
            val advance = motion.position - previous
            previous = motion.position
            // Avanza siempre, sin saltos de botón en botón.
            if (index > 5) assertTrue(advance in 0.03f..0.08f)
            assertTrue(abs(finger - motion.position) < 0.2f)
        }
    }

    @Test
    fun sePuedeDejarEntreDosPestanas() {
        val motion = DropMotion(1f)
        repeat(60) { motion.step(1.5f, frame, following = true) }
        assertEquals(1.5f, motion.position, 0.001f)
    }

    @Test
    fun alSoltarLlegaALaPestanaYSePara() {
        val motion = DropMotion(1.4f)
        var frames = 0
        while (!motion.step(1f, frame, following = false)) assertTrue(++frames < 120)
        assertEquals(1f, motion.position, 0f)
        assertEquals(0f, motion.velocity, 0f)
    }

    @Test
    fun noSeDescontrolaConFotogramasLentos() {
        val motion = DropMotion(0f)
        repeat(40) { motion.step(3f, 0.4f, following = true) }
        assertEquals(3f, motion.position, 0.001f)
    }
}
