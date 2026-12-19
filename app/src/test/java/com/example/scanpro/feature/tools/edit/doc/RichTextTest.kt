package com.example.scanpro.feature.tools.edit.doc

import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocRun
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.edited
import com.example.scanpro.imaging.doc.withBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** R3, range mapping: what is typed in the field lands on the right runs and paragraphs of the block. */
class RichTextTest {
    private val bold = DocEditTestKit.body.copy(bold = true)
    private fun para(vararg runs: Pair<String, RunStyle>, baseline: Float = 100f) =
        DocEditTestKit.paragraph("", com.example.scanpro.imaging.doc.DocRect(0f, 0f, 100f, 14f), baseline).copy(runs = runs.map { DocRun(it.first, it.second) })

    @Test fun anUnchangedTextReturnsTheSameParagraphs() {
        val paragraphs = listOf(para("one" to DocEditTestKit.body), para("two" to bold))
        assertSame(paragraphs, RichText.edit(paragraphs, "one\ntwo"))
    }

    @Test fun lettersTypedInsideARunTakeItsStyle() {
        val paragraphs = listOf(para("Hello " to DocEditTestKit.body, "world" to bold))
        val after = RichText.edit(paragraphs, "Hello big world")
        assertEquals("Hello big world", after.single().text)
        assertEquals(listOf("Hello big " to false, "world" to true), after.single().runs.map { it.text to it.style.bold })
        // At the end of the bold run, new letters are bold too.
        val end = RichText.edit(paragraphs, "Hello worlds")
        assertEquals(listOf("Hello " to false, "worlds" to true), end.single().runs.map { it.text to it.style.bold })
    }

    @Test fun deletingAcrossRunsKeepsTheRest() {
        val paragraphs = listOf(para("Hello " to DocEditTestKit.body, "world" to bold))
        val after = RichText.edit(paragraphs, "Held")
        assertEquals(listOf("Hel" to false, "d" to true), after.single().runs.map { it.text to it.style.bold })
    }

    @Test fun enterSplitsAParagraphAndTheSecondKeepsTheFirstsSettingsWithoutABaseline() {
        val paragraphs = listOf(para("alpha beta" to DocEditTestKit.body), para("gamma" to DocEditTestKit.body, baseline = 120f))
        val after = RichText.edit(paragraphs, "alpha\n beta\ngamma")
        assertEquals(listOf("alpha", " beta", "gamma"), after.map { it.text })
        assertEquals(100f, after[0].baseline, 0f)
        assertTrue(after[1].baseline.isNaN())
        // The untouched paragraph is still the very object that was extracted, so the save keeps it where it was.
        assertSame(paragraphs[1], after[2])
    }

    @Test fun enterAtTheEndOfAParagraphAddsAnEmptyOneAndKeepsTheNext() {
        val paragraphs = listOf(para("alpha" to DocEditTestKit.body), para("gamma" to DocEditTestKit.body, baseline = 120f))
        val after = RichText.edit(paragraphs, "alpha\n\ngamma")
        assertEquals(listOf("alpha", "", "gamma"), after.map { it.text })
        assertSame(paragraphs[0], after[0])
        assertSame(paragraphs[1], after[2])
        assertTrue(after[1].baseline.isNaN())
    }

    @Test fun backspaceAtTheStartOfAParagraphJoinsItToTheOneBefore() {
        val paragraphs = listOf(para("alpha" to DocEditTestKit.body), para("gamma" to bold, baseline = 120f))
        val after = RichText.edit(paragraphs, "alphagamma")
        assertEquals(1, after.size)
        assertEquals(listOf("alpha" to false, "gamma" to true), after.single().runs.map { it.text to it.style.bold })
        assertEquals(100f, after.single().baseline, 0f)
    }

    @Test fun anEmptiedBlockHasOneEmptyParagraph() {
        val after = RichText.edit(listOf(para("gone" to DocEditTestKit.body)), "")
        assertEquals(listOf(""), after.map { it.text })
    }

    @Test fun wordBoundariesStartNewUndoSteps() {
        assertTrue(RichText.boundary(" "))
        assertTrue(RichText.boundary("a\n"))
        assertEquals(false, RichText.boundary("a"))
    }

    @Test fun theSnapshotCodecRoundTripsEditedBlocksAndNewOnes() {
        val original = DocEditTestKit.model()
        val block = original.pages[0].textBlocks[0]
        val edited = block.edited(RichText.edit(block.paragraphs, "Hello\nthere"))
        val fresh = TextBlock(9, com.example.scanpro.imaging.doc.DocRect(72f, 300f, 400f, 314f), 0, 9, listOf(para("New" to bold)), dirty = true)
        val m1 = original.withBlock(0, edited)
        val m2 = m1.let { DocModel(it.pages.map { p -> if (p.index == 0) p.copy(blocks = p.blocks + fresh) else p }) }
        val snap = DocSnapshot(listOf(original, m1, m2), 2, original)
        val back = DocSnapshot.decode(snap.encode(), original)!!
        assertEquals(snap.models, back.models)
        assertEquals(2, back.index)
        assertEquals(false, snap.isEmpty)
        assertEquals(true, DocSnapshot(listOf(original), 0, original).isEmpty)
    }
}
