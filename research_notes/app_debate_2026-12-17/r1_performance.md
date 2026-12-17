# R1 Speed and performance review (read-only), 2026-12-17, commit befe8602

Scope: cold start, camera, capture to review to saved, review previews, Home/Files lists, tools on large PDFs, battery,
build settings. Read-only; no Gradle build of the app was run.

## What is measured and what is inferred

- **No device was available.** Everything about phone seconds, jank and battery below is *inferred from code*, unless marked "measured".
- **Measured on a phone, old build only** (`docs/PERFORMANCE_PLAN.md` line 20): build `eb12f1e0`, OnePlus CPH2569, Android 15: cold start 626 ms,
  idle memory 105.8 MB, Home slow frames 1.42 %. Nothing on the current build; macrobenchmark rows in `BUILD_AND_TEST.md` (line ~804) are all "not run" (R167).
- **Measured on desktop JVM (not a device claim):** `scan-bench timing` today (this machine was busy, so only compare numbers inside one run):
  - Frame analysis (`DocumentEdgeDetector.detect`, 1280x960, 12 scenes, n=360): p50 22.5 ms, p95 49.7 ms, max 137 ms. Worst scene `rotated_20deg` p50 46 ms, p95 99 ms; `busy_patterned_mat` p50 37 ms.
    A quiet run on 2026-12-16 (`scripts/scan-bench/results/t98-timing-after.txt`) gave p50 13.95 ms, p95 17.4 ms; so the same code spans 14 to 27 ms p50 depending on load.
  - MatFilters.look on a 12 MP page, Enhance on vs off, same run: Auto 370 vs 325 ms, Colour 362 vs 320, Grey 450 vs 341, Whiteboard 538 vs 416 (B&W 479 vs 444, noise). Enhance costs roughly +14 % to +30 %, i.e. 40 to 120 ms per 12 MP page on this machine.
  - `ExportTimingTest` (F403, AUDIT_FINDINGS line 364): 10-page Balanced export path p50 662 ms on JVM, Android `PdfDocument` layout not included.
- **Bench does not compile at HEAD** (finding X1 below): `cd scripts/scan-bench && gradle run` fails with `Unresolved reference 'scan_a11y_issue_glare'`. I ran it from a scratch copy in the scratchpad with six stub ids added to `stubs/com/example/scanpro/R.kt`; the repo was not touched.

## Already well handled (do not re-flag)

Looked at and found good: CameraX warm-up deferred to first idle (`MainActivity.kt:241-247`), OpenCV load off the main thread, PDFBox fonts loaded on an idle low-priority thread (`ScanProApplication.kt:55-63`), WorkManager on-demand init (manifest removes its initializer), SharedPreferences pre-opened off-thread, ML segmenter fully off (`DocumentMlRuntime.warmUp` returns at once), analysis stream bounded at 1280x960 with KEEP_ONLY_LATEST and reused buffers, `detection` state replaced only on meaningful change and overlay reads via lambdas, shutter ring read in draw only (`CameraScannerScreen.kt:2598`), preview renders on one low-priority thread with debounce and drop of stale requests (`ScanReviewScreen.kt:383-450`, `BackgroundWork.previews`), Files/Search are Paging with keys and content types, thumbnails on disk (`ThumbnailStore`, RGB_565), storage total only while Settings watches it, Home header art parks after a few scenes and runs the sky at ~30 fps (`HeaderScenes.kt:285-296`), PDF at High passes the stored JPEG through (`PdfExporter.kt:140-155`), PDFBox loads use temp files, viewer caps pixels, R8 + resource shrinking on, `proguard-android-optimize.txt`, deferred OCR after the PDF exists (`DocumentImporter.kt:462+`).

## Findings, ranked

Impact key: U = user-visible time, J = jank, B = battery. Effort S (hours) / M (a day or two) / L (a week). All "inferred" unless stated.

### 1. Launch animation: about 1.65 s of overlay on every launcher cold start (U) - owner decision
- `ui/LaunchIntro.kt:80-89` (START_AT 0.60, REVEAL_AT 1.72, END_AT 2.25, PLAYBACK_STRETCH 1.0) so the app is revealed 1.12 s after the animation starts and taps are swallowed until 1.65 s (`LaunchIntro.kt:189`, a tap skips to the zoom). Started from `MainActivity.kt:195` (fresh launcher launch, animations on) and drawn at `:331`.
- The 626 ms cold start on record predates or excludes this; time to first usable Home is cold start + about 1.1 to 1.65 s.
- Fix: keep the brand moment but (a) let touches through from REVEAL_AT, and/or (b) play it only on the first launch after install/update or when the process was dead for more than N hours, and (c) the whole Home composition happens under it (`launchSettled`), so first frames of Home compete with the animation: start Home composition after reveal or keep it light. S for (a)/(b). Risk: low technically, but it is a design choice the owner made.

### 2. LibraryGuard integrity check and daily database copy run before the first Home content (U, grows with library size)
- `data/DocumentDatabase.kt:487-489` (`room by lazy` calls `LibraryGuard.prepare`) -> `data/LibraryGuard.kt:31-62` (`PRAGMA quick_check(5)` over the whole file, `:96-100`) then `copyIfDue` (`:133-150`: WAL checkpoint plus a full file copy once a day). Home's first `refresh()` (`DocumentLibrary.kt:35-38`) cannot return before this finishes.
- Evidence: the code comment says the file checks cost "about 460 ms seen under StrictMode on a device" (`DocumentDatabase.kt:485`); `quick_check` is linear in file size, and OCR text and word-box JSON make the file large. Audit item P1 (`docs/APP_AUDIT_2026-12-11.md:83`) and the design note `docs/design/LIBRARY_CHECK_AFTER_FIRST_FRAME.md` already recommend moving it; not done.
- Fix: open Room first, show Home, then run the check and the copy on an idle low-priority thread (or WorkManager, charging and idle for the copy); on a failed check close and recover as today. M. Risk: medium (data-safety code, needs the existing LibraryGuard tests plus a new ordering test). Rank high because it is on every cold start.

### 3. Save is strictly sequential, full-size per page (U after "Done")
- `data/DocumentImporter.kt:370-396` (`imageUris.mapIndexed`, one page at a time: copy the photo, `ImageProcessor.renderPage`, PDF afterwards); `imaging/ImageProcessor.kt:236-264` (decode page area up to 3400 px, 4600 px for HD photos, warp, `applyLook`, JPEG q96 `:111-121`).
- Measured on desktop: the look step alone is 325 to 540 ms for a 12 MP page, with Enhance 40 to 120 ms more. Add decode, warp, a q96 JPEG of up to 11.5 MP (HD: 21 MP) and file copy: my inference is roughly 1 to 2 s per page on a mid-range phone, so 10 pages are 10 to 20 s of progress dialog. Not measured on a device.
- Fix options, cheapest first: (a) move the camera session photo into place with `renameTo` instead of copying it (`DocumentStore.kt:462-480`), S; (b) pre-render each page in the background as soon as it is accepted in review with the settings then current, and reuse the file at save when the inputs (crop, filter, adjustments, rotation) are unchanged, M-L; (c) two pages at once on phones that are not `DeviceMemory.isLow`, L (memory risk: each page is 3 working copies of 35 to 138 MB).
- Risk: (b) and (c) medium (memory, invalidation bugs); needs a device number first (R167).

### 4. Baseline profile is hand-written wildcards; no measured or startup profile (U on every cold start and first use of each screen)
- `app/src/main/baseline-prof.txt:11-66` marks whole packages `HSPL` (hot, startup, post-startup): `core/**`, `ui/**`, `scanner/**`, `feature/tools/**`, `feature/document/**`, `data/**`, `work/**`, `intelligence/**`. No `app/src/*/generated` folder exists, so nothing measured is merged. The generator (`baselineprofile/.../BaselineProfileGenerator.kt:20-39`) covers launch, Home, camera open, Tools, Files scroll, Settings only; it never captures a page, reviews, saves, opens a document or the viewer, or runs a tool.
- Why it matters (inferred, no device): marking whole packages as startup defeats R8's startup dex layout (everything is "startup"), and AOT-compiles code that never runs, inflating install-time dexopt and odex size; the real hot paths (shutter, review, save, viewer) are not profiled by measurement.
- Fix: run `./gradlew :app:generateReleaseBaselineProfile` on the phone with added journeys (capture, review with a filter change, Done, open document, scroll viewer, open two tools); keep only a small hand-written delta for the rest. Compare with the macrobenchmark `coldStart` and `shutterToReview` (`macrobenchmark/`), which have never run. S-M. Risk: low. Needs the phone.

### 5. The photo sharpness check holds the next shot (U per page)
- `scanner/ui/CameraScannerScreen.kt:1347-1354`: after every shot, `photoSharpness(raw, quad)` decodes the JPEG at 1800 px, converts RGBA to grey and measures it (`scanner/CaptureAssist.kt:248-263`) before `onPhotoSaved()` runs; `scanState.capturing` is only cleared in `onPhotoSaved` (`:1190-1196`), so the shutter stays disabled and the page counter does not move until it finishes. If the photo reads as blurry, up to two extra photos within a 1.5 s budget follow (`CaptureAssist.kt:96-110`).
- Inferred: 60 to 150 ms of decode and filtering per page on a phone, every page, even when the live preview already judged the frame sharp.
- Fix: skip the check when the live frame's blur score at the shutter was clearly sharp (`shutterWait.record(...)` already has it, `:832`); otherwise run it beside `onPhotoSaved` and only let it start a burst; decode straight to grey (`inPreferredConfig` is ARGB today). S-M. Risk: low to medium (burst behaviour, R177 "unreadable is not sharp").

### 6. Post-shot inspection competes with the live analyser and decodes the same photo four times (J during batch scanning)
- `CameraScannerScreen.kt:395-401` and `:1225-1230` start `PageInspector` jobs on `Dispatchers.Default` (`scanner/PageInspector.kt:21`), one per page, unbounded by page count. Each job: decode at 1600 px (and again at 1000 px when confidence is low, `scanner/OpenCvScanProcessor.kt:21-45`), full detection, blank check, then `proposedCurve` (1600 px) and, in Book mode, the gutter split. Plus `photoSharpness` (1800 px) and `flyIntoCounter` (480 px, `:1134-1136`) and then the review's own 1800 px decode. At least four decodes of one JPEG per page.
- Inferred: with auto-capture or fast manual shots, several inspections run next to the camera analyser (its single thread has default priority, `:404`, `:1518-1523`) and the UI thread, so the live outline and the preview can stutter right after each shot.
- Fix: one single-thread, below-normal-priority dispatcher for inspection (reuse `BackgroundWork.previews` or add one), and share one decoded 1600 px bitmap between sharpness, inspect and curve; set the analysis executor thread priority to a notch below display. S-M. Risk: low (ID-card flow joins the jobs, `finishScan`).

### 7. Whole app pinned to the highest refresh rate (B, and heat in long scans)
- `core/util/DisplayModes.kt:26-40`, called once at `MainActivity.kt:223`: `preferredDisplayModeId` = the highest-refresh mode for the whole window, for the entire life of the activity, including the camera (preview is 30 fps), the PDF viewer, and long tool progress screens.
- Inferred: on phones without fine-grained variable refresh the panel stays at 120 Hz while nothing moves; costs battery during a 50-page scan session. Not measured.
- Fix: request the high mode only on Home, Files, Tools and the document grid; drop to the default on the camera, viewer and progress dialogs; on Android 15+ prefer the per-view requested frame rate (`View.setRequestedFrameRate`) so idle content lets the panel drop. S. Risk: low; owner liked smoothness (PLAN-perf-4), so check scroll feel on the device.

### 8. Live detector has no frame-rate cap or idle back-off (B, J)
- `scanner/OpenCvDocumentAnalyzer.kt:106-216`: every delivered frame is converted (luma copy, rotate, crop, two chroma maps) and detected; KEEP_ONLY_LATEST only drops frames when the analyser is slower than the camera.
- Measured on desktop: 14 to 27 ms p50 per frame depending on load, 46 ms p50 and 99 ms p95 for a rotated page (the F549 fallback searches, R268 notes "speed on a phone not measured"). A phone is likely 2 to 3 times slower, so on a tilted page the analyser is saturated at about 10 to 20 fps, and elsewhere it runs at the camera's full rate for as long as the camera screen is open.
- Fix: adaptive cap (about 12 to 15 fps while no page is found, the page is steady and locked, or auto-capture is off and the outline has not moved), full rate only while the outline is changing. Steadiness is timed in milliseconds (`Steadiness.HOLD_MS`), so it does not depend on frame count. S. Risk: low to medium (auto-capture feel); check with `AutoCaptureGate` tests.

### 9. Review: no prefetch when paging between pages (U, J)
- `scanner/ui/ScanReviewScreen.kt:337-340` decodes the photo at 1800 px each time `key` changes, then `prepareWarpedPreviewBase` (`:420-430`) and the result render (`:434-449`). `FilterPreviewMemory` only caches the filter strip (`:380-396`); the decoded bitmap, the warped base and the result are rebuilt on every page turn.
- Inferred: 200 to 500 ms of old/blank page per flip on a phone, worse in a 30-page review.
- Fix: after the current page settles, prefetch the neighbours (decode plus warped base) on `BackgroundWork.previews` into a 3-entry LRU; trimmed by `MemoryTrim`. M. Risk: low to medium (memory, stale entries on rotation or crop change; key by file, quad, rotationTick).

### 10. `documents` table has no index; every refresh scans it several times (U only with big libraries)
- `data/DocumentDatabase.kt:47-66` (no `@Index` on `trashed_at`, `updated_at`, `folder_name`); `:134-210` and `:633-650` (`loadOverview` runs count, favourites, DISTINCT folders, DISTINCT tags, all facet rows with JSON decode of every document's tags, then the recent list with two correlated sub-selects, `:128-130`). `DocumentLibrary.refresh()` runs after every edit and twice at start (`DocumentLibrary.kt:35-45`, `:66-71`); `rename` also loads every header (`DocumentCatalog.kt:54`).
- Inferred: a few ms at 100 documents, tens of ms at 2,000 plus a Home recomposition each time; fine today for most owners, so lowest of the ten.
- Fix: index `(trashed_at, updated_at)`, one facets query reused for folders and tags, a name-clash query instead of `loadHeaders`. Needs a tested migration (hard limit: no DB change without one). M. Risk: medium.

## Smaller items (not ranked)

- X1. Desktop bench is broken at HEAD: `scripts/scan-bench/build/synced/PageQuality.kt:22-32` uses `R.string.scan_a11y_issue_*`; add those ids to `scripts/scan-bench/stubs/com/example/scanpro/R.kt` (one line). S, no risk; needed for every future number (floors check too).
- X2. Start-up refresh work: `DocumentLibrary.kt:35-45` does refresh, then rebuilds stale PDFs one by one, then refreshes again, all in one coroutine at process start (audit P4). Delay the PDF catch-up until after the first frame plus a few seconds. S.
- X3. `PreviewView` is `COMPATIBLE` (TextureView, one more GPU copy per frame) at `CameraScannerScreen.kt:408`, likely chosen for the fade-in alpha at `:419-425`; a SurfaceView ("PERFORMANCE") would save power and latency but loses the fade. Inferred; test on a device before deciding.
- X4. `AuroraBackground` (`core/designsystem/Brand.kt:375`) calls `rememberInfiniteTransition` even when `animated` is false, so frames are still scheduled behind the lock and welcome screens. Make the transition conditional. S.
- X5. `SplitCompat.install(this)` runs in every cold start (`ScanProApplication.kt:41`) though sideload builds have no dynamic module; guard with `!BuildConfig` sideload flag. S, tiny.
- X6. Viewer renders pages at 1.5 x screen width up to 2400 px, up to 6 MP (`feature/viewer/PdfViewerScreen.kt:1068`, `:1197`): 2.25 x the pixels of a 1.0 x render while scrolling, one page at a time under `renderLock`. Try 1.25 x while flinging and sharpen on settle. S, unmeasured.
- X7. 17 raw `Thread {}` starts for closes and deletes (audit P9) and `android:largeHeap="true"` (`AndroidManifest.xml:53`): a larger heap means longer GC pauses on big pages; keep only if low-memory kills were measured.
- X8. Gradle/R8: minify, shrink, optimise file, Compose stability file all fine; nothing to change without a device. APK/AAB size not re-measured here.

## What a device owner should measure first (so the next round has numbers)

1. `adb shell am start -W` cold start x5 on the release build, with and without the intro (finding 1), and with a 500-document library (finding 2).
2. `dumpsys gfxinfo ... framestats` during: Done on a 10-page scan, page flips in review, auto-capture of 5 pages (findings 3, 5, 6, 9).
3. Perfetto trace of one capture-to-saved run: expect decode and encode slices on `DefaultDispatcher` threads under the analyser.
4. Battery: 10 minutes on the camera with the screen on, at 60 Hz fixed and at 120 Hz (finding 7, 8).
5. Run `:macrobenchmark:connectedBenchmarkReleaseAndroidTest` once; fill the three "not run" cells in `BUILD_AND_TEST.md`.
