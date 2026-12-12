package com.example.scanpro.core.util

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

// Moved from scanner/CompatScanner.kt (R311): the text recogniser in imaging asks it too, and imaging may not depend on scanner.

/** True when Google Play services is installed, enabled and recent enough for the scanner (false on Huawei and many China ROMs). */
internal fun googlePlayServicesAvailable(context: Context): Boolean = runCatching {
    GoogleApiAvailability.getInstance()
        .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
}.getOrDefault(false)
