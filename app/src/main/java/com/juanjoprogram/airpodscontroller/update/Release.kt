package com.juanjoprogram.airpodscontroller.update

import org.json.JSONException
import org.json.JSONObject

/** Archivo .apk de una versión. [sha256] es null si GitHub no publica un resumen válido. */
data class ApkAsset(val url: String, val sizeBytes: Long, val sha256: String?)

data class ReleaseInfo(
    val version: Version,
    val notes: String,
    val apk: ApkAsset?,
    val pageUrl: String,
) {
    /** Solo se instala lo que se puede comprobar: tamaño conocido, resumen y origen permitido. */
    val installable: Boolean
        get() = apk != null && apk.sizeBytes in 1..MAX_APK_BYTES && apk.sha256 != null &&
            DownloadRules.isAllowedUrl(apk.url)

    private companion object {
        const val MAX_APK_BYTES = 500L * 1024 * 1024
    }
}

class InvalidReleaseException(cause: Throwable? = null) : Exception(cause)

object ReleaseParser {
    const val REPOSITORY_URL = "https://github.com/JUANJOPROGRAM/AirPodsControllerAndroid"
    const val RELEASES_URL = "$REPOSITORY_URL/releases"

    private val SHA256 = Regex("sha256:([0-9a-fA-F]{64})")

    /**
     * Devuelve null si la versión debe ignorarse (borrador, preliminar o etiqueta no numérica)
     * y lanza [InvalidReleaseException] si la respuesta no es la esperada.
     */
    fun parse(json: String): ReleaseInfo? {
        try {
            val root = JSONObject(json)
            val tag = root.getString("tag_name")
            if (root.optBoolean("draft") || root.optBoolean("prerelease")) return null
            val version = Version.parse(tag) ?: return null

            var apk: ApkAsset? = null
            val assets = root.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    if (!asset.optString("name").endsWith(".apk", ignoreCase = true)) continue
                    apk = ApkAsset(
                        url = asset.getString("browser_download_url"),
                        sizeBytes = asset.optLong("size", 0L),
                        sha256 = SHA256.matchEntire(asset.text("digest"))
                            ?.groupValues?.get(1)?.lowercase(),
                    )
                    break
                }
            }

            // El enlace que se abre en el navegador nunca sale del repositorio propio.
            val pageUrl = root.text("html_url").takeIf { it.startsWith("$RELEASES_URL/") }
                ?: RELEASES_URL
            return ReleaseInfo(version, plainNotes(root.text("body")), apk, pageUrl)
        } catch (e: JSONException) {
            throw InvalidReleaseException(e)
        }
    }

    private fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name)

    /** Quita las marcas de Markdown más comunes; las notas se muestran como texto. */
    private fun plainNotes(body: String): String = body
        .replace("\r\n", "\n")
        .replace(Regex("(?m)^#{1,6}[ \t]+"), "")
        .replace("**", "")
        .replace("`", "")
        .trim()
}
