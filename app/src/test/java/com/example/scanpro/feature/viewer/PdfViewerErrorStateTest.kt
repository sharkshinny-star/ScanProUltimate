package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * e2e-ux-2: a file that cannot be opened (here a link to a file that is gone) shows the error state with a Back
 * button in the content area, at least 48 dp tall and no wider than 360 dp, that leaves the viewer once.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class PdfViewerErrorStateTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun errorStateOffersABackButtonThatLeavesOnce() {
        val missing = File(folder.root, "gone.pdf")
        var backs = 0
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfViewerScreen(
                    title = "gone.pdf",
                    pdfUri = Uri.fromFile(missing),
                    onBack = { backs++ },
                    onShare = {}
                )
            }
        }
        val couldntOpen = ctx.getString(R.string.viewer_file_couldnt_open)
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(couldntOpen)).fetchSemanticsNodes().isNotEmpty() }

        // The content-area button (the top-bar arrow has only a content description, not text).
        val back = rule.onNode(hasText(ctx.getString(R.string.common_back)) and hasClickAction())
        back.assertIsDisplayed()
        val b = back.getUnclippedBoundsInRoot()
        assertTrue("Back height ${b.bottom - b.top} under 48 dp", (b.bottom - b.top) >= 48.dp)
        assertTrue("Back width ${b.right - b.left} over 360 dp", (b.right - b.left) <= 360.5.dp)
        assertTrue("Back $b outside the 411 dp screen", b.left >= 0.dp && b.right <= 411.dp)

        back.performClick()
        rule.waitForIdle()
        assertEquals(1, backs)
    }
}
