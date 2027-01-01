package com.example.scanpro.feature.viewer

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/**
 * Performance audit 2026-12-22, findings 1, 2, 4 and 8, in the real viewer: the first thing the renderer is asked for is
 * the page the PDF opens on (the remembered one, never page 1 on the way there), quickly and then sharp in one go. The
 * strip's small pictures and the pass that reads every page's size share the same lock and used to be asked for first;
 * they still happen, after it. The viewer also says once that its first page is shown, which a start made for a PDF
 * passes on to Android as "fully drawn".
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi",
    shadows = [RecordingPdfRenderer::class, RecordingPdfPage::class]
)
class ViewerFirstPageOrderTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @get:Rule val folder = TemporaryFolder()

    private var viewerOpen by mutableStateOf(true)
    private var viewerWidth by mutableStateOf(600.dp)

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun reset() = RecordingPdfRenderer.reset()

    @Test
    fun theFirstPageIsDrawnBeforeThumbnailsAndPageSizes() {
        val shown = AtomicInteger()
        val uses = openAndWait(newPdf(), onShown = { shown.incrementAndGet() })
        val first = uses.first()
        assertTrue("the first use of the renderer is a page on screen at full size, was $first of $uses", first.page == 0 && first.width >= 720)
        val firstSizeRead = uses.indexOfFirst { it.width == 0 }
        val firstThumb = uses.indexOfFirst { it.width in 1..THUMB_WIDTH }
        assertTrue("page sizes are read after the first page: $uses", firstSizeRead > 0)
        assertTrue("strip pictures are drawn after the first page: $uses", firstThumb > 0)
        assertEquals("every page's size is still read", (0 until RecordingPdfRenderer.PAGES).toSet(), uses.filter { it.width == 0 }.map { it.page }.toSet())
        rule.waitForIdle()
        assertEquals("the first page is reported once, however many pages are drawn", 1, shown.get())
        val twice = uses.filter { it.quickWidth > 0 }
        assertEquals("only the page the PDF opens on is drawn quickly first: $uses", listOf(0), twice.map { it.page })
        assertTrue("at half the resolution or less, was $twice", twice.single().quickWidth <= twice.single().width / 2)
    }

    /**
     * The page's first effect, made before its width was known, could start with the width in place, draw, and be
     * cancelled a frame later: with a quick picture that takes longer than a frame it was drawn for nothing, and the
     * sharp one queued behind the next page. Opened several times, since which of the two comes first is timing.
     */
    @Test
    fun aSlowPageIsDrawnQuicklyAndThenSharpInOneGo() {
        val file = newPdf()
        ViewerPrefs.setLastPage(ctx, Uri.fromFile(file), 5)
        viewerOpen = false
        show(file, maxWaitMs = 20_000, onShown = {})
        repeat(6) { round ->
            RecordingPdfRenderer.reset()
            RecordingPdfRenderer.drawMs = 60
            viewerOpen = true
            rule.waitForIdle()
            rule.waitUntil(timeoutMillis = 30_000) { restIsDone() }
            val uses = RecordingPdfRenderer.uses.toList()
            val opening = uses.first()
            assertTrue("opened $round: the page is drawn once, quickly and then sharp: $uses", opening.page == 4 && opening.width >= 720 && opening.quickWidth > 0)
            viewerOpen = false
            rule.waitForIdle()
        }
    }

    @Test
    fun aRememberedPageIsDrawnBeforeThumbnailsAndPageSizes() {
        val file = newPdf()
        val remembered = 8
        ViewerPrefs.setLastPage(ctx, Uri.fromFile(file), remembered)
        val uses = openAndWait(file)
        val page = uses.indexOfFirst { it.page == remembered - 1 && it.width >= 720 }
        assertTrue("the remembered page is drawn: $uses", page == 0)
        // Page 7 lies under the top bar, so it is drawn too, but later.
        assertTrue("page 1 is never drawn at full size: $uses", uses.none { it.page < remembered - 2 && it.width >= 720 })
        assertEquals("the remembered page has the quick picture: $uses", listOf(remembered - 1), uses.filter { it.quickWidth > 0 }.map { it.page })
        assertTrue("page sizes are read after it: $uses", uses.indexOfFirst { it.width == 0 } > page)
        assertTrue("strip pictures are drawn after it: $uses", uses.indexOfFirst { it.width in 1..THUMB_WIDTH } > page)
        rule.waitForIdle()
        assertTrue("the bar names it", shows(hasText(ctx.getString(R.string.viewer_page_of, remembered, RecordingPdfRenderer.PAGES))))
        // Long enough for the page on screen to be written down as the place to come back to.
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
        assertEquals("and it is still the place to come back to", remembered, ViewerPrefs.lastPage(ctx, Uri.fromFile(file)))
    }

    @Test
    fun aRememberedPageDeepInALongPdfIsTheFirstDrawn() {
        RecordingPdfRenderer.pages = 500
        val file = newPdf()
        ViewerPrefs.setLastPage(ctx, Uri.fromFile(file), 400)
        val uses = openAndWait(file)
        assertTrue("page 400 first, was ${uses.first()}", uses.first().page == 399 && uses.first().width >= 720)
        assertTrue("no page before it at full size", uses.none { it.page < 398 && it.width >= 720 })
    }

    @Test
    fun aRememberedPageTheFileNoLongerHasOpensPageOne() {
        val file = newPdf()
        ViewerPrefs.setLastPage(ctx, Uri.fromFile(file), 40)
        val uses = openAndWait(file)
        assertTrue("page 1 is drawn: $uses", uses.any { it.page == 0 && it.width >= 720 })
        rule.waitForIdle()
        assertTrue(shows(hasText(ctx.getString(R.string.viewer_page_of, 1, RecordingPdfRenderer.PAGES))))
    }

    @Test
    fun aOnePagePdfIsDrawnAndReported() {
        RecordingPdfRenderer.pages = 1
        val shown = AtomicInteger()
        val uses = openAndWait(newPdf(), onShown = { shown.incrementAndGet() })
        assertEquals("drawn once, quickly and then sharp, before its size is read: $uses", listOf(true, false), uses.map { it.quickWidth > 0 })
        rule.waitForIdle()
        assertEquals(1, shown.get())
    }

    @Test
    fun aPageWhoseSharpPictureFailsKeepsTheQuickOneAndHoldsNothingBack() {
        RecordingPdfRenderer.failingPage = 0
        val shown = AtomicInteger()
        openAndWait(newPdf(), onShown = { shown.incrementAndGet() })
        rule.waitForIdle()
        assertEquals(1, shown.get())
        val page = hasContentDescription(ctx.getString(R.string.viewer_page_of, 1, RecordingPdfRenderer.PAGES)) and
            hasAnyAncestor(hasTestTag(VIEWER_PAGES_TAG))
        assertTrue("the quick picture stays on the page", shows(page))

        // Turned: the page is drawn again at another width, which fails too, and must not leave it blank.
        val before = RecordingPdfRenderer.failures.get()
        rule.runOnIdle { viewerWidth = 300.dp }
        // Composed with the new width first: the wait below does not look at the screen, so nothing else would do it.
        rule.waitForIdle()
        rule.waitUntil(timeoutMillis = 30_000) { RecordingPdfRenderer.failures.get() > before }
        rule.waitForIdle()
        assertTrue("and after the phone is turned", shows(page))
    }

    /**
     * The unlocked copy of a protected PDF starts at the remembered page too. Here one with restrictions only: the
     * password dialog takes the same way, but a text field in a dialog never goes idle under Robolectric.
     */
    @Test
    fun aRestrictedPdfOpensAtItsRememberedPageAndLeavesNoUnlockedCopy() {
        val file = newPdf(ownerPassword = "secret")
        RecordingPdfRenderer.refusals.set(1)
        ViewerPrefs.setLastPage(ctx, Uri.fromFile(file), 5)
        val uses = openAndWait(file)
        assertTrue("page 5 first: $uses", uses.first().page == 4 && uses.first().width >= 720)
        fun copies() = ctx.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("view_") }
        assertTrue("shown from an unlocked copy", copies().isNotEmpty())
        rule.runOnIdle { viewerOpen = false }
        rule.waitForIdle()
        assertEquals("which goes when the viewer closes", emptyList<File>(), copies())
    }

    @Test
    fun aSecondPageCountsWhenTheTopOneWasScrolledAway() {
        val gate = FirstPageGate()
        var shown = 0
        gate.drawn(atTop = false, sharp = true) { shown++ }
        assertFalse("one page lower down does not count", gate.isOpen)
        assertEquals(0, shown)
        gate.drawn(atTop = false, sharp = true) { shown++ }
        assertTrue(gate.isOpen)
        assertEquals(1, shown)
    }

    @Test
    fun theQuickPictureIsReportedButTheRestWaitsForTheSharpOne() {
        val gate = FirstPageGate()
        var shown = 0
        gate.drawn(atTop = true, sharp = false) { shown++ }
        assertEquals(1, shown)
        assertFalse(gate.isOpen)
        gate.drawn(atTop = true, sharp = true) { shown++ }
        assertEquals("reported once", 1, shown)
        assertTrue(gate.isOpen)
    }

    @Test
    fun theOtherPagesAskOnceTheTopOneHasTheRendererOrOneIsScrolledToTheTop() = runBlocking {
        val gate = FirstPageGate()
        gate.awaitTurn { true }
        val below = async { gate.awaitTurn { false } }
        yield()
        assertFalse("the page below waits", below.isCompleted)
        gate.drawingStarted()
        below.await()
        assertFalse("the strip still waits for the sharp page", gate.isOpen)
        val scrolled = FirstPageGate()
        var top by mutableStateOf(false)
        val next = async { scrolled.awaitTurn { top } }
        yield()
        top = true
        Snapshot.sendApplyNotifications()
        next.await()
    }

    @Test
    fun oneWaitThatGivesUpOpensTheGateForAll() = runBlocking {
        val gate = FirstPageGate()
        val started = CompletableDeferred<Unit>()
        val patient = async { started.complete(Unit); gate.await(60_000) }
        started.await()
        gate.await(1)
        patient.await()
        assertTrue(gate.isOpen)
    }

    @Test
    fun theRestGoesAheadWhenTheFirstPageTakesTooLong() {
        // No wait at all stands for a first page that never comes: thumbnails and sizes are still asked for.
        val uses = openAndWait(newPdf(), maxWaitMs = 0)
        assertEquals((0 until RecordingPdfRenderer.PAGES).toSet(), uses.filter { it.width == 0 }.map { it.page }.toSet())
    }

    /** A real file for the viewer to open; what it shows comes from [RecordingPdfRenderer]. */
    private fun newPdf(ownerPassword: String? = null): File {
        PDFBoxResourceLoader.init(ctx)
        return folder.newFile("long.pdf").also { file ->
            PDDocument().use { doc ->
                doc.addPage(PDPage())
                if (ownerPassword != null) doc.protect(StandardProtectionPolicy(ownerPassword, "", AccessPermission()))
                doc.save(file)
            }
        }
    }

    private fun shows(matcher: SemanticsMatcher) = rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /** Every page's size has been read (a page asked for twice counts once), and the strip (which a single page has not) has at least one small picture. */
    private fun restIsDone(): Boolean {
        val uses = RecordingPdfRenderer.uses.toList()
        return uses.filter { it.width == 0 }.distinctBy { it.page }.size >= RecordingPdfRenderer.pages &&
            (RecordingPdfRenderer.pages == 1 || uses.any { it.width in 1..THUMB_WIDTH })
    }

    /**
     * Opens [file] in the real viewer and returns what the renderer was used for, in order, once the later work has
     * happened too: every page's size read, and at least one small picture for the strip. The wait for the first page
     * is as long as the test's own, so a slow machine cannot change the order.
     */
    private fun openAndWait(file: File, maxWaitMs: Long = 20_000, onShown: () -> Unit = {}): List<PageUse> {
        show(file, maxWaitMs, onShown)
        rule.waitUntil(timeoutMillis = 30_000) { restIsDone() }
        return RecordingPdfRenderer.uses.toList()
    }

    private fun show(file: File, maxWaitMs: Long, onShown: () -> Unit) {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                if (viewerOpen) Box(Modifier.widthIn(max = viewerWidth)) { PdfViewerScreen(
                    title = "long.pdf", pdfUri = Uri.fromFile(file), onBack = {}, onShare = {},
                    onFirstPageShown = onShown, firstPageMaxWaitMs = maxWaitMs
                ) }
            }
        }
    }

    private companion object {
        /** The strip asks for pictures 96 px wide. */
        const val THUMB_WIDTH = 96
    }
}

/**
 * One use of the renderer: [page] opened and drawn [width] px wide, or only measured ([width] 0). [quickWidth] is the
 * width of the picture drawn before that one while the page stayed open, 0 when there was only one.
 */
data class PageUse(val page: Int, val width: Int, val quickWidth: Int = 0)

/** A system PDF renderer with [pages] A4 pages ([PAGES] unless a test says otherwise) that notes, in order, what each opened page was used for. */
@Suppress("unused")
@Implements(PdfRenderer::class)
class RecordingPdfRenderer {
    /** The test this renderer was opened in. */
    private val run = current

    @Implementation
    protected fun __constructor__(input: ParcelFileDescriptor) {
        if (refusals.getAndUpdate { maxOf(0, it - 1) } > 0) throw SecurityException("password required")
    }

    @Implementation
    protected fun getPageCount(): Int = pages

    @Implementation
    protected fun openPage(index: Int): PdfRenderer.Page {
        val page = Shadow.newInstanceOf(PdfRenderer.Page::class.java)
        Shadow.extract<RecordingPdfPage>(page).also { it.pageIndex = index; it.run = run }
        return page
    }

    @Implementation
    protected fun close() = Unit

    /**
     * What one test's renderers were used for. A viewer an earlier test closed may still be drawing a page; it writes to
     * the record of its own test, not to the next one's.
     */
    class Run {
        val uses = CopyOnWriteArrayList<PageUse>()
        val drawn = CopyOnWriteArrayList<Int>()
        val failures = AtomicInteger()
    }

    companion object {
        const val PAGES = 12
        @Volatile private var current = Run()
        val uses get() = current.uses

        /** Every width drawn, noted as it is drawn: [uses] is only written once the page is closed, after the quick picture. */
        val drawn get() = current.drawn
        @Volatile var pages = PAGES

        /** How long drawing one picture takes. */
        @Volatile var drawMs = 0L

        /** A page that runs out of memory when it is drawn at full size, or -1. */
        @Volatile var failingPage = -1

        /** How many more times opening a file is refused, as the system does for a protected one. */
        val refusals = AtomicInteger()

        /** How often [failingPage] ran out of memory. */
        val failures get() = current.failures

        fun reset() {
            current = Run()
            pages = PAGES
            drawMs = 0
            failingPage = -1
            refusals.set(0)
        }
    }
}

@Suppress("unused")
@Implements(PdfRenderer.Page::class)
class RecordingPdfPage {
    var pageIndex = 0
    lateinit var run: RecordingPdfRenderer.Run
    private val drawnWidths = mutableListOf<Int>()

    @Implementation
    protected fun getIndex(): Int = pageIndex

    @Implementation
    protected fun getWidth(): Int = 595

    @Implementation
    protected fun getHeight(): Int = 842

    @Implementation
    protected fun render(destination: Bitmap, destClip: Rect?, transform: Matrix?, renderMode: Int) {
        if (pageIndex == RecordingPdfRenderer.failingPage && destination.width >= 720) {
            run.failures.incrementAndGet()
            throw OutOfMemoryError("test")
        }
        if (RecordingPdfRenderer.drawMs > 0) Thread.sleep(RecordingPdfRenderer.drawMs)
        drawnWidths += destination.width
        run.drawn += destination.width
    }

    /** Noted when the page is closed, which the viewer does inside its render lock: the order here is the lock's order. */
    @Implementation
    protected fun close() {
        run.uses += PageUse(pageIndex, drawnWidths.lastOrNull() ?: 0, if (drawnWidths.size > 1) drawnWidths.first() else 0)
    }
}
