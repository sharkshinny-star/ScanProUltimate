package com.example.scanpro.feature.qr

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.ScanHistoryStore
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.core.notifications.AppNotifications
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** The real route and view model: a share or save that failed says so, and Back still asks about the filled-in form. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class QrGeneratorRouteFailedSaveTest : RepositoryTestBase() {
    @get:Rule val rule = createComposeRule()

    private lateinit var scope: CoroutineScope
    private lateinit var history: ScanHistoryStore
    private var left = 0
    private val exports get() = File(context.cacheDir, "exports")

    /** A gallery that takes no new picture. */
    class FullGallery : ContentProvider() {
        override fun onCreate() = true
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?) = null
        override fun getType(uri: Uri): String? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    @Before fun showTheRoute() {
        // FileProvider remembers its folders for the whole process, and each Robolectric test has its own cache folder.
        FileProvider::class.java.getDeclaredField("sCache").run {
            isAccessible = true
            (get(null) as MutableMap<*, *>).clear()
        }
        ShadowToast.reset()
        Robolectric.setupContentProvider(FullGallery::class.java, MediaStore.AUTHORITY)
        // A file where the folder should be: nothing can be written into it, as on a full phone.
        exports.deleteRecursively()
        exports.writeText("not a folder")

        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val settings = SettingsStore(context)
        history = ScanHistoryStore(File(context.filesDir, "route_history.json"))
        val operations = OperationRunner(context, DocumentLibrary(repository, scope), scope, AppNotifications(context, settings))
        val viewModel = QrGeneratorViewModel(context, repository, settings, operations, history)
        rule.setContent { ScanProTheme { QrGeneratorRoute(onBack = { left++ }, viewModel = viewModel) } }
        rule.onNode(hasSetTextAction()).performTextInput("Table 12")
        rule.waitUntil(10_000) { runCatching { button(R.string.qr_share_png).assertIsEnabled() }.isSuccess }
    }

    @After fun stop() = scope.cancel()

    private fun button(label: Int) = rule.onNodeWithText(context.getString(label)).performScrollTo()

    private fun back() {
        rule.onNodeWithContentDescription(context.getString(R.string.common_back)).performClick()
        rule.waitForIdle()
    }

    private fun assertFailsAndStillAsks(label: Int) {
        ShadowToast.reset()
        button(label).performClick()
        rule.waitUntil(10_000) { ShadowToast.shownToastCount() > 0 }
        assertEquals(context.getString(R.string.qr_save_failed), ShadowToast.getTextOfLatestToast())
        assertNull("nothing was shared", shadowOf(context as Application).nextStartedActivity)
        back()
        assertEquals("left without asking", 0, left)
        rule.onNodeWithTag("decision_keep").performClick()
        rule.waitForIdle()
    }

    @Test fun everyFailedShareOrSaveKeepsTheQuestion() {
        listOf(R.string.qr_share_png, R.string.qrgen_save_gallery, R.string.qr_save_document, R.string.qrgen_share_svg).forEach(::assertFailsAndStillAsks)
        assertTrue("a code that went nowhere is not in the history", history.entries.value.isEmpty())
    }

    @Test fun aShareThatWorksAfterAFailedOneLeavesAtOnce() {
        assertFailsAndStillAsks(R.string.qr_share_png)
        assertTrue(exports.delete()) // room again
        button(R.string.qr_share_png).performClick()
        rule.waitUntil(10_000) { shadowOf(context as Application).peekNextStartedActivity() != null }
        assertNotNull(shadowOf(context as Application).nextStartedActivity)
        rule.waitForIdle()
        back()
        assertEquals(1, left)
    }
}
