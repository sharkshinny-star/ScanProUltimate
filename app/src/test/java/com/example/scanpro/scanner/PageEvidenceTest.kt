package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Point
import java.util.Random

/**
 * The owner's camera outlined a panelled door, said "Page found, hold still" and would have taken it. Drawn pictures on
 * plain bytes (no native library): what is measured in them, the verdict, and what the verdict lets the camera do. The
 * real and drawn pictures the thresholds were set on are in the bench (`livegate`).
 */
class PageEvidenceTest {
    private class Picture(val width: Int = 600, val height: Int = 800, surround: Int, surroundChroma: Int) {
        val gray = ByteArray(width * height) { surround.toByte() }
        val chroma = ByteArray(width / 4 * (height / 4)) { surroundChroma.toByte() }
        fun fill(x: Int, y: Int, w: Int, h: Int, level: Int) {
            for (j in y until y + h) for (i in x until x + w) gray[j * width + i] = level.toByte()
        }
        fun colour(x: Int, y: Int, w: Int, h: Int, value: Int) {
            for (j in y / 4 until (y + h) / 4) for (i in x / 4 until (x + w) / 4) chroma[j * (width / 4) + i] = value.toByte()
        }
        fun grain(amount: Int) { val r = Random(7); for (i in gray.indices) gray[i] = ((gray[i].toInt() and 255) + r.nextInt(2 * amount + 1) - amount).coerceIn(0, 255).toByte() }
        fun verdict(x: Int = X, y: Int = Y, w: Int = W, h: Int = H): PageVerdict {
            val corners = listOf(Point(x.toDouble(), y.toDouble()), Point(x + w - 1.0, y.toDouble()), Point(x + w - 1.0, y + h - 1.0), Point(x.toDouble(), y + h - 1.0))
            return PageEvidence.verdict(PageEvidence.measure(corners, gray, width, height, chroma, width / 4, height / 4)!!)
        }
    }

    /** A sheet of [level] on a desk of [desk], with rows of letter-like strokes when [written]. */
    private fun sheet(level: Int, chroma: Int, desk: Int = 90, written: Boolean, ink: Int = 40): Picture {
        val p = Picture(surround = desk, surroundChroma = 60)
        p.fill(X, Y, W, H, level); p.colour(X, Y, W, H, chroma)
        if (written) {
            val r = Random(3)
            for (row in Y + 40 until Y + H - 50 step 18) {
                var x = X + 35
                while (x < X + W - 45) {
                    if (r.nextInt(6) > 0) { p.fill(x, row, 2, 10, ink); p.fill(x, row + r.nextInt(3) * 4, 6, 2, ink) }
                    x += 9
                }
            }
        }
        p.grain(2)
        return p
    }

    /** A door leaf: raised panels in two columns, each with a dark and a light side to its moulding. */
    private fun door(level: Int, chroma: Int, wall: Int, height: Int = H, top: Int = Y): Picture {
        val p = Picture(surround = wall, surroundChroma = 20)
        p.fill(X, top, W, height, level); p.colour(X, top, W, height, chroma)
        for (row in 0..1) for (column in 0..1) {
            val x = X + 45 + column * (W - 60) / 2; val y = top + 50 + row * (height - 60) / 2
            val w = W / 2 - 70; val h = height / 2 - 80
            p.fill(x, y, w, h, level - 45); p.fill(x + 16, y + 16, w - 16, h - 16, level + 25); p.fill(x + 16, y + 16, w - 32, h - 32, level)
        }
        p.grain(2)
        return p
    }

    @Test fun aPrintedPageIsAPage() = assertEquals(PageVerdict.PAGE, sheet(215, 4, written = true).verdict())
    @Test fun aPrintedPageInWarmLightIsAPage() = assertEquals(PageVerdict.PAGE, sheet(190, 25, written = true).verdict())
    @Test fun aPrintedPageOnADeskAsLightAsItIsAPage() = assertEquals(PageVerdict.PAGE, sheet(205, 4, desk = 205, written = true).verdict())
    @Test fun aPrintedPageInTheShadeIsAPage() = assertEquals(PageVerdict.PAGE, sheet(105, 6, desk = 50, written = true, ink = 25).verdict())
    /** F1023: the owner's own page in a dim room read "Not sure it is a page": grey paper, a little print, lighter all round. */
    @Test fun aDimPageWithPrintIsAPage() = assertEquals(PageVerdict.PAGE, sheet(125, 18, desk = 60, written = true, ink = 50).verdict())
    @Test fun aDimSheetWithNothingOnItStaysDoubted() = assertEquals(PageVerdict.UNSURE, sheet(125, 18, desk = 60, written = false).verdict())
    @Test fun greyStoneWithLightAndDarkSpecksIsNotTakenForADimPage() {
        val p = sheet(110, 8, desk = 60, written = true, ink = 60)
        val r = Random(5)
        repeat(9000) { p.fill(X + r.nextInt(W - 4), Y + r.nextInt(H - 4), 3, 3, if (r.nextBoolean()) 165 else 60) }
        assertFalse(p.verdict() == PageVerdict.PAGE)
    }

    @Test fun aBlankWhiteSheetOnADarkDeskIsAPage() = assertEquals(PageVerdict.PAGE, sheet(215, 4, written = false).verdict())

    @Test fun aPinkPanelledDoorIsNotAPage() = assertEquals(PageVerdict.NOT_A_PAGE, door(130, 87, wall = 90).verdict())
    @Test fun aGreyPanelledDoorIsNotAPage() = assertEquals(PageVerdict.NOT_A_PAGE, door(120, 10, wall = 150).verdict())
    @Test fun aWhitePanelledDoorIsNeverTakenByItself() = assertFalse(door(200, 8, wall = 120).verdict() == PageVerdict.PAGE)
    @Test fun aDoorCutByTheEdgeOfThePictureIsNotAPage() =
        assertEquals(PageVerdict.NOT_A_PAGE, door(130, 25, wall = 90, height = 500, top = 0).verdict(y = 0, h = 500))

    // Still outlined, for the shutter: only Auto waits.
    @Test fun aPlainCoverIsUnsure() {
        assertEquals("a red cover", PageVerdict.UNSURE, sheet(80, 110, desk = 170, written = false).verdict())
        assertEquals("a black cover", PageVerdict.UNSURE, sheet(35, 5, desk = 170, written = false).verdict())
    }

    @Test fun printOnColouredPaperIsStillOutlined() =
        assertTrue(sheet(170, 90, written = true).verdict() != PageVerdict.NOT_A_PAGE)

    private fun detection(verdict: PageVerdict) = DocumentDetection(
        CropQuad(NormalizedPoint(.1f, .1f), NormalizedPoint(.9f, .1f), NormalizedPoint(.9f, .9f), NormalizedPoint(.1f, .9f)),
        0.9f, 500.0, 160.0, 900, 1200, Guidance.READY, pageVerdict = verdict
    )

    @Test fun autoNeedsAPageAndOnlyAKnownNonPageLosesItsOutline() {
        assertEquals(listOf(PageVerdict.NOT_MEASURED, PageVerdict.PAGE), PageVerdict.entries.filter { detection(it).isReady })
        assertEquals(listOf(PageVerdict.NOT_A_PAGE), PageVerdict.entries.filterNot { detection(it).showsLiveOutline() })
    }

    @Test fun theCropOfAPhotoDoesNotAskForTheVerdict() {
        PageVerdict.entries.forEach {
            assertTrue(detection(it).isUsableOutline()); assertTrue(detection(it).isConvincingPage)
            assertEquals(CropConfidence.decide(detection(PageVerdict.NOT_MEASURED), 0f), CropConfidence.decide(detection(it), 0f))
        }
    }

    private companion object { const val X = 120; const val Y = 120; const val W = 360; const val H = 520 }
}
