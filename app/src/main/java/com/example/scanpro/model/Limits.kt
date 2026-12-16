package com.example.scanpro.model

/**
 * The page and file limits, in one place (they were literals in six files). Changing one changes what the user can do:
 * the camera, the Google AI Scanner and the gallery picker share [MAX_SCAN_SESSION_PAGES] so the three never disagree.
 */

/** The most pages one document may hold: insert, merge, append and PDF import refuse more. */
internal const val MAX_PAGES = 300

/** The most pages one camera session takes (ScanAnyTime Scanner), and the Google AI Scanner's page limit. */
internal const val MAX_SCAN_SESSION_PAGES = 100

/** The most photos one pick from the gallery (Import, Add from gallery, the camera's gallery button) takes. */
internal const val MAX_IMPORT_IMAGES = MAX_SCAN_SESSION_PAGES

/** At most this many files from one share are imported; the rest are left out and the user is told (code-scanning #8). */
const val MAX_SHARED_IMPORTS = 200
