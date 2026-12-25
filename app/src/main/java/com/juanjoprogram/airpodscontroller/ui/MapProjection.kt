package com.juanjoprogram.airpodscontroller.ui

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

// Cuentas de Mercator web. El mundo va de 0 a 1 en cada eje. Kotlin puro.

internal const val TILE_SIZE = 256
internal const val MIN_ZOOM = 3.0
internal const val MAX_ZOOM = 19.0
private const val MAX_LAT = 85.05112878

internal fun lonToWorld(lon: Double): Double = (lon + 180.0) / 360.0

internal fun latToWorld(lat: Double): Double {
    val radians = Math.toRadians(lat.coerceIn(-MAX_LAT, MAX_LAT))
    return (1.0 - ln(tan(radians) + 1.0 / cos(radians)) / PI) / 2.0
}

internal fun worldToLon(x: Double): Double = x * 360.0 - 180.0

internal fun worldToLat(y: Double): Double = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * y))))

/** Lo que se ve: centro (0..1) y zoom continuo. */
internal data class MapCamera(val x: Double, val y: Double, val zoom: Double) {
    /** Píxeles que ocupa el mundo entero; [scale] es la densidad de la pantalla. */
    fun worldPixels(scale: Float): Double = TILE_SIZE * scale * 2.0.pow(zoom)

    fun panned(dxPx: Float, dyPx: Float, scale: Float): MapCamera {
        val world = worldPixels(scale)
        return copy(x = (x - dxPx / world).mod(1.0), y = (y - dyPx / world).coerceIn(0.0, 1.0))
    }

    /** Cambia el zoom dejando quieto el punto que está a ([fromCenterX], [fromCenterY]) del centro. */
    fun zoomed(factor: Double, fromCenterX: Float, fromCenterY: Float, scale: Float): MapCamera {
        val next = (zoom + ln(factor) / ln(2.0)).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val before = worldPixels(scale)
        val after = copy(zoom = next).worldPixels(scale)
        return MapCamera(
            x = (x + fromCenterX / before - fromCenterX / after).mod(1.0),
            y = (y + fromCenterY / before - fromCenterY / after).coerceIn(0.0, 1.0),
            zoom = next,
        )
    }

    companion object {
        fun at(lat: Double, lon: Double, zoom: Double = 16.0) =
            MapCamera(lonToWorld(lon).mod(1.0), latToWorld(lat), zoom)
    }
}

internal data class TileId(val z: Int, val x: Int, val y: Int)

/** Tesela y dónde se dibuja, en píxeles desde la esquina superior izquierda. */
internal data class PlacedTile(val id: TileId, val left: Double, val top: Double, val size: Double)

internal fun visibleTiles(camera: MapCamera, width: Int, height: Int, scale: Float): List<PlacedTile> {
    if (width <= 0 || height <= 0) return emptyList()
    val z = camera.zoom.roundToInt().coerceIn(MIN_ZOOM.toInt(), MAX_ZOOM.toInt())
    val count = 1 shl z
    val world = camera.worldPixels(scale)
    val size = world / count
    val originX = camera.x * world - width / 2.0
    val originY = camera.y * world - height / 2.0
    val firstX = floor(originX / size).toInt()
    val lastX = floor((originX + width) / size).toInt()
    val firstY = floor(originY / size).toInt().coerceAtLeast(0)
    val lastY = floor((originY + height) / size).toInt().coerceAtMost(count - 1)
    return buildList {
        for (y in firstY..lastY) {
            for (x in firstX..lastX) {
                // El mundo se repite en horizontal.
                add(PlacedTile(TileId(z, x.mod(count), y), x * size - originX, y * size - originY, size))
            }
        }
    }
}

/** Metros que mide un píxel de pantalla a esa latitud. */
internal fun metersPerPixel(lat: Double, zoom: Double, scale: Float): Double =
    40_075_016.686 * cos(Math.toRadians(lat)) / (TILE_SIZE * scale * 2.0.pow(zoom))
