package com.juanjoprogram.airpodscontroller.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassMaterialTest {
    @Test
    fun `el equilibrado es el aspecto de siempre`() {
        assertEquals(GlassMaterial(blur = 3f, veil = 0.17f, dim = 0.62f, power = 1f, tone = 0.27f), GlassMaterial.at(50))
    }

    @Test
    fun `cada nivel deja ver un poco mas que el anterior`() {
        (0..99).forEach { level ->
            val now = GlassMaterial.at(level)
            val next = GlassMaterial.at(level + 1)
            assertTrue("velo en $level", next.veil < now.veil)
            assertTrue("desenfoque en $level", next.blur < now.blur)
            // Sin escalones: ningún paso cambia el velo más de un 2 %.
            assertTrue("salto en $level", now.veil - next.veil < 0.02f)
        }
    }

    @Test
    fun `fuera de rango se queda en los extremos`() {
        assertEquals(GlassMaterial.at(0), GlassMaterial.at(-20))
        assertEquals(GlassMaterial.at(100), GlassMaterial.at(300))
    }
}
