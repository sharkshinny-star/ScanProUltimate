package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.util.PlayServicesState
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKit
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.lang.reflect.Proxy

/**
 * Reading a code from a picture said "No QR code or barcode found in that picture" when the reader itself could not
 * run (its model still downloading, or no Google Play services), so a clear code looked like a bad picture.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class QrPictureMessageTest {
    @get:Rule val folder = TemporaryFolder()
    private val app: Application = ApplicationProvider.getApplicationContext()
    private var pixels: Bitmap? = null

    /** ML Kit's own provider does this in the app; it refuses a second time, when an earlier test already did it. */
    @Before
    fun startMlKit() {
        runCatching { MlKit.initialize(app) }
    }

    /** Runs [BarcodeFrameAnalyzer.scanImage] on a real picture with a reader that answers [process]. */
    private fun scan(process: () -> Task<List<Barcode>>): List<String> {
        val file = File(folder.root, "code.png")
        file.outputStream().use { Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val reader = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(BarcodeScanner::class.java)) { _, method, args ->
            if (method.name != "process") return@newProxyInstance null
            pixels = (args[0] as InputImage).bitmapInternal
            process()
        } as BarcodeScanner
        val calls = mutableListOf<String>()
        BarcodeFrameAnalyzer(app, onCodes = { false }, createScanner = { reader }).scanImage(
            Uri.fromFile(file),
            onFailed = { calls += "failed unavailable=$it" }
        ) { calls += "found ${it.size}" }
        // The picture is decoded on its own thread, and the answer is posted to the main thread.
        val end = System.nanoTime() + 20_000_000_000L
        while ((calls.isEmpty() || pixels?.isRecycled != true) && System.nanoTime() < end) {
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue("the picture's pixels are freed", pixels?.isRecycled == true)
        return calls
    }

    private val notDownloaded = MlKitException("Waiting for the barcode module to be downloaded", MlKitException.UNAVAILABLE)

    @Test
    fun `a reader still downloading is a failure, not a picture without codes`() {
        assertEquals(listOf("failed unavailable=true"), scan { Tasks.forException(notDownloaded) })
    }

    @Test
    fun `a reader that refuses at once is a failure too`() {
        assertEquals(listOf("failed unavailable=false"), scan { throw IllegalStateException("refused") })
    }

    @Test
    fun `a picture that was read and holds no code is still an empty result`() {
        assertEquals(listOf("found 0"), scan { Tasks.forResult(emptyList()) })
    }

    @Test
    fun `the message names the cause`() {
        val missing = R.string.scan_qr_needs_play_services
        val off = R.string.scan_qr_play_services_off
        val downloading = R.string.scan_qr_downloading
        for (unavailable in listOf(true, false)) {
            assertEquals(missing, qrPictureFailureMessage(missing, readerUnavailable = unavailable))
            assertEquals(off, qrPictureFailureMessage(off, readerUnavailable = unavailable))
            assertEquals(downloading, qrPictureFailureMessage(downloading, readerUnavailable = unavailable))
        }
        assertEquals(downloading, qrPictureFailureMessage(null, readerUnavailable = true))
        assertEquals(R.string.scan_qr_none_in_image, qrPictureFailureMessage(null, readerUnavailable = false))
    }

    /** The hint said "still downloading" until the camera was reopened, although codes were being read again. */
    @Test
    fun `a reader that answers after its download ends the downloading hint`() {
        val file = File(folder.root, "code.png")
        file.outputStream().use { Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        var answer: Task<List<Barcode>> = Tasks.forException(notDownloaded)
        val reader = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(BarcodeScanner::class.java)) { _, method, _ ->
            if (method.name == "process") answer else null
        } as BarcodeScanner
        val changes = mutableListOf<Boolean>()
        val analyzer = BarcodeFrameAnalyzer(app, onCodes = { false }, onReaderChanged = { changes += it }, createScanner = { reader })
        fun read() {
            var done = false
            analyzer.scanImage(Uri.fromFile(file), onFailed = { done = true }) { done = true }
            val end = System.nanoTime() + 20_000_000_000L
            while (!done && System.nanoTime() < end) {
                Thread.sleep(10)
                shadowOf(Looper.getMainLooper()).idle()
            }
            assertTrue("the picture was handled", done)
        }
        read()
        read()
        assertEquals("told once, not for every try", listOf(false), changes)
        answer = Tasks.forResult(emptyList())
        read()
        read()
        assertEquals(listOf(false, true), changes)
    }

    @Test
    fun `the viewfinder believes the reader over the state read when the camera opened`() {
        fun problem(state: PlayServicesState, answers: Boolean?, bundled: Boolean = false) =
            qrReaderProblem(bundled, playServices = state, readerAnswers = answers)
        assertEquals(R.string.scan_qr_downloading, problem(PlayServicesState.UPDATING, answers = null))
        assertEquals(R.string.scan_qr_downloading, problem(PlayServicesState.UPDATING, answers = false))
        assertEquals(R.string.scan_qr_needs_play_services, problem(PlayServicesState.MISSING, answers = null))
        assertEquals(R.string.scan_qr_needs_play_services, problem(PlayServicesState.MISSING, answers = false))
        assertEquals(null, problem(PlayServicesState.READY, answers = null))
        assertEquals(R.string.scan_qr_downloading, problem(PlayServicesState.READY, answers = false))
        for (state in PlayServicesState.entries) {
            assertEquals("$state", null, problem(state, answers = true))
            assertEquals("$state, reader inside the app", null, problem(state, answers = null, bundled = true))
        }
    }

    /** The hint said "which this phone does not have" for a phone that has them, only turned off or too old. */
    @Test
    fun `Play services turned off or out of date are not called missing`() {
        fun problem(answers: Boolean?) =
            qrReaderProblem(bundled = false, playServices = PlayServicesState.NEEDS_USER, readerAnswers = answers)
        assertEquals(R.string.scan_qr_play_services_off, problem(answers = null))
        assertEquals(R.string.scan_qr_play_services_off, problem(answers = false))
        assertEquals("turned on again meanwhile", null, problem(answers = true))
    }
}
