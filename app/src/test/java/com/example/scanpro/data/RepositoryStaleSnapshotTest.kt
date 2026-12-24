package com.example.scanpro.data

import com.example.scanpro.intelligence.OcrLayout
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.PageFilter
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private val BOX = listOf(OcrWord("alpha", 0.1f, 0.1f, 0.3f, 0.15f), OcrWord("beta", 0.4f, 0.1f, 0.6f, 0.15f))
private val THREE = BOX + OcrWord("gamma", 0.7f, 0.1f, 0.9f, 0.15f)

/** R185, R184 and R186: edits that read a page, wait on text recognition, then save. */
class RepositoryStaleSnapshotTest : RepositoryTestBase() {
    private fun withGate(): CompletableDeferred<Unit> = CompletableDeferred<Unit>().also { ocr.gate = it; ocr.started = CompletableDeferred() }

    private fun crop() = CropQuad(topLeft = NormalizedPoint(0.1f, 0.1f), topRight = NormalizedPoint(0.9f, 0.1f), bottomRight = NormalizedPoint(0.9f, 0.9f), bottomLeft = NormalizedPoint(0.1f, 0.9f))

    // ---- R185

    @Test fun aSlowEditKeepsARenameAndFavouriteMadeWhileItWasReading() = runBlocking {
        val doc = newDocument(2, title = "Before")
        val gate = withGate()
        val edit = async(Dispatchers.IO) { repository.applyFilter(doc.id, doc.page(0).id, PageFilter.BW) }
        ocr.started.await()
        repository.rename(doc.id, "After")
        repository.setFavorite(doc.id, true)
        gate.complete(Unit)
        edit.await()
        val after = load(doc.id)!!
        assertEquals("After", after.title)
        assertTrue(after.isFavorite)
        assertEquals(PageFilter.BW, after.page(0).filter)
    }

    @Test fun aSlowEditKeepsAnEditToAnotherPageMadeMeanwhile() = runBlocking {
        val doc = newDocument(2)
        val gate = withGate()
        val edit = async(Dispatchers.IO) { repository.applyFilter(doc.id, doc.page(0).id, PageFilter.BW) }
        ocr.started.await()
        // Another page, saved straight to the library as a second edit would.
        val other = doc.page(1)
        runBlocking(Dispatchers.IO) {
            db.saveDocument(load(doc.id)!!.let { cur -> cur.copy(pages = cur.pages.map { if (it.id == other.id) it.copy(filter = PageFilter.GRAY, imageRevision = 1) else it }) })
        }
        gate.complete(Unit)
        edit.await()
        val after = load(doc.id)!!
        assertEquals(PageFilter.GRAY, after.page(1).filter)
        assertEquals(PageFilter.BW, after.page(0).filter)
    }

    @Test fun anEditToAPageRedrawnMeanwhileFailsAndLeavesTheNewerImageAndTextAlone() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        val gate = withGate()
        val edit = async(Dispatchers.IO) { runCatching { repository.applyFilter(doc.id, page.id, PageFilter.BW) } }
        ocr.started.await()
        runBlocking(Dispatchers.IO) { db.saveDocument(load(doc.id)!!.let { it.copy(pages = it.pages.map { p -> p.copy(rotationDegrees = 90, imageRevision = 5, ocrText = "newer") }) }) }
        renders.clear()
        gate.complete(Unit)
        assertTrue(edit.await().isFailure)
        val after = load(doc.id)!!.page(0)
        assertEquals(PageFilter.ORIGINAL, after.filter)
        assertEquals(90, after.rotationDegrees)
        assertEquals("newer", after.ocrText)
        // The image was drawn again from the saved page, not left as the failed edit drew it.
        assertEquals(90, renders.last().rotation)
        assertEquals(PageFilter.ORIGINAL, renders.last().filter)
    }

    @Test fun aSlowReReadDoesNotOverwriteAPageEditedMeanwhile() = runBlocking {
        val doc = newDocument(2, title = "Before")
        ocr.text = "stale words"
        val gate = withGate()
        val reread = async(Dispatchers.IO) { repository.reOcrDocument(doc.id) }
        ocr.started.await()
        repository.rename(doc.id, "Renamed")
        // Page 0 is cropped (and read) by a second edit while the re-read still holds the old image.
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(load(doc.id)!!.let { it.copy(pages = it.pages.map { p -> if (p.id == page.id) p.copy(ocrText = "cropped text", imageRevision = 1) else p }) }) }
        gate.complete(Unit)
        val failed = reread.await()
        val after = load(doc.id)!!
        assertEquals("Renamed", after.title)
        assertEquals("cropped text", after.page(0).ocrText)
        assertEquals("stale words", after.page(1).ocrText)
        assertEquals(1, failed)
    }

    @Test fun everyRedrawMovesThePagesRevisionOn() = runBlocking {
        val doc = newDocument(1)
        repository.rotatePage(doc.id, doc.page(0).id)
        repository.applyFilter(doc.id, doc.page(0).id, PageFilter.GRAY)
        assertEquals(2, load(doc.id)!!.page(0).imageRevision)
    }

    // ---- R184

    @Test fun aFailedReadAfterACropLeavesNoOldTextOrWordsOrSearchEntry() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = listOf(page.copy(ocrText = "needle", ocrWords = BOX)))) }
        assertEquals(1, withContext(Dispatchers.IO) { db.search("needle") }.size)
        ocr.failing = true
        repository.applyCrop(doc.id, page.id, crop())
        val after = load(doc.id)!!.page(0)
        assertEquals("", after.ocrText)
        assertTrue(after.ocrWords.isEmpty())
        assertTrue(withContext(Dispatchers.IO) { db.search("needle") }.isEmpty())
    }

    @Test fun aFilterThatFailsToReadKeepsTheTextAndBoxesBecauseNoWordMoved() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = listOf(page.copy(ocrText = "alpha beta", ocrWords = BOX)))) }
        ocr.failing = true
        repository.applyFilter(doc.id, page.id, PageFilter.BW)
        val after = load(doc.id)!!.page(0)
        assertEquals("alpha beta", after.ocrText)
        assertEquals(BOX, after.ocrWords)
    }

    @Test fun aFilterKeepsTheBoxesOfACorrectedPage() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = listOf(page.copy(ocrText = "alpha beta", ocrWords = BOX)))) }
        repository.updatePageOcrText(doc.id, page.id, "Alpha Beta")
        repository.applyFilter(doc.id, page.id, PageFilter.BW)
        assertEquals(listOf("Alpha", "Beta"), load(doc.id)!!.page(0).ocrWords.map { it.text })
    }

    @Test fun croppingACorrectedPageKeepsTheUsersTextButNotTheOldBoxes() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = listOf(page.copy(ocrText = "alpha beta", ocrWords = BOX)))) }
        repository.updatePageOcrText(doc.id, page.id, "alpha bravo")
        assertEquals(2, load(doc.id)!!.page(0).ocrWords.size)
        repository.applyCrop(doc.id, page.id, crop())
        val after = load(doc.id)!!.page(0)
        assertEquals("alpha bravo", after.ocrText)
        assertTrue(after.ocrEdited)
        assertTrue(after.ocrWords.isEmpty())
        assertEquals(0, ocr.calls)
    }

    @Test fun aMarkupThatDoesNotMoveWordsKeepsTheirBoxes() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = listOf(page.copy(ocrText = "alpha beta", ocrWords = BOX)))) }
        repository.addHighlight(doc.id, page.id)
        assertEquals(BOX, load(doc.id)!!.page(0).ocrWords)
    }

    // ---- R186

    @Test fun aWordForWordCorrectionKeepsEachWordsBox() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = listOf(page.copy(ocrText = "alpha beta", ocrWords = BOX)))) }
        repository.updatePageOcrText(doc.id, page.id, "  Alpha   Beta2 ")
        val after = load(doc.id)!!.page(0)
        assertTrue(after.ocrEdited)
        assertEquals(listOf("Alpha", "Beta2"), after.ocrWords.map { it.text })
        assertEquals(BOX.map { it.left }, after.ocrWords.map { it.left })
    }

    @Test fun aCorrectionThatAddsAWordKeepsTheOtherWordsBoxes() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = listOf(page.copy(ocrText = "alpha beta", ocrWords = BOX)))) }
        repository.updatePageOcrText(doc.id, page.id, "alpha new beta")
        val after = load(doc.id)!!.page(0)
        assertEquals("alpha new beta", after.ocrText)
        assertTrue(after.ocrEdited)
        assertEquals(listOf(BOX[0], OcrWord("new", 0.3f, 0.1f, 0.3f, 0.15f), BOX[1]), after.ocrWords)
    }

    @Test fun aRewriteIsUnpositioned() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = listOf(page.copy(ocrText = "alpha beta", ocrWords = BOX)))) }
        repository.updatePageOcrText(doc.id, page.id, "something else entirely")
        val after = load(doc.id)!!.page(0)
        assertEquals("something else entirely", after.ocrText)
        assertTrue(after.ocrWords.isEmpty())
    }

    @Test fun aSplitWordSharesItsOldBox() {
        val words = correctedWords("alpha beta gamma", THREE, "alpha be ta gamma")
        assertEquals(listOf("alpha", "be", "ta", "gamma"), words.map { it.text })
        assertEquals(THREE[0], words[0])
        assertEquals(THREE[2], words[3])
        assertEquals(0.4f, words[1].left, 0f)
        assertEquals(0.5f, words[1].right, 1e-4f)
        assertEquals(words[1].right, words[2].left, 0f)
        assertEquals(0.6f, words[2].right, 0f)
        assertTrue(words.all { it.top == 0.1f && it.bottom == 0.15f })
    }

    @Test fun mergedWordsTakeBothBoxesButNeverReachOverToAnotherLine() {
        val below = OcrWord("delta", 0.1f, 0.3f, 0.3f, 0.35f)
        val old = THREE + below
        assertEquals(
            listOf(OcrWord("alphabeta", 0.1f, 0.1f, 0.6f, 0.15f), THREE[2], below),
            correctedWords("alpha beta gamma delta", old, "alphabeta gamma delta")
        )
        assertEquals(
            listOf(THREE[0], THREE[1], OcrWord("gammadelta", 0.7f, 0.1f, 0.9f, 0.15f)),
            correctedWords("alpha beta gamma delta", old, "alpha beta gammadelta")
        )
    }

    @Test fun removedAndAddedWordsLeaveTheOthersExactlyWhereTheyWere() {
        assertEquals(listOf(THREE[0], THREE[2]), correctedWords("alpha beta gamma", THREE, "alpha gamma"))
        assertEquals(THREE + OcrWord("end", 0.9f, 0.1f, 0.9f, 0.15f), correctedWords("alpha beta gamma", THREE, "alpha beta gamma end"))
        assertEquals(listOf(OcrWord("start", 0.1f, 0.1f, 0.1f, 0.15f)) + THREE, correctedWords("alpha beta gamma", THREE, "start alpha beta gamma"))
        // Changes in two places at once: one word added, one removed, and one more added.
        val both = correctedWords("alpha beta gamma", THREE, "one alpha gamma two three")
        assertEquals(listOf("one", "alpha", "gamma", "two", "three"), both.map { it.text })
        assertEquals(listOf(THREE[0], THREE[2]), both.filter { it.right > it.left })
        listOf("alpha one two beta gamma", "one alpha beta gamma two").forEach { text ->
            assertEquals(text, OcrLayout.lines(correctedWords("alpha beta gamma", THREE, text)).joinToString("\n") { it.text })
        }
    }

    @Test fun twoCorrectionsInARowStayAligned() {
        val first = correctedWords("alpha beta gamma", THREE, "alpha new beta gamma")
        val second = correctedWords("alpha new beta gamma", first, "alpha new beta gam ma")
        assertEquals(listOf("alpha", "new", "beta", "gam", "ma"), second.map { it.text })
        assertEquals(first.take(3), second.take(3))
        assertEquals(listOf(0.7f, 0.9f), listOf(second[3].left, second[4].right))
    }

    @Test fun aRewriteOfMostOfAPageHasNoBoxes() {
        assertTrue(correctedWords("alpha beta gamma", THREE, "alpha is all that is left").isEmpty())
        assertTrue(correctedWords("alpha beta gamma", THREE, "").isEmpty())
    }

    @Test fun aLongPageKeepsItsUnchangedWordsWhenTheMiddleIsTooLongToCompare() {
        val old = List(6_000) { OcrWord("w$it", 0.1f, 0.1f, 0.2f, 0.2f) }
        val text = old.joinToString(" ") { it.text }
        val changed = old.mapIndexed { i, w -> if (i in 2_000 until 3_500) "x$i" else w.text }.toMutableList().apply { add(2_500, "extra") }
        val words = correctedWords(text, old, changed.joinToString(" "))
        assertEquals(changed, words.map { it.text })
        assertEquals(old.take(2_000), words.take(2_000))
        assertEquals(old.takeLast(2_500), words.takeLast(2_500))
    }

    @Test fun onAPageWithABlackOutReplacedWordsAreNotPositionedByGuessing() {
        val words = correctedWords("alpha beta gamma", THREE, "alpha be ta gamma", hidesContent = true)
        assertEquals(listOf("alpha", "be", "ta", "gamma"), words.map { it.text })
        assertEquals(listOf(THREE[0], THREE[2]), words.filter { it.right > it.left })
    }

    @Test fun correctedWordsNeedsOldTextAndBoxesToAgree() {
        assertTrue(correctedWords("a b c", BOX, "a b c").isEmpty()) // three words of text, two boxes
        assertTrue(correctedWords("alpha beta", emptyList(), "alpha beta").isEmpty())
        assertEquals(listOf("x", "y"), correctedWords("alpha beta", BOX, "x y").map { it.text })
    }

    @Test fun anUnpositionedCorrectionIsStoredWithoutBoxesAndCountsAsOldDataToo() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = listOf(page.copy(ocrText = "mine", ocrEdited = true)))) }
        val after = load(doc.id)!!.page(0)
        assertTrue(after.ocrEdited)
        assertFalse(after.ocrWords.isNotEmpty())
    }

    // ---- T96: a hand correction made while a slow step waits on recognition

    @Test fun aCorrectionMadeWhileAFilterIsReadingIsKept() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        ocr.text = "machine text"
        val gate = withGate()
        val edit = async(Dispatchers.IO) { repository.applyFilter(doc.id, page.id, PageFilter.BW) }
        ocr.started.await()
        repository.updatePageOcrText(doc.id, page.id, "my correction")
        gate.complete(Unit)
        edit.await()
        val after = load(doc.id)!!.page(0)
        assertEquals("my correction", after.ocrText)
        assertTrue(after.ocrEdited)
        assertEquals(PageFilter.BW, after.filter)
    }

    @Test fun aCorrectionMadeWhileACropIsReadingKeepsTheTextButNotTheBoxes() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        runBlocking(Dispatchers.IO) { db.saveDocument(doc.copy(pages = listOf(page.copy(ocrText = "alpha beta", ocrWords = BOX)))) }
        ocr.text = "machine text"
        val gate = withGate()
        val edit = async(Dispatchers.IO) { repository.applyCrop(doc.id, page.id, crop()) }
        ocr.started.await()
        repository.updatePageOcrText(doc.id, page.id, "Alpha Beta")
        gate.complete(Unit)
        edit.await()
        val after = load(doc.id)!!.page(0)
        assertEquals("Alpha Beta", after.ocrText)
        assertTrue(after.ocrEdited)
        assertTrue(after.ocrWords.isEmpty())
    }

    @Test fun aCorrectionMadeWhileAReReadIsRunningIsKeptAndThePageCountsAsNotRead() = runBlocking {
        val doc = newDocument(2)
        ocr.text = "machine text"
        val gate = withGate()
        val reread = async(Dispatchers.IO) { repository.reOcrDocument(doc.id) }
        ocr.started.await()
        repository.updatePageOcrText(doc.id, doc.page(0).id, "my correction")
        gate.complete(Unit)
        val failed = reread.await()
        val after = load(doc.id)!!
        assertEquals("my correction", after.page(0).ocrText)
        assertTrue(after.page(0).ocrEdited)
        assertEquals("machine text", after.page(1).ocrText)
        assertEquals(1, failed)
    }

    @Test fun aRedactionStillReplacesACorrectionMadeWhileItWasReading() = runBlocking {
        val doc = newDocument(1)
        val page = doc.page(0)
        ocr.text = "after redaction"
        val gate = withGate()
        val edit = async(Dispatchers.IO) { repository.addRedaction(doc.id, page.id) }
        ocr.started.await()
        repository.updatePageOcrText(doc.id, page.id, "secret words")
        gate.complete(Unit)
        edit.await()
        val after = load(doc.id)!!.page(0)
        assertEquals("after redaction", after.ocrText)
        assertFalse(after.ocrEdited)
    }
}
