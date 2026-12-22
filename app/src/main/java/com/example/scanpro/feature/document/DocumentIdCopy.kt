package com.example.scanpro.feature.document

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.feature.idshare.IdPreviewDialog
import com.example.scanpro.feature.idshare.IdPreviewState
import com.example.scanpro.feature.idshare.IdSharePrefs
import com.example.scanpro.imaging.IdShare
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.ScanPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * S18/D4: the document's "ID copy" row opens this preview of its first two pages (front, back) with the share options;
 * Share writes exactly what it shows. Closing it shares nothing. A front and a back start side by side on one page; the
 * layout and size last shared are remembered after that.
 */
@Composable
internal fun IdCopyPreview(
    pages: List<ScanPage>,
    onShare: (IdShare.Request) -> Unit,
    findWords: (suspend (ScanPage) -> List<OcrWord>)?,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val sidePages = remember(pages) { pages.sortedBy { it.position }.take(2) }
    val sides by produceState<List<Bitmap>?>(null, sidePages) {
        value = withContext(Dispatchers.IO) { sidePages.mapNotNull { ImageProcessor.decodeScaled(it.imagePath, PREVIEW_SIDE_MAX) } }
    }
    DisposableEffect(sides) {
        val shown = sides
        onDispose { shown?.forEach { it.recycle() } }
    }
    val state = remember(sidePages.size) { IdPreviewState(IdSharePrefs.purpose(context), sidePages.size, initialSheet = if (sidePages.size == 2) IdSharePrefs.sheet(context) else null) }
    val loaded = sides?.takeIf { it.isNotEmpty() && it.size == sidePages.size } ?: return
    IdPreviewDialog(
        sides = loaded,
        state = state,
        confirmLabel = stringResource(R.string.id_preview_share),
        onConfirm = { request ->
            if (sidePages.size == 2) IdSharePrefs.saveSheet(context, request.sheet)
            onClose(); onShare(request)
        },
        onClose = onClose,
        findWords = { index -> findWords?.invoke(sidePages[index]) ?: sidePages[index].ocrWords },
    )
}

/** The preview draws a side a few hundred dp wide: 1200 px is plenty and light on memory. */
private const val PREVIEW_SIDE_MAX = 1200
