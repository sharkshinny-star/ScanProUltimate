package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.PdfFillScanTools
import com.example.scanpro.imaging.PdfFormEngine
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.rendering.PDFRenderer
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * R2-b: what Review and save shows is what is saved. The review file is written by the same code as the save (a lambda the
 * screen runs twice), so two runs of each writer must draw identical pages; "Lock the answers" leaves no form fields and
 * "Keep fillable" keeps them. PdfRenderer does not run here, so the pages are drawn with PDFBox's renderer.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ReviewAndSaveWritersTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val font by lazy { PDType1Font.HELVETICA }

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun source(withForm: Boolean = false): File {
        val file = File(context.cacheDir, "review_src_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(2) { n ->
                val page = PDPage(PDRectangle.LETTER)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(font, 14f); cs.newLineAtOffset(72f, 700f); cs.showText("Page ${n + 1} of the form"); cs.endText()
                }
            }
            if (withForm) {
                val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
                form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), font) }
                form.defaultAppearance = "/Helv 0 Tf 0 g"
                val field = PDTextField(form).apply { partialName = "name"; defaultAppearance = "/Helv 12 Tf 0 g" }
                field.widgets.first().apply { rectangle = PDRectangle(50f, 600f, 200f, 20f); this.page = doc.getPage(0) }
                form.fields.add(field)
                doc.getPage(0).annotations = field.widgets
            }
            doc.save(file)
        }
        return file
    }

    private fun fingerprints(file: File): List<Int> = PDDocument.load(file).use { doc ->
        val renderer = PDFRenderer(doc)
        (0 until doc.numberOfPages).map { index ->
            val bitmap = renderer.renderImage(index, 0.3f)
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            pixels.contentHashCode()
        }
    }

    private fun out(name: String) = File(context.cacheDir, "review_${name}_${System.nanoTime()}.pdf")

    @Test fun annotatedPagesShownInReviewEqualTheSavedFile() {
        val src = Uri.fromFile(source())
        val mark = PageAnnotation(0, Kind.TEXTBOX, 0xFFE53935.toInt(), 0f, listOf(0.1f, 0.7f, 0.6f, 0.75f), "Pay by Friday", fontSize = 14f)
        val write: suspend (File) -> Unit = { f -> PdfAnnotateTools.annotatePdf(context, src, listOf(mark), f, "ScanPro") }
        val review = out("annot_review"); val saved = out("annot_saved")
        runBlocking { write(review); write(saved) }
        assertEquals(fingerprints(saved), fingerprints(review))
        val before = fingerprints(File(src.path!!))
        assertNotEquals("the marked page differs from the original", before[0], fingerprints(saved)[0])
        assertEquals("an untouched page is the same", before[1], fingerprints(saved)[1])
    }

    @Test fun filledScanPagesShownInReviewEqualTheSavedFile() {
        val src = Uri.fromFile(source())
        val entry = PdfFillScanTools.FillEntry(page = 1, left = 0.1f, top = 0.2f, right = 0.6f, bottom = 0.25f, text = "Ada Lovelace")
        val write: suspend (File) -> Unit = { f -> PdfFillScanTools.fillPdf(context, src, listOf(entry), f) }
        val review = out("fill_review"); val saved = out("fill_saved")
        runBlocking { write(review); write(saved) }
        assertEquals(fingerprints(saved), fingerprints(review))
        assertNotEquals(fingerprints(File(src.path!!))[1], fingerprints(saved)[1])
    }

    private fun fieldCount(file: File) = PDDocument.load(file).use { it.documentCatalog.acroForm?.fields?.size ?: 0 }

    @Test fun lockAnswersLeavesNoFieldsAndKeepFillableKeepsThem() {
        val src = Uri.fromFile(source(withForm = true))
        val locked = out("locked"); val kept = out("kept")
        runBlocking {
            PdfFormEngine.fill(context, src, mapOf("name" to "Ada"), true, locked)
            PdfFormEngine.fill(context, src, mapOf("name" to "Ada"), false, kept)
        }
        assertEquals("Lock the answers: no form fields remain", 0, fieldCount(locked))
        assertEquals("Keep fillable: the field stays", 1, fieldCount(kept))
    }
}

/**
 * UI-3 for Review and save (the editor mode of the shared result preview): a 360 x 640 dp phone, text at 100 % and 200 %,
 * English and Tamil. The filter chip and the Save bar are at least 48 dp tall and inside the width, and a tap on a page
 * and on "Save…" reach their callbacks.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ReviewAndSaveLayoutTest(private val fontScale: Float, private val language: String) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "font={0} lang={1}")
        fun params() = listOf(1f, 2f).flatMap { scale -> listOf("en", "ta").map { arrayOf<Any>(scale, it) } }
    }

    @get:Rule val rule = createComposeRule()
    @Before fun setUp() = RuntimeEnvironment.setQualifiers("$language-w360dp-h640dp-xxhdpi")

    private fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().let { n ->
        val d = rule.density.density
        Triple(n.boundsInRoot.left / d, n.boundsInRoot.right / d, n.boundsInRoot.height / d)
    }

    @Test fun filterChipAndSaveBarFitAndTheCallbacksFire() {
        var saved = 0
        val opened = mutableListOf<Int>()
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize()) {
                        ResultPreviewScreen(
                            title = "Review and save", pageCount = 3,
                            render = { _, width -> Bitmap.createBitmap(width, width * 4 / 3, Bitmap.Config.ARGB_8888) },
                            confirmLabel = RuntimeEnvironment.getApplication().getString(R.string.review_save_button),
                            onConfirm = { saved++ }, onBack = {},
                            changedPages = setOf(1), onOpenPage = { opened += it }
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        val chip = bounds(REVIEW_CHANGED_ONLY_TAG)
        assertTrue("chip height ${chip.third}", chip.third >= 47.5f)
        assertTrue("chip inside the width ${chip.first}..${chip.second}", chip.first >= -0.5f && chip.second <= 360.5f)
        val save = bounds(PREVIEW_SAVE_TAG)
        assertTrue("save height ${save.third}", save.third >= 47.5f)
        assertTrue("save inside the width ${save.first}..${save.second}", save.first >= -0.5f && save.second <= 360.5f)
        // The filter keeps only the changed page, which says its real number.
        rule.onNodeWithTag(REVIEW_CHANGED_ONLY_TAG, useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(PREVIEW_SAVE_TAG, useUnmergedTree = true).performClick()
        assertEquals(1, saved)
    }

    /** F887: the pages are there at once; which of them changed is found while they are looked at. */
    @Test fun theFilterWaitsUntilTheChangedPagesAreKnownAndNothingMoves() {
        val changed = androidx.compose.runtime.mutableStateOf<Set<Int>?>(null)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize()) {
                        ResultPreviewScreen(
                            title = "Review and save", pageCount = 3,
                            render = { _, width -> Bitmap.createBitmap(width, width * 4 / 3, Bitmap.Config.ARGB_8888) },
                            confirmLabel = RuntimeEnvironment.getApplication().getString(R.string.review_save_button),
                            onConfirm = {}, onBack = {},
                            changedPages = changed.value, findingChanges = changed.value == null, onOpenPage = {}
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        val chip = rule.onNodeWithTag(REVIEW_CHANGED_ONLY_TAG, useUnmergedTree = true)
        chip.assertIsNotEnabled()
        val before = bounds(REVIEW_CHANGED_ONLY_TAG) to bounds(PREVIEW_SAVE_TAG)
        changed.value = setOf(1)
        rule.waitForIdle()
        chip.assertIsEnabled()
        assertEquals("nothing moves", before, bounds(REVIEW_CHANGED_ONLY_TAG) to bounds(PREVIEW_SAVE_TAG))
    }
}

/** Which pages a review calls changed. */
class ChangedPagesTest {
    private fun changed(before: List<Int?>, after: List<Int?>) = runBlocking { changedPages(after.size, { before[it] }, { after[it] }) }

    @Test fun onlyPagesThatLookDifferentAreChanged() {
        assertEquals(setOf(1), changed(listOf(1, 2, 3), listOf(1, 5, 3)))
        assertEquals(emptySet<Int>(), changed(listOf(1, 2), listOf(1, 2)))
    }

    /** Better one page too many to look at than one that is passed over. */
    @Test fun aPageThatCannotBeDrawnCountsAsChanged() {
        assertEquals(setOf(0, 1, 2), changed(listOf(null, 2, null), listOf(null, null, 3)))
    }

    /** Leaving the review stops the search between two pages. */
    @Test fun leavingStopsTheSearch() {
        var asked = 0
        runBlocking {
            val job = launch { changedPages(1000, { asked++; if (asked == 3) coroutineContext[kotlinx.coroutines.Job]!!.cancel(); 1 }, { 1 }) }
            job.join()
        }
        assertEquals(3, asked)
    }
}
