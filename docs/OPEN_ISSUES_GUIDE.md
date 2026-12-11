# Open issues guide: how to fix or close every open row (written 2026-12-05, T116)

Read this with no other context. It lists every open P0, P1, P2 and P3 row and says what to do about it.

**Sources of truth (read these, do not trust this file over them):**
- `AUDIT_FINDINGS.md`, section "Open" (the full row text, with IDs R*, F*, V*). Counts when this was written:
  P0 1, P1 22, P2 41, P3 30 (94 rows); on 2026-12-06 `scripts/remaining-work.py` gave P0 1, P1 22, P2 43, P3 31 (97 open items). On 2026-12-09 the Open table had 104 rows (P0 1, P1 23, P2 47, P3 33): rows opened after this guide was written (R193 to R198, R200, R203 to R206) are not in the tables below, so read them in `AUDIT_FINDINGS.md`. Older docs (`docs/ROADMAP_2_0.md` intro, `docs/P2_TRIAGE_2026-12-05.md`,
  `docs/P3_TRIAGE_2026-12-05.md`) quote 42 P2 and 33/36 P3: those numbers are older. Recount with
  `python3 -I scripts/remaining-work.py` (it rewrites `REMAINING_WORK.md`, which lists the same rows by priority).
- `docs/agents/ANDROID_STUDIO_TASKS.md`: the phone checklists AS-1 to AS-9 (the Mac agent writes results there).
- `PHONE_PASS.md`: numbered phone steps (S01 to S92) that several rows name.
- `docs/P2_TRIAGE_2026-12-05.md`, `docs/P3_TRIAGE_2026-12-05.md`: which rows are cloud, phone, owner or large.

## Key facts every agent needs
- **Cloud agents have no phone and no Android SDK emulator.** Almost every open row is "built and unit-tested, never
  tried on a phone". Closing it needs the phone check (Mac agent with the OnePlus CPH2569, Android 15, serial
  `dc6b0551`, via `scripts/phone-release.sh`), or the owner.
- **Models:** Haiku = docs, row bookkeeping, small string or config edits. Sonnet = normal code fixes with a test.
  Opus = detector, curved pages, OCR engine, anything needing judgement over photos or licences.
- **Never** record a check as passed unless it was run. Unmeasured cells stay "—" (see CLAUDE.md).
- **Branch:** only `claude/awesome-clarke-ussjo3`. `git pull --rebase`, never merge. Docs-only commits end `[skip ci]`.
- **Do not fix app code inside a phone task.** The phone agent writes `BUG-n` (severity, steps, 15 lines of logcat,
  screenshot path) under the AS task; a cloud agent fixes it afterwards with a regression test.
- Stop rule 7 (`PHONE_PASS.md`): clearing app data or uninstalling needs the owner's yes on the board.

Abbreviations in the "Who" column: **Cloud** = cloud agent; **Mac** = Mac terminal or Android Studio agent holding the
phone; **Owner** = the owner (photos, decisions, Play Console, a second phone).

---

## P0 (1 row): blocks the Play upload

| ID | What the problem is | How to fix or close it | Who | What to add to the app or tests |
|---|---|---|---|---|
| R103 | Play Console items are not filed: the privacy policy URL must be pasted in, the foreground-service declaration filed, and three Play Console items completed. (The policy page itself is live: `https://sharkshinny-star.github.io/scanpro-privacy/` answered HTTP 200 on 2026-12-04.) | Owner: on a release build open the policy from Settings, check the URL matches, paste it into Play Console. File the FGS declaration using the draft in `docs/release/PLAY_STORE_CHECKLIST.md` section 3 and the forms in `docs/playstore-release/` (`PLAYSTORE_DECLARATIONS.md`, `PLAYSTORE_MANUAL_ACTIONS.md`). Then move R103 to Fixed with the date and a screenshot path. | Owner (a cloud agent only updates the row) | Nothing in the app. Keep `gradle.properties` `scanpro.privacyPolicyUrl` equal to the live URL. |

---

## P1 (22 rows): phone checks, one build blocker, two measurements, one decision

Phone order is AS-9 in `docs/agents/ANDROID_STUDIO_TASKS.md` (8 steps, one install). "AS-9 s1" means AS-9 step 1.

| ID | What the problem is | How to fix or close it | Who | What to add to the app or tests |
|---|---|---|---|---|
| R184 | `:app:assembleRelease` failed in R8: `Missing class com.google.android.gms.common.annotation.NoNullnessRewrite` (from `play-review-ktx` 2.0.2). The `-dontwarn` rule is in `app/proguard-rules.pro:74`, and `:app:assembleRelease` with R8 succeeded on `579b4e4` (2026-12-09, cloud, unsigned; `BUILD_AND_TEST.md` "Latest results"). Still to run: the bundle. | Run `./gradlew :app:bundleRelease -Pscanpro.allFilesAccess=false` once; if it succeeds, record it in `BUILD_AND_TEST.md` "Latest results" and move the row to Fixed. | Cloud, Sonnet | Rule only. The release build is the test; note its date and commit. |
| R168 | OCR quality has no measured numbers: the benchmark and scorer exist (F410) but every CER/WER/latency figure is BLOCKED (needs the phone and photographed pages). | Mac: run `OcrAccuracyBenchmarkTest` twice (`BUILD_AND_TEST.md`, "OCR benchmark (R168)"), paste the second run's `summary.md` into the OCR table of `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md`, then fill `OcrLanguageTiers.measured`. Owner adds photographed pages with typed truth. | Mac + Owner | Owner's pages with truth text under the benchmark's data folder; `OcrLanguageTiers.measured` values (never invented). |
| R167 | No phone speed baseline (cold start, camera ready, frame analysis p95, enhancement, OCR, 10-page export). Desktop numbers done (R167a, F403). | AS-2 (partly done: cold start 626 ms median, idle PSS, Home jank). Run the rest by "R167b phone procedure" in `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md`; then set device-tier budgets. | Mac | Budget numbers in the scorecard; a macrobenchmark result file if the module runs. |
| R106 | The learned page finder is off for 1.0 (`IS_TRAINED = false` in `scanner/DocumentMlScorer.kt`) as the coordinator's launch decision. | Not a phone check. Closed when the owner or coordinator records "ship finder-off for 1.0" (then keep the row for 1.2: see `docs/ROADMAP_2_0.md` gated hybrid) or when the finder is re-enabled (R97, `docs/AFTER_LAUNCH_CHECKLIST.md`). | Owner/coordinator | Nothing for 1.0. |
| R104 | F323/F326 leftovers (Split ranges, Remove hidden data, Edit PDF text undo, Greyscale/Invert/Crop/Redact/PDF/A on 3+ page PDFs) never run on a phone. | AS-9 s5. Run each on a PDF of 3 or more pages (page 2 used to fail). Record PASS/FAIL in the AS-9 table. | Mac | If a bug: regression test beside the tool's engine test (e.g. `PdfToolsEngineTest`). |
| R101 | F317 to F321 review fixes were never run on a phone; the bundle was not rerun. The Gradle part is done: the 2026-12-09 unit suite (2,069 tests, 0 failed) and `:app:lintDebug` (0 errors) are in `BUILD_AND_TEST.md`, and the cloud container's test-result files of that run show the four named classes (`OrientedSampledDecodeTest`, `PaddedLumaCopyTest`, `CompressJpegPhotoTest`, `CacheCleanerEditorCopiesTest`) ran, 13 tests, 0 failed. | AS-9 s6 and s7 (Files, Back up all timing, viewer); the bundle with R184. | Mac (the bundle: Cloud) | None unless a bug. |
| R99 | Interleave merge, Split by chapter/size, Redact suggestions, Bates numbers, Same settings (F310 to F312) not tried on a phone. | AS-9 s5. | Mac | None unless a bug. |
| R98 | Phone-maker compatibility and smoothness (F308): dark mode on Xiaomi/Redmi/POCO, landscape padding in full-screen editors; timings. | AS-9 s7 for timings; the dark-mode check needs a Xiaomi-family phone (BLOCKED on the OnePlus). Owner lends or names a second phone (see R131). | Mac + Owner | Landscape padding fix in the editors, with a layout test if the check fails. |
| R96 | Nine tools (Compare, Annotate, Batch, Straighten, Add image or stamp, Remove hidden data, Bookmarks, PDF/A, Fill scanned forms) never opened on a phone. | AS-9 s4. PDF/A output through veraPDF on a computer. | Mac | None unless a bug. |
| R92 | File info and metadata not compiled/seen on a device; the audio-tag editing library was removed (F417, LGPL), so audio is read-only now. | AS-9 s6 and AS-8 item 1 (MP3 shows tags and the read-only notice; no edit field). The LGPL question is settled by F417 (removed); owner decides whether audio editing ever returns (`docs/AFTER_LAUNCH_CHECKLIST.md`). | Mac | None unless a bug. |
| R88 | Animation, layout, rating and How-it-works changes (2026-11-19) never seen moving. | AS-9 s1 and s2. "Clear data" needs the owner's yes on the board. | Mac + Owner (yes) | None unless a bug. |
| R81 | Detection changes measured only on generated scenes: ID card on wood, book, still page, jumpy outline. | AS-9 s1 and AS-3 (real paper scenes). Needs a physical card, a book, a page and hands. | Mac + Owner | If outline fails, add the failing photo to the real-photo set (`scripts/scan-bench/datasets/`) and a ranking test (pattern `RealPhotoRankingTest`). |
| R80 | Page, convert and edit tool upgrades never seen on a phone. | AS-9 s4. | Mac | None unless a bug. |
| R73 | Line reflow in Edit PDF text and Indian-script shaping judged only on the desktop. | AS-9 s5 (Hindi, Kannada, Malayalam, Tamil, Telugu joined; long sentence replacing one line, Text wrapping Auto). | Mac | If shapes are wrong: a shaper test with the failing string (`PdfTextShaping` tests). Opus if the engine changes. |
| R71 | Edit PDF text editor and its Android session never compiled or seen on a phone. | AS-9 s5. | Mac | None unless a bug. |
| R70 | Welcome page, widget, tool demos, cards not seen; Play Console part is the owner's. The welcome permission page this row was written for no longer exists: since F379 the single welcome page asks for nothing, the camera asks on the camera screen and notifications are asked after the first save (`ui/WelcomeScreen.kt:48-52`). | AS-9 s2 (fresh install: welcome page, then the camera's own permission panel, notifications after the first save; widget at 2 cells, one and two rows). Note: `scanpro.allFilesAccess=false` Play builds have no All files page, so check the sideload build for that part. | Mac + Owner | None unless a bug. |
| R69 | Image tools (Compress, Convert, Resize, Crop) not seen on a phone. `ImageToolsEngineTest` has run since: 17 tests, 0 failed, 0 skipped in the 2026-12-09 unit suite (test-result file of that run; suite totals in `BUILD_AND_TEST.md`). | AS-9 s3. | Mac | None unless a bug. |
| R64 | Scan outline on a shadowed wooden desk, filters, Invert and shutter delay not seen on a phone. | AS-9 s1 and AS-3. | Mac + Owner | If the outline fails: photo into the real-photo set plus a scan-bench scene. |
| R60 | Overhaul fixes (camera from Home, cold start Home, QR landscape, capture then delete) not seen. | AS-9 s1. | Mac | None unless a bug. |
| R44 | QR, Sign PDF on a rotated PDF, PDF to text on a scanned PDF, Insert pages from a protected PDF not tried. | AS-9 s6. | Mac | None unless a bug. |
| R7 | Nothing verified on a device as a whole; `ScreenScreenshotTest` renders 12 screens but asserts nothing. | AS-9 s7 (whole-app sweep) and AS-5 (full `PHONE_PASS.md`). Later: golden comparison for the screenshots. | Mac; Cloud later | Golden-image asserts (Roborazzi) once screens settle. |
| R2 | `targetSdk` 37 (Android 17) never tested on an Android 17 device (the OnePlus is Android 15 / API 35). | BLOCKED until an Android 17 device or emulator image exists. Owner decides which. Then AS-9 s8 with the release build, including a large screen. | Owner (device) then Mac | None unless a bug. |

---

## P2 (41 rows)

Groups follow `docs/P2_TRIAGE_2026-12-05.md`: (b) phone-only check, (c) owner decision, (d) large.

| ID | What the problem is | How to fix or close it | Who | What to add to the app or tests |
|---|---|---|---|---|
| R177 | **Closed:** already in the "Fixed" section of `AUDIT_FINDINGS.md` (F407, closed in the T117 session). The page-quality check had no "unknown" state: a failed check looked like a clean page. | Nothing left to do. | — | None. |
| R171 | No measured comparison with Adobe Scan, Google Drive, CamScanner, Genius Scan, vFlat. Protocol and kit are done (`docs/COMPETITOR_BENCHMARK.md`, `scripts/competitor-bench/compare.py`). | AS-6 (seven steps: selftest, owner installs the apps, owner shoots 10 printed documents, offline run, pull exports, `compare.py score --root ~/ScanProCompetitors`, paste table). Never invent a competitor number. | Mac + Owner | Results table in `docs/COMPETITOR_BENCHMARK.md`. |
| R160 | First-run flow after clearing data (language picker only for non-English-script phones, one welcome page, camera permission). | PHONE_PASS S10, S10a; needs the owner's yes to clear data. | Mac + Owner (yes) | None unless a bug. |
| R165 | Auto capture is the default on a fresh install; hint wraps cleanly. | PHONE_PASS S25a; AS-4 item 3. | Mac | None unless a bug. |
| R162 | After-scan sheet: success haptic strength and timing, Share first at the largest font, rating ask not before the 3rd scan. | PHONE_PASS S26a on the OnePlus; count the sheets over three scans on a Play build. | Mac | None unless a bug. |
| R159 | Perspective warp, curved crop and export decode memory on Android bitmaps are unmeasured (the JVM test `ImagingMemoryCeilingTest` cannot measure them). | Phone: 20 scans of a 12 MP photo, `adb shell dumpsys meminfo com.scanpro.android` before and after; target stays under the app's limit. | Mac | An instrumented memory test only if a leak is found. |
| R158 | Curved pages (Curve on, thick book page, bent receipt) measured only on synthetic scenes. | PHONE_PASS S28d: straight text lines in the result; flat sheets untouched; time to review. Needs a real book or bent receipt. | Mac + Owner | Add the photos to the real-photo set; feeds `docs/ROADMAP_2_0.md` 1.2 item 2. |
| R157 | Page detection on non-pages (closed laptop, keyboard, notebook cover, phone) measured on synthetic scenes only. | AS-3 scenes: photograph those objects with no page; the photo must not be cropped to them; printed page with dark border, blank white page. Finder is off, so this tests the classical detector. | Mac + Owner | Failing photos go into the real-photo set; ranking test. |
| R147 | No stain, finger or thumb removal tool. | Build an "Erase marks" tool in the page editor: the user paints over a mark, filled from the surrounding paper (OpenCV inpainting on a 1,600 px copy, applied to the full-size page). After launch. | Cloud, Opus | Layout test (pattern `FilesTopBarLayoutTest`) and a unit test on a known stain; phone check on real stains. |
| R146 | Capture assist (focus and metering wait up to 0.7 s, best of up to 3 shots when blurred, glare hint) not measured. | PHONE_PASS S28c on a release build. | Mac | None unless a bug. |
| R131 | No device matrix: Android 12 to 16, minSdk 24, a 4 to 6 GB low-end phone; thermals over 50+ pages. | Owner decides which devices (or Firebase Test Lab / Play pre-launch report). Then PHONE_PASS S63, S67, S68 (pass: under 42.0 °C, about 10 battery points). | Owner (decision), Mac | A "tested devices" table in `BUILD_AND_TEST.md`. |
| R132 | Accessibility: text cut off at 200% font, `cappedFontScale` on titles and nav labels, TalkBack order. Code pass done (F381). | PHONE_PASS S69 at the largest font and size; fix nodes really cut off; then turn the `text cut off` rule into a failing one. | Mac, then Cloud Sonnet | Make the cut-off rule fail the test in `AccessibilityAuditTest` (name to verify with grep). |
| R138 | Reliability: the Settings storage card recheck after the cleanup sweep, and a real release-build backup as a test sample. Backup format is documented (F421). | Phone: recheck Settings > Storage after the sweep; add a real backup to `app/src/test/resources/backup/` as sample v-next when one exists. | Mac | `BackupFixtureTest` row for the new sample. |
| R144 | Review's "Enhance photos automatically" switch not tried on a phone. | OnePlus release build: Settings > Scanning > Enhance automatically off, scan, move a slider: switch stays off, page not enhanced; on for one page only changes that page. | Mac | None unless a bug. |
| R113 | Redact text/areas editors and zoom (F341) never seen on a phone. | OnePlus release build: Redact text "Ann" whole words on and off; Redact areas: draw a box, Back asks "Discard your boxes?"; pinch-zoom to 5x. | Mac | None unless a bug. |
| R109 | Camera error recovery (F328, F331) not seen on a phone. | Open the camera 10 times, lock and unlock; `adb logcat -s ScanProCamera` shows at most one `RetrySame` per setup; "Don't keep activities" on. | Mac | None unless a bug. |
| R110 | Scan-path speed changes (F329) never timed on a phone. | Capture 10 photos and watch `dumpsys meminfo`; drag review sliders on a 12 MP photo; open a 100 MB PDF. | Mac | Record times in the scorecard. |
| R112 | ID-card accuracy: the detector ignores the scan mode (shared constants), after retuning. | Pass the scan mode through `OpenCvDocumentAnalyzer`, `DocumentSegmenter`, `OpenCvScanProcessor` and use `PART_TOLERANCE`/score per mode. Measure with `scripts/scan-bench` on ID-card scenes first. After launch. | Cloud, Opus | A scan-bench mode scene set and a ranking test for ID cards; no regression on the DocScanner val gate. |
| R97 | No usable learned page detector: no real-photo set, no GPU training run. | Owner photographs 1,500 to 3,000 scenes (`docs/ml/ML_PENDING.md`); Cloud later: LiteRT `NeuralPageFinder` behind a setting. See `docs/ROADMAP_2_0.md` and `docs/AFTER_LAUNCH_CHECKLIST.md`. | Owner, then Cloud Opus | `NeuralPageFinder`, setting, scan-bench gate runs. |
| R95 | Review leftovers: (1) 'Open with ScanPro' imported a copy each time; **owner decided 2026-12-05: open the viewer with an "Add to library" action**, built in F436 (`c4008d9`), its phone check is R203; (6) native review done; (5) stale; (7) device pass and CI remain. | (1): do R203's phone check; (7) is AS-5. | Mac | None unless a bug. |
| R93 | 931 CodeAnt issues (#19 to #950); all 931 are closed on GitHub (checked 2026-12-06). | In CodeAnt's dashboard (outside the repo): exclude `opencv/`, turn off the docstring rule or exclude `app/src/test/`. | Owner | Nothing in the repo. |
| R90 | Water reminders and the Health apps declaration were only unit-tested. | Phone: reminders arrive near the set times and survive a restart; "I drank" and "Skip" work without opening the app; Play Console Health apps declaration (owner). | Mac + Owner | None unless a bug. |
| R87 | Task banner and Files bar never seen moving. | Phone: start a long task (Re-read text, big PDF import); after 0.7 s the banner slides open on Home, Files and the document screen. | Mac | None unless a bug. |
| R86 | Progress card layout, two-second minimum and finish unseen on a phone. | Release build: Rotate, Protect, Compress on a small PDF; card stays about two seconds, ring closes to 100%. | Mac | None unless a bug. |
| R83 | Small items (notification Cancel, queue) unseen. | Phone: long Compress or Merge, pull down the notification, tap Cancel: tool stops with "cancelled". | Mac | None unless a bug. |
| R82 | Decluttered Tools tab and tool pages unseen. | Phone or `ToolsLandingScreenshotTest`: each panel shows two rows and Show all (n). | Mac | None unless a bug. |
| R68 | Protect PDF with a password-protected file: notice shows, no password fields. | Phone with `scanpro-test protected.pdf`. | Mac | None unless a bug. |
| R66 | Progress card keeps its size when % appears; tools that never report a count. | Phone: Merge, Compress, OCR, Unlock. | Mac | None unless a bug. |
| R65 | Hexagon colour picker and "Save for next time" never seen. | Phone. | Mac | None unless a bug. |
| R67 | Files storage overview, Folders, grid view, cloud picker unseen. | Phone: Files > On this phone; counts, Downloads, Processed files, Folders and Back, grid/list. | Mac | None unless a bug. |
| R61 | Camera hint pill, corner dots blink (fixed in code, F331); ID-card guide size; device check owed. | Phone, release, 360 dp phone and 2x font: hold a page still 5 s: no green-to-grey blink. Record before/after. | Mac | None unless a bug. |
| R56 | Hard-shadow fixes measured only on the desktop benchmark. | Run the device benchmark (`BUILD_AND_TEST.md`); scan a page with a hand shadow on a wooden desk; auto-capture over a patterned mat. Part of AS-3. | Mac + Owner | Failing scenes into the bench. |
| R55 | Camera open/close smoothness fixed from a recording and code only. | Phone: open the camera from Home five times (cold and warm); close by X, back button and back gesture, with and without pages. | Mac | None unless a bug. |
| R53 | Second round of 2026-11-16 not on a phone: All files access grant/revoke, default-viewer sheet, rating sheet. | Phone; the All files part needs the sideload build (`-Pscanpro.allFilesAccess=true`). The Play declaration is the owner's (`docs/release/PLAY_ALL_FILES_ACCESS.md`). | Mac + Owner | None unless a bug. |
| R52 | Settings, QR and PDF tools (2026-11-16) unseen. | Phone: pin widget, Open by default, QR batch mode and CSV share, each new PDF tool on a real and a protected PDF. | Mac | None unless a bug. |
| R19 | Colour themes in light and dark on a device (native review is done per `docs/planning/ROADMAP.md:109`). | Phone: each theme, light and dark. | Mac | None unless a bug. |
| R24 | Launch animation on a device: cold start (Android 12+ and 11), app lock on, rotation, share into the app. | Phone. | Mac | None unless a bug. |
| R25 | Blur, glare and darkness limits come from synthetic tests, not real photos (glossy covers, white-on-white, ID holograms). | Run `docs/testing/SCAN_QUALITY_TEST_PLAN.md` photos through `OpenCvScanProcessor.assessQuality`; tune `GLARE_MIN_SHARE` and the clipped level. | Mac + Owner, then Cloud Sonnet | Test cases from the owner's photos in the page-quality tests. |
| R36 | After-scan and page-quality work: scan a receipt, a business card and a letter and check the sheet; then R24, R25. | Phone. Full suite and lint were closed in T4 (2026-12-03). | Mac | None unless a bug. |
| R43 | "Recover missing documents" and the moved-aside database never tried on a device. | Phone: move the database aside (`adb shell run-as`), run Recover. | Mac | None unless a bug. |
| R192 | Low-confidence page finds (F420) JVM-tested only: "Check the page edges" notice. | Phone: shoot a page on a busy desk or a dim receipt (finder unsure): full frame, notice, Adjust crop works; record result and screenshot in the row. | Mac | None unless a bug. |

---

## P3 (30 rows)

Groups follow `docs/P3_TRIAGE_2026-12-05.md`.

| ID | What the problem is | How to fix or close it | Who | What to add to the app or tests |
|---|---|---|---|---|
| R182 | Front-camera outline on a device with no back camera (tablet, Chromebook) unchecked. | PHONE_PASS S25c on such a device; AS-4 item 2. Owner needs one. | Owner (device), Mac | None unless a bug. |
| R178 | Book page-turn capture thresholds (different 0.30, steady 0.04, hold 500 ms, cooldown 1.5 s) set on synthetic sequences. | PHONE_PASS S25b; AS-4 item 1: turn 20 pages normal and slow, one capture per page, none for a passing hand; pause 1 s and 2 s. | Mac + Owner (a book) | Tune constants in `scanner/PageTurnDetector.kt` and a test with the measured values if needed. |
| R173 | No secret scan, dependency-vulnerability check or Kotlin static analysis beyond lint. | Add one local script in `scripts/`, run in the release check: secret scan, OSV check of resolved dependencies, optional detekt with a baseline. **Tell the owner before changing any workflow.** | Cloud, Sonnet | The script and a line in `docs/release/RELEASE_PLAN.md`. |
| R172 | No book-curvature dewarping in code. | Build after R150's real book photos. Classical text-line or page-boundary dewarp first; ML only if measured better. See `docs/ROADMAP_2_0.md` 1.2. | Cloud, Opus | Bench on curved synthetic pages and real book photos; never invent content. |
| R181 | Export sheet and Share PDF card header and TalkBack unchecked. | PHONE_PASS S33b. | Mac | None unless a bug. |
| R180 | Shared-element motion (Files and Home to document) unmeasured. | PHONE_PASS S31a: no flash, Back and predictive back work, `dumpsys gfxinfo` no new janky frames. | Mac | None unless a bug. |
| R179 | Thumb reach of Retake, Delete, Rotate, Save on a 6.7 inch phone. | PHONE_PASS S27a. | Mac | None unless a bug. |
| R164 | Share PDF in 3 taps from a saved document. | PHONE_PASS S33a. | Mac | None unless a bug. |
| R163 | Empty-state "Clear filters" and "Show all tools" at the largest font. | PHONE_PASS S32a. | Mac | None unless a bug. |
| R148 | Book pages are not flattened (text lines stay bent). | First step done (F380); needs real book photos (R150's set), then automatic flattening in `CurvedPage.kt`; see `docs/ROADMAP_2_0.md` 1.2. | Cloud, Opus | Scoring for bent pages in scan-bench. |
| R149 | No best-frame pick: the shutter keeps the frame it fires on. | Keep the last 5 live frames with a sharpness score; use the sharpest when auto-capture fires (`scanner/ui/CameraScannerScreen.kt`, auto-capture code). Target shutter delay under 1.0 s. | Cloud, Sonnet | Unit test on the scores; phone check of the delay. |
| R150 | Glare and show-through are not treated on their own. | Add steps to `imaging/AutoEnhance.kt`, scored with `scripts/scan-bench enhance` (the glare band scene exists); keep off unless the score improves. | Cloud, Opus | New enhance scenes (show-through) and a score gate. |
| R152 | Scheduled encrypted backup to a chosen folder (built in F387) not tried on a phone. | Phone: set a folder via the system picker, run, restore. Document in the privacy policy and Data safety form. | Mac | None unless a bug. |
| R153 | Duplicate-page warning (built, F388) not tried on a phone. | Phone: scan the same page twice. | Mac | None unless a bug. |
| R154 | Read aloud (F389) not tried; accessibility check with R132. | Phone: Read aloud on OCR text, TalkBack. | Mac | None unless a bug. |
| R155 | OCR has no Kannada, Malayalam, Tamil, Telugu, Arabic, Cyrillic, Hebrew, Thai, Bengali. | Size and licence study first, then an offline engine: see `docs/ROADMAP_2_0.md` 2.0 and `docs/MAKEACOPY_REUSE_GUIDE.md`. Owner decided Latin + Devanagari bundled, others not in scope (2026-12-05). | Cloud, Opus | Per-script tier numbers in `OcrLanguageTiers.measured`. |
| R156 | PDF export covers text and Word; Excel and PowerPoint not checked. | Check which Office exports exist; add Excel for table-like pages only if the real-photo set shows a need. After launch. | Cloud, Sonnet | Export test per format. |
| R145 | CI does not start (`startup_failure`); the owner deferred it on 2026-12-04. | Owner: open the failed run, read the banner, check Settings > Actions > General and Billing, tell the agent. Until then releases use the clean-room check in `docs/release/RELEASE_PLAN.md`. | Owner | None. |
| R139 | No per-release record of corner error, IoU, time, CER, size, shutter-to-saved. | Fill a row of the "Release metrics" table in `BUILD_AND_TEST.md` at Gate 2 and for each release build. | Mac + Cloud Haiku | None. |
| R141 | ML detector kit leftovers. Done in T117 (2026-12-05): the kit review, the `import_labelstudio.py` fixes (`--draw`, EXIF-time `--split`, URL-decoded names) and the `docs/ml/ML_DETECTION_PLAN.md` wording on Colab. Left: finding (a), `train_seg.py finetune` picks its validation samples from augmented copies of the training photos (leaky best-checkpoint choice), and the two known gaps still to be added to R97's acceptance list. | After launch with R97: hold out whole photos for validation in `train_seg.py finetune`; add the gaps to R97. | Cloud, Sonnet | Script tests in `scripts/ml-detector/`. |
| R142 | Parked ideas: curved dewarp, OCR word-box overlay, remember last export format, configurable app-lock timeout (`LOCK_TIMEOUT_MS = 30_000L`), shutter haptic and sound toggle, auto-capture countdown ring, Roborazzi landscape goldens. | Keep parked until after launch; take one at a time into 1.1/1.2 (`docs/ROADMAP_2_0.md`). | Cloud | One test per feature. |
| R120 | "Page N of M" and Extract/Rotate/Organise output names are always English. | After launch: draw localised page-number words as text with an embedded font having the script (so they stay findable); output-name words from strings. | Cloud, Sonnet | Test per locale in `PdfToolsEngine` tests. |
| R91 | Files search pill beside "My files" at large font and long titles unseen. | Phone: large font, longer translations. | Mac | None unless a bug. |
| R89 | Home header scene motion, speed and cost unmeasured. | Phone: watch Home; if it stutters, lengthen `REST_MILLIS` or stop after a few scenes. Ask the owner which scenes to keep. | Mac + Owner | None unless a bug. |
| R85 | About, Settings and Files controls only seen as renders. | Phone: light, dark and one Indian language. | Mac | None unless a bug. |
| R84 | ID card on a grained desk: whole-card outline missed in about a third of noisy frames. | Needs real camera frames; likely fix is a straight-edge search for the enclosing outline when the winner touches a strong inner edge. | Cloud, Opus (after frames from Owner) | Real frames in the bench; a ranking test. |
| R72 | Regrouped Tools tab unseen on a phone. | Phone: light, dark, large text, four other languages. | Mac | None unless a bug. |
| R59 | Framed-object check limits: (1) dark frame printed at the paper edge held back from auto-capture, (2) silhouette case, (3) owner decision. | Check (1) and (2) with real objects on the phone; owner decides (3). | Mac + Owner | A test only if the rule changes. |
| R189 | Shutter taps that add no page (seen with `adb input tap`, not with a finger). | Device check with a real finger; if real, trace the shutter debounce in `CameraScannerScreen.kt`. | Mac + Owner | A debounce unit test. |
| R190 | Camera hint pill clipped in landscape. Code fixed (F422). | Phone: rotate the camera to landscape with the long hints ("Hold steady · the image is blurry"); if clean, move to Fixed. | Mac | None unless a bug. |

---

## Order to work in
1. **P0 R103** (owner's Play Console items). Nothing ships without it.
2. **Build blocker R184**: the release build passed on `579b4e4` (2026-12-09); run the bundle once and close the row (Cloud).
3. **AS-1** (P0 crash and data-safety check, step 3 still not achieved): finish it on a release build.
4. **Phone pass:** **AS-1, then AS-9** (the 22 P1 rows, one install), **then AS-5** (full `PHONE_PASS.md`, covers most P2/P3). In between, the short lists: AS-2 (speed, R167), AS-3 (real paper scenes), AS-4 (book, front camera), AS-6 (competitors, R171), AS-7 (HD chip, R191: not an open row, it is tracked in F419 and `ROADMAP_2_0.md`), AS-8 (regression checks).
   The coordinator's order for the phone is AS-1, AS-9, AS-5; do AS-2 to AS-8 when the owner has paper, a book or another phone.
5. **Cloud fixes for failures:** each `BUG-n` becomes a fix with a regression test, by priority.
6. **Large and after-launch rows** (R97, R112, R147, R148, R150, R155, R172): see `docs/ROADMAP_2_0.md`.

## How to close a row
1. Do the fix or the check. A phone check counts only if the result is written down (device, build commit, what you saw).
2. In `AUDIT_FINDINGS.md`, delete the row from "Open" and add it to "Fixed" with the **commit** (short hash) and the **evidence** (test name and result, or the phone check, date, device, screenshot path). If only part is done, keep it open and say which part.
3. Run `python3 -I scripts/remaining-work.py` so `REMAINING_WORK.md` lists the same open items.
4. Update `AGENT_HANDOFF.md` ("Last updated", "Completed work", "Unresolved issues") and, for a build or test run, `BUILD_AND_TEST.md` "Latest results" (date, commit, outcome, what was not run).
5. `git pull --rebase`, commit (docs-only commits end `[skip ci]`), `git push -u origin claude/awesome-clarke-ussjo3`.
