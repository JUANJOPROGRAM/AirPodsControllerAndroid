package com.juanjoprogram.airpodscontroller.scene

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Malla generada por tools/model3d: cabecera "APM1", vértices de [STRIDE] bytes (posición int16,
 * material, oclusión, normal int8) e índices de 16 bits. Todo en little endian.
 */
class MeshData(
    val vertices: ByteArray,
    val indices: ByteArray,
    val indexCount: Int,
    val positionScale: Float,
) {
    companion object {
        const val STRIDE = 12
        private const val HEADER = 16

        fun parse(bytes: ByteArray): MeshData {
            require(bytes.size >= HEADER && String(bytes, 0, 4, Charsets.US_ASCII) == "APM1") { "Malla no válida" }
            val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val vertexCount = header.getInt(4)
            val indexCount = header.getInt(8)
            val indexStart = HEADER + vertexCount * STRIDE
            require(vertexCount in 1..65535 && indexCount > 0 && indexStart + indexCount * 2 <= bytes.size) {
                "Malla incompleta"
            }
            return MeshData(
                vertices = bytes.copyOfRange(HEADER, indexStart),
                indices = bytes.copyOfRange(indexStart, indexStart + indexCount * 2),
                indexCount = indexCount,
                positionScale = header.getFloat(12),
            )
        }
    }
}
