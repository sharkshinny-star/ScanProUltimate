package com.example.scanpro.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.BrandMark
import com.example.scanpro.core.designsystem.TileTone
import com.example.scanpro.core.ui.openPlayStoreListing
import com.example.scanpro.core.ui.sharePlayStoreListing
import com.example.scanpro.licences.LicencesContent

/** About ScanPro: who the app is, its version, tagline, rating and sharing. */
@Composable
internal fun AboutPage() = SettingsPageColumn {
    val context = LocalContext.current
    // F417: Open-source licences opens inside this page (Back returns to About); the list is read from the app's own assets.
    var showLicences by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showLicences) { showLicences = false }
    if (showLicences) {
        LicencesContent()
        return@SettingsPageColumn
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BrandMark(size = 64.dp)
        Text(
            stringResource(R.string.core_recommend_app_subject),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 6.dp).semantics { heading() }
        )
        Text(
            stringResource(R.string.settings_version, DISPLAY_VERSION),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            stringResource(R.string.settings_about_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }

    SettingsGroup {
        SettingsRow(
            title = stringResource(R.string.settings_rate_title),
            icon = Icons.Rounded.Star,
            tone = TileTone.Amber,
            summary = stringResource(R.string.settings_rate_subtitle),
            onClick = { openPlayStoreListing(context) }
        )
        SettingsRow(
            title = stringResource(R.string.settings_share_with_friends),
            icon = Icons.Rounded.Share,
            tone = TileTone.Coral,
            summary = stringResource(R.string.settings_share_subtitle),
            onClick = { sharePlayStoreListing(context) }
        )
        SettingsRow(
            title = stringResource(R.string.settings_licences_title),
            icon = Icons.Rounded.Description,
            tone = TileTone.Sky,
            summary = stringResource(R.string.settings_licences_summary),
            onClick = { showLicences = true }
        )
    }
}

