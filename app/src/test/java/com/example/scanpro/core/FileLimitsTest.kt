package com.example.scanpro.core

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.core.util.TooBigFile
import com.example.scanpro.feature.feedback.TooBigFileDialog
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A file over a limit is refused before it is copied, and explained in one pop-up that fits a small phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class FileLimitsTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val room = StorageSpace.availableBytes
    private fun file(bytes: Int) = File(context.cacheDir, "limits.pdf").apply { writeBytes(ByteArray(bytes)) }
    private val target get() = File(context.cacheDir, "limits_copy.pdf")

    @Before fun clean() { FileLimits.clear(); target.delete() }
    @After fun back() { StorageSpace.availableBytes = room; FileLimits.clear() }

    @Test fun aFileOverTheLimitIsNotCopiedAndThePopUpIsAskedFor() {
        val error = assertThrows(UserFacingException::class.java) { FileLimits.copy(context, Uri.fromFile(file(3000)), target, 2000) }
        assertEquals(R.string.err_file_too_large_to_open, error.messageRes)
        assertFalse(target.exists())
        assertEquals(3000L, FileLimits.tooBig.value?.bytes)
        assertEquals(2000L, FileLimits.tooBig.value?.limit)
    }

    @Test fun aFileThatFitsIsCopiedWithoutAWord() {
        FileLimits.copy(context, Uri.fromFile(file(2000)), target, 2000)
        assertEquals(2000L, target.length())
        assertNull(FileLimits.tooBig.value)
    }

    @Test fun anEmptyFileAndAFullPhoneAreSaidAsSuch() {
        val empty = assertThrows(UserFacingException::class.java) { FileLimits.copy(context, Uri.fromFile(file(0)), target, 2000) }
        assertEquals(R.string.err_file_empty, empty.messageRes)
        StorageSpace.availableBytes = { 0L }
        val full = assertThrows(UserFacingException::class.java) { FileLimits.copy(context, Uri.fromFile(file(100)), target, 2000) }
        assertEquals(R.string.err_no_space, full.messageRes)
        assertFalse(target.exists())
        assertNull(FileLimits.tooBig.value)
    }

    private fun popUp() {
        var compress = 0
        val big = TooBigFile("A very long file name that somebody gave to their yearly report 2026.pdf", 400L shl 20, 300L shl 20, Uri.EMPTY)
        rule.setContent { ScanProTheme { TooBigFileDialog(big, onCompress = { compress++ }, onDismiss = {}) } }
        rule.onNodeWithText(context.getString(R.string.big_file_title)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.big_file_not_now)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.big_file_compress)).assertIsDisplayed().assertHeightIsAtLeast(40.dp).performClick()
        assertTrue(compress == 1)
    }

    @Test fun popUpEnglish() = popUp()
    @Test @Config(fontScale = 2f) fun popUpLargeText() = popUp()
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun popUpTamil() = popUp()
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f) fun popUpTamilLargeText() = popUp()
}
