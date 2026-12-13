package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.model.OcrScript
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Image to text (P3-1): one picture goes to the on-device OCR (faked here) upright, in the chosen script, and what it
 * reads is written as a .txt file; a picture with no words is a clear message, not an empty file.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ImageToTextEngineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    /** Answers [text] and remembers what it was asked to read. */
    private class FakeOcr(context: Context, private val text: String) : OcrEngine(context) {
        var prepared: OcrScript? = null
        var size: Pair<Int, Int>? = null
        var script: OcrScript? = null
        override suspend fun prepare(script: OcrScript) { prepared = script }
        override suspend fun recognizeDetailed(file: File, script: OcrScript): OcrResult {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            size = bounds.outWidth to bounds.outHeight
            this.script = script
            return OcrResult(text, emptyList())
        }
    }

    @Before fun setUp() {
        dir = File(context.cacheDir, "img2text_${System.nanoTime()}").apply { mkdirs() }
    }

    /** A 40 x 20 photo stored sideways: its EXIF says to turn it 90 degrees to show it upright. */
    private fun sidewaysPhoto(): File {
        val file = File(dir, "receipt.jpg")
        file.outputStream().use { Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        return file
    }

    @Test fun theWordsAreReadUprightInTheChosenScriptAndSavedAsText() = runBlocking {
        val input = sidewaysPhoto()
        val ocr = FakeOcr(context, "  Total 12.50\nThank you \n")
        val result = ImageToolsEngine.imageToText(context, Uri.fromFile(input), OcrScript.DEVANAGARI, ocr, File(dir, "out"))

        assertEquals(OcrScript.DEVANAGARI, ocr.prepared)
        assertEquals(OcrScript.DEVANAGARI, ocr.script)
        assertEquals("the OCR sees the picture the way it is shown, not as stored", 20 to 40, ocr.size)
        assertEquals("txt", result.outputFile.extension)
        assertEquals("Total 12.50\nThank you\n", result.outputFile.readText())
        assertEquals("4 words read", result.message)
        assertTrue("the original is kept", input.exists())
        assertEquals("no working copies are left behind", 0, context.cacheDir.listFiles { f -> f.name.startsWith("img2text_page_") || f.name.startsWith("img2text_in_") }!!.size)
    }

    @Test fun aPictureWithNoWordsSaysSoAndWritesNothing() = runBlocking {
        val out = File(dir, "out")
        try {
            ImageToolsEngine.imageToText(context, Uri.fromFile(sidewaysPhoto()), OcrScript.LATIN, FakeOcr(context, "  \n "), out)
            fail("expected a message")
        } catch (error: UserFacingException) {
            assertEquals(R.string.tools_err_img2text_none, error.messageRes)
        }
        assertTrue(out.listFiles().isNullOrEmpty())
    }
}
