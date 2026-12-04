package com.example.scanpro.imaging

import org.opencv.core.Mat

/**
 * Auto-enhance after capture (T50): one step run on every page after crop and perspective, before any named filter
 * (Auto, Colour, Grey, Black and white, Whiteboard). The Original filter never gets it: it stays the photo as taken.
 * The page's own switch is [com.example.scanpro.data.PageAdjustments.enhance]; Settings › Scanning chooses the default
 * for new pages.
 *
 * Like [MatFilters], it works on 3-channel RGB OpenCV images and takes ownership of its input: it returns the input
 * (nothing to do, or edited in place) or releases it once the result replaces it.
 *
 * This first version is neutral (the page comes back unchanged), so the screens can be built on the API while the
 * measured implementation (exposure, white balance, local contrast, low-light noise, clarity) is written.
 */
internal object AutoEnhance {
    /** Enhances [rgb] and returns the result; see the class note for ownership. */
    fun apply(rgb: Mat): Mat = rgb
}
