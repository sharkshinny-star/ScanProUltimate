package com.example.scanpro.scanner

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.TensorBuffer
import org.opencv.core.Mat
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import com.example.scanpro.model.ScanMode

/**
 * Runs the learned page finder's network, `scanpro_page_net_v3.tflite` (`[256, 256, 3]` -> `[64, 64, 3]`, see [PageNet]), with LiteRT.
 *
 * All construction, warm-up, inference, and [close] calls are thread-confined through [DocumentMlRuntime] on a single
 * dedicated executor thread and reuse allocated [TensorBuffer] handles cleanly.
 */
class DocumentSegmenter(context: Context) : AutoCloseable {

    /** The CPU (XNNPACK) path is the only one: the GPU accelerator was dropped to save download size (R161). */
    val accelerator: Accelerator = Accelerator.CPU

    private val model: CompiledModel
    private val inputs = mutableListOf<TensorBuffer>()
    private val outputs = mutableListOf<TensorBuffer>()

    /** How many milliseconds one run takes on this phone. */
    val runMillis: Long

    init {
        val stagedFile = stageModelAsset(context)
        model = CompiledModel.create(stagedFile.path, cpuOptions(context), environment)
        try {
            inputs += model.createInputBuffers()
            outputs += model.createOutputBuffers()
            // Warm up once in init so XNNPACK weight packing doesn't stall first frame.
            val blank = FloatArray(PageNet.INPUT_FLOATS)
            run(blank)
            // How long this phone takes, for [DocumentMlRuntime.findIfReady]: the quicker of two, the first may share the processor.
            runMillis = (1..2).minOf { val t = System.nanoTime(); run(blank); (System.nanoTime() - t) / 1_000_000 }
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    fun run(input: FloatArray): FloatArray {
        require(input.size >= PageNet.INPUT_FLOATS) { "Input array smaller than ${PageNet.INPUT_FLOATS}" }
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
        const val MODEL_ASSET = "scanpro_page_net_v3.tflite"
        const val MODEL_VERSION = "v3"

        /** The first finder's network, which an earlier version may have left in the app's storage. */
        private const val OLD_ASSET = "-scanpro_doc_seg_v1.tflite"

        private val environment by lazy { Environment.create() }

        private fun stageModelAsset(context: Context): File {
            val dir = context.noBackupFilesDir
            dir.mkdirs()
            val target = File(dir, "$MODEL_VERSION-$MODEL_ASSET")
            if (!target.isFile) {
                dir.listFiles()?.forEach { existing ->
                    if ((existing.name.endsWith("-$MODEL_ASSET") || existing.name.endsWith(OLD_ASSET)) && existing != target) existing.delete()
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

        private fun cpuOptions(context: Context): CompiledModel.Options = CompiledModel.Options(Accelerator.CPU).apply {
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
 * Guarantees single-thread confinement for LiteRT CPU handles with clean resource cleanup, and graceful null fallback when running in JVM unit tests without native LiteRT runtime binaries.
 */
object DocumentMlRuntime {
    private const val TAG = "ScanProMlRuntime"
    /** A live frame is looked at only on phones that run the network within this time. */
    private const val LIVE_LIMIT_MS = 70L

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
    @Volatile
    private var runMillis = 0L
    private val inputBuffer by lazy { FloatArray(PageNet.INPUT_FLOATS) }

    /** Stores application [Context] and triggers non-blocking background warm-up off the UI thread. */
    fun warmUp(context: Context) {
        // Switched off (R106): no model load, no background thread work, nothing for low-memory phones to pay for.
        if (!PageNet.IS_ON) return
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
     * The page in a live camera frame, once the network is loaded: the first frame never waits for it. Null on a phone that takes
     * longer than [LIVE_LIMIT_MS] for one run: there only photos are shown to it, so the live outline keeps its pace.
     */
    fun findIfReady(gray: Mat, colourPlanes: Mat? = null): PageNet.Found? =
        if (readyOrUnavailable && !unavailable && runMillis <= LIVE_LIMIT_MS) find(gray, colourPlanes) else null

    /**
     * Where the learned finder sees the page in a frame of brightness [gray] and 2-channel `[Cb, Cr]` [colourPlanes].
     * Never on the Android main thread; null there, and when the network can't be used: the outline from the edges stands then.
     */
    fun find(gray: Mat, colourPlanes: Mat? = null): PageNet.Found? {
        if (!PageNet.IS_ON) return null
        val ctx = appContext ?: return null
        if (isMainThread()) return null
        if (unavailable) return null
        val width = gray.cols()
        val height = gray.rows()
        return runCatching {
            synchronized(inputBuffer) {
                // Read here, not by the network's thread: when the camera closes, this wait ends at once and the frame is let go of,
                // which that thread might still have been reading (F1085).
                PageNet.write(gray, colourPlanes, inputBuffer)
                executor.submit(Callable { ensureInitializedOnExecutor(ctx)?.let { PageNet.read(it.run(inputBuffer), width, height) } }).get()
            }
        }.onFailure { err ->
            Log.w(TAG, "Page finder skipped, the edges decide", err)
        }.getOrNull()
    }

    /** The page on [bitmap], from its edges and the learned finder together. */
    fun detect(bitmap: Bitmap, mode: ScanMode = ScanMode.DOCUMENT): DocumentDetection =
        DocumentEdgeDetector.detect(bitmap, null, mode) { gray, planes -> if (mode == ScanMode.BOOK) null else find(gray, planes) }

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
            DocumentSegmenter(context).also {
                segmenter = it
                loadedAccelerator = it.accelerator
                runMillis = it.runMillis
                readyOrUnavailable = true
                Log.d(TAG, "Page finder loaded on CPU (XNNPACK), ${it.runMillis} ms a run")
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
