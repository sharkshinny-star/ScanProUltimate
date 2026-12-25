package com.example.scanpro.data

import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Undo history that survives the app being closed (owner's go-ahead 2026-12-11; design in docs/design/UNDO_PERSISTENCE_DESIGN.md). */
@RunWith(RobolectricTestRunner::class)
class UndoStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private lateinit var folder: File
    private var doc: ScanDocument? = null
    private var locked: Boolean? = false

    private fun page(id: String, filter: PageFilter, text: String = "", annotations: List<PageAnnotation> = emptyList()): ScanPage {
        val source = File(folder, "source-$id.jpg").also { if (!it.exists()) it.writeText("x") }
        return ScanPage(id, "d1", 0, source.path, File(folder, "rendered-$id.jpg").path, ocrText = text, filter = filter, annotations = annotations)
    }

    private fun newStore(): UndoStore {
        folder = temp.newFolder()
        doc = ScanDocument("d1", "t", 0, 0, File(folder, "d1.pdf").path, listOf(page("p1", PageFilter.BW)), 0)
        return storeOver()
    }

    private fun storeOver() = UndoStore(documentOf = { doc }, isLocked = { locked }, runner = { it() })

    private fun undoFile() = File(folder, "undo.json")

    @Test fun roundTripKeepsEveryStepAndTheRedoTrail() {
        val store = newStore()
        val history = EditHistory(persistence = store)
        history.record("d1", listOf(page("p1", PageFilter.ORIGINAL, "first")))
        history.record("d1", listOf(page("p1", PageFilter.GRAY, "second")))
        doc = doc!!.copy(pages = listOf(page("p1", PageFilter.BW, "third")))
        history.undo("d1", doc!!.pages)
        // The document after the undo is the GRAY page; the history is saved against it.
        doc = doc!!.copy(pages = listOf(page("p1", PageFilter.GRAY, "second")))
        history.persist("d1")
        assertTrue(undoFile().isFile)

        // A restart: a new history over the same files.
        val restarted = EditHistory(persistence = storeOver())
        restarted.ensureLoaded("d1", doc!!.pages)
        assertEquals(UndoState(undoSteps = 1, redoSteps = 1), restarted.state.value["d1"])
        val back = restarted.undo("d1", doc!!.pages)!!
        assertEquals(PageFilter.ORIGINAL, back.single().filter)
        assertEquals("first", back.single().ocrText)
        val forward = restarted.redo("d1", back)!!
        assertEquals("second", forward.single().ocrText)
    }

    @Test fun aDocumentChangedOutsideTheHistoryDiscardsTheFile() {
        val store = newStore()
        val history = EditHistory(persistence = store)
        history.record("d1", listOf(page("p1", PageFilter.ORIGINAL)))
        assertTrue(undoFile().isFile)
        // The pages differ from what the file was saved against (a restored backup, an older build).
        val other = listOf(page("p1", PageFilter.WHITEBOARD))
        val restarted = EditHistory(persistence = storeOver())
        restarted.ensureLoaded("d1", other)
        assertNull(restarted.state.value["d1"])
        assertFalse("the stale file is removed", undoFile().exists())
    }

    @Test fun renamingDoesNotDiscardTheHistory() {
        val store = newStore()
        EditHistory(persistence = store).record("d1", listOf(page("p1", PageFilter.ORIGINAL)))
        doc = doc!!.copy(title = "renamed", tags = listOf("x"), folderName = "")
        val restarted = EditHistory(persistence = storeOver())
        restarted.ensureLoaded("d1", doc!!.pages)
        assertEquals(1, restarted.state.value["d1"]!!.undoSteps)
    }

    @Test fun badJsonUnknownVersionAndTruncatedFilesAreDiscardedWithoutCrashing() {
        val store = newStore()
        for (content in listOf("not json", "{\"v\":99,\"undo\":[]}", "{\"v\":1,\"current\":\"x\",\"pool\":[{\"id\":", "")) {
            undoFile().writeText(content)
            val history = EditHistory(persistence = storeOver())
            history.ensureLoaded("d1", doc!!.pages)
            assertNull(history.state.value["d1"])
            assertFalse(undoFile().exists())
        }
        store.hashCode()
    }

    @Test fun aStepThatNeedsAMissingPhotoIsDroppedWithTheOlderOnes() {
        val store = newStore()
        val history = EditHistory(persistence = store)
        val old = listOf(page("p1", PageFilter.ORIGINAL))
        history.record("d1", old)
        val newer = listOf(page("p1", PageFilter.GRAY))
        history.record("d1", newer)
        // The photo is gone: nothing can be drawn again from it, so no step survives.
        File(old.single().sourcePath).delete()
        val restarted = EditHistory(persistence = storeOver())
        restarted.ensureLoaded("d1", doc!!.pages)
        assertNull(restarted.state.value["d1"])
    }

    @Test fun aMissingSignatureImageDropsThatStepAndTheOlderOnes() {
        val store = newStore()
        val signature = File(folder, "sig_1.png").apply { writeText("png") }
        val withSignature = PageAnnotation(id = "a1", type = AnnotationType.SIGNATURE, x = 0.1f, y = 0.1f, width = 0.2f, height = 0.1f, assetPath = signature.path)
        val history = EditHistory(persistence = store)
        history.record("d1", listOf(page("p1", PageFilter.ORIGINAL)))
        history.record("d1", listOf(page("p1", PageFilter.ORIGINAL, annotations = listOf(withSignature))))
        history.record("d1", listOf(page("p1", PageFilter.GRAY)))
        signature.delete()
        val restarted = EditHistory(persistence = storeOver())
        restarted.ensureLoaded("d1", doc!!.pages)
        assertEquals("only the step newer than the signature survives", 1, restarted.state.value["d1"]!!.undoSteps)
    }

    @Test fun aDocumentWithARedactionIsNeverSavedAndAnOldFileIsRemoved() {
        val store = newStore()
        val history = EditHistory(persistence = store)
        history.record("d1", listOf(page("p1", PageFilter.ORIGINAL, "secret text")))
        assertTrue(undoFile().isFile)
        val redaction = PageAnnotation(id = "r1", type = AnnotationType.REDACT, x = 0.1f, y = 0.1f, width = 0.2f, height = 0.1f)
        doc = doc!!.copy(pages = listOf(page("p1", PageFilter.ORIGINAL, "", listOf(redaction))))
        history.record("d1", listOf(page("p1", PageFilter.GRAY, "secret text")))
        assertFalse("text from before a redaction stays out of storage", undoFile().exists())
        assertEquals("the in-session history still works", 2, history.state.value["d1"]!!.undoSteps)
    }

    @Test fun aLockedFolderAndATrashedDocumentAreNeverSaved() {
        val store = newStore()
        locked = true
        EditHistory(persistence = store).record("d1", listOf(page("p1", PageFilter.ORIGINAL)))
        assertFalse(undoFile().exists())
        locked = false
        val history = EditHistory(persistence = store)
        history.record("d1", listOf(page("p1", PageFilter.ORIGINAL)))
        assertTrue(undoFile().isFile)
        doc = doc!!.copy(isTrashed = true)
        history.record("d1", listOf(page("p1", PageFilter.GRAY)))
        assertFalse("trashing clears the saved history", undoFile().exists())
    }

    // R3-m2: "unknown" (the locked-folder list is not read yet) must not delete the saved undo history.
    @Test fun anUnknownLockedStateSkipsTheWriteAndKeepsTheSavedFile() {
        val store = newStore()
        val history = EditHistory(persistence = store)
        history.record("d1", listOf(page("p1", PageFilter.ORIGINAL)))
        assertTrue(undoFile().isFile)
        val saved = undoFile().readText()
        locked = null
        history.record("d1", listOf(page("p1", PageFilter.GRAY)))
        assertTrue("the saved history is kept while the state is unknown", undoFile().isFile)
        assertEquals("and nothing new is written", saved, undoFile().readText())
        locked = false
        history.record("d1", listOf(page("p1", PageFilter.BW)))
        assertTrue("written again once known", undoFile().readText() != saved)
    }

    @Test fun clearDeletesTheFile() {
        val store = newStore()
        val history = EditHistory(persistence = store)
        history.record("d1", listOf(page("p1", PageFilter.ORIGINAL)))
        assertTrue(undoFile().isFile)
        history.clear("d1")
        assertFalse(undoFile().exists())
    }

    @Test fun onlyTheNewestTenStepsAreSaved() {
        val store = newStore()
        val history = EditHistory(persistence = store)
        for (i in 1..14) history.record("d1", listOf(page("p1", PageFilter.ORIGINAL, "text $i")))
        val restarted = EditHistory(persistence = storeOver())
        restarted.ensureLoaded("d1", doc!!.pages)
        assertEquals(UndoStore.MAX_STEPS, restarted.state.value["d1"]!!.undoSteps)
        assertEquals("text 14", restarted.undo("d1", doc!!.pages)!!.single().ocrText)
    }

    /** [pages] pages of [chars] characters, and ten undo steps that each change the text of one page. */
    private fun longDocument(pages: Int, chars: Int): List<List<ScanPage>> {
        val base = List(pages) { i -> page("p$i", PageFilter.ORIGINAL, "$i ".padEnd(chars, 'a')).copy(position = i) }
        val states = (0..10).runningFold(base) { now, i ->
            now.mapIndexed { at, p -> if (at == i) p.copy(ocrText = "$i ".padEnd(chars, 'b')) else p }
        }.drop(1)
        doc = doc!!.copy(pages = states.last())
        return states.dropLast(1)
    }

    // speed-9: dropping steps to fit the size limit turned every page into JSON again for each step dropped.
    @Test fun aDocumentOverTheLimitEncodesEachPageOnceAndStillSavesOneStep() {
        val store = newStore()
        val undo = longDocument(pages = 120, chars = 30_000)
        var encoded = 0
        store.onPageEncoded = { encoded++ }
        store.save("d1", undo, emptyList())
        val distinct = (undo.flatten() + doc!!.pages).toSet().size
        assertEquals(distinct, encoded)
        val saved = storeOver().load("d1", doc!!.pages)!!
        assertEquals(listOf(undo.last()), saved.undo)
        assertTrue(saved.redo.isEmpty())
    }

    @Test fun onlyAsManyOldStepsAreDroppedAsTheLimitNeeds() {
        val store = newStore()
        // The newest step alone takes 22 pages, each older one adds a page: with 26 pages of 114,000 characters under
        // the limit, five steps fit and a sixth would not.
        val undo = longDocument(pages = 22, chars = 114_000)
        var encoded = 0
        store.onPageEncoded = { encoded++ }
        store.save("d1", undo, emptyList())
        assertEquals((undo.flatten() + doc!!.pages).toSet().size, encoded)
        assertTrue(undoFile().length() in 2_900_000L..UndoStore.MAX_CHARS.toLong())
        assertEquals(undo.takeLast(5), storeOver().load("d1", doc!!.pages)!!.undo)
    }

    @Test fun undoAndRedoStepsAreDroppedInTurnAndTheFileIsPlainJson() {
        val store = newStore()
        val steps = longDocument(pages = 22, chars = 114_000)
        store.save("d1", steps.take(5), steps.drop(5))
        val saved = storeOver().load("d1", doc!!.pages)!!
        assertTrue(kotlin.math.abs(saved.undo.size - saved.redo.size) <= 1)
        assertEquals(steps.take(5).takeLast(saved.undo.size), saved.undo)
        assertEquals(steps.takeLast(saved.redo.size), saved.redo)
        val root = org.json.JSONObject(undoFile().readText())
        assertEquals(listOf("v", "current", "pool", "undo", "redo"), root.keys().asSequence().toList())
        // The same text the JSON writer gives, so a file is the same as one written before.
        assertEquals(root.toString(), undoFile().readText())
    }

    @Test fun aFailedWriteDoesNotBreakTheEdit() {
        val store = newStore()
        // The folder is gone: the write fails and the in-memory history carries on.
        val before = listOf(page("p1", PageFilter.ORIGINAL))
        folder.deleteRecursively()
        val history = EditHistory(persistence = store)
        history.record("d1", before)
        assertEquals(1, history.state.value["d1"]!!.undoSteps)
    }
}
