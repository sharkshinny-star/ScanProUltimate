package com.example.scanpro.feature.tools

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.prefs.ToolUiPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Old Add image and Watermark pins and recents keep their half of the merged Stamp & watermark tool. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StampModeMemoryTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var prefs: ToolUiPrefs

    @Before fun clean() {
        context.getSharedPreferences(ToolUiPrefs.FILE, 0).edit().clear().commit()
        prefs = ToolUiPrefs(context)
    }

    private fun usage(vararg entries: Pair<String, Long>) = entries.associate { (id, at) -> id to MostUsed.Entry(1.0, at) }

    @Test fun anOldPinKeepsItsHalf() {
        assertEquals(StampMode.EVERY_PAGE, StampModeMemory.legacyPinMode(listOf("merge", "watermark")))
        assertEquals(StampMode.ON_PAGE, StampModeMemory.legacyPinMode(listOf("add_image")))
        assertNull(StampModeMemory.legacyPinMode(listOf("merge", STAMP_WATERMARK_ID)))
    }

    @Test fun anOldRecentUseKeepsTheHalfOfTheLatestRun() {
        assertEquals(StampMode.ON_PAGE, StampModeMemory.legacyRecentMode(usage("watermark" to 10L, "add_image" to 20L)))
        assertNull(StampModeMemory.legacyRecentMode(usage("merge" to 5L)))
    }

    @Test fun aPinnedToolOpensThePinsHalfAndOtherwiseTheLastRuns() {
        assertEquals(StampMode.ON_PAGE, StampModeMemory.modeFor(true, StampMode.ON_PAGE, StampMode.EVERY_PAGE))
        assertEquals(StampMode.EVERY_PAGE, StampModeMemory.modeFor(false, StampMode.ON_PAGE, StampMode.EVERY_PAGE))
        assertEquals(StampMode.ON_PAGE, StampModeMemory.modeFor(false, StampMode.ON_PAGE, null))
        assertNull(StampModeMemory.modeFor(true, null, null))
    }

    @Test fun migrationStoresEachHalfOnceAndNeverOverwrites() {
        StampModeMemory.migrate(prefs, listOf("watermark"), usage("add_image" to 1L))
        prefs.putString("pinned", "$STAMP_WATERMARK_ID")
        assertEquals("a pinned tile opens the old pin's half", StampMode.EVERY_PAGE, StampModeMemory.opening(prefs))
        // A second migration from different old data changes nothing.
        StampModeMemory.migrate(prefs, listOf("add_image"), usage("watermark" to 9L))
        assertEquals(StampMode.EVERY_PAGE, StampModeMemory.opening(prefs))
        // Not pinned: the last run's half, which a new run replaces.
        prefs.putString("pinned", "merge")
        assertEquals(StampMode.ON_PAGE, StampModeMemory.opening(prefs))
        StampModeMemory.rememberRun(prefs, StampMode.EVERY_PAGE)
        assertEquals(StampMode.EVERY_PAGE, StampModeMemory.opening(prefs))
    }
}
