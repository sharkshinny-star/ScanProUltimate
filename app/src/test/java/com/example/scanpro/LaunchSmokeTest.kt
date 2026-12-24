package com.example.scanpro

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Looper
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Starts the real app (Application, Hilt, MainActivity, the first Compose screen) on every Android version it
 * supports (7.0 to 17), on the JVM with Robolectric's copy of each version's framework. It catches crashes that depend on the
 * Android version, like the start-up crash on 7–12 in ca8bfa8 (see F33). It is not a device test: camera, GPU and
 * Play services are not exercised.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37])
class LaunchSmokeTest {

    /**
     * Animations off, as on a test device: since U1 (F379) a fresh start shows the welcome, whose picture otherwise
     * loops forever, and Robolectric's recreate() waits for the app to go idle. With animations off it draws still.
     */
    @Before
    fun animationsOff() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        android.provider.Settings.Global.putFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @Test
    fun `the app starts and reaches its first screen`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity -> assertFalse(activity.isFinishing) }
        }
    }

    @Test
    fun `the app survives being recreated, as on a rotation or language change`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.recreate()
            scenario.onActivity { activity -> assertFalse(activity.isFinishing) }
        }
    }

    @Test
    fun `a saved language is applied while the application is still being attached`() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        app.getSharedPreferences("app_locale", Context.MODE_PRIVATE).edit().putString("tag", "hi").commit()
        // During Application.attachBaseContext the base context has no application context yet: the F33 crash.
        val attaching = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context? = null
        }
        val wrapped = AppLocale.wrap(attaching)
        if (Build.VERSION.SDK_INT < 33) assertEquals("hi", wrapped.resources.configuration.locales[0].language)
    }

    @Test
    fun `reopening from Recents does not replay the intent the task started with`() {
        val fromHistory = Intent(Intent.ACTION_MAIN).setAction("com.example.scanpro.action.REPORT_ISSUE")
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        launch(fromHistory).use { scenario ->
            settle()
            scenario.onActivity { activity -> assertNull(shadowOf(activity).nextStartedActivity) }
        }
    }

    /**
     * F481: "Open with ScanPro" on a PDF from a file manager starts the viewer alone (no Home behind it), and Back
     * closes ScanPro so the person is back in the file manager. On the oldest and newest versions only: the rest is
     * the same code.
     */
    @Test
    @Config(sdk = [24, 37])
    fun `a pdf opened from another app shows only the viewer and back returns to that app`() {
        val open = Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse("content://com.other.files/docs/1"), "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launch(open).use { scenario ->
            settle()
            scenario.onActivity { activity ->
                val viewModel = androidx.lifecycle.ViewModelProvider(activity)[AppViewModel::class.java]
                assertEquals("content://com.other.files/docs/1", viewModel.standalonePdf.value?.uri?.toString())
                assertNull("the full app is not asked to navigate", viewModel.externalPdfViewRequest.value)
                activity.onBackPressedDispatcher.onBackPressed()
                assertTrue("Back closes ScanAnyTime, back to the other app", activity.isFinishing)
            }
        }
    }

    /**
     * F482: a photo shared to ScanPro opens the camera screen's review (which takes the photos over) instead of being
     * saved at once. The photo here cannot be read (no such provider), so the review closes again with a message; what
     * is checked is that the camera route took the photos and the app is still open.
     */
    @Test
    @Config(sdk = [24, 37])
    fun `a shared photo is handed to the scan review`() {
        // A language already chosen, so the first-run picker does not stand in front of the app's screens.
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("app_locale", Context.MODE_PRIVATE)
            .edit().putString("tag", "en").putBoolean("chosen", true).commit()
        // And past "Allow access", which otherwise comes back first on a cold start (lifecycle-1).
        com.example.scanpro.data.FirstRunHints.markSeen(ApplicationProvider.getApplicationContext(), com.example.scanpro.data.FirstRunHints.CAMERA_FIRST)
        val share = Intent(Intent.ACTION_SEND).setType("image/jpeg")
            .putExtra(Intent.EXTRA_STREAM, android.net.Uri.parse("content://com.other.gallery/photos/1"))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launch(share).use { scenario ->
            settle()
            scenario.onActivity { activity ->
                val viewModel = androidx.lifecycle.ViewModelProvider(activity)[AppViewModel::class.java]
                assertNull("the camera's review took the photos", viewModel.photosToReview.value)
                // The camera screen tried to copy it in and said why it could not: the review path really ran.
                org.junit.Assert.assertNotNull(org.robolectric.shadows.ShadowToast.getLatestToast())
                assertFalse(activity.isFinishing)
            }
        }
    }

    private fun launch(intent: Intent): ActivityScenario<MainActivity> =
        ActivityScenario.launch<MainActivity>(intent.setClass(ApplicationProvider.getApplicationContext(), MainActivity::class.java))
            .also { it.moveToState(Lifecycle.State.RESUMED) }

    /** Lets the settings load on their own thread and the main thread catch up. */
    private fun settle() {
        repeat(30) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
    }

    @Test
    fun `mlkit context initializes without missing dependency exception`() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        com.google.mlkit.common.sdkinternal.MlKitContext.initializeIfNeeded(app)
    }
}
