# App logic mapping: entry points, scan settings and where the wiring is inconsistent

Scope: read-only code review of tip `8da93838` (2026-12-16). Sources are repo paths with line numbers under
`app/src/main/java/com/example/scanpro/` unless the path says otherwise. Nothing was built, run or checked on a phone.
`python3 -I scripts/ci/scanpro-quality-audit.py` was run: PASS (3,193 translatable strings, 53 tool tiles).

## Map: main flows and the settings that drive them

### Takeaway
There are six ways a page gets into the library. Only the native camera reads every scan setting. The Google AI
Scanner, gallery import, shared photos and the shortcut/widget routes each read a different subset, and they take
settings in different ways: some as parameters, some from `SettingsStore` directly, some from `ScanMode.DOCUMENT`
hard-coded.

### Cited Findings
**Settings (DataStore `scanpro_settings`, `data/SettingsStore.kt`)**
- Scan keys and their defaults: `pdf_quality` HIGH (:66-69), `scanner_engine` SCANPRO_NATIVE (:77-79), `default_scan_mode` DOCUMENT, a ScanMode name or "QR" (:87), `default_filter` null = "each mode's own" (:90-92), `enhance_new_pages` true (:105), `review_mode` WHEN_NEEDED (:169-171), `name_pattern` "" (:143), `auto_title` (:114), `default_ocr_script` falls back to the app language's script (:272-276). — `data/SettingsStore.kt`
- `newPageAdjustments()` = `PageAdjustments(enhance = enhanceNewPages.first())` (:112). Each mode's own filter: WHITEBOARD→WHITEBOARD, ID_CARD→ORIGINAL, everything else AUTO. — `data/SettingsStore.kt:112`, `model/Models.kt:93-100`
- Camera modes on offer: DOCUMENT, ID_CARD, BOOK, TEXT. RECEIPT and WHITEBOARD stay in the enum and map to DOCUMENT through `cameraMode` (F513). — `model/Models.kt:84-90`

**Entry points → save path**
| Entry | Route | Engine honoured? | Filter used | Enhance | Review mode | Name/folder prompt | Save path |
|---|---|---|---|---|---|---|---|
| Home/Files/Tools bottom-bar Scan, rail Scan | `onScan`→`scanWith`→`startScan` (`navigation/ScanProNavHost.kt:113-119`, `ui/ScanProApp.kt:327-335`) | yes | camera: per-page ?: session ?: `default_filter` ?: mode default (`scanner/ui/CameraScannerScreen.kt:799`) | yes (`CameraScannerScreen.kt:329-330`) | yes (`:829`, `:872`) | yes | `importCameraSession`→`ImportScanWorker` (WorkManager) (`AppViewModel.kt:373-386`, `work/ImportScanWorker.kt:105-148`) |
| Files folder "Scan" | `scanWith{cameraInFolder(folder)}` (`ScanProNavHost.kt:176-177`) | yes, but the folder is lost on the ML Kit branch (see Q1) | as camera | as camera | as camera | folder prefilled | as camera |
| Home quick pills (ID card, Book, QR) | `camera(mode)` (`ScanProNavHost.kt:179`) | no (always native, deliberate: these are native modes) | as camera | as camera | as camera | yes | as camera |
| Launcher "Scan now" shortcut, widget Scan, Quick Settings tile | `ACTION_SCAN_NOW`→`requestScan`→`navigate(CAMERA / camera(mode))` (`MainActivity.kt:490-493`, `AppViewModel.kt:210-214`, `ui/ScanProApp.kt:223-228`, `widget/ScanWidgetProvider.kt:58-60`, `widget/ScanTileService.kt:19`) | **no** | as camera | as camera | as camera | yes | as camera |
| "Scan another" (Scan saved sheet / document) | `navigate(CAMERA)` (`ScanProNavHost.kt:207`, `:400`) | **no** | as camera | as camera | as camera | yes | as camera |
| Welcome "Scan first", camera-first after the Home tour | `navigate(CAMERA)` (`ui/ScanProApp.kt:497`, `:582`) | no (first run; engine is native by default) | as camera | as camera | as camera | yes | as camera |
| Google AI Scanner (ML Kit) | `startCompatibilityScanner`→`importScannerResult`→`importScan` (`MainActivity.kt:126-133`, `scanner/CompatScanner.kt:215-223`, `AppViewModel.kt:322-336`) | n/a | `default_filter` ?: **`ScanMode.DOCUMENT.defaultFilter`** (`AppViewModel.kt:325`) | yes (`:330`) | **ignored**, saves at once | **none** | `operations.enqueue` in viewModelScope (not WorkManager) |
| Gallery import (Home, widget Import, `ACTION_IMPORT_IMAGES`) | `imageImportLauncher` (`MainActivity.kt:136-142`, `:271-275`, `:495`) → `importImages` (`AppViewModel.kt:338-349`) | n/a | **ORIGINAL** (no filters passed; `data/DocumentImporter.kt:322`) | yes (`DocumentImporter.kt:323`) | **ignored**, saves at once | none | `operations.enqueue` |
| Shared photos / "Open with" images | `reviewExternalPhotos` (`MainActivity.kt:508-558`, `AppViewModel.kt:258-268`) → `cameraIncoming()` in DOCUMENT mode (`ui/ScanProApp.kt:272`, `navigation/ScanProDestinations.kt:39`) | n/a | through review: as camera. With review NEVER: `importImages`, so **ORIGINAL** | yes | ALWAYS/WHEN_NEEDED open the review; NEVER saves at once (`AppViewModel.kt:260-262`) | through review only | camera → WorkManager; NEVER → `operations.enqueue` |
| Shared / "Open with" PDF | `queueExternalPdfView` (standalone viewer) or `importPdf` (`AppViewModel.kt:286-299`, `:359-371`) | n/a | n/a | n/a | n/a | n/a | `importPdf` |
| Camera Add page / Retake | `cameraAppend`, `cameraRetake` (`ScanProNavHost.kt:202-205`) → `appendPagesFromCamera` / `replacePageFromCamera` (`AppViewModel.kt:389-433`) | n/a (native only) | as camera | as camera | as camera | n/a | `operations.enqueue` + `keepUnsaved` on failure |
| Tools "scan for tool" | `cameraForTools()` (`ScanProNavHost.kt:238`) → `handBackToTools` (`:352-355`) | no (native) | as camera | as camera | as camera | n/a | handed back to the tool |

- The PDF quality setting is copied into each document when it is created (`DocumentImporter.kt:181`, `:362`). Later exports, merges and page edits use `doc.pdfQuality` (`data/DocumentStore.kt:110,385`, `data/PageOrganiser.kt:98,116,347,365`, `data/DocumentExporter.kt:88`). The document screen can change it for one document (`feature/document/DocumentScreen.kt:1337-1358`). — files cited
- Naming: `ScanTitle.build(namePattern, smart, modeLabel, created, fallback)` is the only naming rule, used by both import paths (`DocumentImporter.kt:171`, `:353`). — files cited
- OCR script: `defaultOcrScript` is read in `importPdf` (:100) and `createDocument` (:295), so every import path uses it. — `data/DocumentImporter.kt`

### Inferences
- The whole "settings → page" mapping depends on three parameters (`defaultFilter`, `reviewMode`, `scannerEngine`) being threaded from `AppViewModel` (`AppViewModel.kt:81-84`) through `ScanProApp` into `ScanProNavHost`. Enhance is the exception: the camera reads it from its own `SettingsStore` (`CameraScannerScreen.kt:328`). Paths that skip the camera (ML Kit, gallery) rebuild part of the rule by hand in `AppViewModel`.

### Gaps
- Whether the ML Kit scanner's own review UI is meant to stand in for "Check pages before saving" was not found in the docs. I treated it as a product decision, not a bug.

## Q1. Settings stored but not read everywhere, and features that ignore a user setting

### Takeaway
The scanner engine is ignored by four camera entry points. With the engine on Google AI, the "Default scan mode"
setting does nothing for the main Scan button. Gallery import and share-with-review-Never save pages with the Original
filter, ignoring the default filter that the camera and the Google AI path apply. The Google AI path also drops the
folder and the add-page target when it is opened from inside the camera or from a folder.

### Cited Findings
1. **(P2, confirmed) Gallery import ignores the default filter.** `importImages` passes no `filters` (`AppViewModel.kt:345`), so `createDocument` stores `filter = filters.getOrNull(index) ?: PageFilter.ORIGINAL` (`data/DocumentImporter.kt:322`). `importScan` uses `settings.defaultFilter.first() ?: ScanMode.DOCUMENT.defaultFilter`, with a comment saying this matches camera pages "not Original (T51)" (`AppViewModel.kt:324-325`). The camera falls back to the mode's filter (`CameraScannerScreen.kt:799`). Enhance is still set to on (`DocumentImporter.kt:323`), but it only applies "under every named filter except Original" (`model/Models.kt:212-216`), so the setting has no visible effect on gallery pages.
2. **(P2, confirmed) Shared photos give different results depending on review mode.** With review ALWAYS/WHEN_NEEDED they open the camera review and get the default/mode filter. With NEVER they go to `importImages` (`AppViewModel.kt:260-262`) and are saved as ORIGINAL (finding 1).
3. **(P2, confirmed) The scanner engine is ignored by:** the launcher shortcut, widget Scan and tile (`ui/ScanProApp.kt:223-228` navigates straight to `CAMERA`); "Scan another" (`ScanProNavHost.kt:207`, `:400`); Welcome/camera-first (`ScanProApp.kt:497`, `:582`). Only `onScan`, the rail and the folder Scan go through `startScan` (`ScanProNavHost.kt:113-119,176-177`, `ScanProApp.kt:327-335`). The rail's comment says "The rail's scan button respects the chosen scanner engine" (`ScanProApp.kt:326`), so honouring the engine is the intended rule.
4. **(P2, confirmed) The Google AI Scanner opened from inside the camera loses the camera's context.** The camera's `onFallbackScanner` always pops the camera and calls the global `onFallbackScanner()` (`ScanProNavHost.kt:360-365`). The global scanner always saves a new document through `importScan` (`MainActivity.kt:126-133`). The AI button is shown whenever Play services are present, outside QR mode (`CameraScannerScreen.kt:2050-2065`, also the overflow item `:2128-2132` and the error button `:2000`). Opened from Add page (`cameraAppend`), Retake, a folder (`cameraInFolder`), shared photos (`cameraIncoming`) or Tools (`cameraForTools`), it saves a separate new document instead of adding pages, replacing the page, filing into the folder or returning to the tool. Shared photos already taken by `takeIncomingPhotos()` (`AppViewModel.kt:271`, `ScanProNavHost.kt:332-334`) are left behind. *Unconfirmed:* whether pages already shot in that camera session survive the pop. I did not trace the camera's disposal of its session folder.
5. **(P2, confirmed) The folder is lost on the ML Kit branch of the Files folder Scan.** `scanWith { navigate(cameraInFolder(folder)) }` (`ScanProNavHost.kt:176-177`) passes the folder only to the camera lambda. `openMlKit = onFallbackScanner` takes no folder (`:113-116`), and `importScan` has no folder parameter (`data/DocumentImporter.kt:58-72`).
6. **(P3, confirmed) "Default scan mode" is inert when the engine is Google AI.** `onScan` goes to ML Kit (`scanner/CompatScanner.kt:171-172,192-201`), and `importScan` always uses `ScanMode.DOCUMENT` (`DocumentImporter.kt:63`, `AppViewModel.kt:325`), so a default of ID card, Book, Text or QR never applies. The Settings Scanning page still offers the choice (`feature/settings/SettingsScanningPage.kt:82-87`). *Unconfirmed:* whether that page disables or explains the option when Google AI is selected. Only `disabledOptions` for the engine itself was seen (`:73`).
7. **(P3, confirmed) The PDF quality setting does not apply to the PDF tools.** Images to PDF keeps its own remembered choice, defaulting to BALANCED (`feature/tools/convert/ImagesToPdfDialog.kt:141`). One call hard-codes HIGH (`feature/tools/PdfToolsScreen.kt:969`). Engine defaults are BALANCED (`feature/tools/PdfToolsViewModel.kt:1049`, `imaging/PdfToolsEngine.kt:506`).
8. **(info) Read-site counts per flow** (files other than `SettingsStore.kt`, by grep): `scanHistoryEnabled` only QR (`feature/qr/QrViewModels.kt`); `namePattern` and `defaultOcrScript` only `data/DocumentImporter.kt`, which covers all import paths; `enhanceNewPages` read directly only in `CameraScannerScreen.kt:329` and `SettingsScanningPage.kt`, elsewhere through `newPageAdjustments()`; `freeSpaceDismissedBytes` only `SettingsViewModel.kt`. No stored scan key was found with zero readers. — grep over `app/src/main/java`

### Inferences
- Findings 1-5 share one cause: the "how a new page starts" rule (filter, enhance, mode, target) is written separately at each entry point instead of once.

### Gaps
- The Settings Scanning page UI with the Google AI engine selected was not rendered, so I could not check whether it says that review mode and default mode do not apply.

## Q2. The same rule written in several places with different values

### Takeaway
Page limits, the PDF quality default, the review-mode default and the "QR" mode token are each defined in three to
seven places. Several of these copies disagree with each other.

### Cited Findings
- **Page limits:** `MAX_PAGES = 300` (`model/Limits.kt:3`), used by insert/merge/append (`imaging/InsertPagesEngine.kt:44`, `data/PageOrganiser.kt:112,180`). PDF import hard-codes `1..300` (`data/DocumentImporter.kt:138`). Camera session: literal `100` (`scanner/ui/CameraScannerState.kt:184`). `COMPAT_SCANNER_PAGE_LIMIT = 100`, with a comment that it matches the camera (`scanner/CompatScanner.kt:204-205`). Gallery picker literal `PickMultipleVisualMedia(100)` (`MainActivity.kt:137`). `MAX_IMPORT_IMAGES = 100` (`AppViewModel.kt:444`). `MAX_SHARED_IMPORTS = 200` (`core/ui/SafeLaunch.kt:40`). `mergePhotoBatches` has no cap (`IncomingQueue.kt:29`), so repeated shares can queue more than 100 photos for the camera review. The camera's `addPicks` clips to `pageLimit - pages.size` (`CameraScannerScreen.kt:566-568`). *Unconfirmed:* whether the user is told about photos that were clipped.
- **PDF quality default:** `SettingsStore` and the Settings UI default to HIGH (`data/SettingsStore.kt:68-69`, `feature/settings/SettingsViewModel.kt:143`, `SettingsMainPage.kt:108`). The DB read fallback and backup restore fall back to BALANCED (`data/DocumentDatabase.kt:815`, `backup/EncryptedDocumentPackage.kt:411`). The `PdfQuality` KDoc still says "Balanced, the default" (`model/Models.kt:28-32`). Tools default to BALANCED (above).
- **Review-mode default:** store WHEN_NEEDED (`data/SettingsStore.kt:169-171`, `AppViewModel.kt:83`). Composable parameter defaults are `ReviewMode.ALWAYS` (`navigation/ScanProNavHost.kt:95`, `scanner/ui/CameraScannerScreen.kt:299`). Production always passes the value (`ScanProApp.kt:356`), so this only affects tests and previews.
- **Scanner engine default:** SCANPRO_NATIVE in five places (`SettingsStore.kt:79`, `AppViewModel.kt:84`, `ScanProNavHost.kt:100`, `SettingsScreen.kt:219`, `SettingsScanningPage.kt:42`, `SettingsViewModel.kt:173`). They agree today, but nothing ties them together.
- **"QR" mode token:** `ScanProDestinations.CAMERA_QR = "QR"` exists (`navigation/ScanProDestinations.kt:35`), but raw `"QR"` literals are used instead in `SettingsMainPage.kt:160`, `SettingsScanningPage.kt:82-87`, `CameraScannerState.kt:141` and `AppViewModel.kt:211`.
- **Default filter fallback:** three spellings of one rule: `defaultFilter ?: ScanMode.DOCUMENT.defaultFilter` (`AppViewModel.kt:325`), `sessionFilter ?: defaultFilter ?: scanState.scanMode.defaultFilter` (`CameraScannerScreen.kt:799,1639,2159,2212`), and implicit ORIGINAL (`DocumentImporter.kt:322`).
- **SettingsStore instances:** Hilt-injected in view models, but constructed directly in `CameraScannerScreen.kt:328` and `SettingsScanningPage.kt:171`. The DataStore delegate is per-file, so the data is shared. This is about wiring style, not correctness.

### Inferences
- A `ScanLimits` object (camera/session 100, document 300, shared 200) and a `NewPageDefaults` helper would remove most of the drift.

### Gaps
- I did not check whether the 200-file share cap and the 100-page camera cap are meant to differ.

## Q3. Dead code, unused strings and stale references after recent removals

### Takeaway
The removals of Home "Scan with Google" (`6d430438`) and the camera quality chips (`f108b5d9`) left no dead code
paths. They did leave one misplaced KDoc and one stale project-context line. Nine string resources have no reference
in the app.

### Cited Findings
- `feature/library/LibraryScreen.kt:152`: the KDoc `/** Home's secondary "Scan with Google" button: shown only when Google Play services can run the ML Kit scanner. */` now sits above `onOpenTools`. Commit `6d430438` removed `showGoogleScanner`/`onScanWithGoogle` but not the comment. — `git show 6d430438`
- `PROJECT_CONTEXT_FOR_AGENTS.md:172-173` still says ML Kit stays with `"Scan with Google" on Home`. The button was removed on 2026-12-13 (`6d430438`). `AGENT_HANDOFF.md:134` mentions it only as history.
- No leftover `showGoogleScanner`, `onScanWithGoogle` or `scan_check_*` identifiers in `app/src` (grep). The in-camera Google AI button and its string `scan_google_ai_button` are live (`CameraScannerScreen.kt:2052`, `res/values/strings_scanner.xml:190`).
- Unused string resources (default `values/*.xml`, 3,391 `string`/`plurals` names, no `R.string`/`@string` reference anywhere under `app/src`): `annotate_err_failed`, `doc_export_pdf`, `err_translation_language_unsupported`, `err_translation_no_text`, `err_translation_target_unsupported`, `err_translation_unknown_language`, `intro_welcome_page`, `translate_module_title`, `ui_permission_files_title`. Caveats: `UserFacingException.fromStorable` resolves stored names through `getIdentifier` (`core/text/UserFacingException.kt:89`). The `err_translation_*` strings may be used by the `:translate` dynamic-feature module, which I did not scan. — script in scratchpad; `core/text/UserFacingException.kt:80-95`
- The quality audit script reported PASS, so it does not detect these.

### Inferences
- The four `err_translation_*` strings and `translate_module_title` are likely used from `:translate`. Check that module before deleting anything.

### Gaps
- `:translate`, `:opencv` and other modules were not scanned for string use.

## Q4. Error and cancel paths that leave inconsistent state

### Takeaway
New camera scans are durable (WorkManager, retries, Unsaved scans). Add page and Retake keep their photos on failure.
The Google AI Scanner import has no keep-unsaved handling, and two worker early exits leave session folders behind
without a reason.

### Cited Findings
- **Durable path:** `ImportScanWorker` retries twice, then writes `SESSION_IMPORT_FAILED` and notifies with Retry (`work/ImportScanWorker.kt:113-134`). It marks done before deleting the session (`:137-141`) and short-circuits when a done marker exists (`:86-89`).
- **Add page / Retake:** `operations.enqueue` in viewModelScope with `keepUnsaved` on any throw (`AppViewModel.kt:399-411`, `:422-431`). They are not WorkManager jobs, so if the process is killed mid-operation nothing writes a failure reason. *Unconfirmed:* whether Unsaved scans then lists the session without a reason.
- **(P2) Google AI Scanner import:** `importScan` runs in `operations.enqueue` with no try/`keepUnsaved` (`AppViewModel.kt:322-336`). If the copy or render fails, the scanner's returned JPEGs are not kept under Unsaved scans. *Unconfirmed:* how long ML Kit's result URIs stay readable after a failure.
- **(P3) Worker early exits:** missing session photos → message and `Result.success()` with no `SESSION_IMPORT_FAILED` marker and no clean-up (`ImportScanWorker.kt:91-94`). An unreadable request file → failure notification but no marker (`:65-71`).
- **PDF import** cleans temp copies in `finally` (temp/unlocked files in `cacheDir`, `data/DocumentImporter.kt:108-109`) and starts an `ImportMarker` (`:106`). I did not read the end of the function to confirm.

### Inferences
- Running the ML Kit import through `ImportScanWorker`, after copying the result JPEGs into a session folder first, would give it the same durability as camera scans.

### Gaps
- Process death during `operations.enqueue` (Add page, Retake, ML Kit, gallery) was not traced through `operations` / `OperationForegroundService`.

## Q5. Changes that would make the mapping simpler and safer (ranked by value / risk)

### Takeaway
Most of the value is in one "how a new page starts" helper and one "start a scan" function that every entry point
calls. Both are small, low-risk changes that existing unit-test seams can cover.

### Cited Findings (evidence above; proposals are mine)
1. **One `NewPageDefaults` (filter + adjustments) used by camera, ML Kit, gallery and share-Never.** High value, low risk. Change `AppViewModel.importImages` (`:338-349`) to pass `List(n){ defaultFilter ?: DOCUMENT.defaultFilter }`, or move the fallback into `DocumentImporter.createDocument` (`:322`). Tests: `DocumentImporter` unit test that gallery pages get `default_filter` / AUTO; a test that share with review NEVER gives the same filter as share with review.
2. **Send every camera navigation through `startScan`** (shortcut/widget/tile `ScanProApp.kt:223-228`, Scan another `ScanProNavHost.kt:207,400`). Keep explicit-mode requests (ID card, Book, QR) native. High value, low risk. Test: extend the existing `scanDestination` tests (`scanner/CompatScanner.kt:171`) to cover a `ScanRequest` → destination mapping.
3. **Make the camera's Google AI button context-aware.** Hide it when `appendTo`, `retake`, `returnsToTools` or `incoming` is set, or pass the target through. When a folder is set, pass the folder to `importScan`. Files: `ScanProNavHost.kt:335-365`, `CameraScannerScreen.kt:2050-2065,2128-2132`, `MainActivity.startCompatibilityScanner`, `DocumentImporter.importScan`. Medium value, low risk. Test: a Robolectric test that the AI button is absent in append and retake.
4. **ML Kit import via `ImportScanWorker` (or `keepUnsaved` on failure).** Medium value, medium risk (touches the save path). Files: `AppViewModel.kt:322-336`, `work/ImportScanWorker.kt`. Test: a failing importer keeps the pages under Unsaved scans.
5. **One `ScanLimits` object** replacing the literal 100s and 300s (`CameraScannerState.kt:184`, `MainActivity.kt:137`, `AppViewModel.kt:444`, `CompatScanner.kt:205`, `DocumentImporter.kt:138`, `model/Limits.kt:3`), and a cap in `mergePhotoBatches`. Low risk. Test: a constants test that the camera, picker and ML Kit limits are equal.
6. **Typed default mode** (`sealed CameraStart { Mode(ScanMode); Qr }`, or at least `CAMERA_QR` everywhere) instead of raw "QR" strings. Low risk.
7. **Align the defaults:** `PdfQuality` KDoc versus HIGH, the DB/backup fallbacks (BALANCED), and the composable default `ReviewMode.ALWAYS` versus WHEN_NEEDED. Docs and tests only; changing the DB fallback needs a deliberate decision.
8. **Docs:** fix `LibraryScreen.kt:152` and `PROJECT_CONTEXT_FOR_AGENTS.md:172`. Check `:translate` before deleting the nine unused strings.

### Inferences
- Proposals 1-3 together would make the engine, default filter and Enhance settings behave the same from every Scan button and import. That is the main gap the owner's question points at.

### Gaps
- None of these changes was built or tested. Proposals 1 and 2 change visible behaviour (gallery pages would gain a filter, shortcuts would open the Google scanner), so the owner should confirm them first.
