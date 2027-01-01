package com.example.scanpro.feature.phonepdfs

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.SELECTION_ACTION_BAR_TAG
import com.example.scanpro.core.ui.SELECTION_MARK_TAG
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val DAY = 86_400_000L
private const val NOW = 1_763_280_000_000L

private fun file(name: String, folder: String, size: Long, daysAgo: Int) = PhoneFile(
    Uri.parse("content://media/external/file/${name.hashCode()}"), name, PhoneFiles.kindOf(null, name)!!,
    PhoneFiles.mimeForName(name), size, NOW - daysAgo * DAY, folder
)

private val files = listOf(
    file("Electricity bill November.pdf", "Download", 182_000, 0),
    file("Rental agreement 2026.pdf", "Download/WhatsApp/WhatsApp Documents", 64_000, 2),
    file("Train ticket.pdf", "Download", 96_000, 6)
)

private fun ComposeContentTestRule.show(state: PhoneFilesState, fontScale: Float, processed: Int? = null) {
    setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PhoneFilesList(
                    state = state, onRefresh = {}, onQueryChange = {}, onFilterChange = {}, onSortChange = {},
                    onToggleSelection = {}, onClearSelection = {}, onOpen = {}, onFileAction = { _, _ -> }, onSelectionAction = {},
                    processedCount = processed
                )
            }
        }
    }
    waitForIdle()
}

private fun layoutOf(node: androidx.compose.ui.semantics.SemanticsNode): TextLayoutResult {
    val out = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
    return out.first()
}

/**
 * The storage tiles of Files > On this phone at 360 x 640 (UX audit 2026-12-19, item 7): each label is whole, on at most
 * two lines, and no line ends in the middle of a word ("Downloa/ds"); every tile is a 48 dp target inside the screen.
 */
internal fun ComposeContentTestRule.assertStorageTiles(fontScale: Float) {
    show(PhoneFilesState(hasAccess = true, all = files), fontScale, processed = 12)
    val dp = density.density
    val tiles = onAllNodes(hasTestTag(STORAGE_TILE_TAG)).fetchSemanticsNodes()
    assertEquals("storage, downloads and made with tools", 3, tiles.size)
    tiles.forEach { t ->
        val b = t.boundsInRoot
        assertTrue("tile at least 48 dp tall: ${b.height / dp}", b.height / dp >= 47.9f)
        assertTrue("tile inside the screen: ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
    }
    val labels = onAllNodes(hasTestTag(STORAGE_TILE_LABEL_TAG), useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals(3, labels.size)
    labels.forEach { n ->
        val l = layoutOf(n)
        val text = l.layoutInput.text.text
        assertTrue("\"$text\" on at most two lines: ${l.lineCount}", l.lineCount <= 2)
        assertEquals("\"$text\" is not cut", text.length, l.getLineEnd(l.lineCount - 1, visibleEnd = true))
        for (line in 0 until l.lineCount - 1) {
            val end = l.getLineEnd(line)
            assertTrue("\"$text\" breaks between words, not inside one (line ${line + 1} ends at $end)", text[end - 1].isWhitespace())
        }
    }
}

/**
 * Selecting phone files (items 2 and 3): a numbered pill in pick order, no tick; the actions in a 64 dp bar at the bottom
 * of the pane; and a file's line names its last folder only ("…/WhatsApp Documents").
 */
internal fun ComposeContentTestRule.assertPhoneSelection(fontScale: Float) {
    show(PhoneFilesState(hasAccess = true, all = files, selected = listOf(files[2].uri.toString(), files[0].uri.toString())), fontScale)
    val dp = density.density
    val marks = onAllNodes(hasTestTag(SELECTION_MARK_TAG), useUnmergedTree = true).fetchSemanticsNodes()
    val spoken = marks.map { it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty() }
    assertTrue("a pill for the first pick: $spoken", spoken.any { it.endsWith(", 1") })
    assertTrue("a pill for the second pick: $spoken", spoken.any { it.endsWith(", 2") })
    marks.forEach { assertEquals(24f, it.size.height / dp, 0.6f) }
    val bar = onNodeWithTag(SELECTION_ACTION_BAR_TAG).fetchSemanticsNode().boundsInRoot
    assertEquals("the bar is 64 dp tall", 64f, bar.height / dp, 0.6f)
    assertTrue("the bar is at the bottom of the pane: ${bar.bottom / dp}", bar.bottom / dp in 630f..640.1f)
    assertTrue("the bar is as wide as the pane: ${bar.width / dp}", bar.width / dp in 350f..360.1f)
    val metas = onAllNodes(hasTestTag(PHONE_FILE_META_TAG), useUnmergedTree = true).fetchSemanticsNodes().map { layoutOf(it) }
    assertTrue(metas.isNotEmpty())
    metas.forEach { l ->
        val text = l.layoutInput.text.text
        assertTrue("no whole path on the line: $text", "Download/" !in text)
        assertTrue("\"$text\" on at most two lines", l.lineCount <= 2)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class PhoneFilesLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @Test fun storageTilesKeepTheirWordsWhole() = rule.assertStorageTiles(1f)
    @Test fun storageTilesKeepTheirWordsWholeAtTwiceTheTextSize() = rule.assertStorageTiles(2f)
    @Test fun selectionShowsNumberedPillsAndABottomBar() = rule.assertPhoneSelection(1f)
    @Test fun selectionShowsNumberedPillsAndABottomBarAtTwiceTheTextSize() = rule.assertPhoneSelection(2f)

    @Test
    fun aFileLineNamesOnlyItsLastFolder() {
        assertEquals("…/WhatsApp Documents", PhoneFiles.shortFolder("Download/WhatsApp/WhatsApp Documents"))
        assertEquals("Download", PhoneFiles.shortFolder("Download"))
        assertEquals("Download", PhoneFiles.shortFolder("/Download/"))
        assertEquals("", PhoneFiles.shortFolder(""))
    }
}

/** The same in Tamil, the app's longest language. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class PhoneFilesTamilLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @Test fun storageTilesKeepTheirWordsWholeInTamil() = rule.assertStorageTiles(1f)
    @Test fun storageTilesKeepTheirWordsWholeInTamilAtTwiceTheTextSize() = rule.assertStorageTiles(2f)
    @Test fun selectionInTamil() = rule.assertPhoneSelection(1f)
    @Test fun selectionInTamilAtTwiceTheTextSize() = rule.assertPhoneSelection(2f)
}
