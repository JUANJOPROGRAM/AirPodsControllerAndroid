package com.juanjoprogram.airpodscontroller.scene

import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneAnimatorTest {
    private val inCase = PodPlacement(PodSlot.IN_CASE, PodSlot.IN_CASE)
    private val leftOut = PodPlacement(PodSlot.OUT, PodSlot.IN_CASE)
    private val rightOut = PodPlacement(PodSlot.IN_CASE, PodSlot.OUT)
    private val bothOut = PodPlacement(PodSlot.OUT, PodSlot.OUT)
    private val closed = PodPlacement(PodSlot.IN_CASE, PodSlot.IN_CASE, open = false)

    private fun SceneAnimator.run(seconds: Float) = repeat((seconds * 60).toInt()) { update(1f / 60f) }

    private fun SceneFrame.buds() = items.filter { it.mesh == SceneMesh.BUD }
    private fun DrawItem.x() = model[12]
    private fun SceneFrame.case() = items.first { it.mesh == SceneMesh.CASE_BODY }
    private fun SceneFrame.lid() = items.first { it.mesh == SceneMesh.CASE_LID }

    /** Coseno del giro de la tapa respecto al cuerpo: 1 = cerrada. */
    private fun SceneFrame.lidCos(): Float {
        val body = case().model
        val lid = lid().model
        val dot = body[4] * lid[4] + body[5] * lid[5] + body[6] * lid[6]
        return dot / (body[4] * body[4] + body[5] * body[5] + body[6] * body[6])
    }

    @Test
    fun introShowsClosedCaseThenOpens() {
        val animator = SceneAnimator()
        animator.setPlacement(bothOut)
        assertEquals(0f, animator.frame(1.7f).fade, 0f)
        animator.run(0.7f)
        assertEquals(1f, animator.frame(1.7f).lidCos(), 0.001f)
        animator.run(1.6f)
        assertTrue(animator.frame(1.7f).lidCos() < 0f)
    }

    @Test
    fun staysClosedUntilConnectedThenOpensWithBudsInside() {
        val animator = SceneAnimator()
        animator.setPlacement(PodPlacement(open = null))
        animator.run(5f)
        assertEquals(1f, animator.frame(1.7f).lidCos(), 0.001f)
        animator.setPlacement(PodPlacement())
        animator.run(3f)
        val frame = animator.frame(1.7f)
        assertTrue(frame.lidCos() < 0f)
        frame.buds().forEach { assertTrue(abs(it.x() - frame.case().x()) < 25f) }
    }

    @Test
    fun disconnectingStoresBudsBeforeClosing() {
        val animator = SceneAnimator()
        animator.setPlacement(bothOut)
        animator.run(6f)
        animator.setPlacement(closed)
        repeat(360) {
            animator.update(1f / 60f)
            val frame = animator.frame(1.7f)
            // Nunca se cierra con un audífono fuera.
            if (frame.lidCos() > 0f) frame.buds().forEach { assertTrue(abs(it.x() - frame.case().x()) < 25f) }
        }
        assertEquals(1f, animator.frame(1.7f).lidCos(), 0.001f)
    }

    @Test
    fun withoutIntroStartsClosedWhenDisconnectedAndOpensAnimated() {
        val animator = SceneAnimator(intro = false)
        animator.setPlacement(closed)
        assertEquals(1f, animator.frame(1.7f).lidCos(), 0.001f)
        animator.setPlacement(inCase)
        assertEquals(1f, animator.frame(1.7f).lidCos(), 0.001f)
        animator.run(2f)
        assertTrue(animator.frame(1.7f).lidCos() < 0f)
    }

    @Test
    fun budsWaitForTheLid() {
        val animator = SceneAnimator()
        animator.setPlacement(bothOut)
        animator.run(1.4f)
        val frame = animator.frame(1.7f)
        frame.buds().forEach { assertTrue(abs(it.x() - frame.case().x()) < 20f) }
    }

    @Test
    fun bothOutEndLeftOfTheCaseInOrder() {
        val animator = SceneAnimator()
        animator.setPlacement(bothOut)
        animator.run(6f)
        val frame = animator.frame(1.7f)
        val (left, right) = frame.buds()
        assertTrue(left.x() < right.x())
        assertTrue(right.x() < 0f)
        assertTrue(frame.case().x() > 20f)
    }

    @Test
    fun oneOutGoesLeftAndTheOtherStays() {
        val animator = SceneAnimator()
        animator.setPlacement(rightOut)
        animator.run(6f)
        val frame = animator.frame(1.7f)
        val (left, right) = frame.buds()
        assertTrue(right.x() < -20f)
        assertTrue(left.x() > 0f)
    }

    @Test
    fun unknownKeepsTheLastPosition() {
        val animator = SceneAnimator()
        animator.setPlacement(leftOut)
        animator.run(5f)
        animator.setPlacement(PodPlacement())
        animator.run(3f)
        assertTrue(animator.frame(1.7f).buds().first().x() < -20f)
    }

    @Test
    fun noJumpsEvenWhenInterrupted() {
        val animator = SceneAnimator()
        val script = listOf(bothOut to 2.2f, leftOut to 0.4f, bothOut to 4f, inCase to 0.5f, rightOut to 3f, closed to 1f, bothOut to 2f, closed to 4f)
        var previous: SceneFrame? = null
        script.forEach { (placement, seconds) ->
            animator.setPlacement(placement)
            repeat((seconds * 60).toInt()) {
                animator.update(1f / 60f)
                val frame = animator.frame(1.7f)
                previous?.items?.take(4)?.zip(frame.items.take(4))?.forEach { (a, b) ->
                    for (i in 0 until 16) {
                        val limit = if (i >= 12) 6f else 0.35f
                        assertTrue("salto en ${a.mesh}[$i]", abs(a.model[i] - b.model[i]) < limit)
                    }
                }
                previous = frame
            }
        }
    }

    @Test
    fun returningBudEndsDockedAndAligned() {
        val animator = SceneAnimator()
        animator.setPlacement(leftOut)
        animator.run(7f)
        animator.setPlacement(inCase)
        animator.run(5f)
        val docked = SceneAnimator().apply { setPlacement(inCase) }.apply { run(12f) }
        // El balanceo depende del tiempo: se compara respecto al estuche.
        fun SceneFrame.offset() = buds().first().x() - case().x()
        assertEquals(docked.frame(1.7f).offset(), animator.frame(1.7f).offset(), 3f)
    }

    @Test
    fun reducedMotionShowsFinalPoseAtOnceAndStaysStill() {
        val animator = SceneAnimator(reducedMotion = true)
        animator.setPlacement(bothOut)
        val first = animator.frame(1.7f)
        animator.run(3f)
        val later = animator.frame(1.7f)
        assertEquals(1f, first.fade, 0f)
        assertTrue(first.buds().all { it.x() < 0f })
        first.items.zip(later.items).forEach { (a, b) -> assertTrue(a.model.contentEquals(b.model)) }
    }

    @Test
    fun withoutIntroStartsOpenAndPlaced() {
        val animator = SceneAnimator(intro = false)
        animator.setPlacement(leftOut)
        val frame = animator.frame(1.7f)
        assertTrue(frame.lidCos() < 0f)
        assertTrue(frame.buds().first().x() < -20f)
    }

    @Test
    fun dragTurnsWithInertiaAndComesBack() {
        val animator = SceneAnimator(intro = false)
        fun angle() = animator.frame(1.7f).items.last { it.mesh == SceneMesh.SHADOW }.model[2]
        animator.startDrag()
        animator.drag(0.5f)
        animator.endDrag(3f)
        val released = angle()
        animator.run(0.2f)
        assertTrue(abs(angle()) > abs(released))
        animator.run(12f)
        assertEquals(0f, angle(), 0.5f)
    }

    /** Posición y orientación de [bud] vistas desde el estuche. */
    private fun SceneFrame.relativeToCase(bud: DrawItem): FloatArray {
        val m = case().model
        val size = m[4] * m[4] + m[5] * m[5] + m[6] * m[6]
        return FloatArray(16) { i ->
            if (i % 4 == 3) return@FloatArray 0f
            val column = i / 4 * 4
            val axis = i % 4 * 4
            (0..2).sumOf { k ->
                val value = bud.model[column + k] - if (column == 12) m[12 + k] else 0f
                (m[axis + k] * value / size).toDouble()
            }.toFloat()
        }
    }

    @Test
    fun turningMovesCaseAndBudsAsOnePiece() {
        for (placement in listOf(inCase, leftOut, bothOut)) {
            val still = SceneAnimator().apply { setPlacement(placement) }.apply { run(6f) }.frame(1.7f)
            for (angle in listOf(0.4f, 1.2f, 2.5f, -1.8f, 3.14f)) {
                val turned = SceneAnimator().apply { setPlacement(placement) }
                    .apply { startDrag(); drag(angle); run(6f) }.frame(1.7f)
                still.buds().zip(turned.buds()).forEach { (a, b) ->
                    val expected = still.relativeToCase(a)
                    val actual = turned.relativeToCase(b)
                    expected.indices.forEach { assertEquals("$placement a $angle rad", expected[it], actual[it], 0.02f) }
                }
            }
        }
    }

    /** Deja en build/scene/ las poses que usan la vista previa web y la revisión de colisiones. */
    @Test
    fun dumpFramesForPreview() {
        val named = linkedMapOf<String, SceneFrame>()
        fun shot(name: String, placement: PodPlacement, seconds: Float) {
            val animator = SceneAnimator()
            animator.setPlacement(placement)
            animator.run(seconds)
            named[name] = animator.frame(1.72f)
        }
        shot("cerrado", inCase, 0.75f)
        shot("abriendo", inCase, 1.1f)
        shot("abierto", inCase, 2.8f)
        shot("saliendo", bothOut, 2.05f)
        shot("cruzando", rightOut, 2.3f)
        shot("uno_fuera", leftOut, 5.5f)
        shot("dos_fuera", bothOut, 6.3f)
        shot("dos_girando", bothOut, 8.6f)

        val animator = SceneAnimator()
        val path = mutableListOf<SceneFrame>()
        val script = listOf(
            inCase to 2f, bothOut to 4f, inCase to 3f, leftOut to 3f, bothOut to 3f,
            rightOut to 3f, inCase to 2f, rightOut to 3f, bothOut to 0.5f, inCase to 3f,
            // Se desconecta con los dos fuera, con uno a medio salir y al revés.
            bothOut to 4f, closed to 4f, bothOut to 1.6f, closed to 1f, leftOut to 4f, closed to 0.8f, bothOut to 4f, closed to 4f,
        )
        script.forEach { (placement, seconds) ->
            animator.setPlacement(placement)
            repeat((seconds * 30).toInt()) {
                animator.update(1f / 30f)
                path += animator.frame(1.72f)
            }
        }
        // Una vuelta completa con el dedo, con los audífonos guardados y con uno fuera.
        listOf(inCase, leftOut).forEach { placement ->
            val turning = SceneAnimator(intro = false).apply { setPlacement(placement) }
            turning.startDrag()
            repeat(48) {
                turning.drag((2.0 * Math.PI / 48).toFloat())
                turning.update(1f / 30f)
                path += turning.frame(1.72f)
            }
        }
        named["girado"] = SceneAnimator(intro = false).apply { setPlacement(inCase); startDrag(); drag(0.9f) }.frame(1.72f)
        named["girado_atras"] = SceneAnimator(intro = false).apply { setPlacement(inCase); startDrag(); drag(2.6f) }.frame(1.72f)
        val dir = File("build/scene").apply { mkdirs() }
        File(dir, "frames.json").writeText(named.entries.joinToString(",", "{", "}") { "\"${it.key}\":${json(it.value)}" })
        File(dir, "path.json").writeText(path.joinToString(",", "[", "]") { json(it) })
        assertEquals(10, named.size)
    }

    private fun json(frame: SceneFrame): String {
        fun array(values: FloatArray) = values.joinToString(",", "[", "]")
        val items = frame.items.joinToString(",", "[", "]") {
            "{\"mesh\":\"${it.mesh.name.lowercase()}\",\"alpha\":${it.alpha},\"model\":${array(it.model)}}"
        }
        return "{\"viewProjection\":${array(frame.viewProjection)},\"camera\":${array(frame.camera)}," +
            "\"fade\":${frame.fade},\"items\":$items}"
    }
}
