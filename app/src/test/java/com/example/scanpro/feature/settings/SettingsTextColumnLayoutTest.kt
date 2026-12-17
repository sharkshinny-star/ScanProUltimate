package com.example.scanpro.feature.settings

import android.app.Application
import android.content.Intent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.Spacing
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U6-U8 (2026-12-17): renders the real Settings screen on a 360 x 640 dp phone and checks the row anatomy on every page.
 * Each row's text, each note and each status banner's text start on one column, 56 dp from the card's edge (the main
 * page's coloured tiles put its rows on a column of their own, 72 dp); a blocking status is its own card above the
 * groups; Appearance's headings and controls share the card's 16 dp edge; on the main page every summary is one line,
 * also at 200 % text, and the version appears once.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class SettingsTextColumnLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun show(fontScale: Float = 1f, canPost: Boolean = false) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    SettingsScreen(
                        pdfQuality = PdfQuality.BALANCED, autoTitle = true, appLock = false, themeMode = ThemeMode.LIGHT,
                        dynamicColor = false, documentCount = 24, trashCount = 3, storageBytes = 48_000_000L,
                        lastBackupAt = 0L, snackbarHostState = SnackbarHostState(), onPdfQualityChange = {},
                        onAutoTitleChange = {}, onAppLockChange = {}, onThemeModeChange = {},
                        notifications = NotificationSettings(canPost = canPost, systemSettingsIntent = { Intent() })
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun dp(px: Float): Dp = (px / compose.density.density).dp

    private fun bounds(tag: String): List<Rect> =
        // Unclipped: a row scrolled out of view still has its place on the column (boundsInRoot would be empty).
        compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().map { Rect(it.positionInRoot, it.size.toSize()) }

    /** The left edge of the cards (they are full width, so every card shares one left edge). */
    private fun cardLeft(): Float = bounds(SETTINGS_GROUP_TAG).minOf { it.left }

    private fun assertColumn(page: String, tag: String, expected: Dp) {
        val left = cardLeft()
        bounds(tag).forEach { text ->
            assertEquals("$page: $tag at ${dp(text.left - left)} from the card edge", expected.value, dp(text.left - left).value, 0.6f)
        }
    }

    private fun openPage(page: SettingsPage) {
        compose.onNodeWithText(context.getString(page.title)).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun back() {
        compose.onNodeWithContentDescription(context.getString(R.string.common_back)).performClick()
        compose.waitForIdle()
    }

    @Test
    fun everySubPageKeepsOneTextColumn() {
        show()
        SettingsPage.entries.forEach { page ->
            openPage(page)
            val rows = bounds(SETTINGS_ROW_TEXT_TAG)
            assertTrue("${page.name}: no rows found", rows.isNotEmpty())
            assertColumn(page.name, SETTINGS_ROW_TEXT_TAG, Spacing.RowTextStart)
            assertColumn(page.name, SETTINGS_NOTE_TAG, Spacing.RowTextStart)
            assertColumn(page.name, SETTINGS_BANNER_TEXT_TAG, Spacing.RowTextStart)
            back()
        }
    }

    @Test
    fun scriptsNoteSitsOnTheTextColumn() {
        show()
        openPage(SettingsPage.SCANNING)
        compose.onNodeWithText(context.getString(R.string.settings_ocr_scripts_note), useUnmergedTree = true).performScrollTo()
        assertEquals(1, bounds(SETTINGS_NOTE_TAG).size)
        assertColumn("SCANNING", SETTINGS_NOTE_TAG, Spacing.RowTextStart)
    }

    @Test
    fun notificationsOffIsItsOwnCardAboveTheGroups() {
        show(canPost = false)
        listOf(SettingsPage.NOTIFICATIONS, SettingsPage.BACKUP).forEach { page ->
            openPage(page)
            val banner = bounds(SETTINGS_BANNER_TEXT_TAG).single()
            val groups = bounds(SETTINGS_GROUP_TAG)
            assertFalse("${page.name}: the banner is inside a card", groups.any { it.contains(banner.center) })
            compose.onNodeWithText(context.getString(R.string.settings_ux3_allow)).assertExistsCompat()
            back()
        }
        // On Notifications it is the first thing on the page.
        openPage(SettingsPage.NOTIFICATIONS)
        val banner = bounds(SETTINGS_BANNER_TEXT_TAG).single()
        assertTrue(bounds(SETTINGS_GROUP_TAG).all { it.top >= banner.bottom })
    }

    @Test
    fun noBannerWhenNotificationsAreAllowed() {
        show(canPost = true)
        openPage(SettingsPage.NOTIFICATIONS)
        assertTrue(bounds(SETTINGS_BANNER_TEXT_TAG).isEmpty())
    }

    @Test
    fun appearanceHeadingsAndControlsShareTheCardEdge() {
        show()
        openPage(SettingsPage.APPEARANCE)
        val left = cardLeft()
        val heading = compose.onNodeWithText(context.getString(R.string.settings_theme_title)).fetchSemanticsNode().positionInRoot
        val firstSegment = compose.onNodeWithText(context.getString(R.string.data_theme_light)).fetchSemanticsNode().positionInRoot
        assertEquals(16f, dp(heading.x - left).value, 0.6f)
        assertEquals(16f, dp(firstSegment.x - left).value, 0.6f)
        // Tips on Home is in a group of its own, under a "Home" heading.
        compose.onNodeWithText(context.getString(R.string.settings_ux3_group_home)).assertExistsCompat()
    }

    @Test
    fun mainPageRowsShareOneColumnAndOneLineSummariesAt200Percent() {
        show(fontScale = 2f)
        // The tiles' column: 16 dp inset, 40 dp tile, 16 dp gap.
        val left = cardLeft()
        val rows = bounds(SETTINGS_ROW_TEXT_TAG)
        assertTrue(rows.size >= SettingsPage.entries.size)
        rows.forEach { assertEquals(72f, dp(it.left - left).value, 0.6f) }
        // Each row's text column holds its title, then its summary; a title may wrap at 200 %, a summary may not.
        val summaries = compose.onAllNodesWithTag(SETTINGS_ROW_TEXT_TAG, useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { it.children.getOrNull(1) }
        assertTrue(summaries.size >= SettingsPage.entries.size)
        summaries.forEach { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            results.firstOrNull()?.let { assertEquals("one line: ${it.layoutInput.text}", 1, it.lineCount) }
        }
    }

    @Test
    fun versionAppearsOnceOnTheMainPage() {
        show()
        val version = context.getString(R.string.settings_version, DISPLAY_VERSION)
        assertEquals(1, compose.onAllNodesWithText(version, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun staleBackupRule() {
        val day = 24L * 60 * 60 * 1000
        val now = 100 * day
        assertTrue(backupIsStale(0L, 3, now))
        assertTrue(backupIsStale(now - 31 * day, 3, now))
        assertFalse(backupIsStale(now - 2 * day, 3, now))
        // Nothing to lose: no warning.
        assertFalse(backupIsStale(0L, 0, now))
    }

    private fun SemanticsNodeInteraction.assertExistsCompat() { fetchSemanticsNode() }
}
