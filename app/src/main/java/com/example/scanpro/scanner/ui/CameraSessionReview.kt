package com.example.scanpro.scanner.ui

import android.net.Uri
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.scanner.SessionPageReview
import com.example.scanpro.scanner.SessionReviewState
import com.example.scanpro.scanner.decodeIdSheet
import com.example.scanpro.scanner.encodeIdSheet
import java.io.File

/**
 * R332: the camera's review edits as kept in the session folder. The screen keys its per-page maps by the page's URI;
 * the file keys them by the photo's file name, which stays the same when the session is picked up again.
 */
internal fun sessionReviewStateOf(
    pages: List<Uri>,
    quads: Map<String, CropQuad>,
    filters: Map<String, PageFilter>,
    adjustments: Map<String, PageAdjustments>,
    scanState: CameraScannerState,
    sessionFilter: PageFilter?,
    fallbackFilter: PageFilter?,
    fallbackAdjustments: PageAdjustments?,
    googlePageKeys: List<String> = emptyList(),
): SessionReviewState {
    val byName = LinkedHashMap<String, SessionPageReview>()
    pages.forEach { uri ->
        val name = photoNameOf(uri) ?: return@forEach
        val key = uri.toString()
        byName[name] = SessionPageReview(quads[key], filters[key], adjustments[key])
    }
    val names = pages.associate { it.toString() to photoNameOf(it) }
    return SessionReviewState(
        pages = byName,
        mode = scanState.scanMode,
        name = scanState.documentName.takeIf { it.isNotBlank() },
        folder = scanState.documentFolder.takeIf { it.isNotBlank() },
        sessionFilter = sessionFilter,
        fallbackFilter = fallbackFilter,
        fallbackAdjustments = fallbackAdjustments,
        idKind = scanState.idKind.name,
        idComposite = scanState.idComposite?.let { names[it] },
        idSheet = scanState.idSheet?.takeIf { scanState.idComposite != null }?.let(::encodeIdSheet),
        idSealed = scanState.idSealed.mapNotNull { names[it] },
        bookLayout = scanState.bookLayout,
        bookHalves = scanState.bookHalves.mapNotNull { names[it] },
        saveAsImages = scanState.saveAsImages,
        googlePages = googlePageKeys.mapNotNull { names[it] },
    )
}

/** The pages of a scan picked up again that came from Google's scanner, keyed as the screen keys them. */
internal fun resumedGooglePages(pages: List<Uri>, review: SessionReviewState?): List<String> =
    pages.filter { photoNameOf(it) in review?.googlePages.orEmpty() }.map { it.toString() }

/** The values [pick] finds in [review] for each of [pages], keyed by the page's URI as the screen keys them. */
internal fun <T : Any> resumedPageValues(pages: List<Uri>, review: SessionReviewState?, pick: (SessionPageReview) -> T?): Map<String, T> {
    if (review == null) return emptyMap()
    return pages.mapNotNull { uri ->
        val value = photoNameOf(uri)?.let(review.pages::get)?.let(pick) ?: return@mapNotNull null
        uri.toString() to value
    }.toMap()
}

/**
 * Puts the scan-wide review choices of a scan picked up again back on [scanState]: the typed name, the folder, the ID
 * card kind and composed page, the book layout and halves, the format (PDF or Images). A scan kept before the format was
 * written down gets [rememberedSaveAsImages], the format picked last, as a new scan does. The mode was given to the state
 * when it was made. The mode's introduction is not offered again: this scan was already taken in that mode.
 */
internal fun applyResumedReview(
    scanState: CameraScannerState,
    review: SessionReviewState,
    pages: List<Uri>,
    rememberedSaveAsImages: Boolean = false,
) {
    val byName = pages.mapNotNull { uri -> photoNameOf(uri)?.let { it to uri.toString() } }.toMap()
    review.name?.let { scanState.documentName = it }
    review.folder?.let { scanState.documentFolder = it }
    review.idKind?.let { name -> IdCardKind.entries.firstOrNull { it.name == name } }?.let { scanState.idKind = it }
    review.idComposite?.let(byName::get)?.let { scanState.idComposite = it }
    review.idSheet?.let(::decodeIdSheet)?.let { scanState.idSheet = it }
    scanState.idSealed = review.idSealed.mapNotNull(byName::get)
    review.bookLayout?.let { scanState.bookLayout = it }
    if (review.bookHalves.isNotEmpty()) scanState.bookHalves = review.bookHalves.mapNotNull(byName::get)
    scanState.saveAsImages = review.saveAsImages ?: rememberedSaveAsImages
    scanState.introShownFor = (scanState.introShownFor + listOf(scanState.scanMode.name, PASSPORT_INTRO, ID_ONE_SIDE_INTRO)).distinct()
}

private fun photoNameOf(uri: Uri): String? = uri.path?.let { File(it).name }?.takeIf { it.isNotEmpty() }
