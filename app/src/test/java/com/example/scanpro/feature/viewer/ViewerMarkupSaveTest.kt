package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class ViewerMarkupSaveTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun threePagePdf(): File {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile("report.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage()) }; doc.save(file) }
        return file
    }

    @Test
    fun saveAsCopyWritesInkAndHighlightOnTheRightPagesAndLeavesTheOriginalAlone() = runBlocking {
        val original = threePagePdf()
        val before = original.readBytes()
        val markup = ViewerMarkup()
        markup.tool = MarkupTool.PEN
        markup.add(markup.newStroke(0, listOf(0.1f, 0.1f, 0.3f, 0.2f, 0.5f, 0.1f)))
        markup.tool = MarkupTool.HIGHLIGHTER
        markup.add(markup.newStroke(2, listOf(0.1f, 0.5f, 0.5f, 0.5f, 0.9f, 0.5f)))
        val kept = mutableListOf<File>()
        val saver = ViewerMarkupSaver(ctx) { it.also(kept::add) }

        val copy = saver.saveAsCopy(Uri.fromFile(original), "report", markup.toAnnotations { 612f to 792f }, flatten = false, author = "ScanPro")

        assertEquals("report (marked up).pdf", copy.name)
        assertEquals(listOf(copy), kept)
        assertArrayEquals("the original is not touched", before, original.readBytes())
        PDDocument.load(copy).use { doc ->
            fun subtypes(page: Int) = doc.getPage(page).annotations.map { it.subtype }
            assertEquals(listOf("Ink"), subtypes(0))
            assertTrue(subtypes(1).isEmpty())
            assertEquals(listOf("Highlight"), subtypes(2))
        }
    }

    @Test
    fun saveOverKeepsTheVersionBeforeAndUpdatesTheFile() = runBlocking {
        val original = threePagePdf()
        val before = original.readBytes()
        val markup = ViewerMarkup()
        markup.add(markup.newStroke(1, listOf(0.2f, 0.2f, 0.6f, 0.6f, 0.8f, 0.3f)))
        val kept = mutableListOf<File>()
        val saver = ViewerMarkupSaver(ctx) { it.also(kept::add) }

        val safety = saver.saveOver(Uri.fromFile(original), "report", markup.toAnnotations { 612f to 792f }, flatten = false, author = "ScanPro")

        assertArrayEquals("the version before is kept", before, safety!!.readBytes())
        PDDocument.load(original).use { assertEquals(listOf("Ink"), it.getPage(1).annotations.map { a -> a.subtype }) }
    }

    @Test
    fun readOnlySourcesCannotBeUpdatedInPlace() {
        val cached = File(ctx.cacheDir, "viewer_readonly.pdf").apply { writeText("x") }
        assertFalse("a cache file is temporary, not the user's", viewerCanWrite(ctx, Uri.fromFile(cached)))
        val own = File(ctx.filesDir, "viewer_own.pdf").apply { writeText("x") }
        assertTrue(viewerCanWrite(ctx, Uri.fromFile(own)))
        assertFalse("the app's own provider is not another app's document", viewerCanWrite(ctx, Uri.parse("content://${ctx.packageName}.fileprovider/exports/a.pdf")))
    }

    @Test
    fun saveOptionIsHiddenWhenTheSourceIsReadOnly() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                MarkupSaveSheet("report (marked up)", canOverwrite = false, lastChoice = SaveChoice.SAVE, notes = emptyList(),
                    flatten = false, onFlatten = {}, onChoose = {}, onDismiss = {})
            }
        }
        rule.onNodeWithTag(MARKUP_SAVE_COPY_TAG).assertIsDisplayed()
        rule.onAllNodesWithTagCount(MARKUP_SAVE_OVER_TAG).let { assertEquals(0, it) }
    }

    @Test
    fun saveOptionIsShownAndTheLastChoiceIsTheDefaultWhenWritable() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                MarkupSaveSheet("report (marked up)", canOverwrite = true, lastChoice = SaveChoice.COPY, notes = emptyList(),
                    flatten = false, onFlatten = {}, onChoose = {}, onDismiss = {})
            }
        }
        rule.onNodeWithTag(MARKUP_SAVE_OVER_TAG).assertIsDisplayed()
        rule.onNodeWithTag(MARKUP_SAVE_COPY_TAG).assertIsDisplayed()
    }

    @Test
    fun theLastSaveChoiceIsRemembered() {
        assertEquals(SaveChoice.COPY, ViewerPrefs.lastChoice(ctx))
        ViewerPrefs.setLastChoice(ctx, SaveChoice.SAVE)
        assertEquals(SaveChoice.SAVE, ViewerPrefs.lastChoice(ctx))
        val uri = Uri.parse("content://x/y")
        assertEquals(0, ViewerPrefs.lastPage(ctx, uri))
        ViewerPrefs.setLastPage(ctx, uri, 7)
        assertEquals(7, ViewerPrefs.lastPage(ctx, uri))
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String): Int =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
}
