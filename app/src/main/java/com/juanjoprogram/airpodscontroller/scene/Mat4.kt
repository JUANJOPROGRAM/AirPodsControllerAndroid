package com.juanjoprogram.airpodscontroller.scene

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Matrices 4x4 por columnas (como OpenGL), sin depender de Android para poder probarlas. */
object Mat4 {
    fun identity() = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }

    fun translation(x: Float, y: Float, z: Float) = identity().also { it[12] = x; it[13] = y; it[14] = z }

    fun scale(x: Float, y: Float = x, z: Float = x) = identity().also { it[0] = x; it[5] = y; it[10] = z }

    fun rotationX(a: Float) = identity().also {
        it[5] = cos(a); it[6] = sin(a); it[9] = -sin(a); it[10] = cos(a)
    }

    fun rotationY(a: Float) = identity().also {
        it[0] = cos(a); it[2] = -sin(a); it[8] = sin(a); it[10] = cos(a)
    }

    fun rotationZ(a: Float) = identity().also {
        it[0] = cos(a); it[1] = sin(a); it[4] = -sin(a); it[5] = cos(a)
    }

    fun perspective(fovY: Float, aspect: Float, near: Float, far: Float) = FloatArray(16).also {
        val f = 1f / tan(fovY / 2f)
        it[0] = f / aspect
        it[5] = f
        it[10] = (far + near) / (near - far)
        it[11] = -1f
        it[14] = 2f * far * near / (near - far)
    }

    /** Producto aplicado de derecha a izquierda: multiply(a, b, c) transforma con c, luego b, luego a. */
    fun multiply(vararg matrices: FloatArray): FloatArray = matrices.reduce { a, b ->
        FloatArray(16) { i ->
            val row = i % 4
            val column = i - row
            a[row] * b[column] + a[row + 4] * b[column + 1] + a[row + 8] * b[column + 2] + a[row + 12] * b[column + 3]
        }
    }

    fun transformPoint(m: FloatArray, x: Float, y: Float, z: Float) = floatArrayOf(
        m[0] * x + m[4] * y + m[8] * z + m[12],
        m[1] * x + m[5] * y + m[9] * z + m[13],
        m[2] * x + m[6] * y + m[10] * z + m[14],
    )
}
