package com.example.scanpro.core.util

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DisplayNameTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A provider that is missing or has no name must give null, never throw (callers fall back to their own name). */
    @Test fun unknownProviderGivesNull() {
        assertNull(queryDisplayName(context, Uri.parse("content://com.example.nothing/doc/1")))
    }
}
