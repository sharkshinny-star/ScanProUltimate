# After-scan flows: ScanAnyTime Scanner (native) vs Google AI Scanner (ML Kit)

Scope: what happens from capture to saved and shared, for both engines, from the code at the current tip of
`claude/awesome-clarke-ussjo3` (read 2026-12-16; read-only, no build or test run). Code sources are repo-relative file
paths under `app/src/main/java/com/example/scanpro/` unless stated. Competitor facts come from web sources and are kept
apart from code facts. Nothing here was checked on a phone.

## 1. How do Google AI Scanner results come back, which ML Kit options are set, and are they processed twice?

### Takeaway
ML Kit is launched in `SCANNER_MODE_BASE` with JPEG pages only, gallery import on and a 100-page limit. The pages come back
through an Activity result and are imported **straight into a saved document**: no ScanAnyTime review screen, no name or
folder step, no quality check. The app applies its own default filter and Auto-enhance to the pages without showing them
first. Because BASE mode has no ML Kit filters or ML cleaning, there should be no stacked filtering by design. Whether
Google's April 2025 automatic post-scan enhancement also runs in BASE mode is not documented (see Gaps).

### Cited Findings
**Options (code)**
- `compatScannerOptions()` sets `setGalleryImportAllowed(true)`, `setPageLimit(COMPAT_SCANNER_PAGE_LIMIT)` (= 100, "the camera scanner takes 100 pages too"), `setResultFormats(RESULT_FORMAT_JPEG)` and `setScannerMode(SCANNER_MODE_BASE)`. The KDoc says BASE was chosen "so the pages come back unfiltered and go through the same default filter and clean-up as camera pages", and that the scanner's PDF "was never used… and costs time". Source: `scanner/CompatScanner.kt` lines ~205-217.
- The audit record gives the reasoning: BASE "no scanner filters of its own, so the pages come back unfiltered and are not enhanced twice; FULL's stain and finger clean-up is given up for that". Source: `AUDIT_FINDINGS.md` row F352 (commits `5626713`, `d7308fe`).

**Result path (code)**
- `MainActivity.scannerLauncher` (`ActivityResultContracts.StartIntentSenderForResult`): any result code other than `RESULT_OK` returns silently (cancel = nothing happens, no message). On OK it calls `GmsDocumentScanningResult.fromActivityResultIntent`, takes `scan.pdf?.uri` (always null now, as PDF is not requested) and `scan.pages.map { it.imageUri }`. Source: `MainActivity.kt` lines 120-134.
- `importScannerResult()` shows `main_compat_scanner_no_pages` ("Google AI Scanner did not return any pages") when nothing came back, else submits through `viewModel::submitExternalImport` (the app-lock queue, T55-08) to `viewModel::importScan`. Source: `scanner/CompatScanner.kt` lines ~224-232.
- `AppViewModel.importScan()` runs inside `operations.enqueue` with the label "Enhancing pages, generating OCR, and building searchable PDF…" (`msg_import_scan_progress`). Every page gets `settings.defaultFilter ?: ScanMode.DOCUMENT.defaultFilter` and `settings.newPageAdjustments()` (the "Enhance photos automatically" switch). Then `FeedbackPrompts.recordCompletedScan`, `operations.offerScanSaved(document.id)` and `operations.requestOpenDocument(document.id)`. Source: `AppViewModel.kt` lines 322-336.
- `DocumentImporter.importScan()` stores the delivered JPEG "as the raw source, exactly as camera pages are: the look is an instruction on top of it, so Original and Undo bring the delivered picture back"; crop detection is off (`detectCrops = false` default), so ML Kit's own crop is kept and not re-cropped. Source: `data/DocumentImporter.kt` lines 59-73, 289-314.
- Launch failures: `getStartScanIntent(...).addOnFailureListener { onResult(null) }` → `CompatScannerFlow.open()` says `main_compat_scanner_unavailable` ("Google AI Scanner is unavailable on this device. Use ScanAnyTime Scanner instead."). Source: `MainActivity.kt` lines 619-651; `scanner/CompatScanner.kt` `open()`.
- Download path: Play services check, then module check; a missing module downloads with a notice and Stop, 2-minute time limit, and the scanner opens only on `ALREADY_INSTALLED`/`COMPLETED`. Source: `scanner/CompatScanner.kt` `CompatScannerFlow`, `DOWNLOAD_TIME_LIMIT_MS`; `AUDIT_FINDINGS.md` F356.

**Official ML Kit facts (web)**
- Modes: `SCANNER_MODE_BASE` "only enables the basic features, for example, scanning with camera, document auto rotation, crop and rotation"; `BASE_WITH_FILTER` adds filters; `SCANNER_MODE_FULL` has "the full feature set, for example, document image cleaning". For BASE and BASE_WITH_FILTER, "major new features delivered along with Google Play services updates will be disabled by default"; for FULL they "will be automatically enabled". — [GmsDocumentScannerOptions reference](https://developers.google.com/android/reference/com/google/mlkit/vision/documentscanner/GmsDocumentScannerOptions)
- FULL is the default mode; FULL adds ML-based cleaning that erases stains and fingers; BASE includes rotate and reorder; "The entire document scanner flow operates on-device"; "No camera permission is required". — [ML Kit document scanner overview](https://developers.google.com/ml-kit/vision/doc-scanner)
- Requirements: minSdk 21 and at least 1.7 GB total RAM; lower-RAM devices get `MlKitException` with `UNSUPPORTED`. Models, logic and UI are downloaded by Play services, so first use may wait. Results: `getPages()` → `getImageUri()` JPEG per page; `getPdf()` → `getUri()`, `getPageCount()`. The SDK has its own viewfinder and preview screen. — [ML Kit doc scanner, Android guide](https://developers.google.com/ml-kit/vision/doc-scanner/android)
- In April 2025 Google "quietly introduced an improvement to the MLKit document scanner": "Documents will now be automatically enhanced immediately after you've scanned them", with a top-right toggle to remove it (Play services 25.17.30). — [Android Authority, 30 Apr 2025](https://www.androidauthority.com/google-doc-scanning-auto-enhancement-3549392/)

### Inferences
- Double processing: by design none in filters (BASE has none). But if Google's 2025 auto-enhancement were active in BASE, the app's default filter + Auto-enhance would stack on an already enhanced JPEG. The reference note that new features stay "disabled by default" in BASE suggests it is off, but this is not confirmed.
- The user sees ML Kit's own preview (crop, rotate, reorder, add, delete) and then **a different look** in the saved document, because the app's default filter and Enhance are applied after the ML Kit preview without being shown. The first time the final look is visible is under the "Scan saved" sheet.
- The Settings description `settings_scanner_engine_mlkit_desc` promises "automatic page detection, auto-deskew, and shadow cleanup" (`res/values/strings_scanner.xml`). BASE mode does not include ML Kit's cleaning, so "shadow cleanup" is not Google's; any shadow clean-up comes from the app's own filters. The wording overpromises what Google does in this mode.
- R231 (`AUDIT_FINDINGS.md`): the owner reported pages "look much better with Google's ML Kit scanner". With BASE + the app's own filters, those pages already go through the app's look, so the difference he saw is probably capture, detection and dewarp, not Google's filtering. If he compared against Drive's scanner (FULL mode, own enhancement), that is a different pipeline. Worth checking which one he used.
- Low-RAM phones (< 1.7 GB) have Play services, so `scanDestination()` sends them to ML Kit, which then fails with "unavailable… Use ScanAnyTime Scanner instead": a message, not a switch. The user must find Settings › Scanner engine themselves.

### Gaps
- Not documented: whether Google's 2025 automatic enhancement applies in `SCANNER_MODE_BASE`. Needs one device test: scan the same page in BASE and FULL and compare the returned JPEG.
- Not found in docs: where ML Kit's page JPEGs are stored, how long the URIs live, or whether the app should delete them. `importScan` does not delete them (no cleanup in `DocumentImporter` for these URIs); whether they pile up in cache was not checked.
- `setPageLimit` default/maximum and `setGalleryImportAllowed` default are not stated on the pages fetched.

## 2. Step-by-step flows, feature parity, dead ends and inconsistencies

### Takeaway
The native path has a full in-app review (crop with curve, filters, Enhance, Adjust sliders, reorder, add/retake/delete with
Undo, quality and duplicate notices, Name and Folder) followed by WorkManager saving with retries and "Unsaved scans"
recovery. The Google path skips all of that: ML Kit's preview, then an immediate save with default look, no name or folder,
weaker failure recovery, and a few follow-up buttons that silently switch the user to the native camera. Both end on the
same "Scan saved" sheet over the opened document.

### Cited Findings
**Native flow (code)**
1. Capture in `scanner/ui/CameraScannerScreen.kt`; Done → `finishScan()` (ID card both sides are composed onto one page first; single-side ID waits for its crop, R102) → `reviewOrSave()` (lines ~795-960).
2. `reviewOrSave()`: setting "Check pages before saving" (`ReviewMode` ALWAYS / WHEN_NEEDED / NEVER, default WHEN_NEEDED in `data/SettingsStore.kt` line 170). WHEN_NEEDED checks each page (outline found, blurred, glare, dark) and only opens the review if some page needs a look; otherwise it saves straight away (`FastSave`). Source: `CameraScannerScreen.kt` lines 822-880; `model/Models.kt` lines 21-26.
3. Review = `scanner/ui/ScanReviewScreen.kt` ("Adjust page"): draggable corners, Curve handles (auto-shown for curved pages, T78), Auto detect, No crop, Rotate/Rotate left/rotate all, filter strip with "Use X on all pages", Enhance switch, Brightness/Contrast/Saturation with "Apply to all pages", remove shadows/fingers, Reorder (move earlier/later), Add another page, Retake page, Delete with Undo snackbar (last page asks), per-page Undo to the opening snapshot, Name (blank = automatic) and Folder, quality notices (`scan_quality_*`) and duplicate notice (`scan_duplicate_*`), "Save all (n)". Sources: `ScanReviewScreen.kt` lines 215-300 and string list; `ScanReviewParts.kt`.
4. Save: `saveReviewed()` passes uris, mode, crops, filters, adjustments, name, folder to `onComplete` → `ScanProNavHost.kt` line 348 → new scan, append, retake or hand back to Tools → `work/ImportScanWorker.kt`: automatic retries, then on failure the scan is kept under "Unsaved scans" with its reason, a notification and a snackbar with Retry (lines ~100-145).
5. After save: Text mode copies the OCR text to the clipboard; every other mode `offerScanSaved` + `requestOpenWhenIdle` + "Scan saved" notification. Source: `ImportScanWorker.kt` lines 140-146.

**Google flow (code)**
1. Scan button → `startScan()` → ML Kit when engine is Google and Play services exist (`navigation/ScanProNavHost.kt` lines 113-119; `scanner/CompatScanner.kt` `startScan`).
2. ML Kit's own capture and preview (BASE: crop, rotate, reorder, gallery import).
3. Back in the app: silent on cancel; `importScan` in the operation queue with default filter + Enhance, OCR, PDF; then `offerScanSaved` + `requestOpenDocument` (forced open, not "when idle"). Source: `AppViewModel.kt` 322-336.
4. Failure: `OperationRunner` catches the error and shows `operationFailureText` with `isError = true` plus a failure notification; no Retry action and no "Unsaved scans" entry. Source: `core/operations/OperationRunner.kt` lines 250-262.

**Parity table (code)**

| Step | Native | Google |
|---|---|---|
| In-app review screen | Yes (`ScanReviewScreen`), skippable by setting | No; only ML Kit's preview |
| Crop | Corners, Curve (book pages), Auto detect, No crop | ML Kit crop only; later in Document screen |
| Filters before save | Strip + "Use on all" | No; default filter applied unseen |
| Enhance before save | Switch per page | No; Settings switch applied unseen (T51b) |
| Adjust sliders | Yes, "Apply to all pages" | No (Document screen later) |
| Reorder / delete / add | In app, with Undo | In ML Kit preview |
| Retake one page | Yes | ML Kit preview only |
| Quality and duplicate checks | Blur, glare, dark, blank, edges, duplicates | None |
| Name before save | Name row (blank = SmartTitle) | None; auto title only, rename in saved sheet |
| Folder | Folder row; also pre-filled when scanning from a folder (`cameraInFolder`) | **Lost**: Files › folder › Scan with Google engine calls `scanWith{…cameraInFolder(folder)}`, but `openMlKit = onFallbackScanner` takes no folder (`ScanProNavHost.kt` lines 113-116, 176-177) |
| Modes (ID card, Book, Text, QR) | Yes | No (Document only) |
| Save failure | 3 tries, "Unsaved scans", Retry | Error snackbar + notification, no Retry |
| Saved sheet | Yes | Yes (same sheet) |
| Add pages (sheet) | Native camera `cameraAppend` | Native camera too (engine ignored) |
| Scan another (sheet) | Native camera | **Native camera** (`navigate(CAMERA)` directly, `ScanProNavHost.kt` lines 207, 400; does not go through `scanWith`) |

**Large text and small screens (renders and code)**
- `07-scan-review-light.png` (`app/build/screenshots/`): bottom area packs Name + Folder, three round buttons (camera, delete, rotate) and "Save all (3)"; tabs Crop / Filters / Adjust / Reorder; filter tiles scroll sideways.
- `13d-scan-review-text200-light.png` (200 % font): the Enhance hint is cut to "Original always shows the photo as t…", "Magic Col…" is cut, the "Reorder" tab label is visibly smaller and sits higher than the other three, and the page preview shrinks to about a third of the screen.
- Saved sheet stacks its tiles and buttons at `fontScale >= 1.3` (`LARGE_TEXT_SCALE`, `feature/document/ScanSavedSheet.kt` line 440); the options scroll while "Done" and "Scan another" stay pinned (lines ~150-160). Render `scan_saved_u4_dark_2x.png` shows: thumbnail, "Scan saved", "1 page · 240 kB", "Searchable PDF" badge, Name field, "Share as PDF" primary, Copy text, Save to device, Add pages, "More ways to save" (JPG, Word, Google Drive, Print), Done, Scan another.

**Prior records**
- F439 fixed taps on a filter/Enhance that looked ignored and an inert saved-sheet thumbnail; R144 and R162 are still open device checks for the review and saved sheet (`AUDIT_FINDINGS.md`).

### Inferences
- Biggest Google-path gaps: (a) no chance to see or change the look before it is saved; (b) folder context dropped; (c) "Scan another" and "Add pages" leave the chosen engine, so a Google-engine user lands in a different camera with different controls, which feels like a bug.
- The Google path opens the document with `requestOpenDocument` while native uses `requestOpenWhenIdle`; if the user moved to another screen during the import, the Google path may pull them away (not verified).
- Silent cancel is fine for a deliberate Back, but a scanner that closes because of an internal error (also `RESULT_CANCELED`) gives no hint either.
- The 200 % review layout truncates helper text that explains Enhance; at large fonts the hint should wrap under the switch rather than sit beside it.

### Gaps
- Whether `RESULT_CANCELED` from ML Kit can also mean an internal error (not documented on the pages read).
- Small-screen (07d) and Tamil (07e) renders were listed but not opened, to save tokens.
- No device run: the forced document open and the folder loss are read from code only.

## 3. What the saved sheet and share flow offer, and what leading scanners do after a scan

### Takeaway
The "Scan saved" sheet is already competitive: rename with SmartTitle default, one primary Share as PDF, Copy text,
Save to device, Add pages, JPG / Word / Drive / Print, a business-card or bill action, Done and Scan another. Missing
compared with leaders: a visible preview of the auto name before saving on the Google path, Sign or Fill (Adobe,
CamScanner), choosing PDF vs JPG at save (Drive), and a folder choice in the sheet.

### Cited Findings
**ScanAnyTime (code)**
- `ScanSavedSheet` parameters: `onRename`, `onSharePdf`, `onShareJpg`, `onSaveToDevice`, `onSaveToDrive`, `onPrint`, optional `onShareWord` (only when OCR text exists), `highlight` (Contact or Bill from OCR), `onAddContact`, `onCopy`, `onAddPages`, `onScanAnother`. One success haptic per document. "Every action that leaves the sheet renames first and gets the new name." Source: `feature/document/ScanSavedSheet.kt` lines 60-150.
- Auto-naming: `SmartTitle.fromOcr` builds "kind – sender/subject – date" from words in the OCR text; ID documents are named by type only ("ID – Passport") for privacy. Source: `imaging/SmartTitle.kt` lines 1-40.
- Save to Google Drive hands the PDF to the Drive app by intent; if Drive is missing it says so and opens the system save picker (`DocumentScreen.kt` lines 555-563), so the app itself makes no network call.
- Possible bug: `onShareJpg = { shareImages(context, document) }` ignores the `title` the sheet passes, and `shareImages` names the files from `document.title` (`DocumentScreen.kt` line 573; `core/ui/UiUtils.kt` lines 106-118). A name typed in the sheet and then "Share as JPG" probably shares files with the old name, because the rename has not reached `document` yet. Not confirmed by a test.

**Competitors (web, not code)**
- Google Drive (Android): after capture, Crop & Rotate, Filter, Retake, Add; then Done; "Enter your own file name or choose a suggested title"; choose .pdf or .jpg; optional Location (folder); Save. — [Drive help: Scan documents](https://support.google.com/drive/answer/3145835?hl=en)
- Drive's new scanning UI (1 Sep 2025): crop or rotate, colour filters, erase shadows, larger page previews, delete and retake in the preview, reorder in a Material 3 thumbnail carousel. — [Google Workspace Updates](https://workspaceupdates.googleblog.com/2025/09/new-document-scanning-ui-google-drive-mobile.html)
- Google's ML Kit scanner (used by Drive, Files, Pixel Camera) auto-enhances right after scanning, with a toggle to undo it. — [Android Authority](https://www.androidauthority.com/google-doc-scanning-auto-enhancement-3549392/)
- Adobe Scan (Android): add pages to an existing scan, OCR text long-press copy, a Save Contact icon when a business card is detected, multi-select share, rename before saving via the pencil icon, print. — [Adobe Scan help: Manage scans](https://www.adobe.com/devnet-docs/adobescan/android/en/findingfiles.html)
- Adobe Scan naming: a configurable default filename with inserted fields (date, scan type); rename suggestions drawn from recognised text when OCR runs on the device; a community reply says naming fully from OCR was not available. Older community posts (2017-2021). — [Adobe community: file name from OCR](https://community.adobe.com/t5/adobe-scan-discussions/adobe-scan-file-name-from-ocr/td-p/12510648); [Adobe community: rich file renaming](https://community.adobe.com:443/t5/adobe-scan-discussions/you-can-now-save-as-jpeg-and-do-rich-file-renaming-with-adobe-scan/m-p/11438597)
- Microsoft Lens: "Step 4: Save and share", tick one or more destinations (gallery, PDF, OneNote, OneDrive, Word, PowerPoint) and Save; review each image after capture or later. Lens has been retired (usable until 9 March 2026 per a Microsoft Learn post); OneDrive's scanner replaces it with fewer export options. — [Microsoft Lens for Android](https://support.microsoft.com/en-us/lens/microsoft-lens-for-android); [PDFgear on Lens retirement](https://www.pdfgear.com/how-to/scan-in-onedrive-after-lens-retirement.htm) (third-party)
- Genius Scan: default names like "2015-02-21 19:55"; document name templates from date, time, location, custom text and a "prompt" item that asks for text at creation; a preview shows the result. Premium tier. — [Genius Scan help: Document name templates](https://help.thegrizzlylabs.com/article/70-smart-document-names)
- CamScanner: share as PDF or JPEG, e-signature for contracts, OCR (paid), auto enhance and smart crop (App Store listing; vendor claims). — [CamScanner App Store](https://apps.apple.com/gb/app/id388627783)

### Inferences
- Common post-scan pattern among leaders: one screen to name (with a suggestion), pick format and location, then save; sharing and signing follow. ScanAnyTime saves first and offers these after, which is faster for the "scan and share" case (ShareInThreeTaps) but means the Google path never offers Name/Folder before saving.
- SmartTitle is ahead of Adobe and Genius Scan (content-based names, privacy-safe for IDs). Showing it before save (native Name row says only "Automatic") would make it visible.
- A Sign entry in "More ways to save" (deep link to the existing offline Sign tool) would match Adobe/CamScanner without any cloud service.

### Gaps
- TapScanner help pages were not found or fetched; no reliable source on its post-scan step.
- CamScanner facts are from store listings (vendor claims), not help documentation.
- Microsoft Lens status in December 2026 is not confirmed from Microsoft's own page.

## 4. Ranked improvements per flow, files to change and how to test

### Takeaway
Fix the engine and folder leaks first (small, clear bugs), then give the Google path a short in-app look step, then
polish the saved sheet and large-text review. All proposals are on-device; none adds accounts, analytics or cloud services.

### Cited Findings
(Each item names its code evidence from sections 1-3; tests named exist in `app/src/test/`: `ScanSavedSheetTest`,
`ScanSavedSuccessTest`, `ShareInThreeTapsTest`, `ImportScanPipelineTest`, `CompatScannerFlowTest`, `FastSaveTest`,
`ScanReview*Test`, `EnhanceRowLargeFontTest`.)

**Google path**
1. **"Scan another" and "Add pages" respect the engine** (P2, small). `navigation/ScanProNavHost.kt` lines 205-207 and 400: route `onScanAnother` through `scanWith { … }`; for Add pages with Google engine, launch ML Kit and append the result (`AppViewModel` needs an `appendScan(documentId, uris)` like `onCameraAppendComplete`). Test: Robolectric nav test with engine = GOOGLE_ML_KIT asserting `onFallbackScanner` is called, not `CAMERA`.
2. **Keep the folder when scanning from a folder** (P2, small). `ScanProNavHost.kt` lines 113-116, 176-177; `MainActivity.scannerLauncher`; `AppViewModel.importScan` (add `folder`); `DocumentImporter.importScan` (pass `userFolder`). Test: extend `ImportScanPipelineTest` with a folder; nav test for `onStartScan(folder)`.
3. **Show the look before saving** (P2, medium). Option A (smallest): after import, open the saved sheet with an "Adjust look" tile that jumps to the Document page sheet's filters/Enhance (already exists, F439). Option B: send ML Kit pages into `ScanReviewScreen` (as `takeIncomingPhotos` does for shared photos, F482) with crop locked to `CropQuad.DEFAULT`, honouring `ReviewMode`. B gives Name, Folder, filters and quality checks for free. Files: `MainActivity.kt`, `AppViewModel.kt`, `ScanProNavHost.kt` (camera route with incoming URIs). Test: a `ScanReview*` layout test with incoming pages; `ImportScanPipelineTest` for the filters.
4. **Failure recovery like native** (P2, medium). `AppViewModel.importScan` should copy the ML Kit JPEGs into a session folder first and use `ImportScanWorker`, so failures get retries, "Unsaved scans" and Retry. Test: worker test with a throwing repository (pattern already in the worker tests).
5. **Low-RAM / unsupported fallback** (P3, small). In `CompatScannerFlow.open()` when the start intent is null, offer an action "Use ScanAnyTime Scanner" (or open the native camera once, as `startScan` does without Play services). Test: `CompatScannerFlowTest` case "no intent → fallback called".
6. **Honest engine description** (P3, tiny). `settings_scanner_engine_mlkit_desc` in `res/values*/strings_scanner.xml`: drop "shadow cleanup" or say the app's filters do it. Test: string check only; 6 locales need translation review.
7. **Confirm no double enhancement** (P3, device check). Scan one page in BASE and FULL and compare the JPEGs; record in `AUDIT_FINDINGS.md`. Optional: delete ML Kit's returned JPEGs after a successful import if they sit in the app's cache.

**Native path**
8. **Show the SmartTitle preview in the Name row** (P3, medium). `ScanReviewScreen.kt` `nameRow` (line ~1127) shows "Automatic"; OCR runs only at save, so either show a date-based preview ("Scan 16 Dec 2026") or keep "Automatic" with a one-line hint that the name comes from the text. Test: `ScanReviewNamingTest`.
9. **Large-text review fixes** (P3, small). From `13d-scan-review-text200-light.png`: let the Enhance hint wrap below the switch at `fontScale >= 1.3`, make the "Reorder" tab label use the same style and baseline as the others, allow two-line filter labels. Files: `ScanReviewScreen.kt` (Enhance row and tab row), `ScanReviewParts.kt`. Test: `EnhanceRowLargeFontTest`, `ScanReviewTouchTargetLayoutTest` at 2.0 font scale asserting no ellipsis (`TextLayoutResult.hasVisualOverflow`) and equal tab label heights. Device check per CLAUDE.md UI rule.

**Saved sheet (both)**
10. **Share as JPG uses the typed name** (P2 if confirmed, tiny). `DocumentScreen.kt` line 573: pass the title into `shareImages` (`shareImages(context, document.copy(title = title))`). Test: `ScanSavedSheetTest` — type a name, tap Share as JPG, assert the callback's title reaches `shareImages` (needs a seam).
11. **Sign in "More ways to save"** (P3, small). Deep link to the existing offline Sign tool with the fresh PDF. Files: `ScanSavedSheet.kt`, `DocumentScreen.kt`. Test: `ScanSavedSheetTest` row present; `ShareInThreeTapsTest` unchanged (primary path still three taps).
12. **Folder chip in the sheet** (P3, small) for scans saved without one (all Google scans today). Test: `ScanSavedSheetTest`.

### Inferences
- Items 1, 2, 6 and 10 are small and need no owner decision. Item 3 changes the Google flow's shape (an extra screen) and should be the owner's call, possibly behind the existing "Check pages before saving" setting so NEVER keeps today's instant save.
- Item 4 touches user-data safety (pages that exist nowhere else after ML Kit returns), so it fits the "never lose user data" hard limit and should rank high once 1-2 are done.

### Gaps
- None of the proposals was built or tested; effort sizes are estimates from reading the code.
- Whether the forced `requestOpenDocument` on the Google path interrupts users on another screen needs a device check.
