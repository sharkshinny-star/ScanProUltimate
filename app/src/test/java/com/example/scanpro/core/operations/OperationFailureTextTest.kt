package com.example.scanpro.core.operations

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** copy-locales-1: a failed queued operation never shows library or platform text, only the app's own messages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OperationFailureTextTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun libraryTextGivesTheGenericMessage() {
        assertEquals(
            context.getString(R.string.common_something_went_wrong),
            operationFailureText(context, IllegalStateException("java.io.IOException: EPERM"))
        )
    }

    @Test
    fun anExceptionWithNoMessageGivesTheGenericMessage() {
        assertEquals(context.getString(R.string.common_something_went_wrong), operationFailureText(context, RuntimeException()))
    }

    @Test
    fun theAppsOwnMessageIsKept() {
        val error = UserFacingException(R.string.doc_could_not_save_pdf)
        assertEquals(error.message, operationFailureText(context, error))
    }

    @Test
    fun aFullDiskSaysSo() {
        val text = operationFailureText(context, java.io.IOException("write failed: ENOSPC (No space left on device)"))
        assertEquals(false, text == context.getString(R.string.common_something_went_wrong))
    }
}
