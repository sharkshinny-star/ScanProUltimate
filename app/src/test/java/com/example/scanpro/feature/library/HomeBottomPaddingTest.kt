package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.data.LibraryOverview
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The raised scan button never covers the Recent cards' titles once Home is scrolled to its end (360 dp, 200 % text). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class HomeBottomPaddingTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private val overview = LibraryOverview(
        recent = (1..6).map {
            DocumentSummary(
                id = "d$it", title = "Recent document number $it with a long name", createdAt = 1000L, updatedAt = 2000L + it,
                pdfPath = "", pageCount = 1, coverPath = null, sizeBytes = 1024L
            )
        },
        documentCount = 6, favoriteCount = 0, folders = emptyList(), revision = 1L
    )

    @Test fun lastRecentTitlesEndAboveTheScanButton() {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) { LibraryScreenForTest(overview = overview) }
            }
        }
        compose.waitForIdle()
        val list = compose.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performScrollToIndex(4)
        compose.waitForIdle()
        val scan = compose.onNode(hasContentDescription(app.getString(R.string.lib_scan)) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val titles = compose.onAllNodes(hasText("Recent document number", substring = true)).fetchSemanticsNodes()
            .map { it.boundsInRoot }.filter { it.right > 0f && it.left < 360f * compose.density.density && it.bottom > 0f }
        assertTrue("no Recent title is on screen", titles.isNotEmpty())
        titles.forEach { t ->
            val overlapsSideways = t.right > scan.left && t.left < scan.right
            assertTrue("a Recent title (${t.top}..${t.bottom}) runs under the scan button (${scan.top})", !overlapsSideways || t.bottom <= scan.top)
        }
    }
}
