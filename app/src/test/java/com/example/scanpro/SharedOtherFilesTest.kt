package com.example.scanpro

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.util.MimeTypes
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Another app shares files that ScanPro cannot take, or does not say what they are: nothing is dropped without a word. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SharedOtherFilesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val leftOut = "1 file was left out. PDFs and photos can be shared here; open Word, Excel and other files from Tools"

    @Before fun setUp() {
        android.provider.Settings.Global.putFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        Robolectric.setupContentProvider(VagueProvider::class.java, "test.vague")
        // The settings DataStore is one instance per JVM: an earlier test in the same fork can leave the app lock on, and a
        // shared PDF then rightly waits for the unlock.
        runBlocking { SettingsStore(context).setAppLock(false) }
    }

    private fun uri(id: String) = Uri.parse("content://test.vague/document/$id")

    @Test fun `a vague type is settled by the file name`() {
        assertEquals(MimeTypes.PDF, externalTypeOf(context, "*/*", uri("1")))
        assertEquals("a wildcard is no answer either", "image/heic", externalTypeOf(context, "application/*", uri("2")))
        assertEquals("application/octet-stream", externalTypeOf(context, "*/*", uri("3")))
        assertEquals("a type that says something is kept", MimeTypes.PNG, externalTypeOf(context, MimeTypes.PNG, uri("3")))
        assertEquals(null, typeFromFileName("pdf"))
        assertEquals(null, typeFromFileName(null))
    }

    @Test fun `a pdf and a document shared together, the pdf is imported and the document is mentioned`() {
        val said = messagesAfter(
            Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(uri("1"), uri("3")))
        ) { it.endsWith(leftOut) }
        // The PDF cannot be read here, so its import says why; what matters is that it was queued and one message says both.
        assertTrue(said, said.startsWith("0 of 1 PDF imported. Could not import: Bill.PDF") && said.endsWith("\n$leftOut"))
    }

    @Test fun `one document shared on its own is mentioned`() {
        assertEquals(leftOut, messagesAfter(Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, uri("3"))) { true })
    }

    @Test fun `ScanPro's own files are refused in silence`() {
        val own = Uri.parse("content://${context.packageName}.fileprovider/x.docx")
        assertEquals("", messagesAfter(Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, own), tries = 40) { true })
    }

    /** The first message that [wanted] accepts after the app is started with [intent]; "" when none comes. */
    private fun messagesAfter(intent: Intent, tries: Int = 400, wanted: (String) -> Boolean): String {
        ActivityScenario.launch<MainActivity>(intent.setClass(context, MainActivity::class.java)).use { scenario ->
            var found = ""
            var attempt = 0
            while (found.isEmpty() && attempt++ < tries) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
                Thread.sleep(20)
                scenario.onActivity { activity ->
                    assertFalse(activity.isFinishing)
                    ViewModelProvider(activity)[AppViewModel::class.java].message.value?.text?.takeIf(wanted)?.let { found = it }
                }
            }
            return found
        }
    }
}

/** A file manager that knows its files' names but calls every one of them "application/octet-stream" (or nothing). */
class VagueProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri): String? = if (uri.lastPathSegment == "2") null else "application/octet-stream"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?) =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply {
            addRow(arrayOf(mapOf("1" to "Bill.PDF", "2" to "IMG 1.heic", "3" to "Letter.docx")[uri.lastPathSegment]))
        }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
