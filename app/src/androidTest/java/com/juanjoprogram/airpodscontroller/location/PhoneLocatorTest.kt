package com.juanjoprogram.airpodscontroller.location

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** En el emulador: adb emu geo fix 2.2945 48.8584, y ejecutar con -e lat 48.8584. */
@RunWith(AndroidJUnit4::class)
class PhoneLocatorTest {
    @Test
    fun leeLaPosicionSimulada() {
        val expected = InstrumentationRegistry.getArguments().getString("lat")?.toDouble()
        assumeNotNull(expected)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val location = runBlocking { PhoneLocator.current(context, timeoutMs = 20_000) }
        assertNotNull(location)
        assertTrue(abs(location!!.latitude - expected!!) < 0.01)
    }
}
