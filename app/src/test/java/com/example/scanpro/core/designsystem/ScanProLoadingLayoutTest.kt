package com.example.scanpro.core.designsystem

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.scenes.LoadingKind
import com.example.scanpro.core.designsystem.scenes.ScanProLoading
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The shared loading state: nothing for the first 250 ms, then a fixed-size brand visual per kind that does not
 * stretch even inside a parent that fills the screen; and the motion setting followed while the app is open.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi", application = Application::class)
class ScanProLoadingLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(kind: LoadingKind, loading: () -> Boolean = { true }) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) {
                        ScanProLoading(loading = loading(), kind = kind, modifier = Modifier.testTag("loading"))
                    }
                }
            }
        }
    }

    /** Advances in short steps, settling first, so a state change made from the test is picked up on the next frame. */
    private fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(minOf(50L, left))
            left -= 50L
        }
    }

    private fun assertBounded(maxWidth: Dp, maxHeight: Dp) {
        val bounds = compose.onNodeWithTag("loading").getUnclippedBoundsInRoot()
        assertTrue("width ${bounds.width}", bounds.width in 1.dp..maxWidth)
        assertTrue("height ${bounds.height}", bounds.height in 1.dp..maxHeight)
    }

    @Test
    fun `nothing shows for the first 250 ms, then the page loader at its own size`() {
        show(LoadingKind.Page)
        advance(150)
        compose.onNodeWithTag("loading").assertDoesNotExist()
        advance(400)
        assertBounded(maxWidth = 120.dp, maxHeight = 120.dp)
    }

    @Test
    fun `each kind keeps a bounded size inside a full-screen parent`() {
        val limits = mapOf(
            LoadingKind.Task to 160.dp,
            LoadingKind.Inline to 40.dp,
            LoadingKind.Thumbnail to 56.dp
        )
        var kind by mutableStateOf(LoadingKind.Task)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Box(Modifier.fillMaxWidth().height(600.dp)) {
                    ScanProLoading(loading = true, kind = kind, modifier = Modifier.testTag("loading"))
                }
            }
        }
        for ((k, limit) in limits) {
            kind = k
            advance(600)
            assertBounded(limit, limit)
        }
    }

    @Test
    fun `quick work never shows, and a shown loader stays its minimum`() {
        var loading by mutableStateOf(true)
        show(LoadingKind.Inline) { loading }
        advance(100)
        loading = false
        advance(800)
        compose.onNodeWithTag("loading").assertDoesNotExist()

        loading = true
        advance(400)
        compose.onNodeWithTag("loading").assertExists()
        // Finished just after it appeared: it stays for its minimum rather than flashing.
        loading = false
        advance(200)
        compose.onNodeWithTag("loading").assertExists()
        advance(800)
        compose.onNodeWithTag("loading").assertDoesNotExist()
    }

    @Test
    fun `turning animations off while the app is open reaches the readers`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        var seen: Boolean? = null
        compose.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides rememberLiveMotionEnabled()) {
                seen = rememberMotionEnabled()
            }
        }
        compose.waitForIdle()
        assertEquals(true, seen)
        compose.runOnUiThread {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            context.contentResolver.notifyChange(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), null)
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        compose.waitForIdle()
        assertFalse(seen!!)
    }
}
