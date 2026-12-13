package com.example.scanpro.scanner

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.ExposureSliderRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The exposure row reads the index itself, so a step does not recompose the camera screen that hosts it (R61). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ExposureSliderRowTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var hostRecompositions = 0
    private var state = mutableIntStateOf(0)
    private val received = mutableListOf<Int>()

    private fun show(fontScale: Float = 1f) {
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    SideEffect { hostRecompositions++ }
                    ExposureSliderRow(index = { state.intValue }, min = -4, max = 4, onChange = { received += it; state.intValue = it })
                }
            }
        }
    }

    @Test
    fun stepUpdatesLabelWithoutRecomposingHost() {
        show()
        compose.waitForIdle()
        val before = hostRecompositions
        compose.onNodeWithContentDescription(app.getString(R.string.scan_exposure))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        compose.waitForIdle()
        compose.onNodeWithText("+2").assertExists()
        assertEquals(listOf(2), received)
        assertEquals(before, hostRecompositions)
    }

    @Test
    fun rowKeepsOneBoundedHeightAtLargeFont() {
        show(fontScale = 2f)
        compose.onNodeWithContentDescription(app.getString(R.string.scan_exposure)).assertHeightIsAtLeast(1.dp)
        val h = compose.onNodeWithText("0").fetchSemanticsNode().boundsInRoot.height
        assertTrue("row height $h", h in 1f..400f)
    }
}
