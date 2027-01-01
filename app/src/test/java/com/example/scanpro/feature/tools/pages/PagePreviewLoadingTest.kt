package com.example.scanpro.feature.tools.pages

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A preview page is loading, shown or "can't be shown" with Try again; never a loading picture without an end. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class PagePreviewLoadingTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private fun show(render: suspend (Int, Int) -> Bitmap?) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                OrganizerPreviewPane(
                    mode = "crop", pages = listOf(ThumbnailPageModel(0)), render = render,
                    edits = PageEdits(PreviewCapabilities(canMove = false, canRotate = false, canRemove = false), { _, _ -> }, { _, _ -> }, {}),
                    onRestore = {}, onOpen = {}, saveLabel = "Crop pages", saveEnabled = true, saveReason = null, reasonIsError = false, onSave = {}
                )
            }
        }
        rule.mainClock.advanceTimeBy(500)
    }

    private fun waitFor(shown: () -> Boolean) = rule.waitUntil(5_000) { rule.mainClock.advanceTimeByFrame(); shown() }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun loadingShowsAPictureUntilThePageArrives() {
        val page = CompletableDeferred<Bitmap?>()
        show { _, _ -> page.await() }
        waitFor { has(PAGE_LOADING_TAG) }
        page.complete(Bitmap.createBitmap(72, 101, Bitmap.Config.ARGB_8888))
        waitFor { !has(PAGE_LOADING_TAG) }
        rule.onNodeWithContentDescription("Page 1 as it will be saved", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aPageThatCannotBeDrawnSaysSoAndCanBeTriedAgain() {
        val works = AtomicBoolean(false)
        show { _, _ -> if (works.get()) Bitmap.createBitmap(72, 101, Bitmap.Config.ARGB_8888) else null }
        waitFor { has(PAGE_NOT_SHOWN_TAG) }
        works.set(true)
        rule.onNodeWithText("Try again", useUnmergedTree = true).performClick()
        waitFor { !has(PAGE_NOT_SHOWN_TAG) && !has(PAGE_LOADING_TAG) }
        rule.onNodeWithContentDescription("Page 1 as it will be saved", useUnmergedTree = true).assertExists()
    }
}
