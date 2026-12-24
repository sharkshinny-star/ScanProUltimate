package com.example.scanpro.scanner

import android.content.Context
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.scanpro.BuildConfig
import com.example.scanpro.R
import com.example.scanpro.imaging.ImageProcessor
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.io.Closeable
import android.net.Uri
import android.os.Handler
import android.os.Looper

/** One code in a camera frame, with its box in the upright (already rotated) image; the box is null when ML Kit gave none. */
internal class FrameCode(val code: ScannedCode, val box: IntBox?)

/** Every code ML Kit found in one frame, and the size of the upright image the boxes refer to. */
internal class FrameCodes(val codes: List<FrameCode>, val imageWidth: Int, val imageHeight: Int)

private fun Barcode.toFrameCode() = FrameCode(
    scannedCodeFrom(this),
    boundingBox?.let { IntBox(it.left, it.top, it.right, it.bottom) }
)

/** True when the reader's model is not on the phone yet: Play services is still downloading it. */
private fun isReaderUnavailable(error: Exception): Boolean =
    (error as? MlKitException)?.errorCode == MlKitException.UNAVAILABLE

/**
 * What to say when the reader could not look at a picture, in the same words as the viewfinder's hint: "no code in
 * that picture" would be wrong for a picture that was never read.
 */
internal fun qrPictureFailureMessage(needsPlayServices: Boolean, readerUnavailable: Boolean): Int = when {
    needsPlayServices -> R.string.scan_qr_needs_play_services
    readerUnavailable -> R.string.scan_qr_downloading
    else -> R.string.scan_qr_none_in_image
}

/**
 * Reads QR codes and barcodes from camera frames with ML Kit, on the device, and reports every code in each frame
 * through [onCodes] (on the main thread). When [onCodes] returns true, or [pause] is called, it stops until
 * [resume], so the result sheet isn't replaced while the user reads it. If the reader can't run
 * (its model hasn't been downloaded by Play services yet), [onUnavailable] is called once instead of failing silently.
 */
internal class BarcodeFrameAnalyzer(
    private val context: Context,
    private val onCodes: (FrameCodes) -> Boolean,
    private val onUnavailable: () -> Unit = {},
    private val createScanner: () -> BarcodeScanner = { BarcodeScanning.getClient() }
) : ImageAnalysis.Analyzer, Closeable {
    // Created on first use: document mode never needs it, and creating it costs time before the preview.
    // Made under scannerLock, so close() also closes one being made on another thread, and one made after close()
    // is closed at once.
    private val scannerLock = Any()
    private val scannerLazy = lazy(scannerLock) { createScanner().also { if (closed) it.close() } }
    private val scanner by scannerLazy
    @Volatile private var paused = false
    @Volatile private var closed = false
    @Volatile private var reportedUnavailable = false
    @Volatile private var requestedDownload = false

    fun resume() { paused = false }
    fun pause() { paused = true }

    /**
     * Reads a code from a picture (a screenshot of a ticket or a Wi-Fi card, say), like Lens's gallery button.
     * Calls [onResult] with every code found, or an empty list when there is none or the picture can't be opened.
     * When the reader itself could not run it calls [onFailed] instead, with true when its model isn't downloaded yet.
     */
    fun scanImage(uri: Uri, onFailed: (readerUnavailable: Boolean) -> Unit, onResult: (List<ScannedCode>) -> Unit) {
        paused = true
        val main = Handler(Looper.getMainLooper())
        // Decoding a large photo takes a moment: off the main thread. ML Kit's listeners run on the main thread.
        kotlin.concurrent.thread(name = "qr-image") {
            // InputImage.fromFilePath always decodes at full size and then makes a full-size upright copy (two 200 MB
            // bitmaps for a 50 MP photo). This gives ML Kit the same upright picture, and subsamples only a picture
            // over ImageProcessor's pixel limit; fromFilePath stays as the fallback.
            val bitmap = ImageProcessor.decodeOrientedSampled(context.contentResolver, uri)
            val input = bitmap?.let { InputImage.fromBitmap(it, 0) }
                ?: runCatching { InputImage.fromFilePath(context, uri) }.getOrNull()
            if (input == null) {
                main.post { onResult(emptyList()) }
                return@thread
            }
            val task = try {
                scanner.process(input)
            } catch (error: Exception) {
                // Refused at once: no listener will run, so free the pixels and report the failure here.
                bitmap?.recycle()
                main.post { onFailed(isReaderUnavailable(error)) }
                return@thread
            }
            task
                .addOnSuccessListener { codes -> onResult(codes.filter { !it.rawValue.isNullOrEmpty() }.map { scannedCodeFrom(it) }) }
                .addOnFailureListener { onFailed(isReaderUnavailable(it)) }
                // ML Kit reads the pixels until the task completes, so they are freed only then.
                .addOnCompleteListener { bitmap?.recycle() }
        }
    }

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        val media = image.image
        if (paused || closed || media == null) {
            image.close()
            return
        }
        if (!requestedDownload && !BuildConfig.BUNDLED_ML) {
            // Normally fetched at install time; asking again is harmless and covers installs where it wasn't.
            requestedDownload = true
            runCatching { ModuleInstall.getClient(context).installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build()) }
        }
        val rotation = image.imageInfo.rotationDegrees
        // ML Kit reports boxes in the rotated image, so a sideways buffer swaps width and height.
        val sideways = rotation == 90 || rotation == 270
        val uprightWidth = if (sideways) image.height else image.width
        val uprightHeight = if (sideways) image.width else image.height
        // Refused at once (an unexpected frame format, or a frame arriving as close() runs): no listener will close
        // the frame, and with KEEP_ONLY_LATEST the camera then stops sending frames, freezing QR mode (F293).
        val task = try {
            scanner.process(InputImage.fromMediaImage(media, rotation))
        } catch (error: Exception) {
            image.close()
            return
        }
        task
            .addOnSuccessListener { codes ->
                val found = codes.filter { !it.rawValue.isNullOrEmpty() }
                if (found.isNotEmpty() && !paused && !closed) {
                    if (onCodes(FrameCodes(found.map { it.toFrameCode() }, uprightWidth, uprightHeight))) paused = true
                }
            }
            .addOnFailureListener { error ->
                if (isReaderUnavailable(error) && !reportedUnavailable && !closed) {
                    reportedUnavailable = true
                    onUnavailable()
                }
            }
            // The frame must stay open until ML Kit has finished reading it.
            .addOnCompleteListener { image.close() }
    }

    override fun close() {
        synchronized(scannerLock) {
            closed = true
            // A session that never used QR mode has no client: making one here, on the main thread, only queued a
            // model load that was thrown away.
            if (scannerLazy.isInitialized()) scanner.close()
        }
    }
}

/** Sends each frame to the barcode reader in QR mode and to the page detector otherwise. */
class SwitchingAnalyzer(
    private val document: ImageAnalysis.Analyzer,
    private val barcode: ImageAnalysis.Analyzer
) : ImageAnalysis.Analyzer {
    @Volatile var barcodeMode = false

    override fun analyze(image: ImageProxy) {
        if (barcodeMode) barcode.analyze(image) else document.analyze(image)
    }
}
