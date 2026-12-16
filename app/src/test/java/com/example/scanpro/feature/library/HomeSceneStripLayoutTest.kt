package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.data.LibrarySort
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.navigation.ScanProDestinations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The sky and scene strip beside Home's name is a fixed 64 dp tall (the height of the bar, so its scenes are about 23%
 * bigger than at 52 dp) and takes only the width the name and the menu leave. This renders the real Home
 * [LibraryScreen] and checks the strip is exactly that tall, wholly on screen, and starts after the name ends, on a
 * normal phone, a small phone, and with the largest font size.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class HomeSceneStripLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private val sampleOverview = LibraryOverview(
        recent = listOf(
            DocumentSummary(
                id = "d1",
                title = "Sample Scan",
                createdAt = 1000L,
                updatedAt = 2000L,
                pdfPath = "",
                pageCount = 1,
                coverPath = null,
                sizeBytes = 1024L
            )
        ),
        documentCount = 1,
        favoriteCount = 0,
        folders = emptyList(),
        revision = 1L
    )

    private fun showHome(
        dark: Boolean = false,
        fontScale: Float = 1f
    ) {
        compose.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale)) {
                ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                    LibraryScreen(
                        mode = ScanProDestinations.HOME,
                        overview = sampleOverview,
                        items = null,
                        folder = "",
                        favoritesOnly = false,
                        sort = LibrarySort.UPDATED,
                        onFolderChange = {},
                        onFavoritesOnlyChange = {},
                        trashCount = 0,
                        query = "",
                        busy = false,
                        busyLabel = null,
                        snackbarHostState = remember { SnackbarHostState() },
                        onQueryChange = {},
                        onOpenDocument = {},
                        onStartScan = {},
                        onImportImages = {},
                        onImportPdf = {},
                        onTrash = {},
                        onSearch = {},
                        onBack = {},
                        onBulkDelete = { false },
                        onShareSelected = {},
                        onRenameFolder = { _, _ -> },
                        onTab = {}
                    )
                }
            }
        }
    }

    private fun check(fontScale: Float, expectWide: Boolean) {
        showHome(dark = false, fontScale = fontScale)
        compose.waitForIdle()
        val strip = compose.onNodeWithTag(HOME_SCENE_STRIP_TAG, useUnmergedTree = true)
        strip.assertExists()
        val bounds = strip.getUnclippedBoundsInRoot()
        assertEquals("strip height", HOME_SCENE_STRIP_HEIGHT.value, (bounds.bottom - bounds.top).value, 0.5f)
        val rootWidth = compose.onRoot().fetchSemanticsNode().size.width / compose.density.density
        assertTrue("strip starts on screen: ${bounds.left}", bounds.left.value >= 0f)
        assertTrue("strip ends on screen: ${bounds.right} of $rootWidth dp", bounds.right.value <= rootWidth + 0.5f)
        val name = compose.onNode(hasText("ScanAnyTime"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("strip starts after the name: ${bounds.left.value * compose.density.density} vs ${name.right}", bounds.left.value * compose.density.density >= name.right - 1f)
        if (expectWide) assertTrue("strip is wider than tall on a normal phone: ${bounds.right - bounds.left}", (bounds.right - bounds.left).value >= 100f)
        // Never squeezed to nothing (code review 2026-12-16): even at 200 % text or on a 320 dp phone a scene still fits.
        assertTrue("strip keeps room for a scene: ${bounds.right - bounds.left}", (bounds.right - bounds.left).value >= 48f)
    }

    @Test fun normalPhone() = check(fontScale = 1f, expectWide = true)

    @Test fun largestFontSize() = check(fontScale = 2f, expectWide = false)

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun smallPhone() = check(fontScale = 1f, expectWide = false)
}
