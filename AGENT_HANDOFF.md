# Agent handoff

Read this first when you pick up the project in a new session or with a different model. Then read, as needed:

| File | What it holds |
|---|---|
| `AGENT_HANDOFF.md` (this file) | Where things stand, what was done, what is open, what to do next |
| `BUILD_AND_TEST.md` | How to build and test, the last results, known build problems |
| `AUDIT_FINDINGS.md` | Every bug, security issue and fix, with status and evidence |
| `ARCHITECTURE.md` | Modules, packages, dependencies and the reasons behind key decisions |
| `PHONE_PASS.md` | The ordered phone-pass runbook (release build, stop rules, steps S01–S92, results table) for the Mac agent with the OnePlus |
| `ROADMAP.md` | Plan to make ScanPro the best scanning and PDF app: practices, phases, benchmarks, enhancements |
| `FULL_AUDIT_REPORT.md` | Comprehensive production audit: R8 metrics, CameraX pipeline, and Play Policy compliance |

**Keep these four files current.** After any significant change (a fix, a feature, a dependency bump, a build or test run),
update the affected files in the same commit as the change. `CLAUDE.md` repeats this rule so every agent session sees it.

Last updated: 2026-12-05 (T102 MakeACopy Phase 1 audit, docs only: `docs/MAKEACOPY_INTEGRATION_REPORT.md`, `UPSTREAM_PROVENANCE.md`, `OCR_MODEL_MANIFEST.md`, R184-R186; T98 F412 filter colour fidelity and text contrast, R183 fixed; T97 F411: page detector on real photos, DocScanner val 61 → 91/112, held-out 22 → 32/48, no-page crops 0/12, hard 12/12; T99 F413, R161: LiteRT GPU dropped, sideload arm64 APK 47.3 to 44.2 MB, still over 40 MB, R161 open; T100 R171 competitor benchmark kit, UNVERIFIED, numbers BLOCKED (phone); T96 F410 OCR benchmark and language tiers, R168, numbers BLOCKED (phone); T94 F403-F405: desktop timing harness, dataset manifest and leak guard with the DocScanner bench, scorecard; T93 F401 low-storage checks and F402 text caps; T92 F400 safe release logs, R174-R177 from the brief's leads; T91 F399 page-turn capture; earlier: 2026-12-04 T85, docs slimming; then F374/T72 page-detection robustness and F373 CodeQL heap, see Completed work). Current state: the branch builds and its unit suite passed on the last recorded run (see `BUILD_AND_TEST.md`); the open work is the Open table of `AUDIT_FINDINGS.md` (also `REMAINING_WORK.md`), ordered in the Task queue of `AGENT_COORDINATION.md`, with phases and gates in `RELEASE_PLAN.md`. Phone checks are in `PHONE_PASS.md`; the real-photo set guide is `REAL_PHOTO_SET.md`; the competitor benchmark is `FEATURE_MATRIX.md`. The long "Last updated" paragraphs, the older Completed work entries and the older Unresolved issues were moved unchanged to `docs/archive/handoff-history-to-2026-12-04.md`.
Also 2026-12-04 (F386, T74c: the stain step keeps pale blue and green washes; 1,859 tests 0 failed, lint 0 errors).
Also 2026-12-04 (F383, T87: every filter under 64 MB above an HD page, output bit-identical; B&W mid-tone block fix; 1,855 tests 0 failed, lint 0 errors; bitmap steps on a phone, R159).
Last updated: 2026-12-04 (T82 learned page finder v2 benched, kept off, F390; T88 measurement tooling; T85, docs slimming; then F374/T72 page-detection robustness and F373 CodeQL heap, see Completed work). Current state: the branch builds and its unit suite passed on the last recorded run (see `BUILD_AND_TEST.md`); the open work is the Open table of `AUDIT_FINDINGS.md` (also `REMAINING_WORK.md`), ordered in the Task queue of `AGENT_COORDINATION.md`, with phases and gates in `RELEASE_PLAN.md`. Phone checks are in `PHONE_PASS.md`; the real-photo set guide is `REAL_PHOTO_SET.md`; the competitor benchmark is `FEATURE_MATRIX.md`. The long "Last updated" paragraphs, the older Completed work entries and the older Unresolved issues were moved unchanged to `docs/archive/handoff-history-to-2026-12-04.md`.
Also 2026-12-04 (F385, T74b: finger holes filled with paper (residual 1.2 to 4.6 L -> 0), soft stains divided out by the enhance step (10.8 -> 0.03 L); glare and show-through prototypes not shipped (fired on clean pages, +22 to 29 ms); manual Erase-marks brush (R147) still open; 1,857 tests 0 failed, lint 0 errors).
Also 2026-12-04 (F380, T78: curved pages flattened automatically from their text lines; flat pages untouched; 1,779 tests 0 failed, lint 0 errors; not on a phone, R158).
Also 2026-12-05 (F379, U1 camera-first first run; device check R160).
Also 2026-12-04 (F378, T81: offline OCR feasibility for Kannada, Malayalam, Tamil and Telugu with Tesseract (`OCR_INDIC_FEASIBILITY.md`, `scripts/ocr-indic-bench/`), docs and bench only, nothing on a phone. Also: (F377, T71b: one shutter sound per page, "Taking a sharper photo…", redact notice wording and live region; 1,756 tests 0 failed, lint 0 errors; not on a phone).
Also 2026-12-04 (T84 first batch: baseline-profile rules extended to the Files, Organise, kept, trash, viewer and work code; Files scroll journey added to the generator. No other code changed.)


## 1. Current state

- **Branch:** `claude/awesome-clarke-ussjo3` on `sharkshinny-star/ScanProUltimate` (the remote the 2026-11-19 cloud checkouts use; older notes name `codingking155/ScanProUltimate`).
- **Builds (latest full run, see `BUILD_AND_TEST.md` "Latest results"):** 2026-11-27, F295: `:app:compileDebugKotlin`, `:app:compileDebugUnitTestKotlin`, `:app:compileReleaseKotlin`, `:translate:compileReleaseKotlin`, `:app:lintVitalRelease` PASS; `:app:testDebugUnitTest` (`1,053 passed, 207 skipped, 0 failed`).
- **Device verification (OnePlus CPH2569, Android 15, 2026-11-10):** Successfully deployed and launched; verified Recent document page cell opening CropEditorDialog with Auto-detect, Full/No crop, and Curve toggles; resolved nested scrolling touch conflicts in DocumentScreen.
- **Figma review board:** "ScanPro UI review (real app screens)", https://www.figma.com/design/iHjKny6T0cokWhVhglDkTB, the owner's Starter-plan file.
- **App version:** 4.2.0 (versionCode 7), `applicationId com.scanpro.app`, minSdk 24, targetSdk 37, compileSdk 37.

## 2. Completed work (newest first)
- **T101 (R161, stopped, no code)** (2026-12-05): started a LiteRT-removal stub, stopped when the owner dropped the 40 MB sideload budget (R161 closed, F416 released, `7d74616`). Baseline measured on the branch tip before any change: sideload arm64 `assembleRelease` (unsigned, `-Pscanpro.sideload=true`) 46,338,746 B (44.2 MB); armeabi-v7a 35,819,358 B; x86_64 54,623,796 B; universal 110,199,978 B. Same as T99's 44.2 MB (46,322,362 B) within 16 KB. No Play bundle measured. Build note: no Android SDK in a fresh container (install platform 37.1 via cmdline-tools from dl.google.com); Maven Central returned 429s, a temporary Google-mirror init script fixed it.
- **T102 MakeACopy Phase 1 (docs only, 2026-12-05).** Upstream pinned `76fb112…`, NCNN `7e36d25…`; models are real binaries (no LFS), SHA-256 recorded; DocQuadNet training data (DTD terms) is unclear for commercial use. Latin Paddle (12.1 MB) + DocQuadNet (12.7 MB) already exceed the Play budget with the app: a model pack decision is needed. NCNN lib size is an estimate (not built). New open rows R184-R186 (R185 P0: edit-OCR-save overwrites a stale snapshot). Nothing built or tested; no app code changed.
- 2026-12-05 T97 (F415, `5b8d9de`, `2bcf92f`): `GutterFinder` cuts an open book's outline at its fold (val textbook 18 → 19/28; it fired on no held-out photo, so the gain is narrow). F414 review answered: the far-page gate has its own object check in every mode; `scan-bench ... mode=` benches every scan mode (val 61 → 94/112 in each, synthetic no count worse than pre-T97). Open: the owner-* manifest rows break `dataset check`; dim receipts under the confidence floor; held-out split not to be scored again before the next detector release.
- 2026-12-05 T97 (F414, `dc4cfea`; F411 review fixes `17893d9`): round 2 on receipts and textbook pages. Frame-clipped desk regions yield to an enclosed, edged, lighter outline; printed blocks yield to the enclosing page; every winner snapped outside ID-card mode; lighter-than-surround is relative. Val 91 → 93/112, held-out second look 32/48 (unchanged), synthetic page IoU 0.991, small light objects 0/7. Open: open-book gutter, dim receipts under the confidence floor.
- 2026-12-05 T98 (F412, R183, `1358707`): `scan-bench enhance` rewritten (R183: its blown/crushed numbers were true, not a bug); colour fidelity and text contrast measured per filter on 10 synthetic scenes and the DocScanner dev split. Filters: levels only on near-neutral pixels, black point from neutral pixels, Colour saturation 1.0, AutoEnhance wide light estimate in coloured areas and haze stretch from stroke cores, Whiteboard lift by darkest channel. Synthetic ΔE Auto 23.3 → 3.6, Colour 22.6 → 3.6; no filter lowers text contrast (dev 0/112 each). 1,961 tests 0 failed, lint 0 errors. Desktop only.
- 2026-12-05 T97 (F411, `4bed6fd`, `0c035f4`, `9041b5b`): classical page detector on real photos. Diagnosis on DocScanner val (`scan-bench docscanner diag dump=`): most failures were a larger desk/mat/wall region outranking the page. Document mode ranks outlines by side edge support (confidence unchanged), far pages with a clear, page-shaped outline are cropped down to 5 % of the frame, hidden corners get perspective guesses, `PageLikeness` refuses screens in a bezel. Val 61 → 91/112 under 2 %, held-out test 22 → 32/48, synthetic no-page crops 2 → 0/12, hard 11 → 12/12, frame time within noise. Desktop bench only; phone not checked; thresholds chosen on val.
- 2026-12-05 T100 (R171, docs and scripts only, no F number): `docs/COMPETITOR_BENCHMARK.md` protocol (10 documents, 7 metrics, results table all "—"), `scripts/competitor-bench/compare.py` (`selftest` 14/14 pass on synthetic inputs; `score --root`), `docs/COMPETITOR_FEATURE_MATRIX.md` (published claims, not measured, sourced, accessed 2026-12-05), `ANDROID_STUDIO_TASKS.md` AS-6. Not run: any competitor app, any real export. Numbers BLOCKED (phone).
- 2026-12-05 T99 (F413, R161, `8e3bf04`): `litert-gpu` removed, `DocumentSegmenter` CPU-only, R8 `-dontwarn` for a gms annotation. Sideload arm64 APK 49,582,865 B to 46,322,362 B (44.2 MB, budget 40 MB, not raised); Play arm64 15.65 MB. R161 stays open: the coordinator decides between the budget, dropping LiteRT for 1.0 (5.9 MB) or ship sideload without bundled Translate (16.9 MB). Tests 1,958, 0 failed; lint 0 errors.
- 2026-12-05 T94 (F403, F404, F405, `499261c`): measurement only, no detector, filter or exporter change. R167a desktop timing harness (`scan-bench timing`, `ExportTimingTest` opt-in): frame analysis p50 13.65 / p95 16.10 ms, filters 204-280 ms p50 per 12 MP page with enhance, 10-page export path p50 662 ms, all desktop JVM, not a device claim. R169 manifest `scripts/scan-bench/datasets/manifest.csv` plus guard (`dataset check`, `dataset_guard.py`, run by `train_seg.py finetune`); DocScanner fetched by script into an ignored folder, bench only: dev found 107/112, under 2% err 61/112; held-out test 45/48, 22/48. R166 scorecard and R167b phone procedure in `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md`. Gates: 1,912 tests 0 failed, lint 0 errors.

- **T96 (F410, R168, `f145118`)**: OCR accuracy benchmark. `ocr/` scorer (CER/WER by Levenshtein after NFC and chillu mapping, reading order), run format and tier rules; instrumented `OcrAccuracyBenchmarkTest` (10 scripts, clean + 4 degradations + two-column page, prepare/cold/warm latency) and JVM rescoring of pulled runs (`-Pscanpro.ocrBenchDir`); tier labels in Settings › Scanning's OCR picker, shown only once `OcrLanguageTiers.measured` is filled (empty). All numbers BLOCKED (phone); run steps in `BUILD_AND_TEST.md`. Full `:app:testDebugUnitTest` 1,957 tests, 0 failed, 164 skipped; `:app:lintDebug` 0 errors, 106 warnings.
- **T93 (F401 R170, F402 R175, `2e1e402`)**: free-space check (StatFs) before PDF export/save and import with the existing "not enough free space" message; PDF export builds beside the destination and renames, so a full disk leaves the original untouched and no temp files; 100/500-page and disk-full tests; the 6,000-word and 4,000-line text caps removed (overflow continues in columns, tiny-box words join the strip). Full suite 1,921 / 0 failed / 163 skipped; lint exit 0. See `AUDIT_FINDINGS.md`.
- 2026-12-05 T92 (F400, `2455180`): the owner brief's ten section-6 leads were checked against the code. Release `Log.w`/`Log.e` no longer print paths, file names or exception messages (`core/diagnostics/SafeLog.kt`, guarded by `SafeLogTest`). New open items: R174 (fixed auto-capture cooldown), R175 (silent caps on the PDF text layer), R176 (front-camera outline not mirrored), R177 (no "quality unknown" state). Gates: 1,894 tests, 0 failed; lint 0 errors.
- 2026-12-05 T91 (F399, R151): Book mode page-turn capture. `scanner/PageTurnDetector.kt` (pure logic) re-arms auto-capture after a large change then a steady different page; wired in `OpenCvDocumentAnalyzer` for Book mode only. Synthetic-sequence tests incl. 20 pages once each. Phone timing unmeasured: R178 / S25b.
- 2026-12-04 T82 (F390, R106): learned page finder v2 trained (`scripts/ml-detector/train_seg.py`, `generate.py --v2`, model in `scripts/ml-detector/models`, not shipped); bench gate failed (pages 48/50, patterned-mat and dark-border regressions; no-page false crops 6/12 to 0/12, hard 10/12 to 11/12); `IS_TRAINED` stays false. Real-photo fine-tune is one command (`train_seg.py finetune`).

- **F379, U1 camera first (T83)** (2026-12-04): picker only for unsupported phone languages, one welcome page with "Scan your first page" (camera in 1 tap from the welcome), no permission page or Home tour, notifications asked once after the first saved scan. Robolectric and renders only; device check R160.
- **F386, T74c** (2026-12-04, `9d83236`): stain step limited to warm hues (pale blue/green washes kept), two native leaks released; marks bench unchanged. Not on a phone.
- 2026-12-04 T90 (F387, R152): scheduled encrypted backup (Settings › Backup › Automatic backup): SAF folder + sealed password, WorkManager, dated folders, newest 3 kept. Unit and layout tests pass (`ScheduledBackup*`, `BackupAllTest`); scheduled run, picker and cloud folder not measured (PHONE_PASS). New hi/kn/ml/ta/te strings for the owner's native read (R19).
- 2026-12-04 T90 (F388, R153): duplicate-page warning banner on the Document Pages tab (`DuplicatePages` hash, background); not in the review screen (T4's file). Unit and layout tests pass; hashing time and false positives on real forms not measured. New hi/kn/ml/ta/te strings for native read (R19).
- 2026-12-04 T90 (F389, R154): Read aloud chip on the Text tab (on-device TextToSpeech, chunked). Split unit tests pass; voice, TalkBack and long-text behaviour need the phone (PHONE_PASS); no layout test added (same chip row). Native read needed for new strings (R19).
- **F383, T87 (memory ceilings) and the T74 B&W fix** (2026-12-04, `90123de`, `335b63c`): filters in place and in strips, bit-identical; peaks above a 4600 × 3450 page from 94-267 MB to 0-63 MB (`ImagingMemoryCeilingTest`); B&W keeps mid-tone blocks to their edge. Bitmap steps (warp, export decode) are R159 / PHONE_PASS S28e.
- **T88 / F384 measurement tooling** (2026-12-04, `f087e80`): `:macrobenchmark` (cold start, Files scroll, shutter to review via trace section `ScanPro.shutterToReview`; command and table in `BUILD_AND_TEST.md`) and the blind A/B kit `scripts/ab-kit/` (+ `look` in `scripts/scan-bench`). Compiles and self-tests pass; nothing measured.

- **F381 / T79 accessibility pass** (2026-12-04, `05fe071`): semantics scans (named controls, 48 dp, headings) of the main screens and five tools in light and dark, AA contrast of every theme pair, contentDescription strings in six locales; fixes for the Home header button, search field name, missing headings, 14 gradient contrast failures, move-button state. Text cut off at 200% is report-only until the phone shows it (R132). 1,823 tests 0 failed, lint 0 errors.

- **F380, T78 (curved pages)** (2026-12-04, `8b2c665`): `CurveDetector` reads the bend from text lines; every camera page that is clearly curved gets bent edges proposed (review opens with Curve on); flat pages untouched. Bench `t78`: straightness 1.7-5.5 → 0.1-0.5 per mille; document bench identical. Not on a phone (R158).
- **F377, T71b** (2026-12-04, `29fd8bb`): one shutter click per page only where the law requires a sound (no burst there), "Taking a sharper photo…" during a burst, the redact notice names the Whole words only switch and is a polite live region. Not on a phone.
- **Page-detection robustness, T72** (2026-12-04, F374, `b54b5f4` scenes, `063c463` detector): see F374; left: the tablet showing a page and the silver laptop are still cropped, `r_white_on_white_tilted` 2.23 %; device check R157.
- **Docs slimming, T85** (2026-12-04, docs only): `AUDIT_FINDINGS.md` (543 KB to about 120 KB), `AGENT_HANDOFF.md` (176 KB to about 20 KB) and `BUILD_AND_TEST.md` (155 KB to about 14 KB) cut by moving text unchanged to `docs/archive/` (see its README). A line-by-line check found no line missing; `scripts/remaining-work.py` gives the identical open list.
- **T84 speed pass, batch 1** (2026-12-04): `baseline-prof.txt` gains rules for `ThumbnailStore`, `PdfPreviewSession`, `OpenCvRuntime`, titles, phone PDFs, kept scans, trash, viewer and `work/**` (they were not covered); `BaselineProfileGenerator` scrolls Files. Read-through found no main-thread start-up work left to move (Application.onCreate already defers fonts, OpenCV, WorkManager, ML warm-up), no unbounded thread pools, and Compose is already clean (strong skipping on, every non-lambda composable skippable, 896 unstable args incl. lambdas, mostly `Bitmap`/`Context`/`EditorState`). Release bundle before: arm64-v8a 17.1 MB, armeabi-v7a 15.9 MB, x86_64 19.9 MB (bundletool 1.18.3). After: 17.117 / 15.869 / 19.863 MB (+7 KB, F382). Not run: full unit suite, lint, any phone. **PHONE_PASS (unverified):** generate the profile on the phone (`:app:generateReleaseBaselineProfile`), then cold start target under 1.0 s and under 3% janky frames on Files scroll (`dumpsys gfxinfo`).

- **Competitive benchmark, T80** (2026-12-04): `FEATURE_MATRIX.md` refreshed with a dated, cited comparison against Adobe Scan, Microsoft Lens (retired), Genius Scan, vFlat, CamScanner and Google's scanner (public sources; Play pages unreadable, so ratings left out); ten gaps became R147–R156 with value and size; the old implementation list is kept below. ScanPro's lead/equal cells come from code, not a phone.
- **F370, T71 (capture quality)** (2026-12-04, `ca9ea4f`): `scanner/CaptureAssist.kt` (PreShutterFocus, SharpestOfBurst, DarkRoomExposure and the CameraX helpers), the capture path in `CameraScannerScreen.kt` now focuses, shoots and keeps the sharpest; `PageQuality` glare limit relative to the paper, `photoSharpness`. Not on a phone (R146, PHONE_PASS S28c).
- **Full gate on `cf7154a`** (2026-12-04): audit, schema, 1,773 tests 0 failed, lint 0 errors, `bundleRelease` (R8), R8 keep check, sideload build and 16 KB alignment pass; **the size report fails** (arm64 sideload APK 47.2 MB over the 40 MB budget, R159), which would also fail CI. Later commits are not covered.
- **Gate on `2e8ce27`** (2026-12-04): `bundleRelease` built (R8), R8 keep check PASS, full suite 1,764 tests 0 failed, `lintDebug` 0 errors; later app commits are not covered. `NUMBER_ONE_PLAN.md` (owner's request): a phased plan with targets and 10 first tasks; advice only.
- **F375, T55 remaining MINORs (T55-07, T55-09, T55-10)** (2026-12-04): Redact text shows how many matches inside longer words stay readable while "Whole words only" is on (default unchanged); a rotation in the review clears the filter-preview memory; the bookmark editor's spill file names its PDF and is refused for another. Full suite on `10e0ea8`: 1,756 tests, 0 failed; `lintDebug` 0 errors. Open: a native-speaker read of `tools_redact_inside_longer_words` in the five Indian languages, and the notice on a phone.
- **CodeQL out of memory, T63b** (2026-12-04, F373, `4fa8c34`): `org.gradle.jvmargs` 4 GB to 6 GB; the CodeQL Java/Kotlin scan had failed at "Autobuild" with OutOfMemoryError. Proof pending on the next CodeQL run.

- **Code-scanning alerts, T63** (2026-12-04, F368, `9b0e40b`): the 10 alerts on `main` checked against the branch; #7, #8, #5, #3 fixed with `CodeScanningFixesTest`; see F368 for the rest. Alerts close on GitHub only after the branch is merged into `main` and CodeQL runs again.

- **CI startup_failure** (2026-12-04): every Android CI run since `89ea65d` ended in `startup_failure` with no jobs. The workflow pinned `checkout@v7`, `setup-java@v6`, `setup-gradle@v6`, `upload-artifact@v7`; changed to `@v4` for all four in `android.yml` (owner's request). Cause not confirmed from the run page; check the next run started. `release-check.yml` has the same pins, untouched.
- **CI push rule** (2026-12-04): `AGENTS.md` now says a push with code must not end with a `[skip ci]` commit. Android CI has not run on the branch since 2026-11-20. `[skip ci]` heads explain many of those pushes but not all: `c799013` (one code commit, no `[skip ci]`) created no run at all, and a paused job would still have left a skipped run. So the workflow is not being started; check Settings › Actions › General (Actions permissions, and whether workflows from this account are allowed). The owner deleted the `CI_PAUSED` variable the same day. Not resolved. **Update 2026-12-04 20:25 UTC (R145):** runs are now created but every one ends with `startup_failure` and no jobs (a manual run on `c213313`, push and pull-request runs on `e3c7a78`, and GitHub's own `github-advanced-security` workflow), so the cause is in the account or repository settings; the owner must read the banner on the failed run.
- **Launch status check** (2026-12-04, docs only, nothing built): the owner confirmed a **new personal Play account**, so the closed test (12 testers, 14 days) is required before production; steps and a tester message are in `docs/playstore-release/LAUNCH_GUIDE.md` section 3a. The privacy policy URL returned 404 at first; the owner then published it and it was verified live the same day (HTTP 200, byte-identical to `docs/privacy-policy/index.html` at `0a4db48`; R103 part 1 done, on-device open still to do). Later the same day the store description's privacy bullet was matched to the policy and policy section 6 gained the locked-folder and QR-history sentences: the owner uploaded the file again and the live page was verified byte-identical to the repo copy at `843daaa`. A cloud session cannot enable GitHub Pages or create a public repository (API refused).
- **Phone checklist** (2026-12-04): `PHONE_CHECKLIST.md` lists the open phone checks for R2, R113, R144 and T52c (F363), mapped to `PHONE_PASS.md` S51 and S67. Docs only.
- **F367, T62b (T55-12)** (2026-12-04, `e84f08f`): the scanner component download lives in a process-wide session, so a recreated activity re-attaches to it (no second request or notice) and the finished download opens the scanner through the new activity. Gates: compile 0 errors, 1,717 tests 0 failed, lint 0 errors. Not tried on a phone.


*Older Completed work entries were moved unchanged to `docs/archive/handoff-history-to-2026-12-04.md` (T85).*

## 3. Unresolved issues
- T94 (2026-12-05): R167b phone run (owner + Mac agent, procedure in the scorecard doc); R183 fixed by T98 (F412), filter rows measured on desktop; the classical detector misses the "page found 95%, corners under 2% on 90%" target on real photos (DocScanner dev 54% under 2%, worst on far shots and handwritten/receipt pages). DocScanner training waits for the author's written permission.

- R168 (F410): OCR numbers need the phone run (`BUILD_AND_TEST.md`, "OCR benchmark (R168)"), then the OCR table in `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md` and `OcrLanguageTiers.measured`; photographed OCR pages still missing; new tier strings need the native read (R19).
- **R182 (F408):** front-camera outline needs a device with no back camera; PHONE_PASS S25c. **Bench stub:** `scripts/scan-bench/stubs/com/example/scanpro/R.kt` needs `scan_quality_not_checked` (T94).
- F401/F402 (T93): the free-space estimate and the PDF text layer at very large sizes are unmeasured on a phone; `PdfDocument` cannot run under Robolectric, so the page-layout step is stood in for in tests.

- **R174-R177 (T92):** brief leads; R174 and R176 are in T91's camera files, and R177 spans T91 and T4.
- **R181 (F398):** U9 sheet header checked in Robolectric only; PHONE_PASS S33b.

- **R180 (F397):** U7 shared title and transitions unmeasured; PHONE_PASS S31a on a release build.

- **R179 (F396):** U6 thumb reach tested in Robolectric only; PHONE_PASS S27a.

- **R178 (F399):** Book page-turn thresholds are untested on a phone; PHONE_PASS S25b.
- **R165 (F395):** U2 auto-capture default and hint need the camera on a phone; PHONE_PASS S25a.

- **R164 (F394):** U5 share in 3 taps tested in Robolectric only; PHONE_PASS S33a.

- **R163 (F393):** U8 empty-state buttons tested in Robolectric only; PHONE_PASS S32a.

- **R162 (F391):** U4+U3 haptic, tick and the asks over three scans need a phone and a Play build; PHONE_PASS S26a.

- **R160 (F379):** U1 camera-first first run tested in Robolectric only; PHONE_PASS S10a on a cleared phone.

- **R106 / F390 (T82):** v2 finder off until real photos: fix the patterned-mat mask candidate (`busy_patterned_mat`, `x_shadow_mat` 12-13% error) and the rejected dark-bordered pages, then fine-tune on the owner's set and re-gate.

- **R159 (T87 device check):** memory of the perspective warp, curved crop and export decode (Android bitmaps) on a phone, PHONE_PASS S28e.
- **F384 (T88, Mac agent and owner):** run `./gradlew :macrobenchmark:connectedBenchmarkReleaseAndroidTest` on the OnePlus and a 3-4 GB phone and fill the table in `BUILD_AND_TEST.md`; build the A/B sheet from the T75 real set and one other app's exports, judge it, record the scores.

- **R158 (T78 device check):** automatic curve flattening measured on synthetic scenes only; PHONE_PASS S28d and real book photos from the T75 set.
- **R157 (F374):** T72 page-likeness gate and hidden-corner recovery tested on synthetic scenes only; phone photos of covers, laptops and a finger over a corner needed.

- **R146 (T71 device check):** focus before the shutter, the burst, the glare hint and the dark-room exposure were only unit-tested; PHONE_PASS S28c, including shutter-to-review under 2 s.
- **Code scanning (F368):** after merging into `main`, check that CodeQL closes #1–#8 and #10; dismiss #10 as a false positive and #9 as "Won't fix" (app lock is a screen lock, not data encryption) if they stay open.

- **F360 (T50) phone check:** the enhanced look and its speed were measured on synthetic scenes on a desktop only; check real dark-room, shadowed and hazy photos and the time per page on the phone. T2 wires the toggle into the ML Kit import; T6 (T52) builds the per-page switch in the review screen.
- **R120 (after launch, owner decision):** "Page N of M" and the Extract/Rotate/Organise output names stay English for 1.0, so Replace page numbers keeps finding the numbers. T40b closed A01, A07 and the header/footer preview.
- **R113 (F341):** the T41 editor changes (Redact areas discard and zoom, Straighten discard, Annotate zoom, Sign stamp fit) were tested under Robolectric only.

- **R112 (T2):** detector retuned to the cloud's scoring with the finder off (pages 50/50, extra 21/21); ID cards 6/9 until the scan mode is passed to the detector (after launch). Bench with `extra noml`.
- **R61, R109 (after F331):** device check owed for the F331 camera, Pen, review and signature changes and for the camera retry (steps in the R61 and R109 rows); R61's items in other screens (viewer, Tools top bar, Home snackbar, `CapturedStrip`) stay open. R25 and R36 need the real-photo set and a phone (T11/T12). R108 is fixed.
- **T1 (2026-12-03):** R107 and the Tools-screen part of R108 fixed (`ba8041e`, `dd7a5d8`); gates 1,491 tests 0 failed, lint 0 errors; R104's device check stays open.
- **R110 (F329):** the R102 speed changes were not measured or tried on a phone (checklist in R110).

- **Deprecation warnings (2026-12-03):** 49 remain: Slider → `SliderState` 17, `rememberModalBottomSheetState` 14, `PasswordVisualTransformation`/`BasicTextField` 13, `ListItem` 4, PDFBox `appendRawCommands` and `Camera2CameraInfo` 3. Each migration needs layout tests and a device check.
- **R99 (F310-F312):** none of this session's work was tried on a phone; the checklist is in `AUDIT_FINDINGS.md` R99. **R100:** Compare PDFs still says "unlock it first" for a protected file instead of asking for its password.
- **R98 (F308):** review paused, its checklist is in the R98 row of `AUDIT_FINDINGS.md` (queued as T3). nothing of F308 tried on a phone or measured: the light theme on a Xiaomi-family phone with dark mode for apps on, Compress/Merge times before and after on a release build, returning to the PDF viewer after other apps, the camera fallback (only on a phone whose camera refuses the full setup; logcat `ScanProCamera`), the header sky between scenes. Follow-up not done: full-screen editors pad only for the status and navigation bars, so a side punch-hole camera can cover their edge controls in landscape.
- **Tools (F290, F291):** none of the review fixes has been tried on a phone with real files: N-up, Split of a form, Merge with bookmarks, Edit PDF text on a Hebrew or Arabic PDF, Office to PDF with text boxes and a picture-heavy deck, Excel dates, Sign PDF after the system closes the app.
- **ML detector (R97):** the training kit is built (F307, `scripts/ml-detector/`); the owner chose Google Colab for training. No usable model yet: it needs the owner's real photos (labelled in Label Studio), a Colab run, then Phase 2 in the app (LiteRT dependency, `NeuralPageFinder` behind a setting). Plan in `ML_DETECTION_PLAN.md`.

*Older Unresolved issues were moved unchanged to `docs/archive/handoff-history-to-2026-12-04.md` (T85); the open ones are rows of the Open table in `AUDIT_FINDINGS.md`.*

## 4. Next steps

The ordered work list is the **Task queue** in `AGENT_COORDINATION.md`; phases and gates are in `RELEASE_PLAN.md`. The items below are background.

- **ML detector (R97):** paused 2026-12-02; full pending list in `ML_PENDING.md`. Owner: photograph and label the real test set (Label Studio on your own computer, setup in `scripts/ml-detector/import_labelstudio.py`), then run `scripts/ml-detector/train_colab.ipynb` on Colab and bring back `page_detector_int8.tflite`, `page_detector.json` and the score table. A later session then does Phase 2 (LiteRT in the app behind a setting).

- **Owner / device agent:** run `SMOOTHNESS_CHECK.md` on a release build and fill its table; file the Play "All files access" declaration using the draft in `PLAY_ALL_FILES_ACCESS.md` (not filed; blocks release).

- **Device checks for F134 to F136 (R44)** and a speaker's read of the new strings. CI is green (run 120).
- **Item 7 (undo history across sessions):** design note written, not built: `UNDO_PERSISTENCE_DESIGN.md`. Needs the owner's answers to its three questions first.

All open work in one list, with a device checklist: `REMAINING_WORK.md`. Its open-items block is written by `python3 -I scripts/remaining-work.py` from the Open table of `AUDIT_FINDINGS.md` (run it after changing that table; `--check` only compares); the other sections are by hand, last reviewed 2026-11-19.

- PDF Tools backlog (password prompts in every tool, file names, page numbers/watermark, sign, PDF to Word, insert pages): `TOOLS_IMPROVEMENTS.md`.
1. **Left over (2026-11-05):** (a 2026-11-05 attempt could not build: `dl.google.com` blocked by the environment's network policy, see `BUILD_AND_TEST.md` Known errors) run the full `:app:testDebugUnitTest` and `:app:lintDebug` (stopped before finishing for
   F65, R36); device pass of the launch animation (R24), page-quality limits on real photos (R25) and the "Scan saved"
   sheet with a receipt, a business card and a letter (R36); native-speaker check of the new strings completed (2026-11-21); the
   competitor leftovers R26-R35.
2. Competitor-comparison leftovers, open as R26 to R35 in `AUDIT_FINDINGS.md`, roughly in value order: fast save from the camera (R26), review shows the finished page with crop on request (R27), Share PDF card with size estimates (R28), Book mode spread split (R29), cropped camera thumbnails with quick delete (R30), one flash button (R31, owner decision), duplicate-aware auto-capture (R32), Quick Settings tile and widget (R33), localised smart titles and a name pattern (R34), tags, sort and recent searches (R35). Already done from the same comparison: F44-F47, F51, F61-F63.
3. Remaining from the owner's Play Store comparison: four more languages (Marathi, Gujarati, Bengali, Punjabi: same brief and `check_translation.py` as F31, then add each to `locales_config.xml` and `AppLocale.SUPPORTED`); P3 done (PowerPoint export dropped at the owner's request).
4. Run on a device or emulator; record results in `BUILD_AND_TEST.md`.
5. Try Office to PDF on a device with a real .docx, .xlsx and a page saved from Chrome (⋮ › Download).
6. **Do this before the other device checks: launch on an Android 12-or-older device or emulator (F33 hotfix), including picking a language; also F37 (Scan shortcut before choosing a language, reopen from Recents after sharing a PDF, rotate on Android 12+).** Then device-check F32 with real codes: a Wi-Fi QR (Connect on Android 11+, password copy below), a UPI QR (opens UPI apps), an event/ticket QR, a screenshot from the gallery. Then F31: first launch language picker (pick Hindi, Tamil, Telugu; Android 12 and 13+), Settings > App language, the pen (colours, widths, move in Edit mark-up), lock a folder (hidden from All/Recent/search, unlock prompt, re-locks 30 s after leaving), and have native speakers read the translations. Then F30 on the owner's phone: scanner chrome (zoom, torch, mode strip, Auto/count pill), the Adjust page screen (handles, sliders, Save page), the Document tabs, per-page sheet and Export sheet; then F29 (rating sheet after the first scan: stars, emoji, both buttons) and F28 (every screen changed) and F24–F26 on the owner's phone: document screen sheets and pager, opening from Recent, ID card capture crop, Auto Clean on real documents, signature placement; and F24 (three-button navigation, large display size): launch animation, bottom bar, tool sheet, review screen.
7. Device-check F21/F22: tap Stop on an edit (no "interrupted" message after restart), rapid filter taps keep order, HEIC pick message.
8. Device-check the backup warning (F19) on a redacted document and in Settings > Back up all.
9. Device-test "Unsaved scans": force an import failure, check the banner, notification tap, Save again, Share photos, Discard.
10. Device-test the edit journal: queue several edits behind a long OCR, force-stop the app, reopen, check they run and that the interrupted one is reported.
11. Compose UI tests on an emulator in CI; extend `ScreenScreenshotTest` to Tools, PDF viewer and dialogs, and add golden comparison.
12. Device-test targetSdk 37 on Android 17 (R2).

## 5. Rules carried over from the owner's audit brief

- Inspect before changing; never claim a test passed without running it.
- No network services, analytics, accounts, FCM or tracking. Notifications are local only.
- Never silently delete user data; don't weaken security for convenience; don't remove features without a reason.
- Document architectural, destructive-migration, feature-removal and security-sensitive changes before making them.
- Don't expose signing credentials.
- Push only to `claude/awesome-clarke-ussjo3`, even if the session was assigned another branch (see `CLAUDE.md`); don't open a pull request unless asked.

## 6. Session environment notes

These live outside the repo; a new cloud container won't have them.

- 2026-12-02 (F310 session): fresh container without an SDK; installed the same way (cmdline-tools 16111833, `platforms;android-37.0`, `build-tools;36.0.0`, platform-tools) at `/opt/android-sdk`; `local.properties` points there; the Maven Central mirror init script was recreated (429 again). `dl.google.com` was reachable.
- 2026-12-02 (F308 session): fresh container without the SDK again; installed with cmdline-tools 16111833 (`platforms;android-37.0`, `build-tools;36.0.0`, platform-tools) after the owner approved accepting the licences in this session; Maven Central gave 429 on the first compile, fixed with the mirror init script in `~/.gradle/init.d/`.
- 2026-11-19 (F219 session): a fresh container again had no SDK; installed the same way (cmdline-tools 16111833, `platforms;android-37.0`, `build-tools;36.0.0`, platform-tools, licences accepted as before) and the Maven Central mirror init script recreated after a 429 on the first build.
- 2026-11-19: SDK installed again the same way (cmdline-tools 16111833, `platforms;android-37.0`, `build-tools;36.0.0`); Maven Central returned 429 on the first lint run, fixed with the mirror init script. Do not pass `--offline` on a fresh container: the Android Gradle Plugin is then "not found".
- 2026-11-17: SDK reinstalled at `/opt/android-sdk` with `sdkmanager` (cmdline-tools 16111833, `platforms;android-37.0`, `build-tools;36.0.0`, platform-tools); licences accepted at the owner's request that day. Run unit tests and `bundleRelease` as separate Gradle runs with `--max-workers=1` (one combined run ran out of memory in R8).
- Android SDK was installed at `/opt/android-sdk` (cmdline-tools 16111833, build-tools 37.0.0, platform `android-37.0`; the newer SDK manager names platform 37 `platforms;android-37.0`), licences accepted at the owner's request on 2026-11-01. `local.properties` (gitignored) points at it.
- Maven Central returned HTTP 429, so `~/.gradle/init.d/central-mirror.gradle` routed it to Google's Maven Central mirror.
  Recreate it if dependency downloads fail with 429; see `BUILD_AND_TEST.md`.
