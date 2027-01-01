package com.example.scanpro.core.util

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

// Moved from scanner/CompatScanner.kt (R311): the text recogniser in imaging asks it too, and imaging may not depend on scanner.

/** What the phone says about Google Play services: only [MISSING] means that it does not have them. */
enum class PlayServicesState {
    READY,

    /** Being installed or updated right now: worth waiting for. */
    UPDATING,

    /** Turned off or out of date: works again once the user turns them on or updates them. */
    NEEDS_USER,

    /** Not on the phone, or not genuine (Huawei and many China ROMs). */
    MISSING
}

/** The state behind a [ConnectionResult] code from Google's own check. */
internal fun playServicesStateOf(code: Int): PlayServicesState = when (code) {
    ConnectionResult.SUCCESS -> PlayServicesState.READY
    ConnectionResult.SERVICE_UPDATING -> PlayServicesState.UPDATING
    ConnectionResult.SERVICE_DISABLED, ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED -> PlayServicesState.NEEDS_USER
    else -> PlayServicesState.MISSING
}

internal fun googlePlayServicesState(context: Context): PlayServicesState = runCatching {
    playServicesStateOf(GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context))
}.getOrElse {
    // Google's check itself failed (seen with some makers' package managers): what the phone lists decides, not the failure.
    val listed = runCatching { context.packageManager.getApplicationInfo(GoogleApiAvailability.GOOGLE_PLAY_SERVICES_PACKAGE, 0).enabled }.getOrNull()
    when (listed) { null -> PlayServicesState.MISSING; true -> PlayServicesState.READY; false -> PlayServicesState.NEEDS_USER }
}

/**
 * Whether Google AI Scanner is shown and can be chosen (F1039): on every phone that has Google Play services, also while they are
 * being updated, out of date or turned off. Hidden then, it looked as if makers such as realme did not have it; a tap now
 * offers to put that right ([offerPlayServicesFix]).
 */
internal fun googleScannerOffered(context: Context): Boolean = googlePlayServicesState(context) != PlayServicesState.MISSING

/** Google's own dialog to update or turn on Play services; false when it has none for what is wrong. */
internal fun offerPlayServicesFix(activity: android.app.Activity): Boolean = runCatching {
    val google = GoogleApiAvailability.getInstance()
    val code = google.isGooglePlayServicesAvailable(activity)
    val dialog = if (google.isUserResolvableError(code)) google.getErrorDialog(activity, code, 0) else null
    dialog?.show()
    dialog != null
}.getOrDefault(false)

/** True when Google Play services is installed, enabled and recent enough for the scanner (false on Huawei and many China ROMs). */
internal fun googlePlayServicesAvailable(context: Context): Boolean = googlePlayServicesState(context) == PlayServicesState.READY
