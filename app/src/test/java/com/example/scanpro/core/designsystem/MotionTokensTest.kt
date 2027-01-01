package com.example.scanpro.core.designsystem

import android.app.Application
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** U7 (F397): the motion tokens, the transitions that use them, and no shared title with animations off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@OptIn(ExperimentalSharedTransitionApi::class)
class MotionTokensTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun theThreeDurations() {
        assertEquals(150, MotionTokens.SMALL_MS)
        assertEquals(250, MotionTokens.MEDIUM_MS)
        assertEquals(350, MotionTokens.LARGE_MS)
        // The camera's appearance, which its binding waits for, comes from the tokens too.
        assertEquals(MotionTokens.SMALL_MS, com.example.scanpro.navigation.CameraEnterDuration)
    }

    @Test
    fun noSharedTitleOutsideANavigationScope() {
        var result: Modifier? = null
        rule.setContent { result = Modifier.sharedDocumentTitle("d1") }
        rule.waitForIdle()
        assertSame(Modifier, result)
    }

    private fun insideAScope(): Modifier? {
        var result: Modifier? = null
        rule.setContent {
            SharedTransitionLayout {
                AnimatedVisibility(visible = true) {
                    CompositionLocalProvider(LocalSharedTransitionScope provides this@SharedTransitionLayout, LocalNavAnimatedScope provides this) {
                        result = Modifier.sharedDocumentTitle("d1")
                    }
                }
            }
        }
        rule.waitForIdle()
        return result
    }

    @Test
    fun noSharedTitleWithAnimationsOff() {
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertSame(Modifier, insideAScope())
    }

    @Test
    fun theTitleIsSharedWithAnimationsOn() {
        assertNotSame(Modifier, insideAScope())
        assertEquals("doc-title-d1", sharedDocumentTitleKey("d1"))
    }
}
