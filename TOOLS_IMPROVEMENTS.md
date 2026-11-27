# PDF & Image Tools: improvements left to do

Last updated: 2026-11-27 (F295 upgraded `ImagesToPdfEditor` with non-destructive `unstyled` crops/rotations, per-photo live `FilterStrip`, per-sheet `"Use <Filter> on all pages"`, and top-bar `"Use Auto Clean on all pages"`; added an Add PDFs empty state in `MergeEditor`; fixed premature Custom page-range error state in `WatermarkEditor`; and confirmed `R28` export size estimates already live in `SharePdfSheet`). Earlier: 2026-11-10 (F107, F104, F103; F135/F136 CI green). When an item is done, move it to `AUDIT_FINDINGS.md` (Fixed, with its F id and commit) and delete it here.
Last updated: 2026-11-10 (items 5 to 7 built as F135 and F136, CI green, not on a device: see R44). Collected after F48 to F50 (Images to PDF on white, Merge password prompt, first-launch
permissions). Nothing here is started. When an item is done, move it to `AUDIT_FINDINGS.md` (Fixed, with its F id and
commit) and delete it here.

Suggested order: items 1 to 3 together (one change, mostly reuse of the F49 Merge work), then item 4 as the first new tool.

## Fixes to existing tools

Item 1 (every tool asks for a protected PDF's password) was built as F155 (pushed as F148), 2026-11-12.

## New tools (reuse existing code)

### 4. Page numbers and watermark for any PDF (Fixed in F107)
Implemented in F107 (`page_numbers` and `watermark` in `PdfToolsEngine`, `PdfToolsViewModel`, and `PdfToolsScreen`):
stamps custom text watermark diagonally at 45° or horizontally at 0° with colour chips, opacity, and font size sliders;
and stamps page numbers in 5 positions ("Page 1 of N", "1 / N", "- 1 -", "1") with option to skip cover page.

### 5. Sign PDF (P2)
Reuse the signature pad and placement step from the document editor (F25) on pages rendered from any PDF; stamp the
signature image with PDFBox at the chosen spot.

### 6. PDF to Word or text (P3 - Text extraction fixed in F107)
Text recognition (`OcrEngine`, `PdfOcrEngine`) and the Word export (`DocxExporter`) exist for scans. In F107, added `pdf2text` tool extracting text layer to `.txt` files with word and page counts. PDF to Word (`.docx`) remains for full multi-format export.

### 7. Insert pages in Organise (P3)
Add a blank page or pages from another PDF at a chosen position in the Organise sheet (`organizePages` takes
`PageSpec`s; extend it with an inserted-page source).

## Added 2026-11-18 (F172)

Crop PDF pages (auto-trim or margins, crop box only) and Redact text (words blacked out, matched pages rasterised) are
in the Edit section; Protect and Unlock no longer reopen the finished file to count pages. N-up (2 or 4 pages per
sheet, vector-preserving) and Header and footer ({page}/{total} placeholders, any script via picture text) followed as
F173. Redact by drawing boxes followed as F174 (`RedactBoxesEditor`, reusing F172's redaction writer). Still missing
against the leading apps: compare two PDFs.

## Added 2026-11-27 (F295)

`ImagesToPdfEditor` now tracks `OrderedImage.unstyled` alongside `OrderedImage.filter` (`OrderedImageListSaver` `chunked(7)`) so geometry crops/rotations remain non-destructive, exposes a live `FilterStrip` and `"Use <Filter> on all pages"` inside scrollable `PageActionsSheet` (`PageGrid.kt`), and adds `"Use Auto Clean on all pages"` to the overflow menu (`applyFilterAll`). `MergeEditor` shows a centred empty state with an Add PDFs action when empty, and `WatermarkEditor` avoids flagging an empty newly chosen `"Custom"` range as invalid before input.

## Open items in `AUDIT_FINDINGS.md` that touch the tools

- **R28 (done in `DocumentScreen` `SharePdfSheet`):** per-preset estimated PDF sizes (`pdfSizeEstimates`) are now computed before sharing.
- **R7, R96:** PDF and Image tools UI flows (`ImagesToPdfEditor` filters, `MergeEditor`, `WatermarkEditor`) are still pending live verification on a physical device; `ScreenScreenshotTest` does not render the Tools screen or its dialogs.

## Device checks still owed for the latest tool work

- **F48:** a transparent PNG (logo, signature, screenshot) through Images to PDF comes out on white; a rotated phone
  photo is upright; Cancel works part-way.
- **F49:** Merge with one and with two password-protected PDFs; wrong password asks again; the merged file opens
  without a password; the background notice when you switch apps.
- **F50:** fresh install: launch animation, language, welcome, permission page; Allow, Not now and Back; Android 12
  (camera only) and Android 13+.
