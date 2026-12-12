package com.example.scanpro.data.prefs

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** C6: each store reads and writes the same file and keys the app used before the stores existed, so nothing migrates. */
@RunWith(RobolectricTestRunner::class)
class PrefsStoresCompatibilityTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun raw(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    @Test fun scannerPrefsUseScannerPrefsFile() {
        val store = ScannerPrefs(context)
        store.edit { putString("flash", "TORCH"); putBoolean("grid", true) }
        assertEquals("TORCH", raw("scanner_prefs").getString("flash", null))
        assertTrue(raw("scanner_prefs").getBoolean("grid", false))
        raw("scanner_prefs").edit().putBoolean("level", true).commit()
        assertTrue(store.getBoolean("level", false))
        assertTrue(store.contains("level"))
        store.remove(listOf("level", "grid"))
        assertFalse(raw("scanner_prefs").contains("level"))
        assertFalse(raw("scanner_prefs").contains("grid"))
    }

    @Test fun toolUiPrefsUseToolsUiFile() {
        val store = ToolUiPrefs(context)
        store.putString("last_ocr_script", "LATIN")
        store.putInt("split_mode", 3)
        store.putBoolean("pdf_to_excel_one_sheet", true)
        assertEquals("LATIN", raw("tools_ui").getString("last_ocr_script", null))
        assertEquals(3, raw("tools_ui").getInt("split_mode", 0))
        assertTrue(raw("tools_ui").getBoolean("pdf_to_excel_one_sheet", false))
        assertTrue(store.contains("split_mode"))
        assertEquals(7, store.getInt("missing", 7))
    }

    @Test fun translationDownloadPrefsUseOneBooleanPerTag() {
        val store = TranslationDownloadPrefs(context)
        assertFalse(store.isApproved("fr"))
        store.approve("fr")
        assertTrue(raw("translation_downloads").getBoolean("fr", false))
        raw("translation_downloads").edit().putBoolean("de", true).commit()
        assertTrue(store.isApproved("de"))
    }

    @Test fun phoneFilesAccessPrefsUseAskedKey() {
        val store = PhoneFilesAccessPrefs(context)
        assertFalse(store.askedExternalStorage)
        store.askedExternalStorage = true
        assertTrue(raw("phone_files_access").getBoolean("asked_external_storage", false))
    }

    @Test fun phoneFilesPrefsUseGridKey() {
        val store = PhoneFilesPrefs(context)
        assertFalse(store.grid)
        store.grid = true
        assertTrue(raw("phone_files").getBoolean("grid", false))
    }
}
