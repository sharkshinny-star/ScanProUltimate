package com.example.scanpro.newlook

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The new look's rules that need no screen: colours that stay readable, where the drawer settles, how the fan leans. */
class NewLookRulesTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test fun whiteWordsReadOnEveryStrongColour() {
        PaperTones.all.forEach { assertTrue("white on ${it.strong}", contrast(Color.White, it.strong) >= 4.5f) }
    }

    @Test fun cardWordsReadOnEverySoftColour() {
        val inkOnLight = Color(0xFF141917)
        val inkOnDark = Color(0xFFEDF1EE)
        PaperTones.all.forEach {
            assertTrue("dark words on ${it.softLight}", contrast(inkOnLight, it.softLight) >= 7f)
            assertTrue("light words on ${it.softDark}", contrast(inkOnDark, it.softDark) >= 7f)
        }
    }

    @Test fun aPaperKeepsItsColour() {
        assertEquals(PaperTones.forKey("doc-17"), PaperTones.forKey("doc-17"))
        assertEquals(NewLookPaper("a", "One", "", null).tone, NewLookPaper("a", "Renamed", "later", "x").tone)
        assertTrue("several colours are in use", (1..60).map { PaperTones.forKey("doc-$it") }.distinct().size >= 4)
    }

    @Test fun theDrawerGoesToTheNearerRestUnlessFlicked() {
        assertTrue(PullDrawerState.settlesOpen(progress = 0.6f, velocityDp = 0f))
        assertFalse(PullDrawerState.settlesOpen(progress = 0.4f, velocityDp = 0f))
        assertTrue("a flick up opens from the bottom", PullDrawerState.settlesOpen(progress = 0.1f, velocityDp = -900f))
        assertFalse("a flick down closes from the top", PullDrawerState.settlesOpen(progress = 0.9f, velocityDp = 900f))
        assertFalse("a slow drift is not a flick", PullDrawerState.settlesOpen(progress = 0.3f, velocityDp = -100f))
    }

    @Test fun theNewestPaperIsInTheMiddleOfTheFan() {
        assertEquals(listOf(3, 1, 0, 2, 4), fanOrder(listOf(0, 1, 2, 3, 4)))
        assertEquals(listOf(1, 0), fanOrder(listOf(0, 1)))
        assertEquals(emptyList<Int>(), fanOrder(emptyList<Int>()))
        (1..9).forEach { n -> assertEquals("$n papers", 0, fanOrder((0 until n).toList())[n / 2]) }
    }

    @Test fun papersInLockedFoldersNeverReachTheDrawer() {
        fun doc(id: String, folder: String) = com.example.scanpro.data.DocumentSummary(id = id, title = "Paper $id", createdAt = 0, updatedAt = 0, pdfPath = "", pageCount = 2, coverPath = null, sizeBytes = 0, folderName = folder)
        val shown = newLookPapers(listOf(doc("a", ""), doc("b", "Private"), doc("c", "Home")), lockedFolders = setOf("Private")) { "2 pages" }
        assertEquals(listOf("a", "c"), shown.map { it.id })
        assertEquals("Home", shown.last().folder)
        assertEquals("2 pages", shown.first().meta)
    }

    @Test fun thePaperInFrontStandsStraightAndItsNeighboursLeanAway() {
        val front = FanPose.at(0f)
        assertEquals(0f, front.degrees, 0f); assertEquals(0f, front.dropDp, 0f); assertEquals(1f, front.scale, 0f)
        val right = FanPose.at(1f)
        val left = FanPose.at(-1f)
        assertTrue(right.degrees > 0f && left.degrees < 0f)
        assertEquals(right.dropDp, left.dropDp, 0f)
        assertTrue(right.scale < 1f)
        assertEquals("far papers stop leaning further", FanPose.at(3f), FanPose.at(9f))
        assertTrue(FanPose.at(9f).scale >= 0.79f)
    }
}
