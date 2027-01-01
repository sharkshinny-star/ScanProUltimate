package com.example.scanpro.feature.document

import android.graphics.Bitmap
import android.os.Looper
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** F887: a filter or a slider shows its page at once; the page's text is read again afterwards, and nobody waits for that. */
class TextAfterEditsTest : RepositoryTestBase() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val operations by lazy {
        AppStrings.init(context)
        OperationRunner(context, DocumentLibrary(repository, scope), scope, AppNotifications(context, SettingsStore(context)))
    }
    private val editor by lazy { DocumentEditor(context, repository, operations, scope) }

    @After fun stop() = scope.cancel()

    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 20_000
        while (!done()) {
            check(System.currentTimeMillis() < until) { "never happened: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test fun thePageIsThereWhileItsTextIsStillBeingRead() {
        val doc = newDocument(2)
        val gate = CompletableDeferred<Unit>().also { ocr.gate = it }
        editor.submit(doc.id, DocumentEdit.ApplyFilter(doc.page(0).id, PageFilter.GRAY))
        waitFor("the filter is saved") { load(doc.id)!!.page(0).filter == PageFilter.GRAY && !operations.busy.value }
        assertEquals("the page keeps its text for now", "text 0", load(doc.id)!!.page(0).ocrText)

        waitFor("the text is read") { ocr.started.isCompleted }
        assertFalse("without anything being shown as busy", operations.busy.value)
        // An edit asked for now does not wait for the reading.
        editor.submit(doc.id, DocumentEdit.Rename("Renamed"))
        waitFor("the edit is done") { load(doc.id)!!.title == "Renamed" }
        assertEquals("text 0", load(doc.id)!!.page(0).ocrText)

        gate.complete(Unit)
        waitFor("the text is there") { load(doc.id)!!.page(0).ocrText == "fresh text" }
        assertEquals("the other page was not read", "text 1", load(doc.id)!!.page(1).ocrText)
        assertEquals(PageFilter.GRAY, load(doc.id)!!.page(0).filter)
    }

    @Test fun everyPageOfAFilterForAllIsReadInTheEnd() {
        val doc = newDocument(3)
        editor.submit(doc.id, DocumentEdit.ApplyFilterToAll(PageFilter.GRAY))
        waitFor("the text of all pages") { load(doc.id)!!.pages.all { it.ocrText == "fresh text" } }
        assertEquals(3, ocr.calls)
        assertTrue(load(doc.id)!!.pages.all { it.filter == PageFilter.GRAY })
    }

    @Test fun aPageThatCannotBeReadKeepsItsText() = runBlocking {
        val doc = newDocument(1)
        ocr.failing = true
        repository.applyAdjustments(doc.id, doc.page(0).id, PageAdjustments(brightness = 0.4f), textLater = true)
        assertEquals(0, ocr.calls)
        assertTrue(repository.readTextBehind(doc.id))
        assertEquals(1, ocr.calls)
        assertEquals("text 0", load(doc.id)!!.page(0).ocrText)
        assertFalse("and is not tried for ever", repository.readTextBehind(doc.id))
    }

    /** What is under a black box must never be in the text, not even until later. */
    @Test fun aPageWithSomethingBlackedOutIsReadAtOnce() = runBlocking {
        val doc = newDocument(1)
        val box = PageAnnotation(type = AnnotationType.REDACT, x = 0.1f, y = 0.1f, width = 0.5f, height = 0.1f)
        kotlinx.coroutines.withContext(Dispatchers.IO) { db.saveDocument(doc.copy(pages = doc.pages.map { it.copy(annotations = listOf(box)) })) }
        repository.applyFilter(doc.id, doc.page(0).id, PageFilter.GRAY, textLater = true)
        assertEquals(1, ocr.calls)
        assertEquals("fresh text", load(doc.id)!!.page(0).ocrText)
        assertFalse(repository.readTextBehind(doc.id))
    }

    @Test fun textCorrectedMeanwhileIsNotReadAgain() = runBlocking {
        val doc = newDocument(1)
        repository.applyFilterToAll(doc.id, PageFilter.GRAY, textLater = true)
        repository.updatePageOcrText(doc.id, doc.page(0).id, "my words")
        while (repository.readTextBehind(doc.id)) Unit
        assertEquals(0, ocr.calls)
        assertEquals("my words", load(doc.id)!!.page(0).ocrText)
    }

    /** The strokes of a signature were read as words, after a wait of a second or two. */
    @Test fun aSignatureLeavesTheTextAsItIs() = runBlocking {
        val doc = newDocument(1)
        repository.stampSignature(doc.id, doc.page(0).id, Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888))
        assertEquals(0, ocr.calls)
        assertEquals("text 0", load(doc.id)!!.page(0).ocrText)
        assertEquals(AnnotationType.SIGNATURE, load(doc.id)!!.page(0).annotations.single().type)
    }

    /** F969: the reading runs by itself in the background; out of memory there ended the app. */
    @Test fun outOfMemoryWhileReadingLeavesTheTextAndTheAppRunning() = runBlocking {
        val doc = newDocument(1)
        repository.applyFilterToAll(doc.id, PageFilter.GRAY, textLater = true)
        ocr.readFailure = OutOfMemoryError("test")
        assertTrue(repository.readTextBehind(doc.id))
        assertEquals("text 0", load(doc.id)!!.page(0).ocrText)
    }

    /** F971: an undo step from before the scan's text was read took the text of the whole scan away. */
    @Test fun undoKeepsTheTextReadSinceTheStep() = runBlocking {
        val doc = newDocument(2)
        kotlinx.coroutines.withContext(Dispatchers.IO) { db.saveDocument(doc.copy(pages = doc.pages.map { it.copy(ocrText = "", ocrWords = emptyList()) })) }
        repository.applyFilter(doc.id, doc.page(0).id, PageFilter.GRAY, textLater = true)
        while (repository.readTextBehind(doc.id)) Unit
        repository.reOcrDocument(doc.id)
        assertTrue(repository.undo(doc.id))
        assertTrue(repository.undo(doc.id))
        val back = load(doc.id)!!
        assertEquals(doc.page(0).filter, back.page(0).filter)
        assertEquals(listOf("fresh text", "fresh text"), back.pages.map { it.ocrText })
    }

    /** F967: the saved Undo steps belonged to the page before its text was read again, and were thrown away at the next start. */
    @Test fun undoStillWorksAfterARestartWhenTheTextWasReadAgain() = runBlocking {
        val doc = newDocument(1)
        repository.applyFilter(doc.id, doc.page(0).id, PageFilter.GRAY, textLater = true)
        while (repository.readTextBehind(doc.id)) Unit
        assertEquals("fresh text", load(doc.id)!!.page(0).ocrText)
        val again = com.example.scanpro.data.DocumentRepository(context, db, ocr, SettingsStore(context)).also {
            it.pageRenderer = repository.pageRenderer; it.pdfWriter = repository.pdfWriter
        }
        // The steps are written by a thread of their own.
        val until = System.currentTimeMillis() + 10_000
        var undone = false
        while (!undone && System.currentTimeMillis() < until) {
            Thread.sleep(50)
            undone = runCatching { again.undo(doc.id) }.getOrDefault(false)
        }
        assertTrue(undone)
        assertEquals(doc.page(0).filter, load(doc.id)!!.page(0).filter)
    }
}
