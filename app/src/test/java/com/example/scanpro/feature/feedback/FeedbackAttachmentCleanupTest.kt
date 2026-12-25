package com.example.scanpro.feature.feedback

import android.app.Application
import android.net.Uri
import com.example.scanpro.work.CacheCleaner
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The daily clean-up leaves the screenshots of an unsent feedback draft, and only those, past their day. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FeedbackAttachmentCleanupTest {
    @get:Rule val temp = TemporaryFolder()

    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun aDraftsOldScreenshotStaysAndOthersGoAfterADay() {
        val cache = temp.newFolder("cache")
        val folder = File(cache, "exports/feedback").apply { mkdirs() }
        fun screenshot(name: String, ageMs: Long) = File(folder, name).apply {
            writeText("x")
            setLastModified(now - ageMs)
        }
        val inDraft = screenshot("cleanup_draft.png", 2 * day)
        val sentLongAgo = screenshot("cleanup_old.png", 2 * day)
        val sentToday = screenshot("cleanup_today.png", day / 2)
        folder.setLastModified(now - 2 * day)
        val draft = FeedbackDraft()
        draft.attachments = listOf(FeedbackAttachment(Uri.parse("content://app.files/exports/feedback/${inDraft.name}"), null))

        CacheCleaner.purgeFolders(cache, temp.newFolder("files"), now)

        assertTrue(inDraft.exists())
        assertFalse(sentLongAgo.exists())
        assertTrue(sentToday.exists())
        assertEquals(1, draft.attachments.size) // the draft is alive up to here
    }
}
