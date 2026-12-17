package com.example.scanpro.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The stored names of folders made with "New folder" (W4-A): no database involved, names matched ignoring case. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ListedFoldersTest {
    private val store = SettingsStore(ApplicationProvider.getApplicationContext<Application>())

    // The settings file is shared by the tests of one run, so each test uses names of its own and looks only at them.
    private suspend fun listed() = store.listedFolders.first()

    @Test fun addedNamesAreKeptTrimmed() = runBlocking {
        store.addListedFolder("  Receipts-a ")
        assertTrue("Receipts-a" in listed())
    }

    @Test fun aNameThatDiffersOnlyInCaseIsNotListedTwice() = runBlocking {
        store.addListedFolder("Taxes-b")
        store.addListedFolder("taxes-b")
        store.addListedFolder("   ")
        assertEquals(1, listed().count { it.equals("taxes-b", ignoreCase = true) })
        assertTrue("" !in listed() && " " !in listed())
    }

    @Test fun removingIgnoresCaseAndLeavesOtherNames() = runBlocking {
        store.addListedFolder("Taxes-c"); store.addListedFolder("Home-c")
        store.removeListedFolder("TAXES-C")
        assertTrue("Home-c" in listed())
        assertTrue(listed().none { it.equals("taxes-c", ignoreCase = true) })
        store.removeListedFolder("Nothing-c")
        assertTrue("Home-c" in listed())
    }

    @Test fun renamingKeepsTheFolderListedUnderTheNewName() = runBlocking {
        store.addListedFolder("Work-d"); store.addListedFolder("Home-d")
        store.renameListedFolder("work-d", "Office-d")
        assertTrue("Office-d" in listed() && "Home-d" in listed())
        assertTrue(listed().none { it.equals("work-d", ignoreCase = true) })
        // A folder that was never listed is not added by a rename.
        store.renameListedFolder("Garage-d", "Shed-d")
        assertTrue("Shed-d" !in listed())
    }
}
