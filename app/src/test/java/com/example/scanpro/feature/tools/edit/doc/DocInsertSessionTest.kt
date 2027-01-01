package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.EditMode
import com.example.scanpro.feature.tools.edit.EditPdfSessionViewModel
import com.example.scanpro.feature.tools.edit.EditPdfTextViewModel
import com.example.scanpro.feature.tools.edit.PendingEdits
import com.example.scanpro.feature.tools.edit.changedPagesOf
import com.example.scanpro.feature.tools.edit.stepBackIntoEditor
import com.example.scanpro.imaging.doc.DocEditTool
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocR2FixturesBridge
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.doc.NewGrid
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.doc.TableOp
import com.example.scanpro.imaging.doc.textBlock
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** F1036, F1037: what is put in is in the working copy at once and can be typed in; Undo and Redo go over it one step at a time. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocInsertSessionTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var input: File
    private val doc = DocEditViewModel()
    private val session = EditPdfSessionViewModel(context, SavedStateHandle())
    private val text by lazy { EditPdfTextViewModel(SavedStateHandle()) }
    private val marks by lazy { AnnotatePdfViewModel(context, SavedStateHandle()) }

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        input = DocR2FixturesBridge.article(File(context.cacheDir, "docinsert").apply { deleteRecursively(); mkdirs() })
        doc.begin(Uri.fromFile(input).toString())
        doc.loaded(read(input))
        session.start(Uri.fromFile(input), EditMode.EDIT_TEXT)
        ShadowLooper.idleMainLooper()
    }

    @After fun tearDown() = session.close()

    private fun read(f: File): DocModel = PDDocument.load(f).use { DocExtractor.extract(it, DocEditTool.READ) }
    private fun base() = File(Uri.parse(session.state.value!!.base).path!!)
    private fun words() = PDDocument.load(base()).use { PDFTextStripper().getText(it) }

    private var refused: DocSaver.StopReason? = null

    private fun rebuild() {
        val from = session.state.value!!.base
        var done = false
        session.rebuild(PendingEdits.Doc(doc.snapshot()!!, true) { doc.reported(it) }, { refused = it; doc.refuseRebuild(); done = true }) { uri, m, at -> doc.rebuilt(uri, m, at); done = true }
        val until = System.currentTimeMillis() + 60_000
        while (!done) { check(System.currentTimeMillis() < until) { "timed out" }; ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        assertEquals(0, session.failure.value)
        if (refused == null) assertTrue(from != session.state.value!!.base)
    }

    private fun stepBack() {
        stepBackIntoEditor(session, text, marks, doc)
        ShadowLooper.idleMainLooper()
        val uri = session.state.value!!.base
        assertEquals(uri, doc.source)
        doc.loaded(doc.known(uri) ?: read(base()))
    }

    private fun bravo() = doc.model!!.pages[0].textBlocks.first { b -> b.paragraphs.any { "Bravo" in it.text } }

    @Test fun aTableIsPutInFilledInAndTakenBackAStepAtATime() {
        val b = bravo()
        doc.focusBlock(0, b.id, 3)
        val at = doc.place(0, 0f)!!
        assertEquals(b.id, at.block)
        assertTrue(doc.insertTable(at, NewGrid(2, 3), RunStyle.PLAIN))
        assertTrue(doc.toRebuild && doc.hasChanges)
        assertEquals(1, changedPagesOf(session.state.value!!, PendingEdits.Doc(doc.snapshot()!!, true) {}))
        rebuild()
        assertEquals("kept work still says how many pages", 1, changedPagesOf(session.state.value!!, null))
        assertFalse(doc.toRebuild)
        val t = doc.model!!.pages[0].tables.single()
        assertEquals(t.cell(0, 0)!!.blockId, doc.focus!!.blockId)
        // Words in the first cell, then a row and a column more, with the cursor in the new one each time.
        doc.typed(0, doc.focus!!.blockId, "Rice")
        assertTrue(doc.changeTable(0, t.cell(0, 0)!!.blockId, TableOp.ADD_ROW))
        rebuild()
        assertEquals(listOf(listOf("Rice", "", ""), listOf("", "", ""), listOf("", "", "")), doc.model!!.pages[0].tables.single().grid())
        assertEquals(1 to 0, doc.cellOf(0, doc.focus!!.blockId)!!.second.let { it.row to it.col })
        assertTrue(doc.changeTable(0, doc.focus!!.blockId, TableOp.ADD_COLUMN))
        rebuild()
        assertEquals(4, doc.model!!.pages[0].tables.single().cols)
        assertTrue("Rice" in words())
        // Undo: the column, the row, the word, the table.
        stepBack(); assertEquals(3, doc.model!!.pages[0].tables.single().cols); assertFalse(doc.toRebuild)
        assertTrue("Redo makes it again", doc.canRedo.also { doc.redo() } && doc.toRebuild); doc.undo()
        stepBack(); assertEquals(2, doc.model!!.pages[0].tables.single().rows); assertEquals("Rice", doc.model!!.pages[0].tables.single().grid()[0][0])
        doc.undo(); assertEquals("", doc.model!!.pages[0].tables.single().grid()[0][0])
        stepBack(); assertEquals(0, doc.model!!.pages[0].tables.size)
        assertFalse(doc.hasChanges)
        assertEquals(Uri.fromFile(input).toString(), session.state.value!!.base)
        assertEquals(b.text, bravo().text)
    }

    @Test fun anEmptyPageIsPutInAndCanBeTypedOn() {
        doc.insertPage(0)
        rebuild()
        assertEquals(1, doc.showPage!!.first)
        val n = doc.model!!.pages.size
        assertEquals(read(input).pages.size + 1, n)
        val at = doc.place(1, 300f)!!
        assertNull(at.block)
        doc.insertText(at, "1 Jan 2027", RunStyle.PLAIN)
        assertEquals("1 Jan 2027", doc.focus!!.field.text.toString())
        // And a table on the empty page, which has no text to go under.
        doc.blur()
        assertTrue(doc.insertTable(doc.place(1, 500f)!!.copy(y = 200f), NewGrid(3, 2), RunStyle.PLAIN))
        rebuild()
        assertTrue("1 Jan 2027" in words())
        assertEquals(3 to 2, doc.model!!.pages[1].tables.single().let { it.rows to it.cols })
    }

    @Test fun theDateGoesInAtTheCursorWithASpaceWhereOneIsMissing() {
        val b = bravo()
        val k = b.text.indexOf("Bravo") + 5
        doc.focusBlock(0, b.id, k)
        doc.insertText(doc.place(0, 0f)!!, "1 Jan 2027", RunStyle.PLAIN)
        assertEquals(b.text.substring(0, k) + " 1 Jan 2027" + b.text.substring(k).let { if (it.first().isLetterOrDigit()) " $it" else it }, bravo().text)
        doc.undo()
        assertEquals(b.text, bravo().text)
    }

    @Test fun aPictureIsPutInMovedReplacedKeptAndSaved() {
        val picture = File(context.cacheDir, "docinsert/p.png").apply { outputStream().use { android.graphics.Bitmap.createBitmap(40, 20, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(-0x10000) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } }
        assertTrue(doc.insertPicture(doc.place(0, 400f)!!, picture.path, 2f, 200f))
        val (page, id) = doc.picture!!
        val put = doc.model!!.pages[page].images.single { it.id == id }
        assertEquals(2f, put.rect.width / put.rect.height, 0.01f)
        assertTrue("no text under it", doc.model!!.pages[page].textBlocks.none { it.region.left < put.rect.right && it.region.right > put.rect.left && it.region.top < put.rect.bottom && it.region.bottom > put.rect.top } || put.rect.width < 200f)
        doc.placeImage(page, id, put.rect.copy(left = put.rect.left + 10f, right = put.rect.right + 10f))
        val kept = DocSnapshot.decode(doc.snapshot()!!.encode(), doc.original!!)!!
        assertEquals(doc.model, kept.current)
        doc.deleteImage(page, id)
        assertFalse(doc.hasChanges)
        doc.undo()
        assertTrue(doc.hasChanges && !doc.toRebuild)
        // Leaving for another mode writes it.
        session.switchMode(EditMode.IMAGE, PendingEdits.Doc(doc.snapshot()!!, true) {}) {}
        val until = System.currentTimeMillis() + 60_000
        while (session.state.value!!.segments.isEmpty()) { check(System.currentTimeMillis() < until); ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        val image = read(base()).pages[0].images.last()
        assertEquals(put.rect.left + 10f, image.rect.left, 1f)
    }

    @Test fun keptStepsHoldWhatWasAskedForBeforeItWasWritten() {
        doc.insertPage(0)
        doc.focusBlock(0, bravo().id, 3)
        doc.insertTable(doc.place(0, 0f)!!, NewGrid(4, 5), RunStyle.PLAIN)
        val kept = DocSnapshot.decode(doc.snapshot()!!.encode(), doc.original!!)!!
        assertEquals(1, kept.current.pages[0].blanksAfter)
        assertEquals(NewGrid(4, 5), kept.current.textBlock(0, bravo().id)!!.paragraphs.firstNotNullOf { it.grid })
        assertFalse(kept.isEmpty)
        assertNotNull(kept)
    }
}
