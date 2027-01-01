package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** S14 (UI-3): the book-split editor at 360x640, text size 1 and 2, English and Tamil. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookSplitEditorLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val spread = Bitmap.createBitmap(600, 420, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    private fun check(found: Float? = 0.42f, onConfirm: (Float) -> Unit = {}) {
        rule.setContent { MaterialTheme { BookSplitEditor(spread, false, found, {}, onConfirm) } }
        rule.waitForIdle()
        for (tag in listOf("split-close", "split-confirm", "split-half-a", "split-half-b", "split-spread")) {
            val b = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag $b inside 360x640", b.left >= 0.dp && b.right <= 360.dp + 0.5.dp && b.top >= 0.dp && b.bottom <= 640.dp + 0.5.dp)
            assertTrue("$tag has size", b.width > 0.dp && b.height > 0.dp)
        }
        assertTrue("spread at least 120 dp", rule.onNodeWithTag("split-spread").getUnclippedBoundsInRoot().height >= 120.dp)
        assertTrue("confirm at least 48 dp", rule.onNodeWithTag("split-confirm").getUnclippedBoundsInRoot().height >= 48.dp)
    }

    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi") @Test fun english1() = check()
    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi", fontScale = 2f) @Test fun english2() = check()
    @Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun tamil1() = check()
    @Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f) @Test fun tamil2() = check()

    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
    @Test fun theLineStartsAtTheDetectedFoldAndSplitHandsItOver() {
        var chosen = -1f
        check(0.42f) { chosen = it }
        rule.onNodeWithTag("split-confirm").performClick()
        assertEquals(0.42f, chosen, 0.001f)
    }
}
