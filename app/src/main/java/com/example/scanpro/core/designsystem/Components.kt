package com.example.scanpro.core.designsystem

import com.example.scanpro.core.ui.rememberLeaveGuard
import com.example.scanpro.core.ui.LeaveQuestion
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.ui.platform.testTag
import com.example.scanpro.core.designsystem.scenes.LoadingShimmer
import com.example.scanpro.core.designsystem.scenes.ScanBeamProgressBar
import com.example.scanpro.core.designsystem.scenes.TaskRing
import com.example.scanpro.core.designsystem.scenes.window
import androidx.compose.foundation.basicMarquee
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.imaging.ThumbnailStore
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.semantics.LiveRegionMode
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.core.memory.MemoryTrim
import kotlinx.coroutines.delay

// Decoded thumbnails keyed by path, file version and decode size, so scrolling back
// through the library reuses bitmaps instead of hitting the disk again.
// Trimmed when Android runs short of memory or the app goes to the background (F308, MemoryTrim).
private val thumbnailCache = MemoryTrim.track(object : LruCache<String, Bitmap>(
    (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
})

/** The full cache key last used for each thumbnail request, so a revisit can draw from the cache at once. */
private val latestCacheKey = LruCache<String, String>(512)

/** Decode size for small list/strip thumbnails. */
const val THUMBNAIL_SMALL = 256
/** Decode size for grid cards: sharp in a 150dp cell on dense screens, a quarter of the memory of the page preview. */
const val THUMBNAIL_GRID = 420
/** Decode size for medium previews. */
const val THUMBNAIL_MEDIUM = 640
/** Decode size for the full-width page preview. */
const val THUMBNAIL_LARGE = 1600

@Composable
fun PageThumbnail(
    path: String?,
    modifier: Modifier = Modifier,
    maxDimension: Int = THUMBNAIL_MEDIUM,
    /**
     * Anything that changes when the image is re-rendered in place, normally the page itself. Edits
     * overwrite the same file, and with unchanged arguments this call would be skipped and keep showing
     * the old cached bitmap.
     */
    version: Any? = null,
    /** Corner shape of the placeholder; the image itself is clipped to it as well. */
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp),
    /** Placeholder colour shown while the thumbnail loads, or when the page has no image. */
    background: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    /**
     * What a screen reader says for the image; pass e.g. "Page 3 of 12" where the position is known,
     * or null when the container describes it.
     */
    contentDescription: String? = stringResource(R.string.ui_scanned_page),
    /** Told with the picture's width over height as the picture for these arguments comes up. */
    onShown: ((Float) -> Unit)? = null
) {
    // The file's timestamp is part of the cache key, but reading it is disk I/O, so it happens on the
    // IO thread. Meanwhile, the last bitmap shown for this request is drawn straight away, so coming
    // back to a tab shows its thumbnails instantly instead of blank placeholders.
    val requestKey = remember(path, version, maxDimension) { path?.let { "$it|${version.hashCode()}|$maxDimension" } }
    val appContext = LocalContext.current.applicationContext
    // The request whose load has finished, found or not, so a page that cannot be read stops shimmering.
    var settledKey by remember { mutableStateOf<String?>(null) }
    val bitmap by produceState(initialValue = requestKey?.let { latestCacheKey[it] }?.let { thumbnailCache[it] }, key1 = requestKey) {
        if (path == null || requestKey == null) {
            value = null
            return@produceState
        }
        value = withContext(BackgroundWork.thumbnails) {
            val cacheKey = "$requestKey|${File(path).lastModified()}"
            // Misses fall through to the on-disk previews before the full-size page is decoded.
            (thumbnailCache.get(cacheKey) ?: ThumbnailStore.load(appContext, path, maxDimension)?.also {
                thumbnailCache.put(cacheKey, it)
            })?.also { latestCacheKey.put(requestKey, cacheKey) }
        }?.also { onShown?.invoke(it.width.toFloat() / it.height) }
        settledKey = requestKey
    }

    val placeholder = if (background == androidx.compose.ui.graphics.Color.Unspecified) MaterialTheme.colorScheme.surfaceContainerHigh else background
    Box(
        modifier = modifier
            .clip(shape)
            .background(placeholder, shape),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image == null) {
            // A band of light sweeps the placeholder while the page loads; every thumbnail shares one clock,
            // so a scrolling grid sweeps together instead of flickering the way a spinner per card did.
            if (path != null && settledKey != requestKey) {
                LoadingShimmer(Modifier.matchParentSize())
            }
        } else {
            val imageBitmap = remember(image) { image.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }
    }
}

/** What is typed in a [TextInputDialog], and the text it [start]ed from. */
internal class TextDraft(value: MutableState<TextFieldValue>, start: MutableState<String>) {
    var value by value
    var start by start
    val changed get() = value.text != start
}

/**
 * The draft of a [TextInputDialog]. Saveable: turning the phone while typing must not wipe it (the dialog itself comes
 * back after a rotation). [initial] can also change while the dialog is open (a page's text read in the background):
 * once something was typed the draft stays as it is; an untouched field shows the new text.
 */
@Composable
internal fun rememberTextDraft(initial: String, selectAll: Boolean, atStart: Boolean = false): TextDraft {
    // Single-line values (names, tags) start selected so typing replaces them; longer text such as OCR
    // starts with the cursor at the end so a stray keypress can't wipe it.
    fun fresh() = TextFieldValue(initial, if (selectAll) TextRange(0, initial.length) else if (atStart) TextRange.Zero else TextRange(initial.length))
    val start = rememberSaveable { mutableStateOf(initial) }
    val value = rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(fresh()) }
    val draft = remember { TextDraft(value, start) }
    LaunchedEffect(initial) {
        if (initial != draft.start && !draft.changed) {
            draft.start = initial
            draft.value = fresh()
        }
    }
    return draft
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String = "",
    label: String,
    confirmLabel: String = stringResource(R.string.common_save),
    maxLines: Int = 1,
    allowBlank: Boolean = false,
    /** An optional explanation above the field. */
    message: String? = null,
    /** When set (".pdf"), the field is a [FileNameField]: 2-3 lines, fixed extension suffix, "Saved as" line (H11). */
    fileExtension: String? = null,
    /** For a long text: closing with changed words asks "Save your changes?" first. */
    asksBeforeClosing: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val draft = rememberTextDraft(initial, selectAll = maxLines == 1)
    var value by draft::value
    val focusRequester = remember { FocusRequester() }
    val canConfirm = allowBlank || value.text.isNotBlank()
    val guard = rememberLeaveGuard(
        { asksBeforeClosing && draft.changed }, onDismiss, onSave = { onConfirm(value.text) }.takeIf { canConfirm }
    )
    AlertDialog(
        onDismissRequest = guard::close,
        title = { Text(title) },
        text = {
            // Inside the dialog's own window, where the field exists by the time the effect runs.
            LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
            // Scrolls, so the field stays reachable with a big font, in landscape or above the keyboard.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (message != null) {
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
                }
                if (fileExtension != null) {
                    FileNameField(value, { value = it }, label, Modifier, fileExtension, onDone = { if (canConfirm) onConfirm(value.text) }, focusRequester = focusRequester)
                } else {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(label) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    maxLines = maxLines,
                    singleLine = maxLines == 1,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = if (maxLines == 1) ImeAction.Done else ImeAction.Default
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (canConfirm) onConfirm(value.text) })
                )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canConfirm,
                onClick = { onConfirm(value.text) }
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
    LeaveQuestion(guard)
}

/**
 * The shared sheet header (U9, F398): the title as a heading, an optional line under it, and Close at the end (a 48 dp
 * target). Sheets in the core journey (Share PDF, Export) start with it, so every sheet reads and closes the same way.
 * Dialogs keep Material's order through [ConfirmDialog] and its siblings: dismiss on the left, confirm on the right.
 */
@Composable
fun SheetHeader(title: String, onClose: (() -> Unit)?, modifier: Modifier = Modifier, subtitle: String? = null) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 4.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onClose != null) {
            IconButton(onClick = onClose, modifier = Modifier.requiredSize(48.dp)) {
                androidx.compose.material3.Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.common_close)
                )
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    // True when confirming deletes or discards something: the button is drawn in the error colour (F427).
    destructive: Boolean = false,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(message) } },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = if (destructive) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors(),
                modifier = Modifier.testTag(CONFIRM_DIALOG_BUTTON_TAG)
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
fun PasswordInputDialog(
    title: String,
    message: String,
    minimumLength: Int = 6,
    confirmLabel: String,
    onDismiss: () -> Unit,
    /** Shown in the error colour below [message], for something the user must know before going ahead. */
    warning: String? = null,
    /**
     * Asks for the password twice. Use it when the password is being created (a backup, a protected copy): a
     * typo there gives a file nobody can open, and nothing can be recovered. Not for entering an old one.
     */
    confirmTwice: Boolean = false,
    onConfirm: (String) -> Unit
) {
    var value by rememberSaveable { mutableStateOf("") }
    var again by rememberSaveable { mutableStateOf("") }
    var visible by rememberSaveable { mutableStateOf(false) }
    val mismatch = confirmTwice && again.isNotEmpty() && again != value
    val transformation = if (visible) VisualTransformation.None else PasswordVisualTransformation()
    val toggle: @Composable () -> Unit = {
        IconButton(onClick = { visible = !visible }) {
            androidx.compose.material3.Icon(
                if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = stringResource(if (visible) R.string.ui_password_hide else R.string.ui_password_show)
            )
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(message)
                if (warning != null) {
                    Spacer(Modifier.size(8.dp))
                    Text(warning, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(stringResource(R.string.ui_password_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = transformation,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = toggle,
                    supportingText = { Text(pluralStringResource(R.plurals.ui_password_minimum_chars, minimumLength, minimumLength)) }
                )
                if (confirmTwice) {
                    Spacer(Modifier.size(8.dp))
                    OutlinedTextField(
                        value = again,
                        onValueChange = { again = it },
                        label = { Text(stringResource(R.string.ui_password_confirm_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = mismatch,
                        visualTransformation = transformation,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        supportingText = if (mismatch) ({ Text(stringResource(R.string.ui_password_mismatch)) }) else null
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = value.length >= minimumLength && (!confirmTwice || again == value),
                onClick = { onConfirm(value) }
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

/**
 * Wraps a top app bar with a progress strip that always reserves its 4dp, so starting or finishing a
 * task never shifts the screen's content up or down.
 */
@Composable
fun TopBarWithProgress(busy: Boolean, onStop: (() -> Unit)? = null, status: String? = null, canStop: Boolean = true, topBar: @Composable () -> Unit) {
    Column {
        topBar()
        Box(Modifier.fillMaxWidth().height(4.dp)) {
            // The brand's scan line sweeping across while the task works.
            if (busy) ScanBeamProgressBar(Modifier.matchParentSize())
        }
        // A long task (re-reading 300 pages, say) can be stopped from the screen that shows it running.
        // The row slides open and closed (2026-11-18): it used to appear at once and push the whole list 48dp down,
        // then snap it back when the task ended. With animations off it still appears at once.
        // Only for a task still running after 0.7 s: rotating or filtering one page is quicker than that, so the row no
        // longer opens and closes on every small edit in the document screen.
        val motion = rememberMotionEnabled()
        var longTask by remember { mutableStateOf(false) }
        LaunchedEffect(busy) {
            longTask = false
            if (busy) {
                delay(700)
                longTask = true
            }
        }
        AnimatedVisibility(
            visible = busy && longTask && onStop != null,
            enter = if (motion) expandVertically(tween(MotionTokens.MEDIUM_MS)) +
                fadeIn(tween(MotionTokens.MEDIUM_MS)) else EnterTransition.None,
            exit = if (motion) shrinkVertically(tween(MotionTokens.MEDIUM_MS)) +
                fadeOut(tween(120)) else ExitTransition.None
        ) {
            // onStop can turn null while the banner is closing: keep the button but do nothing then.
            TaskBanner(status = status, onStop = { onStop?.invoke() }, showStop = canStop)
        }
        // A PDF tool the person sent to the background shows here too, in every screen that has this bar.
        BackgroundToolBannerSlot()
    }
}

/**
 * A PDF tool sent to the background with "Keep using the app" (U30): the words for the banner and what Stop does. Provided
 * by the shell around every screen except Tools, which draws the same banner from its own progress; null when none runs.
 * Read by [TopBarWithProgress] (Home, Files, a document) and [BackgroundToolBannerSlot] (Settings).
 */
data class BackgroundToolBanner(val status: String, val onStop: () -> Unit, val progress: Float? = null)

val LocalBackgroundToolBanner = androidx.compose.runtime.staticCompositionLocalOf<BackgroundToolBanner?> { null }

/** The banner of a tool kept running in the background, in a tab's top-bar slot: bounded like the task banner itself, nothing when none runs. */
@Composable
fun BackgroundToolBannerSlot() {
    LocalBackgroundToolBanner.current?.let { TaskBanner(status = it.status, onStop = it.onStop, progress = it.progress) }
}

/**
 * What is running, and the way to stop it, in one place: a small circling ring, the task's own words ([status];
 * "Working on your document…" when the screen has none to give) and a Stop button. It replaces a bare "Stop" at the
 * right edge under the bar (2026-11-19): on Home, whose title is the greeting, nothing said what was being stopped.
 * With [progress] the ring fills as the work gets done (F991) instead of only circling.
 */
@Composable
internal fun TaskBanner(status: String?, onStop: () -> Unit, modifier: Modifier = Modifier, showStop: Boolean = true, progress: Float? = null) {
    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TaskRing(size = 26.dp, progress = progress)
            Spacer(Modifier.width(12.dp))
            Text(
                text = status?.takeIf { it.isNotBlank() } ?: stringResource(R.string.operation_notification_working),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            // Saving a scan cannot be stopped: Stop is left out rather than shown doing nothing.
            if (showStop) {
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onStop,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Text(stringResource(R.string.common_stop))
                }
            }
        }
    }
}

/** App bar title with an optional one-line status underneath, used to show what a running task is doing. */
@Composable
fun TitleWithStatus(title: String, status: String?) {
    // A top bar is a fixed height: at a 200 % font size the title filled it and the status line under it was cut off
    // (200 % renders 2026-12-11). Both grow to 130 % at most, like the bottom bar's labels.
    Column {
        Text(title, style = LocalTextStyle.current.cappedFontScale(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
        if (!status.isNullOrBlank()) {
            Text(
                status,
                style = MaterialTheme.typography.labelSmall.cappedFontScale(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // The saving line ("Saving scan: page 2 of 3…") is read when it changes, without interrupting.
                modifier = Modifier.basicMarquee().semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

internal const val CONFIRM_DIALOG_BUTTON_TAG = "confirm-dialog-button"

/** The show/hide eye of a password field: one icon, one label, wherever a password is typed (F427). */
@Composable
fun PasswordEye(visible: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        androidx.compose.material3.Icon(
            if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            contentDescription = stringResource(R.string.tools_password_toggle_visibility)
        )
    }
}
