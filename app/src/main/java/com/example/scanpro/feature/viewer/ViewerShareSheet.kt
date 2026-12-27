package com.example.scanpro.feature.viewer

import com.example.scanpro.core.designsystem.cappedFontScale
import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.SheetHeader
import com.example.scanpro.feature.document.LargeFileNotice
import com.example.scanpro.feature.document.ShareAsHeader
import com.example.scanpro.feature.document.ShareFirstTimeTip
import com.example.scanpro.imaging.ViewerShareEngine
import com.example.scanpro.core.designsystem.MainButton

/** How the viewer's Share sheet sends the PDF (E19). [WHOLE] is preselected so one tap still shares. */
enum class ViewerShareMode { WHOLE, PAGES, SMALLER, IMAGES }

/** The sheet's answer: the [mode] and, for [ViewerShareMode.PAGES] and [ViewerShareMode.IMAGES], the 1-based [pages] (null: all). */
data class ViewerShareChoice(val mode: ViewerShareMode, val pages: List<Int>? = null)

/**
 * The Share sheet of the PDF viewer: the same header as the document's Share sheet (page stack, "Share as: name (size)")
 * and four ways to send the file. [smallerBytes] is the Compress engine's estimate for a smaller copy (null while it is
 * worked out); [thumbnail] draws a page small, 0-based, or null when it cannot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerShareSheet(
    fileName: String,
    sizeBytes: Long,
    pageCount: Int,
    smallerBytes: Long?,
    busy: Boolean,
    thumbnail: suspend (pageIndex: Int) -> Bitmap?,
    onShare: (ViewerShareChoice) -> Unit,
    onDismiss: () -> Unit,
    /** The PDF opened with a password: pictures cannot carry it, and the sheet says so before they are shared (M6). */
    passwordProtected: Boolean = false
) {
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    var mode by rememberSaveable { mutableStateOf(ViewerShareMode.WHOLE) }
    var selected by rememberSaveable { mutableStateOf(setOf(1)) }
    var rangeText by rememberSaveable { mutableStateOf("") }
    val rangeResult = remember(rangeText, pageCount) {
        if (rangeText.isBlank()) null else ViewerShareEngine.pagesFromRanges(rangeText, pageCount)
    }
    val rangeInvalid = rangeResult?.isFailure == true
    // A one-page PDF cannot be cut into pages, and smaller copies only make sense when there is something to save.
    val canPickPages = pageCount > 1
    val chosenPages = selected.sorted()
    val canShare = !busy && when (mode) {
        ViewerShareMode.PAGES -> canPickPages && chosenPages.isNotEmpty() && !rangeInvalid
        else -> true
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            SheetHeader(stringResource(R.string.common_share), onClose = onDismiss)
            val first by produceState<Bitmap?>(null, pageCount) { value = runCatching { thumbnail(0) }.getOrNull() }
            ShareAsHeader(fileName, sizeBytes, pageCount) {
                first?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
            if (ViewerShareEngine.isLarge(sizeBytes) && mode == ViewerShareMode.WHOLE) {
                LargeFileNotice(onShrink = { mode = ViewerShareMode.SMALLER })
            }
            ShareFirstTimeTip()

            Column(Modifier.fillMaxWidth().padding(top = 12.dp).selectableGroup()) {
                ModeRow(ViewerShareMode.WHOLE, mode, stringResource(R.string.share_mode_whole, size(sizeBytes)), null) { mode = it }
                if (canPickPages) {
                    ModeRow(ViewerShareMode.PAGES, mode, stringResource(R.string.share_mode_pages), null) { mode = it }
                }
                ModeRow(
                    ViewerShareMode.SMALLER, mode, stringResource(R.string.share_mode_smaller),
                    smallerBytes?.let { stringResource(R.string.doc_share_pdf_about, size(minOf(it, sizeBytes))) }
                        ?: stringResource(R.string.doc_share_pdf_estimating)
                ) { mode = it }
                val imagesDetail = if (passwordProtected) {
                    stringResource(R.string.share_mode_images_hint) + " " + stringResource(R.string.viewer_share_images_unprotected)
                } else stringResource(R.string.share_mode_images_hint)
                ModeRow(ViewerShareMode.IMAGES, mode, stringResource(R.string.share_mode_images), imagesDetail) { mode = it }
            }

            if (mode == ViewerShareMode.PAGES) {
                PagePicker(
                    pageCount = pageCount,
                    selected = selected,
                    rangeText = rangeText,
                    rangeInvalid = rangeInvalid,
                    thumbnail = thumbnail,
                    onToggle = { page, on -> selected = if (on) selected + page else selected - page; rangeText = "" },
                    onRange = { text ->
                        rangeText = text
                        ViewerShareEngine.pagesFromRanges(text, pageCount).getOrNull()?.let { selected = it.toSet() }
                    }
                )
            }

            Spacer(Modifier.height(16.dp))
            MainButton(
                onClick = {
                    onShare(
                        when (mode) {
                            ViewerShareMode.PAGES -> ViewerShareChoice(mode, chosenPages)
                            else -> ViewerShareChoice(mode)
                        }
                    )
                },
                enabled = canShare,
                modifier = Modifier.fillMaxWidth().testTag("viewer-share-go")
            ) {
                if (busy) CircularProgressIndicator(Modifier.requiredSize(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (busy) stringResource(R.string.share_working) else stringResource(R.string.common_share))
            }
        }
    }
}

@Composable
private fun ModeRow(mode: ViewerShareMode, current: ViewerShareMode, label: String, detail: String?, onPick: (ViewerShareMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected = mode == current, role = Role.RadioButton, onClick = { onPick(mode) })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = mode == current, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PagePicker(
    pageCount: Int,
    selected: Set<Int>,
    rangeText: String,
    rangeInvalid: Boolean,
    thumbnail: suspend (Int) -> Bitmap?,
    onToggle: (page: Int, on: Boolean) -> Unit,
    onRange: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(
            stringResource(R.string.doc_share_pdf_pages_some, selected.size, pageCount),
            style = MaterialTheme.typography.titleSmall
        )
        OutlinedTextField(
            value = rangeText,
            onValueChange = onRange,
            isError = rangeInvalid,
            singleLine = true,
            label = { Text(stringResource(R.string.share_pages_hint)) },
            supportingText = if (rangeInvalid) { { Text(stringResource(R.string.share_pages_invalid)) } } else null,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("viewer-share-range")
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            items((1..pageCount).toList(), key = { it }, contentType = { "share_page" }) { page ->
                val on = page in selected
                val bitmap by produceState<Bitmap?>(null, page) { value = runCatching { thumbnail(page - 1) }.getOrNull() }
                val label = stringResource(R.string.viewer_page_of, page, pageCount)
                Box(
                    Modifier.requiredSize(width = 60.dp, height = 80.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .toggleable(value = on, role = Role.Checkbox, onValueChange = { onToggle(page, it) })
                        .semantics { contentDescription = label }
                ) {
                    bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    if (!on) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)))
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp).clip(CircleShape)
                            .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        if (on) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                        else Text(page.toString(), style = MaterialTheme.typography.labelSmall.cappedFontScale(1f)) // The circle does not grow with the font size (F944).
                    }
                }
            }
        }
    }
}

/** A PDF's size: a file's length, or the size a content provider reports. 0 when unknown. */
internal fun pdfSizeBytes(context: android.content.Context, uri: android.net.Uri): Long {
    if (uri.scheme == "file") return uri.path?.let { java.io.File(it).length() } ?: 0L
    return runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        }
    }.getOrNull() ?: 0L
}

/**
 * Opens the Share sheet for the PDF on screen and does what was chosen. [original] is the file as it came (shared
 * as it is for "Whole PDF", so a protected PDF stays protected); [source] is the copy the viewer can read, which is
 * the unlocked one for a protected PDF, so pages, smaller copies and pictures work after the password was given.
 * [password] is the one the PDF was opened with: selected pages and a smaller copy are locked with it again (M6), and
 * keep the limits it leaves in place. When those cannot be read or put on, nothing is shared and the message says so.
 * A PDF that opens without a password but does not allow printing, copying or editing keeps those limits on its pages
 * and its smaller copy too; if they cannot be put on, the user is asked before the copy is shared without them.
 */
@Composable
internal fun ViewerShare(
    source: android.net.Uri,
    title: String,
    pageCount: Int,
    thumbnail: suspend (pageIndex: Int) -> Bitmap?,
    onShareOriginal: () -> Unit,
    onDismiss: () -> Unit,
    original: android.net.Uri = source,
    password: String? = null,
    /**
     * Asked before the pages of a PDF that forbids copying leave as pictures, which cannot carry its limits. The permissions
     * password typed there lifts the limits of a shared copy too.
     */
    permissions: PdfPermissionGate? = null
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    // A copy whose source's limits could not be put on it: it waits here for the user's answer.
    var unrestricted by remember { mutableStateOf<java.io.File?>(null) }
    val sizeBytes by produceState(0L, original) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { pdfSizeBytes(context, original) } }
    val smaller by produceState<Long?>(null, source) {
        value = runCatching { com.example.scanpro.imaging.CompressPdfEngine.estimate(context, source).bytes[com.example.scanpro.imaging.CompressionPreset.BALANCED] }
            .getOrNull() ?: ViewerShareEngine.SMALL_TARGET
    }
    val baseName = title.substringBeforeLast('.', title).ifBlank { "document" }
    val failed = stringResource(R.string.share_failed)
    val share: (ViewerShareChoice) -> Unit = { choice ->
        if (choice.mode == ViewerShareMode.WHOLE) {
            onShareOriginal(); onDismiss()
        } else {
            busy = true
            scope.launch {
                try {
                    // Read before any copy is made: a failure here shares nothing.
                    val limits = if (choice.mode != ViewerShareMode.IMAGES) sourceRestrictions(context, original, password) else null
                    when (choice.mode) {
                        ViewerShareMode.PAGES -> {
                            val pages = ViewerShareEngine.selectedPages(context, source, choice.pages.orEmpty(), "$baseName (pages).pdf")
                            val file = lockSharedCopy(pages, password, limits, permissions?.accepted)
                            com.example.scanpro.core.ui.shareFile(context, file.path, "application/pdf", title)
                        }
                        ViewerShareMode.SMALLER ->
                            if (sizeBytes in 1..ViewerShareEngine.SMALL_TARGET) onShareOriginal()
                            else {
                                val result = ViewerShareEngine.smallerCopy(context, source, "$baseName (smaller).pdf")
                                val file = lockSharedCopy(result.outputFile, password, limits, permissions?.accepted)
                                com.example.scanpro.core.ui.shareFile(context, file.path, "application/pdf", title)
                            }
                        else -> {
                            val images = ViewerShareEngine.asImages(context, source, choice.pages)
                            if (images.isNotEmpty()) com.example.scanpro.core.ui.shareFile(
                                context, images.first().path, "image/jpeg", title, images.drop(1).map { it.path }
                            )
                        }
                    }
                    onDismiss()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (open: SharedCopyNotRestricted) {
                    unrestricted = open.file
                } catch (error: Exception) {
                    android.widget.Toast.makeText(context, com.example.scanpro.core.text.failureText(error, failed), android.widget.Toast.LENGTH_LONG).show()
                } finally {
                    busy = false
                }
            }
        }
    }
    ViewerShareSheet(
        fileName = if (title.endsWith(".pdf", ignoreCase = true)) title else "$title.pdf",
        sizeBytes = sizeBytes,
        pageCount = pageCount,
        smallerBytes = smaller,
        busy = busy,
        thumbnail = thumbnail,
        onShare = { choice ->
            if (choice.mode == ViewerShareMode.IMAGES && permissions != null) permissions.run(PdfRight.COPY) { share(choice) } else share(choice)
        },
        onDismiss = { if (!busy) onDismiss() },
        passwordProtected = password != null
    )
    unrestricted?.let { file ->
        UnrestrictedShareDialog(
            onShare = {
                unrestricted = null
                com.example.scanpro.core.ui.shareFile(context, file.path, "application/pdf", title)
                onDismiss()
            },
            onCancel = {
                file.delete()
                unrestricted = null
            }
        )
    }
}

internal const val VIEWER_SHARE_UNRESTRICTED_TAG = "viewer_share_unrestricted"
internal const val VIEWER_SHARE_UNRESTRICTED_CONFIRM_TAG = "viewer_share_unrestricted_confirm"

/**
 * Asked when a copy of a restricted PDF could not be given the same limits: it says so plainly, and nothing is shared
 * unless the user chooses "Share anyway". Cancel (or a tap outside) shares nothing.
 */
@Composable
internal fun UnrestrictedShareDialog(onShare: () -> Unit, onCancel: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onCancel,
        modifier = Modifier.testTag(VIEWER_SHARE_UNRESTRICTED_TAG),
        title = { Text(stringResource(R.string.viewer_share_unrestricted_title)) },
        text = { Text(stringResource(R.string.viewer_share_unrestricted_body)) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onShare, modifier = Modifier.testTag(VIEWER_SHARE_UNRESTRICTED_CONFIRM_TAG)) {
                Text(stringResource(R.string.viewer_share_unrestricted_confirm))
            }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) } }
    )
}

/** A copy of a restricted PDF that could not be restricted again; [file] is the copy, still without limits and not yet shared. */
internal class SharedCopyNotRestricted(val file: java.io.File, cause: Throwable) : Exception(cause)

/**
 * The permission flags of the PDF at [original] when it opens without a password but with limits (no printing, copying
 * or editing), else null. A link that is not a file is read through a temporary copy, deleted at once.
 *
 * With the [password] the person typed to open it: the limits it has then (a different permissions password lifts them),
 * null when that password gives every right. Throws when they cannot be read, so no copy with fewer limits is made.
 */
internal suspend fun sourceRestrictions(context: android.content.Context, original: android.net.Uri, password: String? = null): Int? =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (password != null) {
            val limits = com.example.scanpro.imaging.PdfSecurity.limits(context, original, password)
            if (limits.unknown) throw java.io.IOException("The limits of the protected PDF could not be read")
            return@withContext limits.flags
        }
        val direct = original.takeIf { it.scheme == "file" }?.path?.let { java.io.File(it) }
        val file = direct ?: java.io.File(context.cacheDir, "share_limits_${java.util.UUID.randomUUID()}.pdf").also { temp ->
            try {
                (context.contentResolver.openInputStream(original) ?: throw java.io.FileNotFoundException()).use { input ->
                    temp.outputStream().use { input.copyTo(it) }
                }
            } catch (error: Throwable) {
                temp.delete()
                throw error
            }
        }
        try {
            com.example.scanpro.imaging.PdfSecurity.restrictionFlags(file)
        } catch (_: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
            null
        } finally {
            if (direct == null) file.delete()
        }
    }

/**
 * M6: a copy made from the unlocked copy of a protected PDF is locked again with [password] before it is shared, as the
 * tools lock their results again; it is never shared open. If locking fails, the copy is deleted and the error goes to
 * the share's failure message.
 *
 * No [password] but [restrictions] (the source opens freely yet forbids printing, copying or editing, see
 * [sourceRestrictions]): the copy gets the same permission flags under a fresh random owner password, since the source's
 * own is not known. If that fails the copy is kept and [SharedCopyNotRestricted] is thrown, so the user can be asked.
 * Both (the source's open password gives only limited rights): the copy opens with [password] and has [restrictions],
 * under a fresh random owner password; a failure deletes the copy, as with [password] alone. Neither: [file] as it is.
 * [permissionsPassword] takes the place of the random owner password when the source's own was typed.
 */
internal suspend fun lockSharedCopy(
    file: java.io.File,
    password: String?,
    restrictions: Int? = null,
    permissionsPassword: String? = null,
    restrict: (java.io.File, java.io.File, Int) -> Unit = { from, to, flags ->
        com.example.scanpro.imaging.PdfSecurity.restrict(from, to, flags, permissionsPassword = permissionsPassword)
    }
): java.io.File {
    if (password == null) return if (restrictions == null) file else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val staged = java.io.File(file.parentFile, file.name + ".locking")
        try {
            restrict(file, staged, restrictions)
            if (!staged.renameTo(file)) staged.copyTo(file, overwrite = true)
            file
        } catch (error: Exception) {
            throw SharedCopyNotRestricted(file, error)
        } finally {
            staged.delete()
        }
    }
    return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val staged = java.io.File(file.parentFile, file.name + ".locking")
        try {
            if (restrictions == null) com.example.scanpro.imaging.PdfSecurity.protect(file, staged, password, enforceMinimum = false)
            else com.example.scanpro.imaging.PdfSecurity.restrict(file, staged, restrictions, openPassword = password, permissionsPassword = permissionsPassword)
            if (!staged.renameTo(file)) staged.copyTo(file, overwrite = true)
            file
        } catch (error: Throwable) {
            file.delete()
            throw error
        } finally {
            staged.delete()
        }
    }
}
