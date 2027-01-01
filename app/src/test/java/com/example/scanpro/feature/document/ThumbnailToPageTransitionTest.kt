package com.example.scanpro.feature.document

import android.app.Application
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.LocalNavAnimatedScope
import com.example.scanpro.core.designsystem.LocalSharedTransitionScope
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.feature.library.DocumentGridCard
import com.example.scanpro.feature.library.DocumentListCard
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Both ends of the thumbnail transition are wired: the real Files card and the real document page find each other
 * (the shared transition runs) when the page is the document's first, both ways, and not for any other page or with
 * animations off. The page card has no shared title, so a running transition can only be the thumbnail's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
@OptIn(ExperimentalSharedTransitionApi::class)
class ThumbnailToPageTransitionTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private var pageOpen by mutableStateOf(false)
    private lateinit var shared: SharedTransitionScope
    private val document = DocumentSummary("d1", "Invoice", 1L, 2L, "", 2, null, 4096L)
    private val page = ScanPage(id = "p1", documentId = "d1", position = 0, sourcePath = "", imagePath = "")

    private fun show(grid: Boolean = false, sharedDocumentId: String? = "d1") {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                SharedTransitionLayout {
                    shared = this
                    AnimatedContent(pageOpen, label = "screens") { open ->
                        CompositionLocalProvider(LocalSharedTransitionScope provides this@SharedTransitionLayout, LocalNavAnimatedScope provides this) {
                            when {
                                open -> LargePageCard(page, 0, 2, enabled = true, height = 400.dp, onOpen = {}, onOptions = {}, sharedDocumentId = sharedDocumentId)
                                grid -> DocumentGridCard(document, selected = false, onClick = {}, onLongClick = {})
                                else -> DocumentListCard(document, selected = false, onClick = {}, onLongClick = {})
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    /** Changes screens and says whether the shared transition ran part-way through. */
    private fun transitionRuns(open: Boolean): Boolean {
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { pageOpen = open }
        rule.waitForIdle()
        var ran = false
        repeat(12) {
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
            ran = ran || shared.isTransitionActive
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertFalse("the transition ends", shared.isTransitionActive)
        return ran
    }

    @Test fun `the list thumbnail grows into the first page and shrinks back`() {
        show()
        assertTrue("opening", transitionRuns(open = true))
        assertTrue("returning", transitionRuns(open = false))
    }

    @Test fun `the grid thumbnail grows into the first page and shrinks back`() {
        show(grid = true)
        assertTrue("opening", transitionRuns(open = true))
        assertTrue("returning", transitionRuns(open = false))
    }

    @Test fun `another page of the document is not shared`() {
        show(sharedDocumentId = null)
        assertFalse(transitionRuns(open = true))
    }

    @Test fun `with animations off the screens change at once`() {
        Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Application>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        show()
        assertFalse(transitionRuns(open = true))
    }
}
