package com.example.scanpro.feature.phonepdfs

import android.Manifest
import android.app.Application
import android.os.Looper
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.ToolResultsStore
import java.util.Collections
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * speed-7: a newly found list is filtered and sorted in the background before it is shown, not in the frame that shows it.
 * Android 10 config: there the file access is an ordinary permission Robolectric can grant.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class PhoneFilesRefreshOffMainTest {
    @After fun tearDown() {
        PhoneFiles.onSort = null
    }

    @Test
    fun aNewlyFoundListIsNeverSortedOnTheMainThread() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
        val provider = Robolectric.buildContentProvider(FakeMediaProvider::class.java).create(MediaStore.AUTHORITY).get()
        provider.rows += arrayOf<Any?>(1L, "beta.pdf", 10L, 1_600_000_000L, "application/pdf", "Download/")
        provider.rows += arrayOf<Any?>(2L, "alpha.pdf", 10L, 1_600_000_300L, "application/pdf", "Download/")
        val vm = PhonePdfsViewModel(app, ToolResultsStore(app))
        val sortedOnMain = Collections.synchronizedList(mutableListOf<Boolean>())
        PhoneFiles.onSort = { sortedOnMain += Looper.myLooper() == Looper.getMainLooper() }

        // The first list, and the list found again after a change with another order chosen.
        search(vm)
        assertEquals(listOf("alpha.pdf", "beta.pdf"), vm.state.value.shown!!.map { it.name })
        vm.setSort(PhoneFileSort.NAME)
        provider.rows += arrayOf<Any?>(3L, "Aardvark.pdf", 10L, 1_600_000_100L, "application/pdf", "Download/")
        search(vm)
        assertEquals(listOf("Aardvark.pdf", "alpha.pdf", "beta.pdf"), vm.state.value.shown!!.map { it.name })

        assertTrue("the lists were sorted", sortedOnMain.isNotEmpty())
        assertFalse("sorted on the main thread: $sortedOnMain", true in sortedOnMain)
    }

    private fun search(vm: PhonePdfsViewModel) {
        vm.refresh()
        val deadline = System.currentTimeMillis() + 10_000
        while (vm.state.value.loading && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertFalse("the search finished", vm.state.value.loading)
    }
}
