package com.example.scanpro.scanner.ui

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentDialog
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

internal abstract class IdCopiesDialogChecks {
    @get:Rule val rule = createComposeRule()
    protected val chosen = mutableListOf<Int>()
    protected var dismissed = 0

    protected fun show(fontScale: Float) = rule.setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) { IdCopiesDialog(onChoose = { chosen += it }, onDismiss = { dismissed++ }) }
        }
    }

    /** The question can be read to its end, and both answers are whole, on screen, apart and at least 48 dp. */
    protected fun checkLayout(fontScale: Float) {
        show(fontScale)
        rule.onNodeWithTag(ID_COPIES_MESSAGE_TAG).performScrollTo().assertIsDisplayed()
        val window = rule.onNode(isDialog()).getUnclippedBoundsInRoot()
        assertTrue("dialog $window", window.width <= 360.dp + 0.5.dp && window.height <= 640.dp + 0.5.dp)
        val buttons = listOf(ID_COPIES_NO_TAG, ID_COPIES_YES_TAG).map { tag ->
            val bounds = rule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag $bounds", bounds.height >= 48.dp && bounds.width >= 48.dp && bounds.height < 160.dp)
            assertTrue("$tag $bounds in $window", bounds.left >= window.left && bounds.right <= window.right && bounds.bottom <= window.bottom)
            bounds
        }
        assertTrue("No before Yes", buttons[0].right <= buttons[1].left || buttons[0].bottom <= buttons[1].top || buttons[1].bottom <= buttons[0].top)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
internal class IdCopiesDialogTest : IdCopiesDialogChecks() {
    private fun SemanticsNodeInteraction.says(text: String) = assertTextEquals(text)

    @Test fun itAsksInTheOwnersWordsAndNoIsOneRowYesIsTwo() {
        show(1f)
        rule.onNodeWithTag(ID_COPIES_MESSAGE_TAG).says("Do you want two copies of the ID card scans on a single page?")
        rule.onNodeWithTag(ID_COPIES_NO_TAG).says("No").performClick()
        rule.onNodeWithTag(ID_COPIES_YES_TAG).says("Yes").performClick()
        assertEquals(listOf(1, 2), chosen)
        assertEquals(0, dismissed)
    }

    @Test fun backDismissesWithoutAnAnswer() {
        show(1f)
        rule.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, dismissed)
        assertTrue(chosen.isEmpty())
    }

    @Test fun layoutAtNormalText() = checkLayout(1f)
    @Test fun layoutAtDoubleText() = checkLayout(2f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
internal class IdCopiesDialogTamilTest : IdCopiesDialogChecks() {
    @Test fun layoutAtNormalText() = checkLayout(1f)
    @Test fun layoutAtDoubleText() = checkLayout(2f)
}
