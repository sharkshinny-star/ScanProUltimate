package com.example.scanpro.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.FilesIntroArt
import com.example.scanpro.core.designsystem.PrivateToolsIntroArt
import com.example.scanpro.core.designsystem.ScanIntroArt
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The owner's report, 2026-12-27: the intro's pictures ran under Skip and the status bar. Only the backdrop may be there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class IntroPictureClearTest {
    @get:Rule val rule = createComposeRule()

    /** The largest jump between neighbours, across and down, in rows [from] until [to]: the soft backdrop has none, a drawing has. */
    private fun edges(bitmap: Bitmap, from: Int, to: Int): Int {
        fun grey(x: Int, y: Int) = bitmap.getPixel(x, y).let { android.graphics.Color.red(it) + android.graphics.Color.green(it) + android.graphics.Color.blue(it) }
        var most = 0
        for (y in from until to - 1) for (x in 0 until bitmap.width - 1) {
            most = maxOf(most, kotlin.math.abs(grey(x, y) - grey(x + 1, y)), kotlin.math.abs(grey(x, y) - grey(x, y + 1)))
        }
        return most
    }

    private fun check(art: @Composable (Modifier, Dp) -> Unit) {
        rule.setContent { art(Modifier.requiredSize(360.dp, 400.dp), 80.dp) }
        rule.mainClock.autoAdvance = false
        val picture = rule.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        // 24 of status bar and the 48 high Skip.
        assertTrue("nothing drawn under Skip: ${edges(picture, 0, 72)}", edges(picture, 0, 72) < 24)
        assertTrue("the picture is below it", edges(picture, 80, 390) > 100)
        assertTrue("and whole: nothing touches the bottom", edges(picture, 398, 400) < 40)
    }

    @Test fun scan() = check { m, clear -> ScanIntroArt(m, clear = clear) }
    @Test fun files() = check { m, clear -> FilesIntroArt(m, clear = clear) }
    @Test fun tools() = check { m, clear -> PrivateToolsIntroArt(m, clear = clear) }
}
