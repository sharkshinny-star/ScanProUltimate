# Performance and size audit (read-only, 2026-12-22)

Everything here comes from reading the code in `/home/user/ScanProUltimate` (main checkout). Nothing was built,
run or timed: there is no phone here. Every change below "should help, not measured". Record each as a
device-check item, as `AGENTS.md` asks.

Paths are under `app/src/main/java/com/example/scanpro/` unless they start with `app/` or another module.

Already done and not repeated here: F480 (read in place, no copy), F481 (viewer-only start, Home and NavHost never
built), F764 (PDF dispatched before the first frame when the intent names the type), F603 (CameraX warm-up after the
first frame, settings files pre-opened, storage total on demand), F382 (profile rules, no unbounded pools),
lazy Room open (`data/DocumentDatabase.kt:491`). Open device checks that cover the same ground: R232, R303, R167, R55.

## "Open with" a PDF: what happens before page 1 is on screen

1. `ScanProApplication.attachBaseContext` (`ScanProApplication.kt:42-48`): `SplitCompat.install` on Play installs.
2. `ScanProApplication.onCreate` (`:59-103`), main thread: Hilt graph + three injected fields, `AppLocale.warmUp`,
   `AppStrings.init`, `DeviceMemory.init`, `PDFBoxResourceLoader.init`, `CrashReporter.install`. Cheap.
   Started at once on other threads: `opencv-init` (normal priority, loads the 7.8 MB + 1.3 MB libraries, `imaging/OpenCvRuntime.kt:17`)
   and the maintenance thread (`:84-101`: WorkManager first use, `CacheCleaner.purge` walking every document folder,
   `ScanTextWorker.resumePending` listing every document folder, notification channels, hydration sync).
   `DocumentMlRuntime.warmUp` returns at once (`IS_TRAINED = false`). ML Kit is not touched.
3. `MainActivity.onCreate` (`MainActivity.kt:180-260`): `handleIntent` creates `AppViewModel` and sets `standalonePdf`
   before the first frame (good). `AppViewModel` injection builds `DocumentRepository`, `DocumentLibrary`,
   `OperationRunner`, `FolderLock`; `DocumentLibrary.init` (`data/DocumentLibrary.kt:43`) starts `refresh()` at once,
   which opens the database off the main thread: `LibraryGuard.prepare` (`PRAGMA quick_check`, "about 460 ms seen under
   StrictMode on a device" per the comment at `DocumentDatabase.kt:490`, plus a daily WAL checkpoint and file copy,
   `LibraryGuard.kt:146`), then Room, then the overview queries. Also `documentEditor.resumeInterrupted()` (journal
   read), `publishShortcuts()` on IO, and from the idle handler CameraX start-up (`:254-258`) and the PDFBox fonts thread.
   None of this blocks the main thread, but all of it runs in the same first second as the viewer's file open and page render.
4. Launch hold (`:394-430`, `LAUNCH_SCREEN_MAX_HOLD_MS = 600`): nothing is drawn until theme, colour theme and app-lock
   have come from DataStore (`AppViewModel.launchStateReady`, `AppViewModel.kt:131`). It does not wait for the library.
   Then the launch screen fades for 220 ms over the app (`:426`) even when a PDF is being opened.
5. `ui/ScanProApp.kt:207-217`: `ExternalPdfOnly` is returned before Home, tabs and the NavHost. Correct. But the
   function has already collected 17 view-model flows above it (`:113-129`) and built `rememberNavController()` (`:131`).
6. `feature/viewer/PdfViewerScreen.kt`: file opened in place on IO (`:447`, good; PDFBox is used only on failure,
   `:494`, and for search, `:583`). Then, as soon as the renderer exists, three things queue on the one `renderLock`:
   the all-pages aspect loop (`:360-388`), up to about eight strip thumbnails at once on `Dispatchers.IO`
   (`core/ui/PageThumbStrip.kt:108-113`, called from `PdfViewerScreen.kt:1198-1204`), and page 1 itself, which can only
   ask after its first layout (`:1406-1407`, `widthPx == 0` returns). The mutex is first-come, so page 1 is drawn
   after those thumbnails. Page 1 is drawn at 1.5 x screen width (`:1408`; 1620 x 2290 px on a 1080 px phone,
   3.7 MP, capped at 6 MP by `PAGE_PIXEL_BUDGET`, `:1538`). For a PDF with a remembered page, page 1 is drawn first
   and then thrown away (`:665-670`).

## Findings, most useful first

### Do first

**1. Page 1 waits behind the thumbnail strip and the aspect loop** (Open with)
- Where: `feature/viewer/PdfViewerScreen.kt:360-388`, `:1198-1204`, `:1406-1423`; `core/ui/PageThumbStrip.kt:106-113`.
- Cost: `PdfRenderer` rasterises the whole page whatever the output size, so a 96 px thumbnail of a scanned page costs
  nearly as much as decoding the full scan. Up to eight of them (plus aspect reads) hold the lock before page 1 starts.
  On a scanned PDF this could be several hundred milliseconds; on a text PDF much less.
- Change: one `firstPageShown` state in the viewer, set when the first visible page's bitmap is set (or after 1.5 s).
  Start the aspect loop and pass a real `thumbnail` lambda to `PageThumbStrip` only after it. Move the strip's loads
  from `Dispatchers.IO` to `BackgroundWork.thumbnails` so at most two wait at a time.
- Effort S. Risk low (strip shows placeholders a moment longer; "go to page" heights arrive slightly later).
- Measure: add `reportFullyDrawn()` when page 1's bitmap is set, then `adb logcat -s ActivityTaskManager | grep -E "Displayed|Fully drawn"`
  after tapping a PDF in the file manager, release build, five cold starts before and after. Perfetto: time from
  `activityStart` to the first `PdfRenderer` render slice on `scanpro-thumbs`.

**2. Page 1 is drawn once, at full sharpness** (Open with)
- Where: `feature/viewer/PdfViewerScreen.kt:1406-1423`, `:1547-1560`.
- Cost: first picture is 3.7 MP (up to 6 MP); the person sees a spinner until it is finished.
- Change: for a page with no bitmap yet, draw a quick pass at about half the screen width (a ninth of the pixels),
  show it, then draw the sharp one and swap. Only when nothing is cached; scrolling keeps the single pass.
- Effort S-M. Risk low-medium: twice the lock time for that page, a visible soft-to-sharp step. Helps most on
  vector and text PDFs; little on scanned ones, where decoding the image dominates.
- Measure: as finding 1 (time to "Fully drawn" set at the first, soft bitmap).

**3. Start-up background work runs during the first page render** (Open with and every cold start)
- Where: `ScanProApplication.kt:82` (`OpenCvRuntime.preloadInBackground`), `:84-101` (maintenance thread),
  `data/DocumentLibrary.kt:43-53` (library refresh, database check and open), `MainActivity.kt:243` (shortcuts),
  `:254-258` (CameraX), `feature/document/DocumentEditor.kt:52`.
- Cost: none on the main thread, but disk and CPU contention in the first second: native library load, WorkManager's
  database, a walk of every document folder twice, `quick_check` over the library file, Room open, CameraX start-up.
  A viewer-only start needs none of them. Worst on phones with few cores or slow storage, and with a large library.
- Change: a small `StartupGate` (a `CompletableDeferred` completed by the first Home frame, by the viewer's first page,
  or after 3 s). The maintenance thread, OpenCV preload, the CameraX idle handler and `DocumentLibrary.init`'s first
  `refresh()` wait on it. OpenCV and CameraX stay ungated when the start is a scan shortcut or the camera-first first run.
  The library health check still runs before any library read: it is inside the lazy `room`, so its order is unchanged.
- Effort M. Risk medium: anything that reads `library.overview` early sees the empty value a little longer on a
  normal start, so gate on the first frame there, not on a timer; the scan shortcut must not wait for OpenCV.
- Measure: Perfetto trace of an "Open with" cold start: CPU and I/O on threads `opencv-init`, WorkManager, Room and
  `DefaultDispatcher` between process start and the first page render; "Fully drawn" before and after.

**4. Remembered page: page 1 is rendered, then discarded** (Open with a PDF opened before)
- Where: `feature/viewer/PdfViewerScreen.kt:665-670`, `feature/viewer/ViewerMarkup.kt:207-212`.
- Cost: one wasted full render under the lock, then the saved page; plus a `viewer_prefs` SharedPreferences read on
  the main thread (that file is not in the pre-opened list at `ScanProApplication.kt:87`).
- Change: read `ViewerPrefs.lastPage` on IO in the load job, before `pdfRenderer` is published, and create the list
  state with that first index. Add `viewer_prefs` and the `FilesAccessPrompts` file to the pre-opened list.
- Effort S. Risk low (keep the "only when still at the top" rule).
- Measure: open the same long PDF twice; second-open "Fully drawn"; StrictMode log in a debug build for the disk read.

**5. The launch screen fades for 220 ms over a PDF that is ready** (Open with)
- Where: `MainActivity.kt:420-432`.
- Cost: the viewer is drawn under a fading launch picture for 220 ms; with the hold (up to 600 ms, then up to
  `LAUNCH_HANDOFF_MAX_WAIT_MS`) this is the visible floor of every start.
- Change: when `viewModel.standalonePdf.value != null` (and for shortcuts and shares), call `provider.remove()`
  at once, as the launch-animation branch already does.
- Effort S. Risk low (a cut instead of a fade; check the dark/light flash case R24 on a phone).
- Measure: screen recording at 60 fps, frames from tap to first viewer frame; `am start -W` `TotalTime` is not
  affected, so use the recording.

**6. The baseline profile has never been generated on a device** (every cold start, and the viewer's first composition)
- Where: `app/src/main/baseline-prof.txt` (66 hand-written wildcard lines, last changed `bb5ae574`, 2026-12-05;
  one viewer rule at `:50`); `baselineprofile/`; open item R167.
- Cost: the 1,686-line `PdfViewerScreen` and the start-up path are compiled ahead of time only as far as wildcards
  reach; there is no start-up profile for dex layout. Typically the largest single cold-start gain for a Compose app.
- Change: run the `:baselineprofile` generator on the phone, add an "Open with a PDF" journey to it, commit the
  generated profile and start-up profile.
- Effort M (needs the phone or an emulator with a device agent). Risk low.
- Measure: macrobenchmark `StartupTimingMetric` with `CompilationMode.None` vs `Partial(BaselineProfileMode.Require)`;
  or `adb shell am start -W` median of ten after `adb shell cmd package compile -f -m speed-profile com.scanpro.android`.

**7. `AppViewModel` collects everything eagerly, also for a viewer-only start**
- Where: `AppViewModel.kt:86-125`, `:152-180` (fourteen `SharingStarted.Eagerly` flows, among them `saveFolders` and
  `libraryRevision`, which subscribe to `library.overview`); `ui/ScanProApp.kt:113-131` (17 collectors and
  `rememberNavController()` above the `standalonePdf` return at `:207`).
- Cost: extra DataStore mapping and main-thread dispatches around the first frame, and it is what forces the library
  (finding 3) to be built for a start that never shows it.
- Change: keep `Eagerly` only for the three launch flows (`themeMode`, `accentPalette`, `appLockEnabled`) and
  `welcomeSeen`; make the rest `WhileSubscribed(5_000)`. In `ScanProApp`, move the lock gate and the `standalonePdf`
  return above the collectors that only the full app needs (split the rest into an inner composable).
- Effort M. Risk medium: callers that read `.value` without collecting (for example `defaultScanMode.value`) would
  see the placeholder; each must be checked (`currentScannerEngine()` already shows the safe pattern).
- Measure: Perfetto main-thread slices between `setContent` and the first frame; `am start -W`.

**8. Time to first page is not logged anywhere**
- Where: no `reportFullyDrawn()` or trace section in the app (`grep` finds none); `MainActivity.kt:399` logs only the hold.
- Cost: none at run time; without it findings 1 to 7 cannot be confirmed and R232 (a) stays a judgement by eye.
- Change: `reportFullyDrawn()` on the first page bitmap in the viewer and on Home's first list frame; a
  `Trace.beginSection("viewer.firstPage")` pair around open and first render.
- Effort S. Risk none.
- Measure: `adb logcat -s ActivityTaskManager` shows "Fully drawn ... +NNNms"; macrobenchmark reads the same value.

### After those

**9. Strip thumbnails in the viewer are re-rendered from the PDF each time they scroll back** — `core/ui/PageThumbStrip.kt:83-86`
(6 MB cache, fine) but every miss is a full page rasterise under the page lock (`PdfViewerScreen.kt:1204`), so flinging the
strip delays the page on screen. Change: `BackgroundWork.thumbnails`, and skip strip renders while the main list is
scrolling. S, low risk. Measure: `adb shell dumpsys gfxinfo com.scanpro.android framestats` while flinging the strip.

**10. Aspect loop on very long PDFs** — `PdfViewerScreen.kt:365-386`: one `openPage` per page for the whole file, each
taking the lock, and each batch of 25 recomposes the pages on screen. A 1,000-page file keeps the lock busy for
seconds. Change: read the visible window plus about 50 pages first, the rest at a low rate after `firstPageShown`;
`pageAspects` batches are fine. S, low risk. Measure: open a 500+ page PDF, Perfetto lock-wait on `scanpro-thumbs`.

**11. Files › On this phone: PDF thumbnails are kept only in an 8 MB memory cache** — `feature/phonepdfs/PhoneThumbnails.kt:37`,
`:113-119`: each PDF opens a `PdfRenderer` and draws page 1 again after every process start or trim. Change: small disk
cache keyed by uri + size + modified time (the library already has `ThumbnailStore`). M, low risk (cache must be cleared
by `CacheCleaner`). Measure: `gfxinfo framestats` on the first scroll of the Phone tab after a cold start.

**12. Viewer page cache and thumbnail cache sizes with `largeHeap`** — `core/designsystem/Components.kt:97-98` (an eighth
of max memory), `PdfViewerScreen.kt:336-339` (a sixth, up to 96 MB), manifest `largeHeap="true"` (`AndroidManifest.xml:61`).
On a 512 MB large heap that is about 64 MB + 96 MB of bitmaps, which makes the app an early target for makers' task
killers (F308's concern). Change: cap the thumbnail cache at about 32 MB; use `RGB_565` for viewer pages only if
quality allows (probably not). S, low risk. Measure: `adb shell dumpsys meminfo com.scanpro.android` (Graphics, Native Heap) after scrolling Files and a 50-page PDF.

**13. SharedPreferences reads in composition on every route change** — `ui/ScanProApp.kt:576`, `:578`
(`FeedbackPrompts.load`, `FilesAccessPrompts.pdfOpened` inside `remember(currentRoute)`), `ui/ExternalPdfOnly.kt:30`
(`markPdfOpened` on the main thread at viewer start). In-memory after the first load, so the cost is the first read.
Change: add both files to the pre-opened list (`ScanProApplication.kt:87`) or read in a `LaunchedEffect` on IO. S, none.
Measure: StrictMode disk-read log in the debug build.

**14. `opencv-init` runs at normal priority from the first line of start-up** — `imaging/OpenCvRuntime.kt:18`. Even
without finding 3, set `Thread.MIN_PRIORITY` or start it from the idle handler like the fonts thread. S, low risk
(`ensureLoaded` already blocks a caller that arrives early). Measure: Perfetto, `opencv-init` slice against `Choreographer#doFrame` 1.

**15. LiteRT and the segmentation model ship while the learned finder is off** — `scanner/DocumentMlScorer.kt:410`
(`IS_TRAINED = false`, R106), `app/build.gradle.kts:228` (`libs.litert`), `app/src/main/assets/scanpro_doc_seg_v1.tflite`.
The runtime's native library is in every download and never loaded. Owner decision (R106 keeps the weights on purpose):
leave it out of 1.0 builds behind a Gradle switch, or move it to an on-demand module with `:translate`. M, medium risk
(R8 rules, `MlScannerModelTest`). Measure: `bundletool get-size total --dimensions=ABI` before and after.

**16. Size numbers: what the person downloads is about 16 MB, not 48 MB** — `BUILD_AND_TEST.md:661`: Play download
arm64-v8a 15.7 MB (base); the 44 to 48 MB arm64 APK is the sideload build (`:660`), which has translation and language
identification compiled in. The 46 to 66 MB bundle holds three ABIs and is never downloaded whole. So the size work
with a real effect is: finding 15; `x86_64` out of the sideload universal APK (`app/build.gradle.kts:92-99`, 12.5 MB
of OpenCV alone, `opencv/src/main/jniLibs/x86_64`); and a non-translate sideload flavour. R8 and resource shrinking
are on (`:77-78`), BouncyCastle tables are excluded (`:152-153`), OCR and barcode models come from Play services
(`:232-250`). Not re-measured here. S each. Measure: `scripts/size-report.sh`, `bundletool get-size`.

**17. Fonts: 1.4 MB, twenty TTF files** — `app/src/main/res/font/` (Inter, Roboto, Montserrat, Gelasio in four styles,
three signature fonts, Manrope). Roboto is on every phone as the system font; the four Roboto files could come from
`Typeface.create` on screen while PDFBox still needs a file to embed, so check `feature/tools/edit/doc/DocScreenFonts.kt`
before removing. S-M, low gain (under 0.5 MB). Measure: `bundletool get-size`.

**18. Language split is off, so all six languages' strings ship to everyone** — `app/build.gradle.kts:23-25`
(deliberate: the app switches language itself). About 0.9 to 1.0 MB of XML per Indic language in source
(`res/values-ta` etc.), less once compiled and compressed. No change proposed unless the owner accepts Play's
on-demand language install (needs a download, which conflicts with offline-first). Recorded for completeness.

**19. Daily library copy can land in an "Open with" start** — `data/LibraryGuard.kt:146-153` (WAL checkpoint + whole
database copy when the last copy is over the interval), run inside the first database open. With finding 3 it moves
out of the first second; without it, consider doing only the health check at open and the copy from `CleanupWorker`.
M, medium risk (R289, R307 data-safety behaviour: document before changing). Measure: Perfetto I/O on the first DB thread.

**20. One-off unscoped coroutine scopes** — `feature/tools/PdfToolsViewModel.kt:1018` (`CoroutineScope(Dispatchers.Default).launch`),
`imaging/OriginalPdfReplace.kt:158`, `feature/viewer/PdfViewerScreen.kt:329` (`closeScope`, never cancelled, one per viewer).
Each is short-lived, so this is tidiness, not a leak that grows: use the injected `@ApplicationScope`. S, none.

## Checked and found in good order (no finding)

- No `runBlocking` on the main thread (the one at `ScanProApplication.kt:100` is on the maintenance thread).
- Lazy lists in Files, Home, trash, kept scans, Organise: keys present (only two small un-keyed lists,
  `LibraryScreen.kt:1087`, `PhonePdfsScreen.kt:558`, a filter-chip row).
- Library thumbnails: sampled decode, memory cache, two-thread pool (`core/designsystem/Components.kt:97-152`).
- Thread pools are bounded (`core/concurrent/BackgroundWork.kt`); one single-thread executor in `data/UndoStore.kt:154`.
- ML Kit OCR clients are created on first use (`imaging/OcrEngine.kt:43`); nothing at start-up.
- The viewer does not load PDFBox on open; only for protected files and search.

## Not done

No build, no size measurement, no device run. `feature/tools/pages` (Organise) recomposition was checked only for
list keys, not for state read high in the tree; the owner's report of which screen stutters (as `AGENTS.md` asks)
should decide whether to trace it.
