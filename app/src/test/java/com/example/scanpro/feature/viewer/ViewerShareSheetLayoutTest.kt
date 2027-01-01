package com.example.scanpro.feature.viewer

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** UI-3: the viewer's Share sheet at phone width (360 x 640), font scale 1 and 2, English and Tamil. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ViewerShareSheetLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    private var shared: ViewerShareChoice? = null

    private fun show(size: Long = 20_000_000L) {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ViewerShareSheet(
                    fileName = "Very_Long_Invoice_Statement_2026_Final_Version.pdf", sizeBytes = size, pageCount = 12,
                    smallerBytes = 2_800_000L, busy = false, thumbnail = { null },
                    onShare = { shared = it }, onDismiss = {},
                    // M6: the longest Pictures line (it says pictures open without a password) must fit too.
                    passwordProtected = true
                )
            }
        }
    }

    private fun check() {
        val screenW = 360.dp
        val go = rule.onNodeWithTag("viewer-share-go")
        go.performScrollToCompat()
        go.assertIsDisplayed()
        val b = go.getUnclippedBoundsInRoot()
        assertTrue("button at least 48dp tall: ${b.bottom - b.top}", (b.bottom - b.top) >= 48.dp)
        assertTrue("button inside screen: $b", b.left >= 0.dp && b.right <= screenW)
        rule.onNodeWithTag("share-large-notice").assertExists()
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performScrollToCompat() =
        runCatching { performScrollTo() }

    @Test fun english_fontScale1() { show(); check() }
    @Test @Config(fontScale = 2f) fun english_fontScale2() { show(); check() }
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun tamil_fontScale1() { show(); check() }
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f) fun tamil_fontScale2() { show(); check() }

    @Test
    fun `whole PDF is preselected so one tap shares it`() {
        show()
        rule.onNodeWithTag("viewer-share-go").performClick()
        assertEquals(ViewerShareChoice(ViewerShareMode.WHOLE), shared)
    }

    @Test
    fun `selected pages from a range are handed back`() {
        show(size = 2_000_000L)
        rule.onNodeWithText("Selected pages").performClick()
        rule.onNodeWithTag("viewer-share-range").performTextInput("2-3, 5")
        rule.onNodeWithTag("viewer-share-go").performClick()
        assertEquals(ViewerShareChoice(ViewerShareMode.PAGES, listOf(2, 3, 5)), shared)
    }
}
