package com.juanjoprogram.airpodscontroller.ui

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GlassSettingsTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private var before = 0

    @Before
    fun guardar() {
        before = context.glassSettings.clarity.value
    }

    @After
    fun devolver() = context.glassSettings.set(before)

    @Test
    fun soloSeRecuerdaLoQueSeSuelta() {
        val settings = GlassSettings(context)
        settings.set(80)
        settings.preview(10)
        assertEquals(10, settings.clarity.value)
        assertEquals(80, GlassSettings(context).clarity.value)

        settings.restore()
        assertEquals(80, settings.clarity.value)
        settings.set(140)
        assertEquals(100, GlassSettings(context).clarity.value)
    }
}
