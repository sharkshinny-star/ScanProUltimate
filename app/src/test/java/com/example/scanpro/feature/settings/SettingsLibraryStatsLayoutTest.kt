package com.example.scanpro.feature.settings

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import androidx.compose.ui.test.performClick
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The three library figures at the top of Settings (design review 2026-12-16): at 200 % text the side-by-side cards
 * showed "48" without its "MB" and broke the labels mid-word, so from 150 % they are stacked. Renders the real main page
 * and checks that each figure, unit included, and each label is shown whole and on screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class SettingsLibraryStatsLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val overview = SettingsOverview(
        documentCount = 12,
        trashCount = 3,
        trashRetentionDays = 30,
        storageBytes = 1_234_567_890L,
        lastBackupAt = 0L,
        canPostNotifications = true,
        reclaimable = null,
        busy = false,
        freeingUp = false
    )

    private val opened = mutableListOf<String>()

    private fun show(fontScale: Float) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    SettingsMainPage(overview, onOpenPage = { opened += it.name }, onOpenFiles = { opened += "files" }, onFreeUpSpace = {}, onDismissFreeSpace = {}, onOpenRecycleBin = { opened += "bin" })
                }
            }
        }
        compose.waitForIdle()
    }

    /**
     * [text] is on screen and, when [oneLine], ends inside its card: the card clips, so a figure that overflowed lost its
     * unit ("48" without "MB") while the text node itself kept its full width.
     */
    private fun checkWhole(text: String, oneLine: Boolean) {
        val node = compose.onNodeWithText(text, substring = false, useUnmergedTree = true)
        node.assertExists()
        val bounds = node.getUnclippedBoundsInRoot()
        val rootWidth = compose.onRoot().fetchSemanticsNode().size.width / compose.density.density
        assertTrue("$text ends on screen: ${bounds.right} of $rootWidth", bounds.right.value <= rootWidth + 0.5f)
        if (!oneLine) return
        // The card merges its figure and label into one node (read out as one phrase): that node's bounds are the card's.
        val cardBounds = compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = false).fetchSemanticsNodes()
            .map { it.boundsInRoot }.filter { it.width > 0f }.minBy { it.width }
        // A Text held to one line inside a narrow card is laid out at the card's width and clips itself: compare the
        // width it was given with the width the text needs.
        val result = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(result)
        val natural = result.firstOrNull()?.multiParagraph?.intrinsics?.maxIntrinsicWidth ?: 0f
        val given = node.fetchSemanticsNode().size.width
        assertTrue("$text is shown whole: needs $natural px, given $given px", given + 1 >= natural)
        val density = compose.density.density
        assertTrue("$text ends inside its card: ${bounds.right.value * density} px vs card ${cardBounds.right} px", bounds.right.value * density <= cardBounds.right + 1f)
    }

    private fun checkAll(fontScale: Float, stacked: Boolean) {
        show(fontScale)
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        // The figures never wrap: "48" without its "MB" was the bug.
        checkWhole("12", oneLine = true)
        checkWhole(com.example.scanpro.core.util.formatBytes(context, overview.storageBytes), oneLine = true)
        // Labels may take two lines side by side; stacked, each has a whole line (no "Docu/ments").
        checkWhole("Documents", oneLine = stacked)
        checkWhole("Storage used", oneLine = stacked)
        // The fix itself: from 150 % text the three cards are on separate rows, otherwise side by side.
        val documents = compose.onNodeWithText("Documents", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val storage = compose.onNodeWithText("Storage used", useUnmergedTree = true).getUnclippedBoundsInRoot()
        if (stacked) assertTrue("stacked: Storage used (${storage.top}) below Documents (${documents.bottom})", storage.top >= documents.bottom)
        else assertTrue("side by side: Storage used (${storage.left}) right of Documents (${documents.right})", storage.left >= documents.right)
    }

    /** Each figure is a button to its own page (UX audit 2026-12-19, item 19), at least 48 dp tall and on screen. */
    private fun checkTilesOpenTheirPages(fontScale: Float) {
        show(fontScale)
        val tiles = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(SETTINGS_STAT_TAG))
        val nodes = tiles.fetchSemanticsNodes()
        assertTrue("three figures: ${nodes.size}", nodes.size == 3)
        val dp = compose.density.density
        nodes.forEach { n ->
            val b = n.boundsInRoot
            assertTrue("a 48 dp target: ${b.width / dp} x ${b.height / dp}", b.width / dp >= 47.9f && b.height / dp >= 47.9f)
            assertTrue("inside the screen: ${b.left / dp}..${b.right / dp}", b.left >= 0f && b.right / dp <= 360.01f)
        }
        (0..2).forEach { tiles[it].performClick() }
        compose.waitForIdle()
        assertTrue("Documents, Storage used and In recycle bin each open their page: $opened", opened == listOf("files", SettingsPage.BACKUP.name, "bin"))
    }

    @Test fun figuresOpenTheirPages() = checkTilesOpenTheirPages(1f)

    @Test fun figuresOpenTheirPagesAtTheLargestText() = checkTilesOpenTheirPages(2f)

    @Test fun normalText() = checkAll(1f, stacked = false)

    @Test fun largestText() = checkAll(2f, stacked = true)
}
