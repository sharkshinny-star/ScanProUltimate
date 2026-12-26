package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.scanner.SESSION_IMPORT_REQUEST
import com.example.scanpro.scanner.scannerSessionRoot
import com.example.scanpro.work.ImportScanWorker
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The first page on the saving screen, from the photo and the request in the scan's own folder (F904). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SavingPictureTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val session get() = File(scannerSessionRoot(context), "s1")

    @After fun tidy() { scannerSessionRoot(context).deleteRecursively() }

    private fun photo(): File = File(session.apply { mkdirs() }, "raw_0.jpg").also { file ->
        val page = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
        Canvas(page).apply {
            drawColor(Color.rgb(196, 184, 160))
            val ink = Paint().apply { color = Color.rgb(60, 55, 50); textSize = 40f }
            repeat(12) { drawText("A line of the letter", 80f, 150f + it * 80, ink) }
        }
        file.outputStream().use { page.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    }

    private fun request(photo: File, filter: PageFilter = PageFilter.ORIGINAL) = File(session, SESSION_IMPORT_REQUEST).writeText(
        ImportScanWorker.inputFor(
            listOf(Uri.fromFile(photo)), ScanMode.DOCUMENT, listOf(CropQuad.DEFAULT), listOf(filter), listOf(PageAdjustments.DEFAULT.copy(enhance = false))
        ).toJson()
    )

    /** The clean-up itself needs Android's own bitmap bridge, which unit tests do not have: here the look changes no pixels. */
    @Test fun firstAsShotThenWithItsLook() = runBlocking {
        request(photo())
        val seen = savingPicture(context, "s1").toList()
        assertEquals(2, seen.size)
        assertNull(seen.first().after)
        val before = seen.last().before.asAndroidBitmap()
        val after = seen.last().after!!.asAndroidBitmap()
        assertTrue("small: ${before.width} x ${before.height}", maxOf(before.width, before.height) <= 720)
        assertEquals("its own shape", 0.75f, before.width.toFloat() / before.height, 0.02f)
        assertEquals(before.width to before.height, after.width to after.height)
        val paper = before.getPixel(before.width / 2, before.height - 20)
        assertTrue("the photo itself is drawn", Color.red(paper) - Color.blue(paper) > 20)
    }

    /** When the clean-up cannot run, the page stays as shot; the save is elsewhere and goes on. */
    @Test fun aCleanUpThatFailsLeavesThePageAsShot() = runBlocking {
        request(photo(), PageFilter.GRAY)
        val seen = savingPicture(context, "s1").toList()
        assertNull(seen.first().after)
    }

    /** Already saved, a folder that is not a session, or no photo: nothing, and never a failure. */
    @Test fun withoutThePhotoThereIsNoPicture() = runBlocking {
        assertTrue(savingPicture(context, "").toList().isEmpty())
        assertTrue(savingPicture(context, "../s1").toList().isEmpty())
        val gone = photo()
        request(gone)
        gone.delete()
        assertTrue(savingPicture(context, "s1").toList().isEmpty())
    }
}
