package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.imaging.PdfToolsEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * E7 parity: everything the old standalone Sign PDF screen did, done in Edit PDF's Sign mode, which the Sign tool now
 * opens: a stamp on every page, rotating it, swiping between pages, Match PDF font (real text in the saved copy, kept
 * through a restart) and saving the stamped copy.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class SignModeParityTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val sessions = mutableListOf<EditPdfSessionViewModel>()
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    private val stamps = File(context.cacheDir, "signparity_stamps_${System.nanoTime()}")

    private fun draft() = EditSignDraft(context, SavedStateHandle(), scope, SignatureLibrary(context)) { stamps }

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @After fun tearDown() {
        sessions.forEach { it.close() }
        scope.cancel()
        stamps.deleteRecursively()
        ShadowLooper.idleMainLooper()
    }

    private fun session() = EditPdfSessionViewModel(context, SavedStateHandle()).also { sessions += it }

    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 60_000
        while (!done()) {
            check(System.currentTimeMillis() < until) { "timed out waiting for $what" }
            ShadowLooper.idleMainLooper(); Thread.sleep(15)
        }
        ShadowLooper.idleMainLooper()
    }

    private fun pdf(pages: Int, words: String? = null): File {
        val file = File(context.cacheDir, "signparity_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                if (words != null) PDPageContentStream(doc, page).use { s ->
                    s.beginText(); s.setFont(PDType1Font.TIMES_ROMAN, 12f); s.newLineAtOffset(72f, 700f); s.showText(words); s.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun signatureFile(): File {
        val file = File(context.cacheDir, "signparity_sig_${System.nanoTime()}.png")
        Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }.let { bmp ->
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return file
    }

    private val white = Bitmap.createBitmap(500, 707, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    /** Sign mode on a stand-in (4 pages unless given) with one stamp placed and selected; returns the page the screen shows. */
    private fun showWithStamp(
        draft: EditSignDraft,
        source: SignPageSource = SignPageSource(4, render = { _, _ -> white }, aspect = { 707f / 500f }),
        y: Float = 0.85f
    ): () -> Int {
        draft.addSaved(signatureFile())
        waitFor("the stamp") { draft.state.value.armed != null }
        draft.place(0, 0.5f, y, 707f / 500f)
        var page by mutableIntStateOf(0)
        rule.setContent {
            ScanProTheme {
                SignModePage(
                    uri = Uri.parse("file:///none.pdf"),
                    draft = draft,
                    pageIndex = page,
                    onClose = {},
                    host = EditHost(bar = {}, onClose = {}, onPage = { page = it }),
                    pages = source
                )
            }
        }
        rule.waitUntil(30_000) { rule.onAllNodes(hasTestTag(SIGN_STAMP_TAG)).fetchSemanticsNodes().isNotEmpty() }
        return { page }
    }

    @Test fun everyPageFromThePutOnPicker() {
        val draft = draft()
        showWithStamp(draft)
        rule.onNodeWithTag(SIGN_PUT_ON_TAG).performClick()
        rule.onNodeWithTag("page_chip_all").performClick()
        rule.onNodeWithTag("edit_sign_put_on_confirm").performClick()
        rule.waitForIdle()
        assertEquals(listOf(0, 1, 2, 3), draft.state.value.placements.map { it.pageIndex }.sorted())
    }

    /** edit-pdf-4: confirming before the other pages' shapes are read must not leave copies hanging off them. */
    @Test fun copiesPutOnBeforeThePageShapesAreReadEndUpWholeOnEveryPage() {
        val draft = draft()
        val shapes = CompletableDeferred<Unit>()
        showWithStamp(draft, SignPageSource(6, render = { _, _ -> white }, aspect = { page -> shapes.await(); if (page == 0) 1.414f else 0.707f }), y = 0.96f)
        val steps = draft.state.value.undo.size
        rule.onNodeWithTag(SIGN_PUT_ON_TAG).performClick()
        rule.onNodeWithTag("page_chip_all").performClick()
        rule.onNodeWithTag("edit_sign_put_on_confirm").performClick()
        rule.waitForIdle()
        assertEquals("the copies are there at once", 6, draft.state.value.placements.size)
        // Undone and done again while the shapes are still being read: the copies that come back are whole as well.
        draft.undo()
        shapes.complete(Unit)
        rule.waitForIdle()
        draft.redo()
        rule.waitForIdle()
        val placements = draft.state.value.placements
        assertEquals(listOf(0, 1, 2, 3, 4, 5), placements.map { it.pageIndex }.sorted())
        placements.filter { it.pageIndex != 0 }.forEach {
            val bottom = it.centerY + it.widthFraction * 0.25f / 0.707f / 2f
            assertTrue("page ${it.pageIndex}: the copy ends at $bottom of the page", bottom <= 1.0001f)
        }
        assertEquals("fitting is no Undo step of its own", steps + 1, draft.state.value.undo.size)
    }

    @Test fun rotateByTurnAndByTwist() {
        val draft = draft()
        showWithStamp(draft)
        rule.onNodeWithTag("edit_sign_turn").performClick()
        rule.waitForIdle()
        assertEquals(90f, draft.state.value.placements.single().rotationDegrees, 0.01f)
        draft.beginChange(); draft.pinch(0, 1f, -20f, 90f, 1.414f); draft.endChange()
        assertEquals(70f, draft.state.value.placements.single().rotationDegrees, 0.01f)
    }

    @Test fun aSwipeOnThePageTurnsToTheNextPage() {
        val draft = draft()
        val shown = showWithStamp(draft)
        draft.select(-1)
        rule.onNodeWithTag(SIGN_PAGE_TAG).performTouchInput { swipeLeft(startX = right - 20f, endX = left + 20f) }
        rule.waitForIdle()
        assertEquals(1, shown())
    }

    @Test fun matchPdfFontIsSavedAsRealTextAndSurvivesARestart() {
        val session = session()
        val source = pdf(pages = 1, words = "Tenancy agreement")
        session.start(Uri.fromFile(source), EditMode.SIGN)
        val d = session.sign
        d.addText("Agreed by A. Kumar", androidx.compose.ui.graphics.Color(0xFF111111), android.graphics.Typeface.SERIF, match = true)
        waitFor("the text stamp") { d.state.value.armed != null }
        assertTrue(d.place(0, 0.5f, 0.6f, 1.414f))
        val placed = d.state.value.placements.single()
        assertEquals("Agreed by A. Kumar", placed.text)
        // Kept through the saved state's encoding (a restart) with its words, colour and weight.
        assertEquals(placed, SignSnapshot.decode(SignSnapshot(listOf(placed), emptyList()).encode())!!.placements.single())
        val out = File(context.cacheDir, "signparity_out_${System.nanoTime()}.pdf")
        runBlocking { session.write(PendingEdits.Sign(d.snapshot()), Uri.fromFile(source), out) }
        val text = PdfToolsEngine.loadPdf(out).use { PDFTextStripper().getText(it) }
        assertTrue("the saved copy has the words as text: $text", text.contains("Agreed by A. Kumar"))
        out.delete()
    }

    @Test fun aLongTextIsNotCutInTheMiddleOfAnEmoji() {
        val d = draft()
        d.addText("x".repeat(79) + "\uD83D\uDE00" + "y", androidx.compose.ui.graphics.Color.Black, null, match = true)
        waitFor("the text stamp") { d.state.value.armed != null }
        assertTrue(d.place(0, 0.5f, 0.6f, 1.414f))
        assertEquals("x".repeat(79), d.state.value.placements.single().text)
    }

    @Test fun saveWritesEveryStampWithTheSignEngine() {
        val session = session()
        val source = pdf(pages = 3)
        session.start(Uri.fromFile(source), EditMode.SIGN)
        val d = session.sign
        d.addSaved(signatureFile())
        waitFor("the stamp") { d.state.value.armed != null }
        d.place(1, 0.5f, 0.85f, 1.414f)
        d.putOn(0, setOf(0, 1, 2)) { 1.414f }
        val out = File(context.cacheDir, "signparity_save_${System.nanoTime()}.pdf")
        val result = runBlocking { session.write(PendingEdits.Sign(d.snapshot()), Uri.fromFile(source), out) }
        assertEquals(3, result.pageCount)
        val drawn = PDDocument.load(out).use { doc ->
            doc.pages.map { p -> com.tom_roush.pdfbox.pdfparser.PDFStreamParser(p).let { it.parse(); it.tokens.count { t -> t is com.tom_roush.pdfbox.contentstream.operator.Operator && t.name == "Do" } } }
        }
        assertEquals(listOf(1, 1, 1), drawn)
        out.delete()
    }
}
