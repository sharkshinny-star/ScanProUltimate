# ScanAnyTime architecture (formerly ScanPro Ultimate)

> **Naming (F635, 2026-12-13):** the product is ScanAnyTime (the Play Store title is "Document Scanner - ScanAnyTime"). Code identifiers keep the old name on purpose so installs, data and backups carry over: application id `com.scanpro.android`, namespace `com.example.scanpro`, `ScanProApp`/`ScanProApplication`/`Theme.ScanPro`, `scanpro_*` resources, Room `scanpro-room.db`, the `.scanpro` backup extension and format, DataStore and Keystore names, WorkManager and log tags, PDF font names `ScanProUnicode*`, `scanpro.*` Gradle properties. Only user-visible text, `rootProject.name` and the new-file names (gallery folder, backup folder, QR files) changed. The app icon comes from `store/brand/document-scanner-pdf-converter-icon.svg`: `store/brand/build_icon.py` generates the launcher layers and `core/designsystem/BrandIconArt.kt`, which `BrandIcon.kt` draws for the in-app mark. The launch animation is not generated and keeps its own colours.

Last updated: 2026-12-10 (F480: Save to the original via `imaging/OriginalPdfReplace.kt`, `ScanProLoading`). Earlier 2026-12-10 (F454: Google's ML Kit document scanner (`scanner/CompatScanner.kt`, `play-services-mlkit-document-scanner`) stays by the owner's decision; the Mac's `isExpandedWindow`/`isShortLandscapeWindow` helpers were dropped with its duplicate P2-3, the cloud's `navigation/ListDetail.kt` is the tablet layout; no new dependency). Earlier: 2026-12-06 (T126 docs pass: PDF to PowerPoint classes marked deleted; Home tour restored F426; 40 MB budget dropped, litert-gpu removed). Earlier: 2026-12-02 (F310–F312 tool features and editor saving, section "Tools and Settings UI structure"). Earlier: 2026-11-05, after the security hardening commit. See also `AGENT_HANDOFF.md`, `BUILD_AND_TEST.md`, `AUDIT_FINDINGS.md`.
Last updated: 2026-12-02 (F308: phone-maker compatibility and smoothness: force-dark opt-out, worker pools at nice 9, `core/memory/MemoryTrim`, `scanner/CameraSetup`). Before that 2026-11-05, after the security hardening commit. See also `AGENT_HANDOFF.md`, `BUILD_AND_TEST.md`, `AUDIT_FINDINGS.md`.


**Security:** assets, entry points (exported components, intents, FileProvider paths, backups, app lock), accepted risks and the per-release penetration checklist are in [`THREAT_MODEL.md`](docs/security/THREAT_MODEL.md); keep it current when any of those change.

## 1. Product architecture

The app is deliberately offline-first. Network access is not required for the core scan-to-PDF path.

```text
feature/<screen>/   Route (stateful)  →  Screen (stateless Compose UI)
        ↑ StateFlow            ↓ events
feature/<screen>/   <Screen>ViewModel   (one per screen, @HiltViewModel)
        ↓                                ↓
core/operations/OperationRunner   data/DocumentLibrary  (single source of truth)
        ↓                                ↓
                 data/DocumentRepository
                    ├── Room + FTS
                    ├── ImageProcessor / OpenCV
                    ├── OcrEngine / ML Kit
                    ├── PdfExporter / PdfSecurity
                    ├── EncryptedDocumentPackage
                    └── file-system document workspace
```

The app follows the layered, package-by-feature structure recommended in Android's architecture guide:

- **UI layer (`feature/*`, `navigation/`, `ui/`)**: each screen has a stateful `*Route` that collects
  its ViewModel's `StateFlow`s and a stateless `*Screen` that only takes values and callbacks, which
  keeps screens previewable and testable. `navigation/ScanProNavHost.kt` owns the graph, and route
  strings live in `ScanProDestinations`. `ui/ScanProApp.kt` is the app shell (lock gate, snackbar,
  share effects). `navigation/ListDetail.kt` puts Files and the open document side by side on windows
  840 dp and wider (P2-3, F451).
- **ViewModels**: `AppViewModel` (activity: theme, lock, imports, app-wide events), `LibraryViewModel`,
  `DocumentViewModel` (document id from `SavedStateHandle`), `TrashViewModel`, `SettingsViewModel`.
- **`core/`**: `designsystem` (theme, shared components; `ToolDemos*.kt` the tool demonstrations (`ToolDemo`, `DemoScene`, `toolDemoScene(id)`), `PressTilt.kt` the 3D press response for cards; `DragHintAnimation.kt` is the press-and-hold reorder demonstration (`DragToReorderHint`, shown by `ReorderHintBanner` in tools); `InkColourPicker.kt` is the shared ink swatch row and hexagon colour picker (`InkColourRow`); `LoadingAnimations.kt` holds the only loading/processing indicators to use: `FileLoadingAnimation`, `ProcessingAnimation`, `LoadingShimmer`, `ScanBeamProgressBar`, `ProcessingDots`, Canvas-drawn, no animation library), `ui` (share/format helpers), `operations`
  (`OperationRunner` runs one long document job at a time on an application-scoped coroutine, so jobs
  survive leaving the screen, and publishes progress, messages and exports), `di` (Hilt modules).
- **Data layer (`data/`)**: `DocumentLibrary` exposes the active, trash and storage flows every screen
  observes and is refreshed after each operation; `DocumentRepository` is a facade that delegates (R9): `DocumentStore` holds the shared database access, per-document PDF locks, undo history, saving and PDF rebuilding; `DocumentCatalog`, `DocumentTrash`, `DocumentImporter`, `PageEditor`, `PageOrganiser` and `DocumentExporter` (all in `data/`) do the work on top of it. `LibraryRecovery` rebuilds documents from folders that have no database record (Settings → Backup). `DocumentStore.pageRenderer` (a `PageRenderer`) is the one place pages are drawn, so tests can replace the native image pipeline; `EditHistory` shares unchanged pages between undo steps and caps a document's history at about 6 MB. CI runs one job (`build`): Room schema check, unit tests, lint, Play bundle, sideload APKs and size report; it was briefly two parallel jobs (about 14 min but about 25 runner minutes) and went back to one to save the monthly Actions allowance.

Hilt supplies repository/database/settings/work dependencies. WorkManager is used for periodic library maintenance.

## 2. Scanner pipeline

The review screen ("Adjust page n") lets the user set a crop, a filter and brightness/contrast/saturation per page; all three travel with the photo URIs into `ImportScanWorker` (`KEY_CROPS`, `KEY_FILTERS`, `KEY_ADJUSTMENTS`) and are stored on the page by `DocumentRepository.importImages`, so the originals stay untouched and every choice can be changed later.

The primary scanner is `scanner/ui/CameraScannerScreen.kt`.

### Live path

1. CameraX binds `Preview`, `ImageCapture`, and `ImageAnalysis` to the lifecycle. If the phone's camera refuses that
   (CameraX finds no stream combination, or the camera reports `ERROR_STREAM_CONFIG`), `scanner/CameraSetup` steps down:
   first the standard 12 MP photo instead of HD's high-resolution mode, then two streams only (preview plus the photo, or
   plus the analysis frames in QR mode; no live outline, photos still cropped afterwards). The step that worked is kept
   for the process (F308).
2. Analyser receives YUV frames and extracts the Y plane into a greyscale OpenCV `Mat`.
3. Frames are rotated into display orientation.
4. `DocumentEdgeDetector` bounds analysis to a long side of roughly 900 px (bilinear down to half size, area averaging below; F161).
   `scanner/Steadiness.kt` decides when a page has held still: 350 ms and at least 4 frames, judged against the last moments, with up to 200 ms of lost frames bridged (F1041).
   `PageInspector` gives each captured photo one decode and one detection, shared by the crop outline and the quality notes.
5. Gaussian smoothing + adaptive Canny + morphology produce edge candidates.
6. Contours are approximated to convex quadrilaterals.
7. Candidates are scored by area, rectangularity, and opposite-edge balance.
8. Brightness and Laplacian variance supply low-light / blur guidance.
9. The stability tracker compares normalised corners over successive frames.
10. A stable, high-enough-confidence document can auto-capture; when is decided by `scanner/AutoCaptureGate.kt` (F406: re-arm rules, per-mode cooldown F409, same-page check, Book page turns via `PageTurnDetector`) (Auto is the default on a new install since F395; updates keep their choice or Manual).

### Final capture path

The preview quad is **not** blindly reused for export. A high-resolution image is saved first, then `OpenCvScanProcessor` detects the page again on a larger decoded image. Perspective correction uses that full-resolution second pass.

This two-stage design keeps preview analysis fast while protecting final scan quality.

**Around the shutter (T71, F370; `scanner/CaptureAssist.kt`, decisions unit-tested, nothing measured on a phone).**
Before the photo, focus and metering (AF + AE) run on the detected page's centre (where its diagonals cross, mapped to the
view as the outline overlay draws it); the shutter waits for the result for at most 700 ms, reuses a successful focus on
the same spot for 1.5 s, and leaves a tap-to-focus of the last 3 s alone. After it, when Flash is Off or Torch and the
photo's page scores under the blur limit (`PageQuality.photoSharpness`: the same 900 px, 5 × 5 blur and Laplacian as the
live detector), up to two more photos are taken within 1.5 s and the sharpest replaces the first (one rename). While the
page stays darker than the dark limit, `DarkRoomExposure` raises the exposure compensation one EV at a time (to +2 EV)
and takes it back once the scene is bright, unless the user moved the exposure slider or the torch is on.

### Page quality

`scanner/PageQuality.kt` judges a page as blurred (variance of the Laplacian on the page < 80), too dark (mean grey
< 45) or glary (largest solid patch of white from `glareLimit` up covering 1.5-60 % of the page; the limit is the paper's
median + 40, between 240 and 250, T71), with the same limits the live
detector uses. Live, `DocumentEdgeDetector` adds a glare hint (`Guidance.GLARE`) that never blocks auto-capture. After
capture, `CameraScannerScreen` runs `OpenCvScanProcessor.assessQuality` on every page in the background; the review
shows a notice with Retake above a flagged page and a mark on its thumbnail.

### After the scan

When a camera scan opens as a document, `DocumentScreen` shows `ScanSavedSheet` once: pages, size and a Searchable PDF
badge once text is read, the name, a smart action from `scanHighlight` (business card → Add to contacts via
`BusinessCardParser`; receipt/invoice with a total → Copy total via `DocumentIntelligenceEngine.total`), Share as PDF /
Copy text / Add pages, the other exports, and Scan another (camera, new document). All offline. On a phone the document screen has
a bottom bar (`DocumentActionBar`: Share, Page options, Add page; F396), whose Share opens the export sheet with Share PDF
first (F394); a wide window keeps Share in the top bar.

## 3. Manual crop

`CropEditorDialog.kt` stores four normalised corners. The editor includes:

- draggable handles
- a magnified loupe while dragging
- reset
- undo / redo
- perspective correction on commit

Normalised coordinates allow the crop to survive preview-size changes and be reapplied to the retained source.

## 4. Non-destructive page model

Each page keeps both:

- `sourcePath`: retained corrected/imported source
- `imagePath`: current rendered result

Edit state is metadata:

- crop quad
- filter
- manual rotation
- brightness / contrast / saturation
- annotation list

Changing a filter or adjustment re-renders from `sourcePath`; it does not repeatedly filter the already-filtered JPEG.

## 5. Enhancement

`ImageProcessor` contains the full-resolution and preview pipeline.

Auto enhancement uses:

- LAB luminance separation
- large-radius illumination estimation to suppress shadows
- luminance normalisation
- CLAHE
- bilateral filtering
- restrained unsharp masking

Additional modes include enhanced greyscale, local adaptive B&W thresholding, and whiteboard cleanup.

**Page regions and pale fills (F783).** Before a named filter evens the light, `imaging/PageRegions` marks printed photos and dark blocks (hard sides, unlike a shadow) so the light is not read off them, and `imaging/PaleFills` finds pale printed areas (table headers, tinted boxes) by their closed outline so they keep their grey. Both work on a small copy. Measured by `scan-bench quality`.

**Filter quality (T74, F371).** Three changes in `MatFilters` and `AutoEnhance`, each measured in `scripts/scan-bench` (`t74`):

- **Black and white** thresholds the shadow-flattened page with Sauvola's rule (k 0.07, statistics read on a copy of at most 1,000 px, the 8-bit threshold map enlarged, so the full-size cost is one comparison). A pixel is also required to be 3 % darker than the paper just around it (a closing of the statistics copy), so a wide band left by the light estimate is not ink. Solid blocks keep the old "below 128" rule. `adaptiveBlackWhite` (mean minus 14) stays as the reference rule of the equivalence tests.
- **Text-edge sharpening** (`sharpenText`) is an unsharp mask of the luminance only, added equally to the three channels, held between the smallest and largest luminance of the original within about 2 sigma, so it cannot ring: overshoot 0.0 against 2.0 grey levels for the plain mask. Amounts: Auto 0.80, Colour and Grey 0.70, Whiteboard 0.60.
- **Coloured paper** keeps its tint under Auto and Colour. `AutoEnhance.paperTint` decides from the paper's hue, saturation and brightness whether a tint is paper or light: warm hues (below 46 degrees), green or cyan up to 20 % saturation, tints under 8 %, and tints in a dim photo (paper brightness under 45 %) count as light and are removed as before; a yellow-green, pink or blue paper is kept, held to a saturation of 0.28 so the filters still recognise a page. `AutoEnhance` puts the tint back on the white paper last; `cleanPage` does the same for Auto and Colour on the enhanced base. Grey, Black and white and Whiteboard keep white paper. Manual tonal controls use a bounded colour matrix after the named filter.

**Colour fidelity (T98, F412).** `MatFilters.cleanPage`'s levels (ink to black, near-white to white) act only on near-neutral pixels: `onNeutralPixels` blends the table by a weight from the channel spread read on a 1/3-size averaged copy (sensor-noise speckles do not count as colour), so coloured areas keep their values; the black point is read on near-neutral pixels. `AutoEnhance`'s light map blends into a wide estimate (σ 30, made at quarter size) inside large coloured areas, and its haze stretch is per channel from the stroke cores, the rest on neutral pixels. Whiteboard lifts by the darkest channel relative to the paper. Measured by `scan-bench enhance`: Auto and Colour ΔE 3.6 on synthetic patches, no filter lowers text contrast.

The adjustment dialog runs the same pipeline at a limited preview resolution and only applies full-resolution processing after confirmation.

### Curved pages flattened automatically (T78, F380)

`imaging/CurveDetector` reads a page's bend from its text lines. The page inside its corners is straightened with a plain
perspective warp (1,000 px wide); an adaptive threshold and a horizontal smear turn each text line into a band, and a
parabola is fitted through every band at least 22 % of the width. Each line's sag at mid-width is fitted as a straight
function of height (weighted by the line's width), which is exactly how `CurvedPage`'s Coons patch blends the top and
bottom edges, so the values at the top and bottom become the bent midpoints, mapped back into the photo through the
inverse warp. Verdicts: CURVED; FLAT (both bends under 0.6 % of the page height); UNKNOWN (fewer than 4 lines, or lines
that disagree with one smooth bend). Only CURVED changes anything: `ImageProcessor.proposeCurve` bends the outline of every
camera page (not ID cards, not with edge detection off; a book spread's halves each on their own), and the review opens
such a page with its curve handles showing. The Curve button uses the text-line bend for the top and bottom when there is
one, else the page's edges as before. Bench `scan-bench t78` (`results/t78.txt`): flat pages untouched, text-line
straightness on curved scenes from 1.7-5.5 to 0.1-0.5 per mille of the height; a curled corner is left alone.

### Auto-enhance after capture (T50, design note, 2026-12-04)

**Where it runs.** `imaging/AutoEnhance.apply` runs once per page after crop and perspective, inside `MatFilters.style`,
before the named filter, for AUTO, COLOR, GRAY, BW and WHITEBOARD. ORIGINAL never gets it: it stays the photo as taken.
Camera, gallery and ML Kit pages all go through `MatFilters`, so they all get it. The switch is per page
(`PageAdjustments.enhance`, non-destructive: the raw photo is kept and the look is recomputed). Settings › Scanning
chooses it for new pages ("Enhance photos automatically", on by default).

**What it does** (estimated on a copy at most 600 px on the long side, applied at full size as a divide or a lookup
table; final algorithm, F360):
1. *Page or picture.* The small copy is first balanced (each channel scaled so its p95 is 235); a page is one where
   `MatFilters.paperFraction` of that copy is at least 0.45. Judging the balanced copy keeps a dim, tinted room a page.
   Only a page gets the local steps (2, 4, 5); a photo or object gets step 3 only, so it is never flattened.
2. *Illumination (pages only).* Gaussian 5×5, then a 21×21 morphological close removes the strokes. Paper pixels
   (bright against the close, unsaturated on the balanced copy, above 0.35 of p90) spread their values with a
   normalised blur (σ 5); weak areas take the mean paper colour. The light is clamped to [245/6, 255] (gain at most 6)
   and the full page is divided by it to a paper of 245, which evens a hard shadow's edge, sets the exposure and removes
   the light's colour in one step.
   *Glare and show-through (pages only, F445, P2-8 stage 2c),* right after the divide: glare is lifted back only where the
   paper is at the sensor limit on a page whose usual paper has headroom and the ink there is lifted by at least 0.15 over
   3 or more cells (n' = (n − 245g)/(1 − g), 8-bit); pale neutral marks (at most 0.12 deep) on flat, clear paper are lifted
   to the paper, not on picture-heavy pages or pages with faint print. If the tests do not all agree the page is left
   byte-identical. Desktop bench only (`results/f445-*.txt`); phone look R217.
3. *Exposure and white balance (pictures).* Grey-world on the brightest 10 %, gains capped to 0.85–1.18, a gentle stretch
   and a gamma lift when underexposed, as one LUT.
4. *Local contrast (pages).* If the ink percentile (p1 of the divided small copy) is above 70, a LUT maps it to 28.
5. *Low-light noise (pages).* Measured at full size (MAD of the high-pass on a 512 px centre crop, bright pixels only).
   Above 2.2, a 5×5 blur is blended in on flat areas only, so thin strokes keep their edges (a median lightened them).
   The blend runs in strips of 128 rows (T55-01, F365), so its extra memory is about 30 MB at 4600 × 3450, not 380 MB.
6. *Clarity.* None in the step itself: the named filters already sharpen, and doing it twice made halos.
7. *One ink stretch (F636, 2026-12-16).* `MatFilters.style` tells the named filter the page was enhanced
   (`applyNamedFilter(..., enhanced)`, and `eachLook` passes `alreadyEnhanced` for the shared enhanced base); `cleanPage`
   then caps its black point at `ENHANCED_INK_CAP` (20). Before, Enhance's ink stretch was followed by the filter's own
   full stretch, which crushed strokes to black, thickened handwriting and lost pen colour.
8. *One light division (F639).* The filter is told how the page arrived (`MatFilters.Prep`: PLAIN, ENHANCED, FLATTENED).
   FLATTENED (Enhance divided out the light of a page with at most 6 % strongly coloured pixels,
   `AutoEnhance.flattensCleanly`, judged on the page before Enhance) makes Auto, Colour, Whiteboard and B&W skip their own
   `removeShadows` (white point 242); Grey always divides (coloured paper must come out white). After Enhance the text
   sharpen is 0.6 of the filter's amount.

**Google AI Scanner path (F641).** ML Kit (BASE mode, JPEG pages) hands its pages to `MainActivity`, which copies them into
a scanner session folder; with "Check pages before saving" Always (or If needed and a page is flagged) they open in the
camera's review from ML Kit's crop, otherwise they are saved at once. Either way the save is `ImportScanWorker`'s, as for
camera scans, so a failure keeps the pages under Unsaved scans. Every generic Scan entry point decides the engine in one
place (`startScan`); named modes, Add page and Retake stay on the native camera. Page limits live in `model/Limits.kt`.
Pages that arrive behind the app lock are copied at once into a session of their own (`AppViewModel.submitGoogleScan`,
F905) with a review file that names them as Google's (`SessionReviewState.googlePages`, F906); it is deleted after the unlock.

**Saving screen (F904).** `ImportScanWorker` reports page n of m as WorkManager progress (`work/SavingProgress`);
`SavingPageStage` draws the first page from the session's own request (`savingPicture`, 720 px, in memory only).

**Evidence.** `scripts/scan-bench` mode `t50` (`gradle -q run --args="t50 time"`) measures, per scene and filter, with
the switch off and on: paper σL*, ink-to-paper contrast (L*), clipping of tones that should survive (colour patches,
faint marks), paper colour cast (chroma), noise on flat paper, sharpness (variance of the Laplacian) and ms per 12 MP
page. Baseline with the step neutral: `scripts/scan-bench/results/t50-baseline.txt`. The pipeline today is weakest on
the dark room (contrast about 51 against 97–100 elsewhere, noise 3.5 against 2.1 in the input, a cast of 11 left by
AUTO and COLOR), the hard shadow (paper σL* 7–9), and low contrast (COLOR and GRAY reach only 47). Clean and colour-cast
pages are already fully corrected and must stay so. Budget: enhance plus filter at most 1.3 times today's time (about
150–450 ms per 12 MP page on the desktop bench).
**Result** (`results/t50-after.txt`): dark-room contrast 51 → 99 and cast 11 → 1 under AUTO; hard-shadow paper σL* 8.8 →
2.0; low-contrast COLOR and GRAY 47 → 98; clean and colour-cast pages unchanged. The step alone costs 59–73 ms per 12 MP
page. No filter retune was needed; the 14 filter goldens run with enhance off and are unchanged, and five enhanced goldens
were added. Filter-strip previews (`ImageProcessor.eachLook`) enhance the base once and style each look from it.

## 6. OCR and indexing

`OcrEngine` wraps ML Kit Text Recognition for Latin, Devanagari, Chinese, Japanese, and Korean scripts. By default the
models come from Google Play services (downloaded on demand, smaller APK); `-Pscanpro.bundledMl=true` ships them inside the
APK instead (`BuildConfig.BUNDLED_ML`).

OCR text is persisted per page. `DocumentDatabase` mirrors OCR content into a Room FTS4 table for prefix full-text search. Search combines FTS hits with title/folder/tag metadata matches.

OCR can be edited manually and re-indexed. A document can also be re-OCR'd using another script.

Measurement (R168, F410): package `ocr/` holds the pure-Kotlin scorer (`OcrScoring`: CER/WER by Levenshtein after NFC,
reading order), the run model and file format (`OcrBenchReport`, `OcrBenchScript` incl. scripts with no engine yet) and
the tier rules (`OcrTierRules`, `OcrLanguageTiers.measured`, empty until a phone run). The instrumented
`OcrAccuracyBenchmarkTest` draws the fixtures on the phone and runs `OcrEngine`; `OcrSavedOutputScoringTest` rescores a
pulled run on the JVM. Settings › Scanning's language picker labels a language with its tier only when one is measured.
No new dependencies.

## 7. PDF architecture

`PdfExporter` owns page layout and image compression. Callers can pass a `decode` hook (Images to PDF uses `decodePicture`: EXIF-upright, alpha composited on white) and a `beforePage` callback for progress and cancel. It supports Auto/A4/Letter page size, optional page numbers, and High/Balanced/Small image presets.
A black-and-white page (B&W filter, really two-tone) is stored as a 1-bit DeviceGray Flate picture at its full size (`imaging/BilevelPdfImage.kt`, F604); every other page as JPEG at the chosen quality.

The searchable layer (F418, T108) is `imaging/InvisiblePdfTextLayer.kt` with `imaging/PdfTextGeometry.kt`: `PdfExporter.write` records each page's picture rectangle and `PdfPageText.from(page)` (words with boxes, text without, redaction footprints); after the pictures are in, `embedJpegs` appends each page's text once, in both the JPEG and lossless branches. Words use text render mode 3 in an embedded blank-glyph Type 0 font (one code per Unicode scalar, ToUnicode), scaled to the box width; boxes map through the real picture rectangle and the page's /Rotate; unpositioned text is flowed in a bounded layout; redacted words and unpositioned text on redacted pages are never written. `PdfTextLayer` (existing PDFs, Make searchable) is separate and unchanged.

`PdfSecurity` uses PDFBox Android for password-protected exports. `PdfRenderer` is used to ingest existing PDFs into the editable image/OCR workflow.

**Office to PDF.** `imaging/OfficeToHtml` (pure JVM: DOCX/XLSX/CSV/text/HTML/MHTML → sanitised HTML with a CSP) → `imaging/HtmlToPdf` (offscreen WebView, scripts and network off) → `android.print.ScanProPdfPrinter` writes the print adapter's output to a file; fallback is the system print dialogue.

## 8. Markup

Annotations are stored as normalised page objects rather than immediately overwriting the source:

- text
- highlight
- redaction
- signature image

They are composited during render. Undo removes the last annotation and re-renders the page.

## 9. Document intelligence

`DocumentIntelligenceEngine` is source-grounded and offline. It returns exact OCR substrings for extracted facts and uses extractive passage selection for Q&A. It does not make unverifiable claims about a document.

The engine currently provides:

- document classification
- amounts / dates / contacts / reference extraction
- extractive summary
- potential action items
- suggested tags
- OCR-passage Q&A

`TranslationEngine` uses ML Kit translation. A language model can download once and then execute locally.
Translate PDF (2026-12-22): `Translator.open()` gives one `TranslationSession` per document (translators kept open, a cache, the
language checked per paragraph); `intelligence/TranslationRules.kt` splits into sentences and keeps code, numbers, IDs and
addresses as they are; `imaging/PdfTranslateTool.kt` writes a PDF (same pages through `DocSaver`; a scanned PDF is set again on
new pages), Word or text file. `ToolProgress.secondsLeft` / `TimeLeft` give every long tool "About N minutes left".

## 10. Storage and security

**Languages.** English plus Hindi, Tamil, Telugu, Kannada and Malayalam (`res/values-hi|ta|te|kn|ml`). `core/text/AppLocale` owns the in-app choice: `LocaleManager` on Android 13+, a saved tag applied in `attachBaseContext` of the application and activity below that. The bundle ships every language (language splits off).

**Locked folders.** `core/security/FolderLock` keeps locked folder names (DataStore `locked_folders`) and the folders opened this session (memory only). `LibraryViewModel` and `DocumentViewModel` read its `hidden` set; `LocalDeviceUnlock` (provided by `MainActivity`) shows the system prompt. A privacy screen, not encryption.

The core library lives under app-private storage. Broad filesystem permission is not requested.

Export/import paths use Photo Picker, SAF, FileProvider and Android Sharesheet.

Security controls:

- optional biometric app gate
- PDF password protection
- encrypted `.scanpro` backups using AES-GCM
- scheduled backup run record (F632): `ScheduledBackupStore` keeps the dated folder and the ids already written for up to 24 hours, and `DocumentExporter.backupAll(resume = …)` goes on in that folder after the system stops a run
- PBKDF2-HMAC-SHA256 password derivation, random salt and nonce prefix. New backups: 600k iterations and a password of
  at least 8 characters. Restore accepts 100k–1M iterations and 6 characters, so backups from earlier versions (210k,
  6 characters) still restore and older versions can read new backups.
- ZIP-slip/path traversal defence during backup restore, plus caps: 2 GB unpacked, 20,000 entries, 64 MB manifest, and
  the picked file copied with a size limit
- **Backup file format** (`backup/EncryptedDocumentPackage.kt`, `ChunkedAead.kt`; F421). Header, big-endian, then the encrypted body:
  - v1, magic `SPK1`: `int32 iterations` (100k–1M), 16-byte salt, 12-byte GCM IV, then ONE AES-256-GCM stream (128-bit tag).
    Android buffers a single GCM stream whole, so v1 is refused above `legacyPackageLimit()` (a third of the heap, 32–512 MB).
    Only read now; kept so old backups restore.
  - v2, magic `SPK2` (written today): `int32 iterations`, 16-byte salt, 7-byte nonce prefix, then records of at most
    64 KiB of plaintext (`ChunkedAead.CHUNK_BYTES`) each sealed with AES-256-GCM (128-bit tag); a wrong key or a changed
    byte fails a tag check. Key = PBKDF2-HMAC-SHA256(password, salt, iterations, 256 bits).
  - Plaintext of both is a ZIP: `manifest.json` (UTF-8 JSON: `version` 1, `title`, `folder`, `tags`, `quality`, `pageSize`,
    `searchablePdf`, `pageNumbers`, `scanMode`, `ocrScript`, `createdAt`, `updatedAt`, `favorite`, `pages[]` with `file`,
    `ocr`, `ocrEdited`, `words`, `source`, `filter`, `rotation`, `crop`, `adjustments`, `annotations`), `pages/NNNN.jpg`,
    `sources/NNNN`, `assets/NNNN_K.png` (signature images). Every manifest field except `pages[].file` is optional on
    restore; unknown enum names fall back to defaults.
- PDF password protection needs at least 8 characters
- Android cloud backup disabled for private scan files
- `MainActivity` has `android:taskAffinity=""`, so other apps cannot claim ScanPro's task affinity to insert screens into
  its task (task hijacking; Android 11+ is patched in the OS, on Android 7–10 this is a partial, app-side mitigation)
- every password field uses `KeyboardType.Password`, so keyboards do not learn or suggest passwords
- build supply chain: the Gradle wrapper pins the distribution's SHA-256 (`distributionSha256Sum`); `google()` is
  content-filtered to `com.android.*`, `com.google.*` and `androidx.*` in `settings.gradle.kts` (everything else comes
  from Maven Central; a new Google-hosted group needs adding to both filters); CI runs with a read-only token and no secrets

A biometric UI gate should not be marketed as full at-rest encryption of every live library file. The encrypted portable-backup path is cryptographic; the main library relies on Android app-private storage unless a future per-document vault is added.

## 11. Background work

`ImportScanWorker` takes an `ImportRequest` (photo URIs, mode, per-page crop/filter/sliders). It is saved as JSON in the scan's session folder; WorkManager gets the request itself when it fits its 10 KB input limit, otherwise only the file's path (`KEY_REQUEST_FILE`).

- `work/CleanupWorker` (daily, unique periodic): purges recycle-bin documents older than the user's retention setting,
  runs `CacheCleaner`, and posts the optional recycle-bin and backup reminders.
- `work/ImportScanWorker` (one-time, `@HiltWorker`): imports a finished camera session. The session lives in
  `filesDir/pro_scanner_session/<id>/` with a `.pending_import` marker; the worker retries up to 3 attempts. `CacheCleaner`
  removes empty sessions after a day and sessions holding photos after 30 days, with no count cap (F654). The page order is
  kept in `pages.txt` (atomic write; `sessionPhotos` lists it first, unlisted photos by mtime) and a composed ID card's side
  photos move to `id_sides/` (F655). The camera's SCREEN claim is released after Done once the worker holds the session
  (`scanner/ui/CaptureSessionPolicy.kt`).
- `work/ScanTextWorker` (one-time, unique per document, F645/F654): reads a scan's text after the Scan saved sheet shows.
  Documents waiting for it carry `.text_pending`; text is saved every 5 pages and the next run resumes; a model still
  downloading retries up to 10 runs with a doubling wait; `ScanProApplication` re-enqueues pending documents at start. `enqueue` also writes the request (`.import_request`,
  WorkManager `Data` bytes) and tags the work `import-scan` + `import-scan-session:<id>`; a final failure writes `.import_failed`.
- `work/KeptScanStore` + `feature/kept/` ("Unsaved scans"): pending sessions with no active import, from
  `getWorkInfosByTagFlow`. Save again re-enqueues the recorded request; Discard deletes only after confirmation.
- `core/operations/OperationRunner`: one long document job at a time on an application scope, promoted to
  `OperationForegroundService` (type `dataSync`) while running. `keepAlive(label) { }` lets other callers (PDF tools) hold the
  service. While work runs the service holds one partial wake lock (`ScanPro:operation`, F833), because a foreground
  service alone does not stop the phone suspending once the screen is off. It is let go when the work ends, the service is
  destroyed or Android 15's data-sync limit is reached; a 55-minute limit is there only in case the stop never comes. It
  needs no new permission (WAKE_LOCK comes from WorkManager). Its effect was not measured on a phone (R400, limits R403).
- **Edit journal** (`core/operations/EditJournal`, `feature/document/DocumentEdit`, `DocumentEditor`): document edits are
  data, not lambdas. `DocumentEditor.submit` writes `filesDir/edit_journal/<seq>.json` (on one serial IO thread), then
  queues the edit in `OperationRunner`. When its turn comes the file becomes `<seq>.started`; it is deleted when the edit
  finishes, fails or is stopped. `MainActivity.onCreate` calls `resumeInterrupted()` once per process: `.json` files run
  again in order, `.started` ones are only reported (never replayed: they may be half applied). Exports, password
  exports, signatures, pages from other apps, undo/redo and library bulk actions still run in memory only.

## 12. Notifications

- Cancel from the notification (F215): `OperationForegroundService`'s notification carries a Cancel action; the service calls `cancelHandler`, which `OperationRunner` sets to `cancelAll()` (the queued operation's job and the jobs registered by `keepAlive`). `core/security/ShortcutToken` is the per-install secret the launcher shortcuts carry; `MainActivity` requires it for the two support actions only.

`core/notifications/AppNotifications` (Hilt singleton) posts local notices only: finished/failed task while the app is out of
sight (`appVisible` is set by `MainActivity.onStart/onStop`), and optional reminders. Channels `results`, `failures`,
`reminders`; one fixed id per kind. Preferences in `SettingsStore` (`notify_finished`, `notify_failures` default on;
`notify_trash`, `notify_backup` default off). Taps use explicit immutable PendingIntents with `MainActivity.ACTION_OPEN_*`,
routed by `AppViewModel.destinationRequest` below the app-lock gate. No document names; neutral text when app lock is on.
Runtime permissions are asked in context, never on the welcome (U1 camera first, F379): the camera asks for its own on the camera screen, and notifications (Android 13+) are asked once after the first "Scan saved" sheet closes (`FirstRunHints.NOTIFICATIONS_AFTER_FIRST_SAVE` in `ui/ScanProApp.kt`). The welcome is one page whose "Scan your first page" opens the camera; the language picker shows only when the phone language is unsupported (`AppLocale.needsPicker`).

**Drink-water reminders (F157, timings F232).** `core/notifications/HydrationSchedule` (pure, tested) places the
notices from the user's `Timing`: the first reminder of the day, the time after which there are none, and the gap
between them (default 09:00, 18:00 and three hours: 09:00, 12:00, 15:00, 18:00 local time; values are clamped, the gap
to at least an hour). `work/HydrationReminders` (Hilt singleton) keeps exactly one delayed `HydrationWorker` in a unique
WorkManager queue: each run shows the notice (skipped when more than 45 min late, or when its time is no longer one of
the day's reminders) and queues the next with `APPEND_OR_REPLACE`, so no exact-alarm or boot permission is needed and
the queue survives restarts (`ScanProApplication` re-syncs it at start). Channel `drink_water`; the notice (F533) carries a
rendered photo of a glass of water for the time of day as its large icon and, expanded, as a `BigPictureStyle` picture
(`res/drawable-nodpi/notify_water_*.webp`, 52 KB in all, made by `scripts/notification-art/water_scene.py` with Blender's
Python module, not part of the build) and a water-blue accent. "In 30 min" queues one extra `HydrationWorker` in its own
unique queue (`KEY_SNOOZE`, outside the timetable). "I
drank" and "Skip" (`HydrationActionReceiver`, not exported) both only put it away: nothing about the answer is
stored, so the app keeps no record of drinking (a plain reminder, not a tracker, for Play's Health apps declaration;
see `docs/release/PLAY_STORE_CHECKLIST.md` section 3). It times itself out after an hour. Preferences `notify_drink_water`
(`SettingsStore.hydrationReminders`, default on) and `drink_water_first_minute` / `drink_water_last_minute` /
`drink_water_every_minutes` (`SettingsStore.hydrationTiming`); the switch and the three timing rows sit in Settings >
Notifications and go through `HydrationReminders.setEnabled` / `setTiming`, which restart the queue.

**Default PDF app (F157).** Android has no role an app can request for PDFs, so `core/ui/DefaultPdfApp` resolves who
handles `ACTION_VIEW application/pdf` (`OURS` / `UNSET` / `OTHER`), and `ask()` opens ScanPro's own one-page sample PDF so
the system's "Open with" sheet does the asking; for `OTHER` the other app's settings page (the only place its default can
be cleared) is opened. Entry points: a one-time card at the top of Tools (`FirstRunHints` key `default_pdf_ask`, hidden
when already the default) and a Settings > Feedback & support row that shows the current holder. When the sample PDF
comes back through the sheet, `MainActivity` recognises it (`isProbe`) and shows a confirmation instead of importing it.

## 12b. Colour themes, Home tips, What's new

- **Colour themes.** `model/Models.kt` `AccentPalette` (Indigo, Ocean, Emerald, Sunset, Berry) is stored by name in
  `SettingsStore` (`accent_palette`; applied before the write lands, like the theme mode; picking one turns wallpaper colours
  off). `ScanProTheme(palette)` picks the Material scheme and the brand gradient (`paletteScheme`, `paletteBrand`). Indigo is
  the original hand-made scheme; the other four in `core/designsystem/Palettes.kt` are **generated** with Material Color
  Utilities (fidelity scheme, 2021 spec) from one seed each, so contrast pairs hold: regenerate from a seed rather than
  editing single roles. Brand gradients were picked for at least 4.5:1 white text. The mint scan line is the same in every
  theme because the scanner uses it to mean "page found". `PalettePicker` draws the swatches (Settings > Appearance).
  `MainActivity` holds the first frame until the palette has loaded (`AppViewModel.launchStateReady`) and `ThemeTransition`
  crossfades on any change of light/dark, palette or wallpaper colours.
- **Home tips.** `feature/library/HomeTips.kt`: a "Did you know?" card at the end of Home, one tip per day, each leading
  straight to its feature; closing it hides tips for good, Settings > Appearance brings them back (`home_tips`).
- **What's new.** `ui/WhatsNewSheet.kt`, shown once to people updating past `WHATS_NEW_VERSION` (`SettingsStore`), never with
  the welcome or the rating sheet; finishing the welcome marks it seen.
- **First-time introductions (F146).** `data/FirstRunHints.kt` records which one-time introductions were seen
  (SharedPreferences `first_run_hints`, read synchronously so a dialog is decided in the same frame as its screen). It is
  armed by `AppViewModel.markWelcomeSeen`, so people updating from an older version are not toured again, and re-armed by
  Settings > Support > Show introductions again, which also clears the camera explainers' "Don't remind me" keys
  (`resetScanIntros`). Every introduction uses `core/designsystem/IllustratedDialog.kt` (`IllustratedDialogFrame`,
  `IllustrationPanel`, `IllustratedDialog`, `HintSteps`) and the animated Compose pictures in `HintIllustrations.kt`
  (document scan, ID card turning over, book split at the spine, tool flow, files arriving, tools grid). Animated values
  are read in the draw phase, and the pictures hold still when animations are off. They are used by the camera's
  `ScanIntroDialog`, by `feature/tools/ToolIntroDialog.kt` before a tool's picker (`toolIntro(id)` gives each tile's
  description and input; `FirstRunHintsTest` fails if a tile has none). (The Home tour, `ui/HomeTour.kt`, was removed in F379 and restored in F426 (T124): it shows once after the welcome and the camera then opens once; device check R193.)
- **Launch animation.** Designed and assessed in Figma (https://www.figma.com/design/wlMBDKuD8B4ojE2RjQZWYi: frame
  `2:2` holds the keyframes, `6:2` the spec) and drawn by `ui/LaunchIntro.kt` from the same keyframe table: the icon is
  pressed, the scan line writes the page, the brackets lock on, an indigo-azure-teal flood fills the screen, "ScanPro"
  rises and holds, the icon zooms through into the app (the system launch screen shows the launcher icon, `@mipmap/ic_launcher` via `windowSplashScreenAnimatedIcon`; the tile in `LaunchIntro.kt` draws the same art through `BrandIcon.kt` (F635), the old `ic_launcher_splash.xml` is gone; the in-app part starts at timeline 0.60 s, `START_AT`, so the build-up is not shown twice, and runs 1.65 s at 1x; a 3.0 s stretch felt stuck, 2026-11-08. The 2.25 s timeline is the Figma 1.6 s one stretched after the owner
  found it a blink; tap to skip). It is drawn in the app's own light/dark theme, and `MainActivity` passes that choice
  to the system (`UiModeManager.setApplicationNightMode`, Android 12+), so the system launch screen is in the same
  mode from the next start. The system launch screen shows its first frame
  (`res/drawable/ic_launch_icon.xml`: the icon tile, 144dp at the 288dp the system draws it, with a blank page), so
  the hand-over is invisible; when the animation plays the system screen just fades out in 120 ms. It plays only for a
  plain launcher start (not shortcuts, shares, notifications, Recents or a recreation), not with app lock on and not
  when system animations are off (`MainActivity.introWanted`). One clock drives it, read only while drawing.
- **Book mode two-page capture (R29/F80).** `imaging/BookSpread.kt`: `halves` splits a width at a fraction (clamped to
  20-80 %), `ordered` gives reading order, `split` cuts the spread along its outline (`cropSourceToBitmap`, 3800 px)
  and writes the two halves. The camera does it in the capture's background outline step for `ScanMode.BOOK` with a
  two-page layout, replacing the raw spread in `pages`; `SpineGuide` draws the dashed line over the live outline.
- **Name pattern (R34/F79).** `imaging/ScanTitle.build(pattern, smartTitle, mode, created, fallback)`: blank pattern
  gives the smart title or the fallback as before; otherwise `{text}`/`{mode}`/`{date}`/`{time}` expand and `tidy`
  removes the separators an empty token leaves. `SettingsStore.namePattern` feeds both `DocumentRepository` import
  paths; a name typed on the review still wins.
- **Quick Settings tile and widget (R33/F78).** `widget/ScanTileService` and `widget/ScanWidgetProvider` (RemoteViews,
  `res/layout/widget_scan.xml`) start `MainActivity` with the shortcut actions `ACTION_SCAN_NOW` (optionally
  `EXTRA_SCAN_MODE`, e.g. ID_CARD) and the new `ACTION_IMPORT_IMAGES`; `AppViewModel.requestScan(mode)` carries the
  mode to the camera route. No new dependency.
- **Files sort direction and recent searches (R35/F76).** `LibrarySort` carries each key's default direction and
  its two direction labels; the DAO's paged queries take `ascending` and order with two CASE expressions, so the
  list stays a database page in either direction; `SettingsStore.librarySortAscending` (null = the key's default)
  and `recentSearches` (JSON list, `RecentSearches.add` keeps eight, newest first, no repeats) back the UI. Tags (F77):
  `LibraryOverview.tags` lists every tag in use (from `tags_json`), the paged queries take a `tag` matched as a whole
  quoted JSON string, and `TagsSheet` / `TagFilterSheet` edit and filter by them.
- **Duplicate-aware auto-capture (R32/F75).** `scanner/PageSignature.kt`: `PageSignature.of` shrinks the page inside
  its outline to 32 x 32 and normalises brightness and contrast; `isSamePage` compares mean difference against 0.22.
  `OpenCvDocumentAnalyzer` keeps the signature of each auto-capture and, on a would-be capture, skips a matching
  page (guidance `SAME_PAGE`); `SharpnessGate` makes it wait for a frame about as sharp as the recent steady ones.
- **Share PDF card (R28/F73).** `imaging/PdfShare.kt` holds the maths: `extrapolate` (two sample pages rendered
  through `PdfExporter`, scaled to the page count), `pickQuality` (best quality under a size target, else Small) and
  `shrinkPlan` (lower qualities, then Small at 1000/800/600 px) with `build` running the plan until the file fits.
  `DocumentRepository.estimatePdfSizes`/`exportPdfSelection` wire it; `SharePdfSheet` (opened from the Export sheet's
  PDF row) shows page ticks, the three qualities with "≈ size", and the Keep-under chips.
- **Fast save from the camera (R26/F68).** `data/ReviewMode` (Settings › Scanning › Check pages before saving; default
  If needed) reaches `CameraScannerScreen` through `AppViewModel`/`ScanProNavHost`. `scanner/FastSave.kt` holds the
  rule: a page needs a look when its crop is the whole frame (no outline found) or the F64 quality check flagged it.
  `reviewOrSave()` runs on Done: `FastSave.reviewWithoutChecking` (Always, a retake of a saved page, or the review
  was left via Add page / Back) opens the review at once; otherwise missing crop and quality results are worked out
  from one decode per page (`OpenCvScanProcessor.inspect`) and stored, the composed ID page is trusted, and it either
  calls `saveReviewed()` or opens the review on the first page that needs a look.
- **ID card: both sides on one page.** `scanner/IdCardComposer.kt` cuts each side out of its photo along the guide
  crop (`ImageProcessor.cropSourceToNewFile`), scales both to the same width and places them on a white A4-shaped
  page, front above back, with a hairline border (`ImageProcessor.cropSourceToBitmap`: one decode per side, no temporary
  file). The camera does this when Done is tapped after the second side
  (`CameraScannerScreen.finishScan`), replacing the two captures with the one page, so the review, the filters and
  the saved document all see a single page. Retake on that page clears it and starts both sides again.
- **Instrumented tests** (`app/src/androidTest`): `AppSmokeTest` plus, from 2026-11-08, device tests for the launch
  (`LaunchDeviceTest`), the in-place language change (`LanguageChangeDeviceTest`) and ID cards (`IdCardDeviceTest`),
  all on `createEmptyComposeRule` + `ActivityScenario`, no extra dependencies (the camera permission is granted
  through `UiAutomation`). They run from Android Studio on a phone or emulator; CI does not run them.
- **Language and theme changes without a restart.** `MainActivity` declares `configChanges="locale|layoutDirection|uiMode"`:
  the Android 13+ per-app language change and the per-app night mode arrive as `onConfigurationChanged` (Compose re-reads
  `LocalConfiguration`; launcher shortcuts are republished) instead of recreating the activity, which showed a black
  frame after the language picker. Android 12 and older still recreate in `AppLocale.apply`.
  `MainActivity` settles the app from 104 % at the reveal; `ScanProApp(launchSettled)` keeps the rating and What's new
  sheets back until it ends, and the crash prompt waits too. It replaced the animated splash icon (`ic_launcher_splash`).

## 13. Modules and dependencies

- **Switched-off new look (F1060):** `app/src/newlook/` (code, words, a manifest with one debug-only activity) is part of the `debug` source set only, so a release build cannot contain it and the shipped code cannot refer to it. Its screen, `CameraFirstHome`, takes the camera as a slot and everything else as callbacks. See `docs/NEW_LOOK.md`.

All dependency coordinates live in `gradle/libs.versions.toml` (F71, 2026-11-08): `:app` uses `libs.*` accessors with shared `[versions]` refs for Compose BOM, CameraX, Room, Hilt, ML Kit and the test libraries, like `:translate` and `:baselineprofile` before it; lint's `UseTomlInstead` is on.

| Module | Purpose |
|---|---|
| `:app` | The application (`com.scanpro.android`), package `com.example.scanpro` |
| `:opencv` | Trimmed OpenCV build (Java wrappers + native libs), built by `scripts/opencv` |
| `:translate` | Play Feature Delivery on-demand module for ML Kit translation (built into the APK when `scanpro.sideload=true`). Its `MlKitTranslator` implements `intelligence/Translator` (open, list and delete language packs); Settings > Translation languages reaches it through `TranslationFeature.installed()`, which never installs. `LanguagePackUse` counts open translations (no delete then) and `PackDownloadWatch` ends a download that stands still (F870, F871) |
| `:baselineprofile` | Baseline profile generator |
| `:macrobenchmark` | Device benchmarks of the release app: cold start, Files scroll, shutter to review (T88; `scanner/ShutterTrace.kt` marks the trace sections) |
| `scripts/scan-bench` (not a Gradle module of the app) | Desktop bench: the app's detector and filter sources compiled unchanged against stubs. R167a timing harness (`timing`, F403), R169 dataset manifest `datasets/manifest.csv` with its leak guard (`dataset check`, `dataset_guard.py`, also run by `ml-detector/train_seg.py finetune`) and the DocScanner bench (`docscanner`, images fetched into an ignored folder, bench only, F404). Every timing is desktop JVM, not a device claim. |

Main libraries: Jetpack Compose (BOM 2026.12.00) + Material3, Navigation Compose 2.10.2, Hilt 2.61, Room 2.8.5 (FTS4,
schema v3, schemas in `app/schemas`), DataStore 1.3.0, WorkManager 2.12.0, CameraX, ML Kit (text recognition 19.0.2 / scripts 16.0.2, barcode,
document scanner, translate, language-id), PDFBox-Android 2.0.27.0 with Bouncy Castle (bcprov, bcpkix, bcutil, jdk15to18) raised from its 1.72 to 1.87 by a dependency constraint in `app/build.gradle.kts` (F364; CVE-2025-14813, CVE-2026-8763; the earlier "forced to 1.86" note was never in the build files), coroutines 1.11.0.
File info and metadata (F243, 2026-11-19, owner's choice "read and write"): metadata-extractor 2.22.0 (Apache 2.0, pulls
Adobe xmpcore 6.1.11, BSD) reads every tag of pictures, camera RAW and video. Audio and video are read only through
Android's `MediaMetadataRetriever`: jaudiotagger (LGPL 2.1) was removed in F417 (R187), so there is no audio tag editing.

**Third-party licences (F417, R187).** One manifest, `tools/licences/manifest.json` (the 247 modules of the resolved
`releaseRuntimeClasspath` of the base app and `:translate`, each with its POM licence) plus `tools/licences/extras.json`
(OpenCV natives, the NDK C++ runtime, the five bundled fonts) and the reviewed full texts in `tools/licences/texts/`, feeds
two outputs written by `python3 -I tools/licence-catalog.py build`: `app/src/main/assets/third_party/licence_catalog.json` and the
generated block of `THIRD_PARTY_NOTICES.md`. `resolve` refuses an unknown POM licence name and any GPL, LGPL, AGPL or
non-commercial licence; `check` fails when the outputs are stale. In the app, `licences/LicenceCatalogue.kt` parses the asset
(rejects a missing text, empty list, wrong schema) and `licences/LicenceScreen.kt` (`LicencesContent`) is shown inside
Settings > About > Open-source licences (a plain column, because Settings pages scroll as a whole). Nothing is fetched online.

**File info and metadata (`imaging/metadata/`, F243).** `FileFormat` tells a file's kind from its signature bytes (then
name and type; 100+ extensions); `FileMetadataEngine` reads (PDFBox, ExifInterface, metadata-extractor,
MediaMetadataRetriever and MediaExtractor, jaudiotagger, `OfficeMetadata` for DOCX/XLSX/PPTX, ODF, EPUB and ZIP) and
writes a copy (never the original): PDF info, EXIF of JPEG/PNG/WebP, Office core/app properties (only the property parts
are rewritten, every other zip entry copied as is), audio tags. `MetadataStrip` removes metadata from JPEG, PNG and WebP
without decoding the picture (keeps ICC, Adobe and PNG colour chunks; orientation written back). `MetadataExport` writes
JSON and CSV (CSV cells guarded against formulas). Pure parts (`FileFormat`, `MetadataModel`, `MetadataStrip`,
`OfficeMetadata`) have no Android dependency and are tested on the JVM (`MetadataCoreTest`).

**Tests.** JVM unit tests plus `LaunchSmokeTest` (Robolectric, test-only dependency) that starts the app on every supported Android version, API 24–37. `ScreenScreenshotTest` (opt-in, `-Pscanpro.screenshots=true`) renders the stateless screen composables with sample data under Robolectric native graphics and a plain `Application` (no Hilt), for design review in Figma without an emulator; it adds Compose `ui-test-junit4` to the test classpath only. Camera, PDF viewer and PDF tools are not covered. Whole screens with Hilt view models render through `hilt-android-testing` (test only, F618): `@HiltAndroidTest` with `HiltTestApplication` and a test-only `@AndroidEntryPoint` host activity registered with Robolectric's package manager (pattern: `PdfToolsScreenHiltTest`). The document screen's callbacks are grouped in `feature/document/DocumentActions` (F615); book-mode spread photos are kept per session in `book_spreads/` with `halves.tsv` (`BookSpreadStore`, F617).

## 14. Key decisions

- **Offline only.** No accounts, analytics, FCM or remote services; notifications are local.
- **Scans in `filesDir`, not `cacheDir`.** Android may clear the cache under storage pressure; unimported scans must survive.
- **Redaction is destructive in exports, reversible in backups.** Exports burn redaction in and rerun OCR; `.scanpro` backups
  keep originals for editability (open item R1).
- **Two release shapes.** Play bundle with an on-demand translate module, or per-ABI sideload APKs; Android forbids both at once.
- **Play-services ML by default** to keep the APK small (the former 40 MB arm64 budget was dropped by the owner, R161 closed); bundled models are opt-in.
- **Trimmed OpenCV** built from unmodified upstream sources; don't edit the generated Java wrappers.
- **BouncyCastle constraint** overrides PDFBox's vulnerable 1.72.
- **targetSdk 37** (Android 17): no orientation or aspect-ratio locks, no reflection on platform internals, no background `IntentSender` launches; app lock relies on `FLAG_SECURE`, which also blocks Content Capture.
- **Localised errors:** user-visible errors are `core/text/UserFacingException` (an `IllegalArgumentException`) carrying a string
  resource; `message` resolves through `AppStrings` (application context, set in `ScanProApplication.onCreate`) each time it is
  read, so engines without a Context can throw translated errors and existing `error.message` call sites need no change.
- **Shared IDE settings** (`.idea/scopes`, `.idea/inspectionProfiles`, `.idea/dictionaries`) are committed; the rest of `.idea/` stays ignored.
- **Phone makers' Android (F308).** The light theme sets `android:forceDarkAllowed=false`, so MIUI/HyperOS, ColorOS and
  Android's force-dark never darken it (or invert scanned pages); the app has its own dark theme. Worker pools
  (`BackgroundWork`) run at nice 9, set inside each thread with `Process.setThreadPriority`: nice 10 or more (Java
  priorities 1 to 4) moves a thread into Android's background scheduling group, which makers tune for battery. Bitmap
  caches are wrapped in `core/memory/MemoryTrim.track` (weakly held); `ScanProApplication.onTrimMemory` trims them to half
  when the app goes out of sight or memory runs low and empties them in the background, because makers' task killers close
  the largest background apps first. New bitmap caches should be tracked the same way.

- **First run (F874).** `FirstRunStep`: language, intro, Allow access, app. The language counts as chosen on its Continue; a cold start after that goes to Allow access until it is done.
- **Live previews (F872).** A picture that follows a slider uses `core/ui/rememberLivePicture`: one at a time, newest value next, never a wait restarted by each step.

PDF tools run one at a time (`PdfToolsViewModel.launchTool`). The one exception (F876) is a translation in the background that only waits for its language pack: it gives its turn away (`ToolRun.waiting`, `feature/tools/ToolTurns.kt`) and takes one again when no tool runs and nothing is open in the Tools tab. From then on it never touches what the view model holds for the tool at work (typed passwords, chosen names, Try again), and a PDF opened with a password never gives its turn away.

## 15. External-service extension points

Cloud sync, accounts, collaboration, subscription entitlements, and server AI are intentionally not mocked. They require real product decisions around authentication, backend storage, key management, privacy consent, billing products, conflict resolution and operational monitoring.

## Tools and Settings UI structure (F116–F123)

- Declutter (F214): `ToolPage` content order is file, main choice, estimate, button; `MoreOptions` (in `ToolPage.kt`) folds seldom-changed options and shows the current choice on its row; `ToolDemoCard` sits folded at the foot and can carry a page's long explanation (`about`). `ToolsLanding` shows two rows a panel with "Show all (n)" (`ToolsMemory.openSections`, not saved).

- `feature/tools/ToolsLanding.kt`: Tools landing (search with intent keywords, category chips, pinned and recent tools kept in the `tools_ui` preferences).
- `feature/tools/ToolPickSheet.kt` (F660): the "Choose a file" sheet shown before a PDF tool's system picker when there are
  recent files (tool-result PDFs and opened PDFs, newest first, at most 6); a row runs the tool, Merge/Compare/Batch take
  several. The Tools tab itself lists tools only. `feature/phonepdfs/ProcessedFilesScreen.kt` (route
  `processed?kind=RESULTS|OPENED`) is the full list of tool results and opened PDFs with their actions; Home's See all
  links and the Files tile open it; "Use with a tool" from Home or Files goes through the one-shot `ToolUseRequest`.
- `scanner/DiscardUndoHold.kt` (F658/F662): keeps a discarded scan's pages for the Undo time plus 1 s on its own timer,
  independent of the message; `SettingsDeepLink` opens Settings > Backup from the scheduled-backup failure notice.
- `feature/tools/PageGrid.kt`: `ReorderablePageGrid` (press-and-hold drag with auto-scroll) and `PageActionsSheet`; shared by Organise, Images to PDF and Merge.
- `feature/tools/image/ImagesToPdfEditor.kt`, `feature/tools/edit/WatermarkEditor.kt`, `feature/tools/pages/MergeEditor.kt`: full-screen editors opened from `PdfToolsScreen.kt`. They work on cached copies and only hand a final list or config to the view model.
- `feature/tools/ToolResultDialog.kt`: the one result dialog (thumbnail, size, compression comparison, Open/Share/Save).
- `feature/tools/ToolFlowParts.kt`: the parts every tool shares between the tile and the result: `PickedFileRow` (file name, size, pages at the top of an options dialog), `ToolFailureDialog` (Try again / Choose another file), `StopTaskDialog`, and `nextToolsFor` + `NextToolsRow` ("Continue with this file" on the result). Failures travel in `PdfToolsViewModel.failure`, not in `message`.
- Protected PDFs in the tools (F155, pushed as F148): `PdfToolsViewModel.prepareTool` runs before any tool that opens one PDF's pages (`OPENS_PAGES` in `PdfToolsScreen.kt`). `PdfToolsEngine.needsOpenPassword` asks `PdfRenderer` first and PDFBox only on refusal; a protected file gets the shared `SourcePasswordDialog` (`PasswordPurpose.OPEN`) and `decryptCopy` writes an unlocked working copy to `cache/tool_input/` (`WORKING_COPY_DIR`), which the tool then opens by `file://` URI. The password is not stored; the copy is deleted on the kept result, a new pick, closing the form, `onCleared` and the next start. The same step asks for the permissions password when the PDF's limits forbid what the tool does (`ToolRights.kt`, `PdfRight`): changing for the editing tools, copying for the tools that take text or pictures out (PDF to images, Word, Excel, PowerPoint and text, Extract images, Translate; F860). Import to library asks for it too when the PDF has any limit, because the library's copy has none (`DocumentImporter.importPdf`; F865), and so does Images to PDF before it takes pages of a PDF that forbids copying (`PdfPagesForImages`; F867).
- `data/ToolResultsStore.kt`: files the tools made, in `files/tool_results/` (FileProvider name `tool_results`), kept until the user deletes them. `PdfToolsViewModel.launchTool` moves every finished output there from `cache/exports`, which stays the one-day work area. Decision (F138, 2026-11-12): keep until deleted, never cleared silently. `feature/tools/ToolFileRows.kt` (`FileThumbnail` with an in-memory LruCache), `phonepdfs/MadeWithToolsPane.kt` (Files) and `library/HomeRecent.kt` (Home) show them; `PdfViewerScreen` has a `PageThumbStrip`.
- `data/ScanHistoryProtection.kt` (F139): QR history file = header `SPH\u0001` + 12-byte nonce + AES-256-GCM ciphertext; key `scanpro_qr_history_aes_v1` in Android Keystore, created on the history worker thread. Decision (owner patch, 2026-11-12): QR history is device-bound (excluded from device transfer; cloud and pre-12 backups already exclude all files). `imaging/PdfTextImage.kt`: text the built-in PDF fonts cannot encode is drawn with Android fonts into one image per document and placed by matrix. `scripts/ci/scanpro-quality-audit.py`: read-only source audit, first CI step.
- Edit PDF, text over pages (F1038): `DocSaver.save` first runs `DocFlow`, which decides whether two pages are plain enough (`goesOn`) and moves what is past the foot of a page to the top of the next.
- Edit PDF, changes to how a page is built (F1036, F1037): `DocModel.rebuiltPages` names them, `EditPdfSessionViewModel.rebuild` saves them into a new working copy at once and reads only the changed pages again (`DocSaver.Report.untouched`, `DocExtractor.extractRest`).
- Edit PDF over several blocks (F1031, F1032): `feature/tools/edit/doc/DocRange.kt` has the places, reading order and search (no UI); `DocRangeLayer.kt` the touches, handles and bar; `DocFindBar.kt` the find bar. `DocEditViewModel` holds the selection, valid only for the model it was made on, and makes each action one Undo step.
- Passport photos (F993): `imaging/PassportSheet.kt` lays the sheet out in millimetres and writes it; `feature/tools/image/PassportPhotosPage.kt` is the page. A page border (F1030) is a third `PdfAddImageTools.Mark`; page and preview are drawn from the same `borderLines`.
- New PDF tools (F296–F306), one engine object in `imaging/` and one page or editor in `feature/tools/` each, wired through `ToolCatalogue`, `ToolsLanding`, `ToolIntroDialog`, the demo scenes, `PdfToolsScreen` (tool-id sets) and `PdfToolsViewModel.launchTool`: `PdfCompareTools`, `PdfAnnotateTools` (+ `AnnotatePdfViewModel`, display-to-PDF mapping reused by Fill scanned forms), `BatchTools`, `PdfStraightenTools` (pure-Kotlin projection profile, lossless `cm` rotation), `PdfAddImageTools` (`/Artifact /Subtype /Stamp`), `PdfSanitiseTools`, `PdfBookmarkTools` (+ `BookmarksEditorViewModel`), `PdfAExportTools` (sRGB ICC generated in code, hand-written XMP, Liberation Sans from PDFBox-Android), `PdfFillScanTools` (+ `FillScanViewModel`, pure-Kotlin line and box finder). No new dependencies.
- Tool features of F307–F309 (2026-12-02), no new dependencies: `MergeOptions` (interleave, reverse the second file; pure `pageOrder`) in `PdfToolsEngine`; `imaging/PdfSplitPlans.kt` (chapters from the outline via `PdfBookmarkTools.read`, size plan from the bytes each page adds to its part, walking its COS objects without following other pages or `/Parent`); `imaging/SensitiveDataFinder.kt` (pattern and checksum finder over the Redact text index, nothing leaves the phone); `BatesConfig` in `PageNumbersConfig`. Strings of this session in `res/values*/strings_tools_advanced.xml`.
- "Same settings on another PDF" (F309): `launchTool` takes an optional `Repeat(tool, run)`, the same call with another file, kept in memory only (never saved state or disk, so no settings or redaction words are written anywhere); the screen marks `repeatPending` and runs it when the next picked file is ready (after its password, if any) instead of opening the options page.
- Editors with a Save (Annotate, Fill scanned form, Bookmarks) stay alive while the save runs (`savingEditor` in `PdfToolsScreen`): hidden, cleared only when a result arrives, shown again after a failure, refusal or cancel (F308).
- `imaging/PdfStructureCarry.kt` (F291): Merge, Extract and Organise copy the source's bookmarks (only those leading to kept pages, zoom kept) and form fields (only those shown on kept pages, renamed on a clash) into the new document; Split copies bookmarks only, since one form's field objects are shared by every part. `PdfToolsEngine.sweepForeignPages` (F290) then cuts any reference to a page left out.
- Database version 6 (R185): `pages.image_revision` counts redraws of a page's image; `MIGRATION_5_6` adds it (old pages 0). `DocumentStore.commitPages` saves a step's page results into the document as it is now and applies each only while the revision still matches its snapshot (image edits fail, text-only results are dropped); `editSinglePage` also holds a per-document lock; text saved since a step read a page is kept over the step's older read. `DocumentStore.commitStructure` does the same for steps that change the page set or order (organiser, undo/redo): fields from the current document, untouched pages as they are now, and a clean failure if the pages changed meanwhile (R188). `pages.ocr_words_json` is kept for hand-corrected pages when each word was edited in place (`correctedWords`); a corrected page with no boxes is unpositioned and stays out of the PDF text layer (R186).
- Database version 5 (F299): `documents.title_sort` holds `TitleSortKey.of(title)` (accents and case folded, numbers padded); sorting by name orders by it in SQL and Kotlin; `MIGRATION_4_5` fills it. Scan imports run as foreground WorkManager jobs (`OperationForegroundService.workerForeground`; `SystemForegroundService` declared with type dataSync).
- Database version 4 (F293): `page_fts` uses the unicode61 tokenizer; `MIGRATION_3_4` in `data/DocumentDatabase.kt` rebuilds the index from its own rows and is registered on both Room builders (the library and moved-aside libraries).
- `imaging/PdfStampTools.kt` (F295): ScanPro's watermarks and page numbers are drawn inside `/Artifact` marked content (`/Subtype /Watermark` or `/PageNum`); the same file finds and removes labelled and unlabelled ones by reading the page's content tokens, and removes other apps' page numbers through `PdfTextEditor`.
- `imaging/VisualText.kt` (F291): text read off a page in visual order turned into reading order (java.text.Bidi) with presentation forms as plain letters (NFKC); used by Edit PDF text spans and PDF to Excel words.
- `imaging/PdfToolModels.kt` (moved from `PdfToolsEngine.kt`, F452): `WatermarkGeometry` maps the page as seen (rotation, CropBox) back to stored PDF coordinates; the preview and the saved file share it.
- Edit PDF session also records `locked` (a protected PDF's unlocked copy: never restored after process death, folder deleted in `onCleared`), per-segment `notes` (saved message) and a `notice` flow; `ListDetailLayout(twoPane, …)` composes the list from one place, and the FILES pane back stack is reset on narrowing (F458, F459).
- Signed-PDF question (F842): `feature/tools/edit/SignedSaveQuestion.kt` holds the check and warning that Edit PDF, Fill form and Fill
  scanned form show before a save that would make a digital signature invalid.
- Tool run marker (F845): `feature/tools/ToolRunMarker.kt` keeps one small file per running PDF tool in the no-backup folder (progress
  title only, never a file name), so a run ended together with the process can be mentioned at the next start.
- Edit PDF screen (P2-1, F450): `feature/tools/edit/EditPdfShell.kt` hosts the existing text, mark-up and add-image editors as modes of one screen; `EditPdfSessionViewModel` keeps the session. Chosen model: **each mode's changes are applied to a working copy when leaving the mode** (the existing save paths already write a whole PDF, so no engine changed), in `cache/pdfedit_session_*`, never the original. `EditPdfSession.kt` keeps one ordered list of segments (mode, input copy, output copy, the editor's undo snapshot as JSON) so Undo can step back across modes; it is saved beside the copies and in `SavedStateHandle`, so it survives process death. Save still writes a copy through `PdfToolsViewModel.saveEditSession` (replace: R218).
- Edit PDF save over the original (PLAN-edit-3, F480): `imaging/OriginalPdfReplace.replace` checks the edited file, copies the original to a safety copy (kept in Your results), writes with "wt", reads back and compares hashes, and writes the safety copy back on failure. `PdfToolsViewModel.originalToOverwrite` offers it only for a writable content URI (`canWriteOriginal`) that is not encrypted (`isEncryptedOrUnreadable`), or for the unlocked copy of a protected PDF whose password is held (locked again). Edit paragraph: `PdfTextEditor.paragraph(spans, index, edits)` (PLAN-edit-2). Loading: `core/designsystem/scenes/ScanProLoading.kt` is the one loading state (delay, minimum time, reduced motion; PLAN-load-1).
- List-detail on wide windows (P2-3, F451): `navigation/ListDetail.kt`. At 840 dp or wider the Files route shows `ListDetailLayout` (list 40 %, 360 to 480 dp; document beside it) and hosts `DocumentRoute` in a nested `NavHost` with its own `NavController`, so `DocumentViewModel` gets its id from `SavedStateHandle` as full screen; opening another document replaces the pane's entry (one view model kept). The Phone PDFs route does the same with `PdfViewerScreen`, which needs no view model, so its pane is plain state. No new dependency (not `material3-adaptive`).
- External PDFs (R95 (1), F436, `c4008d9`): `ExternalViewIntent.kt` sends an `ACTION_VIEW` PDF to the viewer (`pdf_viewer?...&external=true`) instead of importing it; the viewer's "Add to library" imports it on request. Pictures are imported as before. Since F480 a single shared PDF (`ACTION_SEND`) takes the same route; Since F481, when the activity was started for the file (`queueExternalPdfView(closeAppOnBack = true)`), `AppViewModel.standalonePdf` is set before the first frame and `ScanProApp` shows only `ui/ExternalPdfOnly.kt` (the viewer, below the lock gate, above the language picker): no Home or NavHost; Back finishes the activity; "Add to library" clears it and imports. Photos from other apps (F482) go through `AppViewModel.reviewExternalPhotos` to `photosToReview`; `ScanProApp` opens `cameraIncoming()`, whose screen takes them once (`takePhotosToReview`) and feeds them to `CameraScannerScreen(incomingPhotos)`, which copies them in by its gallery-pick path and opens the review (unless Review after scan is Never: saved at once). The viewer reads a `content://` PDF in place via `ContentResolver.openFileDescriptor` and copies it to the cache only when that fails (pipe, protected file) or for printing.
- `core/designsystem/scenes/HeaderScenes.kt`: `HeaderSceneStrip`, the small random scenes in Home's top bar (Canvas drawings, `withInfiniteAnimationFrameMillis`, state read in the draw phase). `HeaderSceneBag` (pure, tested) is the play order: every scene once, shuffled; the scenes still to come are kept in the preference file `header_scenes`, so each app opening shows a different one (F233). The larger scenes are drawn by `scenes/header/HeaderArtScenes.kt` through `drawHeaderArt` (one remembered `SceneScratch`, no sky of their own); the strip draws the sky behind every scene, fades scenes at both ends, stops after `MAX_SCENES_PER_VISIT` and under Battery Saver (F464). `BrandMark(sweep = true)` on Home animates the scan line (`BrandSweep`: once per launch and when the document count rises).
- `feature/settings/SettingsAboutPage.kt`: About ScanPro (version, privacy, share, rate).
- `feature/settings/SettingsSearch.kt`: settings search and jump-to-row (`SettingsLocator`), backup status and explainer.
- `scanner/ui/CameraScannerScreen.kt`: `ScanIntroDialog`, first-use explainers for Document, ID Card and Book, with one "don't remind me" preference per mode.
- Decision: view-model tool work runs on `Dispatchers.IO`; `DocumentDatabase` builds Room lazily so the first frame does not wait for disk.
### Moved-aside libraries (item 5)

`setAsideNewerDatabase` moves a database written by a newer schema to `scanpro-room.db.newer-v<N>`. When this build's schema is `>= N`, `DocumentDatabase.movedAsideLibraries()` lists it and `LibraryRoute` offers to restore it. Restoring opens the old file as a second Room database and copies in only documents whose id is missing here and whose folder still exists; nothing is overwritten. The file is then renamed to `.restored-v<N>-<time>` (or `.declined-v<N>-<time>` for "Do not ask again"), never deleted. "Not now" hides the offer for the session only.

### QR scanner, history and generator (F134)

- `scanner/BarcodeFrameAnalyzer` reports every code of a frame with its ML Kit box and the upright image size (`onCodes` returns true to pause). `scanner/QrOverlayMath` maps the boxes to the FIT_CENTER preview (pure, tested); `scanner/ui/QrOverlay` draws the outlines (48 dp minimum) and the chooser sheet. One code with no outlines showing opens the sheet at once; two or more only show outlines.
- `scanner/ScannedCode` is the model the result sheet renders. It is built from an ML Kit `Barcode` for live scans and parsed from the stored raw text for history (Wi-Fi, vCard, MECARD, events, geo, mailto, tel, sms, links).
- `data/ScanHistoryStore` (`@Singleton`): `filesDir/scan_history.json`, newest first, 200 entries, written on one worker thread through a temp file and rename; switch `scanHistoryEnabled` in `SettingsStore`. It holds raw text, so Wi-Fi passwords are stored unencrypted like the rest of the library (R20); the list shows the network name and search ignores the password.
- `feature/qr/*`: history and generator screens with their view models, payload builders (`QrPayloads`) and the ZXing encoder (`QrEncoder`: error correction M, 4-module quiet zone, 1024 px). Dependency: `com.google.zxing:core:3.5.4` (Apache-2.0, pure Java, no network).
- Destinations `QR_HISTORY` and `QR_GENERATOR` in `ScanProDestinations`, reached from the camera's QR mode.
- F166: `QrForm` (form state and validation per kind), `CodeFormat`/`CodeStyle`/`QrCorrection` (`QrEncoder.encode` via ZXing `MultiFormatWriter`, EAN-13 and Code 128 too), WCAG contrast check, `ScanHistoryEntry.created` (JSON `made`), `ScanHistoryCsv`, `LinkSafety`. Strings in `strings_qr_new.xml`.
- F167 (tools): `PdfToolsScreen.kt` keeps the screen and state; catalogue in `ToolCatalogue.kt`, organiser in `PageOrganizer.kt`, dialogs in `CompressPdfDialog.kt`, `PdfToolDialogs.kt`, `ImageToolDialogs.kt`, `CleanupToolDialogs.kt`. Engines `imaging/PdfCleanupTools.kt` (blank pages, greyscale, flatten, extract images) and `imaging/PdfMetadataEngine.kt`. Strings in `strings_tools_new.xml`.
- F193 (image tools): `ImageToolDialogs.kt` holds Compress, Convert and Resize image; `ImageToolParts.kt` the shared pieces (`rememberLoadedImage`, `ImagePreviewCard` with Original / Result, `BeforeAfterRow`, and `estimateOutput` / `estimateTargetSize`, which run the engine's own encoding on a 1280 px sample off the main thread, 250 ms after the options stop changing); `ImageCropEditor.kt` the straight crop editor, which hands an `ImageCropSpec` (fractions after a quarter-turn and mirror) to `ImageToolsEngine.cropToFile` / `cropImageRect`. The document corner editor (`CropEditorDialog`) is no longer used by the image tools. `ImageToolsEngine.MAX_IMAGE_SIDE` (8000 px) is the one decode limit for every image tool.
- F165 (settings): `SettingsScreen.kt` (route, bar, navigation, search), `SettingsMainPage.kt`, `SettingsComponents.kt`, one `Settings*Page.kt` per page incl. `SettingsShortcutsPage.kt`. Strings in `strings_settings_new.xml`.

### Sign PDF, PDF to text or Word, Insert pages (F135, F136)

- `imaging/SignPdfEngine`: renders nothing itself; `SignGeometry` turns a stamp's position, size and rotation into a PDF `cm` matrix through `PdfTextLayerMath.toPageSpace` (page rotation and crop-box origin). `stamp` appends to each page with `PDPageContentStream` in append mode. `feature/tools/sign/SignPdfViewModel` keeps the session across rotation; `feature/tools/sign/SignPdfScreen` is drawn inside the Tools screen. The working copy lives in cache (`sign_*`, swept by `CacheCleaner`).
- `imaging/PdfToTextEngine`: per page, text layer first, then OCR through an injectable function; output `.txt` or `.docx` (`DocxExporter`). `imaging/InsertPagesEngine`: validates and merges the arranged pages with the chosen pages of a second PDF. `PdfPasswordNeededException` ends a run with a question; `PdfToolsViewModel` asks and retries with a memory-only password.

## Scanning quality, conversions and tool feedback (F124-F133)

- `feature/tools/redact/RedactBoxesEditor.kt` (F174): full-screen page viewer with rectangle drawing (drag to draw, tap to pick, normalised boxes), feeding `PdfRedactTools.redactBoxes` → `boxesToMatches` → the F172 redaction writer.
- `imaging/PdfLayoutTools.kt` (F173): `PdfNupTools` (2 or 4 pages per sheet as form objects, placed as displayed via `seenMatrix`) and `PdfHeaderFooterTools` (edge text placed as seen, picture fallback for scripts Helvetica lacks). Same seam pattern as the other tool engines.
- `imaging/PdfCropRedactTools.kt` (F172): `PdfCropTools` (crop box per page, measured as displayed and mapped back through /Rotate) and `PdfRedactTools` (PDFBox text positions → black boxes → matched pages rasterised, others imported). Both follow `PdfCleanupTools`' seam pattern: the decisions take `pageSize`/`draw` lambdas, so the unit tests run without PdfRenderer.
- `imaging/MatFilters.kt` (F171): COLOR/GRAY illumination is estimated content-free (ink closed away at low resolution, dark blocks filled from surrounding paper) instead of a plain blur of the page, and the COLOR path neutralises the lighting's colour cast from the paper's Lab a/b (clamped). Measured by `scripts/scan-bench` `enhance`, which scores every filter on degraded known pages.
- Viewer bars (F795): `feature/viewer/ViewerBars.kt` holds the reading top bar (`ViewerTitleBar`), the line for a PDF that is not in
  the library, the bottom bar of named actions and its Tools sheet; `PdfViewerScreen` keeps the search bar and the menu. Pages are
  drawn on `BackgroundWork.viewerPages`, one thread of their own (F797).
- `BookFoldCut` in `scanner/GutterFinder.kt` (F818): Document mode cuts an open book's outline at the fold; `DocumentEdgeDetector` calls it
  on the outline it found. It sits in that file because the scan bench compiles a fixed list of sources.
- Edit PDF, document mode (F814-F816): `imaging/doc/DocScanStyle.kt` reads a scanned line's family and weight for `DocScanPatch`;
  `DocTables.Strict` decides which text-only tables get cells; `DocImages.kt` lists a page's pictures in drawing order and `DocSaver`
  re-places, removes or swaps them, dropping a picture's resource when nothing draws it any more.
- Plans (F813): `core/plan/Plan.kt` is the one place that says whether a tool may be opened; the app ships with `FreePlan` only. The gate
  is in `PdfToolsScreen` (`launchTool`, `openOrAskFor`), the sheet in `feature/tools/PlusSheet.kt`. The paid plan and Google Play Billing
  are outside the build: `docs/planning/PLUS_SWITCH_ON.md`.
- Block numbers in Edit PDF (F1054): a block's number depends on the running heads and usual letter size found over all pages, so `DocModel.reading` (`DocReading`) is kept with the Undo steps and given to `DocExtractor.extract` when the same file is read again. `DocSnapshot.decode` never trusts a number alone: the block must have the same `sourceSpans`.
- Saving in Edit PDF, what moves (F1066 to F1081): `DocSaver` cuts a page into units (a text, a table row with its lines, a picture, a chart with its caption); what grows first takes the blank room below (`spare`, `floorsOf`), then pushes, then the rest goes to a new page unit by unit. `DocPageLayout` (the editor's picture) uses the same parts (`DocSaver.rowParts`), so what is seen is what is saved.
- The look (F1049): `core/designsystem/Theme.kt` `finished(dark)` gives all five palettes the same page, card, bar and field tones, so change tones there and not in `Palettes.kt`. Cards use `Modifier.softLift(shape)` (`SoftLift.kt`: a soft shadow in light, nothing in dark) before their background and have no outline. Import `FilterChip` and `AssistChip` from `core/designsystem/Chips.kt`, not from Material. Tools list items use `fadingItem`.
- Dark mode rules (F805), in `core/designsystem/DarkModeColours.kt`: a mark on the white of a page uses `onPaperAccent()`, never
  `primary` (a pastel in dark); text on a tinted, chosen card uses the container's on-colour (`choiceHintColour`); a bar with the page's
  own colour adds `barTonalElevation()`. A full-screen dialog in the theme's colours calls `ThemedDialogBars()` first.
- `imaging/PdfThumbDisk.kt` (F798): first-page pictures of PDFs outside the library, kept in `cache/file_thumbs` between starts.
  `mayKeep` is the rule that keeps anything from the app's own folders out; `SECURITY.md` has the reasons.
- `scanner/PrintedBlockPage.kt` (F794): when the outline that won is a block printed on the page (paper beside all its sides, print
  inside), the page round it is looked for with the print wiped away; never for a block that is a sheet of its own on a larger one.
  The live camera looks once in six frames.
- `imaging/PageShape.kt` (F794): the true proportions of a page seen at an angle, from its four corners alone. `CropQuad.asSeen`
  marks outlines saved before, which keep the old proportions so their marks stay where they are. `ImageProcessor.renderPage` cuts the
  saved page once, straight from a photo read up to 1.3 times larger (not on phones low on memory).
- `scanner/SheetFinder.kt` (F986): a second look at an outline the detector chose but whose own sides are weak, or plainly run on past its
  corners (a printed band taken for an edge, a whole pile of paper). Straight edges are found over a 480 px copy by gradient-voted Hough
  lines, strongest first in every strip; all four-sided shapes of them are measured by how much of each side runs along a real edge of one
  direction. It only replaces the outline by a clearly better one; Document mode only. Measured on a desktop, not on a phone.
- `scanner/LineQuadFinder.kt` (F168, F169): when no closed outline is confident (score below 0.5), `DocumentEdgeDetector` rebuilds the page from straight runs of the Canny map's curves (and, when those give nothing, the faint map's), kept only if the union of both edge maps runs along most of the perimeter and the sides stop at the corners. F169 also moved the detector's Otsu masks and faint-edge stage to a half-size copy: same regions, about a third less time per frame. F170 put the fallback sources (adaptive+Canny, dark mask) behind the same gate and snaps a coarse winner's sides onto the full-resolution brightness step (at most 5 px), halving detection time against F168 and roughly halving most scenes' corner error again. Measured with `scripts/scan-bench/`, a desktop Gradle project (not part of the app build) that compiles the detector sources unchanged against stubs and desktop OpenCV (`org.openpnp:opencv` 4.9, bench only).
- `scripts/ml-detector/` (F307, tooling only, not in the app build and no new app dependency): Python kit for ScanPro's own page detector (docs/ml/ML_DETECTION_PLAN.md). Synthetic labelled scenes (`generate.py`, OpenCV/NumPy), Label Studio import, a MobileNetV3-Small (minimalistic) network with a stride-4 decoder giving class (none/page/book/ID card), page mask and six corner/spine heatmaps, training in TensorFlow/Keras (Colab GPU, owner's choice), export to a full-int8 TFLite file (uint8 input, about 0.8 MB) and a scorer for the plan's targets. Decisions: corner losses ignore which corner is called first (the app sorts corners clockwise from the one nearest the frame's top-left); the soft-argmax decode stays outside the int8 model because an 8-bit softmax over 4,096 cells collapses to zero; letterbox input (aspect kept, zero padding right/bottom). `scripts/scan-bench` `images=` writes the classical detector's predictions in the same format as the baseline. `combine.py` prototypes the Phase 2 rule (model for presence and rough place, classical corners where both outlines agree). Phase 2 (a LiteRT dependency and `NeuralPageFinder` in the app) is not started.
- `scripts/ml-detector/train_seg.py`, `models/scanpro_doc_seg_v2.tflite` (F390, T82): v2 segmentation model with v1's I/O contract (MobileNetV2-style encoder-decoder, 0.22 M params, 35 M MACs, fp32 932 KB, ops CONV/DW/ADD/RESIZE_BILINEAR/LOGISTIC so the bench interpreter runs it); trained from scratch on `generate.py --v2`. Not in the APK; the app still bundles v1 with the finder off (R106).
- `imaging/PageInk.kt` (F978): the colours of a PDF page as shown and as written, so edited text keeps CMYK and spot inks.
- `imaging/MatFilters.kt` (F182): Colour, Grey and Whiteboard are built on the same shadow-divided page as Auto Clean (`cleanPage`: `removeShadows`, levels, saturation, unsharp); Black and white is the adaptive threshold plus everything solidly dark after the divide (`blackWhiteDocument`); `paperStats` judges paper after taking the light's tint off. The Lab/CLAHE path of F171 is gone.
- `imaging/WhiteboardLook.kt` (F530): pure-OpenCV whiteboard test on a cut-out page (aspect, pale neutral surface, mark share, median mark height, stroke thickness or colour). `ImageProcessor.looksLikeWhiteboard` cuts the page along its outline; the camera runs it off the main thread for each Document-mode page with no chosen look and starts such pages on `PageFilter.WHITEBOARD`. Benched by `scan-bench whiteboard` (false alarms on real pages).
- `imaging/PdfSignatureCheck.kt` (F537): integrity check of PDF digital signatures with Bouncy Castle CMS over the byte ranges read from the file (adbe.pkcs7.detached, ETSI.CAdES.detached, adbe.pkcs7.sha1); results shown by `SignatureSection` in File info. No trust store, no network.
- `scanner/LiveChroma.kt` (F184): the detector's colour-strength map made from a camera frame's Y, U and V planes at a quarter size; `OpenCvDocumentAnalyzer` passes it to `DocumentEdgeDetector.detect`, so the live outline and the saved crop use the same sources.
- `imaging/ImageProcessor.processPage` (F183): a page with an outline is read from its own area of a large photo (`decodePageArea`, `PageArea`), so the render limit applies to the page, not to the photo it was cut from.
- Colour edges and outline choice (F213): `DocumentEdgeDetector.detect(gray, chroma, colourPlanes)` takes the Cb and Cr planes as one 2-channel Mat (`colourPlanes(rgba)` for a photo, `LiveChroma.planes` for a camera frame) and adds their Canny edges to the brightness edges; `preferEnclosing` then swaps the winning outline for one that encloses it, shares three sides and scores at least 85% of it (a card's face against the card, one page against the book spread).
- Outline choice on real photos (F411): in document mode the winner is the candidate with the best score × (0.2 + 0.8 × mean share of its sides on an edge), the score itself staying the confidence; side support never overturns an enclosing, edged plain winner unless the pick is lighter than its surround. `DocumentDetection.clearPageOutline` lets a far page (every side on an edge, lighter than its surround, page-shaped or written) be a photo's crop down to `MIN_FAR_PAGE_AREA` (5 %). `PageLikeness` also refuses a screen inside a dark bezel. Measured with `scan-bench docscanner` (DocScanner val) and `extra noml hard smallobj`. F414 adds two rules of the same kind (a desk region closed by the frame yields to the lighter, edged outline inside it; a printed block yields to the lighter page round it) and snaps every winner's sides outside ID-card mode; every mode but ID card follows document mode. F415: `scanner/GutterFinder.kt` cuts the winner at an open book's fold (an inner line along one long side, on Canny edges for most of its length, and on no other side); the far-page gate checks `PageLikeness.looksLikeObject` itself in every mode it runs in.
- `scanner/SmoothPaper.kt` (F1006) finds smooth paper on a patterned ground; `scanner/CardTint.kt` and `CardInGuide.kt` (F1012) find an ID card by colour inside the guide
- `imaging/PageRim.kt` (F1018) runs in `ImageProcessor.cropPage`, so previews, saved pages and filters all get the same clean edges
- `intelligence/PageRows.kt` (F1015) turns read words into printed rows and columns; `imaging/ScanDocx.kt` and the Excel export lay them out
- `feature/document/PageTurns.kt` (F1016): turns shown before they are saved. `OperationRunner.runQuick` is the queue without the busy state; use it only for an edit the screen already shows
- `core/ui/CropView.kt` (F1014): where the photo stands on both crop canvases; `core/designsystem/GestureHand.kt` (F1005): the drawn hand hints
- `imaging/doc/DocForms.kt` (F1027): a form's phrases as cells that stay in place (`TextBlock.inPlace`), only for Translate PDF; `DocTranslate.fitted` makes letters smaller before anything spills. `intelligence/LanguageGuess.kt` (F1024) tells a PDF's language from its words
- `work/PhoneCopies.kt` (F1021): optional copies through MediaStore; `data/PhoneCopySetting.kt` holds the choice. `PageRows.reading` (F1020) gives a page's text and words in the same order
- `scanner/OutlineGlide.kt` (F1043): moves the drawn outline between two analysed frames and fades it; `DocumentBoundaryOverlay` runs it.
- `scanner/OutlineTracker.kt` (F213, F1042): `OutlineTracker` turns the detector's per-frame outline into the one drawn (400 ms hold over missed frames, three agreeing frames before a far outline is taken, distance-scaled following); `IdCardOutline` decides whether a detected outline is the card in ID card mode's guide (used for the live outline and for the saved crop). Plain Kotlin, JVM-tested; the analyser's steadiness and auto-capture still read the raw outline.
- `scanner/PageNet.kt`, `scanner/DocumentSegmenter.kt`, `app/src/main/assets/scanpro_page_net_v3.tflite` (F1082): the learned page finder, **switched off** (`PageNet.IS_ON`, R106). `PageNet.input` makes a 256 x 256 colour picture of the frame, `DocumentSegmenter` runs the network (MobileNetV2 at width 0.35 with a small head, 0.7 MB in half precision) on one CPU thread of its own through LiteRT, `PageNet.read` turns the three 64 x 64 maps (surface, edge, corners) into four corners and a sureness. `DocumentEdgeDetector.detect`/`detectLive` take that as `learned` and weigh it against the edges' own outline; the corners are slid onto the edges beside them. Live frames use it only when it is ready (`findIfReady`) and it stops itself on a phone where a run takes more than 70 ms. Trained with `scripts/ml-detector/pagenet` (sources and licences in its README); measured with `scripts/scan-bench` (`net=<file>`, `folder`).
- `scanner/MlPreprocess.kt`, `scanner/DocumentMlScorer.kt` (F292): the first learned scorer, off since R106 (`IS_TRAINED = false`); its network is no longer in the app (`scripts/ml-detector/models/scanpro_doc_seg_v1.tflite`, only for the bench).
- `scanner/PageLikeness.kt` (F374, T72): text-like ink and paper level inside an outline; with no ML score, document mode, the photo crop gate refuses a dark-rimmed outline with no writing inside or a blank inside no brighter than its surroundings. `DocumentEdgeDetector.recoverHiddenCorner` rebuilds a corner hidden by a finger at the frame edge from the other three.
- `scanner/PageFraming.kt` (F177): `framedSides` counts an outline's sides whose inside edge is clearly darker than both the surface outside and the outline's middle; `DocumentDetection.isFramedObject` (3+ sides) keeps laptops and keyboards out of `isConvincingPage` and unrescued `isUsableOutline` (`mlPageScore < 0.72f`). A separate object so JVM tests run it without the Android OpenCV loader.
- `scanner/DocumentEdgeDetector.kt` colour source (F175): `chromaMap(rgba)` makes an 8-bit map of each pixel's chromaticity (channel share of r + g + b) distance from neutral, which a shadow does not change (F176; near-black pixels fade to neutral); `detect(gray, chroma)` splits it at its Otsu level and searches both halves as page candidates (weight 0.96), only when the halves' mean strengths differ by 24 and each covers 8% of the frame, so a page whose edge a shadow hides from the brightness is still outlined against a coloured surface. `detect(bitmap)` supplies it; the live analyser, which only has the brightness plane, does not (R57).
- `scanner/DocumentEdgeDetector.kt`: a sixth candidate source for faint page edges (Canny with low limits on a widely blurred copy). Measured by `androidTest/.../scanner/ScanDetectionBenchmarkTest.kt`: 12 generated scenes with exact corners, run on a phone with `am instrument` (never Gradle's connected tests, which uninstall the app).
- `scanner/ui/CameraScannerScreen.kt`: values that change every analysis frame (outline, shutter ring, guidance) are read while drawing or from a coroutine, not during composition, so the camera screen does not recompose per frame.
- `imaging/PdfRepairEngine.kt`: Repair PDF (forgiving re-parse and rewrite, else rebuild readable pages as pictures).
- `imaging/PdfToTextEngine.kt`: a third output, Excel; word positions come from a position-aware PDFBox stripper or OCR, and `intelligence/OcrLayout.table` rebuilds the columns for `XlsxExporter`.
- `imaging/OfficeToHtml.kt` (`Pptx`): PowerPoint to PDF, one page per slide in slide order. Since F291 each picture's data is written once as a CSS rule (`MediaSheet`, `img.mN{content:url(data:...)}`) and every use is an `<img>` naming it; slide tables, DOCX text boxes and XLSX dates (from `styles.xml`, 1900 and 1904 systems) are rendered.
- `imaging/PptxExporter.kt`, `imaging/PdfToPptEngine.kt` (deleted; no longer in the source tree, see the Tools note below): PDF to PowerPoint, one picture slide per page; a dependency-free .pptx writer (master, layout, theme).
- `core/ui/UiUtils.kt` `openFile`: a tool result opens with an "Open with" app chooser, not a share sheet.
- `feature/tools`: the processing card is a large ring with the real percentage; `ToolResultDialog` plays a short success burst (skipped when animations are off); Compress PDF remembers its last level in the `tools_ui` preferences.
- Decision: competitor studies (Adobe Scan, iLovePDF) informed patterns only; no proprietary assets or code. ScanPro stays offline: no cloud conversion, accounts or usage limits.

## Home recents, tabs, Settings pages, launch (F140)

- Home has one "Recent" section, `library/HomeRecent.kt`: at most five rows mixing scans, files made with tools and opened PDFs, each with ⋮.
- One file menu (F791): `core/ui/FileActionsSheet.kt` draws the picture, name, facts and rows; the callers list what a kind of file can do: `DocumentActionsSheet` (scan), `ToolResultSheet` and `RecentPdfSheet` (`tools/ToolResultActions.kt`), `PhoneFileSheet`.
- One main button per screen (F788): `core/designsystem/Brand.kt` `MainButton`, `danger = true` where it removes something. The finished tool is a bottom sheet (F790, `ToolResultDialog.kt`); `PickedFileRow` and `LocalReturnToFileStep` give a tool's page its file and Change (F789).
- "See all" for opened PDFs or results sets the one-shot `ToolsFocusRequest` and switches to Tools; the Tools list takes it once that list has loaded and scrolls with `LazyListState.scrollToKey` (`ToolsLanding.kt`).
- Tab transitions (`ScanProNavHost.enterFor/exitFor`): between top-level tabs one layer fades over an opaque screen (pop: outgoing fades; navigate: incoming fades over `KeepUntilTransitionsFinished`); pushed screens slide without fades.
- Settings: `SettingsPage` enum; the main page lists pages, `SettingsSection(page)` draws only on its page (`LocalSettingsPage`); each page has its own scroll and `SettingsLocator` inside an `AnimatedContent`.
- Launch: `MainActivity.activityCreatedInProcess` makes the first activity of a process a launch even with saved state; the splash exit listener waits (max 1.5 s) for theme, palette and lock settings before handing over.

- **Tool pages (F147):** `feature/tools/ToolPage.kt` is the shared full-screen scaffold for tool options (top bar with Close, scrolling option cards, sticky action button with a reason line when disabled); `ToolChoices.kt` holds the remembered OCR script choice. Multi-file tool results are unpacked on demand into `cache/exports/shared_parts/` for sharing (swept with the other exports after a day).

### Second round 2026-11-16 (F160–F163)

- Undo without data change (F433): `ToolResultsStore.hide`/`unhide` keep a deleted result on disk until its message goes; `DocumentCatalog.deleteFolder` returns the ids it emptied so Undo can re-file them.
- F443: the pending result delete lives in `data/PendingResultDelete.kt`, held by `PdfToolsViewModel` and run on the `@ApplicationScope` scope through one IO worker (rotation keeps the Undo; a cleared ViewModel still deletes). Folder Undo goes through `DocumentCatalog.returnToFolder`, which skips documents moved meanwhile. `AutoEnhance.shadedPage` also checks `colourfulFraction` (R216).
- Too-big files (2026-12-22): `core/util/FileLimits.kt` holds the size limits and copies with a cap; it reports to one `tooBig` flow, and
  `feature/feedback/TooBigFileDialog.kt` (hosted in `ui/ScanProApp.kt`) shows the one pop-up. New imports should copy through it.
- Photos and paper (2026-12-22): `AutoEnhance.sheetFillsFrame` decides whether a picture in Enhance photo is a page; a photo keeps its
  colours (`MatFilters.autoPhoto`) and never goes through the paper steps. `imaging/PageCleanup.kt` holds Remove shadows and Remove
  fingers. `imaging/Enlarger.kt` makes a picture 2 or 4 times bigger in strips. No AI model, by decision: the free ones that fit were
  trained on research-only pictures and invent letters and faces.
- Tabs and Back (2026-12-22): `navigation/TabVisits.kt` (`TopOnTabTap`, `OnTabTappedAgain`, `FreshEachVisit`) opens a tab afresh;
  `tabFilled` in `PdfToolsScreen.kt` is the one value that hides the Tools list and bottom bar while a tool is open. Every editor has one
  `stepBack` for its arrow and the system Back; the last step is `rememberLeaveGuard` / `LeaveQuestion` (`core/ui/UnsavedWork.kt`).
- Unfinished work: `feature/tools/kept/` (`KeptWorkStore`: one folder per piece of work in `files/kept_edits`, one writer in order;
  `KeepWork`: an editor hands its draft over 0.5 s after a change). Refuses the unlocked copy of a protected PDF.
  `PrivateNames` (F793) marks work named after a scan in a closed locked folder; the card then shows no name.
- Edit PDF bars: `EditPdfBars.kt` (`EditHostBar`, `EditLead`, `EditToolBar`) is the one top bar; `AnnotateMarkBar.kt` the bar of a selected
  mark; `imaging/TextMarks.kt` joins highlights. Edit text draws over the page's own picture with `DocFieldShape`, `DocScreenText`, `DocPagePaint`.
- Edit text fonts (F949, F952): `imaging/PdfOwnLetters.kt` finds an embedded font's letters and writes them with the PDF's own codes; `imaging/doc/OutlineFont.kt` makes a small font file of their outlines for the screen; `imaging/PdfPageDrawer.kt` is the `PDFRenderer` to use for any page PDFBox draws (it puts a library fault right). `feature/tools/edit/doc/ListNumbers.kt` counts printed lists on.
- Camera Auto: `scanner/PageEvidence.kt` asks whether what is inside an outline looks like a page, once per frame.
- ID card page: `imaging/IdShare.kt` lays the sides out (side by side, once or twice); `scanner/ui/IdCopiesDialog.kt` asks.
- Tool pages: `moreBelowFade` (`ToolPage.kt`) goes before every `verticalScroll` that ends above a button bar; `consumeWindowInsets`
  after every Scaffold padding, so bars are counted once. `ToolPagesLayoutSweepTest` and `ScreenFitSweepTest` check both.
- QR codes: `feature/qr/WhatsAppLink.kt` builds the wa.me link; `CurrentLocation.kt` asks for the location permission only when "Use my
  current location" is tapped, takes one fix from the phone's own providers and keeps nothing.
- Tools landing (F430, 2026-12-06): `ToolsTab` (PDF, Images; remembered in `ToolsMemory` with `advancedOpen`), `MOST_USED_TOOL_IDS`, `ADVANCED_TOOL_IDS`, `CHOOSER_TILES` + `TOOL_CHOOSERS` (a tile that opens `ToolChooser` between two existing tools). `TOOL_SECTIONS[].tools` is still the whole catalogue (search, pins, recents); `tiles` is what a group shows. `IMAGE_TOOLS_TILE` and `ImageToolsChooser` are gone.
- Tools: `ToolSection.tiles` vs `tools`; `SEARCH_ONLY_TOOL_IDS`, `IMAGE_TOOLS_TILE` + `ImageToolsChooser`; `PdfToolCard.beta`. PDF to PowerPoint (`PdfToPptEngine`, `PptxExporter`) deleted.
- Sheets: `core/designsystem/Components.kt` `SheetHeader` (F398): the shared title / optional line / Close header of core-journey sheets (Share PDF, Export); dialogs keep Material's dismiss-left, confirm-right order.
- Motion: `core/designsystem/Motion.kt` (F397): `MotionTokens` (150/250/350 ms, emphasised easing) used by `navigation/ScanProNavHost.kt`; a `SharedTransitionLayout` around the NavHost with `LocalSharedTransitionScope` / `LocalNavAnimatedScope` lets `Modifier.sharedDocumentTitle(id)` carry a document's title from its card to the document screen (no-op with Remove animations).
- Feedback: `feature/feedback/` (rating sheet: five stars, then the thanks with Google Play for every rating, and for 1–3 the issue form as an extra (F392, no review gating; F223 before); issue/feature form, whose state lives in `FeedbackFormHost` so the Settings sheet and the rating sheet share it), `data/FeedbackSchedule.kt` (`FeedbackPrompts`, SharedPreferences; from the 2nd saved scan or finished tool (owner, 2026-12-22; before: 3rd scan, day after install), then 30 days, never on the visit that asked "How did your scan turn out?" (`feature/feedback/ScanQuestionCard.kt`, once, after the first saved scan; a low answer opens the issue form, and every answer leaves Google Play's card alone); since F391 the automatic ask is Google Play's in-app review, `feature/feedback/PlayReview.kt` with `play-review-ktx`, and the star sheet is only opened from Settings; `ui/ScanProApp.kt` allows one non-essential ask per session); delivery through `core/ui/Support.kt` `contactSupport` with `SupportMessage` (email → share → clipboard), no network.
- Edit PDF text (F194): `imaging/PdfTextEditor` (pure PDFBox: a `PDFTextStripper` subclass that also records which page-level show-text instruction and glyph each letter came from; `apply` rewrites those instructions without the edited letters and appends the new words in a chosen font), `imaging/PdfTextEditTool` (Android session: private copy, PdfRenderer pages, one-page previews; final save), `feature/tools/edit/EditPdfTextEditor` (full-screen dialog). F205: the editor keeps its changes as one immutable list with undo and redo stacks of earlier lists; the page zooms with a `graphicsLayer` inside a `detectTransformGestures` box (taps stay on the page canvas, so they map to page points at any zoom); Find and replace runs `PdfTextEditSession.find` over every page and turns the matches into ordinary edits; `Edit.dx/dy` move a line in display points. F206: an edit's text is first laid out (`plan`: rows with their place, list markers, indents, spacing) and then drawn (`drawBlock`), so the room it takes is known before anything is cut; lines below that must move are lowered with a text-rise instruction around their own letters (font untouched). `apply` returns `placed` (the box of each edit's words) and `moved`; `PdfTextEditSession.render` passes them on as `PagePreview`. Joined scripts go through `PdfTextEditor.Shaper` (`PhoneTextShaper`: `Paint.getTextPath` outlines, filled as paths). The editor is `EditPdfTextEditor` (state: edits, selection, undo stacks, open sheet) over a stateless `EditPdfWorkspace(EditorState, EditorCalls)`; the panel and sheets are in `EditPdfPanels.kt`, and sheets are drawn inside the editor's own layout (not as dialogs) so they can be captured in tests. F207: carried fonts. `res/font` holds Roboto (googlefonts/roboto-2, Apache 2.0), Inter 4.1 (rsms/inter, OFL 1.1), Montserrat (JulietaUla/Montserrat, OFL 1.1) and Gelasio (SorkinType/Gelasio, OFL 1.1; stands in for Georgia, which cannot be shipped), each regular, bold, italic and bold italic, subset to Latin with fontTools; none has a Reserved Font Name. The engine asks a `FontSource` for them (`CarriedFonts` loads the resource with `PDType0Font.load(doc, stream, true)`, so PDFBox embeds a subset); Compose shows samples from the same resources. To add a font: four files in `res/font`, a `Family` value, a branch in `CarriedFonts.resourceOf` and in `familyName`/`fontOf`, its licence in `assets/licences` and a credit on the About page.
- Files on this phone (F191): above the list, `StorageOverview` (counts, Downloads, Processed files from `ToolResultsStore`, cloud drives through `ActivityResultContracts.OpenDocument`); `PhoneFilesState.folderPath` drives the Folders view from `PhoneFiles.subfolders`/`filesIn`; `grid` switches the `LazyVerticalGrid` between one column and thumbnails.
- Files on this phone: `feature/phonepdfs/` (`PhonePdfSource` MediaStore query and change observer, `PhoneFiles` filters/sort, `PhoneThumbnails`, screen and view model), `data/FilesAccessPrompts.kt`; permissions `MANAGE_EXTERNAL_STORAGE` (opt-in) and `READ_EXTERNAL_STORAGE` maxSdk 29. Read only.
- Introductions: `core/designsystem/IntroArt.kt` (Canvas art: phone scan, receipts, private tools, sample document, ID card front/back, open book, `renderSampleScanBitmap`), `scanner/BookSplitOverlay.kt`, `BookSpread.leftFirst/swapped` (layout 1 = A|B, 2 = B|A).
- F165 (camera): `scanner/GuidanceHold.kt` steadies the live hint; `CameraScannerScreen` waits `CAMERA_BIND_DELAY_MS` before its first bind and fades the preview in on `PreviewView.StreamState.STREAMING`; `MainActivity` starts `ProcessCameraProvider` at launch; the nav host sets `predictivePop*Transition` equal to the pop transitions.
- F165 (tools progress): `PdfToolsViewModel.toolRunning` (start/stop only) feeds the screen; `ToolProgressHost` in `ProcessingOverlay.kt` collects the progress ticks; `report` is throttled to one update per 66 ms (the last always passes). F219: when a run ends in a result, `launchTool` keeps the card for `ToolFinish.holdMillis` (2 s in all, at least 0.7 s; none with animations off) by setting `ToolProgress.finishMillis`, and only then publishes the result; `ProcessingOverlay` plays the finish in that time and picks its arrangement with `progressCardLayout(width, height)`.
- F166 (background work): `core/concurrent/BackgroundWork` has three small low-priority pools. `thumbnails` (2 threads) serves every thumbnail, preview and viewer page render; `tools` (cores-1, 2 to 4) serves the PDF and image engines and `PdfToolsViewModel.launchTool`. `previews` (1 thread, added in F318) serves live edit previews (Adjustments sliders, the page sheet's filter strip), so a slow slider drag queues its renders instead of running several at once. Use these instead of `Dispatchers.IO` for heavy, non-urgent work; `Dispatchers.IO` stays for short file and provider calls. `PdfPreviewSession` keeps thumbnails (16 MB) and large pages (14 MB) in separate caches.
- F166 (background work): `core/concurrent/BackgroundWork` has two small low-priority pools (nice 9 since F308, see section 14). `thumbnails` (2 threads) serves every thumbnail, preview and viewer page render; `tools` (cores-1, 2 to 4) serves the PDF and image engines and `PdfToolsViewModel.launchTool`. Use these instead of `Dispatchers.IO` for heavy, non-urgent work; `Dispatchers.IO` stays for short file and provider calls. `PdfPreviewSession` keeps thumbnails (16 MB) and large pages (14 MB) in separate caches.
- F1040 (two pages of a scan at once): `DocumentImporter.createDocument` draws up to two pages side by side when `DeviceMemory.roomForTwoPages` says the memory is free now (asked again before each page; more with an HD photo), never when the text is read with the page or outlines are still to be found. Order, skipped photos and failures are settled page by page in the order of the photos. `ImageProcessor.withRoom` draws a page that ran out of memory beside another again alone at full size before halving it.
- F532 (low-memory phones): `core/util/DeviceMemory` is classified once in `ScanProApplication.onCreate` (low-RAM flag, total RAM 3.3 GB or less, or Android 7 with a heap class of 192 MB or less). When low, `ImageProcessor.renderLimit` gives HD photos the standard page size and `BackgroundWork.toolThreads` is 2.

## Writes and cancellation (R138 audit, 2026-12-04)

Which writers are atomic and which long jobs can be cancelled. "Atomic" means a reader never sees a half-written file:
the data goes to a temporary name in the same folder and is renamed over the target. Read from the code; not tried on a
phone.

| Writer | Atomic? | Cancel / kill behaviour |
|---|---|---|
| `DocumentStore` (saving or shrinking a document's PDF) | Yes: `partial` file renamed over the PDF | A kill leaves the old PDF; the `partial` is removed by the cache sweep |
| `PdfExporter` (export PDF) | Yes for the library copy (`staged` renamed); a share copy is written straight with `deleteIfFails` | Cancel or failure removes the half file |
| `EncryptedDocumentPackage` (backup file, v1 single stream and v2 chunked) | Yes: `<name>.tmp_<uuid>` renamed over the destination | A kill leaves a `.tmp_` file next to the backup; nothing reads it |
| `ScanHistoryStore`, `RecentPdfStore`, `ThumbnailStore` | Yes: `.tmp` renamed | A kill leaves a `.tmp` that the next write replaces |
| `EditJournal` (queued document edits, `DocumentEditor`) | Yes: `<n>.tmp` renamed to `<n>.queued`, then `.started` | A kill leaves a `.started` entry that `EditJournal.recover()` reports at the next start |
| PDF tools (`PdfToolsEngine`, `BatchTools`, most engines) | No: written in place under `deleteIfFails` | Failure or cancel deletes the unfinished result; a kill can leave a truncated file in the exports folder (the sources are never touched) |
| Room database (`DocumentDatabase`) | Yes: SQLite transactions, WAL | A kill rolls back the open transaction |
| Scan import (`ImportMarker` in `LibraryRecovery.kt`, run by `ImportScanWorker`) | Journaled: an `.importing` marker stays until the document is saved | A kill leaves the marker; library recovery brings the document back with "incomplete" in its title and keeps its pictures |
| Images to PDF order screen (`img2pdf_order_<uuid>` in the cache) | n/a (staging) | Deleted on finish or cancel; a kill leaves it, and `CacheCleaner` (start-up thread, prefix `img2pdf_`) removes it after an hour (`CacheCleanerEditorCopiesTest`) |

Cancellable jobs: every tool run through `PdfToolsViewModel.launchTool` (the Cancel button cancels the coroutine; the
engines check `isActive` between pages or files), the library import and recovery workers, and backup export and
restore. Not cancellable once started: a single PDFBox `save` of one document, an OCR call on one page, and the Room
write that replaces a document. Resumable after a kill: the scan import (marker) and the edit journal; tool runs are not
resumed, the user starts them again.

**Package direction (T117, `docs/CODE_STRUCTURE_AUDIT_2026-12-05.md`).** The plain data classes (`ScanDocument`, `ScanPage`, `CropQuad`, `PageFilter`, `PdfQuality`, `OcrWord`, `MAX_PAGES` and the other settings enums) live in `model/`, not `data/`, so `imaging` no longer imports `data` and the old data/imaging cycle is gone; `StorageSpace` is in `core/util`. `ArchitectureRulesTest` (baseline `app/src/test/resources/architecture/baseline.txt`) fails on any new upward import. The scan-bench stub moved with it (`scripts/scan-bench/stubs/.../model/Models.kt`). Room (`data/DocumentDatabase.kt`, `ScanRoomDatabase`, schemas) did not move.

`feature/tools` is split by tool family (T117 step 7): `tools/image`, `tools/edit`, `tools/sign`, `tools/pages`, `tools/convert`, `tools/redact`; the landing page, catalogue, shared parts and `PdfToolsScreen`/`PdfToolsViewModel` stay in `feature.tools`. `scanner/ui` holds the scanner's Compose screens (step 6).

- `data/LibraryGuard.kt` (F592, R289): runs before Room opens the library database. Daily copy (3 kept) in `databases/<name>-copies`; a database failing `quick_check` is moved aside as `<name>.corrupt-<time>`, the newest healthy copy is restored, and a one-off notice is read by `AppViewModel` through `DocumentRepository.takeLibraryRecoveryMessageRes`.
- `data/SafeOpenHelperFactory.kt` (F611, R307): Room opens the library (and a moved-aside one) through this wrapper of the framework helper; it passes every callback through except `onCorruption`, which keeps the file (marker `<name>.corruption-seen`, connection closed) instead of deleting it; the next `LibraryGuard.prepare` then runs `integrity_check` and recovers. `fileSafeName` and `googlePlayServicesAvailable` live in `core/util` (`FileNames.kt`, `PlayServices.kt`) so `imaging` needs neither `data` nor `scanner`.
- `data/UndoStore.kt` (F594): saves `EditHistory` steps to `<document folder>/undo.json` (10 steps each way, about 3 MB; not for locked folders, the bin or documents with a redaction). `EditHistory.ensureLoaded` reads them once per document per process; `DocumentViewModel` triggers it on open through `DocumentRepository.restoreUndoHistory`.
