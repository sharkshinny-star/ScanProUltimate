package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import com.example.scanpro.data.FileRecycleBin
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.tools.SAVE_SHEET_NEW_TAG
import com.example.scanpro.feature.tools.SAVE_SHEET_REPLACE_TAG
import com.example.scanpro.feature.tools.SAVE_SHEET_SAVE_TAG
import com.example.scanpro.feature.tools.SaveRequest
import com.example.scanpro.feature.tools.SaveSheetContent
import com.example.scanpro.feature.tools.SaveSheetMemory
import com.example.scanpro.feature.tools.SaveTarget
import androidx.compose.ui.test.performClick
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
        val saver = ViewerMarkupSaver(ctx, { it.also(kept::add) })

        val copy = saver.saveAsCopy(Uri.fromFile(original), "report marked up", markup.toAnnotations { 612f to 792f }, flatten = false, author = "ScanPro")

        assertEquals("report marked up.pdf", copy.name)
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
        val results = ToolResultsStore(ctx).apply { dirProvider = { folder.root.resolve("made_with_tools") } }
        val saver = ViewerMarkupSaver(ctx, results::keep)

        val safety = saver.saveOver(Uri.fromFile(original), "report", markup.toAnnotations { 612f to 792f }, flatten = false, author = "ScanPro")

        assertArrayEquals("the version before is kept", before, safety!!.readBytes())
        PDDocument.load(original).use { assertEquals(listOf("Ink"), it.getPage(1).annotations.map { a -> a.subtype }) }
    }

    /** On a full phone the version before can only stay in the cache, which is emptied after a day: then nothing is written over. */
    @Test
    fun theOriginalIsNotTouchedWhenTheVersionBeforeCannotBeKept() = runBlocking {
        val original = threePagePdf()
        val before = original.readBytes()
        val markup = ViewerMarkup()
        markup.add(markup.newStroke(1, listOf(0.2f, 0.2f, 0.6f, 0.6f, 0.8f, 0.3f)))
        val saver = ViewerMarkupSaver(ctx, keep = { it })

        val failed = runCatching {
            saver.saveOver(Uri.fromFile(original), "report", markup.toAnnotations { 612f to 792f }, flatten = false, author = "ScanPro")
        }

        assertTrue("the save must say it failed", failed.isFailure)
        assertArrayEquals("the original is as it was", before, original.readBytes())
    }

    @Test
    fun replaceKeepsAnExactRecycleBinCopyAndRestoreBringsTheOldBytesBack() = runBlocking {
        val original = threePagePdf()
        val before = original.readBytes()
        val bin = FileRecycleBin({ folder.root.resolve("bin") }, System::currentTimeMillis)
        val kept = mutableListOf<File>()
        val results = ToolResultsStore(ctx).apply { dirProvider = { folder.root.resolve("made_with_tools") } }
        // keep-2: the version before is already in Made with tools, whole, while the original is still untouched.
        val keep = { file: File ->
            assertArrayEquals("kept before the original is written", before, original.readBytes())
            results.keep(file).also(kept::add)
        }
        val saver = ViewerMarkupSaver(ctx, keep, bin, results::refresh)
        val markup = ViewerMarkup()
        markup.add(markup.newStroke(0, listOf(0.2f, 0.2f, 0.6f, 0.6f, 0.8f, 0.3f)))

        saver.saveOver(Uri.fromFile(original), "report", markup.toAnnotations { 612f to 792f }, flatten = false, author = "ScanPro")

        assertEquals("report (before markup).pdf", kept.single().name)
        assertFalse("it has moved on to the Recycle bin", kept.single().exists())
        assertTrue("and is not listed in Made with tools too", results.items.value.isEmpty())
        val entry = bin.refresh().single()
        assertEquals("report.pdf", entry.name)
        assertArrayEquals("the Recycle bin holds the old bytes exactly", before, entry.file.readBytes())
        val edited = original.readBytes()
        assertFalse(edited.contentEquals(before))
        PDDocument.load(original).use { assertEquals(listOf("Ink"), it.getPage(0).annotations.map { a -> a.subtype }) }

        val outcome = bin.restore(entry, { original.inputStream() }, { original.outputStream() })

        assertEquals(FileRecycleBin.Restore.RESTORED, outcome)
        assertArrayEquals("restore brings the old bytes back", before, original.readBytes())
        assertArrayEquals("the marked-up version is kept in its place", edited, bin.refresh().single().file.readBytes())
    }

    @Test
    fun saveSheetChoiceWritesTheNamedNewFile() {
        var request: SaveRequest? = null
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                SaveSheetContent(SAVE_FAMILY_VIEWER_MARKUP, "report marked up", canReplace = false, onSave = { request = it })
            }
        }
        rule.onNodeWithTag(SAVE_SHEET_SAVE_TAG).performClick()
        rule.runOnIdle { assertEquals(SaveRequest(SaveTarget.NEW_FILE, "report marked up", null, null), request) }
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
    fun replaceIsHiddenWhenTheSourceIsReadOnly() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                SaveSheetContent(SAVE_FAMILY_VIEWER_MARKUP, "report marked up", canReplace = false, onSave = {})
            }
        }
        rule.onNodeWithTag(SAVE_SHEET_NEW_TAG).assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithTagCount(SAVE_SHEET_REPLACE_TAG))
    }

    @Test
    fun theLastSaveChoiceIsRememberedPerFamily() {
        assertEquals(SaveTarget.NEW_FILE, SaveSheetMemory.target(ctx, SAVE_FAMILY_VIEWER_MARKUP))
        SaveSheetMemory.remember(ctx, SAVE_FAMILY_VIEWER_MARKUP, SaveRequest(SaveTarget.REPLACE_ORIGINAL, "x", null, null))
        assertEquals(SaveTarget.REPLACE_ORIGINAL, SaveSheetMemory.target(ctx, SAVE_FAMILY_VIEWER_MARKUP))
        assertEquals("another family keeps its own", SaveTarget.NEW_FILE, SaveSheetMemory.target(ctx, "edit_pdf"))
        var request: SaveRequest? = null
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                SaveSheetContent(SAVE_FAMILY_VIEWER_MARKUP, "report", canReplace = true, onSave = { request = it })
            }
        }
        rule.onNodeWithTag(SAVE_SHEET_SAVE_TAG).performClick()
        rule.runOnIdle { assertEquals(SaveTarget.REPLACE_ORIGINAL, request?.target) }
        val uri = Uri.parse("content://x/y")
        assertEquals(0, ViewerPrefs.lastPage(ctx, uri))
        ViewerPrefs.setLastPage(ctx, uri, 7)
        assertEquals(7, ViewerPrefs.lastPage(ctx, uri))
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String): Int =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
}
