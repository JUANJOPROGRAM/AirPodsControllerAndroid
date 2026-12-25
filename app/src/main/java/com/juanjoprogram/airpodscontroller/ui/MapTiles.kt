package com.juanjoprogram.airpodscontroller.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Teselas de OpenStreetMap según su política: identificadas, pocas a la vez y con caché.
 * Las copias en disco delatan la zona consultada, así que van en la caché (no se copian).
 */
internal object MapTiles {
    private const val MEMORY_BYTES = 24 * 1024 * 1024
    private const val DISK_BYTES = 20L * 1024 * 1024
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60_000
    private const val MAX_TILE_BYTES = 1024 * 1024

    private val memory = object : LruCache<TileId, ImageBitmap>(MEMORY_BYTES) {
        override fun sizeOf(key: TileId, value: ImageBitmap) = value.width * value.height * 4
    }
    private val downloads = Semaphore(2)
    private var saved = 0

    private fun folder(context: Context) = File(context.cacheDir, "mapa")

    fun cached(id: TileId): ImageBitmap? = memory.get(id)

    fun clear(context: Context) {
        memory.evictAll()
        folder(context).deleteRecursively()
    }

    /** Del disco o de la red; null si no se puede (sin red no es un error). */
    suspend fun load(context: Context, id: TileId): ImageBitmap? = withContext(Dispatchers.IO) {
        memory.get(id)?.let { return@withContext it }
        val file = File(folder(context), "${id.z}_${id.x}_${id.y}.png")
        val fresh = file.isFile && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS
        val bytes = if (fresh) {
            readOrNull(file)
        } else {
            downloads.withPermit { download(context, id) }?.also { save(context, file, it) }
                // Caducada pero mejor que nada si no hay red.
                ?: readOrNull(file)
        } ?: return@withContext null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        if (bitmap == null) file.delete() else memory.put(id, bitmap)
        bitmap
    }

    private fun readOrNull(file: File): ByteArray? = try {
        if (file.isFile) file.readBytes() else null
    } catch (_: IOException) {
        null
    }

    private suspend fun download(context: Context, id: TileId): ByteArray? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL("https://tile.openstreetmap.org/${id.z}/${id.x}/${id.y}.png")
            val open = url.openConnection() as HttpURLConnection
            connection = open
            open.connectTimeout = 8_000
            open.readTimeout = 8_000
            open.setRequestProperty("User-Agent", userAgent(context))
            if (open.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
            open.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    if (output.size() > MAX_TILE_BYTES) return@withContext null
                }
                output.toByteArray()
            }
        } catch (_: IOException) {
            // No se registra: la dirección de la tesela indica la zona.
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun userAgent(context: Context): String {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        return "ControlAirPods/$version (Android)"
    }

    @Synchronized
    private fun save(context: Context, file: File, bytes: ByteArray) {
        try {
            val folder = folder(context)
            folder.mkdirs()
            file.writeBytes(bytes)
            // Revisar el tamaño de vez en cuando basta.
            if (saved++ % 25 == 0) trim(folder)
        } catch (_: IOException) {
            file.delete()
        }
    }

    private fun trim(folder: File) {
        val files = folder.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        files.forEach {
            total += it.length()
            if (total > DISK_BYTES) it.delete()
        }
    }
}
