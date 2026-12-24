package com.example.scanpro.core.designsystem

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which windows put the controls beside the picture: wider than tall, and wide enough for both (oem-display-2). */
class SidePanelFitsTest {
    @Test fun aNarrowWindowWiderThanTallKeepsTheControlsBelow() {
        for (width in listOf(360, 485, 519)) assertFalse("$width dp", sidePanelFits(landscape = true, widthDp = width))
    }

    @Test fun aPhoneOnItsSideHasThemBeside() {
        for (width in listOf(520, 568, 640, 800)) assertTrue("$width dp", sidePanelFits(landscape = true, widthDp = width))
    }

    @Test fun uprightTheyAreAlwaysBelow() {
        for (width in listOf(360, 520, 800)) assertFalse("$width dp", sidePanelFits(landscape = false, widthDp = width))
    }
}
