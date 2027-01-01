package com.example.scanpro.core.designsystem

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** U9 (F398): the shared sheet header. 360 dp, text at twice the size, dark, a long title: Close stays a whole 48 dp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi", fontScale = 2.0f)
class SheetHeaderTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun aLongTitleKeepsCloseWholeAndOnScreen() {
        var closed = 0
        val title = "Export “Electricity bill for the flat, March and April 2026”"
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.DARK) {
                // On the sheet's own surface, as in the app.
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow) {
                    Box(Modifier.padding(start = 16.dp, end = 4.dp)) {
                        SheetHeader(title, onClose = { closed++ }, subtitle = "3 pages")
                    }
                }
            }
        }
        val close = rule.onNodeWithContentDescription(app.getString(R.string.common_close))
        val b = close.getBoundsInRoot()
        assertTrue("Close is 48 dp: $b", (b.right - b.left) >= 47.5.dp && (b.bottom - b.top) >= 47.5.dp)
        assertTrue("Close inside 360 dp: $b", b.right <= 360.dp)
        val t = rule.onNodeWithText(title).getBoundsInRoot()
        assertTrue("the title stops before Close: $t / $b", t.right <= b.left + 0.5.dp)
        rule.onNodeWithText("3 pages").assertExists()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("u9_sheet_header_dark_2x.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        close.performClick()
        assertEquals(1, closed)
    }

    @Test
    fun noCloseWhenTheSheetHasItsOwnWayOut() {
        rule.setContent { ScanProTheme { SheetHeader("Share PDF", onClose = null) } }
        rule.onNodeWithContentDescription(app.getString(R.string.common_close)).assertDoesNotExist()
    }
}
