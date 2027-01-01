package com.example.scanpro.feature.qr

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.scanpro.R
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** One reading of where the phone is. */
internal data class PlaceReading(val latitude: Double, val longitude: Double, val accuracyMetres: Float)

/** Where the current location comes from; a test gives its own. */
internal interface PlaceSource {
    fun isOn(): Boolean

    /** One reading, or null when none came in time. Only called with the permission granted. */
    suspend fun read(): PlaceReading?
}

/**
 * The phone's own location service (no Google Play services, no map, nothing sent anywhere): every provider that is on is
 * asked once, side by side. A reading within [GOOD_ENOUGH_M] ends the search; else the best one after [LIMIT_MS].
 * Nothing is kept: the reading only fills the two fields.
 */
internal class PhonePlaceSource(private val context: Context) : PlaceSource {
    private val manager: LocationManager? = context.getSystemService(LocationManager::class.java)

    override fun isOn(): Boolean = manager != null && LocationManagerCompat.isLocationEnabled(manager)

    override suspend fun read(): PlaceReading? {
        val service = manager ?: return null
        val fine = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            if (fine) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { runCatching { service.isProviderEnabled(it) }.getOrDefault(false) }
        var best: PlaceReading? = null
        withTimeoutOrNull(LIMIT_MS) {
            coroutineScope {
                val good = CompletableDeferred<Unit>()
                val asks = providers.map { provider ->
                    async {
                        val found = ask(service, provider) ?: return@async
                        if (found.accuracyMetres < (best?.accuracyMetres ?: Float.MAX_VALUE)) best = found
                        if (found.accuracyMetres <= GOOD_ENOUGH_M) good.complete(Unit)
                    }
                }
                val all = launch { asks.forEach { it.join() }; good.complete(Unit) }
                good.await()
                all.cancel()
                asks.forEach { it.cancel() }
            }
        }
        return best
    }

    private suspend fun ask(service: LocationManager, provider: String): PlaceReading? = suspendCancellableCoroutine { waiting ->
        val signal = CancellationSignal()
        waiting.invokeOnCancellation { signal.cancel() }
        try {
            LocationManagerCompat.getCurrentLocation(service, provider, signal, ContextCompat.getMainExecutor(context)) { location: Location? ->
                if (waiting.isActive) waiting.resume(location?.let { PlaceReading(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy else UNKNOWN_ACCURACY_M) })
            }
        } catch (_: SecurityException) {
            // The permission was taken back meanwhile.
            if (waiting.isActive) waiting.resume(null)
        } catch (_: IllegalArgumentException) {
            if (waiting.isActive) waiting.resume(null)
        }
    }

    private companion object {
        const val LIMIT_MS = 20_000L
        const val GOOD_ENOUGH_M = 50f
        const val UNKNOWN_ACCURACY_M = 5_000f
    }
}

private fun granted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/** Six decimals: about ten centimetres, finer than any phone knows. */
internal fun coordinateText(value: Double): String =
    BigDecimal(value).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().let { if ('.' in it) it else "$it.0" }

/** The accuracy in words worth reading: 5 m steps up to 100 m, then two leading digits, then kilometres. */
internal fun accuracyMetresShown(metres: Float): Int = when {
    metres <= 5f -> 5
    metres < 100f -> (metres / 5f).roundToInt() * 5
    metres < 1000f -> (metres / 50f).roundToInt() * 50
    else -> (metres / 1000f).roundToInt().coerceAtLeast(1) * 1000
}

private enum class PlaceState(@param:StringRes val message: Int?) {
    IDLE(null), FINDING(R.string.qrloc_finding), FOUND(null),
    OFF(R.string.qrloc_off), DENIED(R.string.qrloc_denied), NOT_FOUND(R.string.qrloc_not_found)
}

/**
 * "Use my current location": asks for the permission only when tapped, takes a single reading and fills the fields. An
 * approximate permission is accepted and said so; without any, the fields can still be typed or pasted.
 */
@Composable
internal fun CurrentLocationButton(
    onFound: (latitude: String, longitude: String) -> Unit,
    source: PlaceSource? = null,
    /** Whether the permission is there already; a test sets it. */
    permitted: (Context) -> Boolean = {
        granted(it, Manifest.permission.ACCESS_COARSE_LOCATION) || granted(it, Manifest.permission.ACCESS_FINE_LOCATION)
    }
) {
    val context = LocalContext.current
    val place = remember(source, context) { source ?: PhonePlaceSource(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(PlaceState.IDLE) }
    var accuracy by remember { mutableFloatStateOf(0f) }
    var search by remember { mutableStateOf<Job?>(null) }

    fun find() {
        if (!place.isOn()) {
            state = PlaceState.OFF
            return
        }
        state = PlaceState.FINDING
        search = scope.launch {
            val found = place.read()
            if (found == null) {
                state = PlaceState.NOT_FOUND
            } else {
                accuracy = found.accuracyMetres
                state = PlaceState.FOUND
                onFound(coordinateText(found.latitude), coordinateText(found.longitude))
            }
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        if (answers.values.any { it }) find() else state = PlaceState.DENIED
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val finding = state == PlaceState.FINDING
        FilledTonalButton(
            onClick = {
                if (finding) {
                    search?.cancel()
                    state = PlaceState.IDLE
                } else if (permitted(context)) {
                    find()
                } else {
                    ask.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("use_my_location")
        ) {
            if (finding) {
                CircularProgressIndicator(Modifier.requiredSize(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
            } else {
                Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.requiredSize(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (finding) R.string.qrloc_stop else R.string.qrloc_use_mine))
        }
        val text = if (state == PlaceState.FOUND) {
            val metres = accuracyMetresShown(accuracy)
            if (metres >= 1000) stringResource(R.string.qrloc_found_rough, metres / 1000) else stringResource(R.string.qrloc_found, metres)
        } else {
            state.message?.let { stringResource(it) } ?: stringResource(R.string.qrloc_private)
        }
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (state in setOf(PlaceState.OFF, PlaceState.DENIED, PlaceState.NOT_FOUND)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("my_location_message").semantics { liveRegion = LiveRegionMode.Polite }
        )
        if (state == PlaceState.OFF) {
            TextButton(onClick = { openOrSay(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Text(stringResource(R.string.qrloc_turn_on)) }
        }
        if (state == PlaceState.DENIED) {
            // Android stops asking after a second "Don't allow"; the settings page always works.
            TextButton(onClick = {
                openOrSay(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }) { Text(stringResource(R.string.qrloc_open_settings)) }
        }
    }
}
