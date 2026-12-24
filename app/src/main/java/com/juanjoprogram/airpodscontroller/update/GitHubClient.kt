package com.juanjoprogram.airpodscontroller.update

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

enum class NetworkProblem { OFFLINE, RATE_LIMIT, NO_RELEASES, HTTP, INVALID_RESPONSE, BLOCKED_HOST, STORAGE }

class UpdateException(
    val problem: NetworkProblem,
    val httpCode: Int = 0,
    cause: Throwable? = null,
) : Exception(cause)

/** Consulta y descarga. Todas las funciones bloquean: llamar fuera del hilo principal. */
class GitHubClient {
    fun latestRelease(): String {
        val connection = open(URL(LATEST_URL))
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw httpError(code)
            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                copy(input) { buffer, read ->
                    output.write(buffer, 0, read)
                    if (output.size() > MAX_RESPONSE_BYTES) {
                        throw UpdateException(NetworkProblem.INVALID_RESPONSE)
                    }
                }
            }
            return output.toString(Charsets.UTF_8.name())
        } catch (e: IOException) {
            throw UpdateException(NetworkProblem.OFFLINE, cause = e)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Descarga [url] en [target] siguiendo las redirecciones a mano para comprobar cada destino.
     * [onProgress] recibe los bytes escritos y puede lanzar una excepción para cancelar.
     */
    fun download(url: String, target: File, expectedSize: Long, onProgress: (Long) -> Unit) {
        var current = URL(url)
        repeat(MAX_REDIRECTS + 1) {
            if (!DownloadRules.isAllowed(current)) throw UpdateException(NetworkProblem.BLOCKED_HOST)
            val connection = open(current)
            try {
                val code = connection.responseCode
                if (code in REDIRECT_CODES) {
                    val location = connection.getHeaderField("Location")
                        ?: throw UpdateException(NetworkProblem.INVALID_RESPONSE)
                    current = URL(current, location)
                } else {
                    if (code != HttpURLConnection.HTTP_OK) throw httpError(code)
                    connection.inputStream.use { save(it, target, expectedSize, onProgress) }
                    return
                }
            } catch (e: IOException) {
                throw UpdateException(NetworkProblem.OFFLINE, cause = e)
            } finally {
                connection.disconnect()
            }
        }
        throw UpdateException(NetworkProblem.INVALID_RESPONSE)
    }

    private fun save(input: InputStream, target: File, expectedSize: Long, onProgress: (Long) -> Unit) {
        // Los fallos al escribir son de almacenamiento, no de conexión.
        val output = storage { FileOutputStream(target) }
        output.use {
            var written = 0L
            copy(input) { buffer, read ->
                written += read
                if (written > expectedSize) throw UpdateException(NetworkProblem.INVALID_RESPONSE)
                storage { output.write(buffer, 0, read) }
                onProgress(written)
            }
        }
    }

    private inline fun <T> storage(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw UpdateException(NetworkProblem.STORAGE, cause = e)
    }

    private inline fun copy(input: InputStream, consume: (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return
            consume(buffer, read)
        }
    }

    private fun open(url: URL): HttpURLConnection =
        (url.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
        }

    private fun httpError(code: Int) = UpdateException(
        when (code) {
            403, 429 -> NetworkProblem.RATE_LIMIT
            404 -> NetworkProblem.NO_RELEASES
            else -> NetworkProblem.HTTP
        },
        httpCode = code,
    )

    private companion object {
        const val LATEST_URL =
            "https://api.github.com/repos/JUANJOPROGRAM/AirPodsControllerAndroid/releases/latest"
        const val USER_AGENT = "AirPodsController-Updater"
        const val TIMEOUT_MS = 20_000
        const val MAX_REDIRECTS = 5
        const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
