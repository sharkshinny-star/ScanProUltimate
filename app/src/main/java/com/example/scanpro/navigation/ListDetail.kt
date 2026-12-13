package com.example.scanpro.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.currentBackStackEntryAsState
import com.example.scanpro.R
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController

/** Windows at least this wide show Files and the open document side by side (UI audit row 16; Material "expanded"). */
const val LIST_DETAIL_DP = 840

internal const val LIST_PANE_TAG = "list_pane"
internal const val DETAIL_PANE_TAG = "detail_pane"
/** The detail pane's start: no document open. */
internal const val PANE_EMPTY = "pane_empty"

/** True for a window at least [LIST_DETAIL_DP] wide: a tablet on its side or a large unfolded phone, never a phone. */
@Composable
fun isListDetailWindow(): Boolean {
    // The app's own window, as for the side rail: split-screen and freeform windows count by their real width.
    val widthPx = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { widthPx.toDp() } >= LIST_DETAIL_DP.dp
}

/**
 * With [twoPane] the list sits on the start side, 40 % of the width kept between 360 and 480 dp (a phone-sized list,
 * which its own tests cover), and [detail] fills the rest. Without it the list fills the screen and [detail] is not
 * composed, as on a phone. The list is composed from the same place either way, so turning a tablet, or a window
 * crossing [LIST_DETAIL_DP], keeps what the list holds (a selection, an open dialog, the tab, the scroll position)
 * instead of building it again.
 */
@Composable
internal fun ListDetailLayout(
    twoPane: Boolean,
    list: @Composable () -> Unit,
    detail: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    // The window's width, as isListDetailWindow reads it; no subcomposition, so a phone's layout work is a Row and a Box.
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    Row(modifier.fillMaxSize()) {
        val listModifier = if (twoPane) Modifier.requiredWidth((windowWidth * 0.4f).coerceIn(360.dp, 480.dp)) else Modifier.weight(1f)
        Box(listModifier.fillMaxHeight().testTag(LIST_PANE_TAG)) { list() }
        if (twoPane) {
            VerticalDivider()
            Box(Modifier.weight(1f).fillMaxHeight().testTag(DETAIL_PANE_TAG)) { detail() }
        }
    }
}

/** The detail pane with no document open yet. */
@Composable
internal fun DocumentPaneEmpty() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
        Text(
            stringResource(R.string.files_pane_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp)
        )
    }
}

/**
 * The document shown beside Files (UI audit row 16) and what happens to it when the window changes. [nav] is the pane's
 * own NavController (null while [active] is false: another screen is shown). The document is kept here, saved with the
 * screen, and not read back from [nav]: that one only holds its entries while its NavHost is composed, so a window
 * narrowed while another screen (the camera) was on top would have lost the document. The generation starts the pane
 * afresh after the document has moved to full screen, so it does not come back, closed, when the window widens.
 */
internal class DocumentPane(val nav: NavHostController?, private val showing: (String?) -> Unit) {
    /** Opens [id] in the pane, replacing the one shown. */
    fun open(id: String) {
        showing(id)
        nav?.navigate(ScanProDestinations.document(id)) {
            popUpTo(PANE_EMPTY)
            launchSingleTop = true
        }
    }
}

@Composable
internal fun rememberDocumentPane(active: Boolean, twoPane: Boolean, onCarryToFullScreen: (String) -> Unit): DocumentPane {
    var documentId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var generation by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    val nav = if (active) {
        key(generation) { rememberNavController() }
    } else null
    val entry = nav?.currentBackStackEntryAsState()?.value
    // While the pane is on screen it reports what it shows: a document, or (closed in the pane) nothing.
    LaunchedEffect(twoPane, entry) {
        if (twoPane && entry != null) {
            documentId = entry.takeIf { it.destination.route == ScanProDestinations.DOCUMENT }
                ?.arguments?.getString(ScanProDestinations.DOCUMENT_ID_ARG)
        }
    }
    // Narrowed with a document open (split-screen, a tablet turned upright): it carries on full screen.
    LaunchedEffect(twoPane) {
        val open = documentId
        if (!twoPane && open != null) {
            documentId = null
            generation++
            onCarryToFullScreen(open)
        }
    }
    return DocumentPane(nav) { documentId = it }
}
