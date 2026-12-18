package com.example.scanpro.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.MutableFloatState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.FitText
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.annotation.StringRes
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp

/** Windows at least this wide (tablets, unfolded foldables, split-screen on a large display) get a side rail. */
const val WIDE_WINDOW_DP = 600

/** Windows shorter than this (a phone on its side) get the compact side rail. */
private const val SHORT_WINDOW_DP = 480

@Composable
fun isWideWindow(): Boolean {
    // The app's own window, not the whole screen: split-screen and freeform windows count by their real width.
    val widthPx = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { widthPx.toDp() } >= WIDE_WINDOW_DP.dp
}

private class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(ScanProDestinations.HOME, R.string.nav_tab_home, Icons.Outlined.Home, Icons.Rounded.Home),
    Tab(ScanProDestinations.FILES, R.string.nav_tab_files, Icons.Outlined.Folder, Icons.Rounded.Folder),
    Tab(ScanProDestinations.TOOLS, R.string.nav_tab_tools, Icons.Outlined.Handyman, Icons.Rounded.Handyman),
    Tab(ScanProDestinations.SETTINGS, R.string.common_settings, Icons.Outlined.Settings, Icons.Rounded.Settings),
)

/** The tab last seen settled on screen; main thread only. A bar composed for another tab animates from it. */
private var lastSettledTab: String? = null

/** Height of the bar itself, above the navigation-bar inset. */
private val BarHeight = 68.dp
private val ScanButtonSize = 60.dp

/** R61: how far the Scan button stands above the bar. It is not part of the bar's height, so a snackbar above the bar clears it by this much. */
val ScanButtonRaise = 14.dp

/**
 * Bottom navigation shared by the top-level tabs, with the scan button raised in the middle so a new
 * scan is one tap away from every tab. The bar's colour runs under the gesture area; the items sit above
 * it. On wide windows the side rail takes its place.
 */
@Composable
fun ScanProBottomBar(selectedRoute: String, onTab: (String) -> Unit, onScan: () -> Unit = {}) {
    if (isWideWindow()) return
    // Every tab draws its own copy of this bar, so a tab switch used to cut the highlight from one item to the other
    // (the copies only cross-faded). A new copy now starts on the tab that was showing and moves its highlight to its
    // own tab, which reads as one bar whose pill travels.
    val motion = rememberMotionEnabled()
    val cameFrom = remember { lastSettledTab?.takeIf { motion && it != selectedRoute } }
    var highlighted by remember { mutableStateOf(cameFrom ?: selectedRoute) }
    LaunchedEffect(selectedRoute) { highlighted = selectedRoute }
    // Recorded only once this tab is really the one on screen (a cancelled back gesture never resumes it).
    LifecycleResumeEffect(selectedRoute) {
        lastSettledTab = selectedRoute
        onPauseOrDispose { }
    }
    // One fitted size for all five labels (R6 polish): the longest one sets it, so Tamil's labels no longer end up at
    // different sizes. Worked out again when the text size or the language changes.
    val labelScale = remember(LocalDensity.current.fontScale, LocalConfiguration.current.locales.toLanguageTags()) { mutableFloatStateOf(1f) }
    // Focus order (R277): the bar is read after the screen's content; inside it the Scan button, drawn in the middle and
    // raised above the tabs, comes first, then the tabs.
    Box(Modifier.fillMaxWidth().semantics { isTraversalGroup = true; traversalIndex = 1f }) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(BarHeight)
                        .padding(horizontal = 6.dp)
                        // TalkBack reads the tabs as one group ("tab 2 of 4").
                        .selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.take(2).forEach { tab -> BarItem(tab, selectedRoute == tab.route, highlighted == tab.route, labelScale, Modifier.weight(1f)) { onTab(tab.route) } }
                    Spacer(Modifier.width(ScanGapWidth))
                    tabs.drop(2).forEach { tab -> BarItem(tab, selectedRoute == tab.route, highlighted == tab.route, labelScale, Modifier.weight(1f)) { onTab(tab.route) } }
                }
                Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
            }
        }
        // U12: a one-word caption under the raised button, level with the other tabs' labels. It sits in the 72 dp gap between the tabs, never wider, and
        // grows at most 1.3 times like them. The button above is described "Scan" already, so the caption is hidden from
        // TalkBack (read once) but tapping it scans too.
        ScanCaption(
            labelScale = labelScale,
            onClick = onScan,
            modifier = Modifier.align(Alignment.TopCenter).offset(y = ScanCaptionTop)
        )
        ScanButton(
            onClick = onScan,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = -ScanButtonRaise)
                .semantics { isTraversalGroup = true; traversalIndex = -1f }
        )
    }
}

/**
 * Where the caption starts, from the top of the bar's box. The tabs' labels start at 43 dp (1 dp divider + 6 dp padding +
 * 32 dp pill + 4 dp gap); the caption is 2 dp lower so its letters, not its line box, sit level with theirs and clear
 * the round button, whose lowest point is at 46 dp.
 */
private val ScanCaptionTop = 45.dp

/** The width the bar leaves between its two halves for the Scan button; the caption shares it. */
private val ScanGapWidth = ScanButtonSize + 12.dp

@Composable
private fun ScanCaption(labelScale: MutableFloatState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FitText(
        stringResource(R.string.lib_scan),
        style = MaterialTheme.typography.labelMedium.cappedFontScale(),
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        sharedScale = labelScale,
        modifier = modifier
            .width(ScanGapWidth)
            .padding(horizontal = 4.dp)
            // A tap on the word scans too, but it is not a second control: TalkBack and the 48 dp tap-target checks
            // see only the Scan button above it (the caption adds no click semantics).
            .pointerInput(onClick) { detectTapGestures { onClick() } }
            .clearAndSetSemantics { testTag = "scan_caption" }
    )
}

@Composable
private fun BarItem(tab: Tab, isSelected: Boolean, highlighted: Boolean, labelScale: MutableFloatState, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val motion = rememberMotionEnabled()
    // What is drawn follows the travelling highlight; what a screen reader hears is the real selection.
    val selected = highlighted
    val tint by animateColorAsState(if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant, label = "tint")
    val pill by animateColorAsState(if (selected) scheme.secondaryContainer else Color.Transparent, label = "pill")
    val pillWidth by animateDpAsState(if (selected) 56.dp else 32.dp, spring(stiffness = 600f), label = "pillWidth")
    // Subtle bounce on tab selection icon: graphicsLayer ensures draw-phase only execution (zero recompositions).
    val iconScale by animateFloatAsState(
        targetValue = if (selected && motion) 1.10f else 1.0f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 500f),
        label = "tabIconScale"
    )
    val interaction = remember { MutableInteractionSource() }
    val label = stringResource(tab.label)
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .selectable(
                selected = isSelected,
                role = Role.Tab,
                interactionSource = interaction,
                indication = ripple(bounded = true, radius = 36.dp),
                onClick = onClick
            )
            // The label below is merged into this item, so no separate description: it would be read twice.
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .width(pillWidth)
                .height(32.dp)
                .background(pill, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (selected) tab.selectedIcon else tab.icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )
        }
        Spacer(Modifier.height(4.dp))
        // The bar has a fixed height and a quarter of the width: at a 150 % font size "Settings" lost its last letter
        // and the labels were cut at the bottom, so the label grows at most 1.3 times and ends in … if still too long.
        // FitText shrinks a label that is still too long in a long language (Tamil) instead of cutting it.
        FitText(
            label,
            style = MaterialTheme.typography.labelMedium.cappedFontScale(),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = tint,
            sharedScale = labelScale,
            // A gap at each side, so two long neighbouring labels (Tamil "Tools" and "Settings") don't run together.
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

/** The raised scan button in the middle of the bottom bar, on the brand gradient. */
@Composable
fun ScanButton(onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = ScanButtonSize) {
    val brand = ScanProTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val motion = rememberMotionEnabled()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && motion) 0.92f else 1.0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "scanButtonScale"
    )
    val scanLabel = stringResource(R.string.lib_scan)
    val haptic = LocalHapticFeedback.current
    Box(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(10.dp, CircleShape, ambientColor = brand.gradientStart.copy(alpha = 0.5f), spotColor = brand.gradientEnd.copy(alpha = 0.6f))
            .background(Brush.linearGradient(listOf(brand.gradientStart, brand.gradientEnd)), CircleShape)
            .clip(CircleShape)
            // clickable, not selectable(selected = false): TalkBack read the button as "not selected".
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, color = Color.White),
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .semantics { contentDescription = scanLabel },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = brand.onGradient, modifier = Modifier.size(28.dp))
    }
}

/** Side navigation for wide windows; shows the same tabs as the bottom bar, with the scan button on top. */
@Composable
fun ScanProNavigationRail(selectedRoute: String, onTab: (String) -> Unit, onScan: () -> Unit = {}) {
    // A phone on its side is wide enough for the rail but only about 360 dp tall: the Scan label and the gaps are
    // dropped there, and the tabs scroll, so the last tab (Settings) is never cut off at the bottom.
    val short = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < SHORT_WINDOW_DP.dp
    // At a large font size on such a phone, four labelled tabs do not fit the height (the last label was cut off
    // at the bottom, R44): only the selected tab then shows its label, and the others keep it as their description.
    val compactLabels = short && (LocalDensity.current.fontScale > 1.3f)
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        header = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = if (short) 4.dp else 8.dp, bottom = if (short) 4.dp else 12.dp)
            ) {
                ScanButton(onClick = onScan, size = 56.dp)
                if (!short) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.lib_scan),
                        style = MaterialTheme.typography.labelMedium.cappedFontScale(),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    ) {
        if (!short) Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(if (short) 0.dp else 4.dp)
        ) {
            tabs.forEach { tab ->
                val selected = selectedRoute == tab.route
                NavigationRailItem(
                    selected = selected,
                    onClick = { onTab(tab.route) },
                    // In compact mode the label is omitted for all tabs so items maintain uniform height without jumping on selection; the icon supplies the description.
                    icon = {
                        Icon(
                            if (selected) tab.selectedIcon else tab.icon,
                            contentDescription = if (compactLabels) stringResource(tab.label) else null
                        )
                    },
                    alwaysShowLabel = !compactLabels,
                    label = if (compactLabels) null else {
                        {
                            FitText(
                                stringResource(tab.label),
                                style = MaterialTheme.typography.labelMedium.cappedFontScale()
                            )
                        }
                    }
                )
            }
        }
    }
}
