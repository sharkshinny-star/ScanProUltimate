package com.example.scanpro.feature.phonepdfs

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Review 2026-12-19 #5: only a picked PDF keeps a lasting read grant; images and Office files do not use one up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PickedFileGrantTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val actions = PhoneFileActions(onOpenPdf = { _, _ -> }, onAddToScanPro = {}, onOpenTools = {})

    private fun persisted() = context.contentResolver.persistedUriPermissions.map { it.uri }

    @Test fun anImageKeepsNoLastingGrantButAPdfDoes() = runBlocking {
        val image = Uri.parse("content://com.android.providers.media.documents/document/photo.jpg")
        openPicked(context, image, actions, "Open with")
        assertTrue("no grant kept for an image: ${persisted()}", image !in persisted())
        val pdf = Uri.parse("content://com.android.providers.downloads.documents/document/letter.pdf")
        openPicked(context, pdf, actions, "Open with")
        assertEquals(listOf(pdf), persisted())
    }
}
