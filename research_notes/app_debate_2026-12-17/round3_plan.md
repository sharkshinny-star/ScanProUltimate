# Round 3: market gaps, phone-maker compatibility, capture quality, stability, and the build waves after UX waves 2-5

2026-12-17, read-only planning at `880ef717`. No code edited, no Gradle run, nothing tried on a phone. Line numbers are
at `880ef717`. Anything about speed, smoothness or battery is read from the code, **not measured** (no phone or
emulator in the cloud). It builds on `r2_final_report.md`, `ux3_build_plan.md` (U1-U38, waves 1-5),
`docs/planning/FEATURE_MATRIX.md` (R147-R156), `docs/ROADMAP_2_0.md` and the market note in
`research_notes/Scan quality and after scan experience/market_after_scan_ux.md`. None of that is repeated here.

## In short (for the owner)

- **The app already has most of what the leaders sell.** It has compare, sign with a saved-signature library, fill and
  sign for scanned forms, Excel export from the word boxes (`data/DocumentExporter.kt:128`), business cards to contacts,
  QR history, read aloud (`core/speech/ReadAloud.kt`), a widget and a quick tile, locked folders, a manual eraser and
  automatic finger fill. What is still missing is mostly **automatic page quality**: flattening curved book pages
  automatically, removing folds and glare, picking the best frame, and finding the page reliably on your own photos
  (5 of 14 today).
- **The new features worth adding, all offline:** receipts and expenses (date, total and GST read out, then exported as
  a sheet), a pen-ink remover (lifts blue or red handwriting off printed pages), several receipts or cards in one shot,
  a "remind me" for due and expiry dates, and quick fill-and-sign stamps (tick, cross, date, initials).
- **Phone-maker risks that remain:** Xiaomi, Oppo, Vivo and Realme phones can hold back text reading and imports until
  the app is opened again (the jobs are not marked urgent). Phones whose main camera cannot focus close blur small
  cards and receipts. Huawei phones without Google services get no QR or text reading in the Play build. Low-memory
  phones still take full HD photos.
- **Needs you:** new photos (folded pages, glare, dark desks, receipts) for the quality work, a phone for every camera
  item, and a yes or no on three new dependencies (QR reader ZXing, about 0.5 MB; book flattener UVDoc, about 30 MB;
  person cut-out for ID photos). The plan below runs without them and keeps each behind a switch.

## 1. Feature gaps against the market leaders (2025-2026)

### 1a. What the leaders added recently (cited)

- **Google Drive / Files scanner (Play services, on-device):** in the September 2025 redesign, auto capture, crop,
  rotate, filters and shadow erasing [S1][S2]. In June 2026, smart batch scanning (several pages in quick succession;
  "three adjacent pages were captured almost at once and saved as separate documents"), duplicate detection,
  auto-best-frame (swaps a blurry capture for the best frame) and Material 3 Expressive. It needs at least 8 GB of RAM
  [S3].
- **Adobe Scan (Android release notes):** May 2025 AI Assistant (questions with citations); August 2025 generative
  summary. November 2025: every capture and import is **straightened by default**, with curvature adjustable per page
  in crop. February-April 2026: curvature correction works without all four edges visible, and on-device OCR for Hindi
  and others [S4]. Cleanup ("erase stains, marks, creases, even handwriting") and magic eraser are for subscribers.
  Finger removal at page edges is on iOS [S5]. Free OCR is limited to 5 pages per scan on Android since January 2026
  [S5].
- **CamScanner:** Smart Erase (manual selection of handwriting or objects), Excel conversion with a table preview and
  editing, an ID Photo Maker (white background), and AI features announced in January 2025 [S6][S7].
- **Genius Scan:** expense reports with VAT detection (7.23, November 2024) [S8].
- **Microsoft Lens:** retired from late 2025. Its replacement (Microsoft 365 Copilot scan) lacks business card to
  OneNote, read aloud and Immersive Reader [S9][S10]. Lens users are looking for a free, private scanner now.
- **iLovePDF mobile:** scan to PDF on the device, OCR, PDF to Excel and Office, sign, fill and sign [S11]. **Xodo:**
  fill and sign, annotate, scan, convert [S12]. **PDFelement:** marketed on OCR and e-signatures (vendor pages only)
  [S13]. **Apple Notes:** auto capture, then Retake or Keep, with no name or format step
  (`market_after_scan_ux.md` §1.10).

### 1b. Gaps that fit offline-first (ranked by value per effort)

"Dep" = new dependency or model; every one needs the owner's yes (priority rules: no new dependency without it).

| # | Feature | What we have (evidence) | User value | Effort | Risk | Dep / model |
|---|---|---|---|---|---|---|
| G1 | **Auto-best-frame in auto-capture batches** (Google 2026 [S3]) | Manual shutter waits 250 ms for a steadier frame (F557, `scanner/ShutterSteadyWait.kt`); blur burst `MAX_EXTRA` 2; R149 open | Fewer soft pages without retakes | M | L | none |
| G2 | **Receipts and expenses**: merchant, date, total, tax/GSTIN card plus "Export expenses" (XLSX/CSV) across selected receipts (Genius [S8]) | `DocumentIntelligenceEngine.issuer/total` (`intelligence/DocumentIntelligenceEngine.kt:147,166`); no tax, no multi-receipt sheet | High for small businesses and GST in India | M | L | none (reuses `XlsxExporter`) |
| G3 | **Pen-ink remover**: lift blue or red ballpoint off black print (worksheets, forms filled in pen); CamScanner sells this as handwriting removal [S6] | Manual eraser with inpaint (`feature/document/EraserDialog.kt:75`) only | Medium-high (students, re-using forms) | M | M (coloured print) | none (OpenCV colour separation plus inpaint) |
| G4 | **Fold and crease removal** (Adobe Cleanup [S4], r1_quality item 4) | Light map at 600 px cannot follow a crease (`imaging/AutoEnhance.kt:403`); B&W draws the crease as a black line | High: folded letters and bills are common | M | M (ruled lines) | none |
| G5 | **Automatic curve flattening for books** (Adobe default since November 2025 [S4]) | Manual Coons patch (`imaging/CurvedPage.kt`), `CurveDetector.kt`; R148 open | High for students | L | M-H (speed on low-end phones, size) | UVDoc: MIT code, weights very likely MIT but **to confirm**, about 30-32 MB [S14][S15]. Alternative: text-line dewarp in OpenCV (no model, M-L) |
| G6 | **Several receipts or cards in one photo**, saved as separate pages (Google batch [S3]) | Detector returns one quad per frame | Medium (expenses, ID front and back on a table) | L | M (false splits) | none |
| G7 | **Two-shot glare removal** (Lens-style; Adobe glare [FEATURE_MATRIX A4]) | Conservative glare treatment F445; R150 open | Medium (glossy forms, laminated IDs) | M-L | M (alignment ghosts) | none (OpenCV ECC or homography) |
| G8 | **Table review before Excel export**: ruled-line grid detection plus a grid preview | `OcrLayout.table(words)` already builds rows (`data/DocumentExporter.kt:128`) | Medium (bank statements, mark sheets) | M | L | none |
| G9 | **"Remind me" for due and expiry dates** (bills, insurance, ID expiry) | Dates found by intelligence; no reminder | Medium, low effort | S-M | L (never automatic; local notification or calendar insert intent) | none |
| G10 | **Fill and sign quick stamps**: tick, cross, date, initials (Xodo, Adobe Fill & Sign [S12]) | Not found by grep in `PdfAnnotateTools.kt` or `FillScanEditor`; **verify first** | Medium | S | L | none |
| G11 | **ID / passport photo maker** (CamScanner [S7]) | none | Medium in India (forms); off the core scanner | M | M | Person segmentation model (ML Kit selfie segmentation or a LiteRT model): size and licence to check |
| G12 | **On-device summary and Q&A with a small model** (Adobe AI Assistant [S4]) | Extractive summary and `answer()` (`DocumentIntelligenceEngine.kt:82`) | Medium; flagship phones only | L | M (AICore availability, Play services) | Gemini Nano through ML Kit GenAI (on device, flagship only); **park** |
| G13 | Handwriting text recognition | ML Kit Latin reads neat print-like handwriting only | Low-medium | L | H | No small, licence-clean offline model fits; **do not plan** |
| G14 | Indian-script OCR (te, kn, ta, ml) | Notice only; **O16 decided "not now"** | High for this market | L | M | Parked by owner decision; do not reopen |
| G15 | Wear OS | none | Very low for a scanner | n/a | n/a | **Do not plan** |
| G16 | Foldable tabletop book mode (phone half-folded as a stand) | List-detail on wide screens (`navigation/ListDetail.kt`); no `FoldingFeature` | Low (novelty) | M | M | window library (already transitive?) |
| G17 | Auto-copy each saved PDF to a chosen folder | none | High for power users | M | **Conflicts with the owner's "one copy only" decision** (`PROJECT_CONTEXT_FOR_AGENTS.md` §8) | Owner decision only; not planned |

Already present, so **not gaps**: compare, signature library, fill and sign, smart titles (U36 chips planned), QR
history, widget, quick tile and shortcuts, locked folders, duplicate-page notice (F553), page-turn capture in Book mode,
read aloud, business card to contact (`core/ui/ContactIntents.kt`), share target for PDFs and images
(`AndroidManifest.xml:81-94`), the photo picker (`MainActivity.kt:310`).

## 2. Phone-maker (OEM) compatibility, read from the code

| # | Area | What the code does today | Risk | Fix |
|---|---|---|---|---|
| C1 | **Battery killers (Xiaomi/HyperOS, Oppo/Realme/ColorOS, Vivo, OnePlus)** | Import and text-reading workers are plain one-time requests, **not expedited** (`work/ImportScanWorker.kt:239-244`, `work/ScanTextWorker.kt:95-100`). They call `setForeground` from inside `doWork` (`ImportScanWorker.kt:113,131`, under `runCatching`) | **M-H.** On these ROMs a job queued just before the user leaves can wait until the app is reopened. The scan then sits under "Unsaved scans" or without text. A refused foreground start is swallowed | Mark the import `setExpedited(RUN_AS_NON_EXPEDITED_WORK_REQUEST)` and give it `getForegroundInfo()` (needed on Android 11 and older). On API 31+ record `WorkInfo.stopReason` and show a one-time, plain card: "Your phone stopped ScanAnyTime in the background", with that maker's battery steps (static text, no link fetch). Text reading stays normal priority |
| C2 | **Foreground-service limits (Android 15-17)** | `dataSync` on both services (`AndroidManifest.xml:128-136`); `onTimeout` stops cleanly (`core/operations/OperationForegroundService.kt:78-82`); a refused start is handled (`:44-48`) | L | Keep. User-initiated data-transfer jobs **require a network constraint**, so they do not fit offline work. Optional: on API 35+ use `mediaProcessing` for image and PDF conversion. It has its own 6-hour budget [S16] |
| C3 | **Close-focus cameras** (Samsung Ultra, Xiaomi 1-inch sensors, many 50-200 MP mains focus at 10-20 cm or more) | Always `DEFAULT_BACK_CAMERA` (`scanner/ui/CameraScannerScreen.kt:1612-1616`); the zoom starts at 1x; `LENS_INFO_MINIMUM_FOCUS_DISTANCE` is never read | **M.** ID cards and small receipts held close come out soft; the user is never told to move back | Read the minimum focus distance through `Camera2CameraInfo` (as `scanner/CaptureSizes.kt:57` already does for sizes). For ID, receipt and card modes on such phones, start at about 1.5-2x zoom and say "Hold the phone a little further away". On many logical cameras the zoom ratio switches lenses. **Phone needed** |
| C4 | **Cheap LIMITED or LEGACY cameras (MediaTek Realme, Vivo, Tecno)** | Step-down from three streams to two on stream-config errors (`scanner/CameraSetup.kt:38-84`); 4:3 everywhere; analysis 1280x960 | L | Keep. Add the camera's hardware level and the chosen `CameraSetup` to `AppDiagnostics` so a report says which path ran |
| C5 | **No Google Play services (Huawei, some China ROMs)** | Compat scanner hidden (`CameraScannerScreen.kt:407-412`); OCR throws a readable "needs Play services" (`imaging/OcrEngine.kt:100-104`); QR says it cannot run | **M** for those users: no QR and no text at all in the Play build | (a) ZXing core as a QR fallback when Play services is missing (Apache-2.0, about 0.5 MB; **new dependency**). (b) Document the existing `-Pscanpro.bundledMl=true` build as the AppGallery/sideload build (OCR without Play services) |
| C6 | **Google AI Scanner on low-RAM phones** | Start-intent failure → "Unavailable… use ScanAnyTime Scanner" message (`MainActivity.kt:688-700`), each time | L | Remember the failure per install. Offer to switch the engine setting once (the user taps); never switch it silently |
| C7 | **Low-RAM / Android Go (2-3 GB)** | `DeviceMemory.isLow` caps HD page render and tool concurrency (`core/util/DeviceMemory.kt`, `imaging/ImageProcessor.kt:70`, `core/concurrent/BackgroundWork.kt:37`); `largeHeap="true"` (`AndroidManifest.xml:53`) | **M.** HD capture is still offered on low phones (`scanner/ui/CameraScannerState.kt:115`), so a 48-50 MP JPEG is written and decoded at least once per page | When `isLow`: HD off by default and the switch shown with "uses more memory". Check `decodeScaled` sampling for 50 MP input. Measure with R254 on a 3 GB phone |
| C8 | **Edge-to-edge (forced from Android 15; targetSdk 37)** | `enableEdgeToEdge` with explicit styles (`MainActivity.kt:217,290-295`) | L-M: dialogs and sheets in landscape with 3-button navigation and a cutout are the usual leaks | Robolectric inset sweep: 10 key screens × (gesture nav, 3-button nav landscape, cutout landscape), asserting that no clickable node sits under a system bar |
| C9 | **Predictive back** | Opted in (`AndroidManifest.xml:51`); 29 `BackHandler`s, no `PredictiveBackHandler` | L | Keep `BackHandler` only where it must intercept. Optional: `PredictiveBackHandler` on review, crop and sheets for the system animation |
| C10 | **Large screens and foldables (Android 16+ ignores orientation and resizability locks at 600 dp and wider)** | `configChanges` covers size and orientation (`AndroidManifest.xml:72`); list-detail exists | M: camera preview and review in a square inner display (unfolded) and in a half-screen split are untested | Robolectric renders of the camera controls and review at 840x900, 600x960 and 1280x800; device check on a foldable or emulator |
| C11 | **16 KB pages** | `scripts/ci/check-16kb-alignment.sh`: 16 libraries, 0 misaligned (`BUILD_AND_TEST.md:179`) | L | Keep it in the release gate; re-run after any native or LiteRT bump |
| C12 | **Storage and permissions** | Photo picker (no media permission); SAF for import and export; All files access off in Play (`AndroidManifest.xml:23-36`); notifications asked after the first save (W2-G) | L | None |

## 3. Capture and filter quality: next steps, ranked

The baseline is gentle Enhance (U15, F636, F639) and the classical finder at 5/14 owner photos under 2 % corner error
(T106). Gains are expected, **not measured**. Each item goes behind a switch, with `scan-bench` and EnhanceBench floors
as gates.

| Rank | Option | Expected gain | Effort | Size cost | Needs |
|---|---|---|---|---|---|
| Q1 | **Page finder on real photos (R206, R97, R106)**: (a) new candidate generators for dark scenes and pages running off the frame (R206 traced that the true page is not among the candidates); (b) retrain the licence-clean T106 network on synthetic data plus the owner's photos, gated hybrid (classical first) | Biggest: a wrong crop spoils every filter. Hybrid val 97/112 vs 93 classical; owner-test is the target | L | 186 KB model today; a larger U-Net about 1-4 MB | **30-40 owner photos**, phone latency check |
| Q2 | **Corner-heatmap stage** (DocAligner-style, Apache-2.0 per a listing [S17]; weights licence and size **to confirm**) as the second opinion in the hybrid | Better corners when edges are weak or the page is partly hidden | M-L | about 2-10 MB (unconfirmed) | Licence check, owner yes |
| Q3 | **Exposure over the page**: AE metering region on the quad (2-4 points) plus +0.3 EV when the page fills more than half the frame and there is no glare (`scanner/CaptureAssist.kt:224-245` meters one point) | Whiter paper at capture → Enhance lifts less → less grain | M | 0 | Phone A/B (paper level, grain) |
| Q4 | **Close-focus zoom** (C3) | Sharp ID cards and receipts on modern big sensors | S-M | 0 | Phone |
| Q5 | **Crease and fold removal** (G4): edge-aware upsampling of the light map (guided filter on a text-closed 1200-1600 px grey); for B&W, erase faint long lines that are neither ruled nor table lines | Folded letters lose the band and line | M | 0 | Owner photos of folded pages |
| Q6 | **Auto-best-frame** (G1): keep the last 1 s of analysis sharpness; if the capture scores worse than the best recent frame by a margin, take one more shot automatically (auto-capture only) | Fewer soft pages in batches | M | 0 | Phone |
| Q7 | **Full-resolution corner re-fit** (r1_quality 10): narrow-band edge fit on the still | Cuts the 20 px tail (mean 0.40 % vs median 0.15 %) | M | 0 | Bench only |
| Q8 | **Torch logic**: suggest the torch when the scene luma is low and the outline is unsteady; never fire the flash on glossy pages when glare is detected (a flash on gloss makes a hot spot) | Dim rooms | S | 0 | Phone |
| Q9 | **Two-shot glare removal** (G7) | Laminated IDs, glossy forms | M-L | 0 | Phone, owner photos |
| Q10 | **Automatic book flattening** (G5): text-line dewarp first (no model); UVDoc only if that falls short | Curved book pages | L | 0 or about 30 MB | Owner book photos, owner yes for size |
| Q11 | Multi-frame low-light denoise (3 shots, align, median) | Small; the phone's own multi-frame noise reduction already runs in `CAPTURE_MODE_MAXIMIZE_QUALITY` (`CameraScannerScreen.kt:1588`) | L | 0 | Phone; **lowest priority** |

## 4. Smoothness and stability risks not yet covered

Covered elsewhere and not repeated: r1_performance 1-10 and X1-X8, r1_stability S1-S10, and R332 items 11-34 (built).

| # | Risk | Where | Why | Fix | Effort |
|---|---|---|---|---|---|
| P1 | `runBlocking` around a coroutine `Mutex`, inside `synchronized` | `data/DocumentStore.kt:324` (`underMetadataLock`), used at `:267,:286` | A blocked thread waits on a suspending lock: with Dispatchers.IO starvation or a main-thread caller this risks an ANR or a deadlock | Make the callers suspend and use `metadataLock.withLock` directly, or switch to a plain `ReentrantLock`. Add a StrictMode or `Looper` assert in debug | S-M |
| P2 | `runBlocking { settings.lockedFolders.first() }` per undo-persistence call | `data/DocumentStore.kt:92` | A DataStore read on every undo save; blocks the calling thread (main if an edit is applied from UI code) | Read from a cached `StateFlow.value` kept by `SettingsStore` | S |
| P3 | Camera screen as one 2,507-line composable with 51 state objects | `scanner/ui/CameraScannerScreen.kt` (R313 started the state holder) | Wide recomposition scopes while the analyser updates; cannot be measured here | Continue R313: move the controls, the overlay and the captured strip into skippable children with stable parameters. Check with the composition-tracing Perfetto view on a phone | M |
| P4 | Viewer with 41 state objects and one `renderLock` for page size and render | `feature/viewer/PdfViewerScreen.kt:250,290,314,438` | Opening a 500-page PDF measures pages under the same lock that renders, so the first frames wait | Read page sizes once in a background pass and cache them; render under the lock only (with X6, the fling scale) | M |
| P5 | Workers not expedited (C1) | `work/ImportScanWorker.kt:239`, `work/ScanTextWorker.kt:95` | "Saved" scan without pages or text on aggressive ROMs | C1 fix | S |
| P6 | HD capture on low-RAM phones (C7) | `scanner/ui/CameraScannerState.kt:115` | OOM or a GC stall during batch capture on 3 GB phones | C7 fix | S |
| P7 | `largeHeap="true"` | `AndroidManifest.xml:53` | Longer GC pauses; OEM killers target big background apps | Keep until R254 measures; then decide | S (after measurement) |

## 5. Build plan: waves 6-10 (after UX waves 2-5)

Rules as in `ux3_build_plan.md` §3: new strings in `values*/strings_r3_<package>.xml` in all six locales (en, hi, te,
kn, ta, ml), British English; bounded sizes and a Robolectric layout test for any UI; compile and unit tests per
package, the release build once before the push; the four reference files updated; colours, theme and the launch
animation untouched; every new behaviour behind a switch or a fallback. Packages in one wave own disjoint files.

### Wave 6: compatibility and stability (no new dependency, cloud-buildable)

| Package | Items | Files owned | Acceptance tests | Effort | Phone |
|---|---|---|---|---|---|
| **W6-A Background survival** | C1, P5 | `work/ImportScanWorker.kt`, `work/ScanTextWorker.kt`, new `work/BackgroundStopNotice.kt`, `strings_r3_background.xml` | Unit: the import request is expedited with the fallback policy; `getForegroundInfo` returns the shared notice; stop-reason → message mapping; the card is shown once and is dismissible (layout test at 200 %) | S-M | Device check on a Xiaomi or Oppo (R-row) |
| **W6-B Locks without runBlocking** | P1, P2 | `data/DocumentStore.kt`, `data/SettingsStore.kt` (cached locked-folder value only) | Existing DocumentStore suites green; a new concurrency test (two edits plus a save, no deadlock within 5 s); a debug assert that this is not the main thread | S-M | No |
| **W6-C Low-memory defaults** | C7, P6, C6 | `scanner/ui/CameraScannerState.kt` (HD default), `scanner/CameraSetup.kt`, `core/util/DeviceMemory.kt`, `scanner/CompatScanner.kt` (remember unavailability) | Unit: `isLow` → HD off by default, switch still offered; Google scanner failure remembered, engine never changed without a tap | S | 3 GB phone (R254) |
| **W6-D Insets and window-size sweep** | C8, C10 | tests only (`app/src/test/.../ui/InsetsSweepTest.kt`, `WindowSizeSweepTest.kt`); fixes go to a follow-up per screen owner | No clickable node under a system bar in 10 screens × 3 inset set-ups; camera controls and review bounded at 840x900, 600x960, 1280x800 | M | Foldable or emulator for sign-off |
| **W6-E Diagnostics for camera paths** | C4 | `core/diagnostics/AppDiagnostics.kt` | Report lists the hardware level, the chosen `CameraSetup`, minimum focus distance and Play services state | S | No |

### Wave 7: capture quality (needs a phone; several need the owner's photos)

| Package | Items | Files owned | Acceptance tests | Effort | Needs |
|---|---|---|---|---|---|
| **W7-A Close focus** | C3, Q4 | new `scanner/CloseFocus.kt`, `scanner/CaptureSizes.kt`, the zoom block of `CameraScannerScreen.kt` (about `:1680` and `:1834`; after W2-A lands) | Pure `startZoom(minFocusDistance, mode)` unit table; hint text string present in six locales | S-M | Phone |
| **W7-B Page metering** | Q3, Q8 | `scanner/CaptureAssist.kt`, `scanner/ui/CameraControls.kt` (torch suggestion) | Unit: metering points inside the quad; EV bias only when the area exceeds 0.5 and there is no glare; flash never `ON` on glare | M | Phone A/B (paper level, grain) |
| **W7-C Best frame** | Q6, G1 | `scanner/ShutterSteadyWait.kt`, new `scanner/BestFrame.kt` | Unit: ring buffer, margin rule, at most one extra shot, auto-capture only | M | Phone |
| **W7-D Crease and fold** | Q5, G4 | `imaging/AutoEnhance.kt`, `imaging/MatFilters.kt` | EnhanceBench crease scene improves and the other floors hold; ruled-page and table fixtures keep their lines | M | **Owner's folded-page photos** |
| **W7-E Corner re-fit** | Q7 | new `scanner/CornerRefine.kt`, call site in `OpenCvScanProcessor.kt` | scan-bench mean corner error falls, no floor drops | M | Bench only |
| **W7-F Page finder 2** | Q1, Q2 | `scanner/DocumentEdgeDetector.kt` (candidate generators), `scanner/DocumentMlScorer.kt`, `DocumentSegmenter.kt`, `scripts/ml-detector/` | DocScanner dev not below 93/112; owner-test above 5/14; no new no-page crops; latency on a phone under budget | L | **30-40 owner photos**, phone, licence check for Q2 |

W7-D and W7-E can run in parallel with W7-A to W7-C. W7-F runs alone, because it owns the detector, and needs W2-B
(which edits `DocumentEdgeDetector.kt`) to have landed.

### Wave 8: new features (cloud-buildable, offline)

| Package | Items | Files owned | Acceptance tests | Effort | Needs |
|---|---|---|---|---|---|
| **W8-A Receipts and expenses** | G2 | new `intelligence/ReceiptFields.kt`, new `feature/library/ExpenseExport.kt` (multi-select action, after W3-A), `strings_r3_receipts.xml` | Parser fixtures: ₹ and $ totals, GSTIN, dd/mm and mm/dd dates, Hindi digits; XLSX round-trip; the action bar slot is bounded | M | Owner receipt photos for tuning (optional) |
| **W8-B Pen-ink remover** | G3 | new `imaging/InkRemoval.kt`, one filter entry in `feature/document/AdjustmentsDialog.kt` | Synthetic page: blue and red strokes gone, black print kept (SSIM floor); coloured logos untouched when "keep colour print" is on | M | Owner photos of filled forms |
| **W8-C Table review** | G8 | `intelligence/OcrLayout.kt`, new `feature/document/TablePreviewSheet.kt` | Ruled-grid fixture → correct cell count; preview grid bounded in the sheet; export unchanged when the preview is skipped | M | No |
| **W8-D Remind me** | G9 | new `work/DateReminders.kt`, a chip in `feature/document/ScanSavedSheet.kt` (after W2-I and W4-D) | Never scheduled without a tap; works without the notification permission (calendar insert intent fallback); cancelled when the document is binned | S-M | No |
| **W8-E Fill and sign stamps** | G10 | `feature/tools/edit/FillScanEditor.kt`, `imaging/PdfFillScanTools.kt` | Verify absence first; tick, cross, date (locale format) and initials placed and flattened; layout test of the stamp row | S | No |
| **W8-F Several items in one shot** | G6 | new `scanner/MultiPageFinder.kt`, the review entry point (after W2-A) | Synthetic scenes with 2-4 receipts → that many quads; off by default; one-page scenes unchanged on scan-bench | L | Phone, owner photos |

### Wave 9: smoothness on a phone (measure first, then change)

| Package | Items | Acceptance | Needs |
|---|---|---|---|
| **W9-A Profiles and numbers** | R167: generate the baseline and startup profiles on a device; run the macrobenchmark; fill `BUILD_AND_TEST.md` | Cold start, frame times for capture → saved and the viewer fling, recorded with the commit | Phone |
| **W9-B Camera recomposition** | P3 (continue R313) | Composition counts per frame halved in the trace; no behaviour change (characterisation tests) | Phone for the trace |
| **W9-C Viewer** | P4, X6 | First page of a 500-page PDF visible without waiting for all page sizes; fling scale lower | Phone |
| **W9-D PreviewView mode A/B** | X3 (`CameraScannerScreen.kt:435`) | PERFORMANCE vs COMPATIBLE: power, latency, the fade-in kept or replaced | Phone |

### Wave 10: needs the owner's yes (dependencies, size, decisions)

| Package | Item | Ask |
|---|---|---|
| W10-A | ZXing QR fallback without Play services (C5a) | New dependency, Apache-2.0, about 0.5 MB |
| W10-B | AppGallery/sideload build with bundled ML (C5b) | Distribution choice |
| W10-C | Book flattening model (Q10/G5, UVDoc) | About 30 MB, weights licence confirmed in writing first |
| W10-D | ID photo maker (G11) | Segmentation model, size and licence |
| W10-E | Two-shot glare (Q9/G7) | UI: a second guided shot |
| Parked | G12 (on-device LLM), G13 (handwriting), G14 (Indic OCR, O16), G15 (Wear), G16 (tabletop), G17 (auto-copy: conflicts with "one copy only") | Not planned |

## 6. What cannot be judged in the cloud

Every camera item (C3, C4, Q3-Q11), battery killers (C1), foldables (C10) and all smoothness numbers (wave 9). Each
built item gets an R row "device check", as before. No speed or smoothness claim is made here.

## Sources (fetched 2026-12-17)

- [S1] Google Workspace Updates, new document scanning UI in Drive mobile (2025-09): https://workspaceupdates.googleblog.com/2025/09/new-document-scanning-ui-google-drive-mobile.html
- [S2] TechRadar, Google Drive scanning update: https://www.techradar.com/pro/google-is-making-scanning-documents-with-your-phone-actually-not-an-awful-experience
- [S3] heise, Android document scanner: batch scanning, duplicate detection, auto-best-frame (2026-06): https://heise.de/-11313237 ; 9to5Google (2026-05-29): https://9to5google.com/2026/05/29/google-drive-document-scanner-wide/
- [S4] Adobe Scan Android release notes: https://www.adobe.com/go/scan-android-release-notes
- [S5] Adobe Scan iOS release notes: https://www.adobe.com/devnet-docs/adobescan/ios/en/releasenotes.html ; Play listing: https://play.google.com/store/apps/eventdetails/4828592707515006286
- [S6] CamScanner App Store listing (Smart Erase, Excel table preview): https://apps.apple.com/app/id388627783
- [S7] CamScanner AI announcement (2025-01): https://manilatimes.net/2025/01/08/tmt-newswire/globenewswire/camscanner-elevates-ai-offerings-for-smarter-work-and-learning-in-2025/2033275 ; overview incl. ID Photo: https://www.lilachbullock.com/what-is-camscanner/
- [S8] Genius Scan release history (APKMirror): https://www.apkmirror.com/apk/the-grizzly-labs/genius-scan-pdf-scanner-2/genius-scan-pdf-scanner-2-7-25-0-release/
- [S9] Microsoft Support, Lens retirement: https://support.microsoft.com/en-au/topic/f159cdf7-b6ef-4acc-9f69-8b7538d69413
- [S10] 9to5Mac on Lens features missing from Copilot: https://9to5mac.com/2025/08/08/microsoft-will-soon-discontinue-its-excellent-pdf-scanner-app/
- [S11] iLovePDF platforms (2025): https://www.ilovepdf.com/blog/pdf-web-or-desktop ; App Store: https://apps.apple.com/app/id1207332399
- [S12] Xodo mobile guide: https://www.xodo.com/blog/how-to-use-xodo-pdf-reader-and-editor-mobile-app
- [S13] Wondershare PDFelement Android (vendor): https://pdf.wondershare.com/mobile-app/free-pdf-expert-for-android.html
- [S14] UVDoc repository: https://github.com/tanguymagne/UVDoc ; paper (CC BY 4.0): https://arxiv.org/abs/2302.02887v2
- [S15] UVDoc size, PaddleOCR model list (about 30.3 MB): https://www.paddleocr.ai/v3.4.1/version3.x/model_list.html ; https://huggingface.co/PaddlePaddle/UVDoc/tree/main
- [S16] Android foreground service timeouts: https://developer.android.com/develop/background-work/services/fgs/timeout
- [S17] DocAligner listing (Apache-2.0): https://awesome.ecosyste.ms/projects/github.com%2Fdocsaidlab%2Fdocaligner ; https://pypi.org/project/docaligner-docsaid/
