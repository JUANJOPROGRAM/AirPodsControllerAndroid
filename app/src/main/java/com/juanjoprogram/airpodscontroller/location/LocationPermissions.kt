package com.juanjoprogram.airpodscontroller.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

enum class LocationAccess { NINGUNO, MIENTRAS_SE_USA, SIEMPRE }

private fun Context.granted(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

fun locationAccess(context: Context): LocationAccess = when {
    !context.granted(Manifest.permission.ACCESS_COARSE_LOCATION) &&
        !context.granted(Manifest.permission.ACCESS_FINE_LOCATION) -> LocationAccess.NINGUNO
    // Antes de Android 10 no hay permiso aparte para segundo plano.
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        context.granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> LocationAccess.SIEMPRE
    else -> LocationAccess.MIENTRAS_SE_USA
}
