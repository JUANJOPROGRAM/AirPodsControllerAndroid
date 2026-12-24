package com.juanjoprogram.airpodscontroller.update

import android.content.Context
import androidx.core.content.edit
import java.io.File

internal class UpdatePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    var lastCheckMillis: Long
        get() = prefs.getLong(LAST_CHECK, 0L)
        set(value) = prefs.edit { putLong(LAST_CHECK, value) }

    /** Marca que la app inició una actualización. Se escribe antes de que el sistema cierre el proceso. */
    fun expectUpdate(versionCode: Long) = prefs.edit(commit = true) { putLong(EXPECTED, versionCode) }

    fun clearExpectedUpdate() = prefs.edit(commit = true) { remove(EXPECTED) }

    /** Devuelve la versión esperada y borra la marca. */
    fun takeExpectedUpdate(): Long? {
        if (!prefs.contains(EXPECTED)) return null
        val versionCode = prefs.getLong(EXPECTED, 0L)
        clearExpectedUpdate()
        return versionCode
    }

    private companion object {
        const val LAST_CHECK = "last_check"
        const val EXPECTED = "expected_version_code"
    }
}

internal fun updatesDir(context: Context) = File(context.cacheDir, "updates")
