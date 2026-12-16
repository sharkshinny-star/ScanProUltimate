package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.breaksWord
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home in Tamil, the longest of the app's languages (design review 2026-12-16): the shortcut tile labels shrink rather
 * than end in "…" or break inside a word, the tiles' labels start on one line (icons aligned at the top), the scan-mode
 * pills wrap instead of running off the card, the Tools and Settings labels in the bottom bar keep a gap, and the
 * unsaved-scan banner shows an action word and gives TalkBack a click label. Renders the real [LibraryScreen].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ta-w360dp-h800dp-xxhdpi", application = Application::class)
class HomeTamilLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun text(id: Int) = app.getString(id)

    private val overview = LibraryOverview(
        recent = listOf(
            DocumentSummary(
                id = "d1", title = "Sample Scan", createdAt = 1000L, updatedAt = 2000L, pdfPath = "", pageCount = 1,
                coverPath = null, sizeBytes = 1024L
            )
        ),
        documentCount = 1,
        favoriteCount = 0,
        folders = emptyList(),
        revision = 1L
    )

    private fun showHome(fontScale: Float = 1f) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    LibraryScreen(
                        mode = ScanProDestinations.HOME, overview = overview, items = null, folder = "",
                        favoritesOnly = false, sort = LibrarySort.UPDATED, onFolderChange = {}, onFavoritesOnlyChange = {},
                        trashCount = 0, query = "", busy = false, busyLabel = null,
                        snackbarHostState = remember { SnackbarHostState() }, onQueryChange = {}, onOpenDocument = {},
                        onStartScan = {}, onImportImages = {}, onImportPdf = {}, onTrash = {}, onSearch = {}, onBack = {},
                        onBulkDelete = { false }, onShareSelected = {}, onRenameFolder = { _, _ -> }, onTab = {},
                        keptScanCount = 1
                    )
                }
            }
        }
        repeat(4) {
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
        }
    }

    private fun layout(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val action = node.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)
        assertNotNull("text node has a layout", action)
        action!!.action!!(results)
        return results.first()
    }

    private fun assertWhole(label: String, result: TextLayoutResult) {
        val last = result.lineCount - 1
        assertFalse("'$label' ends in an ellipsis", result.isLineEllipsized(last))
        for (line in 0 until last) {
            assertFalse("'$label' breaks inside a word after line $line", breaksWord(label, result.getLineEnd(line)))
        }
    }

    private fun Rect.heightDp(): Dp = with(compose.density) { height.toDp() }

    @Test
    fun shortcutTilesKeepWholeWordsAndAlignAtTheTop() {
        showHome()
        val labels = listOf(R.string.lib_menu_import_photos, R.string.lib_menu_import_pdf, R.string.lib_quick_pdf_tools).map(::text)
        val tops = labels.map { label ->
            val node = compose.onNodeWithText(label, useUnmergedTree = true)
            assertWhole(label, layout(node))
            val tile = compose.onNode(hasText(label) and hasClickAction()).getUnclippedBoundsInRoot()
            val height = tile.bottom - tile.top
            assertTrue("'$label' tile is bounded: $height", height in 88.dp..160.dp)
            node.fetchSemanticsNode().boundsInRoot.top
        }
        // Top-aligned: every label starts at the same height whether it takes one line or two.
        tops.forEach { assertEquals("label tops $tops", tops.first(), it, 1.5f) }
    }

    @Test
    fun scanModePillsStayOnTheCard() {
        showHome()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        listOf(text(ScanMode.ID_CARD.labelRes), text(ScanMode.BOOK.labelRes), text(R.string.scan_qr_code)).forEach { label ->
            val node = compose.onNodeWithText(label, useUnmergedTree = true)
            val b = node.fetchSemanticsNode().boundsInRoot
            assertTrue("'$label' pill inside the screen: $b", b.left >= root.left && b.right <= root.right - 16f)
            assertFalse("'$label' pill is cut", layout(node).isLineEllipsized(0))
            assertTrue("'$label' pill is bounded: ${b.heightDp()}", b.heightDp() in 16.dp..96.dp)
        }
    }

    @Test
    fun bottomBarLabelsKeepAGap() {
        showHome()
        val tools = compose.onNodeWithText(text(R.string.nav_tab_tools), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val settings = compose.onNodeWithText(text(R.string.common_settings), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val gap = with(compose.density) { (settings.left - tools.right).toDp() }
        assertTrue("gap between Tools and Settings labels is $gap", gap >= 6.dp)
    }

    @Test
    fun unsavedScanBannerShowsAnActionAndAClickLabel() {
        showHome()
        val open = text(R.string.lib_card_open)
        val title = app.resources.getQuantityString(R.plurals.kept_banner_title, 1, 1)
        val banner = compose.onNode(hasClickAction() and hasContentDescription(title, substring = true))
        val click = banner.fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)
        assertEquals("TalkBack hears what a tap does", open, click?.label)
        val bounds = banner.getUnclippedBoundsInRoot()
        assertTrue("banner is bounded: ${bounds.bottom - bounds.top}", bounds.bottom - bounds.top in 48.dp..120.dp)
    }

    @Test
    fun shortcutTilesStayWholeAtLargeText() {
        showHome(fontScale = 1.5f)
        listOf(R.string.lib_menu_import_photos, R.string.lib_menu_import_pdf, R.string.lib_quick_pdf_tools).map(::text).forEach { label ->
            val tile = compose.onNode(hasText(label) and hasClickAction()).getUnclippedBoundsInRoot()
            val height = tile.bottom - tile.top
            assertTrue("'$label' tile is bounded at 150 %: $height", height in 88.dp..200.dp)
        }
    }
}
