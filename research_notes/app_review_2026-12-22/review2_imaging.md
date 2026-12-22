# Review 2: imaging internals, ocr, intelligence, work

Read-only review, 2026-12-22. Nothing was built or run; every finding is from reading the code. Paths are under
`app/src/main/java/com/example/scanpro/`. Findings of the 2026-12-19 review are not repeated; each item below was
checked against `AUDIT_FINDINGS.md` (no match found).

**Totals: 0 Blocker, 3 Major, 6 Minor.** No crash, use-after-release, double release or shared-`Mat` race was found
in what was read: the native code releases in `finally`, the detector's shared kernels are read-only and its scratch
buffer is a `ThreadLocal`.

## Coverage

- Read fully: `imaging/ImageProcessor.kt` (except annotation drawing, lines 984-1110), `CropMapping.kt`,
  `PdfExporter.kt`, `BilevelPdfImage.kt`, `InkRemoval.kt` (from line 40), `ThumbnailStore.kt`, `AddScanEngine.kt`,
  `OriginalPdfReplace.kt`, `PdfStraightenTools.kt`, `PdfOcrEngine.kt`, `OcrEngine.kt`, `SmartTitle.kt`, `ScanTitle.kt`,
  `BlankPage.kt`, `DuplicatePages.kt`, `SensitiveDataFinder.kt`; `intelligence/TextDates.kt`, `ReceiptFields.kt`,
  `DocumentIntelligenceEngine.kt`, `BusinessCardParser.kt`; `ocr/OcrLanguageTier.kt`; `work/DateReminders.kt`,
  `ImportScanWorker.kt`, `KeptScans.kt`, `ScanTextWorker.kt` (worker part).
- Read in part: `imaging/MatFilters.kt` (entry points, B&W, Sauvola, shadows, fingers, fill, colour matrix,
  whiteboard: about 60 %), `CompressPdfEngine.kt` (image and raster passes, lines 271-410, 656-693),
  `PdfToolsEngine.kt` (Images to PDF, PDF to images, temp copy: lines 515-683, 1363-1390), `CurvedPage.kt`
  (lines 100-220), `scanner/DocumentEdgeDetector.kt` (entry points, map building, contour search, corner
  extraction, ML candidates: about 25 %), `work/CacheCleaner.kt` (prefix list and sweep rules).
- Only grepped (function lists, shared state, release patterns): `imaging/AutoEnhance.kt`, `ImageToolsEngine.kt`,
  `scanner/OpenCvDocumentAnalyzer.kt`.
- Not read: `CurveDetector.kt`, `PdfTextLayer.kt`, `InvisiblePdfTextLayer.kt`, `PdfToTextEngine.kt`, `BatchTools.kt`,
  `InsertPagesEngine.kt`, `PageFingerprint.kt`, `WhiteboardLook.kt`, `ocr/OcrScoring.kt`, `ocr/OcrBenchReport.kt`,
  `intelligence/Translation*.kt`, `OcrLayout.kt`, `work/CleanupWorker.kt`, `ScheduledBackupWorker.kt`,
  `GoogleScanStaging.kt`, `BackgroundStopNotice.kt`, `HydrationReminders.kt`, and the PDF tool engines not named
  above (Annotate, Cleanup, CropRedact, Sanitise, PdfA, Compare, Stamp, FillScan, Layout, OfficeToHtml).
  No finding there means "not looked at", not "clean".

## Major

### M1. A long or wide page is squashed when saved, and the preview does not show it
- `imaging/ImageProcessor.kt:900-901` (`perspectiveCrop`): `outputWidth ... coerceIn(64, 5000)`,
  `outputHeight ... coerceIn(64, 7000)`. Each side is capped on its own, so the shape changes when one cap applies.
- The caps are older than S4. Since S4, `decodePageArea` (line 519, `longestSideAllowed`) hands the crop a strip
  longer than those caps: with an HD photo (`renderLimit` 4600) a receipt outlined at 1440 x 8160 px is decoded at
  full size (limit 8160), then written 7000 px tall at the same width: 14 % shorter. The same receipt lying sideways
  is capped at 5000 px wide: 39 % narrower. A page about 3:1 wide (decoded about 6900 px) loses 27 % of its width.
  An imported long picture (a 1080 x 9000 screenshot with a crop outline) is cut from 9000 to 7000 px tall.
- The previews never reach the caps (`prepareWarpedPreviewBase` and `filterPreviews` shrink to at most 2 x 1400 px
  before the crop), so the page the person approved has the right shape and the saved page and PDF do not.
- Not affected: 12 MP photos (long side 4000 px), pages up to about 2:1, uncropped pages.
- Fix: scale both sides by one factor, `min(1, 5000 / width, 7000 / height)` (or one cap on the long side, e.g.
  `MAX_LONG_SIDE`), and add a test with a 1400 x 8200 source and a full-height quad that asserts the output's aspect.

### M2. An ID card can be named with a birth date or a person's name
- `imaging/SmartTitle.kt:32-40` names an identity document by type only, but only when
  `DocumentIntelligenceEngine.classify` says `IDENTITY`, and that needs one of seven English phrases
  (`intelligence/DocumentIntelligenceEngine.kt:137`: passport, date of birth, nationality, identity, aadhaar,
  driving licence, driver license).
- The front of an Aadhaar card read with the Latin model has none of them ("Government of India", the name,
  "DOB: 15/08/1990", "MALE", the number; the word Aadhaar is printed in Hindi). The kind is then `GENERAL`, and
  `SmartTitle.fromOcr` builds "first name-like line + first date": "Government of India – 15-08-1990", or the holder's
  name when that line is read first. The same holds for any card that prints "DOB" and no keyword.
- `data/DocumentImporter.kt:171` calls it whatever the scan mode, so this also happens in ID card mode. The title is
  shown in the library and becomes the shared file's name.
- Fix: in ID card mode never use the text for the title (type or mode name only); and widen the identity test
  (`dob`, `d.o.b`, `government of india`, `uidai`, `election commission`, `permanent account number`, an Aadhaar
  number that passes `SensitiveDataFinder.verhoeffValid`, a PAN pattern). Never put a date in a title unless the kind
  is a receipt, invoice or letter.

### M3. The "total" shown after a scan can be a tax, saving or quantity line
- `intelligence/DocumentIntelligenceEngine.kt:176-180` (`total`): takes the last line containing "total",
  "amount due" or "balance due", excluding only "sub total", and the first amount on it.
- Receipts often print lines after the real total: "Total Savings ₹50.00", "Total GST 180.00", "Total Tax",
  "Total Discount". The last of those wins. `ReceiptParser` already excludes them (`notTheTotal`,
  `intelligence/ReceiptFields.kt:101`), but this function does not use it.
- Where it shows: the "Scan saved" sheet's bill highlight (`feature/document/DocumentScreenParts.kt:656`), the
  document summary (`structuredSummary`, line 301), the assistant's answer to "total" (line 91) and the invoice name
  suggestion "Invoice · shop · amount" (line 221). The expense export uses `ReceiptParser`, so the same receipt can
  show one total in the sheet and another in the spreadsheet.
- Fix: make `total()` return `ReceiptParser.parse(text).totalText` (one rule for both), or at least apply
  `notTheTotal` and take the last amount on the line.

## Minor

### m1. A filter in Images to PDF mirrors a front-camera or mirrored photo
- `imaging/ImageProcessor.kt:214-217` (`applyFilterToFile`): turns the picture by `ExifInterface.rotationDegrees`
  only. EXIF orientations 2, 4, 5 and 7 also mirror; `uprightMatrix` (line 701) handles that and is what the
  unfiltered path uses (`PdfExporter.decodePicture`).
- Callers: `feature/tools/image/ImagesToPdfEditor.kt:268, 316`, on pictures that are not baked upright first
  (`bakeMirroredOrientation` runs only for scans and imports).
- User effect: the picture looks right with Original; choosing any filter writes it mirrored (text backwards).
- Fix: replace the rotation with `uprightMatrix(source.absolutePath)?.let { m -> bitmap = bitmap.then { transform(it, m) } }`.

### m2. European thousands without decimals are read as the last three digits
- `intelligence/ReceiptFields.kt:105` (`number`) and `amountIn` (lines 143-146): "Total 1.234 €" gives the tokens
  "1" and "234" (the dot form is only accepted with ",dd" after it), no token has a decimal, so the last one is
  taken: 234 instead of 1234. "Grand Total 12.500" gives 500.
- User effect: a wrong amount in the expense export and the receipt name suggestion, with a currency beside it.
- Fix: accept `\d{1,3}(?:\.\d{3})+` (no decimals) as a grouped whole number when the currency is EUR or the line has
  no other decimal; otherwise return no total rather than a part of one.

### m3. Numeric dates are always read day first, also on a US-dollar receipt
- `intelligence/TextDates.kt:101-104`: "03/04/2026" is 3 April whenever both parts are 12 or less. The comment
  records this as a choice, but nothing tells the person, and `ReceiptParser` already knows the currency.
- Where it shows: the expense export's date column (`feature/library/ExpenseExport.kt:79`) and the "Remind me"
  chip (`feature/document/ScanSavedSheet.kt:215`), which can offer a reminder a month or more off.
- Fix: read month first when the text's currency is USD (or the phone's locale is en-US) and both orders are valid;
  or mark the date ambiguous and leave the reminder chip out for it.

### m4. A filter step that fails leaves its full-size native image unreleased before the half-size retry
- `imaging/MatFilters.kt:1068-1072` (`Mat.then`) releases the input only when the step returns;
  `imaging/ImageProcessor.kt:268-278` (`applyLook`) releases only the result. When a step throws (`CvException` on a
  failed allocation), the page's `Mat` (up to 4600 px, about 60 MB) stays allocated until a finaliser runs.
  `InkRemoval.mask` (`imaging/InkRemoval.kt:42`) likewise leaves `out` on a throw.
- `renderPage` (line 104) then retries at half size straight away, with that memory still held, on exactly the
  phones where the first try ran out. The page is more likely to fail to save than it needs to be.
- Fix: in `applyLook` wrap `MatFilters.look` in try/catch and release `rgb` on failure; give `Mat.then` a
  `try { } catch { release(); throw }`.

### m5. The fallback after a failed rename copies over the good file in place
- `imaging/PdfExporter.kt:238-240` (`export`), `:278` (`embedJpegs`), `imaging/ImageProcessor.kt:1323-1326`
  (`saveJpeg`), `:397-400` (`saveSignature`): `if (!tmp.renameTo(target)) tmp.copyTo(target, overwrite = true)`.
- The rename is in the same folder, so it rarely fails; when it does (and the copy then stops: no space, process
  killed), the document's PDF or page picture is left truncated, which the temporary file was there to prevent.
- Fix: on a failed rename, throw (the old file stays good) or retry with `Files.move(..., ATOMIC_MOVE,
  REPLACE_EXISTING)` on API 26+.

### m6. One temporary copy of a PDF is not in the cache sweep (outside this review's folders)
- `feature/viewer/ViewerShareSheet.kt:385` writes `cacheDir/share_limits_<uuid>.pdf`; `work/CacheCleaner.kt:17-41`
  (`TEMP_PREFIXES`) has no matching prefix. Every other name written by `imaging/`, `work/` and the
  `copyUriToTemp` callers was checked against the list and is covered.
- Fix: add `share_limits_` to `TEMP_PREFIXES` with a test row.

## Checked and found sound (so nobody repeats it)

- Preview and saved page use the same order (crop, turn, clean-up, Enhance, filter, tone) and the same `Prep`
  decisions (`eachLook` against `style`).
- EXIF turn and mirror on the scan path (`decodePageArea`, `uprightMatrix`, `bakeMirroredOrientation`), alpha laid on
  white before JPEG and OpenCV, RGB channel order throughout (`RGBA2RGB`, no BGR mix-up).
- PDF page size and placement (`layoutPage`, `pageDimensions`), 1-bit packing, stored-JPEG reuse checks.
- `OriginalPdfReplace` (safety copy, hash check, restore), `KeptScanStore`, `ImportScanWorker` retry and markers.
- OCR bitmap lifetime (recycled on ML Kit completion, not on cancellation) and the model/Play services checks.
