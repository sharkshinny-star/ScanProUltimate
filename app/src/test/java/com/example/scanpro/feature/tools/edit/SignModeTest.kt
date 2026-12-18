package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.imaging.SignPlacement
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * W2-C: Sign mode inside Edit PDF. The stamps (placed by tap, moved and resized until Save) are one Undo step each and
 * are written by the Sign PDF tool's own engine when the mode is left or the file is saved; Undo steps back into them.
 * The engines run for real on PDFBox files.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class SignModeTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sessions = mutableListOf<EditPdfSessionViewModel>()
    private val stamps = File(context.cacheDir, "signmode_stamps_${System.nanoTime()}")

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @After fun tearDown() {
        sessions.forEach { it.close() }
        scope.cancel()
        stamps.deleteRecursively()
        ShadowLooper.idleMainLooper()
    }

    private fun draft(handle: SavedStateHandle = SavedStateHandle()) =
        EditSignDraft(context, handle, scope, SignatureLibrary(context)) { stamps }

    private fun session() = EditPdfSessionViewModel(context, SavedStateHandle()).also { sessions += it }

    private fun pdf(pages: Int = 2): File {
        val file = File(context.cacheDir, "signmode_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }
            doc.save(file)
        }
        return file
    }

    /** A saved-signature file: a wide dark stroke on transparent, 400 x 100. */
    private fun signatureFile(): File {
        val file = File(context.cacheDir, "signmode_sig_${System.nanoTime()}.png")
        Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }.let { bmp ->
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return file
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 60_000
        while (!done()) {
            check(System.currentTimeMillis() < until) { "timed out waiting for $what" }
            ShadowLooper.idleMainLooper()
            Thread.sleep(15)
        }
        ShadowLooper.idleMainLooper()
    }

    /** Makes a stamp from a saved signature, waits until it is waiting for its tap, and puts it at ([x], [y]) on [page]. */
    private fun EditSignDraft.stamp(page: Int = 0, x: Float = 0.5f, y: Float = 0.5f, aspect: Float = 1.414f) {
        addSaved(signatureFile())
        waitFor("the stamp") { state.value.armed != null }
        assertTrue(place(page, x, y, aspect))
    }

    @Test fun signIsAModeNextToTheOthersAndItsStampsAreItsOwnEditor() {
        assertTrue(EditMode.entries.indexOf(EditMode.SIGN) > EditMode.entries.indexOf(EditMode.IMAGE))
        assertEquals(EditorKind.SIGN, EditMode.SIGN.editor)
        val state = EditSessionState("file:///a.pdf", EditMode.SIGN).afterApply(EditorKind.SIGN, "file:///b.pdf", "{}")
        val (back, segment) = state.stepBack()!!
        assertEquals(EditMode.SIGN, back.mode)
        assertEquals(EditorKind.SIGN, segment.kind)
        assertEquals(state, EditSessionState.decode(state.encode()))
    }

    @Test fun stampsSurviveEncodingExactly() {
        val a = SignPlacement(0, File("/x/a.png"), 0.25f, 0.5f, 0.35f, 0f)
        val b = SignPlacement(3, File("/x/b.png"), 0.8f, 0.9f, 0.12f, 15f)
        val snap = SignSnapshot(listOf(a, b), listOf(emptyList(), listOf(a)))
        assertEquals(snap, SignSnapshot.decode(snap.encode()))
        assertNull(SignSnapshot.decode("not json"))
    }

    @Test fun aTapPlacesTheWaitingStampOnThePageAndOnlyOnce() {
        val d = draft()
        assertFalse("nothing waiting: a tap places nothing", d.place(0, 0.5f, 0.5f, 1.414f))
        d.addSaved(signatureFile())
        waitFor("the stamp") { d.state.value.armed != null }
        assertTrue(d.place(1, 0.4f, 0.6f, 1.414f))
        val s = d.state.value
        assertEquals(1, s.placements.size)
        assertEquals(1, s.placements[0].pageIndex)
        assertEquals(0.4f, s.placements[0].centerX, 0.001f)
        assertEquals(0, s.selected)
        assertNull("the stamp was used", s.armed)
        assertFalse(d.place(1, 0.5f, 0.5f, 1.414f))
    }

    @Test fun placingMovingResizingAndRemovingEachTakeOneUndoStepAndRedoReplaysThem() {
        val d = draft()
        d.stamp()
        assertEquals(1, d.state.value.undo.size)
        // A drag is many small moves but one Undo step.
        d.beginChange()
        repeat(5) { d.move(0, 0.02f, 0.01f, 1.414f) }
        d.endChange()
        assertEquals(2, d.state.value.undo.size)
        assertEquals(0.6f, d.state.value.placements[0].centerX, 0.001f)
        d.resize(0, 0.5f, 1.414f)
        assertEquals(3, d.state.value.undo.size)
        d.remove(0)
        assertTrue(d.state.value.isEmpty)
        d.undo() // the removal
        assertEquals(0.5f, d.state.value.placements[0].widthFraction, 0.001f)
        d.undo() // the resize
        assertEquals(0.35f, d.state.value.placements[0].widthFraction, 0.001f)
        d.undo() // the drag, in one go
        assertEquals(0.5f, d.state.value.placements[0].centerX, 0.001f)
        d.undo() // the placing
        assertTrue(d.state.value.isEmpty)
        assertEquals(4, d.state.value.redo.size)
        d.redo()
        assertEquals(1, d.state.value.placements.size)
        // A new change clears Redo.
        d.resize(0, 0.4f, 1.414f)
        assertTrue(d.state.value.redo.isEmpty())
    }

    @Test fun aStampIsKeptWholeOnItsPage() {
        val d = draft()
        d.stamp(x = 0.99f, y = 0.99f)
        val p = d.state.value.placements[0]
        val half = p.widthFraction / 2f
        assertTrue("right edge ${p.centerX + half} inside the page", p.centerX + half <= 1.0001f)
        assertTrue("bottom edge inside the page", p.centerY + (p.widthFraction * 0.25f / 1.414f) / 2f <= 1.0001f)
        d.move(0, 0.5f, 0.5f, 1.414f)
        assertTrue(d.state.value.placements[0].centerX + half <= 1.0001f)
    }

    @Test fun theStampsComeBackAfterTheSystemEndedTheApp() {
        val handle = SavedStateHandle()
        val first = draft(handle)
        first.stamp(page = 1, x = 0.3f, y = 0.7f)
        val file = first.state.value.placements[0].imageFile
        val restored = draft(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        assertEquals(listOf(1), restored.state.value.placements.map { it.pageIndex })
        assertEquals(file, restored.state.value.placements[0].imageFile)
        // A stamp whose picture the cache sweep took is dropped rather than kept as a broken one.
        file.delete()
        val gone = draft(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        assertTrue(gone.state.value.isEmpty)
        first.clear()
        assertNull(handle.get<String>("pdfedit_sign_draft"))
    }

    @Test fun aStampMadeButNotPlacedComesBackAfterTheSystemEndedTheApp() {
        // m-d: the stamp waiting for its tap was lost; Undo steps stay for the session only (documented).
        val handle = SavedStateHandle()
        val first = draft(handle)
        first.addSaved(signatureFile())
        waitFor("the stamp") { first.state.value.armed != null }
        val armed = first.state.value.armed!!
        fun again() = draft(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        val restored = again()
        assertEquals(armed, restored.state.value.armed)
        assertTrue("the restored stamp can be placed", restored.place(0, 0.5f, 0.5f, 1.414f))
        // Placed or dropped: it does not come back as waiting.
        first.disarm()
        assertNull(again().state.value.armed)
        first.addSaved(signatureFile())
        waitFor("another stamp") { first.state.value.armed != null }
        first.state.value.armed!!.file.delete()
        assertNull("a picture the cache sweep took is not offered", again().state.value.armed)
        first.clear()
        assertNull(handle.get<String>("pdfedit_sign_armed"))
    }

    @Test fun initialsAreAskedForOnceAndKeptWithTheFillAndSignStamps() {
        val d = draft()
        waitFor("the stored initials") { true }
        context.getSharedPreferences(FillScanViewModel.PREFS, 0).edit().remove(FillScanViewModel.KEY_INITIALS).commit()
        val blank = draft()
        Thread.sleep(100)
        ShadowLooper.idleMainLooper()
        assertFalse("no initials yet: the screen asks", blank.addInitials())
        blank.setInitials("  AB ")
        waitFor("the initials stamp") { blank.state.value.armed != null }
        assertEquals("AB", blank.state.value.initials)
        assertEquals("AB", context.getSharedPreferences(FillScanViewModel.PREFS, 0).getString(FillScanViewModel.KEY_INITIALS, null))
        assertTrue(blank.addInitials())
        context.getSharedPreferences(FillScanViewModel.PREFS, 0).edit().remove(FillScanViewModel.KEY_INITIALS).commit()
        assertNotNull(d)
    }

    @Test fun aDateStampIsMadeAndPlaced() {
        val d = draft()
        d.addDate()
        waitFor("the date") { d.state.value.armed != null }
        assertEquals(EditSignDraft.DATE_WIDTH, d.state.value.armed!!.widthFraction, 0.001f)
        d.disarm()
        assertNull(d.state.value.armed)
    }

    private fun pageImages(file: File): List<Int> = PDDocument.load(file).use { doc ->
        doc.pages.map { page ->
            val resources = page.resources
            resources?.xObjectNames?.count { name: COSName -> resources.getXObject(name) is PDImageXObject } ?: 0
        }
    }

    @Test fun leavingSignWritesTheStampsOnTheirPagesWithTheSignToolAndUndoStepsBackIntoThem() {
        val session = session()
        val d = session.sign
        val source = pdf(pages = 2)
        session.start(Uri.fromFile(source), EditMode.SIGN)
        d.stamp(page = 1, x = 0.5f, y = 0.8f)
        var cleared = false
        session.switchMode(EditMode.MARK_UP, PendingEdits.Sign(d.snapshot())) { d.clear(); cleared = true }
        waitFor("the stamps to be written") { cleared }
        val st = session.state.value!!
        assertEquals(EditMode.MARK_UP, st.mode)
        assertEquals(EditorKind.SIGN, st.segments.single().kind)
        assertEquals("the first page is untouched, the second carries the picture", listOf(0, 1), pageImages(File(Uri.parse(st.base).path!!)))
        assertTrue(d.state.value.isEmpty)
        // Undo with nothing left in the open mode steps back into Sign, with its stamp and Undo steps, and undoes the last one.
        val text = EditPdfTextViewModel(SavedStateHandle())
        val annotate = AnnotatePdfViewModel(context, SavedStateHandle())
        stepBackIntoEditor(session, text, annotate)
        annotate.close()
        val back = session.state.value!!
        assertEquals(EditMode.SIGN, back.mode)
        assertTrue(back.segments.isEmpty())
        assertTrue("the stamp's last step (placing it) was undone, so it can be redone", d.state.value.isEmpty && d.state.value.redo.isNotEmpty())
        d.redo()
        assertEquals(1, d.state.value.placements.single().pageIndex)
        // The source PDF was only read.
        assertEquals(listOf(0, 0), pageImages(source))
    }

    @Test fun theFinalSaveStampsTheWorkingCopyWithoutChangingTheSource() {
        val session = session()
        val d = session.sign
        val source = pdf(pages = 1)
        val before = source.readBytes()
        session.start(Uri.fromFile(source), EditMode.SIGN)
        d.stamp()
        d.stamp(x = 0.2f, y = 0.2f)
        val out = File(context.cacheDir, "signmode_out_${System.nanoTime()}.pdf")
        val result = kotlinx.coroutines.runBlocking { session.write(PendingEdits.Sign(d.snapshot()), Uri.fromFile(source), out) }
        assertTrue(result.outputFile.length() > 0)
        // Both stamps use one picture file each; at least one image is on the page.
        assertTrue(pageImages(out).single() >= 1)
        assertTrue(source.readBytes().contentEquals(before))
        out.delete()
    }

    @Test fun closingTheSessionClearsTheStamps() {
        val session = session()
        session.start(Uri.fromFile(pdf()), EditMode.SIGN)
        session.sign.stamp()
        assertEquals(1, session.sign.state.value.placements.size)
        session.close()
        assertTrue(session.sign.state.value.isEmpty)
    }
}
