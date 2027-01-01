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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The thumbnail that grows into the document's first page ([sharedDocumentThumbnail]): shared only inside the
 * navigation host's scope and with animations on; otherwise the modifier is left as it was and screens change at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@OptIn(ExperimentalSharedTransitionApi::class)
class DocumentThumbnailTransitionTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun insideAScope(): Modifier? {
        var result: Modifier? = null
        rule.setContent {
            SharedTransitionLayout {
                AnimatedVisibility(visible = true) {
                    CompositionLocalProvider(LocalSharedTransitionScope provides this@SharedTransitionLayout, LocalNavAnimatedScope provides this) {
                        result = Modifier.sharedDocumentThumbnail("d1")
                    }
                }
            }
        }
        rule.waitForIdle()
        return result
    }

    @Test fun notSharedOutsideANavigationScope() {
        var result: Modifier? = null
        rule.setContent { result = Modifier.sharedDocumentThumbnail("d1") }
        rule.waitForIdle()
        assertSame(Modifier, result)
    }

    @Test fun notSharedWithAnimationsOff() {
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertSame(Modifier, insideAScope())
    }

    @Test fun sharedWithAnimationsOnUnderItsOwnKey() {
        assertNotSame(Modifier, insideAScope())
        assertEquals("doc-thumb-d1", sharedDocumentThumbnailKey("d1"))
        // Never the title's key: the two travel separately.
        assertNotEquals(sharedDocumentTitleKey("d1"), sharedDocumentThumbnailKey("d1"))
    }
}
