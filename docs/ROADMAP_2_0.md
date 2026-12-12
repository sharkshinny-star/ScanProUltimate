# ScanPro roadmap after launch: 1.1, 1.2, 2.0 (coordinator, 2026-12-05)

Open items today (`REMAINING_WORK.md`): P0 1 (R103, owner's Play Console forms), P1 22 (nearly all phone checks of
work verified only by unit tests), P2 42, P3 33. Bugs first: any P0/P1 found on the phone or in Play vitals jumps the queue.

## 1.1 (weeks 1-2 after launch): prove it on phones, close the backlog
1. Phone pass on the release build (AS-1 to AS-8); every BUG-n fixed by priority; burn down the 22 P1 device checks.
2. Already built today, ships in 1.1 after device checks: invisible positioned PDF text (F418), HD switch rule (F419),
   low-confidence "Check the page edges" (F420), R189 shutter taps, R190 landscape hint.
3. All files access update with the Play declaration and video (owner decision); off again if rejected.
4. Phone numbers into the scorecard: speed (AS-2), OCR CER per script (F410), competitors (AS-6); fix the worst speed number.
5. Native read of non-English strings: done (owner confirmed 2026-12-04); a new read is needed only for strings added since.

## 1.2 (weeks 3-4): scan quality to target
1. Gated hybrid page finder (classical + licence-clean learned finder, T106); target 90% under 2% on real photos;
   GPU only if the phone measurement needs it. Needs about 30 more owner photos.
2. Curved pages: improve `CurvedPage.kt` (manual first, automatic if measured), scoring for bent pages.
3. Capture guidance: glare, shadow, blur, exposure, "move closer"; steadier outline; optional spoken/haptic mode and
   volume-key shutter.
4. UI/UX audit (all screens: small phones, dark, 200% font, RTL, TalkBack, 48 dp) and tools reliability pass
   (large, encrypted, corrupt, 500-page inputs).
5. True high-resolution capture on phones whose 50 MP mode is maximum-resolution only (Camera2 path), if the owner wants it.

## 2.0 (weeks 5-8): the differentiators
1. Fully offline text recognition without Google services: PaddleOCR detection + Latin + Devanagari bundled (owner
   decision A), ML Kit kept as Fast mode; optional language packs later (decision B). Engine-independent OCR model.
2. OCR review screen: word boxes on the page, confidence highlight, word-level correction keeping geometry, region re-read.
3. Glare and bleed-through removal (R150); adaptive OCR resolution and deskew.
4. Exports: Office formats where useful (R156), streaming export for very large documents, automatic export to a chosen folder.
5. Document intelligence on structured text (invoices, receipts, dates, totals) with evidence links; batch OCR in the background.
6. Engineering quality (R173), licence inventory kept current, performance budget checks in CI when CI is back on.
   Code layout audit and tidy-up plan for after 1.0: `docs/CODE_STRUCTURE_AUDIT_2026-12-05.md`.

Gates for every release: full unit suite and lint green, scan-bench no regression, independent review, phone smoke test,
scorecard updated with measured numbers only.

---

# Plans of action (added 2026-12-05, T116)

Self-contained: an agent with no other context can start any item from here. Read `CLAUDE.md` and `AGENT_HANDOFF.md`
first. Rows named R* are in `AUDIT_FINDINGS.md`; how to fix or close each open row is in `docs/OPEN_ISSUES_GUIDE.md`;
everything switched off until launch is in `docs/AFTER_LAUNCH_CHECKLIST.md`.

**Counts correction:** the intro above says P2 42 / P3 33. `AUDIT_FINDINGS.md` "Open" held P0 1, P1 22, P2 41, P3 30
on 2026-12-05 and P0 1, P1 22, P2 43, P3 31 (97 open items) on 2026-12-06; recount with `python3 -I scripts/remaining-work.py`.

**Models:** Haiku = docs and row bookkeeping; Sonnet = normal code with a test; Opus = detector, OCR engine, curved
pages, anything judged on photos or licences. **Who** is "Cloud" (no phone), "Mac" (agent with the OnePlus, see
`docs/agents/ANDROID_STUDIO_TASKS.md`), or "Owner".

**Scorecard** = `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md`, section "Scorecard (R166, live)". Only measured values go
in; a desktop number is never a phone claim; unmeasured cells stay "—". Bench = `scripts/scan-bench` (results in
`scripts/scan-bench/results/`).

**Which build is 1.0:** the owner's candidate is `80b12bc0` (`AGENT_COORDINATION.md:706`). F418, F419, F420, F422 were
built after it; they ship in 1.1 once phone checks R191/F419, R192, R190 pass. Note: `app/build.gradle.kts` still says
`versionName "4.2.0"`, `versionCode 7` (checked); the "1.0/1.1" names here are roadmap labels. Version numbering is an owner decision
(see the after-launch checklist).

## Dependencies between items (read before ordering work)
- Everything in 1.1 starts with the **phone pass** (AS-1, AS-9, AS-5). Phone bugs outrank every roadmap item.
- 1.1.2 (measured numbers) needs the phone pass done, otherwise the numbers come from an unchecked build.
- 1.2.1 (gated hybrid) needs **owner photos** and the R106/R97 data plan; 1.2.2 (curved pages) needs real book photos (R148, R150).
- 2.0.1 (offline OCR) needs the owner's size and licence decision, a provider interface, and the NCNN runtime
  (`docs/MAKEACOPY_REUSE_GUIDE.md`); 2.0.2 (OCR review) needs 2.0.1's word geometry; 2.0.5 (batch OCR) needs 2.0.2.
- Exports (2.0.4) need the invisible PDF text layer (F418) checked on the phone first.
- CI-based budget checks (2.0.6) need CI back on (R145, owner).

## 1.1: prove it on phones, close the backlog

**1.1.1 Phone pass, then fix every BUG-n.** Who: Mac, then Cloud Sonnet.
Steps: (1) build with `bash scripts/phone-release.sh --serial dc6b0551`; (2) AS-1, then AS-9 (22 P1 rows), then AS-5
(`PHONE_PASS.md`); (3) each failure becomes `BUG-n` under its task; (4) Cloud fixes by priority with a regression test;
(5) close rows per the guide. Gates: full unit suite and lint green, release build and bundle once before push.
Measured by: rows moved to Fixed; counts in `REMAINING_WORK.md` fall. Owner: Clear-data yes (stop rule 7), a second phone
for R98 (Xiaomi family) and an Android 17 device for R2.

**1.1.2 Already-built features ship after phone checks** (F418 invisible PDF text, F419 HD rule, F420 check-edges, F422 hint
pill, R189 tap check). Who: Mac checks, Cloud fixes. Steps: for F418 open an exported PDF in three readers (Adobe, Chrome,
Google Drive) and search a word, select text, confirm the page looks unchanged; for F419 AS-7 (HD chip visible on the
OnePlus; its normal size map tops at 4096x3072, the 50 MP mode is maximum-resolution only); F420 = R192; F422 = R190.
Files: `imaging/PdfExporter.kt`, `imaging/InvisiblePdfTextLayer.kt`, `scanner/CaptureSizes.kt`, `scanner/CropConfidence.kt`,
`scanner/ui/CameraScannerScreen.kt`. Model: Sonnet. Scorecard: PDF text-search row and the "10-page export" row.

**1.1.3 All files access.** Who: Owner (Play Console), Cloud (build flag). Steps in `docs/AFTER_LAUNCH_CHECKLIST.md`.
Depends on: Play approval; revert to `-Pscanpro.allFilesAccess=false` if rejected. Not in the scorecard.

**1.1.4 Phone numbers into the scorecard.** Who: Mac (AS-2 speed R167b, `OcrAccuracyBenchmarkTest` R168, AS-6 competitors R171),
Cloud Haiku pastes results. Steps: follow "R167b phone procedure" in the scorecard file and `BUILD_AND_TEST.md` "OCR benchmark (R168)";
fix the worst speed number first. Measured by: the scorecard rows for cold start, camera ready, frame analysis p95, CER per
script, competitor table go from "not run" to VERIFIED. Owner: photographed pages with typed truth, the printed
documents for AS-6, installs the competitor apps.

**1.1.5 Native read of translations.** Done: the owner confirmed the hi, kn, ml, ta, te review (2026-12-04, again 2026-12-05); R95 (6) is struck. Only strings added later need a new read.

## 1.2: scan quality to target

**1.2.1 Real-photo accuracy plan** (the five steps; one release may take only some):
1. **Gated hybrid with screen/object guard.** Evidence: `scripts/scan-bench/results/t106-summary.txt` (licence-clean finder
   trained on 20,000 synthetic scenes with 1,086 CC0 backgrounds; rule: run the finder only where the classical outline is
   missing or unusable). DocScanner val 112: classical 93 under 2%, hybrid 97; owner-test 14: classical 5, hybrid 5; one no-page
   crop (a tablet showing a page). So it was **not shipped**. Work: add a screen/object guard (reject outlines that are a lit
   screen, laptop, phone, notebook cover: extend `scanner/PageLikeness.kt` and the no-page set), re-measure on val and
   owner-test, and ship only if val and owner-test both beat classical with zero no-page crops. Files:
   `scanner/DocumentMlScorer.kt` (`IS_TRAINED`), `DocumentSegmenter.kt`, `DocumentEdgeDetector.kt`,
   `scripts/ml-detector/`. Model: Opus. Gate: scan-bench no regression; phone latency measured (finder alone 0.97 ms on desktop CPU only).
   Scorecard: "Page found / corner error" rows. Owner: about 30 more photos (including tablets and laptops showing pages).
   Real-photo training data that a paid app may use: `docs/TRAINING_DATA_SOURCES.md` (T119: SmartDoc 2015 Ch. 1 and CORD v2,
   both CC BY 4.0; all other sets need written permission).
2. **Full-resolution corner refinement.** Refine corners on the full-size photo after the 900 px detection (snap to the
   strongest edge within a small window, as the MakeACopy `EdgeSnapCornerRefiner` idea; see the reuse guide). Files:
   `scanner/DocumentEdgeDetector.kt`, `imaging/ImageProcessor.kt`. Model: Opus. Gate: median corner error on val falls
   (now 0.39 percent classical) and nothing regresses. Scorecard: median corner error.
3. **Curved-page scoring.** Add a bent-page score to scan-bench (straightness of text lines before and after `CurvedPage.kt`),
   then automatic detection. Files: `imaging/CurvedPage.kt`, `imaging/CurveDetector.kt`, `scripts/scan-bench/`. Model: Opus.
   Owner: real book and bent receipt photos (R158, R148, R172).
4. **Training on owner photos, or on DocScanner, only with written permission.** DocScanner's public licence is CC BY-NC 4.0; the
   owner says the author agreed privately, but the manifest keeps every row `training_allowed=no` until written permission
   exists (`scripts/scan-bench/datasets/manifest.csv`, `AGENT_COORDINATION.md:346,429`). UVDoc-trained weights stay out of
   releases while its DTD backgrounds are unresolved (T103). Owner photos are held out as owner-test until the owner agrees to train on them
   (train on a split by capture time). Who: Owner (permission, photos), Cloud Opus.
5. **Low-light receipts.** Receipts in poor light were the main val failures (F414). Work: exposure/torch hint, receipt-specific
   candidate scoring, test on a dim-receipt set. Files: `scanner/CaptureAssist.kt`, `scanner/DocumentEdgeDetector.kt`. Model: Opus.
   Owner: 20 dim receipt photos. Scorecard: receipts IoU (classical 0.746 before the hybrid on val).

**1.2.3 Capture guidance** (glare, shadow, blur, exposure, move closer, optional spoken or haptic mode, volume-key shutter; R149
best-frame pick). Who: Cloud Sonnet, Mac checks. Files: `scanner/CaptureAssist.kt`, `scanner/ui/CameraScannerScreen.kt`.
Gate: layout test for any new pill (CLAUDE.md ground rule); phone check of shutter delay under 1.0 s.

**1.2.4 UI/UX audit and tools reliability pass** (small phones, dark, 200% font, RTL, TalkBack, 48 dp; 500-page, encrypted,
corrupt PDFs). Who: Cloud Sonnet + Mac. Depends on R132's PHONE_PASS S69. Scorecard: accessibility rows.

**1.2.5 True 50 MP capture through Camera2.** See "What still needs planning". Owner decides whether it is wanted.

## 2.0: the differentiators

**2.0.1 Fully offline OCR without Google services.** Plan: provider interface (ML Kit stays as Fast mode), NCNN runtime, PaddleOCR
detection + Latin + Devanagari bundled (owner decision), model registry with checksums. Full steps, licences and
paths in `docs/MAKEACOPY_REUSE_GUIDE.md`. Files: new `ocr/` provider code, `app/src/main/cpp/`, `OcrLanguageTiers`.
Model: Opus. Gates: compile at minSdk 24, lint, `OcrAccuracyBenchmarkTest` CER vs ML Kit on the same pages, app size
measured. Scorecard: OCR CER and latency per script. Owner: parked until after 1.0, old plan first; photographed pages.
**2.0.2 OCR review screen** (word boxes, confidence highlight, word correction keeping geometry, region re-read). Depends on 2.0.1.
Compose, rewrite not copy. Model: Sonnet. Gates: layout test, TalkBack text list.
**2.0.3 Glare and show-through removal (R150).** Files: `imaging/AutoEnhance.kt`. Opus. Gate: `scan-bench enhance` score improves
(glare band scene exists); off by default otherwise. Scorecard: enhance rows (blown/crushed, text contrast).
**2.0.4 Exports:** Office formats (R156, only if a need shows), streaming export for very large documents, automatic export to a
chosen folder (off by default). Depends on F418 checked. Sonnet.
**2.0.5 Document intelligence and batch OCR** (invoices, receipts, dates, totals with evidence links; WorkManager batch). Depends on 2.0.2. Sonnet/Opus.
**2.0.6 Engineering quality (R173), licence inventory, CI budget checks.** Depends on R145 (owner). Sonnet.

Gates for every release: full unit suite and lint green, scan-bench no regression, independent review, phone smoke test,
scorecard updated with measured numbers only.

## What still needs planning (open design questions)

1. **Learned page finder data plan.** `docs/ml/ML_PENDING.md` lists the owner's job: about 2,000 scenes on two phones (pages 700,
   receipts 150, open books 300, cards 200, no document 450), labelled in Label Studio, then `train_colab.ipynb`. Results so far:
   T95 (`t95-summary.txt`, DocScanner folds), T103 (`t103-summary.txt`: UVDoc fine-tune, owner-test <2% 5 to 9, but val 93 to 85 and a no-page crop; do not ship; DTD licence flag),
   T106 (`t106-summary.txt`: licence-clean, hybrid val 97/112, owner-test 5/14). Open: how many photos make the hybrid beat classical on
   owner-test; how to treat Colab (photos go to the owner's own Drive; `docs/ml/ML_DETECTION_PLAN.md` wording needs correcting, R141);
   the screen/object guard; phone latency; written DocScanner permission.
2. **True 50 MP capture via Camera2.** On the OnePlus CPH2569 the camera lists max 4096x3072 in the normal size map; 50 MP lives in the
   maximum-resolution map, which CameraX cannot bind (F419 note on R191). Questions: Camera2 interop or a second capture path; memory
   at 50 MP (R159); time to save; does a scan need it at all (OCR downsamples to 2,400 px); fallback on phones without it. Needs a phone spike and the owner's yes.
3. **Offline OCR engine choice and size.** PaddleOCR (NCNN) vs keeping ML Kit vs Tesseract for south-Indian scripts. Bytes in `docs/OCR_MODEL_MANIFEST.md`
   (bundle det 4,709,386 + Latin 7,971,450 + Devanagari 7,841,072 = 20,521,908 B; NCNN lib 2-4 MB estimated, not built). Unresolved: v6 small retry pass (20 MB) bundle or drop; angle handling (no classifier shipped); int8 or fp16 conversion; whether Kannada, Malayalam, Tamil, Telugu (no Paddle model in scope) get a licensed model (R155).
4. **Language packs via Play Asset Delivery.** From general knowledge, unverified: needs an app bundle and the Play asset-pack library, works on API 21+; the
   sideload APK has no Play, so packs there are bundled or absent; must meet "explicit, checksum-verified, no user data". Owner call; check Play docs first.
5. **Curved-page automation.** Manual Coons-patch geometry exists in `CurvedPage.kt`; automatic needs text-line or boundary estimation, a score, and real photos (R148, R172).
6. **Competitor benchmark.** Protocol and kit done (`docs/COMPETITOR_BENCHMARK.md`); owner and phone needed (AS-6). Open: which documents, who prints them.
7. **CI re-enable (R145).** Owner reads the failed-run banner (billing, Actions disabled, or action not allowed). Until then `docs/release/RELEASE_PLAN.md` clean-room check.
8. **Device matrix (R131).** Which phones (Android 12 to 16, 4 to 6 GB, minSdk 24, a Xiaomi-family phone, Android 17); Firebase Test Lab or the Play pre-launch report as an option. Owner decides.
