package com.example.scanpro.core.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Long file names keep their end: "Programming notes..._protected" and "..._unlocked" were the same words in Recent. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi")
class FileNameTextTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theEndIsKept() {
        val cut = cutInTheMiddle("Programming for problem solving using C_protected", 30)
        assertTrue(cut, cut.startsWith("Programming") && cut.endsWith("_protected") && cut.length <= 30)
        assertEquals("short.pdf", cutInTheMiddle("short.pdf", 30))
        assertTrue(cutInTheMiddle("ab", 1).isNotEmpty())
        // An emoji on the cut is left out whole.
        for (fits in 4..24) assertTrue(cutInTheMiddle("\uD83D\uDE00".repeat(20), fits).isNotEmpty() && !cutInTheMiddle("\uD83D\uDE00".repeat(20), fits).contains(Regex("[\\uD800-\\uDBFF](?![\\uDC00-\\uDFFF])")))
    }

    @Test fun aLongNameFitsItsLinesAndIsReadInFull() {
        val name = "Programming for problem solving using C, unit one to five, lab record_protected"
        rule.setContent { MaterialTheme { FileNameText(name, MaterialTheme.typography.titleSmall, 2, Modifier.width(150.dp).testTag("n")) } }
        rule.waitForIdle()
        rule.onNodeWithTag("n").assertTextEquals(name)
        val box = rule.onNodeWithTag("n").getUnclippedBoundsInRoot()
        assertTrue("two lines: ${box.bottom - box.top}", (box.bottom - box.top) < 46.dp)
    }
}
