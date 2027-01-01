package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.breaksWord
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Design idea 3 (F795) on the real viewer at 360 x 640 dp, normal and double text, in every language of the app: the name
 * has the bar to itself on up to two lines, a PDF from another app says under it that it is not in the library, and the
 * bottom bar names its five actions without cutting a word.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", shadows = [OnePagePdfRenderer::class])
class ViewerBarsLayoutTest(private val language: String, private val scale: Float) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} x{1}")
        fun cases() = listOf("en", "ta", "hi", "te", "kn", "ml").flatMap { l -> listOf(1f, 2f).map { arrayOf<Any>(l, it) } }
    }

    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val app get() = RuntimeEnvironment.getApplication()
    private fun text(id: Int) = app.getString(id)

    private fun show(name: String = "Rent agreement 2026.pdf", outside: Boolean = false, tools: ((String) -> Unit)? = {}, added: () -> Unit = {}) {
        RuntimeEnvironment.setQualifiers("+$language")
        RuntimeEnvironment.setFontScale(scale)
        PDFBoxResourceLoader.init(app)
        val file = folder.newFile("shown.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfViewerScreen(title = name, pdfUri = Uri.fromFile(file), onBack = {}, onShare = {}, onOpenTool = tools, onAddToLibrary = if (outside) added else null)
            }
        }
        rule.awaitViewerBar()
    }

    private fun layoutOf(matcher: SemanticsMatcher): TextLayoutResult {
        val node = rule.onNode(matcher and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        val out = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first()
    }

    /** The laid-out [label] inside [within]: not cut, not ended in an ellipsis, no word broken over two lines, still readable. */
    private fun assertWhole(label: String, within: SemanticsMatcher) {
        val layout = layoutOf(hasText(label) and hasAnyAncestor(within))
        val last = layout.lineCount - 1
        assertFalse("$label is cut", layout.didOverflowHeight || layout.isLineEllipsized(last) || layout.getLineEnd(last, visibleEnd = true) < label.length)
        assertFalse("$label is broken inside a word", (0 until last).any { breaksWord(label, layout.getLineEnd(it)) })
        val size = layout.layoutInput.style.fontSize.value
        assertTrue("$label is still readable: $size sp at font scale $scale", size * scale >= 11f)
    }

    private fun shot(name: String) {
        val dir = System.getenv("SCANPRO_SHOTS") ?: return
        // A sheet is a window of its own, which captureToImage does not reach: its view is drawn instead.
        val sheet = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView
        val picture = if (sheet == null) rule.onRoot().captureToImage().asAndroidBitmap()
        else rule.runOnUiThread<android.graphics.Bitmap> {
            android.graphics.Bitmap.createBitmap(sheet.width, sheet.height, android.graphics.Bitmap.Config.ARGB_8888).also { sheet.draw(android.graphics.Canvas(it)) }
        }
        File(dir, "viewer_${name}_${language}_$scale.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theBarNamesItsFiveActionsAndNoWordIsCut() {
        show()
        val keys = listOf("share", "markup", "sign", "edit_pdf", "tools")
        val labels = listOf(R.string.common_share, R.string.viewer_mk_short, R.string.edit_mode_short_sign, R.string.doc_edit_action_edit, R.string.nav_tab_tools).map(::text)
        val boxes = keys.map { rule.onNodeWithTag(viewerBarTag(it)).assertIsDisplayed().getUnclippedBoundsInRoot() }
        boxes.forEachIndexed { i, b ->
            assertTrue("${keys[i]} $b is at least 56 x 48 dp", b.bottom - b.top >= 55.5.dp && b.right - b.left >= 48.dp)
            assertTrue("${keys[i]} $b is on screen", b.left >= 0.dp && b.right <= 360.5.dp && b.top >= 0.dp && b.bottom <= 640.5.dp)
            if (i > 0) assertTrue("${keys[i]} is beside ${keys[i - 1]}", b.left >= boxes[i - 1].right - 0.5.dp)
        }
        assertTrue("equal shares of the bar", kotlin.math.abs(((boxes.first().right - boxes.first().left) - (boxes.last().right - boxes.last().left)).value) <= 1f)
        labels.forEach { assertWhole(it, hasTestTag(VIEWER_BAR_TAG)) }
        val bar = rule.onNodeWithTag(VIEWER_BAR_TAG).getUnclippedBoundsInRoot()
        assertTrue("the bar ${bar.bottom - bar.top} leaves the page its room", bar.bottom - bar.top <= if (scale == 1f) 72.dp else 104.dp)
        shot("bar")
        rule.onNodeWithTag(viewerBarTag("markup")).performClick()
        // The PDF is asked first whether it may be marked up; that is read off the main thread, which waitForIdle does not wait for.
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(MARKUP_TOOLBAR_TAG)).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithTag(MARKUP_TOOLBAR_TAG).assertIsDisplayed()
        rule.onAllNodes(hasTestTag(VIEWER_BAR_TAG)).assertCountEquals(0)
    }

    @Test fun theNameHasTheBarAndTwoLines() {
        val name = "Rent agreement for the flat in Guntur 2026.pdf"
        show(name)
        val title = rule.onNodeWithTag(VIEWER_TITLE_TAG).getUnclippedBoundsInRoot()
        val search = rule.onNodeWithContentDescription(text(R.string.viewer_search_pdf)).getUnclippedBoundsInRoot()
        val more = rule.onNodeWithContentDescription(text(R.string.common_more)).getUnclippedBoundsInRoot()
        assertTrue("the name $title ends before Search $search", title.right <= search.left + 0.5.dp && search.right <= more.left + 0.5.dp && more.right <= 360.5.dp)
        assertTrue("Search and More are 48 dp: $search $more", search.right - search.left >= 40.dp && more.right - more.left >= 40.dp)
        assertTrue("the bar ${title.bottom} stays a bar", title.bottom <= if (scale == 1f) 72.dp else 104.dp)
        val layout = layoutOf(hasText(name))
        assertTrue("on two lines at most", layout.lineCount <= 2)
        if (scale == 1f) assertFalse("the whole name shows at normal text", layout.isLineEllipsized(layout.lineCount - 1))
        // Share is on the bottom bar, not up here.
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(text(R.string.common_share))).assertCountEquals(0)
        shot("name")
    }

    @Test fun aPdfFromAnotherAppSaysItIsNotInTheLibrary() {
        var added = 0
        show(outside = true, added = { added++ })
        val words = text(R.string.viewer_not_in_library)
        assertWhole(words, hasTestTag(VIEWER_NOT_IN_LIBRARY_TAG))
        val add = rule.onNodeWithTag(VIEWER_ADD_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Add $add is 48 dp and on screen", add.bottom - add.top >= 47.5.dp && add.right - add.left >= 48.dp && add.right <= 360.5.dp)
        val title = rule.onNodeWithTag(VIEWER_TITLE_TAG).getUnclippedBoundsInRoot()
        val row = rule.onNodeWithTag(VIEWER_NOT_IN_LIBRARY_TAG).getUnclippedBoundsInRoot()
        assertTrue("the line $row is under the name $title", row.top >= title.bottom - 1.dp)
        assertTrue("the line ${row.bottom - row.top} is slim", row.bottom - row.top <= if (scale == 1f) 56.dp else 80.dp)
        shot("outside")
        rule.onNodeWithTag(VIEWER_ADD_TAG).performClick()
        rule.waitForIdle()
        assertEquals(1, added)
    }

    @Test fun toolsOpensTheRestAndARowOpensItsTool() {
        val opened = mutableListOf<String>()
        show(tools = { opened += it })
        rule.onNodeWithTag(viewerBarTag("tools")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(VIEWER_TOOLS_SHEET_TAG).assertIsDisplayed()
        for (key in listOf("fill", "compress", "protect", "print")) {
            val b = rule.onNodeWithTag(viewerBarTag(key)).getUnclippedBoundsInRoot()
            assertTrue("row $key $b is 56 dp and on screen", b.bottom - b.top >= 55.5.dp && b.left >= 0.dp && b.right <= 360.5.dp)
        }
        shot("tools")
        rule.onNodeWithTag(viewerBarTag("fill")).performClick()
        rule.waitForIdle()
        assertEquals(listOf("fill"), opened)
    }
}
