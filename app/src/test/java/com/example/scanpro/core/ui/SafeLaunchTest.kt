package com.example.scanpro.core.ui

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** Crash hardening (T3): another app's share extras and a phone without a file picker no longer close ScanPro. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SafeLaunchTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    private class FakeLauncher<I>(private val throwMissing: Boolean) : ActivityResultLauncher<I>() {
        val launched = mutableListOf<I>()
        override fun launch(input: I, options: ActivityOptionsCompat?) {
            if (throwMissing) throw ActivityNotFoundException("No Activity found to handle Intent")
            launched += input
        }
        override fun unregister() = Unit
        @Suppress("UNCHECKED_CAST")
        override val contract: ActivityResultContract<I, *> get() = ActivityResultContracts.GetContent() as ActivityResultContract<I, *>
    }

    @Test
    fun aMissingPickerShowsAMessageInsteadOfThrowing() {
        val launcher = FakeLauncher<String>(throwMissing = true)
        assertFalse(launcher.launchOrExplain(context, "image/*"))
        assertEquals(context.getString(R.string.core_no_app_found), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aPresentPickerOpensAsBefore() {
        val launcher = FakeLauncher<String>(throwMissing = false)
        assertTrue(launcher.launchOrExplain(context, "image/*"))
        assertEquals(listOf("image/*"), launcher.launched)
    }

    @Test
    fun sharedFilesAreRead() {
        val one = Uri.parse("content://example/one.pdf")
        val two = Uri.parse("content://example/two.jpg")
        assertEquals(one, sharedStream(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, one)))
        val many = Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(one, two))
        assertEquals(listOf(one, two), sharedStreams(many))
    }

    @Test
    fun extrasOfTheWrongTypeAreIgnored() {
        // A sender that puts text where the file belongs: Android 13's typed getter used to throw here.
        val text = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, "content://example/one.pdf")
        assertNull(sharedStream(text))
        assertTrue(sharedStreams(text).isEmpty())
        assertNull(sharedStream(Intent(Intent.ACTION_SEND)))
        assertTrue(sharedStreams(Intent(Intent.ACTION_SEND_MULTIPLE)).isEmpty())
    }
}
