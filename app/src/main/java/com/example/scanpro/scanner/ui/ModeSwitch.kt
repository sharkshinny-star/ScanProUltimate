package com.example.scanpro.scanner.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.ui.DecisionAction
import com.example.scanpro.core.ui.DecisionSheet
import com.example.scanpro.core.ui.DecisionStyle
import com.example.scanpro.model.ScanMode

/** What a tap on a mode of the camera does. */
internal enum class ModeSwitch { GO, ASK, STAY, LOCKED }

/** The QR tab in the saved "wanted mode": it is no [ScanMode] of its own. */
internal const val WANTED_QR = "QR"

/**
 * Whether the camera may go from mode [from] to [to] (null: the QR tab) with [pages] taken (F1004). Document, Book and Extract
 * text take pages the same way, so they go on in the same scan. An ID card (two sides on one page) and a QR code are scans
 * of their own: what is there is saved or deleted first. Nothing changes while a page is being [retaking] or a shot is under way.
 */
internal fun modeSwitch(from: ScanMode?, to: ScanMode?, pages: Int, retaking: Boolean, capturing: Boolean): ModeSwitch = when {
    from == to -> ModeSwitch.STAY
    retaking -> ModeSwitch.LOCKED
    capturing -> ModeSwitch.STAY
    pages == 0 -> ModeSwitch.GO
    from != null && to != null && from != ScanMode.ID_CARD && to != ScanMode.ID_CARD -> ModeSwitch.GO
    else -> ModeSwitch.ASK
}

/** Asks what to do with the [pages] taken before [modeName] starts a scan of its own. Closing it changes nothing. */
@Composable
internal fun ModeSwitchSheet(modeName: String, pages: Int, onSave: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) = DecisionSheet(
    title = stringResource(R.string.scan_switch_title, modeName),
    body = pluralStringResource(R.plurals.scan_switch_body, pages, pages),
    actions = listOf(
        DecisionAction(pluralStringResource(R.plurals.scan_quit_save_pages, pages, pages), DecisionStyle.PRIMARY, "switch_save", onSave),
        DecisionAction(pluralStringResource(R.plurals.scan_switch_delete, pages, pages), DecisionStyle.DESTRUCTIVE, "switch_delete", onDelete)
    ),
    onDismiss = onDismiss
)
