package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
 * Home offers one scan button, "Start scanning", with the ID card, Book and QR code pills below it. The separate
 * "Scan with Google" button was removed (owner's request, 2026-12-13); the Google AI Scanner is still chosen in
 * Settings. This renders the real Home [LibraryScreen] and checks the button is gone and the primary one is still
 * a bounded, tappable target, in portrait, at double font size and in dark theme.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class HomeGoogleScanLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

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

    private fun check(dark: Boolean, fontScale: Float) {
        showHome(dark = dark, fontScale = fontScale)
        compose.waitForIdle()
        val start = compose.onNode(hasText(app.getString(R.string.lib_hero_start_scanning)) and hasClickAction())
        start.assertExists()
        val bounds = start.getUnclippedBoundsInRoot()
        val height = bounds.bottom - bounds.top
        assertTrue("Start scanning is bounded: $height", height in 36.dp..96.dp)
        val touch = start.fetchSemanticsNode().touchBoundsInRoot
        val density = compose.density.density
        assertTrue("touch target ${touch.height / density} dp must be >= 48 dp", touch.height >= 48f * density - 1f)
        assertEquals("no Scan with Google button", 0, compose.onAllNodesWithText("Scan with Google").fetchSemanticsNodes().size)
    }

    @Test fun portraitShowsOnlyStartScanning() = check(dark = false, fontScale = 1f)

    @Test fun doubleFontSizeShowsOnlyStartScanning() = check(dark = false, fontScale = 2f)

    @Test fun darkThemeShowsOnlyStartScanning() = check(dark = true, fontScale = 1f)
}
