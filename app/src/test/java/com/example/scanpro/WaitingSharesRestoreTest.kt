package com.example.scanpro

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** Files shared while ScanPro is locked are still there when Android closes the app before the unlock (files-in-5). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WaitingSharesRestoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val photos = arrayListOf(uri("photos/1"), uri("photos/2"))
    private val pdfs = arrayListOf(uri("docs/1"), uri("docs/2"), uri("docs/3"))

    private fun uri(path: String) = Uri.parse("content://com.other.files/$path")

    @Before fun lockOn() {
        android.provider.Settings.Global.putFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        runBlocking {
            SettingsStore(context).setAppLock(true)
            SettingsStore(context).setReviewMode(com.example.scanpro.model.DEFAULT_REVIEW_MODE)
        }
    }

    // The settings DataStore is one instance per JVM: later tests in this fork expect the lock off.
    @After fun lockOff() = runBlocking { SettingsStore(context).setAppLock(false) }

    @Test fun `shared photos survive the app being closed before the unlock`() {
        val reopened = reopen(closeAndSave(start(share("image/jpeg", photos))))
        assertNull("nothing shows before the unlock", viewModel(reopened).photosToReview.value)
        viewModel(reopened).markUnlocked()
        settleUntil { viewModel(reopened).photosToReview.value != null }
        assertEquals(photos, viewModel(reopened).photosToReview.value)
        // Unlocked, but the review has not opened yet (the first-run pages): closed again, they are still kept.
        val again = reopen(closeAndSave(reopened))
        assertEquals(photos, viewModel(again).waitingSharedPhotos)
        again.destroy()
    }

    @Test fun `several shared pdfs survive the app being closed before the unlock`() {
        val reopened = reopen(closeAndSave(start(share("application/pdf", pdfs))))
        assertEquals(pdfs, viewModel(reopened).waitingSharedPdfs)
        viewModel(reopened).markUnlocked()
        settleUntil { viewModel(reopened).waitingSharedPdfs.isEmpty() }
        assertTrue("imported once", viewModel(reopened).waitingSharedPdfs.isEmpty())
        reopened.destroy()
    }

    @Test fun `photos the review has taken are not queued again`() {
        val first = start(share("image/jpeg", photos))
        viewModel(first).markUnlocked()
        settleUntil { viewModel(first).photosToReview.value != null }
        assertEquals(photos, viewModel(first).takePhotosToReview())
        val reopened = reopen(closeAndSave(first))
        viewModel(reopened).markUnlocked()
        settle()
        assertNull(viewModel(reopened).photosToReview.value)
        reopened.destroy()
    }

    @Test fun `a rotation does not add them twice`() {
        val controller = start(share("application/pdf", pdfs))
        val before = viewModel(controller)
        controller.recreate()
        settle()
        assertEquals("same view model", before, viewModel(controller))
        assertEquals(pdfs, viewModel(controller).waitingSharedPdfs)
        controller.destroy()
    }

    private fun share(type: String, uris: ArrayList<Uri>) = Intent(Intent.ACTION_SEND_MULTIPLE).setType(type)
        .setClass(context, MainActivity::class.java).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)

    private fun start(intent: Intent) = Robolectric.buildActivity(MainActivity::class.java, intent).create().also { settle() }

    /** What Android keeps when it ends the process: only the saved state; the view model goes with the process. */
    private fun closeAndSave(controller: ActivityController<MainActivity>): Bundle =
        Bundle().also { controller.saveInstanceState(it); controller.destroy() }

    private fun reopen(state: Bundle) = Robolectric.buildActivity(MainActivity::class.java, Intent(context, MainActivity::class.java))
        .create(state).also { settle() }

    private fun viewModel(controller: ActivityController<MainActivity>) =
        ViewModelProvider(controller.get())[AppViewModel::class.java]

    /** [settle] until [done]: on a busy machine the settings can take longer than one round to load. */
    private fun settleUntil(done: () -> Boolean) { var rounds = 0; do settle() while (!done() && ++rounds < 25) }

    /** Lets the settings load on their own thread and the main thread catch up. */
    private fun settle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
        Thread.sleep(20)
    }
}
