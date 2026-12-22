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
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.scanpro.core.util.findActivity
import com.example.scanpro.model.PdfPageSize
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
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
        val webView = withContext(Dispatchers.Main) { load(context.applicationContext, html) }
        try {
            withContext(Dispatchers.Main) {
                val adapter = webView.createPrintDocumentAdapter(output.nameWithoutExtension)
                try {
                    ScanProPdfPrinter.write(adapter, paper, output)
                } catch (error: LinkageError) {
                    throw DirectPrintUnavailable(error)
                } catch (error: SecurityException) {
                    throw DirectPrintUnavailable(error)
                }
            }
        } finally {
            withContext(Dispatchers.Main) { webView.destroy() }
        }
    }

    /**
     * Fallback: opens the system print dialogue for [html] (the user picks "Save as PDF"). [context] is resolved
     * to an Activity, as the dialogue needs one.
     */
    suspend fun printWithDialog(context: Context, html: String, jobName: String, paper: PrintAttributes = A4) {
        val activity = context.findActivity() ?: (context as? Activity) ?: return
        val webView = withContext(Dispatchers.Main) { load(activity, html) }
        withContext(Dispatchers.Main) {
            val manager = activity.getSystemService(PrintManager::class.java)
            if (manager == null) {
                webView.destroy()
                return@withContext
            }
            val destroyed = AtomicBoolean(false)
            fun destroyOnce() {
                if (!destroyed.compareAndSet(false, true)) return
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    webView.destroy()
                } else {
                    Handler(Looper.getMainLooper()).post { webView.destroy() }
                }
            }
            val delegate = webView.createPrintDocumentAdapter(jobName)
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
                    delegate.onLayout(oldAttributes, newAttributes, cancellationSignal, callback, extras)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: ParcelFileDescriptor?,
                    cancellationSignal: CancellationSignal?,
                    callback: WriteResultCallback?
                ) {
                    delegate.onWrite(pages, destination, cancellationSignal, callback)
                }

                override fun onFinish() {
                    try {
                        delegate.onFinish()
                    } finally {
                        destroyOnce()
                    }
                }
            }
            val started = runCatching { manager.print(jobName, adapter, paper) }.isSuccess
            if (!started) destroyOnce()
        }
    }

    private suspend fun load(context: Context, html: String): WebView = suspendCancellableCoroutine { continuation ->
        val view = WebView(context)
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
                if (continuation.isActive) continuation.resume(view)
            }
        }
        // The cancel can arrive on any thread, and a WebView may only be destroyed on the one that made it (main).
        continuation.invokeOnCancellation { Handler(Looper.getMainLooper()).post { view.destroy() } }
        view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }
}
