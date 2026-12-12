# ScanPro engineering, competitor and release validation

> **Historical (checked 2026-12-04):** items are tracked (R25, R7, R19, R44, R97) or owner; dewarping and OCR word boxes are in R142. See `audit/pending-sweep.md`.

Date: 12 November 2026. **Evidence levels matter:** the public source and product documentation were reviewed; the APKs installed on the owner's phone were not accessible in this environment. The patch was written against publicly inspected source fragments and validated on reconstructed anchors, not cloned Git history. It is an **engineering increment**, not a production certification or a claim of superior image quality.

## Scorecard (R166, live; T94, 2026-12-05)

> **This section is current;** the rest of this file is the historical 12 November review. Every value below comes
> from a run recorded in `scripts/scan-bench/results/` or `BUILD_AND_TEST.md`. "Desktop JVM" means the bench machine
> (Intel Xeon @ 2.30 GHz, 4 cores visible, Linux, Kotlin/JVM, desktop OpenCV 4.9): **desktop JVM, not a device claim.**
> Accuracy rows do not depend on the machine (same code, same inputs), apart from small differences between desktop
> OpenCV 4.9 and the app's 4.14 build; timing rows do.
>
> The brief's own text is not in the repository. The metric list was taken from R166-R171 (owner brief §10, §12, §13,
> §16-§20) and the targets in `docs/planning/NUMBER_ONE_PLAN.md`; the coordinator should add any brief metric that is missing.
>
> Status: **VERIFIED** = measured by the stated procedure on the stated device (a desktop row is never a phone claim);
> **IMPLEMENTED — UNVERIFIED** = the code or harness exists but the metric was not measured where it counts;
> **NOT STARTED**; **BLOCKED** = cannot be measured until the named thing arrives.
> Baseline = the first measured value (2026-12-05 for everything T94 measured). App sources at `485f0ed` (T94 changed no
> detector, filter or exporter code).

### Scan quality

| Metric | Target | Baseline | Current | Device | n | Procedure | Status |
|---|---|---|---|---|---|---|---|
| Page found / corner error, synthetic page scenes | pages 100%, err under 2% | found 50/50; bench mean IoU 0.986, worst err 0.58%; extra 21/21 under 2% | same | desktop JVM | 50 page scenes (standard and extra sets) | `scan-bench extra noml hard` → `results/t94-extra-noml-hard.txt` (identical to `t72-after.txt`) | VERIFIED (synthetic only) |
| ID cards, synthetic | 100% under 2% | 9/9 under 2%, mean IoU 0.958 | same | desktop JVM | 9 | same run | VERIFIED (synthetic only) |
| Hard scenes (finger, cut-off, glare, newsprint, low light), synthetic | — | 11/12 under 2%, mean IoU 0.978 | same | desktop JVM | 12 | same run | VERIFIED (synthetic only) |
| False crops on no-page scenes, synthetic | 0 | 2/12 cropped (post-capture gate) | same | desktop JVM | 12 | same run | VERIFIED (synthetic only) |
| **Real photos, DocScanner `dev` split** (all) | found ≥ 95%, err under 2% on ≥ 90% (NUMBER_ONE_PLAN "ready") | found 107/112 (95.5%); under 2% err 61/112 (54%); median err 1.34%; mean IoU (miss = 0) 0.728; IoU > 0.9 63/112 | same | desktop JVM | 112 photos, 28 sheets | `scan-bench docscanner split=val` → `results/t94-docscanner-dev.txt` | VERIFIED (fails the target) |
| — by category (dev) | as above | handwritten 25/28 found, 11/28 under 2%, IoU 0.588 · printed A4 28/28, 22/28, 0.901 · receipts 26/28, 15/28, 0.617 · textbook pages 28/28, 13/28, 0.806 | same | desktop JVM | 28 each | same run | VERIFIED |
| — by level (dev) | as above | S1 near 28/28 found, 21/28 under 2%, IoU 0.882 · S2 tilt 28/28, 14/28, 0.780 · S3 far 24/28, 11/28, 0.558 · S4 poor light/clutter 27/28, 15/28, 0.692 | same | desktop JVM | 28 each | same run | VERIFIED |
| **Real photos, DocScanner `test` split (held out, run once)** | as above | found 45/48; under 2% err 22/48 (46%); median err 2.08%; mean IoU 0.692; S3 far 9/12 found, 2/12 under 2% | — (never re-run for tuning) | desktop JVM | 48 photos, 12 sheets | `scan-bench docscanner split=test heldout` → `results/t94-docscanner-test-heldout.txt` | VERIFIED (held-out; fails the target) |
| Real photos, owner's set (`docs/testing/REAL_PHOTO_SET.md`) | as above | — | — | — | 0 | `scan-bench real photos=…` | BLOCKED (owner's photos not taken) |
| Page detection on the phone (live camera) | — | — | — | — | 0 | PHONE_PASS | BLOCKED (phone) |
| Filter colour fidelity (CIE76 ΔE of colour patches) | under 6 for the colour filters (Auto, Colour) | synthetic mean (worst of 10 scenes): Auto 23.3 (34.8), Colour 22.6 (29.2), Whiteboard 36.7; DocScanner dev approx. median Auto 25.0, Colour 23.5 | synthetic: Auto 3.6 (4.6), Colour 3.6 (4.6), Whiteboard 31.8 (strengthens marker colours by design; Grey and B&W drop colour by design); DocScanner dev approx. median Auto 14.5, Colour 11.4 (no ground truth; 3 photos with colour) | desktop JVM | 10 synthetic scenes × 5 patches; 112 dev photos | `scan-bench enhance` → `results/t98-enhance-before.txt`, `t98-enhance-after.txt` (T98, F412) | VERIFIED (synthetic; real-photo ΔE approximate) |
| Filter text contrast vs the page as photographed | no filter lowers it | lower: synthetic 0/10 every filter; DocScanner dev 0/112 except Whiteboard 1/112 (−6.5 L*); local contrast median Auto 69.1, Colour 60.5, Grey 63.2, B&W 95.7, Whiteboard 63.7 | lower: 0/10 and 0/112 for every filter (worst Whiteboard −0.4 L*, inside the 0.5 tolerance); median Auto 68.5, Colour 60.0, Grey 62.6, B&W 95.6, Whiteboard 70.5 | desktop JVM | 10 synthetic scenes; 112 dev photos | same run | VERIFIED (desktop; not OCR) |
| Blind A/B preference vs a leading app | ScanPro preferred 7 in 10 | — | — | — | 0 | `scripts/ab-kit/` | BLOCKED (owner's photos and judges) |
| Curved pages: text lines straight within 1% of height | 9 of 10 book photos | — | — | — | 0 | `scan-bench t78` on real book photos | BLOCKED (real book photos) |

Reading the real-photo result: the classical detector is accurate when it locks onto the page (median error 1.34% on
dev) but misses the target overall. The worst groups are far shots (S3) and handwritten and receipt pages, where the
error is mostly a wrong outline rather than a slightly-off corner (mean far above median). This is a measurement
only; no detector change was made, and `test` must not be used to choose one.

### Performance

| Metric | Target | Baseline | Current | Device | n | Procedure | Status |
|---|---|---|---|---|---|---|---|
| Frame analysis (`DocumentEdgeDetector.detect`, 1280 × 960, live path) | p95 under 40 ms on a phone | p50 13.65 ms, p95 16.10 ms (run 1: 13.09 / 15.84) | same | desktop JVM | 360 (12 scenes × 30, warm-up 5) | `scan-bench timing` → `results/t94-timing.txt` (`t94-timing-run1.txt`) | VERIFIED (desktop only) |
| Frame analysis on the phone | p95 under 40 ms | — | — | — | 0 | R167b step 4 below | BLOCKED (phone) |
| Page enhancement per filter, 12 MP page, enhance on (default) | — | p50 ms: Auto 237, Colour 262, Grey 280, B&W 204, Whiteboard 266 (Original 0) | T98 run, p50 ms: Auto 288, Colour 296, Grey 288, B&W 228, Whiteboard 350 (`results/t98-timing-after.txt`; same-machine before 286/277/273/218/300) | desktop JVM | 30 each, warm-up 5 | `scan-bench timing` | VERIFIED (desktop only) |
| — enhance off | — | p50 ms: Auto 185, Colour 202, Grey 207, B&W 149, Whiteboard 223 | same | desktop JVM | 30 each | same | VERIFIED (desktop only) |
| Page enhancement on the phone | — | — | — | — | 0 | R167b | BLOCKED (phone) |
| 10-page Balanced export (app code minus the PdfDocument layout step, no text layer) | — | p50 662 ms, p95 724 ms; PDF 2.99 MB | same | desktop JVM (Robolectric native graphics) | 30, warm-up 3 | `SCANPRO_TIMING=1 ./gradlew :app:testDebugUnitTest --tests '*ExportTimingTest*'` → `results/t94-export-timing.txt` | VERIFIED (desktop, partial path) |
| 10-page export on the phone (whole path) | — | — | — | — | 0 | R167b step 6 | BLOCKED (phone) |
| Cold start (`am start -W` TotalTime, not the macrobenchmark metric) | under 1.5 s, then 1.0 s | — | median 626 ms (612, 622, 666, 642, 626) | OnePlus CPH2569, Android 15, release `eb12f1e0` (+ local R8 rule, R184), 2026-12-05 | 5 | `driver.sh cold-start 5` | MEASURED (phone, n=5, under 1.5 s; below the 10 samples asked for; the 1.0 s goal is also met on these five) |
| Camera ready (tap Scan → first preview frame) | under 1.2 s warm | — | — | — | 0 | R167b step 3 | BLOCKED (phone) |
| Shutter to review | under 1.5 s, then 1.0 s | — | — | — | 0 | R167b step 2 (`shutterToReview`) | BLOCKED (phone) |
| Janky frames: Home, Files, Organise / camera preview | under 5% / under 10%; p99 under 32 ms | — | Home: 1.42% (46 of 3,243), p50 10 / p90 14 / p95 15 / p99 20 ms, 0 frames over 700 ms | OnePlus CPH2569, Android 15, release `eb12f1e0` (+ local R8 rule, R184), 2026-12-05 | 1 run (about 40 s, 12 swipes plus idle) | `gfxinfo` after `reset` | MEASURED for Home only; Files, Organise and the camera preview NOT RUN |
| Memory: imaging steps above the page | under 64 MB | 0-63 MB above a 4600 × 3450 page (F383, `ImagingMemoryCeilingTest`, Linux /proc) | same | desktop JVM | per step | unit test | IMPLEMENTED — UNVERIFIED (bitmap steps on a phone, R159) |
| Memory: idle / 10-page scan peak | under 250 / 400 MB | — | idle total PSS 105.8 MB (RSS 240.7 MB); peak not measured | OnePlus CPH2569, Android 15, release `eb12f1e0` (+ local R8 rule, R184), 2026-12-05 | 1 | `dumpsys meminfo` about 10 s after a cold start | MEASURED idle (under 250 MB); 10-page peak NOT RUN |
| Download size per ABI (bundle) | under 25 MB | arm64-v8a 15.65 to 15.70 MB (T99 `8e3bf04`, bundletool 1.18.3; was 17.117 MB at T84) | not re-measured | bundle | 1 | `bundletool get-size` | VERIFIED (LiteRT GPU dropped; sideload arm64 APK 44.2 MB, was 47.3 MB, still over its 40 MB budget, R161) |
| Battery in a 50-page session | under 6% | — | — | — | 0 | PHONE_PASS | BLOCKED (phone) |

### OCR

| Metric | Target | Baseline | Current | Device | n | Procedure | Status |
|---|---|---|---|---|---|---|---|
| CER / WER per script (Latin, Devanagari, CJK, Indic) | CER under 8% (Indic, T86) | — | — | — | 0 | `OcrAccuracyBenchmarkTest` (F410; steps: `BUILD_AND_TEST.md` "OCR benchmark (R168)"; details: "OCR accuracy and language tiers" below) | BLOCKED (phone): benchmark built and compiled, not run; Indic scripts have no engine yet (fixtures saved for T86) |
| Reading order | — | — | — | — | 0 | F410 (two-column page per script) | BLOCKED (phone) |
| OCR latency per page | 3 s or less | — | — | — | 0 | F410 (prepare, cold, warm p50/p95) | BLOCKED (phone) |
| Language tier label in Settings | every language labelled by measured tier | — | — | — | — | F410 (`OcrTierRules`, `OcrLanguageTiers.measured`) | IMPLEMENTED — UNVERIFIED: plumbing and layout test done; labels off until a phone run |

### Reliability

| Metric | Target | Baseline | Current | Device | n | Procedure | Status |
|---|---|---|---|---|---|---|---|
| Low storage before save, import, export | clear message, no half-written file | — | — | — | — | R170 (T93) | NOT STARTED (T93 in progress) |
| 100-page / 500-page document stress | gate 100, target 500 | — | — | — | — | R170 (T93) | NOT STARTED (T93 in progress) |
| Disk full mid-export | original untouched, temp cleaned | — | — | — | — | R170 (T93) | NOT STARTED (T93 in progress) |
| Kill tests (save, import, export, backup) | 0 lost in 20 kills | — | — | — | 0 | PHONE_PASS | BLOCKED (phone) |
| Crash / ANR | under 0.5% / 0.2% closed test | — | — | — | 0 | Play Console vitals | BLOCKED (closed test) |
| Dataset governance: manifest and leak guard | every image with licence, polygon and split; 0 leaks | 160 rows (val 112, test 48), 0 problems; selftest 12/12 | same | desktop JVM | 160 | `scan-bench dataset check`, `dataset selftest`, `dataset_guard.py` | VERIFIED |

### Competitors

| Metric | Target | Baseline | Current | Device | n | Procedure | Status |
|---|---|---|---|---|---|---|---|
| Detection, taps to PDF, time, size, OCR CER vs Adobe Scan, Google, CamScanner, Genius Scan, vFlat | — | — | — | — | 0 | `docs/COMPETITOR_BENCHMARK.md`, kit `scripts/competitor-bench/compare.py`, AS-6 | Kit IMPLEMENTED — UNVERIFIED (self-test 14/14 on synthetic inputs only); numbers BLOCKED (phone) |

## R167b phone procedure (for the owner's Mac agent)

Release-like build only (debug Compose is several times slower). OnePlus CPH2569 first, then a 3-4 GB phone if one is
available. Record for every number: **commit hash, device model, Android version, sample count, battery %, thermal
state** (`adb shell dumpsys thermalservice | grep -i "Thermal Status"`, 0 = none) and whether charging. Put the results
in the scorecard above (the Device column then names the phone) and in `BUILD_AND_TEST.md`'s macrobenchmark table.

1. **Prepare.** Charged above 50%, screen on and unlocked, Wi-Fi on, no other apps running, phone cool (thermal status
   0; wait if not). Aim the camera at a printed A4 page on a desk for the camera steps. `adb devices` shows one device.
2. **Macrobenchmark (cold start, Files scroll, shutter to review).**
   `./gradlew :macrobenchmark:connectedBenchmarkReleaseAndroidTest` (5 iterations each; installs `com.scanpro.android`, its
   data may be reset; the debug app is untouched). Take `timeToInitialDisplayMs` median (cold start),
   `frameDurationCpuMs` P50/P90/P99 and `frameOverrunMs` P90 (Files scroll), and the `ScanPro.shutterToReview` median
   (from the JSON in `macrobenchmark/build/outputs/connected_android_test_additional_output/`). Run it twice; report both
   runs if they differ by more than 10%.
3. **Camera ready (manual trace, 10 samples).** With the benchmark-release app installed:
   `adb shell am force-stop com.scanpro.android`, open the app, then record a 10 s system trace with
   `adb shell perfetto -o /data/misc/perfetto-traces/cam.pftrace -t 10s sched gfx view camera input am wm` while you tap
   Scan once. `adb pull` the file and open it in ui.perfetto.dev. Camera ready = from the tap's `deliverInputEvent` slice
   on the main thread to the first frame queued on the camera preview's surface (the first `queueBuffer` on the
   `SurfaceView`/`TextureView` layer after the tap). Repeat 10 times (warm: app already open; and once cold after
   force-stop), report median and max. (The app has no trace section for this yet; adding `ScanPro.cameraReady` would
   make it automatic, but it belongs in the camera file, owned by T4.)
4. **Frame analysis on the phone.** In the same trace, the analyser runs on the camera executor thread: take the
   duration of its `analyze` work per frame from the thread's CPU slices over 30 s of steady aiming (or add a trace
   section in a later change). Report p50/p95 and the frame count. If the trace cannot isolate it, mark it BLOCKED
   (needs a trace section) rather than estimate.
5. **Frame timing (gfxinfo framestats).** For each of Home scroll, Files fling (10 s), Organise pages scroll, and the
   camera preview held on a page for 30 s:
   `adb shell dumpsys gfxinfo com.scanpro.android reset`, do the action, then
   `adb shell dumpsys gfxinfo com.scanpro.android framestats > gfx_<screen>.txt` and
   `adb shell dumpsys gfxinfo com.scanpro.android | grep -E "Total frames|Janky frames|50th|90th|95th|99th"`. Report janky %,
   p50/p90/p99 and frames over 700 ms (from the HISTOGRAM line). Three runs each; report the median run.
6. **10-page export.** Scan 10 pages, open the document, Export PDF at Balanced with searchable text on; time from the
   tap on Export to the share sheet with a stopwatch or a screen recording (frame-count), 5 times. Note the PDF size.
7. **Memory.** `adb shell dumpsys meminfo com.scanpro.android | grep -E "TOTAL PSS|TOTAL RSS"` idle on Home after 30 s, and
   just before tapping Done in a 10-page scan.
8. **Hand back.** Paste the numbers, device line and commit hash into the board (`AGENT_COORDINATION.md`); a cloud
   session moves them into this scorecard. Never round a missing number into a guess.

## Observed competitor journeys (published sources, NOT phone tests)

| Step | Adobe Scan (official public description) | iLovePDF (official public description) | ScanPro differentiator |
| --- | --- | --- | --- |
| Open / discover | Camera-centric capture, manual/auto capture | Tools and document manager | Prominent scan action with searchable, task-based PDF workspace |
| Detect/capture | Four-corner live boundaries, stability messaging, auto/manual | Multi-page capture and adjustable corners | Auto capture with non-obstructing blur/glare/tilt indicators; manual always available |
| Review/edit | Crop handles, straighten/curve, filters, rotate, add/reorder | Page/document management, annotations | Keep current non-destructive retained originals and preview-first review |
| OCR | Searchable text, added languages and curvature improvements in 2025–26 | OCR from scanner and PDFs | Offline on-device recognition with inspectable and editable OCR text |
| Export | PDF/JPEG and cloud integration | Compression, signing, conversion, device/cloud file organisation | Private-by-default local PDF + explicit Save/Share, never silently overwrite source |

Sources:
- https://www.adobe.com/devnet-docs/adobescan/android/en/scan.html
- https://www.adobe.com/devnet-docs/adobescan/android/en/releasenotes.html
- https://www.adobe.com/devnet-docs/adobescan/android/en/export.html
- https://www.ilovepdf.com/mobile
- https://www.ilovepdf.com/blog/how-to-scan-document-on-android
- Public Google Play listings: `com.adobe.scan.android`, `com.ilovepdf.www`.

**User-report caveat:** published iLovePDF reviews describe friction when a tool must be chosen before editing a PDF and concerns about original-file replacement. These are user reports, not independently reproduced defects. Adobe subscriptions/cloud workflows attract mixed reviews; no claim is made that all users encounter these issues. No proprietary implementation or imagery was copied.

## Source audit findings (not a full manual dynamic audit)

1. **Privacy, P1:** `ScanHistoryStore` persisted complete scanned QR values, including Wi-Fi passwords, as plain JSON in internal storage. Android app sandboxing limits access but does not encrypt these values at rest. **Patch:** Keystore-backed AES-GCM, legacy migration, tamper/incorrect-key handling, status in the history screen, exclusion from device transfer. Backup/recovery of QR history across devices is intentionally unsupported; all ordinary library documents retain the project's existing transfer rules.
2. **Accuracy, P1:** `DocumentEdgeDetector` used a rectangular ROI for glare and frame-wide brightness for the capture hint; a white desk outside a skewed page or a dark desk around a well-lit page can skew the result. **Patch:** page polygon for glare and page ROI for brightness. Real glossy pages and angle changes still require tuning.
3. **Efficiency, P2:** temporary OpenCV contour objects were created around multiple quality checks in the same frame. **Patch:** one bounding rect reused; objects released. No empirical frame-time claim.
4. **Usability, P2:** tool actions exist but can be hard to discover by task. **Patch:** search, aliases, categories, local favourites/recents, descriptive cards, clearer result actions, larger touch targets. All existing tool ViewModels and engines are retained.
5. **Quality ceiling:** source already supports non-destructive pages, OpenCV filters, multi-page OCR, PDF, signed PDFs, book/ID modes and photo import. Don't replace working components blindly. Missing: validated shadow/glare calibration, true dewarping for curved books, exact OCR word coordinates, complete Android-device test coverage.

## End-to-end workflow design

Open → **Scan** → live guide → auto or manual capture → crop/filter only when needed → page strip → **Save** → local preview → Share or Save to another folder. The user can retake at every capture point. PDF tools are also accessible from a selected document when the current feature supports it; tool discovery remembers local favourites but never uploads usage or files. Permission denial keeps manual photo import accessible.

Design rules: Material 3 adaptable components; one dominant action per stage; 48 dp touch targets; clear status and no destructive hidden actions; TalkBack announcements should not repeat on each analysis frame; colour is not the sole status cue; test at 320/360/600 dp and up to 200% text. Use existing theme tokens and typography; do not copy Adobe or iLovePDF assets.

## Scanner algorithm and quality strategy

1. Keep CameraX YUV analysis off the main thread; cap analysis image to ~900 px for steady preview, always run full-resolution second-pass detection on captured JPEG.
2. Prefer quadrilateral confidence, angle score, area and temporal stability; user can always override with manual corners. Detection under complex backgrounds should use contour retrieval and candidate scoring already present.
3. Limit brightness and glare evaluation to the candidate document. For strong reflection, ask the user to change angle rather than fabricate missing text. Do not apply hallucinated detail recovery or aggressive sharpening.
4. For colour, reuse LAB illumination/CLAHE/edge-preserving denoise with restrained unsharp; preserve Originals and mark filtered results as reversible. For receipts and text-only scans compare grayscale/B&W with original readability before export.
5. Keep bundled/offline ML Kit OCR under explicit language selection; accuracy requires matched ground-truth text. For searchable PDF, store per-word OCR bounding boxes and crop/perspective transform before claiming accurate selection overlays.
6. Evaluate optional GPU paths only after profiling common devices and measuring thermal, battery, size and licence impact. No unmeasured "AI enhancement" claim.

### Reproducible benchmark protocol (not performed yet)

Capture each scene **three times on the same phone** with Adobe Scan, iLovePDF and ScanPro; same lighting, distance, flash, camera lens and page, record manual/auto behavior separately:

| Scene | Ground truth and scoring |
| --- | --- |
| A4 printed text | Corner error in % diagonal, full words preserved, OCR character error rate |
| 6-point / 8-point text | Legible glyph count, OCR character/word error rate |
| Narrow thermal receipt | Crop clipping, white-background preservation, totals OCR |
| Handwriting | Original strokes retained, no invented/removed edges |
| Curved book spread | Page curve distortion and missing boundary failure rate |
| Low light | Blur warnings, exposure, readability and retake rate |
| Glossy card/glare | False/true glare warnings; readable text remains authentic |
| Shadow across page | Text legibility and white balance across the page |
| Severe perspective / 30° angle | Document corners and transformed line straightness |
| Patterned background | False page detection, crop confidence and manual override |
| 10-page batch | Capture-to-save median/P95, peak memory, missing/duplicate pages, PDF size |

**Metrics**: auto-detect recall/precision on annotated quads; corner error as mean corner distance / page diagonal; glare precision/recall on labeled photo polygons; OCR CER/WER using a fixed reference transcript; PDF effective resolution, file size and text selection; median/P95 latency and janky-frame percentage (Perfetto/JankStats); peak PSS, battery via Battery Historian and sustained-camera thermals. Test 3 mid-range and 1 high-end Android phones, versions 9/12/15/17 where available. Record phones/OS, app versions, optics, failures, and sample counts. Do not claim victory until statistically justified.

**Initial engineering budgets, targets not measured:** camera ready under 1.2 s warm, capture-to-review P95 under 1.5 s for A4 on a calibrated mid-range target, document-detection analysis P95 under 40 ms at the chosen frame-skip setting, smooth 60 Hz Compose gestures where supported, no OOM with 20-page documents. Revise budgets after observing realistic baseline.

## Patch scope and tests

Implemented in the single patch:
- Local PDF discovery design, search aliases, favourites/recents, consistent processing and result presentation, improved accessibility touch targets.
- Scanner quality indicators, angle guidance, document-polygon glare checks and page-area exposure correction; manual capture continues to work.
- Encrypted QR history and migration; wrong-key/tamper-safe failure path and a warning surface when storage becomes unavailable.
- Unit tests for glare, alignment, search and AES-GCM/history migration; Android backup rule updated to avoid transferring ciphertext without the Keystore key.

What **has not** been completed in this environment: full project checkout/build, instrumentation, verified camera frame rate, OCR/CER benchmarks, competitor phone tests, visual screenshot goldens and accessibility sweep, release APK signing. See `BUILD_AND_TEST.md` for the repository's previous CI evidence, which is **not evidence for this new patch**.

## Acceptance / release gate

1. On the maintained branch, `git apply --check` then `git apply` this patch. Do not stack it with the older UI/scanner patches.
2. Run `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` locally; resolve failures.
3. Run `./gradlew :app:connectedDebugAndroidTest` on a phone/emulator. Test scanner permission denied/permanently denied, background/resume, battery saver, auto/manual capture and 10-page batching.
4. Reproduce PDF Merge/Split/Organise/Rotate/Extract/Compress/Sign/Images to PDF/Office to PDF/OCR/Forms/PDF to images/Text/Protect/Unlock/Viewer with small/large/password-protected PDFs, cancellation, invalid files and SAF saves; confirm originals remain intact.
5. Run QR history on Android 7/12/15/17: verify plaintext-to-encrypted migration on upgrade; key-loss state shows a warning; wrong-key cannot overwrite existing history; new installs never write raw QR text. Device transfer keeps the document library but excludes QR history.
6. Take before/after light/dark screenshots on 320/360/600 dp, portrait/landscape, 200% fonts, RTL and TalkBack. Confirm no overlapping camera controls and no changing live indicators repeatedly announced.
7. Record actual image quality/latency metrics and compare the same physical paper on all three apps. Have native speakers review any new translations before release.

## Screenshot provenance and localisation review

Screenshots supplied by the owner depict competitor/reference interfaces rather than ScanPro itself. Treat them as design-research examples; do not count them as ScanPro screenshots or as evidence that a specific editor exists or functions in this repository. The proposed changes keep the codebase's existing privacy, sharing, permissions, six supported languages and animations, and add checked translations for the new scanner/tool UI. Competitor devices, motion timings, screenshots of the patched APK and native-speaker visual QA have **not** been executed in this environment.

## OCR accuracy and language tiers (R168, F410)

Owned by T96. Numbers here come only from a recorded phone run of `OcrAccuracyBenchmarkTest`; until then every cell that
needs the phone reads **BLOCKED (phone)**. Run steps: `BUILD_AND_TEST.md`, "OCR benchmark (R168)".

**Method.** Pages drawn on the phone from known lines (no copyrighted text: Latin, Chinese, Japanese, Korean and Bengali
lines written for the benchmark; Hindi and the four South Indian scripts reuse T81's hand-written `texts.py`), A4 at
150 dpi, 13 pt, system fonts with the script's locale. Per script: 3 single-column pages, each clean and degraded
(blur ≈1.5 px, perspective with corners moved 3-10 %, low light 30→70 % with noise σ 10, JPEG quality 25), plus one
two-column clean page for reading order: 16 recognitions per ML Kit script. Score (`ocr/OcrScoring.kt`, unit-tested):
CER and WER by Levenshtein after NFC, whitespace collapse, Malayalam chillu mapping and ZWJ/ZWNJ removal; CER over code
points (stricter than T81's grapheme figures); no WER and no whitespace for Chinese and Japanese. Reading order: share of
consecutive lines found in increasing order. Latency: `prepare` (model check or download), `cold` (first recognition on
a new recogniser in a running process; not a process cold start) and `warm` p50/p95 over all pages, debug build.
Photographed pages: none yet; the owner's photo set (`docs/testing/REAL_PHOTO_SET.md`) will be added as a second fixture set.

**Tiers** (`ocr/OcrLanguageTier.kt`, `OcrTierRules`). The OCR language picker in Settings › Scanning shows a tier after a
language only once that language is listed in `OcrLanguageTiers.measured`, which stays empty until this table has a
phone run.

| Tier | Clean-page CER | Degraded-page CER (mean of the four conditions) |
|---|---|---|
| Fully supported | ≤ 2 % | ≤ 5 % |
| Experimental | ≤ 10 % | ≤ 20 % |
| Unsupported | above either, or no engine | |

A tier needs all five conditions measured. Re-check the thresholds against the owner's photographed set when it exists.

**Results**

| Script | Engine | CER clean | CER degraded | WER | Reading order | Warm p50 / p95 ms | Cold ms | Tier |
|---|---|---|---|---|---|---|---|---|
| Latin | ML Kit | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | not measured |
| Devanagari | ML Kit | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | not measured |
| Chinese | ML Kit | BLOCKED (phone) | BLOCKED (phone) | n/a | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | not measured |
| Japanese | ML Kit | BLOCKED (phone) | BLOCKED (phone) | n/a | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | not measured |
| Korean | ML Kit | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | BLOCKED (phone) | not measured |
| Tamil, Telugu, Kannada, Malayalam, Bengali | none in the app (T86 plans Tesseract) | – | – | – | – | – | – | unsupported (no engine); fixtures saved for T86 |

Device, build, date and sample count go in the row header when the run is pasted in (`summary.md` of the run gives the
full table, including blur / perspective / low light / JPEG separately and the prepare time).
