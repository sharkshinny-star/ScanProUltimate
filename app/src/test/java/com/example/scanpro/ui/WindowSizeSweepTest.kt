package com.example.scanpro.ui

import android.app.Application
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W6-D: at 840 x 900 dp (unfolded foldable), 600 x 960 dp (small tablet) and 1280 x 800 dp (large tablet on its side) every
 * fixed control (outside a scrolling list) of ten screens is inside the window and bounded: not wider than the window
 * and not stretched to more than 60 % of its height (F294). A screen that fails is marked @Ignore with what was found.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class WindowSizeSweepTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = Sweep.newRule()

    private fun sweep(screen: SweepScreen) {
        Sweep.show(rule, screen)
        val found = Sweep.unboundedOrHidden(rule)
        assertTrue("$screen: ${found.size} control(s) not bounded or not visible:\n" + found.joinToString("\n"), found.isEmpty())
    }

    /** The sweep itself: the window has the asked size, and a button stretched over it is found. */
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun theSweepSeesTheWindowSizeAndAStretchedControl() {
        rule.setContent {
            androidx.compose.material3.Button(onClick = {}, modifier = androidx.compose.ui.Modifier.fillMaxWidth().fillMaxHeight(0.7f)) { androidx.compose.material3.Text("Huge") }
        }
        Sweep.settle(rule)
        val (w, h) = Sweep.window()
        org.junit.Assert.assertEquals(2560f, w, 1f)
        org.junit.Assert.assertEquals(1600f, h, 1f)
        val found = Sweep.unboundedOrHidden(rule)
        assertTrue(found.toString(), found.any { it.label == "\"Huge\"" })
    }

    @Config(qualifiers = "w840dp-h900dp-xhdpi") @Test fun home_w840h900() = sweep(SweepScreen.HOME)
    @Config(qualifiers = "w600dp-h960dp-xhdpi") @Test fun home_w600h960() = sweep(SweepScreen.HOME)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun home_w1280h800() = sweep(SweepScreen.HOME)
    @Config(qualifiers = "w840dp-h900dp-xhdpi") @Test fun files_w840h900() = sweep(SweepScreen.FILES)
    @Config(qualifiers = "w600dp-h960dp-xhdpi") @Test fun files_w600h960() = sweep(SweepScreen.FILES)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun files_w1280h800() = sweep(SweepScreen.FILES)
    @Config(qualifiers = "w840dp-h900dp-xhdpi") @Test fun tools_w840h900() = sweep(SweepScreen.TOOLS)
    @Config(qualifiers = "w600dp-h960dp-xhdpi") @Test fun tools_w600h960() = sweep(SweepScreen.TOOLS)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun tools_w1280h800() = sweep(SweepScreen.TOOLS)
    @Config(qualifiers = "w840dp-h900dp-xhdpi") @Test fun settings_w840h900() = sweep(SweepScreen.SETTINGS)
    @Config(qualifiers = "w600dp-h960dp-xhdpi") @Test fun settings_w600h960() = sweep(SweepScreen.SETTINGS)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun settings_w1280h800() = sweep(SweepScreen.SETTINGS)
    @Config(qualifiers = "w840dp-h900dp-xhdpi") @Test fun document_w840h900() = sweep(SweepScreen.DOCUMENT)
    @Config(qualifiers = "w600dp-h960dp-xhdpi") @Test fun document_w600h960() = sweep(SweepScreen.DOCUMENT)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun document_w1280h800() = sweep(SweepScreen.DOCUMENT)
    @Config(qualifiers = "w840dp-h900dp-xhdpi") @Test fun review_w840h900() = sweep(SweepScreen.REVIEW)
    @Config(qualifiers = "w600dp-h960dp-xhdpi") @Test fun review_w600h960() = sweep(SweepScreen.REVIEW)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun review_w1280h800() = sweep(SweepScreen.REVIEW)
    @Config(qualifiers = "w840dp-h900dp-xhdpi") @Test fun scanSavedSheet_w840h900() = sweep(SweepScreen.SCAN_SAVED_SHEET)
    @Config(qualifiers = "w600dp-h960dp-xhdpi") @Test fun scanSavedSheet_w600h960() = sweep(SweepScreen.SCAN_SAVED_SHEET)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun scanSavedSheet_w1280h800() = sweep(SweepScreen.SCAN_SAVED_SHEET)
    @Config(qualifiers = "w840dp-h900dp-xhdpi") @Test fun chooseAFileSheet_w840h900() = sweep(SweepScreen.CHOOSE_A_FILE_SHEET)
    @Config(qualifiers = "w600dp-h960dp-xhdpi") @Test fun chooseAFileSheet_w600h960() = sweep(SweepScreen.CHOOSE_A_FILE_SHEET)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun chooseAFileSheet_w1280h800() = sweep(SweepScreen.CHOOSE_A_FILE_SHEET)
    @Config(qualifiers = "w840dp-h900dp-xhdpi") @Test fun saving_w840h900() = sweep(SweepScreen.SAVING)
    @Config(qualifiers = "w600dp-h960dp-xhdpi") @Test fun saving_w600h960() = sweep(SweepScreen.SAVING)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun saving_w1280h800() = sweep(SweepScreen.SAVING)
    @Config(qualifiers = "w840dp-h900dp-xhdpi") @Test fun cameraPermission_w840h900() = sweep(SweepScreen.CAMERA_PERMISSION)
    @Config(qualifiers = "w600dp-h960dp-xhdpi") @Test fun cameraPermission_w600h960() = sweep(SweepScreen.CAMERA_PERMISSION)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") @Test fun cameraPermission_w1280h800() = sweep(SweepScreen.CAMERA_PERMISSION)
}
