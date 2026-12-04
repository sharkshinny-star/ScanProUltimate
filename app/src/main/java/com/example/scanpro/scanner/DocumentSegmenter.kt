package com.example.scanpro.scanner

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.LiteRtException
import com.google.ai.edge.litert.TensorBuffer
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LiteRT helper encapsulating `scanpro_doc_seg_v1.tflite` (`[96, 128, 4]` -> `[96, 128, 2]` page & boundary masks).
 *
 * All construction, warm-up, inference, and [close] calls are thread-confined through [DocumentMlRuntime] on a single
 * dedicated executor thread and reuse allocated [TensorBuffer] handles cleanly.
 */
class DocumentSegmenter(
    context: Context,
    val accelerator: Accelerator
) : AutoCloseable {

    private val model: CompiledModel
    private val inputs = mutableListOf<TensorBuffer>()
    private val outputs = mutableListOf<TensorBuffer>()

    init {
        val stagedFile = stageModelAsset(context)
        val options = when (accelerator) {
            Accelerator.CPU -> memoryOptions(context, accelerator)
            else -> CompiledModel.Options(accelerator)
        }
        model = CompiledModel.create(stagedFile.path, options, environment)
        try {
            inputs += model.createInputBuffers()
            outputs += model.createOutputBuffers()
            // Warm up once in init so GPU shader compilation or XNNPACK weight packing doesn't stall first frame.
            segmentRaw(FloatArray(MlPreprocess.INPUT_FLOATS))
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    fun segmentRaw(input: FloatArray): FloatArray {
        require(input.size >= MlPreprocess.INPUT_FLOATS) { "Input array smaller than ${MlPreprocess.INPUT_FLOATS}" }
        inputs[0].writeFloat(input)
        model.run(inputs, outputs)
        return outputs[0].readFloat()
    }

    override fun close() {
        (inputs + outputs).forEach { buf -> runCatching { buf.close() } }
        inputs.clear()
        outputs.clear()
        runCatching { model.close() }
    }

    companion object {
        const val MODEL_ASSET = "scanpro_doc_seg_v1.tflite"
        const val MODEL_VERSION = "v1"

        private val environment by lazy { Environment.create() }

        private fun stageModelAsset(context: Context): File {
            val dir = context.noBackupFilesDir
            dir.mkdirs()
            val target = File(dir, "$MODEL_VERSION-$MODEL_ASSET")
            if (!target.isFile) {
                dir.listFiles()?.forEach { existing ->
                    if (existing.name.endsWith("-$MODEL_ASSET") && existing != target) existing.delete()
                }
                val tmp = File("${target.path}.tmp")
                try {
                    context.assets.open(MODEL_ASSET).use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    }
                    if (!tmp.renameTo(target)) {
                        // Fallback copy if atomic rename across mounts fails, ensuring clean cleanup.
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                } catch (t: Throwable) {
                    tmp.delete()
                    throw t
                }
            }
            return target
        }

        private fun memoryOptions(
            context: Context,
            accelerator: Accelerator
        ): CompiledModel.Options = CompiledModel.Options(accelerator).apply {
            val cacheDir = context.codeCacheDir
            cacheDir.mkdirs()
            val prefix = "$MODEL_ASSET-"
            val cache = File(cacheDir, "$prefix$MODEL_VERSION.xnnpack_cache")
            cacheDir.listFiles()?.forEach { existing ->
                if (existing.name.startsWith(prefix) && existing.name.endsWith(".xnnpack_cache") && existing != cache) {
                    existing.delete()
                }
            }
            cpuOptions = CompiledModel.CpuOptions(
                numThreads = 4,
                xnnPackFlags = 0x23,
                xnnPackWeightCachePath = cache.path
            )
        }
    }
}

/**
 * Process-wide single-thread coordinator for [DocumentSegmenter].
 *
 * Guarantees single-thread confinement for LiteRT GPU/CPU handles, GPU-to-CPU fallback with clean resource
 * cleanup, and graceful null fallback when running in JVM unit tests without native LiteRT runtime binaries.
 */
object DocumentMlRuntime {
    private const val TAG = "ScanProMlRuntime"

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "scanpro-litert-seg").apply { isDaemon = true }
    }

    @Volatile
    private var appContext: Context? = null

    private val warmupQueued = AtomicBoolean(false)

    @Volatile
    private var readyOrUnavailable = false

    // Confined strictly to [executor] thread:
    @Volatile
    private var segmenter: DocumentSegmenter? = null
    @Volatile
    private var loadedAccelerator: Accelerator? = null
    @Volatile
    private var unavailable = false
    private val inputBuffer = FloatArray(MlPreprocess.INPUT_FLOATS)

    /** Stores application [Context] and triggers non-blocking background warm-up off the UI thread. */
    fun warmUp(context: Context) {
        // Off for 1.0 (R106): no model load, no background thread work, nothing for low-memory phones to pay for.
        if (!DocumentMlScorer.IS_TRAINED) return
        val ctx = context.applicationContext
        appContext = ctx
        if (warmupQueued.compareAndSet(false, true)) {
            executor.execute { ensureInitializedOnExecutor(ctx) }
        }
    }

    private fun isMainThread(): Boolean =
        runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)

    /** Returns active [Accelerator] if loaded, or null if not yet loaded / unavailable. */
    fun activeAccelerator(): Accelerator? =
        if (!readyOrUnavailable || unavailable) null else loadedAccelerator

    /**
     * Runs neural segmentation on live camera frames only once background initialisation has finished, so the
     * first frame never blocks waiting for shader compilation.
     */
    fun segmentIfReady(gray: Mat, colourPlanes: Mat? = null): MlSegmentation? =
        if (readyOrUnavailable && !unavailable) segment(gray, colourPlanes) else null

    /**
     * Runs neural document & boundary segmentation for [gray] and optional 2-channel `[Cb, Cr]` [colourPlanes].
     * Never executes on the Android main thread; returns null if called on UI thread or if runtime is unavailable.
     */
    fun segment(gray: Mat, colourPlanes: Mat? = null): MlSegmentation? {
        if (!DocumentMlScorer.IS_TRAINED) return null
        val ctx = appContext ?: return null
        if (isMainThread()) return null
        return runCatching {
            executor.submit(Callable {
                val model = ensureInitializedOnExecutor(ctx) ?: return@Callable null
                MlPreprocess.buildInput(gray, colourPlanes, inputBuffer)
                val raw = model.segmentRaw(inputBuffer)
                val nPix = MlPreprocess.MODEL_W * MlPreprocess.MODEL_H
                if (raw.size < nPix * MlPreprocess.OUTPUT_CHANNELS) return@Callable null
                val pageProb = FloatArray(nPix)
                val boundaryProb = FloatArray(nPix)
                for (k in 0 until nPix) {
                    pageProb[k] = raw[k * 2]
                    boundaryProb[k] = raw[k * 2 + 1]
                }
                MlSegmentation(pageProb, boundaryProb, MlPreprocess.MODEL_W, MlPreprocess.MODEL_H)
            }).get()
        }.onFailure { err ->
            Log.w(TAG, "Segmentation inference skipped, falling back to OpenCV", err)
        }.getOrNull()
    }

    /** Convenience wrapper for full-colour [Bitmap] inputs, converting luma & chroma planes cleanly. */
    fun segmentBitmap(bitmap: Bitmap): MlSegmentation? {
        if (appContext == null || bitmap.isRecycled || isMainThread()) return null
        val rgba = Mat()
        val gray = Mat()
        var planes: Mat? = null
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            planes = runCatching { DocumentEdgeDetector.colourPlanes(rgba) }.getOrNull()
            segment(gray, planes)
        } catch (t: Throwable) {
            Log.w(TAG, "Bitmap preprocessing for segmentation failed", t)
            null
        } finally {
            rgba.release()
            gray.release()
            planes?.release()
        }
    }

    /** Convenience helper running neural segmentation + OpenCV hybrid detection on [bitmap]. */
    fun detect(bitmap: Bitmap, mode: com.example.scanpro.data.ScanMode = com.example.scanpro.data.ScanMode.DOCUMENT): DocumentDetection {
        val seg = runCatching { segmentBitmap(bitmap) }.getOrNull()
        return DocumentEdgeDetector.detect(bitmap, seg, mode)
    }

    /** Releases the native LiteRT model & buffers strictly on the owning executor thread. */
    fun release() {
        warmupQueued.set(false)
        loadedAccelerator = null
        runCatching {
            executor.submit {
                segmenter?.close()
                segmenter = null
            }.get()
        }
    }

    private fun ensureInitializedOnExecutor(context: Context): DocumentSegmenter? {
        segmenter?.let { return it }
        if (unavailable) return null
        return try {
            DocumentSegmenter(context, Accelerator.GPU).also {
                segmenter = it
                loadedAccelerator = it.accelerator
                readyOrUnavailable = true
                Log.d(TAG, "Initialized neural document segmenter on GPU")
            }
        } catch (gpuError: Throwable) {
            if (gpuError is LiteRtException || gpuError is Exception) {
                Log.d(TAG, "GPU delegate unavailable for document segmenter, falling back to CPU", gpuError)
            }
            try {
                DocumentSegmenter(context, Accelerator.CPU).also {
                    segmenter = it
                    loadedAccelerator = it.accelerator
                    readyOrUnavailable = true
                    Log.d(TAG, "Initialized neural document segmenter on CPU (XNNPACK)")
                }
            } catch (cpuError: Throwable) {
                // Host JVM unit tests or unsupported environments fall back cleanly to calibrated OpenCV.
                unavailable = true
                loadedAccelerator = null
                readyOrUnavailable = true
                Log.w(TAG, "LiteRT document segmenter unavailable; using OpenCV fallback", cpuError)
                null
            }
        }
    }
}
