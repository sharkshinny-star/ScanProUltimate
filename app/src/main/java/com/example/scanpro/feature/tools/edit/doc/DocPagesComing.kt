package com.example.scanpro.feature.tools.edit.doc

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

internal const val DOC_COMING_TAG = "doc_pages_coming"
internal const val DOC_COMING_NOTE_TAG = "doc_pages_coming_note"

/** A tap made on a page before its words were read: the page and where on it, as shares of its width and height. */
internal data class EarlyTap(val page: Int, val x: Float, val y: Float)

/**
 * The PDF's pages while their words are still being read (F825; an empty outline stood here for as long as a long PDF took):
 * the same list in the same place with the same page pictures, so the editor takes over without a jump. It scrolls, and a tap
 * is handed on ([onTap]) to be opened when the words are there.
 */
@Composable
internal fun DocPagesComing(pageCount: Int, source: DocPageSource, listState: LazyListState, onTap: (EarlyTap) -> Unit) {
    // The first page's shape stands in for a page whose own is not read yet: most PDFs have one page size.
    val firstAspect by produceState(A4_ASPECT, source) { source.aspect(0)?.let { value = it } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().testTag(DOC_COMING_TAG), state = listState,
            contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(pageCount, key = { it }) { index -> ComingPage(index, source, firstAspect, onTap) }
        }
        Surface(
            shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).widthIn(max = 420.dp).testTag(DOC_COMING_NOTE_TAG)
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.requiredSize(18.dp), color = MaterialTheme.colorScheme.inversePrimary, strokeWidth = 2.dp)
                Text(
                    stringResource(R.string.doc_edit_reading), style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}

@Composable
private fun ComingPage(index: Int, source: DocPageSource, firstAspect: Float, onTap: (EarlyTap) -> Unit) {
    val own by produceState<Float?>(null, index, source) { value = source.aspect(index) }
    val tapped by rememberUpdatedState(onTap)
    BoxWithConstraints(
        Modifier.fillMaxWidth().aspectRatio(own ?: firstAspect).background(Color.White).testTag(DOC_PAGE_TAG + index)
            .pointerInput(index) { detectTapGestures { tapped(EarlyTap(index, it.x / size.width, it.y / size.height)) } }
    ) {
        // The width the editor itself will ask for, so its first picture comes from the cache.
        val width = docRenderWidth(constraints.maxWidth)
        var picture by remember(index) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(index, width) { picture = source.original(index, width) }
        picture?.let { Image(remember(it) { it.asImageBitmap() }, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
    }
}

/** How wide a page shown [widthPx] wide is drawn: in steps of 256, so a small change of size does not draw it again. */
internal fun docRenderWidth(widthPx: Int): Int = ((widthPx + 255) / 256 * 256).coerceIn(256, 2048)

private const val A4_ASPECT = 595f / 842f
