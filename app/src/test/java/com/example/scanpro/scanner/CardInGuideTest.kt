package com.example.scanpro.scanner

import com.example.scanpro.R
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.scanner.ui.cardHintRes
import com.example.scanpro.scanner.ui.isIdPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The parts of finding a card in its guide that need no picture (F1007, F1008, F1012). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CardInGuideTest {
    private fun p(x: Float, y: Float) = NormalizedPoint(x, y)

    @Test fun cornersInAnyOrderGoRoundFromTheTopLeft() {
        val a = p(0.1f, 0.2f); val b = p(0.9f, 0.25f); val c = p(0.88f, 0.8f); val d = p(0.12f, 0.78f)
        for (order in listOf(listOf(a, b, c, d), listOf(c, a, d, b), listOf(d, c, b, a), listOf(b, d, a, c))) {
            assertEquals(CropQuad(a, b, c, d), CardInGuide.clockwise(order))
        }
    }

    @Test fun holdStillIsSaidOnlyOfACardInTheBorders() {
        assertEquals(R.string.scan_id_hold_still, cardHintRes(inGuide = true))
        assertEquals(R.string.scan_id_fit_inside, cardHintRes(inGuide = false))
    }

    @Test fun aComposedCardPageIsToldFromASidePhoto() {
        assertTrue(isIdPage(android.net.Uri.parse("file:///s/id_1234.jpg")))
        assertFalse(isIdPage(android.net.Uri.parse("file:///s/raw_1234.jpg")))
        assertFalse(isIdPage(android.net.Uri.parse("file:///id_folder/page.jpg")))
    }
}
