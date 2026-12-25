package com.juanjoprogram.airpodscontroller.ui

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapProjectionTest {
    @Test
    fun proyeccionDeIdaYVuelta() {
        assertEquals(0.5, lonToWorld(0.0), 1e-9)
        assertEquals(0.5, latToWorld(0.0), 1e-9)
        assertEquals(48.8584, worldToLat(latToWorld(48.8584)), 1e-9)
        assertEquals(2.2945, worldToLon(lonToWorld(2.2945)), 1e-9)
    }

    @Test
    fun teselaConocida() {
        // La Torre Eiffel está en la tesela 16/33185/22545.
        val tiles = visibleTiles(MapCamera.at(48.8584, 2.2945), 2, 2, 1f)
        assertTrue(TileId(16, 33185, 22545) in tiles.map { it.id })
    }

    @Test
    fun lasTeselasCubrenLaVista() {
        val tiles = visibleTiles(MapCamera.at(48.8584, 2.2945, 15.4), 1000, 800, 2.75f)
        assertTrue(tiles.all { it.id.z == 15 })
        assertTrue(tiles.minOf { it.left } <= 0 && tiles.maxOf { it.left + it.size } >= 1000)
        assertTrue(tiles.minOf { it.top } <= 0 && tiles.maxOf { it.top + it.size } >= 800)
    }

    @Test
    fun elMundoSeRepiteEnHorizontalYNoEnVertical() {
        val tiles = visibleTiles(MapCamera(0.0, 0.0, 3.0), 600, 600, 1f)
        assertTrue(tiles.all { it.id.x in 0..7 && it.id.y in 0..7 })
        assertTrue(tiles.any { it.id.x == 7 } && tiles.any { it.id.x == 0 })
    }

    @Test
    fun elZoomDejaQuietoElPuntoPulsadoYTieneLimites() {
        val camera = MapCamera.at(48.8584, 2.2945, 10.0)
        val zoomed = camera.zoomed(2.0, 100f, 50f, 1f)
        assertEquals(11.0, zoomed.zoom, 1e-9)
        assertEquals(camera.x + 100 / camera.worldPixels(1f), zoomed.x + 100 / zoomed.worldPixels(1f), 1e-12)
        assertEquals(MAX_ZOOM, camera.zoomed(1e9, 0f, 0f, 1f).zoom, 0.0)
        assertEquals(MIN_ZOOM, camera.zoomed(1e-9, 0f, 0f, 1f).zoom, 0.0)
    }

    @Test
    fun metrosPorPixel() {
        assertEquals(156_543.03, metersPerPixel(0.0, 0.0, 1f), 0.1)
    }

    @Test
    fun textoDeDistancia() {
        assertEquals("120 m", distanceText(123.0, Locale.US))
        assertEquals("2.3 km", distanceText(2_300.0, Locale.US))
    }

    @Test
    fun losPitidosEmpiezanSuavesYNoPasanDelMaximo() {
        assertTrue(ringLevel(0.0) < 0.01)
        assertTrue(ringLevel(5.0) < ringLevel(10.0))
        assertEquals(ringLevel(10.0), ringLevel(30.0), 1e-9)
        assertTrue((0 until 44_100 * 12).all { kotlin.math.abs(ringSample(it)) <= 0.3501 })
    }
}
