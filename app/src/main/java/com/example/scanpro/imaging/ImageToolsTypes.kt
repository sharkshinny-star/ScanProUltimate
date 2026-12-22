package com.example.scanpro.imaging

import com.example.scanpro.model.PageFilter

data class ImageMetadata(
    val fileName: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val mimeType: String?,
)

data class ImageCompressConfig(
    val targetSizeBytes: Long? = null,
    val qualityPercent: Int = 80,
    val maxDimension: Int? = null,
    val outputFormat: ImageExportFormat = ImageExportFormat.JPEG,
)

/** What to do when the picture's shape is not the box's shape. */
enum class ImageResizeFit {
    /** Keep the proportions and fit inside the box: the result may be smaller than the box on one side. */
    FIT,
    /** Keep the proportions and fill the box exactly, cutting the overflow from the centre. */
    FILL,
    /** Force the exact size by stretching: distorts anything that is not the box's shape. */
    STRETCH
}

data class ImageResizeConfig(
    val targetWidth: Int,
    val targetHeight: Int,
    val outputFormat: ImageExportFormat = ImageExportFormat.JPEG,
    val qualityPercent: Int = 92,
    val fit: ImageResizeFit = ImageResizeFit.STRETCH,
)

/**
 * A rectangular crop of a photo: the edges as fractions (0 to 1) of the picture after it has been turned by [rotation]
 * and, if [flipHorizontal], mirrored left to right. The Crop image editor produces it.
 */
data class ImageCropSpec(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
    /** Clockwise turn in degrees: 0, 90, 180 or 270. */
    val rotation: Int = 0,
    val flipHorizontal: Boolean = false,
)

/** Enhance photo's looks: the scanner's own filters, offered for any picture. */
enum class ImageLook(val filter: PageFilter) {
    ORIGINAL(PageFilter.ORIGINAL),
    AUTO(PageFilter.AUTO),
    COLOUR(PageFilter.COLOR),
    BW(PageFilter.BW),
}

/** What Enhance photo does to a picture: a look, shadow removal, a clockwise turn and a left-to-right mirror. */
data class ImageEnhanceConfig(
    val look: ImageLook = ImageLook.AUTO,
    val removeShadows: Boolean = false,
    /** Clockwise turn in degrees: 0, 90, 180 or 270. */
    val rotation: Int = 0,
    val flipHorizontal: Boolean = false,
    /** The scanner's brightness (-1 to 1, 0 = unchanged) and contrast (0.6 to 1.6, 1 = unchanged) sliders. */
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    /** 2 or 4 makes the saved picture that many times bigger ([Enlarger]); 1 keeps its size. The preview is not enlarged. */
    val enlarge: Int = 1,
) {
    /** True when the pixels go through the scanner's filters (a look, shadow removal, brightness or contrast). */
    val changesLook: Boolean get() = look != ImageLook.ORIGINAL || removeShadows || brightness != 0f || contrast != 1f

    /** False when saving would only copy the picture. */
    val changesAnything: Boolean get() = changesLook || ((rotation % 360) + 360) % 360 != 0 || flipHorizontal || enlarge > 1
}
