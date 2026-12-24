package com.juanjoprogram.airpodscontroller.scene

import android.content.res.AssetManager
import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Dibuja un [SceneFrame]. Todas las llamadas deben hacerse en el hilo con el contexto GL. */
internal class SceneRenderer(private val assets: AssetManager) {
    private class GpuMesh(val vertices: Int, val indices: Int, val count: Int, val scale: Float)

    private var program = 0
    private var viewProjection = 0
    private var model = 0
    private var scale = 0
    private var camera = 0
    private var alpha = 0
    private val meshes = mutableMapOf<SceneMesh, GpuMesh>()

    /** Crea los recursos; se vuelve a llamar si se pierde el contexto. */
    fun create() {
        program = GLES20.glCreateProgram()
        val vertex = compile(GLES20.GL_VERTEX_SHADER, "models/scene.vert")
        val fragment = compile(GLES20.GL_FRAGMENT_SHADER, "models/scene.frag")
        GLES20.glAttachShader(program, vertex)
        GLES20.glAttachShader(program, fragment)
        ATTRIBUTES.forEachIndexed { index, name -> GLES20.glBindAttribLocation(program, index, name) }
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { GLES20.glGetProgramInfoLog(program) }
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)

        viewProjection = GLES20.glGetUniformLocation(program, "uViewProjection")
        model = GLES20.glGetUniformLocation(program, "uModel")
        scale = GLES20.glGetUniformLocation(program, "uScale")
        camera = GLES20.glGetUniformLocation(program, "uCamera")
        alpha = GLES20.glGetUniformLocation(program, "uAlpha")

        meshes.clear()
        SceneMesh.entries.forEach { id ->
            val data = assets.open("models/${id.name.lowercase()}.mesh").use { MeshData.parse(it.readBytes()) }
            meshes[id] = upload(data)
        }
    }

    fun draw(frame: SceneFrame, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glDepthMask(true)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        // Alfa premultiplicada: es lo que espera TextureView con fondo transparente.
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(viewProjection, 1, false, frame.viewProjection, 0)
        GLES20.glUniform3fv(camera, 1, frame.camera, 0)
        ATTRIBUTES.indices.forEach { GLES20.glEnableVertexAttribArray(it) }
        frame.items.forEach { item ->
            val mesh = meshes.getValue(item.mesh)
            GLES20.glDepthMask(item.mesh != SceneMesh.SHADOW)
            GLES20.glUniformMatrix4fv(model, 1, false, item.model, 0)
            GLES20.glUniform1f(scale, mesh.scale)
            GLES20.glUniform1f(alpha, item.alpha * frame.fade)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, mesh.vertices)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, mesh.indices)
            GLES20.glVertexAttribPointer(0, 3, GLES20.GL_SHORT, false, MeshData.STRIDE, 0)
            GLES20.glVertexAttribPointer(1, 2, GLES20.GL_UNSIGNED_BYTE, false, MeshData.STRIDE, 6)
            GLES20.glVertexAttribPointer(2, 3, GLES20.GL_BYTE, true, MeshData.STRIDE, 8)
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, mesh.count, GLES20.GL_UNSIGNED_SHORT, 0)
        }
    }

    private fun upload(data: MeshData): GpuMesh {
        val buffers = IntArray(2)
        GLES20.glGenBuffers(2, buffers, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffers[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.vertices.size, direct(data.vertices), GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, data.indices.size, direct(data.indices), GLES20.GL_STATIC_DRAW)
        return GpuMesh(buffers[0], buffers[1], data.indexCount, data.positionScale)
    }

    private fun direct(bytes: ByteArray) =
        ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { position(0) }

    private fun compile(type: Int, path: String): Int {
        val source = assets.open(path).bufferedReader().use { it.readText() }
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { "$path: ${GLES20.glGetShaderInfoLog(shader)}" }
        return shader
    }

    private companion object {
        val ATTRIBUTES = listOf("aPosition", "aMatAo", "aNormal")
    }
}
