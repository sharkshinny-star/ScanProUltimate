package com.example.scanpro.imaging

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintManager
import android.print.ScanProPdfPrinter
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.VisibleForTesting
import com.example.scanpro.core.util.findActivity
import com.example.scanpro.model.PdfPageSize
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Lays out an HTML document (from [OfficeToHtml]) into pages of the chosen [paper] (A4 unless told otherwise) with the system's print engine, the same one behind
 * "Save as PDF", so headings and table rows are not cut in half. The page is shown in an offscreen WebView with
 * scripts, file and content access off, and every network request refused: nothing leaves the phone.
 */
object HtmlToPdf {
    /** Thrown when the print engine can't be driven directly; the caller then offers the system print dialogue. */
    class DirectPrintUnavailable(cause: Throwable) : Exception(cause)

    /**
     * Thrown when there is no WebView to lay the pages out: Android ended its renderer (often to free memory) or the
     * phone has WebView turned off. The print dialogue needs a WebView too, so it is no way round this one.
     */
    class RendererGone(cause: Throwable? = null) : Exception(cause)

    /** Makes the offscreen WebView; a test puts a stand-in here. */
    @VisibleForTesting
    internal var newWebView: (Context) -> WebView = { WebView(it) }

    /** A loaded page. [gone] fails with [RendererGone] once Android has ended the renderer; the view is then unusable. */
    private class Page(val view: WebView) {
        val gone = CompletableDeferred<Nothing>()
        private val destroyed = AtomicBoolean(false)

        /** Destroys the view once, however many callers ask, and always on the main thread that made it. */
        fun destroy() {
            if (!destroyed.compareAndSet(false, true)) return
            if (Looper.myLooper() == Looper.getMainLooper()) view.destroy()
            else Handler(Looper.getMainLooper()).post { view.destroy() }
        }
    }

    val A4: PrintAttributes = paper(PdfPageSize.A4, landscape = false)

    /** The print settings for pages of [size], upright or on their side. A document has no size of its own, so AUTO is A4. */
    fun paper(size: PdfPageSize, landscape: Boolean): PrintAttributes {
        val upright = when (size) {
            PdfPageSize.AUTO, PdfPageSize.A4 -> PrintAttributes.MediaSize.ISO_A4
            PdfPageSize.LETTER -> PrintAttributes.MediaSize.NA_LETTER
            PdfPageSize.LEGAL -> PrintAttributes.MediaSize.NA_LEGAL
        }
        return PrintAttributes.Builder()
            .setMediaSize(if (landscape) upright.asLandscape() else upright.asPortrait())
            .setResolution(PrintAttributes.Resolution("pdf", "pdf", 600, 600))
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
    }

    /** Writes [html] to [output] as a PDF on [paper]. Must be able to reach the main thread (the WebView lives there). */
    suspend fun write(context: Context, html: String, output: File, paper: PrintAttributes = A4) {
        val page = withContext(Dispatchers.Main) { load(context.applicationContext, html) }
        try {
            withContext(Dispatchers.Main) {
                // The renderer may have gone between loading and here; a destroyed view must not be printed.
                if (page.gone.isCompleted) page.gone.await()
                coroutineScope {
                    // The print callbacks may never come once the renderer has gone, so its end stops the wait.
                    val watch = launch(start = CoroutineStart.UNDISPATCHED) { page.gone.await() }
                    val adapter = page.view.createPrintDocumentAdapter(output.nameWithoutExtension)
                    try {
                        ScanProPdfPrinter.write(adapter, paper, output)
                    } catch (error: LinkageError) {
                        throw DirectPrintUnavailable(error)
                    } catch (error: SecurityException) {
                        throw DirectPrintUnavailable(error)
                    }
                    watch.cancel()
                }
            }
        } catch (error: RendererGone) {
            output.delete() // Half a PDF is not a result.
            throw error
        } finally {
            page.destroy()
        }
    }

    /**
     * Fallback: opens the system print dialogue for [html] (the user picks "Save as PDF"). [context] is resolved
     * to an Activity, as the dialogue needs one. False when the dialogue could not be opened.
     */
    suspend fun printWithDialog(context: Context, html: String, jobName: String, paper: PrintAttributes = A4): Boolean {
        val activity = context.findActivity() ?: (context as? Activity) ?: return false
        val page = try {
            withContext(Dispatchers.Main) { load(activity, html) }
        } catch (_: RendererGone) {
            return false
        }
        return withContext(Dispatchers.Main) {
            val manager = activity.getSystemService(PrintManager::class.java)
            if (manager == null || page.gone.isCompleted) {
                page.destroy()
                return@withContext false
            }
            val delegate = page.view.createPrintDocumentAdapter(jobName)
            val adapter = object : PrintDocumentAdapter() {
                override fun onStart() {
                    delegate.onStart()
                }

                override fun onLayout(
                    oldAttributes: PrintAttributes?,
                    newAttributes: PrintAttributes?,
                    cancellationSignal: CancellationSignal?,
                    callback: LayoutResultCallback?,
                    extras: Bundle?
                ) {
                    if (page.gone.isCompleted) callback?.onLayoutFailed(null)
                    else delegate.onLayout(oldAttributes, newAttributes, cancellationSignal, callback, extras)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: ParcelFileDescriptor?,
                    cancellationSignal: CancellationSignal?,
                    callback: WriteResultCallback?
                ) {
                    if (page.gone.isCompleted) callback?.onWriteFailed(null)
                    else delegate.onWrite(pages, destination, cancellationSignal, callback)
                }

                override fun onFinish() {
                    try {
                        delegate.onFinish()
                    } finally {
                        page.destroy()
                    }
                }
            }
            val started = runCatching { manager.print(jobName, adapter, paper) }.isSuccess
            if (!started) page.destroy()
            started
        }
    }

    private suspend fun load(context: Context, html: String): Page = suspendCancellableCoroutine { continuation ->
        val view = try {
            newWebView(context)
        } catch (error: Exception) {
            throw RendererGone(error) // WebView, and whatever could stand in for it, is turned off or missing.
        }
        val page = Page(view)
        view.settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            loadsImagesAutomatically = true
        }
        view.webViewClient = object : WebViewClient() {
            // Images arrive inline as data: URIs; anything else the document points at is refused.
            override fun shouldInterceptRequest(target: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url?.toString().orEmpty()
                return if (url.startsWith("data:")) null
                else WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }

            override fun shouldOverrideUrlLoading(target: WebView?, request: WebResourceRequest?) = true

            override fun onPageFinished(loaded: WebView?, url: String?) {
                if (continuation.isActive) continuation.resume(page)
            }

            // Without this Android closes the whole app, with every other running job, when it ends the renderer.
            override fun onRenderProcessGone(target: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                val error = RendererGone()
                page.destroy()
                page.gone.completeExceptionally(error)
                if (continuation.isActive) continuation.resumeWithException(error)
                return true
            }
        }
        continuation.invokeOnCancellation { page.destroy() } // The cancel can arrive on any thread.
        view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }
}
