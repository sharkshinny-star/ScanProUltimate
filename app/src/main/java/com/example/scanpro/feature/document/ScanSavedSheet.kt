package com.example.scanpro.feature.document

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.zIndex
import com.example.scanpro.feature.tools.fitsWithin
import com.example.scanpro.data.FeedbackPrompts
import com.example.scanpro.feature.feedback.ScanFix
import com.example.scanpro.feature.feedback.ScanQuestionCard
import com.example.scanpro.core.designsystem.MotionTokens

import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.core.ui.rememberAppHaptics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.data.FirstRunHints
import com.example.scanpro.core.designsystem.Confetti
import com.example.scanpro.core.designsystem.PageThumbnail
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.designsystem.InsetDivider
import com.example.scanpro.core.designsystem.TileTone
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import com.example.scanpro.core.designsystem.THUMBNAIL_SMALL
import com.example.scanpro.core.util.formatBytes
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.intelligence.CalendarDate
import com.example.scanpro.intelligence.DocumentIntelligenceEngine
import com.example.scanpro.intelligence.DocumentKind
import com.example.scanpro.work.ReminderDates
import androidx.compose.runtime.Immutable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.core.designsystem.MainButtonShape
/**
 * What the scan turned out to be, worth one tap right away (Adobe Scan and Microsoft Lens offer the same): a business
 * card to add to contacts, or a receipt or invoice with its total. Every value is an exact OCR substring.
 */
@Immutable
sealed interface ScanHighlight {
    data class Contact(val name: String?, val detail: String?) : ScanHighlight
    data class Bill(val kind: DocumentKind, val total: String, val date: String?) : ScanHighlight
}

/**
 * Shown once, right after a scan is saved, like the "scan saved" moment of the leading scanners: what was saved (pages,
 * size, whether its text was read), its name, a smart action when the scan is a business card or a bill, one-tap
 * Share / Copy text / Add pages, the other ways to save it, and Scan another to keep going.
 * A changed name is kept however the sheet is closed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanSavedSheet(
    document: ScanDocument,
    busy: Boolean,
    onRename: (String) -> Unit,
    onSharePdf: (title: String) -> Unit,
    onShareJpg: (title: String) -> Unit,
    onSaveToDevice: (title: String) -> Unit,
    onSaveToDrive: (title: String) -> Unit,
    onPrint: (title: String) -> Unit,
    /** Writes the recognised text to a Word file and shares it (Adobe Scan and iLovePDF both offer Word in one tap); null hides the row. */
    onShareWord: ((title: String) -> Unit)? = null,
    onDismiss: () -> Unit,
    /** A business card or a bill found in the text; null for anything else (or before the text is read). */
    highlight: ScanHighlight? = null,
    /** Opens the new-contact form for a [ScanHighlight.Contact]. */
    onAddContact: () -> Unit = {},
    /** Copies a string (the bill's total, the page text); the sheet stays open. Null hides Copy text. */
    onCopy: ((String) -> Unit)? = null,
    /** Back to the camera to add pages to this document. */
    onAddPages: (() -> Unit)? = null,
    /** Straight to the camera for the next document. */
    onScanAnother: (() -> Unit)? = null,
    /**
     * Opens the folder picker for this document, as the scan review's Folder row does before saving; the sheet stays
     * open and its Folder row shows the new place. Null hides the row.
     */
    onChooseFolder: (() -> Unit)? = null,
    /** Opens the signing tool on this document (the sheet closes first); null hides Sign. */
    onSign: (() -> Unit)? = null,
    /**
     * The text is still being read (or waits to be) after the save: a quiet "Reading text…" shows where the Searchable chip
     * appears when it is done, and Share as PDF waits for the text (W2-I, see [ShareTextGate]).
     */
    readingText: Boolean = false,
    /** Today, for dates in the text (a parameter so a test can fix it). */
    today: CalendarDate = CalendarDate.today(),
    /** Sets and cancels the date reminders; null uses the app's own (WorkManager and the notification settings). */
    reminderActions: ReminderActions? = null,
    /** The scan was also written as one picture per page (the Save step's "Images" choice): the where-line says Images, not PDF. */
    savedAsImages: Boolean = false,
    /**
     * With [savedAsImages]: the name of the device folder the pictures went to. The where-line then names that folder
     * ("Images · in Scans") and is no button: the library folder is chosen on the Folder row below.
     */
    imagesFolder: String = "",
    /** Opens what mends this scan (crop, clean-up, the camera, the filters) from "How did your scan turn out?"; null never asks. */
    onFix: ((ScanFix) -> Unit)? = null
) {
    // Asked once ever; decided when the sheet first shows this document, so it stays while the sheet is open.
    val questionContext = LocalContext.current
    val askHowItWent = rememberSaveable(document.id) { onFix != null && FeedbackPrompts.scanQuestionDue(questionContext) }
    LaunchedEffect(askHowItWent) { if (askHowItWent) FeedbackPrompts.markScanQuestionShown(questionContext) }
    // What the user typed, or null while the name is untouched: an untouched field follows the document's title, so a name the
    // text gives a moment after saving shows here, and closing the sheet never writes the older name back over it.
    var typedName by rememberSaveable(document.id) { mutableStateOf<String?>(null) }
    val name = typedName ?: document.title
    // U4: one short success haptic when the sheet first appears for this document (not again on a rotation).
    val haptic = rememberAppHaptics()
    var celebrated by rememberSaveable(document.id) { mutableStateOf(false) }
    LaunchedEffect(document.id) {
        if (!celebrated) {
            celebrated = true
            haptic.confirm()
        }
    }
    // Once ever: the first scan is worth a small party.
    val firstScan = rememberSaveable(document.id) { FirstRunHints.isUnseen(questionContext, FirstRunHints.FIRST_SCAN_CONFETTI) }
    LaunchedEffect(firstScan) { if (firstScan) FirstRunHints.markSeen(questionContext, FirstRunHints.FIRST_SCAN_CONFETTI) }
    val focus = LocalFocusManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Joined once per page list, not at every keystroke in the name field: a long scan's text is large.
    val text = remember(document.pages) { document.ocrText }
    // W4-D: names to offer once the text is there. Shown only while the name is untouched (or is one of these, so another can be
    // picked instead); a name the user typed is never replaced. Worked out off the main thread: it reads up to 20k characters
    // with several regexes, which a long multi-page scan would feel as a dropped frame.
    val suggestions by produceState(emptyList<String>(), text, today, document.scanMode) {
        value = if (text.isBlank()) emptyList()
            else withContext(Dispatchers.Default) { DocumentIntelligenceEngine.nameSuggestions(text, today, mode = document.scanMode) }
    }
    var pickedSuggestion by rememberSaveable(document.id) { mutableStateOf<String?>(null) }
    // W8-D: a due, expiry or renewal date still ahead; null when there is none.
    val reminderDue by produceState<CalendarDate?>(null, text, today) {
        value = if (text.isBlank()) null else withContext(Dispatchers.Default) { ReminderDates.soonest(text, today)?.date }
    }
    val reminders = reminderActions ?: rememberReminderActions()

    /** The name to use from now on: the edited one if it is valid, else the current title. */
    fun commitName(): String {
        val clean = name.trim()
        if (typedName != null && clean.isNotEmpty() && clean != document.title) onRename(clean)
        return clean.ifEmpty { document.title }
    }
    // Every action that leaves the sheet renames first and gets the new name, so a shared or saved file carries it.
    fun then(action: (String) -> Unit): () -> Unit = {
        focus.clearFocus()
        val title = commitName()
        onDismiss()
        action(title)
    }
    // W2-I: Share as PDF tapped while the text is still being read waits for it, so the shared PDF is searchable. The sheet
    // stays open meanwhile ("Adding text…" and "Share now"); text ready, "Share now" or ten seconds each end the wait and
    // share, and closing the sheet cancels it. Nothing here blocks the main thread: it is two effects and a state flag.
    // Not rememberSaveable (S1): after process death or a relock a restored true opened the share sheet by itself, with no tap.
    var waitingToShare by remember(document.id) { mutableStateOf(false) }
    val shareThenClose by rememberUpdatedState(then(onSharePdf))
    val textUnfinished by rememberUpdatedState(readingText)
    LaunchedEffect(waitingToShare) {
        if (!waitingToShare) return@LaunchedEffect
        delay(SHARE_TEXT_WAIT_MS)
        waitingToShare = false
        shareThenClose()
    }
    LaunchedEffect(waitingToShare, readingText) {
        if (waitingToShare && shareReady(textUnfinished, 0L, false)) {
            waitingToShare = false
            shareThenClose()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { commitName(); onDismiss() },
        sheetState = sheetState
    ) {
        // Inside the sheet, so it falls in front of it.
        if (firstScan) Confetti()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                // The name field must stay above the keyboard.
                .imePadding()
        ) {
          // The options scroll; Scan another and Done are pinned below them so the way out is always on screen.
          val scroll = rememberScrollState()
          Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)) {
            // F904: the page of the saving screen settles into the header here. Tapping the name changes it.
            var renaming by rememberSaveable(document.id) { mutableStateOf(false) }
            val motion = rememberMotionEnabled()
            var settled by rememberSaveable(document.id) { mutableStateOf(!motion) }
            val settle = remember(document.id) { Animatable(if (settled) 1f else PREVIEW_ARRIVES_AT) }
            LaunchedEffect(document.id) {
                if (!settled) { settled = true; settle.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 180f)) }
            }
            // U11: a preview large enough to check the scan by (96x128 dp); the old 60x78 dp at a large font size, where the
            // text beside it needs the width. Fixed sizes either way, so the header's height stays bounded.
            val largeText = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(
                  Modifier.testTag(SCAN_SAVED_PREVIEW_TAG).zIndex(1f)
                      .graphicsLayer { scaleX = settle.value; scaleY = settle.value; transformOrigin = TransformOrigin(0f, 0f) }
              ) {
                PageThumbnail(
                    path = document.pages.minByOrNull { it.position }?.imagePath,
                    // Tap to see the pages (the document is open under this sheet): its filters and Enhance are there.
                    modifier = Modifier
                        .requiredSize(width = if (largeText) 60.dp else 96.dp, height = if (largeText) 78.dp else 128.dp)
                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.msg_open)) {
                            // Keep a name the user has just typed: rename before leaving, as Done and swipe-away do.
                            focus.clearFocus(); commitName(); onDismiss()
                        },
                    maxDimension = THUMBNAIL_SMALL,
                    shape = RoundedCornerShape(8.dp)
                )
                if (document.pageCount > 1) PageCountBadge(document.pageCount, Modifier.align(Alignment.BottomEnd).padding(4.dp))
              }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SuccessTick()
                        Spacer(Modifier.width(6.dp))
                        // TalkBack announces "Scan saved" when the sheet appears.
                        Text(
                            stringResource(R.string.doc_scan_saved), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                        )
                    }
                    if (!renaming) SavedName(name.ifBlank { document.title }, enabled = !busy) { renaming = true }
                    val pages = pluralStringResource(R.plurals.doc_page_count, document.pageCount, document.pageCount)
                    val sized = if (document.sizeBytes > 0) stringResource(R.string.doc_pages_and_size, pages, formatBytes(LocalContext.current, document.sizeBytes)) else pages
                    Text(
                        // The text was read: every word can be found later.
                        if (text.isNotBlank()) stringResource(R.string.doc_pages_and_size, sized, stringResource(R.string.saved_searchable)) else sized,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // U11: where it went, in the first view: the format and the folder. One tap opens the folder picker.
                    val picturesFolder = imagesFolder.takeIf { savedAsImages && it.isNotBlank() }
                    SavedWhereLine(
                        format = stringResource(if (savedAsImages) R.string.ux4_saved_format_images else R.string.scan_save_format_pdf),
                        folder = picturesFolder ?: document.folderName,
                        onClick = if (onChooseFolder != null && !busy && picturesFolder == null) ({ focus.clearFocus(); onChooseFolder() }) else null
                    )
                    if (text.isBlank() && readingText) {
                        // Quiet and bounded: a 14 dp spinner and one line, nothing that moves the buttons below.
                        Spacer(Modifier.height(2.dp))
                        Row(Modifier.testTag(SCAN_SAVED_READING_TAG), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.requiredSize(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.doc_reading_text), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (renaming) {
                Spacer(Modifier.height(12.dp))
                SheetNameField(
                    name = name,
                    busy = busy,
                    // Two lines are shown (U3), but a name is one line of text: a pasted line break becomes a space.
                    onNameChange = { typedName = it.replace('\n', ' ').replace('\r', ' ').takeWhole(120) },
                    onDone = { focus.clearFocus(); commitName(); renaming = false },
                    focusNow = true
                )
            }
            val offered = if (busy || (typedName != null && typedName != pickedSuggestion)) emptyList() else suggestions.filterNot { it.equals(name, ignoreCase = true) }
            if (offered.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                NameSuggestionChips(offered, onPick = { picked -> focus.clearFocus(); pickedSuggestion = picked; typedName = picked.takeWhole(120) })
            }
            // The one thing most people do next: share the PDF. The name and folder were chosen on the review before saving.
            Spacer(Modifier.height(14.dp))
            PrimaryShare(
                label = stringResource(if (waitingToShare) R.string.ux3_share_adding_text else R.string.doc_share_as_pdf),
                enabled = !busy && !waitingToShare,
                waiting = waitingToShare,
                onClick = {
                    when (shareMoveOnTap(textUnfinished)) {
                        ShareMove.WAIT -> { focus.clearFocus(); waitingToShare = true }
                        ShareMove.SHARE -> shareThenClose()
                    }
                }
            )
            if (waitingToShare) {
                // The way out of the wait: the PDF as it is now, without the text layer.
                TextButton(
                    onClick = { waitingToShare = false; shareThenClose() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(SCAN_SAVED_SHARE_NOW_TAG)
                ) { Text(stringResource(R.string.ux3_share_now), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            // F904: the four next steps in one row; everything else is under More, unfolded in place. Copy text comes once there
            // is text to copy (a page with no words never gets it) and keeps the sheet open, so it works while busy.
            var moreOpen by rememberSaveable(document.id) { mutableStateOf(false) }
            val copyLabel = stringResource(R.string.doc_saved_copy_text)
            val saveLabel = stringResource(R.string.saved_to_phone)
            val signLabel = stringResource(R.string.doc_sign)
            val moreLabel = stringResource(R.string.common_more)
            Spacer(Modifier.height(14.dp))
            QuickActions(
                listOfNotNull(
                    if (onCopy != null && text.isNotBlank()) QuickAction(Icons.Default.ContentCopy, copyLabel, SCAN_SAVED_COPY_TAG) { onCopy(text) } else null,
                    QuickAction(Icons.Default.Download, saveLabel, SCAN_SAVED_DEVICE_TAG, !busy, then(onSaveToDevice)),
                    // The document's own signing tool, on the page that is open under this sheet.
                    onSign?.let { sign -> QuickAction(Icons.Default.Draw, signLabel, SCAN_SAVED_SIGN_TAG, !busy, then { sign() }) },
                    QuickAction(if (moreOpen) Icons.Default.ExpandLess else Icons.Default.MoreHoriz, moreLabel, SCAN_SAVED_MORE_TAG) { moreOpen = !moreOpen }
                )
            )
            // What unfolded is below the fold on most phones: bring its start up.
            val moreStart = with(LocalDensity.current) { 220.dp.roundToPx() }
            LaunchedEffect(moreOpen) {
                if (moreOpen) { delay(MotionTokens.SMALL_MS.toLong()); if (motion) scroll.animateScrollBy(moreStart.toFloat()) else scroll.scrollBy(moreStart.toFloat()) }
            }
            AnimatedVisibility(
                visible = moreOpen,
                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(tween(MotionTokens.SMALL_MS)),
                exit = shrinkVertically(tween(MotionTokens.SMALL_MS)) + fadeOut(tween(120))
            ) {
              Column {
                // Where it is kept: one tap opens the folder picker (the name and folder were also chosen on the review).
                if (onChooseFolder != null) {
                    FolderRow(document.folderName, enabled = !busy) { focus.clearFocus(); onChooseFolder() }
                }
                when (highlight) {
                    is ScanHighlight.Contact -> HighlightCard(
                        icon = Icons.Default.Badge,
                        tone = TileTone.Teal,
                        title = stringResource(DocumentKind.BUSINESS_CARD.labelRes),
                        detail = listOfNotNull(highlight.name, highlight.detail).joinToString(" · ").ifEmpty { null },
                        action = stringResource(R.string.doc_add_to_contacts),
                        enabled = !busy,
                        onAction = onAddContact
                    )
                    is ScanHighlight.Bill -> HighlightCard(
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        tone = TileTone.Amber,
                        title = stringResource(highlight.kind.labelRes),
                        detail = listOfNotNull(stringResource(R.string.doc_saved_total, highlight.total), highlight.date).joinToString(" · "),
                        action = stringResource(R.string.doc_saved_copy_total),
                        enabled = onCopy != null,
                        onAction = { onCopy?.invoke(highlight.total) }
                    )
                    null -> Unit
                }
                Spacer(Modifier.height(8.dp))
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        SheetAction(Icons.Default.Image, TileTone.Sky, stringResource(R.string.doc_share_as_jpg), stringResource(R.string.doc_share_as_jpg_hint), !busy, then(onShareJpg))
                        if (onShareWord != null && text.isNotBlank()) {
                            InsetDivider()
                            // Editable text is the recognised words, so the row is there only once they are.
                            SheetAction(
                                Icons.Default.Description, TileTone.Indigo, stringResource(R.string.doc_share_as_word),
                                stringResource(R.string.doc_share_as_word_hint),
                                !busy, then(onShareWord)
                            )
                        }
                        InsetDivider()
                        SheetAction(Icons.Default.AddToDrive, TileTone.Amber, stringResource(R.string.doc_save_to_google_drive), stringResource(R.string.doc_save_to_google_drive_hint), !busy, then(onSaveToDrive))
                        InsetDivider()
                        SheetAction(Icons.Default.Print, TileTone.Slate, stringResource(R.string.doc_print), null, !busy, then(onPrint))
                        if (onAddPages != null) {
                            InsetDivider()
                            SheetAction(Icons.Default.AddAPhoto, TileTone.Sky, stringResource(R.string.doc_saved_add_pages), null, !busy, then { onAddPages() })
                        }
                    }
                }
              }
            }
            val dueDate = reminderDue
            if (dueDate != null && !busy) {
                Spacer(Modifier.height(12.dp))
                ReminderChips(document.id, dueDate, reminders)
            }
            if (askHowItWent && onFix != null) {
                Spacer(Modifier.height(16.dp))
                ScanQuestionCard(onFix = { fix -> focus.clearFocus(); commitName(); onDismiss(); onFix(fix) })
            }
          }
            Spacer(Modifier.height(10.dp))
            // Pinned under the scrolling options: Scan another (U11: the commonest next step after a receipt is the next
            // receipt) and Done. Two styles only in the sheet (U12): the filled Share as PDF is the one main action, Done
            // and Copy text are tonal, and Scan another is a text button so it does not compete with either.
            val done: @Composable (Modifier) -> Unit = { modifier ->
                FilledTonalButton(onClick = then { }, enabled = !busy, modifier = modifier.heightIn(min = 48.dp).testTag(SCAN_SAVED_DONE_TAG)) {
                    Text(stringResource(R.string.common_done), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val another: @Composable (Modifier) -> Unit = { modifier ->
                if (onScanAnother != null) {
                    TextButton(onClick = then { onScanAnother() }, enabled = !busy, modifier = modifier.heightIn(min = 48.dp).testTag(SCAN_SAVED_ANOTHER_TAG)) {
                        Text(stringResource(R.string.scan_code_scan_another), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
            when {
                onScanAnother == null -> done(Modifier.fillMaxWidth())
                // Side by side there is no room for two labels at a large font size: stacked, Done lowest.
                LocalDensity.current.fontScale >= LARGE_TEXT_SCALE -> { another(Modifier.fillMaxWidth()); Spacer(Modifier.height(4.dp)); done(Modifier.fillMaxWidth()) }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    another(Modifier.weight(1f))
                    done(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

internal const val SCAN_SAVED_NAME_TAG = "scanSavedName"
internal const val SCAN_SAVED_NAME_CLEAR_TAG = "scanSavedNameClear"
internal const val SCAN_SAVED_RENAME_TAG = "scanSavedRename"
internal const val SCAN_SAVED_COPY_TAG = "scanSavedCopy"
internal const val SCAN_SAVED_DEVICE_TAG = "scanSavedDevice"
internal const val SCAN_SAVED_SIGN_TAG = "scanSavedSign"
internal const val SCAN_SAVED_DONE_TAG = "scanSavedDone"
internal const val SCAN_SAVED_ANOTHER_TAG = "scanSavedAnother"
internal const val SCAN_SAVED_WHERE_TAG = "scanSavedWhere"
internal const val SCAN_SAVED_PREVIEW_TAG = "scanSavedPreview"
internal const val SCAN_SAVED_FOLDER_TAG = "scanSavedFolder"
internal const val SCAN_SAVED_MORE_TAG = "scanSavedMore"
internal const val SCAN_SAVED_READING_TAG = "scanSavedReading"
internal const val SCAN_SAVED_SHARE_TAG = "scanSavedShare"
internal const val SCAN_SAVED_SHARE_NOW_TAG = "scanSavedShareNow"

/**
 * The sheet's Name field (U4). The first time it is focused the old name is selected, so typing replaces it (a long
 * generated name used to have to be deleted by hand), and a clear button (48 dp, inside the field) empties it in one
 * tap. The caret/selection is held here so the select-all survives the tap that placed the cursor.
 */
@Composable
internal fun SheetNameField(name: String, busy: Boolean, onNameChange: (String) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier, focusNow: Boolean = false) {
    var field by remember { mutableStateOf(TextFieldValue(name)) }
    // The field follows [name] (the title the text gave a moment after saving, a cut-short entry); the held value keeps
    // the selection and the keyboard's composing region while they agree.
    val shown = if (field.text == name) field else TextFieldValue(name)
    var selectedOnce by remember { mutableStateOf(false) }
    var selectAllNext by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    if (focusNow) LaunchedEffect(Unit) { requester.requestFocus() }
    OutlinedTextField(
        value = shown,
        onValueChange = { value ->
            if (selectAllNext && value.text == shown.text) {
                // The tap that focused the field is placing the caret: keep the whole name selected instead.
                selectAllNext = false
                field = TextFieldValue(shown.text, TextRange(0, shown.text.length))
            } else {
                selectAllNext = false
                field = value
                onNameChange(value.text)
            }
        },
        label = { Text(stringResource(R.string.doc_name)) },
        // U3: two lines, so a long name ("Receipt Blue Bottle Coffee 2026-12-19") is shown whole and not cut at the field's edge.
        singleLine = false,
        maxLines = 2,
        enabled = !busy,
        trailingIcon = if (name.isEmpty() || busy) null else ({
            IconButton(
                onClick = {
                    field = TextFieldValue("")
                    onNameChange("")
                    requester.requestFocus()
                },
                modifier = Modifier.requiredSize(48.dp).testTag(SCAN_SAVED_NAME_CLEAR_TAG)
            ) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.ux3_sheet_clear_name), modifier = Modifier.size(20.dp))
            }
        }),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(requester)
            .onFocusChanged { state ->
                if (state.isFocused && !selectedOnce) {
                    selectedOnce = true
                    // A tap that focused the field still has its caret to place; focus given by the header's name has none.
                    selectAllNext = !focusNow
                    field = TextFieldValue(shown.text, TextRange(0, shown.text.length))
                }
            }
            .testTag(SCAN_SAVED_NAME_TAG)
    )
}

/** The scan's name in the header, up to three lines; a tap opens the name field below it. At least 48 dp tall. */
@Composable
private fun SavedName(name: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.saved_rename), onClick = onClick)
            .testTag(SCAN_SAVED_RENAME_TAG),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.requiredSize(18.dp))
    }
}

/** One of the sheet's quick next steps. */
private class QuickAction(val icon: ImageVector, val label: String, val tag: String, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * The quick next steps as tiles, an icon over its word: all in one row, two to a row when a word would not fit under its
 * icon, and full-width rows at a large font size.
 */
@Composable
private fun QuickActions(actions: List<QuickAction>) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val labels = actions.map { it.label }
        val columns = remember(labels, maxWidth, density, style) {
            if (density.fontScale >= LARGE_TEXT_SCALE) 1
            else listOf(actions.size, 2).firstOrNull { n ->
                val cell = with(density) { ((maxWidth - 6.dp * (n - 1)) / n - 4.dp).roundToPx() }
                labels.all { measurer.fitsWithin(it, style, cell, maxLines = 2) }
            } ?: 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (columns == 1) actions.forEach { WideAction(it.icon, it.label, it.enabled, it.tag, it.onClick) }
            else actions.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { action -> QuickTile(action, style, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(action: QuickAction, style: TextStyle, modifier: Modifier) {
    Column(
        modifier
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = action.enabled, role = Role.Button, onClick = action.onClick)
            .graphicsLayer { alpha = if (action.enabled) 1f else 0.45f }
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .testTag(action.tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.requiredSize(52.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.requiredSize(24.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(action.label, style = style, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The folder the saved scan is in ("No folder" for none), as a full-width row at least 48 dp tall that opens the folder
 * picker. The folder name wraps to two lines at most, so a long name or a large font size never pushes past the sheet.
 */
@Composable
private fun FolderRow(folder: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.doc_move_to_folder), onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .testTag(SCAN_SAVED_FOLDER_TAG),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.scan_review_folder_label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                folder.ifBlank { stringResource(R.string.lib_no_folder) },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

/** The smart action: what the scan is, the fact that matters, and one button. */
@Composable
private fun HighlightCard(icon: ImageVector, tone: TileTone, title: String, detail: String?, action: String, enabled: Boolean, onAction: () -> Unit) {
    Spacer(Modifier.height(12.dp))
    Surface(shape = RoundedCornerShape(18.dp), color = tone.container(), modifier = Modifier.fillMaxWidth()) {
        // At large font sizes the button would squeeze the detail text to a sliver, so it drops below it.
        val stacked = LocalDensity.current.fontScale > 1.3f
        val texts: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = tone.content())
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = if (stacked) 4 else 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (stacked) {
            Column(Modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(icon, contentDescription = null, tint = tone.content(), modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    texts(Modifier.weight(1f))
                }
                FilledTonalButton(onClick = onAction, enabled = enabled, modifier = Modifier.align(Alignment.End)) { Text(action, maxLines = 2) }
            }
        } else {
            Row(Modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = tone.content(), modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                texts(Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = onAction, enabled = enabled) { Text(action, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun SuccessTick() {
    val motion = rememberMotionEnabled()
    val scale = remember { Animatable(tickStartScale(motion)) }
    LaunchedEffect(Unit) {
        if (motion) scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 420f))
    }
    Icon(
        Icons.Default.CheckCircle,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.secondary,
        modifier = Modifier
            .size(20.dp)
            .testTag(SCAN_SAVED_TICK_TAG)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
    )
}

internal const val SCAN_SAVED_TICK_TAG = "scanSavedTick"

/** Where the tick's pop-in starts: full size, so no animation at all, when animations are off. */
internal fun tickStartScale(motion: Boolean): Float = if (motion) 0.3f else 1f

internal const val LARGE_TEXT_SCALE = 1.3f

/** The size the header's page starts at as the sheet rises, before it settles to its own. */
private const val PREVIEW_ARRIVES_AT = 1.35f

/**
 * Where the scan went (U11): "PDF · in Work", or "PDF · not in a folder". With [onClick] it is a button at least 48 dp
 * tall that opens the folder picker; two lines of text at most, so a long folder name cannot grow the header.
 */
@Composable
private fun SavedWhereLine(format: String, folder: String, onClick: (() -> Unit)?) {
    val text = if (folder.isBlank()) stringResource(R.string.ux4_saved_where_none, format) else stringResource(R.string.ux4_saved_where, format, folder)
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.doc_move_to_folder), onClick = onClick) else Modifier)
            .testTag(SCAN_SAVED_WHERE_TAG),
        verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
          Modifier.heightIn(min = 34.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(17.dp)).padding(horizontal = 12.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.requiredSize(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium,
            color = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
        )
        if (onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Default.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.requiredSize(16.dp))
        }
      }
    }
}

/** The number of pages, on the corner of the preview. A fixed 20 dp pill whatever the font size; the line beside it says the same in words. */
@Composable
private fun PageCountBadge(count: Int, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(density.density, 1f)) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = modifier.requiredHeight(20.dp).requiredWidthIn(min = 20.dp, max = 40.dp).clearAndSetSemantics { }
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 5.dp)) {
                Text(count.toString(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

/** A secondary action as a full-width row, for large font sizes. */
@Composable
private fun WideAction(icon: ImageVector, label: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            // Tonal, the colours of the Done button (U12): the sheet has the gradient main action and this one other style.
            .background(MaterialTheme.colorScheme.secondaryContainer, shape)
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** Share as PDF: the full-width first action of the sheet, icon and label in one line (two at a large font size). */
@Composable
private fun PrimaryShare(label: String, enabled: Boolean, onClick: () -> Unit, waiting: Boolean = false) {
    val shape = MainButtonShape
    val ink = MaterialTheme.colorScheme.onPrimary
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(MaterialTheme.colorScheme.primary, shape)
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            // Waiting is a status, not a disabled button: it keeps its colour and is read out when it appears.
            .graphicsLayer { alpha = if (enabled || waiting) 1f else 0.45f }
            .then(if (waiting) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(SCAN_SAVED_SHARE_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (waiting) CircularProgressIndicator(modifier = Modifier.requiredSize(22.dp), strokeWidth = 2.5.dp, color = ink)
        else Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ink, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SheetAction(icon: ImageVector, tone: TileTone, title: String, subtitle: String?, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(icon, tone, size = 40.dp, corner = 12.dp, iconSize = 20.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
