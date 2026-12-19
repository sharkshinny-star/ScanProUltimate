# Review: scanner, imaging (part), ocr, intelligence, idshare, qr

Read-only review, 2026-12-19. Nothing was built or run; every finding is from reading the code. Paths are under
`app/src/main/java/com/example/scanpro/`.

**Totals: 0 Blocker, 2 Major, 5 Minor.**

## Coverage (what was and was not read)

- Read closely: capture path, dispose/clean-up, save and ID compose in `scanner/ui/CameraScannerScreen.kt`
  (lines 576-800, 1119-1640, 1918-2000, 2062-2232), `CaptureSessionPolicy.kt`, `ScanSession.kt`,
  `SessionReviewState.kt`, `ScanImageExport.kt`, `BarcodeFrameAnalyzer.kt`, `ScannedCode.kt` (parsers),
  `BarcodeResultSheet.kt` (intents), `DocumentSegmenter.kt` (runtime), rotate/delete in `ScanReviewScreen.kt`;
  `imaging/ImageProcessor.kt` (decode, EXIF, save), `PdfExporter.kt` (export, embed), `IdShare.kt`, `OcrEngine.kt`,
  parts of `PdfToolsEngine.kt`, `SignPdfEngine.kt`, `PdfToTextEngine.kt`; `feature/idshare`, `feature/qr` view models
  and output path; `work/CacheCleaner.kt` prefixes.
- Only grepped (index/parse/recycle/log patterns), not read: `intelligence/*`, `ocr/*`, `DocumentEdgeDetector.kt`,
  `AutoEnhance.kt`, `MatFilters.kt`, the rest of `ScanReviewScreen.kt`/`ScanReviewParts.kt`, and most PDF tool engines
  in `imaging/` (Annotate, Cleanup, CropRedact, Sanitise, PdfA, Compare, Compress, OfficeToHtml, Stamp, FillScan).
  No finding here means "not found in what was read", not "clean".
- No crash, logging-of-content or new network use was found in what was read. Logs hold frame sizes and error
  objects only; network use is the already-documented ML Kit model download.

## Major

### M1. Unsaved scan deleted when Android destroys the activity without finishing it
- `scanner/ui/CaptureSessionPolicy.kt:28-33` (`shouldDeleteCaptureSession`), used at
  `scanner/ui/CameraScannerScreen.kt:1934-1958`.
- The rule deletes the session folder when the lifecycle is `DESTROYED` and it is not a configuration change.
  `lifecycleOwner` is the navigation entry (`LocalLifecycleOwner`, line 447), whose state follows the activity: it is
  also `DESTROYED` when the system destroys the activity while the process lives ("Don't keep activities", or a
  background activity reclaimed). `isChangingConfigurations` is false then, so `sessionDir.deleteRecursively()` runs,
  yet the saved instance state restores the page list (`rememberSaveable` pages, line 579) pointing at deleted files.
- User effect: shoot pages, switch to another app, come back: the pages are gone (broken thumbnails or an empty
  scan), with no "Unsaved scans" entry. A real process kill does not hit this (no `onDispose` runs), which is why it
  is easy to miss.
- Not confirmed on a device. Check with Developer options > Don't keep activities: shoot 2 pages, press Home, return.
- Fix: delete only when `discardRequested`, or when the entry was really popped: add
  `(context as? Activity)?.let { it.isFinishing || !it.isDestroyed } != false` style guard, i.e. skip deletion when the
  activity is destroyed but not finishing; the folder then stays for the restored screen or "Unsaved scans".
  `CaptureSessionPolicyTest` line 21 asserts the current behaviour and needs the new case.

### M2. ID copy "Hide numbers" can silently hide nothing and never looks again
- `feature/idshare/IdPreviewScreen.kt:153-159`.
- `runCatching { IdShare.findNumberMasks(find(i)) }.getOrDefault(emptyList())` swallows every failure, including
  `CancellationException`. Two ways to end with empty masks and `finding = false`:
  1. OCR is not ready (`OcrEngine.ensureModel` throws "model downloading" at once, `imaging/OcrEngine.kt:69-75`) or
     fails.
  2. The switch is turned off while the search runs: the effect is cancelled, the cancellation is swallowed, the
     remaining lines still run and store empty lists.
  After that `state.finding != null`, so turning the switch on again returns at line 156 and never searches again.
- User effect: "Hide numbers" is on, the text says "0 boxes", and Share sends the ID with every number visible. The
  count is shown, so it is not invisible, but there is no error and no retry; the person must add each box by hand.
- Fix: rethrow `CancellationException`; on cancel reset `finding = null`; on failure show the OCR error (or a
  "could not read the numbers" line) and allow a retry instead of reporting 0 boxes.

## Minor

### m1. Two temp names are missing from the cache sweep (privacy)
- `scanner/ScanImageExport.kt:40` writes rendered scan pages to `cacheDir/scan_jpg_<uuid>/`;
  `imaging/PdfLayoutTools.kt:350` copies the user's PDF to `cacheDir/hf_plan_<uuid>.pdf`.
- Both are deleted in `finally`, but if the process is killed mid-way nothing removes them:
  `work/CacheCleaner.kt:17-37` (`TEMP_PREFIXES`) has neither prefix. (Checked every `cacheDir`/`copyUriToTemp` name
  in the app against the list; outside my area the same holds for `page_`, `signature_check.pdf`, `edit_sign_in_`,
  `translate_`, `review_`, `pn_preview_`, `nup_preview_`, `restored_`, `ocr-preview`, `bookmarks-edit`,
  `name-preview`, unless they are cleaned elsewhere, which I did not check.)
- Fix: add `scan_jpg_` and `hf_plan_` to `TEMP_PREFIXES` (and a test row, as F555 did).

### m2. Rotate in the review rewrites the photo in place, not atomically
- `scanner/ui/ScanReviewScreen.kt:597-602` and `628-632`: `ExifInterface(path).rotate(..); saveAttributes()`.
- `saveAttributes` moves the original to `<name>.tmp` and writes the file again. A kill in that window (longest in
  "Rotate all" over up to 100 photos) leaves a truncated `raw_*.jpg` and a `.jpg.tmp` that `sessionPhotos`
  (`scanner/ScanSession.kt:258-260`, `.jpg` only) never lists: that page is lost or half a picture when the scan is
  picked up again. Background readers of the same file (outline, thumbnails) can also catch it half-written.
- Fix: on resume, if `X.jpg.tmp` exists and `X.jpg` does not decode, rename the `.tmp` back; or copy to a temp file,
  set the tag there, then rename over the photo.

### m3. A shot in flight is deleted when the screen is only covered
- `scanner/ui/CameraScannerScreen.kt:1400-1410`: when `disposed` and not rotating, `raw.delete()`.
- The session itself is kept in that case (covered by the app lock or another destination, policy audit A1), so the
  one photo taken as the screen was covered is dropped while the rest of the scan survives. Narrow timing (about a
  second), but it is a lost page with no message.
- Fix: delete only when the session is being deleted too; otherwise leave the file (it is then picked up by
  `sessionPhotos` as an unlisted photo) or pass it through `lateCaptures`.

### m4. QR "Save as document" reads a fixed-name file later
- `feature/qr/QrViewModels.kt:131-147`, `feature/qr/QrGeneratorScreen.kt:158-160`.
- `writePng` always writes `cacheDir/exports/qr-code.png`; `saveAsDocument` only queues the import
  (`operations.enqueue`). If the person shares or saves another code before the queued import reads the file, the
  document gets the second code. Also a Wi-Fi code's picture (password inside) stays in the cache up to a day (the
  documented exports sweep).
- Fix: give the document path its own unique file and delete it when the import finishes.

### m5. "Hide numbers" skips numbers written with hyphens or slashes
- `imaging/IdShare.kt:162-166`: a token counts only if every character is a letter or digit, so
  `DL-0420110149646`, `123-45-6789` or `1234-5678-9012` are never covered (the rule exists to leave dates alone).
- User effect: the commonest printed form of several ID numbers is left visible; the preview does show it.
- Fix: allow `-` and `/` inside a token when it is not date-shaped (reuse `TextDates` to exclude dates), then apply
  the same "8 characters, 4 digits" rule on the characters without separators.
