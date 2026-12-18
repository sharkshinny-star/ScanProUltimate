package com.example.scanpro.ui

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W6-D: every fixed control (outside a scrolling list) of ten screens stays clear of the status bar, the display
 * cut-out and the navigation bar, with gesture navigation, three-button navigation and a notch. The real screens are
 * rendered at 360 x 800 dp and the bars are delivered to every window of the screen (sheets included) as the system does.
 * A screen that fails is marked @Ignore with the overlap found, to be fixed by the owner of that screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class InsetsSweepTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = Sweep.newRule()

    private fun sweep(screen: SweepScreen, bars: BarSetup) {
        Sweep.show(rule, screen)
        Sweep.applyBars(rule, bars)
        assertTrue("$screen rendered no clickable control, so the sweep would prove nothing", Sweep.controls(rule).isNotEmpty())
        val found = Sweep.underBars(rule, bars)
        assertTrue("$screen with $bars: ${found.size} control(s) under a system bar:\n" + found.joinToString("\n"), found.isEmpty())
    }

    /** The sweep itself: a button drawn in the status bar's band is found, so a pass above means something. */
    @Test fun theSweepFindsAControlUnderTheStatusBar() {
        rule.setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                androidx.compose.material3.Button(onClick = {}, modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.TopStart)) {
                    androidx.compose.material3.Text("Top")
                }
                androidx.compose.material3.Button(onClick = {}, modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomStart)) {
                    androidx.compose.material3.Text("Bottom")
                }
            }
        }
        Sweep.settle(rule)
        Sweep.applyBars(rule, BarSetup.THREE_BUTTON)
        val found = Sweep.underBars(rule, BarSetup.THREE_BUTTON).map { it.label }
        assertTrue(found.toString(), found.containsAll(listOf("\"Top\"", "\"Bottom\"")))
    }

    @Test fun home_gesture() = sweep(SweepScreen.HOME, BarSetup.GESTURE)
    @Test fun home_threeButton() = sweep(SweepScreen.HOME, BarSetup.THREE_BUTTON)
    @Test fun home_cutout() = sweep(SweepScreen.HOME, BarSetup.CUTOUT)
    @Test fun files_gesture() = sweep(SweepScreen.FILES, BarSetup.GESTURE)
    @Test fun files_threeButton() = sweep(SweepScreen.FILES, BarSetup.THREE_BUTTON)
    @Test fun files_cutout() = sweep(SweepScreen.FILES, BarSetup.CUTOUT)
    @Test fun tools_gesture() = sweep(SweepScreen.TOOLS, BarSetup.GESTURE)
    @Test fun tools_threeButton() = sweep(SweepScreen.TOOLS, BarSetup.THREE_BUTTON)
    @Test fun tools_cutout() = sweep(SweepScreen.TOOLS, BarSetup.CUTOUT)
    @Test fun settings_gesture() = sweep(SweepScreen.SETTINGS, BarSetup.GESTURE)
    @Test fun settings_threeButton() = sweep(SweepScreen.SETTINGS, BarSetup.THREE_BUTTON)
    @Test fun settings_cutout() = sweep(SweepScreen.SETTINGS, BarSetup.CUTOUT)
    @Test fun document_gesture() = sweep(SweepScreen.DOCUMENT, BarSetup.GESTURE)
    @Test fun document_threeButton() = sweep(SweepScreen.DOCUMENT, BarSetup.THREE_BUTTON)
    @Test fun document_cutout() = sweep(SweepScreen.DOCUMENT, BarSetup.CUTOUT)
    @Test fun review_gesture() = sweep(SweepScreen.REVIEW, BarSetup.GESTURE)
    @Test fun review_threeButton() = sweep(SweepScreen.REVIEW, BarSetup.THREE_BUTTON)
    @Test fun review_cutout() = sweep(SweepScreen.REVIEW, BarSetup.CUTOUT)
    @Test fun scanSavedSheet_gesture() = sweep(SweepScreen.SCAN_SAVED_SHEET, BarSetup.GESTURE)
    @Test fun scanSavedSheet_threeButton() = sweep(SweepScreen.SCAN_SAVED_SHEET, BarSetup.THREE_BUTTON)
    @Test fun scanSavedSheet_cutout() = sweep(SweepScreen.SCAN_SAVED_SHEET, BarSetup.CUTOUT)
    @Test fun chooseAFileSheet_gesture() = sweep(SweepScreen.CHOOSE_A_FILE_SHEET, BarSetup.GESTURE)
    @Test fun chooseAFileSheet_threeButton() = sweep(SweepScreen.CHOOSE_A_FILE_SHEET, BarSetup.THREE_BUTTON)
    @Test fun chooseAFileSheet_cutout() = sweep(SweepScreen.CHOOSE_A_FILE_SHEET, BarSetup.CUTOUT)
    @Test fun saving_gesture() = sweep(SweepScreen.SAVING, BarSetup.GESTURE)
    @Test fun saving_threeButton() = sweep(SweepScreen.SAVING, BarSetup.THREE_BUTTON)
    @Test fun saving_cutout() = sweep(SweepScreen.SAVING, BarSetup.CUTOUT)
    @Test fun cameraPermission_gesture() = sweep(SweepScreen.CAMERA_PERMISSION, BarSetup.GESTURE)
    @Test fun cameraPermission_threeButton() = sweep(SweepScreen.CAMERA_PERMISSION, BarSetup.THREE_BUTTON)
    @Test fun cameraPermission_cutout() = sweep(SweepScreen.CAMERA_PERMISSION, BarSetup.CUTOUT)
}
