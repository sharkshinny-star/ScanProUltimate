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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.a11y.A11yChecks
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
 * P2-4 (B2): verifies the real Home [LibraryScreen] renders the secondary "Scan with Google" button alongside
 * "Start scanning" when Play services are available (portrait & landscape, bounded size, >= 48dp touch target),
 * hides it when Play services are unavailable, and passes accessibility checks.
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
        showGoogleScanner: Boolean,
        dark: Boolean = false,
        fontScale: Float = 1f,
        onScanWithGoogle: () -> Unit = {}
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
                        showGoogleScanner = showGoogleScanner,
                        onScanWithGoogle = onScanWithGoogle,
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

    @Test
    fun portraitShowsScanWithGoogleAlongsideStartScanningWithBoundedSizeAndTarget() {
        var googleClicks = 0
        showHome(showGoogleScanner = true, onScanWithGoogle = { googleClicks++ })

        val primary = compose.onNode(hasText(app.getString(R.string.lib_hero_start_scanning)) and hasClickAction())
        val secondary = compose.onNode(hasText(app.getString(R.string.lib_scan_with_google)) and hasClickAction())
        primary.assertExists()
        secondary.assertExists()

        val bounds = secondary.getUnclippedBoundsInRoot()
        val height = bounds.bottom - bounds.top
        assertTrue("portrait width=${bounds.right - bounds.left}, bounds=$bounds", bounds.left >= 0.dp && bounds.right <= 411.dp)
        assertTrue("portrait height=$height", height in 36.dp..64.dp)

        val touch = secondary.fetchSemanticsNode().touchBoundsInRoot
        val density = compose.density.density
        assertTrue(
            "touch target ${touch.width / density}x${touch.height / density}dp must be >= 48dp",
            touch.width >= 48f * density - 1f && touch.height >= 48f * density - 1f
        )

        val a11yFindings = A11yChecks.findings(compose, checkText = true, requireHeading = true)
        val buttonCutoff = a11yFindings.filter {
            it.rule == "text cut off" &&
                (it.where.contains("\"${app.getString(R.string.lib_scan_with_google)}\"") ||
                    it.where.contains("\"${app.getString(R.string.lib_hero_start_scanning)}\""))
        }
        assertTrue("Hero button text cut off: $buttonCutoff", buttonCutoff.isEmpty())
        val nonCutoff = a11yFindings.filterNot { it.rule == "text cut off" }
        assertTrue("A11y findings: $nonCutoff", nonCutoff.isEmpty())

        secondary.performClick()
        assertEquals(1, googleClicks)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun landscapeShowsScanWithGoogleWithinViewportAndPassesA11y() {
        var googleClicks = 0
        showHome(showGoogleScanner = true, dark = true, fontScale = 2f, onScanWithGoogle = { googleClicks++ })

        val primary = compose.onNode(hasText(app.getString(R.string.lib_hero_start_scanning)) and hasClickAction())
        val secondary = compose.onNode(hasText(app.getString(R.string.lib_scan_with_google)) and hasClickAction())
        primary.assertExists()
        secondary.assertExists()

        val bounds = secondary.getUnclippedBoundsInRoot()
        assertTrue("landscape bounds=$bounds", bounds.left >= 0.dp && bounds.right <= 891.dp && (bounds.bottom - bounds.top) >= 36.dp)

        val a11yFindings = A11yChecks.findings(compose, checkText = true, requireHeading = true)
        val buttonCutoff = a11yFindings.filter {
            it.rule == "text cut off" &&
                (it.where.contains("\"${app.getString(R.string.lib_scan_with_google)}\"") ||
                    it.where.contains("\"${app.getString(R.string.lib_hero_start_scanning)}\""))
        }
        assertTrue("Hero button text cut off in landscape 200% dark: $buttonCutoff", buttonCutoff.isEmpty())
        val nonCutoff = a11yFindings.filterNot { it.rule == "text cut off" }
        assertTrue("A11y findings in landscape 200% dark: $nonCutoff", nonCutoff.isEmpty())

        secondary.performClick()
        assertEquals(1, googleClicks)
    }

    @Test
    fun hiddenWhenPlayServicesAreUnavailable() {
        showHome(showGoogleScanner = false)
        compose.onNode(hasText(app.getString(R.string.lib_hero_start_scanning)) and hasClickAction()).assertExists()
        compose.onAllNodesWithText(app.getString(R.string.lib_scan_with_google)).fetchSemanticsNodes().let { nodes ->
            assertTrue("Scan with Google should be hidden when Play services unavailable", nodes.isEmpty())
        }
    }
}
