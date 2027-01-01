package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.REVIEW_ACTION_ROW_TAG
import com.example.scanpro.scanner.ui.REVIEW_CARD_LAYOUT_TAG
import com.example.scanpro.scanner.ui.REVIEW_PAGE_AREA_TAG
import com.example.scanpro.scanner.ui.REVIEW_SAVE_BUTTON_TAG
import com.example.scanpro.scanner.ui.ScanReviewScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Card layout" on the real review of a composed ID card, at 360 x 640: a whole button that leaves the page and the actions room. */
internal abstract class ReviewCardLayoutChecks {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private var opened = 0

    private fun show(fontScale: Float, idPage: Boolean) {
        val file = folder.newFile("id.jpg")
        file.outputStream().use {
            Bitmap.createBitmap(700, 990, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }.compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        val uri = Uri.fromFile(file)
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) {
                    ScanReviewScreen(
                        pages = remember { mutableStateListOf(uri) },
                        quads = remember { mutableStateMapOf(uri.toString() to CropQuad.DEFAULT) },
                        filters = remember { mutableStateMapOf<String, PageFilter>() },
                        defaultFilter = PageFilter.ORIGINAL, onDefaultFilterChange = {},
                        index = 0, processing = false, onIndexChange = {}, onAdd = {}, onBack = {}, onDone = {}, onRetake = {},
                        onRetakeIdSide = if (idPage) ({ _ -> }) else null, onCardLayout = if (idPage) ({ opened++ }) else null,
                    )
                }
            }
        }
        compose.waitForReviewPage()
    }

    protected fun checkLayout(fontScale: Float) {
        show(fontScale, idPage = true)
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val button = compose.onNodeWithTag(REVIEW_CARD_LAYOUT_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("button $button", button.height >= 48.dp && button.height < 120.dp && button.left >= 0.dp && button.right <= root.right)
        val actions = compose.onNodeWithTag(REVIEW_ACTION_ROW_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("above the actions", button.bottom <= actions.top + 0.5.dp)
        assertTrue("actions on screen", actions.bottom <= root.bottom + 0.5.dp && actions.height >= 48.dp)
        assertTrue(compose.onNodeWithTag(REVIEW_SAVE_BUTTON_TAG).assertIsDisplayed().getUnclippedBoundsInRoot().bottom <= root.bottom + 0.5.dp)
        val page = compose.onNodeWithTag(REVIEW_PAGE_AREA_TAG).getUnclippedBoundsInRoot()
        assertTrue("page area $page", page.height >= 120.dp && page.width >= 300.dp)
        compose.onNodeWithTag(REVIEW_CARD_LAYOUT_TAG).performClick()
        assertEquals(1, opened)
    }

    /** Beside the page the tools scroll as one: the button is reached there, whole, inside its column. */
    protected fun checkLandscape(fontScale: Float) {
        show(fontScale, idPage = true)
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val button = compose.onNodeWithTag(REVIEW_CARD_LAYOUT_TAG).performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
        val page = compose.onNodeWithTag(REVIEW_PAGE_AREA_TAG).getUnclippedBoundsInRoot()
        assertTrue("button $button", button.height >= 48.dp && button.height < 120.dp && button.left >= page.right - 0.5.dp && button.right <= root.right)
        compose.onNodeWithTag(REVIEW_CARD_LAYOUT_TAG).performClick()
        assertEquals(1, opened)
    }

    protected fun checkOtherPages() {
        show(1f, idPage = false)
        assertEquals(0, compose.onAllNodes(hasTestTag(REVIEW_CARD_LAYOUT_TAG)).fetchSemanticsNodes().size)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
internal class ReviewCardLayoutActionTest : ReviewCardLayoutChecks() {
    @Test fun atNormalText() = checkLayout(1f)
    @Test fun atDoubleText() = checkLayout(2f)
    @Test fun notOnAnyOtherPage() = checkOtherPages()

    @Config(qualifiers = "w640dp-h360dp-land-xxhdpi")
    @Test fun inLandscape() = checkLandscape(1f)

    @Config(qualifiers = "w640dp-h360dp-land-xxhdpi")
    @Test fun inLandscapeAtDoubleText() = checkLandscape(2f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
internal class ReviewCardLayoutActionTamilTest : ReviewCardLayoutChecks() {
    @Test fun atNormalText() = checkLayout(1f)
    @Test fun atDoubleText() = checkLayout(2f)
}
