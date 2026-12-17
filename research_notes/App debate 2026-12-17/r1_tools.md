# R1 PDF tools: correctness and output quality (read-only review, commit befe8602)

Method: code reading of the engines (PdfToolsEngine, PdfCropRedactTools, CompressPdfEngine, PdfCleanupTools, PdfFormEngine,
PdfOcrEngine, PdfToTextEngine, DocxExporter, OcrEngine, TranslationEngine/Feature, PdfLayoutTools, SignPdfEngine, PdfSecurity,
PdfRepairEngine, PdfStructureCarry) and grep of app/src/test. Nothing was run on a device; the cloud container has no phone.
"Verified" = the quoted code does what is said. "Inferred" = depends on library or viewer behaviour not run here.
Competitor comparisons come from general knowledge, not fetched docs (the iLovePDF help URL returned 404), except the ML Kit
Translate language list, which was fetched from developers.google.com/ml-kit.

Overall: this code base is unusually well hardened (fail-closed redaction with read-back verification, scratch-file loading,
size caps, deleteIfFails, cancellation checks, 137 test files in imaging/). The findings below are what is left.

## Findings (ranked)

| # | Sev | Tool | Where | Status |
|---|-----|------|-------|--------|
| 1 | P1 | PDF to text / Word / Excel, Redact, Translate, Make searchable | PdfToTextEngine.kt:90-130; ConvertToolChecks.kt:79-81 | verified (no test) |
| 2 | P1 | OCR, Make searchable, PDF to Word | OcrEngine.kt:41-47; Models.kt:118-124 | verified |
| 3 | P1 | Fill forms (Indian-script values) | PdfFormEngine.kt:135,147 | verified code, viewer behaviour inferred |
| 4 | P2 | Compress (scans with no text layer) | CompressPdfEngine.kt:113,167,353 | verified |
| 5 | P2 | Greyscale, Invert | PdfCleanupTools.kt:271-310,377-415 | verified (disclosed in batch string only) |
| 6 | P2 | Redact (text) | PdfCropRedactTools.kt:1070-1083 vs 1010 | verified |
| 7 | P2 | PDF to Word | DocxExporter.kt:27-40, 77 | verified (Indian-script size inferred) |
| 8 | P2 | Translate | TranslationEngine.kt:11-18; DocumentScreen.kt:~960; MlKitTranslator.kt | verified |
| 9 | P2 | Split / Extract / Organise | PdfToolsEngine.kt:729 | inferred |
| 10 | P2 | Compress (raster path) | CompressPdfEngine.kt:343-365 | verified |
| 11 | P3 | Page numbers | PdfToolModels.kt:215 | verified |
| 12 | P3 | Merge/Split/Extract metadata | PdfToolsEngine.kt:146-212 | verified |
| 13 | P3 | Redact verify | PdfCropRedactTools.kt:931 | verified |
| 14 | P3 | Blank pages | BlankPage.kt | inferred |
| 15 | P3 | PDF/A | PdfAExportTools.kt (header) | verified, honest in UI |
| 16 | P3 | Protect | PdfSecurity.kt:22-48 | inferred |

### 1. P1: PDFs in legacy Indian fonts are read as garbage, and OCR is skipped
`readPagesDetailed` (PdfToTextEngine.kt:90-130) and `PageTextRules.needsOcr` (ConvertToolChecks.kt:79-81) decide "has text" purely by
counting non-whitespace characters from PDFTextStripper. Government and older Indian PDFs set in Kruti Dev, Chanakya,
Shusha (Devanagari), Bamini/TSCII (Tamil), Anu (Telugu) or Nudi (Kannada) have no usable ToUnicode map. PDFBox returns Latin
or private-use characters or U+FFFD, all counted as "visible", so the page is "text layer" and:
- PDF to text/Word/Excel exports gibberish;
- Make searchable says "already has text" and does nothing (PdfOcrEngine.kt:60-65);
- Redact (text) never matches the real words, and says "no matches" (or worse, a partial hit) while the words are on the page;
- Translate gets junk.
Tests: none (grep for kruti, legacy, FFFD, private use in main/test finds nothing relevant).
Fix (M): add a "text layer looks wrong" check per page (share of U+FFFD, U+E000-F8FF, C1/Latin-1 supplement letters with no
spaces, or fonts with no ToUnicode and non-standard encoding; for Devanagari-script docs, a dictionary-free test such as
"ratio of ASCII punctuation inside words > x"). Treat such pages as needing OCR in both the survey and the engines, and tell the
user "this PDF's text cannot be read; reading it as a picture instead". Competitors: Acrobat mobile and iLovePDF OCR do the
same by rasterising; Xodo has the same bug.

### 2. P1: no OCR for Tamil, Telugu, Kannada, Malayalam, Bengali, Gujarati, Punjabi, Odia (and the picker does not say so)
`OcrScript` offers only LATIN, DEVANAGARI, CHINESE, JAPANESE, KOREAN (Models.kt:118-124), the five ML Kit recognisers
(OcrEngine.kt:41-47). The app ships Hindi, Kannada, Malayalam, Tamil and Telugu UI, but a Tamil, Telugu, Kannada or Malayalam
page can only be read with Latin (garbage, or nothing). Make searchable can then report "made searchable" with junk invisible text
(PdfOcrEngine.kt:92-97 counts any word written). `OcrLanguageTiers.measured` is empty (OcrLanguageTier.kt), so the picker shows no
warning at all. Test: none for the message.
Fix (S): in the picker and on every OCR/PDF-to-Word entry, state that those scripts are not supported and that Latin/Devanagari will
not read them; do not report success when a page yields words of the wrong script (e.g. text recognised is under N%
letters of the selected script). Fix (L, optional): Tesseract tessdata for ta/te/kn/ml as an on-demand module (about 10-15 MB each).

### 3. P1: forms filled in an Indian script look empty in most viewers, and Flatten is refused
PdfFormEngine.fill (lines 104-147): when the form font has no glyph (PDFBox raises IllegalArgumentException), the value is stored and
`needAppearances = true` is set; with "flatten" the whole save is refused (tools_form_err_flatten_font). Android's PdfRenderer, which
the app's own viewer, thumbnails, share previews and most phone viewers use, does not regenerate appearances (the code itself says so:
PdfToolsEngine.kt:858 "Android's renderer draws no form values"). So a Hindi/Tamil name typed into a government form is saved but
shows blank in the preview and in WhatsApp/DigiLocker-type viewers (inferred for those viewers). Tests: stored-value tests exist
(EditingToolsAuditFixesTest:49-60); no render test.
Fix (M): when the form font lacks the glyphs, draw the value as a PdfTextImage picture (as Watermark and Header/Footer already do)
clipped to the widget rectangle in the page content, keep the /V string, and allow Flatten. Acrobat embeds a system font, so it never
shows this.

### 4. P2: Compress turns a scan with no text layer into a 65-122 dpi picture
When the PDF has no text layer (`hasSearchableText == false`, CompressPdfEngine.kt:113) every preset goes to `rasterCompressPdf`
(line 167), which redraws each page at `targetScale * 2` pixels per point (line 353): HIGH 1.7 (122 dpi), BALANCED 1.3 (94 dpi),
MAXIMUM 0.9 (65 dpi), regardless of the scan's own resolution (a 300 dpi scan of A4 is about 4.2 px/pt). "High Quality: slight
compression, preserves fine detail" is therefore a 2.5x linear downsample. An OCR'd copy of the same scan takes the image path
(scale 0.85 of the native pixels, about 255 dpi). iLovePDF "recommended" and Acrobat "Reduce file size" keep about 144-150 dpi
images and Acrobat leaves already small images alone. Test: CompressPdfEngineTest covers sizes and the
no-growth rule, not legibility at BALANCED. Fix (S-M): for pages that are one full-page picture use `recompressEmbeddedImages`
semantics (scale relative to native pixels, floor at about 150 dpi effective, keep the original when no gain), and use the raster path only
for vector pages that need it.

### 5. P2: Greyscale and Invert rasterise every page at 150 dpi and drop the text layer
`writeGreyscale` / `writeInvertedColors` (PdfCleanupTools.kt:271, 377) redraw all pages as JPEG q82 at 150 dpi. A 300 dpi scan is
halved in resolution, an OCR text layer (from Make searchable) is lost, vector text becomes pixels. The warning exists only in the
Batch summary string ("the text can no longer be selected"); the single-tool hint should say it too, and the tool should not throw away
the OCR layer. Tests: PdfCleanupToolsTest checks output pixels only. Fix (M): for image-only pages, convert the embedded image to
grey at native resolution and keep the page content (and the invisible text); for text/vector pages keep the pixel route or
rewrite colour operators. Competitors: Acrobat Preflight and iLovePDF keep text.

### 6. P2: Redact (text) draws the page without annotations and form values
`redactBoxes` renders from a flattened copy (PdfCropRedactTools.kt:1010) because the renderer draws no annotations; `redact`
(text, line 1070-1083) does not. A page with a match is replaced by a picture drawn from the unflattened original, so
unrelated stamps, highlights, filled form values, signatures stamped as annotations on that page silently vanish from the
result (safe, but wrong output). Test: RedactAndNupCountsTest and PdfCropRedactToolsTest cover matches and leaks, not annotations on
matched pages. Fix (S): reuse `needsFlatten` / `renderableCopy` exactly as redactBoxes does.

### 7. P2: PDF to Word is plain text, one paragraph per line
DocxExporter.documentXml (lines 27-40) writes each extracted line as its own paragraph: no reflow (hard breaks mid-sentence),
no images, tables, bold or headings; "[No text recognised on page N]" is hard-coded English inside the document. STYLES (line 77)
sets `w:sz` but no `w:szCs` and no `w:lang`, so complex-script runs (Devanagari, Tamil...) may open at Word's complex-script
default size (inferred, needs a check in Word). Tests: DocxExporterTest checks XML escaping and structure only. Compared with
iLovePDF/Acrobat (layout-preserving) this is the weakest conversion. Fix (S): add `w:szCs`, `w:lang w:bidi/hi-IN` and a
Nirmala UI/Mangal `w:cs` font, localise the empty-page note; (M-L) join wrapped lines using the per-word geometry that
`WordPositionStripper` already returns, and place page images when OCR pages have no text.

### 8. P2: Translate
- Only six targets (English, Hindi, Arabic, French, Spanish, German; TranslationEngine.kt:11-18), with English labels, although
  ML Kit Translate supports Tamil, Telugu, Kannada, Bengali, Gujarati, Marathi and Urdu (checked on the ML Kit language page).
  Malayalam, Punjabi and Odia are not supported by ML Kit at all, as target or source. Fix (S): add the seven.
- The source language is detected once from the first 12,000 characters (MlKitTranslator.kt) and the whole text is translated as that
  language: a bilingual Hindi/English document is garbled. MAX_CHUNK is 30,000 characters per call; ML Kit is built for short
  strings (inferred: quality and latency fall). Fix (M): translate per line or paragraph, identify the language per block.
- DocumentScreen.kt (the `catch (error: Exception)` in startTranslation) turns every failure, including the specific
  UserFacingExceptions (language not supported, unknown language), into one generic toast. Fix (S).
- Output is text only (no translated PDF). Tests: TranslationEngine has only chunking tests.

### 9. P2 (inferred): Split/Extract may copy a whole shared resource dictionary into every part
`addImportedPage` (PdfToolsEngine.kt:729) does `page.resources = page.resources`, which materialises inherited
resources. PDFs whose producers keep one /Resources on the /Pages root (some report, ERP and older print-to-PDF tools) then
carry every image and font of the document into each one-page split part, so "Split into single pages" can create N files each almost
as large as the original. Redact already solves this with `cleanResources` (PdfCropRedactTools.kt:844), but Split, Extract and
Organise do not use it. No test builds such a file. Not reproduced here. Fix (S-M): apply `cleanResources` (used XObjects, and
fonts) when the resources came from an ancestor node.

### 10. P2: Compress on a custom target can rasterise a text PDF
With a custom target size, text PDFs may be rebuilt from pictures (`rasterTextPages = true`, CompressPdfEngine.kt:131-160): the
result has no text layer, and, because `rasterCompressPdf` does not flatten (no `renderableCopy`), form values and annotations
are also lost. The result card reports `isSearchablePreserved`; confirm the UI says "text will be lost" before running. Fix (S): flatten first.

### 11. P3: page numbers are English
"Page N of M" is a fixed English string (PdfToolModels.kt:215); the font is Helvetica/Times/Courier so a Hindi or Tamil label cannot be
offered. Fix (S): localised label drawn through PdfTextImage.

### 12. P3: Merge, Split, Extract, Organise drop the document information
New documents are built with `PDDocument()` and only outlines (and forms for Merge/Extract/Organise) are carried, so Title, Author,
Subject, page labels and XMP are lost. Compress already does `carryStructure` for Title/Author/Subject/Keywords. Fix (S): reuse it.

### 13. P3: redaction read-back only checks ASCII terms of 3+ characters
`verifyRedacted` (PdfCropRedactTools.kt:931) needs ASCII terms of 3+ letters; a Hindi/Tamil term or a Devanagari-digit number is
not scanned in the written file. The redacted pages are pictures and the file is rebuilt, so the real risk is low, but the
"fail closed" check does not apply to Indian-script terms. Also, text redaction only finds what PDFBox extracts, which ties into #1.
Fix (S): also scan UTF-16BE hex strings and ToUnicode CMaps for non-ASCII terms.

### 14. P3 (inferred): blank page detection on small marks
Pages are judged at 240 px on the long side with at most 0.06% ink pixels (BlankPage.kt), about 24 pixels on an A4 page, so a
scan with only a small signature or a faint pencil note could be listed as blank. The user confirms before pages are removed.
Fix (S): also test at 480 px and require a connected-component size.

### 15. P3: PDF/A
Honest: "made for PDF/A-2b, not validated" (strings_tools_new.xml:591). Not checked with veraPDF. Fix (S): run veraPDF on 5 outputs
(image-only scan, Word export, form, CMYK) on a desktop and record the result; until then keep the wording. Any page with a
non-embedded font other than Helvetica/Arial becomes a 200 dpi picture, so text is lost.

### 16. P3 (inferred): Protect with a non-Latin password
AES-256 is tried first (PdfSecurity.kt:25-45); only on failure does it fall back to AES-128, where a Hindi/Tamil password
is truncated to Latin-1 and cannot be typed back in Acrobat. Fix (S): refuse non-ASCII passwords when the fallback is used.

## Checked and found sound (no action)
- Redaction (text and areas): matched pages are rasterised with black boxes burned into pixels; other pages copied with
  unused XObjects dropped, bookmarks, metadata, XMP, forms and JS removed; links to redacted pages retargeted; output read back.
  Cancel and error delete the output file. Tests exist (PdfCropRedactToolsTest, RedactAndNupCountsTest).
- Crop: sets crop box only and the UI says so (edit_crop_not_redaction).
- Merge/Split/Extract/Rotate/Organise: bookmarks and forms carried, links to dropped pages cut, partial outputs removed,
  scratch-file loading with an 8x cap, 1 GB input cap.
- Compress image pass keeps soft masks (CompressJpegPhotoTest:116-121), keeps CCITT/JBIG2 when JPEG would be larger, never returns a bigger file.
- Unlock, Protect, Sign (warns about digital signatures), Repair (decides rewrite vs pictures), N-up (flattens first), Header/footer,
  Watermark (labelled so Remove can find it, non-Latin as picture), QR (UTF-8 hint), image tools (alpha flattened for JPEG, GPS stripped).
- Compare reads text only and tells the user to run Make searchable on scans.

## Test coverage map (grep app/src/test)
Present: merge (MergeInterleaveTest, MergePasswordTest), split (SplitPlansTest, SplitLinksTest, SplitNamesLocaleTest), compress
(CompressPdfEngineTest, CompressJpegPhotoTest), protect (PdfSecurityProtectFailureTest), sign (SignPdfEngineTest, SignGeometryTest),
forms (FormFieldRulesTest, EditingToolsAuditFixesTest), redact, edit text (PdfTextEditor*Test), annotate, watermark
(WatermarkGeometryTest, WatermarkUnicodeTest), page numbers, header/footer (PdfLayoutToolsTest), greyscale/invert/flatten
(PdfCleanupToolsTest), repair, N-up, PDF/A (PdfAExportToolsTest), PDF to text/Excel, make searchable (MakeSearchableEndToEndTest),
compare, batch, blank pages, QR, image tools.
Missing: legacy-font text (#1), unsupported OCR scripts message (#2), Indian-script form render (#3), compress legibility on
a scan (#4), annotation survival on text-redacted pages (#6), shared-resource splits (#9), translate error mapping (#8).
