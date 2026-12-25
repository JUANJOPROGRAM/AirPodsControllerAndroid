package com.juanjoprogram.airpodscontroller.scene

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sin

enum class SceneMesh { CASE_BODY, CASE_LID, BUD, SHADOW }

class DrawItem(val mesh: SceneMesh, val model: FloatArray, val alpha: Float = 1f)

/** Todo lo que el render necesita para un fotograma. */
class SceneFrame(
    val viewProjection: FloatArray,
    val camera: FloatArray,
    val fade: Float,
    val items: List<DrawItem>,
)

/**
 * Lógica de la animación, separada del render. Se usa desde un solo hilo.
 *
 * Unidades en milímetros; el origen del estuche es su centro.
 */
class SceneAnimator(
    private val intro: Boolean = true,
    private val reducedMotion: Boolean = false,
) {
    private class Bud(val mirror: Float) {
        /** 0 = guardado, 1 = flotando fuera. */
        val travel = Spring(0f, response = 1.45f, damping = 0.95f)
        val slotX = Spring(SLOT_SINGLE, response = 0.7f, damping = 0.9f)
        val retreat = Spring(0f, response = 0.5f, damping = 1f)
        var wantsOut = false
        var spin = 0f
        var spinVelocity = 0f
        var floatTime = 0f
    }

    private val buds = listOf(Bud(1f), Bud(-1f))
    private val appear = Spring(if (intro) 0f else 1f, response = 0.5f, damping = 0.82f)
    private val lid = Spring(0f, response = 0.85f, damping = 0.82f)
    private val caseX = Spring(0f, response = 0.85f, damping = 0.95f)
    private val caseScale = Spring(CASE_SCALE_ALONE, response = 0.85f, damping = 0.95f)
    private var time = 0f
    private var placed = false
    private var wantsOpen = false

    private var dragYaw = 0f
    private var dragVelocity = 0f
    private var dragging = false
    private var idle = 0f

    init {
        appear.target = 1f
        if (reducedMotion) settle()
    }

    /** UNKNOWN y una tapa null conservan lo último conocido. */
    fun setPlacement(placement: PodPlacement) {
        listOf(placement.left, placement.right).forEachIndexed { index, slot ->
            if (slot != PodSlot.UNKNOWN) buds[index].wantsOut = slot == PodSlot.OUT
        }
        placement.open?.let { wantsOpen = it }
        // Sin entrada, lo primero que se sabe se muestra ya colocado.
        val snapNow = reducedMotion || (!intro && !placed)
        placed = true
        if (snapNow) settle()
    }

    fun startDrag() {
        dragging = true
        dragVelocity = 0f
    }

    /** [radians] es el giro que corresponde al desplazamiento del dedo. */
    fun drag(radians: Float) {
        dragYaw += radians
        idle = 0f
    }

    fun endDrag(radiansPerSecond: Float) {
        dragging = false
        idle = 0f
        dragVelocity = if (reducedMotion) 0f else radiansPerSecond.coerceIn(-12f, 12f)
    }

    fun update(seconds: Float) {
        // Tras una pausa larga no se salta: se avanza como mucho un paso corto.
        val dt = seconds.coerceIn(0f, MAX_FRAME)
        if (reducedMotion) {
            settle()
            return
        }
        time += dt
        appear.step(dt)
        // Se cierra solo cuando los dos están ya guardados.
        if (!wantsOpen) {
            if (buds.all { it.travel.value <= 0.001f }) lid.target = 0f
        } else if (!intro || time >= LID_DELAY) {
            lid.target = 1f
        }
        lid.step(dt)
        updateTargets()
        val moving = buds.map { it.travel.value > 0.02f && it.travel.value < 0.98f }
        buds.forEachIndexed { index, bud -> updateBud(bud, moving[1 - index], dt) }
        caseX.step(dt)
        caseScale.step(dt)
        updateDrag(dt)
    }

    private fun updateTargets() {
        val canLeave = wantsOpen && lid.value > 0.9f && (!intro || time >= EXIT_DELAY)
        val (left, right) = buds
        buds.forEach { bud ->
            if (!bud.wantsOut || !wantsOpen) {
                // Si el otro va por el aire más cerca de su hueco, se le deja entrar primero.
                val other = if (bud === left) right else left
                val yields = other.travel.value in 0.2f..0.9f && other.travel.value < bud.travel.value
                if (!yields) bud.travel.target = 0f
            } else if (canLeave) {
                // Si salen los dos, el derecho espera un instante.
                val waits = bud === right && left.wantsOut && left.travel.value < 0.45f && bud.travel.value == 0f
                if (!waits) bud.travel.target = 1f
            }
        }
        // El estuche no se mueve hasta que el que vuelve está ya sobre su hueco.
        val out = buds.count { it.travel.target == 1f || it.travel.value > 0.4f }
        buds.forEach { bud ->
            if (bud.travel.target == 1f) {
                bud.slotX.target = when {
                    out < 2 -> SLOT_SINGLE
                    bud === left -> SLOT_LEFT
                    else -> SLOT_RIGHT
                }
                // Mientras está guardado el hueco no se ve: se coloca sin animar.
                if (bud.travel.value == 0f) bud.slotX.snap()
            }
        }
        caseX.target = CASE_X[out]
        caseScale.target = if (out == 0) CASE_SCALE_ALONE else CASE_SCALE_SHARED
    }

    private fun updateBud(bud: Bud, otherMoving: Boolean, dt: Float) {
        bud.travel.step(dt)
        bud.slotX.step(dt)
        val u = bud.travel.value
        // El que ya flota se aparta hacia atrás mientras el otro pasa.
        bud.retreat.target = if (otherMoving && u > 0.98f) RETREAT else 0f
        bud.retreat.step(dt)
        if (bud.travel.target == 1f) {
            val speed = if (u > 0.8f) SPIN_SPEED else 0f
            bud.spinVelocity += (speed - bud.spinVelocity) * (1f - exp(-2.5f * dt))
            bud.spin = wrap(bud.spin + bud.spinVelocity * dt)
        } else {
            // De vuelta: se alinea por el camino corto antes de entrar.
            val omega = (2.0 * PI).toFloat() / SPIN_HOME_RESPONSE
            bud.spinVelocity += (-omega * omega * bud.spin - 2f * omega * bud.spinVelocity) * dt
            bud.spin += bud.spinVelocity * dt
        }
        if (u <= 0f) {
            bud.spin = 0f
            bud.spinVelocity = 0f
            bud.floatTime = 0f
        } else if (u > 0.8f) {
            bud.floatTime += dt
        }
    }

    private fun updateDrag(dt: Float) {
        if (dragging) return
        idle += dt
        dragYaw += dragVelocity * dt
        dragVelocity *= exp(-2.4f * dt)
        if (idle > RETURN_DELAY && abs(dragVelocity) < 0.4f) {
            val home = round(dragYaw / TURN) * TURN
            val omega = (2.0 * PI).toFloat() / 1.4f
            dragVelocity += (omega * omega * (home - dragYaw) - 2f * omega * dragVelocity) * dt
        }
    }

    /** Estado final sin animación. */
    private fun settle() {
        appear.snap(1f)
        lid.snap(if (wantsOpen) 1f else 0f)
        buds.forEach { it.travel.snap(if (it.wantsOut && wantsOpen) 1f else 0f) }
        val out = buds.count { it.travel.value == 1f }
        buds.forEachIndexed { index, bud ->
            bud.slotX.snap(if (out < 2) SLOT_SINGLE else if (index == 0) SLOT_LEFT else SLOT_RIGHT)
            bud.retreat.snap(0f)
            bud.spin = 0f
            bud.spinVelocity = 0f
            bud.floatTime = 0f
        }
        caseX.snap(CASE_X[out])
        caseScale.snap(if (out == 0) CASE_SCALE_ALONE else CASE_SCALE_SHARED)
    }

    fun frame(aspect: Float): SceneFrame {
        val safeAspect = aspect.coerceIn(0.5f, 4f)
        val halfHeight = max(HALF_HEIGHT, HALF_WIDTH / safeAspect)
        val fov = 2f * atan(halfHeight / CAMERA_DISTANCE)
        val viewProjection = Mat4.multiply(
            Mat4.perspective(fov, safeAspect, CAMERA_DISTANCE - 150f, CAMERA_DISTANCE + 150f),
            Mat4.translation(0f, 0f, -CAMERA_DISTANCE),
            Mat4.rotationX(CAMERA_PITCH),
        )
        val camera = floatArrayOf(0f, sin(CAMERA_PITCH) * CAMERA_DISTANCE, CAMERA_DISTANCE * kotlin.math.cos(CAMERA_PITCH))
        // De lado, la esquina del estuche se acerca a la cámara: se encoge un poco para no salirse.
        val group = Mat4.multiply(Mat4.rotationY(dragYaw), Mat4.scale(1f - 0.12f * abs(sin(dragYaw))))

        val entering = appear.value
        // Al cerrarse, el rebote del muelle no puede hundir la tapa en el cuerpo.
        val opening = lid.value.coerceAtLeast(0f)
        val scale = caseScale.value * (0.82f + 0.18f * entering)
        val caseY = CASE_DROP * opening - 11f * (1f - entering)
        val caseYaw = if (reducedMotion) 0f else CASE_SWAY * sin(time * TURN / 7f) * entering
        // Sin el giro del dedo: este se aplica una sola vez, a todo el conjunto, al dibujar.
        val caseModel = Mat4.multiply(
            Mat4.translation(caseX.value, caseY, 0f),
            Mat4.rotationY(caseYaw),
            Mat4.scale(scale),
        )
        val lidModel = Mat4.multiply(
            caseModel,
            Mat4.translation(0f, HINGE_Y, HINGE_Z),
            Mat4.rotationX(-LID_ANGLE * opening),
            Mat4.translation(0f, -HINGE_Y, -HINGE_Z),
        )

        val items = mutableListOf(
            DrawItem(SceneMesh.CASE_BODY, Mat4.multiply(group, caseModel)),
            DrawItem(SceneMesh.CASE_LID, Mat4.multiply(group, lidModel)),
        )
        val shadows = mutableListOf(shadow(group, caseX.value, 0f, 36f * scale, 17f * scale, 0.6f * entering.coerceIn(0f, 1f)))
        buds.forEach { bud ->
            val pose = pose(bud, caseModel, scale, caseYaw)
            items += DrawItem(SceneMesh.BUD, Mat4.multiply(group, pose.model))
            if (pose.away > 0.01f) shadows += shadow(group, pose.x, pose.z, 13f, 10f, 0.4f * pose.away)
        }
        val fade = if (intro && !reducedMotion) (time / FADE_TIME).coerceIn(0f, 1f) else 1f
        return SceneFrame(viewProjection, camera, fade, items + shadows)
    }

    private class Pose(val model: FloatArray, val x: Float, val z: Float, val away: Float)

    private fun pose(bud: Bud, caseModel: FloatArray, scale: Float, caseYaw: Float): Pose {
        val u = bud.travel.value.coerceIn(0f, 1f)
        // 1) sube recto desde su hueco, 2) pasa por delante, 3) va a su sitio.
        val rise = RISE * smooth(0f, 0.42f, u)
        val away = smooth(0.42f, 0.96f, u)
        val descent = smooth(0.66f, 1f, u)
        val arc = ARC_DEPTH * smooth(0.32f, 0.55f, u) * (1f - smooth(0.82f, 1f, u))
        val dock = Mat4.transformPoint(
            caseModel,
            bud.mirror * (-DOCK_X + PIVOT_X),
            DOCK_Y + PIVOT_Y + rise,
            DOCK_Z,
        )
        val phase = bud.floatTime * TURN / 4.5f + if (bud.mirror > 0f) 0f else 1.7f
        val bob = if (reducedMotion) 0f else 1.3f * sin(phase) * away
        val x = mix(dock[0], bud.slotX.value, away)
        val y = mix(dock[1], FLOAT_Y + bob, descent)
        val z = mix(dock[2], bud.retreat.value, away) + arc
        val yaw = caseYaw * (1f - away) + bud.mirror * bud.spin * smooth(0.38f, 0.72f, u)
        val tilt = if (reducedMotion) 0f else 0.05f * sin(phase * 0.8f) * away
        val size = mix(scale, BUD_SCALE, away)
        val model = Mat4.multiply(
            Mat4.translation(x, y, z),
            Mat4.rotationY(yaw),
            Mat4.rotationZ(tilt),
            Mat4.scale(size * bud.mirror, size, size),
            Mat4.translation(-PIVOT_X, -PIVOT_Y, 0f),
        )
        return Pose(model, x, z, away)
    }

    private fun shadow(group: FloatArray, x: Float, z: Float, width: Float, depth: Float, alpha: Float) = DrawItem(
        SceneMesh.SHADOW,
        Mat4.multiply(group, Mat4.translation(x, FLOOR_Y, z), Mat4.scale(width, 1f, depth)),
        alpha,
    )

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun smooth(from: Float, to: Float, value: Float): Float {
        val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun wrap(angle: Float): Float = angle - round(angle / TURN) * TURN

    companion object {
        private const val TURN = (2.0 * PI).toFloat()
        private const val MAX_FRAME = 1f / 20f
        private const val LID_DELAY = 0.85f
        private const val EXIT_DELAY = 1.55f
        private const val FADE_TIME = 0.28f
        private const val RETURN_DELAY = 2.2f
        private const val SPIN_SPEED = TURN / 9f
        private const val SPIN_HOME_RESPONSE = 0.38f
        private const val RETREAT = -12f

        // Geometría compartida con tools/model3d/sdf.js
        const val DOCK_X = 16.1f
        const val DOCK_Y = 12.1f
        const val DOCK_Z = 0.4f
        const val HINGE_Y = 9.8f
        const val HINGE_Z = -10f
        const val PIVOT_X = 1.5f
        const val PIVOT_Y = -8.5f

        private const val LID_ANGLE = 1.95f
        private const val RISE = 26f
        private const val ARC_DEPTH = 27f
        private const val CASE_SWAY = 0.12f
        private const val CASE_DROP = -7f
        private const val CASE_SCALE_ALONE = 1.13f
        private const val CASE_SCALE_SHARED = 0.93f
        private val CASE_X = floatArrayOf(0f, 17f, 29f)
        private const val SLOT_SINGLE = -32f
        private const val SLOT_LEFT = -44f
        private const val SLOT_RIGHT = -16f
        private const val FLOAT_Y = -2f
        private const val BUD_SCALE = 1.15f
        private const val FLOOR_Y = -35f

        private const val CAMERA_DISTANCE = 320f
        private const val CAMERA_PITCH = 0.27f
        private const val HALF_HEIGHT = 37f
        private const val HALF_WIDTH = 62f
    }
}
