package com.juanjoprogram.airpodscontroller.scene

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshDataTest {
    private val files = SceneMesh.entries.map { File("src/main/assets/models/${it.name.lowercase()}.mesh") }

    @Test
    fun generatedMeshesAreValidAndSmall() {
        files.forEach { file ->
            val mesh = MeshData.parse(file.readBytes())
            val vertexCount = mesh.vertices.size / MeshData.STRIDE
            val indices = ByteBuffer.wrap(mesh.indices).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            assertTrue(file.name, mesh.indexCount % 3 == 0)
            for (i in 0 until mesh.indexCount) {
                assertTrue(file.name, (indices[i].toInt() and 0xFFFF) < vertexCount)
            }
        }
        assertTrue(files.sumOf { it.length() } <= 1_500_000L)
    }

    @Test
    fun truncatedMeshIsRejected() {
        val bytes = files.first().readBytes()
        assertThrows(IllegalArgumentException::class.java) { MeshData.parse(bytes.copyOf(bytes.size / 2)) }
        assertThrows(IllegalArgumentException::class.java) { MeshData.parse(ByteArray(4)) }
    }
}
