package com.example.scanpro.feature.settings

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T50: "Enhance photos automatically" in Settings › Scanning, and the page's enhance flag on disk. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class EnhanceSettingTest {
    @get:Rule val rule = createComposeRule()
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun theFlagIsSavedAndOldPagesReadAsOff() {
        val on = PageAdjustments(brightness = 0.2f, enhance = true)
        assertEquals(on, JsonCodec.decodeAdjustments(JsonCodec.encodeAdjustments(on)))
        val off = PageAdjustments(enhance = false)
        assertEquals(off, JsonCodec.decodeAdjustments(JsonCodec.encodeAdjustments(off)))
        // Saved before T50: no key, or nothing at all. Such pages keep the look they had.
        assertFalse(JsonCodec.decodeAdjustments("""{"brightness":0.0,"contrast":1.0,"saturation":1.0,"shadows":false,"fingers":false}""").enhance)
        assertFalse(JsonCodec.decodeAdjustments("").enhance)
        assertFalse(JsonCodec.decodeAdjustments("not json").enhance)
    }

    @Test
    fun newPagesFollowTheSettingWhichIsOnByDefault() = runBlocking {
        val store = SettingsStore(context)
        assertTrue(store.enhanceNewPages.first())
        assertTrue(store.newPageAdjustments().enhance)
        store.setEnhanceNewPages(false)
        assertFalse(store.newPageAdjustments().enhance)
        store.setEnhanceNewPages(true)
    }

    @Test
    fun theSwitchShowsAndChangesTheSetting() {
        val store = SettingsStore(context)
        runBlocking { store.setEnhanceNewPages(true) }
        rule.setContent { MaterialTheme { EnhanceNewPagesRow(store) } }
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithText("Enhance photos automatically").assertExists() }.isSuccess }
        val row = rule.onNodeWithText("Enhance photos automatically", useUnmergedTree = false)
        // The row and its two lines of explanation stay a bounded height on a 360 dp phone.
        val height = rule.onNodeWithText("Evens out light and shadows", substring = true).fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertTrue("explanation $height dp", height in 10f..120f)
        row.performClick()
        rule.waitUntil(5_000) { runBlocking { !store.enhanceNewPages.first() } }
        assertFalse(runBlocking { store.enhanceNewPages.first() })
        runBlocking { store.setEnhanceNewPages(true) }
    }
}
