package com.example.scanpro.scanner.ui

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import com.example.scanpro.core.ui.DecisionAction
import com.example.scanpro.core.ui.DecisionSheet
import com.example.scanpro.core.ui.DecisionStyle
import com.example.scanpro.scanner.LinkReport
import com.example.scanpro.scanner.LinkSafety
import com.example.scanpro.scanner.LinkWarning
import com.example.scanpro.scanner.ScannedCode
import com.example.scanpro.scanner.WifiCode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.CurrencyRupee
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.provider.CalendarContract
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import android.app.SearchManager
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.designsystem.TileTone
import com.example.scanpro.core.ui.ContactDraft
import com.example.scanpro.core.ui.openNewContactForm
import com.google.mlkit.vision.barcode.common.Barcode
import android.content.ClipDescription
import android.net.wifi.WifiNetworkSuggestion
import androidx.compose.ui.Alignment
import java.util.Calendar
import java.util.TimeZone

/** What a scanned code holds, with the actions that make sense for it. Nothing is opened without a tap. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarcodeResultSheet(code: ScannedCode, onScanAgain: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val raw = code.raw
    // The link waiting for the "Open this link?" preview; nothing is opened until the person confirms it there.
    var pendingLink by remember { mutableStateOf<LinkReport?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            Text(titleFor(code), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                SelectionContainer {
                    Text(
                        displayText(code),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(12.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            // UPI payment codes (upi://pay?...): hand them to the phone's UPI apps, which show the payee and amount
            // and ask for the PIN themselves. Only this scheme is opened from a non-web code.
            if (raw.startsWith("upi://", ignoreCase = true)) {
                Action(Icons.Default.CurrencyRupee, stringResource(R.string.scan_code_pay_upi), upiPayee(raw)) {
                    start(context, Intent.createChooser(Intent(Intent.ACTION_VIEW, raw.toUri()), resources.getString(R.string.scan_code_pay_upi)))
                }
            }
            when (code.valueType) {
                Barcode.TYPE_URL -> {
                    val url = code.url ?: raw
                    val uri = url.toUri()
                    // Only web links are opened; other schemes in a code could launch unexpected apps. The full address
                    // and any warning signs are shown first, so a look-alike or shortened link is caught before it opens.
                    val report = LinkSafety.check(url)
                    if (report != null && (uri.scheme.equals("http", true) || uri.scheme.equals("https", true))) {
                        Action(Icons.AutoMirrored.Filled.OpenInNew, stringResource(if (com.example.scanpro.feature.qr.WhatsAppLink.isChat(url)) R.string.scan_code_open_chat else R.string.scan_code_open_link), report.host) { pendingLink = report }
                    }
                }
                Barcode.TYPE_WIFI -> code.wifi?.let { wifi ->
                    wifi.password.takeIf { it.isNotEmpty() }?.let { password ->
                        Action(Icons.Default.ContentCopy, stringResource(R.string.scan_code_copy_wifi_password), wifi.ssid) { copy(context, resources.getString(R.string.scan_code_clip_wifi_password), password, sensitive = true) }
                    }
                    // Android 11+: the system asks to save the network, no password typing and no Wi-Fi permission needed.
                    wifiAddIntent(wifi)?.let { intent ->
                        Action(Icons.Default.Wifi, stringResource(R.string.scan_code_connect_wifi), wifi.ssid) { start(context, intent) }
                    }
                    Action(Icons.Default.Settings, stringResource(R.string.scan_code_open_wifi_settings), null) { start(context, Intent(Settings.ACTION_WIFI_SETTINGS)) }
                }
                Barcode.TYPE_CONTACT_INFO -> code.contact?.let { info ->
                    Action(Icons.Default.PersonAdd, stringResource(R.string.scan_code_add_to_contacts), info.name) {
                        openNewContactForm(
                            context,
                            ContactDraft(
                                name = info.name,
                                company = info.organization,
                                jobTitle = info.title,
                                phones = info.phones,
                                emails = info.emails,
                                website = info.website,
                                address = info.address
                            )
                        )
                    }
                }
                Barcode.TYPE_PHONE -> code.phone?.let { number ->
                    Action(Icons.Default.Call, stringResource(R.string.scan_code_call), number) { start(context, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))) }
                }
                Barcode.TYPE_SMS -> code.sms?.let { sms ->
                    Action(Icons.Default.Sms, stringResource(R.string.scan_code_send_message), sms.number) {
                        start(context, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", sms.number, null)).putExtra("sms_body", sms.message))
                    }
                }
                Barcode.TYPE_EMAIL -> code.email?.let { email ->
                    Action(Icons.Default.Email, stringResource(R.string.scan_code_write_email), email.address) {
                        start(
                            context,
                            Intent(Intent.ACTION_SENDTO, "mailto:".toUri()).apply {
                                putExtra(Intent.EXTRA_EMAIL, arrayOf(email.address))
                                putExtra(Intent.EXTRA_SUBJECT, email.subject)
                                putExtra(Intent.EXTRA_TEXT, email.body)
                            }
                        )
                    }
                }
                Barcode.TYPE_GEO -> code.geo?.let { geo ->
                    Action(Icons.Default.Map, stringResource(R.string.scan_code_show_on_map), "${geo.lat}, ${geo.lng}") { view(context, "geo:${geo.lat},${geo.lng}?q=${geo.lat},${geo.lng}".toUri()) }
                }
                Barcode.TYPE_CALENDAR_EVENT -> code.event?.let { event ->
                    Action(Icons.Default.Event, stringResource(R.string.scan_code_add_to_calendar), event.summary) {
                        start(
                            context,
                            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
                                putExtra(CalendarContract.Events.TITLE, event.summary)
                                putExtra(CalendarContract.Events.EVENT_LOCATION, event.location)
                                putExtra(CalendarContract.Events.DESCRIPTION, event.description)
                                event.startMillis?.let { putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it) }
                                event.endMillis?.let { putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) }
                                if (event.allDay) putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                            }
                        )
                    }
                }
            }
            if (isProductNumber(code)) {
                // Only on an explicit tap: the number goes to the phone's own search or browser, never from ScanPro.
                Action(Icons.Default.Search, stringResource(R.string.qrscan_search_product), stringResource(R.string.qrscan_search_detail)) {
                    start(context, Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, raw.trim()))
                }
            }
            Action(Icons.Default.ContentCopy, stringResource(R.string.scan_code_copy), null) { copy(context, resources.getString(R.string.scan_code_clip_scanned_code), raw, sensitive = code.valueType == Barcode.TYPE_WIFI) }
            Action(Icons.Default.Share, stringResource(R.string.common_share), null) {
                // The sheet hides a Wi-Fi password (it has its own sensitive copy button), so Share must not send it either.
                val shared = if (code.valueType == Barcode.TYPE_WIFI) resources.getString(R.string.scan_code_share_wifi, code.wifi?.ssid.orEmpty()) else raw
                start(context, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shared), resources.getString(R.string.common_share)))
            }
            Action(Icons.Default.QrCodeScanner, stringResource(R.string.scan_code_scan_another), null, onScanAgain)
            Spacer(Modifier.height(16.dp))
        }
    }
    pendingLink?.let { report ->
        LinkPreviewDialog(
            report = report,
            onOpen = {
                pendingLink = null
                view(context, report.url.toUri())
            },
            onCopy = {
                pendingLink = null
                copy(context, resources.getString(R.string.scan_code_clip_scanned_code), report.url, sensitive = false)
            },
            onDismiss = { pendingLink = null }
        )
    }
}

/** True for shop barcodes (EAN, UPC) and ISBNs, whose number is worth looking up. */
internal fun isProductNumber(code: ScannedCode): Boolean =
    code.valueType == Barcode.TYPE_PRODUCT || code.valueType == Barcode.TYPE_ISBN ||
        (code.format in PRODUCT_FORMATS && code.raw.trim().all { it.isDigit() })

private val PRODUCT_FORMATS = setOf(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)

/** "Open this link?": the site in bold, the whole address, and plain-language warnings, before anything opens. */
@Composable
internal fun LinkPreviewDialog(report: LinkReport, onOpen: () -> Unit, onCopy: () -> Unit, onDismiss: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    DecisionSheet(
        title = stringResource(R.string.qrscan_open_link_title),
        body = stringResource(R.string.qrscan_open_link_body, report.host),
        onDismiss = onDismiss,
        // S17: the whole address in two lines (tap to see all of a long one), then the warnings, then the two choices.
        header = {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, onClick = { expanded = !expanded }) {
                Text(
                    linkWithHostInBold(report),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(10.dp).testTag("link_sheet_url")
                )
            }
            report.warnings.forEach { warning ->
                Row {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when (warning) {
                            LinkWarning.NOT_ENCRYPTED -> stringResource(R.string.qrscan_warn_not_encrypted)
                            LinkWarning.IP_ADDRESS -> stringResource(R.string.qrscan_warn_ip)
                            LinkWarning.LOOKALIKE_LETTERS -> stringResource(R.string.qrscan_warn_lookalike)
                            LinkWarning.MISLEADING_AT -> stringResource(R.string.qrscan_warn_at, report.host)
                            LinkWarning.SHORTENED -> stringResource(R.string.qrscan_warn_shortened)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        actions = listOf(
            DecisionAction(stringResource(R.string.qrscan_open), DecisionStyle.PRIMARY, "link_open", onOpen),
            DecisionAction(stringResource(R.string.qrscan_copy_link), DecisionStyle.SECONDARY, "link_copy", onCopy)
        )
    )
}

private fun linkWithHostInBold(report: LinkReport) = buildAnnotatedString {
    val start = report.url.indexOf(report.host, ignoreCase = true)
    if (start < 0) {
        append(report.url)
    } else {
        append(report.url.substring(0, start))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(report.url.substring(start, start + report.host.length)) }
        append(report.url.substring(start + report.host.length))
    }
}

@Composable
private fun Action(icon: ImageVector, title: String, detail: String?, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, TileTone.Indigo, size = 40.dp, corner = 12.dp, iconSize = 20.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                detail?.takeIf { it.isNotBlank() }?.let { Text(it, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
internal fun titleFor(code: ScannedCode): String = stringResource(
    when (code.valueType) {
        Barcode.TYPE_URL -> R.string.scan_code_type_link
        Barcode.TYPE_WIFI -> R.string.scan_code_type_wifi
        Barcode.TYPE_CONTACT_INFO -> R.string.scan_code_type_contact
        Barcode.TYPE_PHONE -> R.string.scan_code_type_phone
        Barcode.TYPE_SMS -> R.string.scan_code_type_sms
        Barcode.TYPE_EMAIL -> R.string.scan_code_type_email
        Barcode.TYPE_GEO -> R.string.scan_code_type_location
        Barcode.TYPE_CALENDAR_EVENT -> R.string.scan_code_type_event
        Barcode.TYPE_PRODUCT, Barcode.TYPE_ISBN -> R.string.scan_code_type_product
        else -> if (code.format == Barcode.FORMAT_QR_CODE) R.string.scan_qr_code else R.string.scan_code_type_barcode
    }
)

@Composable
private fun displayText(code: ScannedCode): String = when (code.valueType) {
    // Never show the Wi-Fi password on screen; it can be copied instead.
    Barcode.TYPE_WIFI -> code.wifi?.let { wifi ->
        val security = stringResource(
            when (wifi.encryption) {
                Barcode.WiFi.TYPE_WPA -> R.string.scan_code_wifi_security_wpa
                Barcode.WiFi.TYPE_WEP -> R.string.scan_code_wifi_security_wep
                else -> R.string.scan_code_wifi_security_open
            }
        )
        stringResource(R.string.scan_code_wifi_details, wifi.ssid, security)
    } ?: code.raw
    Barcode.TYPE_URL -> code.url ?: code.raw
    else -> code.displayValue ?: code.raw
}

private fun view(context: Context, uri: Uri) = start(context, Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))

private fun start(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.scan_code_no_app_can_open), Toast.LENGTH_SHORT).show()
    }
}

private fun copy(context: Context, label: String, text: String, sensitive: Boolean) {
    val clip = ClipData.newPlainText(label, text)
    if (sensitive) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
    }
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, context.getString(R.string.scan_code_copied), Toast.LENGTH_SHORT).show()
}

/** The `T:`/`H:`/`S:` parts of a Wi-Fi code, split on `;` but not on an escaped `\;` inside a name or password. */
internal fun wifiFields(raw: String): List<String> = raw.removePrefix("WIFI:").split(Regex("(?<!\\\\);"))

/** A calendar code's date and time as milliseconds (UTC when the code says so, else this device's zone); null when absent. */
internal fun calendarMillis(time: Barcode.CalendarDateTime?): Long? {
    if (time == null || time.year <= 0) return null
    val zone = if (time.isUtc) TimeZone.getTimeZone("UTC") else TimeZone.getDefault()
    return Calendar.getInstance(zone).apply {
        clear()
        set(time.year, time.month - 1, time.day, time.hours.coerceAtLeast(0), time.minutes.coerceAtLeast(0), time.seconds.coerceAtLeast(0))
    }.timeInMillis
}

/** Android 11+: the system "Save this network?" request for a scanned Wi-Fi code; null on older versions or odd codes. */
private fun wifiAddIntent(wifi: WifiCode): Intent? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val ssid = wifi.ssid.takeIf { it.isNotEmpty() } ?: return null
    val password = wifi.password
    val builder = WifiNetworkSuggestion.Builder().setSsid(ssid)
    // The code's own text says WPA3 (T:SAE) and hidden (H:true); ML Kit reports the first as WPA and drops the second.
    val sae = wifi.sae
    if (wifi.hidden) builder.setIsHiddenSsid(true)
    runCatching {
        when (wifi.encryption) {
            Barcode.WiFi.TYPE_OPEN -> Unit
            Barcode.WiFi.TYPE_WPA -> if (sae) builder.setWpa3Passphrase(password) else builder.setWpa2Passphrase(password)
            else -> return null // WEP can't be saved this way; the settings button still works.
        }
    }.getOrElse { return null }
    val suggestion = runCatching { builder.build() }.getOrNull() ?: return null
    return Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
        .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(suggestion))
}

/**
 * The payee of a UPI link, for the button's detail line: the address (pa), which is what the money goes to, always
 * shown, with the name (pn) after it. The name is whatever the code's maker typed, so it must not stand alone: a code
 * can say "State Bank" and pay a stranger (S21).
 */
internal fun upiPayee(raw: String): String? = runCatching {
    val uri = raw.toUri()
    val name = uri.getQueryParameter("pn")?.trim()?.takeIf { it.isNotEmpty() }
    val address = uri.getQueryParameter("pa")?.trim()?.takeIf { it.isNotEmpty() }
    when {
        address != null && name != null && !name.equals(address, ignoreCase = true) -> "$address ($name)"
        address != null -> address
        else -> name
    }
}.getOrNull()
