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
}.getOrDefault(PlayServicesState.MISSING)

/** True when Google Play services is installed, enabled and recent enough for the scanner (false on Huawei and many China ROMs). */
internal fun googlePlayServicesAvailable(context: Context): Boolean = googlePlayServicesState(context) == PlayServicesState.READY
