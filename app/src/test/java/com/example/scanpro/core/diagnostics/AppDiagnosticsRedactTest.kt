package com.example.scanpro.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A support report must not carry the app's folder paths, other apps' links or exported file names. */
class AppDiagnosticsRedactTest {
    private val paths = listOf("/data/user/0/com.example.scanpro/files", "/data/user/0/com.example.scanpro/cache")
    private val pkg = "com.example.scanpro"

    @Test
    fun appFolderPathsAreReplaced() {
        val out = AppDiagnostics.redactPaths("failed: /data/user/0/com.example.scanpro/files/documents/abc/page.jpg", paths, pkg)
        assertEquals("failed: <app>/documents/abc/page.jpg", out)
    }

    @Test
    fun exportedFileNamesComeFromTitlesSoTheyAreHidden() {
        val out = AppDiagnostics.redactPaths("wrote /data/user/0/com.example.scanpro/cache/exports/Passport scan.pdf done", paths, pkg)
        assertTrue(out.contains("exports/<file>"))
        assertFalse(out.contains("Passport"))
        // The whole name, not only up to its first space.
        assertFalse(out.contains("scan.pdf"))
        assertTrue(out.endsWith("exports/<file> done"))
    }

    @Test
    fun otherAppsLinksAreHidden() {
        val out = AppDiagnostics.redactPaths("opened content://com.android.providers.media/document/1234 ok", paths, pkg)
        assertEquals("opened <content-uri> ok", out)
    }

    @Test
    fun otherUsersDataFolderIsReplacedToo() {
        val out = AppDiagnostics.redactPaths("/data/user/10/com.example.scanpro/databases/x", paths, pkg)
        assertEquals("<app>/databases/x", out)
    }

    @Test
    fun plainTextIsUntouched() {
        assertEquals("Heap Memory: 40MB used", AppDiagnostics.redactPaths("Heap Memory: 40MB used", paths, pkg))
    }

    @Test
    fun filesInSharedStorageAreHidden() {
        // Review 2026-12-19 #7.
        val out = AppDiagnostics.redactPaths("/storage/emulated/0/Download/Passport Jane Doe.pdf: open failed: ENOENT", paths, pkg)
        assertEquals("<file>: open failed: ENOENT", out)
        assertEquals("at <file> x", AppDiagnostics.redactPaths("at /sdcard/DCIM/IMG_1.jpg x", paths, pkg))
    }
}
