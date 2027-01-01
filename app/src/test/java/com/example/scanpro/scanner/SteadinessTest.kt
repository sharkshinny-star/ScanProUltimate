package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SteadinessTest {
    private fun page(dx: Float = 0f) = CropQuad(
        NormalizedPoint(0.2f + dx, 0.1f), NormalizedPoint(0.8f + dx, 0.1f), NormalizedPoint(0.8f + dx, 0.9f), NormalizedPoint(0.2f + dx, 0.9f)
    )

    /** Feeds still frames [frameMs] apart and returns the time at which the page first counts as steady. */
    private fun timeToSteady(frameMs: Long): Long {
        val steadiness = Steadiness()
        var now = 1_000L
        while (!steadiness.onFrame(page(), now = now)) now += frameMs
        return now - 1_000L
    }

    @Test
    fun `a fast phone holds as long as the hold time, not seven quick frames`() {
        // 30 frames a second: seven frames used to pass in 200 ms.
        val waited = timeToSteady(33)
        assertTrue("fired after $waited ms", waited >= Steadiness.HOLD_MS)
        assertTrue("fired after $waited ms", waited < Steadiness.HOLD_MS + 33)
    }

    @Test
    fun `a slow phone no longer waits seven slow frames`() {
        // 150 ms a frame: seven frames used to take 900 ms. Now the fourth still frame is enough.
        assertEquals(450L, timeToSteady(150))
    }

    @Test
    fun `one long gap between two frames is not a steady page`() {
        val steadiness = Steadiness()
        assertFalse(steadiness.onFrame(page(), now = 0))
        assertFalse(steadiness.onFrame(page(), now = 2_000))
    }

    @Test
    fun `movement starts the hold again`() {
        val steadiness = Steadiness()
        var now = 0L
        repeat(3) { steadiness.onFrame(page(), now = now); now += 100 }
        assertFalse(steadiness.onFrame(page(dx = 0.05f), now = now))
        assertEquals(0f, steadiness.progress(now))
        now += 100
        assertFalse(steadiness.onFrame(page(), now = now))
        assertFalse(steadiness.onFrame(page(), now = now + 340))
    }

    @Test
    fun `progress fills with the hold and stops at one`() {
        val steadiness = Steadiness()
        assertEquals(0f, steadiness.progress(0))
        var now = 0L
        var last = 0f
        repeat(12) {
            steadiness.onFrame(page(), now = now)
            val progress = steadiness.progress(now)
            assertTrue(progress >= last)
            last = progress
            now += 50
        }
        assertEquals(1f, last)
        steadiness.reset()
        assertEquals(0f, steadiness.progress(now))
    }

    /** Feeds [frames] outlines 33 ms apart (null: a lost frame) to a page that was steady for a second; the steady frames. */
    private fun afterASecond(frames: List<CropQuad?>, slack: Float = 1f): List<Boolean> {
        val steadiness = Steadiness()
        repeat(30) { steadiness.onFrame(page(), it * 33L, slack) }
        return frames.mapIndexed { i, quad -> steadiness.onFrame(quad, (30 + i) * 33L, slack) }
    }

    @Test
    fun `a lost frame or a stray outline does not start the hold again`() {
        // F1041: it used to, and the new hold outlasted the countdown's patience, so the 3-2-1 began again.
        assertEquals(listOf(false, true, true), afterASecond(listOf(null, page(), page())))
        assertEquals(listOf(false, true), afterASecond(listOf(page(dx = 0.3f), page())))
        assertTrue("bridged before the countdown gives up", Steadiness.BRIDGE_MS < AutoCountdown.GRACE_MS)
    }

    @Test
    fun `a page lost for longer starts the hold again`() {
        val steady = afterASecond(List(8) { null } + List(20) { page() })
        val back = steady.drop(8).indexOfFirst { it }
        assertTrue("steady $back frames after it came back", back * 33L >= Steadiness.HOLD_MS)
    }

    @Test
    fun `a hand that sways does not end the hold, one that carries the phone away does`() {
        // 4 mm to and fro in 1.4 seconds over a page seen from 30 cm.
        assertTrue(afterASecond(List(90) { i -> page(dx = 0.013f * sin(i * 33f / 1400f * 2f * PI.toFloat())) }).all { it })
        assertFalse(afterASecond(List(30) { i -> page(dx = i * 0.008f) }).last())
    }

    @Test
    fun `a slow phone that loses no frame becomes steady`() {
        assertEquals(900L, timeToSteady(300))
    }
}
