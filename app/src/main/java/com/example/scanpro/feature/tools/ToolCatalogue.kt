package com.example.scanpro.feature.tools

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Portrait
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.automirrored.filled.BrandingWatermark
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.HighlightAlt
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FilePresent
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PhotoSizeSelectSmall
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.TileTone

data class PdfToolCard(
    val id: String,
    /** Full tool name: read out by screen readers and shown in the "Use with a tool" menu. */
    @StringRes val title: Int,
    val icon: ImageVector,
    /** Colour family of the icon tile, so related tools share a hue. */
    val tone: TileTone = TileTone.Indigo,
    /** Short label under the tile; the full [title] when no shorter word fits. */
    @StringRes val label: Int = title,
    /** Shown with a "Beta" badge: works, but results vary with the PDF (e.g. table detection). */
    val beta: Boolean = false
)

internal class ToolSection(
    val id: String,
    @StringRes val title: Int,
    val tools: List<PdfToolCard>,
    /** A few words on what the section's tools are for, under its heading; 0 for none. */
    @StringRes val subtitle: Int = 0
) {
    /**
     * What the landing shows as tiles in this group (reorganisation, 2026-12-06). Every tool stays in [tools] (search,
     * pins, recents, introductions, "Try again" and "Next tools" still find it); here the search-only tools and the
     * ones moved to Advanced are left out, and the two redact tools and the two form tools each share one tile that
     * opens a chooser ([TOOL_CHOOSERS]). The image tools are the tiles of the Images tab.
     */
    val tiles: List<PdfToolCard>
        get() = tools.mapNotNull { tool ->
            val chooser = TOOL_CHOOSERS.entries.firstOrNull { tool.id in it.value }
            when {
                tool.id in SEARCH_ONLY_TOOL_IDS || tool.id in ADVANCED_TOOL_IDS -> null
                chooser == null -> tool
                // The chooser's tile stands where the first of its tools stood; the others give up their tiles.
                chooser.value.first() == tool.id -> CHOOSER_TILES.first { it.id == chooser.key }
                else -> null
            }
        }
}

/** The two tabs of the Tools page; [key] is what is saved as the last tab shown. */
enum class ToolsTab(internal val key: String) { PDF("pdf"), IMAGES("images") }

/** The section whose tools are the tiles of the Images tab. */
internal const val IMAGE_SECTION_ID = "image"

/**
 * Tools with no tile on the landing: Organise pages already rotates and extracts, and PDF to Excel is one of the
 * formats of PDF to Word, Excel or text (F160). All of them are still found by search; Rotate and Extract open
 * Organise in that mode, with its Arrange/Rotate/Extract switch. Images to PDF and Office to PDF share the one
 * Convert to PDF tile, which sends each pick to one of them by its file type (P3-2).
 */
internal val SEARCH_ONLY_TOOL_IDS = setOf("rotate", "extract", "pdf2excel", "img2pdf", "office")

/** The tile that opens the page organiser in its Delete pages mode (P3-1): tapping a page marks it to be deleted. */
internal const val DELETE_PAGES_ID = "delete_pages"

/** Add scan to PDF: pages scanned with the camera go after the last page of a picked PDF. */
internal const val ADD_SCAN_ID = "add_scan"

/**
 * Which mode of the page organiser [tool] opens, or null for a tool that is not a page organiser. Rotate and Extract
 * are its own modes; Delete pages opens its own "delete" mode, titled Delete pages, where every page starts kept and
 * tapping one marks it to be deleted.
 */
internal fun organiserModeFor(tool: String): String? = when (tool) {
    "organize", "extract", "rotate" -> tool
    DELETE_PAGES_ID -> "delete"
    else -> null
}

/** The tile that takes pictures or an Office file and opens Images to PDF or Office to PDF to match (P3-2). */
internal const val CONVERT_TO_PDF_ID = "convert_pdf"

/** Make a QR code: opens the generator screen (no file to pick), so it is no tool for a PDF's "Use with" menu. */
internal const val QR_GENERATOR_ID = "qr_generator"

/** Translate PDF: asks for a PDF first, then translates its text on the device. */
internal const val TRANSLATE_ID = "translate"

/** Which existing tool a Convert to PDF pick goes to. */
internal enum class ConvertToPdfRoute { IMAGES, OFFICE, MIXED, MANY_OFFICE }

/**
 * Routes a Convert to PDF pick by the files' MIME types: only pictures go to Images to PDF, a single other file to
 * Office to PDF (which checks the file itself, so an unknown type gets its usual message), anything else is refused:
 * several files with no pictures among them get their own message (R230), pictures mixed with other files another.
 * Null for an empty pick.
 */
internal fun convertToPdfRoute(mimeTypes: List<String?>): ConvertToPdfRoute? = when {
    mimeTypes.isEmpty() -> null
    mimeTypes.all { it?.lowercase()?.startsWith("image/") == true } -> ConvertToPdfRoute.IMAGES
    mimeTypes.size == 1 -> ConvertToPdfRoute.OFFICE
    mimeTypes.none { it?.lowercase()?.startsWith("image/") == true } -> ConvertToPdfRoute.MANY_OFFICE
    else -> ConvertToPdfRoute.MIXED
}

/** The "Advanced" group at the foot of the PDF tab (folded until opened), in the owner's order. */
internal val ADVANCED_TOOL_IDS = listOf("compare", "bookmarks", "nup", "pdfa", "flatten", "repair", "batch")

/**
 * Tiles that stand for two existing tools and open a short chooser between them (owner, 2026-12-06): fewer tiles, the
 * same tools. Nothing about the tools changes, and search still finds each under its own name.
 */
internal val REDACT_TILE = PdfToolCard("redact_choice", R.string.tools_tile_redact, Icons.Default.VisibilityOff, TileTone.Rose)
internal val FILL_TILE = PdfToolCard("fill_choice", R.string.tools_card_fill, Icons.AutoMirrored.Filled.FactCheck, TileTone.Violet)
internal val PDF_TO_IMAGES_TILE = PdfToolCard("pdf2img_choice", R.string.tools_card_pdf2img, Icons.Default.PhotoLibrary, TileTone.Coral, label = R.string.tools_ux3_label_pdf2img)
internal val HEADERS_TILE = PdfToolCard(
    "headers_choice", R.string.tools_card_headers_numbers, Icons.Default.FormatListNumbered, TileTone.Sky, label = R.string.tools_tile_headers_numbers
)
internal val COLOURS_TILE = PdfToolCard("colours_choice", R.string.tools_card_change_colours, Icons.Default.Contrast, TileTone.Slate)
internal val INFO_TILE = PdfToolCard("info_choice", R.string.tools_card_info_privacy, Icons.Default.Info, TileTone.Slate, label = R.string.tools_ux3_label_info)
internal val CHOOSER_TILES = listOf(REDACT_TILE, FILL_TILE, PDF_TO_IMAGES_TILE, HEADERS_TILE, COLOURS_TILE, INFO_TILE)

/** Chooser tile id to the ids of the existing tools it offers, in the order they are listed. */
internal val TOOL_CHOOSERS: Map<String, List<String>> = mapOf(
    REDACT_TILE.id to listOf("redact", "redact_box"),
    FILL_TILE.id to listOf("fill", "fill_scan"),
    PDF_TO_IMAGES_TILE.id to listOf("pdf2img", "extract_images"),
    HEADERS_TILE.id to listOf("page_numbers", "header_footer"),
    COLOURS_TILE.id to listOf("greyscale", "invert_pdf"),
    INFO_TILE.id to listOf("pdf_info", "sanitise")
)

/** The existing tools a chooser tile offers; empty for any other tile. */
internal fun chooserTools(tileId: String): List<PdfToolCard> =
    TOOL_CHOOSERS[tileId].orEmpty().mapNotNull { id -> ALL_TOOLS.firstOrNull { it.id == id } }

internal fun toolsById(ids: List<String>): List<PdfToolCard> = ids.mapNotNull { id -> ALL_TOOLS.firstOrNull { it.id == id } }

/**
 * Tiles grouped by what they do (layout revamp, 2026-11-18): five short groups of three to eight tools, so each fits on
 * a screen and reads as one panel. Edit used to hold seventeen tools in one block. A section's [ToolSection.subtitle]
 * says in a few words what its tools are for.
 */
internal val TOOL_SECTIONS = listOf(
    ToolSection(
        "organise", R.string.tools_section_organise, listOf(
            PdfToolCard("merge", R.string.tools_card_merge, Icons.Default.Merge, TileTone.Indigo),
            PdfToolCard("compare", R.string.tools_card_compare, Icons.Default.Difference, TileTone.Teal, label = R.string.tools_tile_compare),
            PdfToolCard("split", R.string.tools_card_split, Icons.AutoMirrored.Filled.CallSplit, TileTone.Indigo),
            PdfToolCard("organize", R.string.tools_card_organize, Icons.Default.Description, TileTone.Sky, label = R.string.tools_ux3_label_organize),
            PdfToolCard("delete_pages", R.string.tools_card_delete_pages, Icons.Default.Delete, TileTone.Rose),
            PdfToolCard(ADD_SCAN_ID, R.string.tools_card_add_scan, Icons.Default.AddAPhoto, TileTone.Teal, label = R.string.tools_tile_add_scan),
            PdfToolCard("bookmarks", R.string.tools_card_bookmarks, Icons.Default.Bookmarks, TileTone.Violet, label = R.string.tools_tile_bookmarks),
            PdfToolCard("rotate", R.string.tools_card_rotate, Icons.AutoMirrored.Filled.RotateRight, TileTone.Sky, label = R.string.tools_tile_rotate),
            PdfToolCard("extract", R.string.tools_card_extract, Icons.AutoMirrored.Filled.DriveFileMove, TileTone.Indigo, label = R.string.tools_tile_extract),
            PdfToolCard("blank_pages", R.string.tools_card_blank_pages, Icons.Default.DeleteSweep, TileTone.Sky, label = R.string.tools_tile_blank_pages),
            PdfToolCard("nup", R.string.tools_card_nup, Icons.Default.GridView, TileTone.Amber, label = R.string.tools_tile_nup),
            PdfToolCard("crop_pdf", R.string.tools_card_crop_pdf, Icons.Default.CropFree, TileTone.Sky, label = R.string.tools_tile_crop_pdf)
        ),
        subtitle = R.string.tools_subtitle_organise
    ),
    ToolSection(
        "edit", R.string.tools_section_edit_sign, listOf(
            PdfToolCard("edit_pdf", R.string.tools_card_edit_pdf, Icons.Default.EditNote, TileTone.Indigo, label = R.string.tools_ux3_label_edit_pdf),
            PdfToolCard("sign", R.string.tools_card_sign, Icons.Default.Draw, TileTone.Violet),
            PdfToolCard("annotate", R.string.tools_card_annotate, Icons.Default.BorderColor, TileTone.Amber, label = R.string.tools_ux3_label_annotate),
            PdfToolCard("fill", R.string.tools_card_fill, Icons.AutoMirrored.Filled.FactCheck, TileTone.Violet),
            PdfToolCard(STAMP_WATERMARK_ID, R.string.tools_card_stamp_watermark, Icons.Default.AddPhotoAlternate, TileTone.Coral, label = R.string.tools_tile_stamp_watermark),
            PdfToolCard("fill_scan", R.string.tools_card_fill_scan, Icons.Default.DocumentScanner, TileTone.Teal, label = R.string.tools_tile_fill_scan),
            PdfToolCard("page_numbers", R.string.tools_card_page_numbers, Icons.Default.FormatListNumbered, TileTone.Sky, label = R.string.tools_tile_page_numbers),
            PdfToolCard("header_footer", R.string.tools_card_header_footer, Icons.Default.VerticalAlignTop, TileTone.Slate, label = R.string.tools_tile_header_footer),
            PdfToolCard("redact", R.string.tools_card_redact, Icons.Default.VisibilityOff, TileTone.Rose, label = R.string.tools_tile_redact),
            PdfToolCard("redact_box", R.string.tools_card_redact_box, Icons.Default.HighlightAlt, TileTone.Rose, label = R.string.tools_tile_redact_box)
        ),
        subtitle = R.string.tools_subtitle_edit
    ),
    ToolSection(
        "optimise", R.string.tools_section_optimise, listOf(
            PdfToolCard("compress", R.string.tools_card_compress, Icons.Default.Compress, TileTone.Amber),
            PdfToolCard("ocr", R.string.tools_card_ocr, Icons.Default.FindInPage, TileTone.Teal, label = R.string.tools_ux3_label_ocr),
            PdfToolCard("straighten", R.string.tools_card_straighten, Icons.Default.Straighten, TileTone.Sky, label = R.string.tools_tile_straighten),
            PdfToolCard("greyscale", R.string.tools_card_greyscale, Icons.Default.Contrast, TileTone.Slate, label = R.string.tools_tile_greyscale),
            PdfToolCard("invert_pdf", R.string.tools_card_invert_pdf, Icons.Default.InvertColors, TileTone.Slate, label = R.string.tools_tile_invert_pdf),
            PdfToolCard("flatten", R.string.tools_card_flatten, Icons.Default.Layers, TileTone.Violet, label = R.string.tools_tile_flatten),
            PdfToolCard("repair", R.string.tools_card_repair, Icons.Default.Build, TileTone.Amber),
            PdfToolCard("batch", R.string.tools_card_batch, Icons.Default.DynamicFeed, TileTone.Teal, label = R.string.tools_tile_batch)
        ),
        subtitle = R.string.tools_subtitle_optimise
    ),
    ToolSection(
        "convert", R.string.tools_section_convert, listOf(
            PdfToolCard(CONVERT_TO_PDF_ID, R.string.tools_card_convert_pdf, Icons.Default.PictureAsPdf, TileTone.Coral),
            PdfToolCard("img2pdf", R.string.tools_images_to_pdf, Icons.Default.Image, TileTone.Coral),
            PdfToolCard("office", R.string.tools_card_office, Icons.Default.FilePresent, TileTone.Sky, label = R.string.tools_tile_office),
            PdfToolCard("pdf2img", R.string.tools_card_pdf2img, Icons.Default.PhotoLibrary, TileTone.Coral),
            PdfToolCard("pdf2text", R.string.tools_card_pdf2text, Icons.AutoMirrored.Filled.Article, TileTone.Teal, label = R.string.tools_ux3_label_pdf2text),
            PdfToolCard("pdf2excel", R.string.tools_card_pdf2excel, Icons.Default.TableChart, TileTone.Teal, beta = true),
            PdfToolCard("extract_images", R.string.tools_card_extract_images, Icons.Default.Collections, TileTone.Coral),
            PdfToolCard("pdfa", R.string.tools_card_pdfa, Icons.Default.Archive, TileTone.Slate, label = R.string.tools_tile_pdfa),
            PdfToolCard(TRANSLATE_ID, R.string.tools_card_translate, Icons.Default.Translate, TileTone.Violet, label = R.string.doc_translate),
            PdfToolCard(QR_GENERATOR_ID, R.string.qr_generator_title, Icons.Default.QrCode2, TileTone.Slate, label = R.string.scan_qr_code)
        ),
        subtitle = R.string.tools_subtitle_convert
    ),
    ToolSection(
        "secure", R.string.tools_section_secure, listOf(
            PdfToolCard("protect", R.string.tools_card_protect, Icons.Default.Lock, TileTone.Rose),
            PdfToolCard("unlock", R.string.tools_card_unlock, Icons.Default.LockOpen, TileTone.Rose),
            PdfToolCard("pdf_info", R.string.tools_card_pdf_info, Icons.Default.Info, TileTone.Slate, label = R.string.tools_tile_pdf_info),
            PdfToolCard("sanitise", R.string.tools_card_sanitise, Icons.Default.CleaningServices, TileTone.Teal, label = R.string.tools_tile_sanitise)
        ),
        subtitle = R.string.tools_subtitle_secure
    ),
    ToolSection(
        "image", R.string.tools_section_image, listOf(
            PdfToolCard("crop_img", R.string.tools_card_crop_img, Icons.Default.Crop, TileTone.Coral, label = R.string.tools_tile_crop_img),
            PdfToolCard("compress_img", R.string.tools_card_compress_img, Icons.Default.PhotoSizeSelectSmall, TileTone.Amber, label = R.string.tools_tile_compress_img),
            PdfToolCard("convert_img", R.string.tools_card_convert_img, Icons.Default.SyncAlt, TileTone.Teal, label = R.string.tools_tile_convert_img),
            PdfToolCard("resize_img", R.string.tools_card_resize_img, Icons.Default.AspectRatio, TileTone.Sky, label = R.string.tools_ux3_label_resize),
            PdfToolCard("enhance_img", R.string.tools_card_enhance_img, Icons.Default.AutoFixHigh, TileTone.Teal, label = R.string.tools_ux3_label_enhance),
            PdfToolCard(PASSPORT_ID, R.string.tools_card_passport, Icons.Default.Portrait, TileTone.Coral, label = R.string.tools_passport_size_passport),
            PdfToolCard("img2text", R.string.tools_card_img2text, Icons.AutoMirrored.Filled.TextSnippet, TileTone.Violet, label = R.string.tools_tile_img2text)
        )
    )
)

/** One photo, 6, 9, 12 or 24 times on a sheet to print (F993). */
internal const val PASSPORT_ID = "passport_photo"

internal val VIEWER_TOOL = PdfToolCard("viewer", R.string.tools_card_viewer, Icons.Default.Visibility, TileTone.Slate)

/** Every tool, for the "Use with a tool" menu on a recent PDF. */
internal val PDF_TOOLS = TOOL_SECTIONS.filter { it.id != IMAGE_SECTION_ID }.flatMap { it.tools }.filter { it.id != QR_GENERATOR_ID } + VIEWER_TOOL

/** Every tile, the image tools included: what a failed run or a finished file can be sent back into. */
internal val ALL_TOOLS = TOOL_SECTIONS.flatMap { it.tools } + VIEWER_TOOL

/** The merged "Add stamp or watermark" tool (it replaced Add image or stamp and Watermark PDF). */
internal const val STAMP_WATERMARK_ID = "stamp_watermark"

/** The two halves of [STAMP_WATERMARK_ID]: a mark placed on chosen pages one by one, or one mark on every page. */
internal enum class StampMode { ON_PAGE, EVERY_PAGE }

/** The ids the two old tools had. They still resolve (recent and pinned tools, deep links, the viewer's menu) to the merged tool. */
internal val LEGACY_STAMP_IDS: Map<String, StampMode> = mapOf("add_image" to StampMode.ON_PAGE, "watermark" to StampMode.EVERY_PAGE)

/** [id] as the catalogue knows it: an old Add image or Watermark id becomes [STAMP_WATERMARK_ID]; any other id is unchanged. */
internal fun canonicalToolId(id: String): String = if (id in LEGACY_STAMP_IDS) STAMP_WATERMARK_ID else id

/** The mode an old tool id stands for, or null for any other id. */
internal fun stampModeForLegacyId(id: String): StampMode? = LEGACY_STAMP_IDS[id]
