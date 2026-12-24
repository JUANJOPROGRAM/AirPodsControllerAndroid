package com.juanjoprogram.airpodscontroller.ui

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** La ventana que sale al conectar debe abrirse sin fallos. */
@RunWith(AndroidJUnit4::class)
class PopupActivityTest {
    @Test
    fun laVentanaSeAbre() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(instrumentation.targetContext, PopupActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent)
        assertFalse(activity.isFinishing)
        activity.finish()
    }
}
