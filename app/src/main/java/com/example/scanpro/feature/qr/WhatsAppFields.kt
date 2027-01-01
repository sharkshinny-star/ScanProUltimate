package com.example.scanpro.feature.qr

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import com.example.scanpro.core.designsystem.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.os.ConfigurationCompat
import com.example.scanpro.R
import com.example.scanpro.core.text.takeWhole
import java.util.Locale

/** The country last used for a WhatsApp code, else the SIM's or network's, else the phone's language region, else India. */
internal object WhatsAppCountry {
    private const val PREFS = "qr_form"
    private const val KEY = "whatsapp_country"

    fun initial(context: Context): DialCountry {
        val kept = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        // The country codes need no permission.
        val phone = runCatching { context.getSystemService(TelephonyManager::class.java) }.getOrNull()
        return DialCountries.of(kept) ?: DialCountries.of(runCatching { phone?.simCountryIso }.getOrNull())
            ?: DialCountries.of(runCatching { phone?.networkCountryIso }.getOrNull())
            ?: DialCountries.of(Locale.getDefault().country) ?: DialCountries.of("IN")!!
    }

    fun remember(context: Context, country: DialCountry) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, country.region) }
}

private val TEMPLATES = listOf(R.string.qrwa_template_info, R.string.qrwa_template_order, R.string.qrwa_template_hours, R.string.qrwa_template_prices)

/** The WhatsApp chat's fields: country and number, the message with its formatting and ready-made texts, and the link itself. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WhatsAppFields(values: Map<String, String>, set: (String, String) -> Unit) {
    val context = LocalContext.current
    val country = DialCountries.of(values[QrForm.WA_COUNTRY]) ?: remember { WhatsAppCountry.initial(context) }
    val typed = values[QrForm.WA_NUMBER].orEmpty()
    val message = values[QrForm.WA_MESSAGE].orEmpty()
    val number = WhatsAppLink.number(typed, country)
    var choosing by rememberSaveable { mutableStateOf(false) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        val countryName = country.name(currentLocale())
        val chooseLabel = stringResource(R.string.qrwa_country_chosen, countryName, country.dial)
        OutlinedButton(
            onClick = { choosing = true },
            shape = RoundedCornerShape(4.dp),
            contentPadding = PaddingValues(start = 10.dp, end = 4.dp),
            modifier = Modifier.padding(top = 8.dp).heightIn(min = 56.dp).testTag("whatsapp_country").semantics { contentDescription = chooseLabel }
        ) {
            Text("${country.flag} +${country.dial}", maxLines = 1)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        OutlinedTextField(
            value = typed,
            onValueChange = { text ->
                set(QrForm.WA_NUMBER, text)
                // A pasted "+44 …" brings its own country.
                val read = WhatsAppLink.number(text, country)
                if (read != null && read.country != country) set(QrForm.WA_COUNTRY, read.country.region)
            },
            label = { Text(stringResource(R.string.qrwa_number)) },
            singleLine = true,
            isError = QrForm.problem(QrForm.WA_NUMBER, values) != null,
            supportingText = when {
                number != null -> {
                    { Text(stringResource(if (WhatsAppLink.unusualLength(number)) R.string.qrwa_check_length else R.string.qrwa_formatted, number.formatted)) }
                }
                QrForm.problem(QrForm.WA_NUMBER, values) != null -> { { Text(stringResource(R.string.qrwa_error_number)) } }
                else -> null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
            modifier = Modifier.weight(1f).testTag("whatsapp_number")
        )
    }

    // The field keeps its own cursor, which the formatting buttons need; the form keeps the text.
    var field by remember { mutableStateOf(TextFieldValue(message, TextRange(message.length))) }
    if (field.text != message) field = TextFieldValue(message, TextRange(message.length))
    fun put(next: TextFieldValue) {
        val text = next.text.takeWhole(WhatsAppLink.MAX_MESSAGE)
        field = if (text == next.text) next else TextFieldValue(text, TextRange(text.length))
        set(QrForm.WA_MESSAGE, text)
    }
    OutlinedTextField(
        value = field,
        onValueChange = ::put,
        label = { Text(stringResource(R.string.qrgen_field_message)) },
        minLines = 3,
        supportingText = { Text(stringResource(R.string.qrwa_counter, message.length, WhatsAppLink.MAX_MESSAGE)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, autoCorrectEnabled = true),
        modifier = Modifier.fillMaxWidth().testTag("whatsapp_message")
    )
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val body = MaterialTheme.typography.titleMedium
        listOf(
            Triple("*", R.string.qrwa_bold, "B" to body.copy(fontWeight = FontWeight.Bold)),
            Triple("_", R.string.qrwa_italic, "I" to body.copy(fontStyle = FontStyle.Italic, fontFamily = FontFamily.Serif)),
            Triple("~", R.string.qrwa_strike, "S" to body.copy(textDecoration = TextDecoration.LineThrough)),
            Triple("```", R.string.qrwa_mono, "M" to body.copy(fontFamily = FontFamily.Monospace))
        ).forEach { (mark, name, look) ->
            val description = stringResource(name)
            IconButton(
                onClick = {
                    val (text, start, end) = WhatsAppLink.mark(field.text, field.selection.start, field.selection.end, mark)
                    if (text.length <= WhatsAppLink.MAX_MESSAGE) put(TextFieldValue(text, TextRange(start, end)))
                },
                modifier = Modifier.requiredSize(48.dp).semantics { contentDescription = description }
            ) { Text(look.first, style = look.second) }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val texts = TEMPLATES.map { stringResource(it) }
        texts.forEach { text ->
            AssistChip(
                onClick = {
                    // A ready-made text replaces another one, and never what the person wrote.
                    val next = if (message.isBlank() || message in texts) text else message.trimEnd() + "\n" + text
                    if (next.length <= WhatsAppLink.MAX_MESSAGE) put(TextFieldValue(next, TextRange(next.length)))
                },
                label = { Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            )
        }
    }

    val link = WhatsAppLink.link(typed, country, message)
    if (link != null) LinkCard(link)
    if (choosing) {
        CountryDialog(
            onDismiss = { choosing = false },
            onPick = { picked ->
                choosing = false
                WhatsAppCountry.remember(context, picked)
                // A number typed with its own "+91" would switch the country straight back: keep only the rest of it.
                number?.takeIf { typed.trim().startsWith("+") || typed.trim().startsWith("00") }?.let { set(QrForm.WA_NUMBER, it.national) }
                set(QrForm.WA_COUNTRY, picked.region)
            }
        )
    }
}

/** The finished link, to copy or send without the code, and a try-out that opens the chat. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkCard(link: String) {
    val context = LocalContext.current
    val clipLabel = stringResource(R.string.qrwa_link_title)
    val copied = stringResource(R.string.qrgen_copied)
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().testTag("whatsapp_link")) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            Text(clipLabel, style = MaterialTheme.typography.titleSmall)
            SelectionContainer {
                Text(link, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = {
                    copyText(context, clipLabel, link, sensitive = false)
                    if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.requiredSize(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.qrwa_copy_link))
                }
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
                    openOrSay(context, Intent.createChooser(send, clipLabel))
                }) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.requiredSize(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.qrwa_share_link))
                }
                // WhatsApp opens the link when it is installed; otherwise the browser shows WhatsApp's own page.
                TextButton(onClick = { openOrSay(context, Intent(Intent.ACTION_VIEW, link.toUri())) }) { Text(stringResource(R.string.qrwa_test)) }
            }
        }
    }
}

internal fun openOrSay(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.scan_code_no_app_can_open), Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun currentLocale(): Locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.ENGLISH

@Composable
private fun CountryDialog(onDismiss: () -> Unit, onPick: (DialCountry) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.qrwa_choose_country)) },
        text = { CountryList(onPick) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

/** The dialog's body, apart from its window, so a layout test can type in the real field (see BUILD_AND_TEST.md). */
@Composable
internal fun CountryList(onPick: (DialCountry) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val locale = currentLocale()
    val shown = remember(query, locale) { DialCountries.search(query, locale) }
    Column {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.qrwa_search_country)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("country_search")
        )
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp).padding(top = 8.dp)) {
            items(shown, key = { it.region }) { country ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { onPick(country) }.testTag("country_${country.region}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(country.flag)
                    Spacer(Modifier.width(12.dp))
                    Text(country.name(locale), modifier = Modifier.weight(1f))
                    Text("+${country.dial}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
