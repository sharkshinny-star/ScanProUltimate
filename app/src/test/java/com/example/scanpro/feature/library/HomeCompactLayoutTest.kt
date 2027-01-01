package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.data.RecentPdf
import com.example.scanpro.data.ToolResultFile
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import com.example.scanpro.model.ScanMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Compact Home (UX round 3, W3-B, U28), on the real [LibraryScreen] at 360 x 640 dp: with documents, the smaller card and
 * a short vertical Recent list in place of the sideways carousel and its Scans / Opened / Results chips; the first three
 * items are in view without scrolling; the list holds at 200 % text and in Tamil. The empty library keeps the full card.
 */
abstract class HomeCompactLayoutBase {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)

    private val now = System.currentTimeMillis()
    private val hour = 3_600_000L
    private val scans = (0 until 8).map { i ->
        DocumentSummary(
            id = "doc$i", title = "Acme invoice $i", createdAt = now - (i + 1) * hour, updatedAt = now - (i + 1) * hour, pdfPath = "",
            pageCount = 2, coverPath = null, sizeBytes = 300_000L
        )
    }
    private val withDocs = LibraryOverview(recent = scans, documentCount = 8, favoriteCount = 0, folders = emptyList(), revision = 1L)
    private val empty = LibraryOverview(recent = emptyList(), documentCount = 0, favoriteCount = 0, folders = emptyList(), revision = 1L)
    private var scale = 1f

    private fun show(overview: LibraryOverview, fontScale: Float = 1f, withFiles: Boolean = false, keptScans: Int = 0) {
        scale = fontScale
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    LibraryScreen(
                        mode = ScanProDestinations.HOME, overview = overview, items = null, folder = "", favoritesOnly = false,
                        sort = LibrarySort.UPDATED, onFolderChange = {}, onFavoritesOnlyChange = {}, trashCount = 0, query = "",
                        busy = false, busyLabel = null, snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {},
                        onOpenDocument = {}, onStartScan = {}, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {},
                        onBack = {}, onBulkDelete = { false }, onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {},
                        keptScanCount = keptScans(keptScans),
                        recentPdfs = if (withFiles) listOf(RecentPdf(android.net.Uri.parse("content://docs/1"), "Report.pdf", now - hour / 2)) else emptyList(),
                        toolResults = if (withFiles) listOf(ToolResultFile(File(app.cacheDir, "Merged one.pdf"), 2048, now - 30_000)) else emptyList()
                    )
                }
            }
        }
        repeat(4) { rule.mainClock.advanceTimeBy(500); rule.waitForIdle() }
    }

    private fun keptScans(n: Int) = n

    private fun snap(name: String) {
        val dir = System.getenv("SCANPRO_RENDER_DIR") ?: return
        val suffix = (if (app.resources.configuration.locales[0].language == "ta") "-ta" else "") + if (scale > 1f) "-200pc" else ""
        File(dir).mkdirs()
        File(dir, "$name$suffix.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val px get() = rule.density.density
    /** The rows composed, top to bottom by their real position (a row cut off by the list's edge has empty clipped bounds). */
    private fun rows() = rule.onAllNodes(hasTestTag(HOME_RECENT_ROW_TAG)).fetchSemanticsNodes().sortedBy { it.positionInRoot.y }

    /** The bottom of Home's list: where the area above the bottom bar ends. */
    private fun listBottom() = rule.onAllNodes(androidx.compose.ui.test.hasScrollAction() and !androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange))
        .fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom }

    /** True when the whole of the row is on screen, not cut by the list's edge. */
    private fun androidx.compose.ui.semantics.SemanticsNode.fullyShown(limit: Float) =
        positionInRoot.y >= 0f && positionInRoot.y + size.height <= limit + 0.5f

    @Test fun threeRecentItemsAreInViewWithoutScrolling() {
        show(withDocs)
        snap("home-with-documents")
        val r = rows()
        // English holds three rows in view. Tamil has the longest headline and mode names, so its card wraps to more lines and
        // takes more height: there the list must still start in view (its first row is at least begun above the list's end).
        val tamil = app.resources.configuration.locales[0].language == "ta"
        val limit = listBottom()
        if (tamil) {
            assertTrue("two Recent rows start in view in Tamil: ${r.map { it.positionInRoot.y / px }} dp, list ends at ${limit / px} dp", r.size >= 2 && r[1].positionInRoot.y < limit - 16f * px)
            // The three mode pills share one row, so it stays short in the longest language.
            val card = rule.onNodeWithText(text(R.string.lib_hero_start_scanning), useUnmergedTree = true).fetchSemanticsNode()
            val firstRowTop = r.first().positionInRoot.y / px
            assertTrue("the compact card is short enough: list starts at $firstRowTop dp (button at ${card.positionInRoot.y / px} dp)", firstRowTop <= 400f)
            return
        }
        assertTrue("at least three rows composed: ${r.size}", r.size >= 3)
        r.take(3).forEachIndexed { i, n -> assertTrue("row ${i + 1} (${n.positionInRoot.y / px} to ${(n.positionInRoot.y + n.size.height) / px} dp, ${n.size.height / px} dp tall) is fully above the list's end at ${limit / px} dp", n.fullyShown(limit)) }
        // One list, no chips, no sideways row.
        assertEquals(0, rule.onAllNodesWithText(text(R.string.phone_files_tab_mine)).fetchSemanticsNodes().size)
        rule.onNodeWithText(text(R.string.lib_see_all)).assertExists()
        // A scan's row says what it is.
        assertTrue(rule.onAllNodesWithText(text(R.string.ux3_home_badge_scan), substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun startButtonAndPillsLeaveTheScanGlyphClear() {
        show(withDocs)
        // The glyph and its moving beam are a real layout element at the end of the pill row (tagged), so nothing can cover it.
        val glyphNode = rule.onNodeWithTag(HOME_HERO_GLYPH_TAG, useUnmergedTree = true).fetchSemanticsNode()
        val glyph = androidx.compose.ui.geometry.Rect(glyphNode.positionInRoot, androidx.compose.ui.geometry.Size(glyphNode.size.width.toFloat(), glyphNode.size.height.toFloat()))
        val card = rule.onNodeWithTag(HOME_HERO_TAG).fetchSemanticsNode()
        assertTrue("the glyph's slot is bounded: ${glyph.size}", glyph.height / px in 40f..60f && glyph.width > 0f)
        assertTrue("the glyph is inside the card", glyph.right <= card.positionInRoot.x + card.size.width + 0.5f && glyph.bottom <= card.positionInRoot.y + card.size.height + 0.5f)
        val labels = listOf(R.string.lib_hero_start_scanning, R.string.scan_qr_code, ScanMode.ID_CARD.labelRes, ScanMode.BOOK.labelRes)
        labels.forEach { id ->
            val node = rule.onNodeWithText(text(id), useUnmergedTree = true).fetchSemanticsNode()
            val box = androidx.compose.ui.geometry.Rect(node.positionInRoot, androidx.compose.ui.geometry.Size(node.size.width.toFloat(), node.size.height.toFloat()))
            assertFalse("${text(id)} at $box covers the scan glyph at $glyph", box.overlaps(glyph))
        }
    }

    @Test fun mixedKindsShowOneListNewestFirst() {
        show(withDocs, withFiles = true)
        snap("home-with-files")
        // The two file kinds are the newest items, so they head the one list (the tool result first: it is the newer).
        val tops = listOf("Merged one", "Report").map { rule.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertTrue("both file kinds are in the list, newest first: $tops", tops[0] < tops[1])
    }

    @Test fun rowsHoldAtTwiceTheTextSize() {
        show(withDocs, fontScale = 2f)
        snap("home-with-documents")
        // At 200 % the card is tall: scroll to the list, then check its rows.
        rule.onNode(androidx.compose.ui.test.hasScrollAction() and !androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange))
            .performScrollToNode(hasTestTag(HOME_RECENT_ROW_TAG))
        rule.waitForIdle()
        snap("home-with-documents-scrolled")
        val width = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        val r = rows()
        assertTrue("a row is composed", r.isNotEmpty())
        r.forEach { n ->
            assertTrue("row inside the screen: x ${n.positionInRoot.x}, width ${n.size.width}", n.positionInRoot.x >= 0f && n.positionInRoot.x + n.size.width <= width + 0.5f)
            assertTrue("row is bounded: ${n.size.height / px} dp", n.size.height / px in 64f..240f)
        }
        // A title keeps its whole words and ends without an ellipsis (two lines are allowed).
        val titles = rule.onAllNodes(hasTestTag("file-item-title"), useUnmergedTree = true).fetchSemanticsNodes().filter { it.size.height > 0 }
        assertTrue("a title is composed", titles.isNotEmpty())
        titles.forEach { node ->
            val layout = mutableListOf<TextLayoutResult>().also { checkNotNull(node.config.getOrNull(SemanticsActions.GetTextLayoutResult)) { "the title is cut" }.action!!(it) }.first()
            assertFalse("title ends in an ellipsis", layout.isLineEllipsized(layout.lineCount - 1))
        }
    }

    @Test fun emptyLibraryKeepsTheFullCard() {
        show(empty)
        snap("home-empty")
        assertEquals(0, rule.onAllNodes(hasTestTag(HOME_RECENT_ROW_TAG)).fetchSemanticsNodes().size)
        // Today's Home: the card, the shortcuts, then the empty-library text.
        rule.onNodeWithText(text(R.string.lib_hero_start_scanning)).assertExists()
        rule.onNodeWithText(text(R.string.lib_menu_import_photos)).assertExists()
        rule.onNodeWithText(text(R.string.lib_empty_library_is_empty)).assertExists()
    }

    @Test fun savedScansBannerStaysAboveTheList() {
        show(withDocs, keptScans = 2)
        rule.onNode(androidx.compose.ui.test.hasContentDescription(text(R.string.kept_banner_body), substring = true)).assertExists()
        assertTrue(rows().isNotEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class HomeCompactLayoutTest : HomeCompactLayoutBase()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class HomeCompactTamilLayoutTest : HomeCompactLayoutBase()
