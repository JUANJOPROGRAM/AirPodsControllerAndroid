package com.juanjoprogram.airpodscontroller.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

data class ApkCheck(val problem: ApkProblem?, val versionCode: Long)

/** Compara un APK descargado con la app instalada. */
class ApkInspector(private val context: Context) {
    fun check(apk: File): ApkCheck {
        val manager = context.packageManager
        val installed = manager.getPackageInfo(context.packageName, flags())
        val archive = manager.getPackageArchiveInfo(apk.absolutePath, flags())
            ?: return ApkCheck(ApkProblem.UNREADABLE, 0L)
        val problem = DownloadRules.checkPackage(
            expectedPackage = context.packageName,
            installedVersionCode = installed.longVersionCode,
            installedSigners = signers(installed),
            apkPackage = archive.packageName,
            apkVersionCode = archive.longVersionCode,
            apkSigners = signers(archive),
        )
        return ApkCheck(problem, archive.longVersionCode)
    }

    // En Android 9, getPackageArchiveInfo puede no rellenar signingInfo: se pide también el campo antiguo.
    @Suppress("DEPRECATION")
    private fun flags(): Int = if (Build.VERSION.SDK_INT == Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
    } else {
        PackageManager.GET_SIGNING_CERTIFICATES
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val certificates = info.signingInfo?.apkContentsSigners ?: info.signatures ?: return emptySet()
        return certificates.map { certificate ->
            MessageDigest.getInstance("SHA-256")
                .digest(certificate.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }
}
