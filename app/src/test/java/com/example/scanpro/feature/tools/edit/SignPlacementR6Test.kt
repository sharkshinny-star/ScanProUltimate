package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.sign.SignStamps
import com.example.scanpro.imaging.BlankAreaFinder
import com.example.scanpro.imaging.SignPdfEngine
import com.example.scanpro.imaging.SignSpots
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * R6-b: Sign mode's Put on (E6), Duplicate, twist (E5), date formats remembered and restyled (E22) and never over text
 * (E23), on the real draft; the Put on result is saved by the real Sign engine and counted in the PDF with PDFBox.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class SignPlacementR6Test {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stamps = File(context.cacheDir, "signr6_${System.nanoTime()}")

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        context.getSharedPreferences(EditSignDraft.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After fun tearDown() { scope.cancel(); stamps.deleteRecursively(); ShadowLooper.idleMainLooper() }

    private fun draft(handle: SavedStateHandle = SavedStateHandle()) = EditSignDraft(context, handle, scope, SignatureLibrary(context)) { stamps }

    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 60_000
        while (!done()) {
            check(System.currentTimeMillis() < until) { "timed out waiting for $what" }
            ShadowLooper.idleMainLooper(); Thread.sleep(15)
        }
        ShadowLooper.idleMainLooper()
    }

    private fun signatureFile(): File {
        val file = File(context.cacheDir, "signr6_sig_${System.nanoTime()}.png")
        Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }.let { bmp ->
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return file
    }

    private fun EditSignDraft.stamp(page: Int = 0, x: Float = 0.5f, y: Float = 0.5f, facts: SignStamps.PageFacts? = null) {
        addSaved(signatureFile())
        waitFor("the stamp") { state.value.armed != null }
        assertTrue(place(page, x, y, 1.414f, facts))
    }

    private fun pdf(pages: Int): File {
        val file = File(context.cacheDir, "signr6_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        return file
    }

    /** How many pictures are drawn on each page: the "Do" operators in its content, not just its resources. */
    private fun drawnPerPage(file: File): List<Int> = PDDocument.load(file).use { doc ->
        doc.pages.map { page -> PDFStreamParser(page).let { it.parse(); it.tokens.count { t -> t is Operator && t.name == "Do" } } }
    }

    @Test fun aSignaturePutOnEveryPageIsDrawnExactlyOncePerPageInTheSavedPdf() = runBlocking {
        val d = draft()
        d.stamp(page = 1, x = 0.6f, y = 0.85f)
        assertEquals(5, d.putOn(0, (0 until 5).toSet()) { 1.414f })
        // Asking again (or for pages already carrying it) adds nothing.
        assertEquals(5, d.putOn(0, (0 until 5).toSet()) { 1.414f })
        val placements = d.state.value.placements
        assertEquals(listOf(0, 1, 2, 3, 4), placements.map { it.pageIndex }.sorted())
        assertTrue("every copy is at the same place", placements.all { it.centerX == placements[0].centerX && it.centerY == placements[0].centerY })
        val out = File(context.cacheDir, "signr6_out_${System.nanoTime()}.pdf")
        SignPdfEngine.stamp(pdf(5), placements, out)
        assertEquals(listOf(1, 1, 1, 1, 1), drawnPerPage(out))
        out.delete()
        Unit
    }

    @Test fun putOnOddEvenAndThisPageTakeCopiesOffAgainAndAreOneUndoStepEach() {
        val d = draft()
        d.stamp(page = 0)
        val steps = d.state.value.undo.size
        d.putOn(0, setOf(0, 2, 4)) { 1.414f }
        assertEquals(setOf(0, 2, 4), d.state.value.pagesWith(d.state.value.selected))
        assertEquals(steps + 1, d.state.value.undo.size)
        // Even pages (2nd and 4th): the stamp's own page (the 1st) always stays, the odd copies come off.
        d.putOn(d.state.value.selected, setOf(1, 3)) { 1.414f }
        assertEquals(setOf(0, 1, 3), d.state.value.pagesWith(d.state.value.selected))
        d.putOn(d.state.value.selected, emptySet()) { 1.414f }
        assertEquals(listOf(0), d.state.value.placements.map { it.pageIndex })
        d.undo()
        assertEquals(setOf(0, 1, 3), d.state.value.placements.map { it.pageIndex }.toSet())
    }

    @Test fun duplicateMakesASelectedCopyBesideItAndTwistTurnsAndSnaps() {
        val d = draft()
        d.stamp(page = 0, x = 0.4f, y = 0.4f)
        d.duplicate(0, 1.414f)
        val (a, b) = d.state.value.placements
        assertEquals(1, d.state.value.selected)
        assertEquals(a.imageFile, b.imageFile)
        assertTrue(b.centerX > a.centerX && b.centerY > a.centerY)
        d.beginChange()
        d.pinch(1, 1.2f, 30f, 0f, 1.414f)
        d.endChange()
        assertEquals(30f, d.state.value.placements[1].rotationDegrees, 0.01f)
        assertEquals(b.widthFraction * 1.2f, d.state.value.placements[1].widthFraction, 0.001f)
        // Near a quarter turn it clings to it.
        assertTrue(d.pinch(1, 1f, 58f, 30f, 1.414f))
        assertEquals(90f, d.state.value.placements[1].rotationDegrees, 0.01f)
    }

    @Test fun theDateFormatAndColourAreRememberedAndAPlacedDateCanBeRestyled() {
        val d = draft()
        d.setDateStyle(SignDateFormat.ISO, 0xFF1A3FB8.toInt())
        waitFor("the style to be written") {
            context.getSharedPreferences(EditSignDraft.PREFS, Context.MODE_PRIVATE).getString(EditSignDraft.KEY_DATE_FORMAT, null) == "ISO"
        }
        // A new Sign session starts with the remembered style.
        val again = draft()
        waitFor("the style to be read") { again.state.value.dateFormat == SignDateFormat.ISO }
        assertEquals(0xFF1A3FB8.toInt(), again.state.value.dateArgb)
        val day = java.util.GregorianCalendar(2026, 11, 18, 12, 0).timeInMillis
        again.addDate(day)
        waitFor("the date stamp") { again.state.value.armed != null }
        val style = SignDateStamp.of(again.state.value.armed!!.file)
        assertEquals(SignDateStamp(SignDateFormat.ISO, 0xFF1A3FB8.toInt(), day), style)
        assertTrue(again.place(0, 0.5f, 0.5f, 1.414f))
        // Editable after placing: same day, same place, new format; one Undo step.
        val before = again.state.value.placements.single()
        again.setDateStyle(SignDateFormat.DAY_SHORT_MONTH, 0xFFD32F2F.toInt(), 0)
        waitFor("the restyled date") { again.state.value.placements.single().imageFile != before.imageFile }
        val after = again.state.value.placements.single()
        assertEquals(SignDateStamp(SignDateFormat.DAY_SHORT_MONTH, 0xFFD32F2F.toInt(), day), again.state.value.dateOf(0))
        assertEquals(before.centerX, after.centerX, 0.0001f)
        again.undo()
        assertEquals(before.imageFile, again.state.value.placements.single().imageFile)
    }

    @Test fun theDateFormatsReadAsAskedFor() {
        val day = java.util.GregorianCalendar(2026, 11, 18, 12, 0).timeInMillis
        val en = java.util.Locale.UK
        assertEquals("18/12/2026", SignDateFormat.DAY_MONTH_YEAR.format(day, en))
        assertEquals("18 Dec 2026", SignDateFormat.DAY_SHORT_MONTH.format(day, en))
        assertEquals("2026-12-18", SignDateFormat.ISO.format(day, en))
        assertEquals("Dec 18, 2026", SignDateFormat.SHORT_MONTH_DAY.format(day, en))
        assertEquals(null, SignDateStamp.of(File("stamp_123.png")))
    }

    @Test fun aStampDroppedOverTheTextIndexIsNudgedToTheNearestBlankPlace() {
        // A page with a block of words across its middle (as the text index gives them) and nothing else.
        val words = (0 until 8).map { i -> SignSpots.Word("The tenant agrees to pay", BlankAreaFinder.Area(0.1f, 0.40f + i * 0.03f, 0.9f, 0.42f + i * 0.03f)) }
        val facts = SignStamps.PageFacts(words, emptyList(), null)
        val d = draft()
        d.stamp(page = 0, x = 0.5f, y = 0.5f, facts = facts)
        waitFor("the nudge") { d.state.value.notice != 0 }
        assertEquals(com.example.scanpro.R.string.r6_sign_moved_clear, d.state.value.notice)
        val p = d.state.value.placements.single()
        val aspect = 0.25f // the 400 x 100 signature
        val half = p.widthFraction * aspect / 1.414f / 2f
        val area = BlankAreaFinder.Area(p.centerX - p.widthFraction / 2f, p.centerY - half, p.centerX + p.widthFraction / 2f, p.centerY + half)
        assertFalse("the stamp no longer covers the words: $area", SignSpots.overlaps(area, facts.wordAreas, null))
        assertTrue("moved the short way (up or down), not across the page", kotlin.math.abs(p.centerX - 0.5f) < 0.05f)
        // A stamp dragged onto words is only warned about, and "Move clear" moves it.
        d.beginChange(); d.move(0, 0f, 0.5f - p.centerY, 1.414f); d.endChange()
        d.checkClear(0, 1.414f, facts)
        waitFor("the warning") { d.state.value.notice == com.example.scanpro.R.string.r6_sign_covers_text }
        d.moveClear(0, 1.414f, facts)
        waitFor("the move") { d.state.value.notice == com.example.scanpro.R.string.r6_sign_moved_clear }
    }

    @Test fun aSuggestedPlacePutsTheStampOnTheSignatureLineBesideItsLabel() {
        val words = listOf(SignSpots.Word("Signature:", BlankAreaFinder.Area(0.1f, 0.80f, 0.25f, 0.82f)))
        val line = BlankAreaFinder.Area(0.27f, 0.82f, 0.7f, 0.822f)
        val spot = SignSpots.suggest(words, listOf(line)).single()
        assertEquals(SignSpots.Kind.SIGNATURE, spot.kind)
        val d = draft()
        d.addSaved(signatureFile())
        waitFor("the stamp") { d.state.value.armed != null }
        assertTrue(d.placeAt(spot, 0, 1.414f))
        val p = d.state.value.placements.single()
        assertNotNull(p)
        assertTrue("on the line, right of the label", p.centerX - p.widthFraction / 2f >= 0.25f && p.centerX + p.widthFraction / 2f <= 0.7f + 0.001f)
        val bottom = p.centerY + p.widthFraction * 0.25f / 1.414f / 2f
        assertEquals(0.82f, bottom, 0.01f)
    }
}
