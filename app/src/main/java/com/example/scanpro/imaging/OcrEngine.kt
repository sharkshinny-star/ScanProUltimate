package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import com.example.scanpro.BuildConfig
import com.example.scanpro.R
import com.example.scanpro.model.OcrScript
import com.example.scanpro.intelligence.PageRows
import com.example.scanpro.model.OcrWord
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import com.example.scanpro.core.diagnostics.SafeLog
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.util.PlayServicesState
import com.example.scanpro.core.util.googlePlayServicesState
import kotlinx.coroutines.CancellationException

data class OcrResult(val text: String, val words: List<OcrWord>)

@Singleton
open class OcrEngine @Inject constructor(@ApplicationContext private val context: Context) {
    // Each recogniser loads its own model, so create one only when its script is first used
    // instead of loading all five on the first OCR call.
    private val recognizers = ConcurrentHashMap<OcrScript, TextRecognizer>()

    private fun recognizerFor(script: OcrScript): TextRecognizer = recognizers.computeIfAbsent(script) {
        when (it) {
            OcrScript.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            OcrScript.DEVANAGARI -> TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            OcrScript.CHINESE -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
            OcrScript.JAPANESE -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
            OcrScript.KOREAN -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        }
    }

    /** Scripts whose model Play services has confirmed is on the device; checked once per run. */
    private val readyScripts = ConcurrentHashMap.newKeySet<OcrScript>()

    /** Scripts whose download was already requested this run, so it is asked for only once. */
    private val requestedScripts = ConcurrentHashMap.newKeySet<OcrScript>()

    /**
     * The recognition models live in Google Play services. Latin is fetched at install time; the other scripts
     * are requested the first time they are needed. Only an explicit request ([waitForDownload], used by
     * "Run OCR again") waits up to a minute for the download; ordinary page edits fail at once instead, so a
     * missing model never stalls every page.
     */
    private suspend fun ensureModel(script: OcrScript, recognizer: TextRecognizer, waitForDownload: Boolean) {
        // Models inside the APK are always there, and without Play services the check itself reports them missing.
        if (BuildConfig.BUNDLED_ML || script in readyScripts) return
        val modules = ModuleInstall.getClient(context)
        val available = runCatching { modules.areModulesAvailable(recognizer).await().areModulesAvailable() }.getOrDefault(true)
        if (!available) {
            if (!waitForDownload) {
                if (requestedScripts.add(script)) {
                    runCatching { modules.installModules(ModuleInstallRequest.newBuilder().addApi(recognizer).build()) }
                }
                // A message for people, so tool failures show it rather than a generic line (E01).
                throw UserFacingException(R.string.msg_ocr_model_downloading, context.getString(script.labelRes))
            }
            requestedScripts += script
            runCatching { modules.installModules(ModuleInstallRequest.newBuilder().addApi(recognizer).build()).await() }
            val ready = withTimeoutOrNull(MODEL_WAIT_MS.milliseconds) {
                while (!runCatching { modules.areModulesAvailable(recognizer).await().areModulesAvailable() }.getOrDefault(false)) {
                    delay(1.seconds)
                }
                true
            } ?: false
            if (!ready) throw modelStillDownloading(context.getString(script.labelRes))
        }
        readyScripts += script
    }

    /** Whether Google Play services can run here; the Play build's recognition models live in it. Open for tests. */
    protected open fun playServicesState(): PlayServicesState = googlePlayServicesState(context)

    /**
     * Without Play services (Huawei, many China-market phones, some custom ROMs) the module check failed and was read
     * as "available", so recognition then failed with a misleading "still downloading" message or never finished.
     * Checked before any ML Kit object is made, so it answers at once (OEM row 1, F523). While Play services are being
     * updated the text is only late, like a model still downloading, so a scan's pending text is tried again.
     */
    private fun requirePlayServices(script: OcrScript) {
        if (BuildConfig.BUNDLED_ML) return
        when (playServicesState()) {
            PlayServicesState.READY -> Unit
            PlayServicesState.UPDATING -> throw UserFacingException(R.string.msg_ocr_model_downloading, context.getString(script.labelRes))
            PlayServicesState.NEEDS_USER -> throw UserFacingException(R.string.msg_ocr_play_services_off)
            PlayServicesState.MISSING -> throw UserFacingException(R.string.msg_ocr_needs_play_services)
        }
    }

    /** Makes sure [script]'s model is on the device, downloading it if needed; throws a readable error otherwise. */
    open suspend fun prepare(script: OcrScript) = requirePlayServices(script).let { ensureModel(script, recognizerFor(script), waitForDownload = true) }

    /** Recognised text plus the position of every word, so a PDF text layer can sit under the printed words. */
    /**
     * Callers keep going without text when recognition fails (a page is still saved), so the reason is logged
     * here; otherwise a broken model or library would only show up as pages with no text.
     */
    open suspend fun recognizeDetailed(file: File, script: OcrScript = OcrScript.LATIN): OcrResult = try {
        recognizeOrThrow(file, script)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        SafeLog.w(TAG, "Text recognition failed (${script.name})", error)
        throw error
    }

    private suspend fun recognizeOrThrow(file: File, script: OcrScript): OcrResult {
        requirePlayServices(script)
        // Rendered pages are already upright. Decoding at a bounded size keeps body text well above
        // ML Kit's minimum glyph height while avoiding a full 3400px decode per page. A long receipt (over 2:1) keeps
        // its short side instead, within the pixels of a 4:3 page at this size (S4); other pages decode exactly as before.
        val bitmap = ImageProcessor.decodePageScaled(file.absolutePath, OCR_MAX_DIMENSION)
        val image = bitmap?.let { InputImage.fromBitmap(it, 0) }
            ?: InputImage.fromFilePath(context, Uri.fromFile(file))
        val recognizer = recognizerFor(script)
        try {
            ensureModel(script, recognizer, waitForDownload = false)
        } catch (error: Throwable) {
            bitmap?.recycle()
            throw error
        }
        // Read before recognition starts: the bitmap is recycled when ML Kit is done, possibly before the size is used.
        val decodedWidth = bitmap?.width
        val decodedHeight = bitmap?.height
        val task = try {
            recognizer.process(image)
        } catch (error: Throwable) {
            // Refused at once (a closed recognizer): no completion listener will ever free the pixels (F269).
            bitmap?.recycle()
            throw error
        }
        // Recycle when ML Kit is done, not when this coroutine ends: a cancelled await would otherwise
        // free the pixels while recognition is still reading them.
        if (bitmap != null) task.addOnCompleteListener { bitmap.recycle() }
        // A recogniser that never answers (a broken or half-installed Play services) must not hold a tool forever.
        val result = withTimeoutOrNull(RECOGNISE_TIMEOUT_MS.milliseconds) { task.await() }
            ?: throw UserFacingException(R.string.msg_ocr_timed_out)
        // Without a decoded bitmap (ML Kit read the file itself) the boxes are in the image's own pixels: without its
        // size every word was dropped, and Make searchable counted a page with text as "no text found".
        val width = (decodedWidth ?: image.width).toFloat()
        val height = (decodedHeight ?: image.height).toFloat()
        val words = if (width <= 0f || height <= 0f) emptyList() else buildList {
            result.textBlocks.forEach { block ->
                block.lines.forEach { line ->
                    line.elements.forEach { element ->
                        val box = element.boundingBox ?: return@forEach
                        if (element.text.isBlank()) return@forEach
                        add(
                            OcrWord(
                                element.text,
                                (box.left / width).coerceIn(0f, 1f),
                                (box.top / height).coerceIn(0f, 1f),
                                (box.right / width).coerceIn(0f, 1f),
                                (box.bottom / height).coerceIn(0f, 1f)
                            )
                        )
                    }
                }
            }
        }
        return inReadingOrder(result.text.trim(), words, script)
    }

    internal companion object {
        /** F1020: a bill or form row by row; any other page, and scripts written without spaces, as the recogniser read it. */
        fun inReadingOrder(text: String, words: List<OcrWord>, script: OcrScript): OcrResult {
            val rows = if (script == OcrScript.LATIN || script == OcrScript.DEVANAGARI) PageRows.reading(words) else null
            return if (rows == null) OcrResult(text, words) else OcrResult(rows.text, rows.words)
        }

        private const val TAG = "ScanProOcr"
        private const val OCR_MAX_DIMENSION = 2400
        private const val MODEL_WAIT_MS = 60_000L
        private const val RECOGNISE_TIMEOUT_MS = 90_000L

        /** After the wait: a message for people, so tools show it rather than calling the PDF damaged (E01). */
        fun modelStillDownloading(scriptLabel: String) = UserFacingException(R.string.msg_ocr_model_downloading_retry, scriptLabel)
    }
}
