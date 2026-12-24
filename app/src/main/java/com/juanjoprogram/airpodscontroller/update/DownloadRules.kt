package com.juanjoprogram.airpodscontroller.update

import java.io.File
import java.net.MalformedURLException
import java.net.URL
import java.security.MessageDigest

/** Motivo por el que se rechaza un APK descargado. */
enum class ApkProblem { UNREADABLE, WRONG_PACKAGE, NOT_NEWER, WRONG_SIGNER }

object DownloadRules {
    fun isAllowedUrl(url: String): Boolean = try {
        isAllowed(URL(url))
    } catch (_: MalformedURLException) {
        false
    }

    fun isAllowed(url: URL): Boolean {
        val host = url.host.lowercase()
        return url.protocol == "https" &&
            url.userInfo == null &&
            (url.port == -1 || url.port == 443) &&
            (host == "github.com" || host.endsWith(".githubusercontent.com"))
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun matches(file: File, sizeBytes: Long, sha256: String): Boolean =
        file.isFile && file.length() == sizeBytes && sha256(file).equals(sha256, ignoreCase = true)

    fun checkPackage(
        expectedPackage: String,
        installedVersionCode: Long,
        installedSigners: Set<String>,
        apkPackage: String,
        apkVersionCode: Long,
        apkSigners: Set<String>,
    ): ApkProblem? = when {
        apkPackage != expectedPackage -> ApkProblem.WRONG_PACKAGE
        apkVersionCode <= installedVersionCode -> ApkProblem.NOT_NEWER
        installedSigners.isEmpty() || apkSigners != installedSigners -> ApkProblem.WRONG_SIGNER
        else -> null
    }
}
