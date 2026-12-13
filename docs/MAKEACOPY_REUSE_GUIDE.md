# MakeACopy reuse guide (written 2026-12-05, T116)

Self-contained. Nothing from MakeACopy is in ScanPro's code yet (checked: no `ncnn`/`paddle`/`docquad` under
`app/src/main`; `docs/UPSTREAM_PROVENANCE.md` says "Nothing is imported yet").

- **Upstream:** MakeACopy, https://github.com/egdels/makeacopy, **Apache 2.0**, NOTICE file present.
  **Pinned commit `76fb11245b4ae985cad762e285de0934eb2269b8`** (2026-12-03, release notes 4.11.0). Never track `main`.
- **NCNN submodule** `external/ncnn`: rev `7e36d25cb153092ba87a60530455c7376fedf452` (tag 20261020), BSD-3 (Tencent). Nested: glslang `780b6a209132dc74e99458f62ebe5fa7e57c41cf`, pybind11 `d03662f0984f652b60e7ddce53d3868002275197` (not used on Android).
- Source root upstream: `app/src/main/`. Upstream: Java, minSdk 29, targetSdk 36, NDK 28.0.13004108, CPU-only NCNN, no OpenCV/Tesseract/ONNX Runtime any more, no Git LFS.
- **ScanPro:** Kotlin + Compose, **minSdk 24 (must not be raised)**, keeps its own OpenCV.
- Sources of this guide (read them for detail): `docs/MAKEACOPY_INTEGRATION_REPORT.md` (Phase 1 audit),
  `docs/MASTER_TASK_MAKEACOPY.md` (12-phase brief and non-negotiables), `docs/UPSTREAM_PROVENANCE.md` (per-path table),
  `docs/OCR_MODEL_MANIFEST.md` (every model file with bytes and SHA-256), `docs/external/ScanPro_WorldClass.py` (README text
  inside it; a candidate pack, "not a patch against the current tip").
  Paths below come from the report and were not re-checked against upstream in this session (marked **upstream, unverified here**).

## Owner decisions (2026-12-05)
- **No size limit** (the old 40 MB sideload limit is dropped). Play's per-ABI limit still applies to the bundle; measure.
- **PaddleOCR Latin + Devanagari bundled** (plus detection). ML Kit stays for Chinese/Japanese/Korean and as Fast mode.
- **No** Arabic, Persian, Russian (East Slavic/Cyrillic), Thai or Greek PaddleOCR.
- Optional Play asset packs for other languages **possibly later** (unverified delivery questions: `docs/ROADMAP_2_0.md`).
- **Integration is parked until after 1.0; the old plan goes first.** `T103` dropped the DocQuadNet benchmark for this reason.

## Licence rules when copying code (checklist, every file)
1. Confirm the file is Apache 2.0 or BSD at the pinned commit (not a later one). Check the file header and `NOTICE`.
2. Copy **only** what the table below says is usable. Models/datasets with unclear terms stay out of release builds.
3. Keep the upstream copyright and licence header at the top of every copied or adapted file.
4. Mark every modified file ("Modified by ScanPro, date: ...") and say what changed.
5. Add the upstream NOTICE text for used parts to `THIRD_PARTY_NOTICES.md` and the in-app licence catalogue
   (`app/src/main/assets/third_party/licence_catalog.json`, built by `tools/licence-catalog.p*`; see F417).
6. Fill the row in `docs/UPSTREAM_PROVENANCE.md`: repo, commit, source path, destination path, copyright, licence, version, SHA-256, our modifications.
7. Models: record bytes and SHA-256 in `docs/OCR_MODEL_MANIFEST.md`; verify the checksum at build time and again before load.
8. Attribution owed for datasets (UVDoc CC BY 4.0, SmartDoc) if weights trained on them ship.
9. Do not import MakeACopy's UI, branding, strings or assets. Re-write View code in Compose.
10. Never copy anything because a comment or readme says it is fine; read the licence file. If unsure, leave it out and ask the owner.
11. No fake confidence: per-word confidence stays nullable; never invent it from a line score.
12. Compile at minSdk 24 and run lint before pushing; a second session reviews licence and code.

## Per feature

### 1. PaddleOCR + NCNN offline OCR
- **What:** on-device text detection and recognition without Google services. NCNN runs PP-OCRv5 mobile detection and per-script recognition.
- **Upstream paths (unverified here):** NCNN: `cpp/ncnn_jni.cpp`, `cpp/CMakeLists.txt`, `cpp/ncnn_config.cmake`, `scripts/build_ncnn_android.sh`, `java/.../ml/ncnn/NcnnNet.java`. Paddle: `utils/ocr/paddle/{PaddleDetRunner,DbPostProcessor,PaddleQuadCropper,Letterbox,Quad,LineSplitter,WordSplitter,PaddleRecRunner,CtcDecoder,RecDictLoader,PaddleAssets,PaddleLanguageRouter,PaddleResultBuilder,PaddleOcrEngine}.java`; reading order `utils/ocr/{BidiWordOrder,LineGrouping,MultiColumnLayoutPolicy,VerticalTextLayoutPolicy,OCRPostProcessor}.java`. Models: `assets/paddleocr/v5/`.
- **Licence:** code Apache 2.0 **usable**. NCNN BSD-3 **usable**. PP-OCRv5 models and dictionaries Apache 2.0 (PaddlePaddle Authors) **usable but only upstream's claim**: confirm per model against the PaddleOCR repo before release. PP-OCRv6 small rec: **not verified** (model card not read).
- **Size (bundled set, exact bytes from `docs/OCR_MODEL_MANIFEST.md`):** detection 4,709,386; Latin 7,971,450; Devanagari 7,841,072; total 20,521,908 B (19.57 MiB). NCNN lib per ABI 2-4 MiB **estimate, not built**. v5 CJK 15.8 MB and v6 small 20.2 MB not bundled.
- **ScanPro today:** ML Kit via `imaging/OcrEngine.kt` (Latin, Devanagari, Chinese, Japanese, Korean) and `imaging/PdfOcrEngine.kt`; tiers in `OcrLanguageTiers`. Status: working; no Kannada, Malayalam, Tamil, Telugu (R155); measured numbers pending (R168).
- **Integrate:** (1) provider interface and structured result (token id, polygon, nullable confidence, engine, model version, page revision) with ML Kit as one provider; (2) NCNN: copy `ncnn_jni.cpp`, CMake and `build_ncnn_android.sh` into `app/src/main/cpp/` and `scripts/`, repackage the JNI names, write a Kotlin `NcnnNet` adapter, build arm64-v8a first, measure the library size, check 16 KB page alignment, add R8 rules; (3) Paddle: port runners, DB post-processing, CTC decoder, router; read `PaddleResultBuilder` (1,694 lines, riskiest) for confidence but do not copy its per-word guesses; (4) model registry with SHA-256 check; (5) modes Fast (ML Kit), Balanced, Best, Automatic, Fully offline, and clear failure kinds; (6) tests: unit for CTC/DB post-processing with fixed tensors, `OcrAccuracyBenchmarkTest` CER vs ML Kit on the same pages, lint at minSdk 24; (7) provenance rows and NOTICE (checklist above). Model: Opus.
- **Open:** no text-angle classifier upstream; v6 retry pass bundle-or-drop (owner); async-OCR overwrite and stale-OCR gaps listed as R184/R185/R186 in the Phase 1 report (**the row IDs in that report were provisional; the real R184 is the R8 rule, so check `AUDIT_FINDINGS.md` before citing**).

### 2. DocQuadNet page corners
- **What:** a 256 px neural corner detector (`assets/docquad/docquadnet256_trained_opset17.ncnn.{param,bin}`, 13,289,122 B, 12.67 MiB) with `ml/docquad/*` and `ml/corners/{DocQuadDetector,OneEuroCornerSmoother,EdgeSnapCornerRefiner,...}.java`.
- **Licence: BLOCKED for release.** Author-owned Apache 2.0 weights, but trained on UVDoc (CC BY 4.0, attribution needed), SmartDoc 2015 (upstream says CC BY 4.0, not verified) and **DTD backgrounds (Describable Textures Dataset, research use only)**. Unclear for commercial redistribution. Unblock by: asking the upstream author in writing, or retraining without DTD, or keeping it out of release builds. Same flag blocks **UVDoc-trained weights** (T103).
- **ScanPro today:** classical detector (`scanner/DocumentEdgeDetector.kt`); own learned finder off (`IS_TRAINED=false`, R106); licence-clean retrain and gated hybrid measured (T106) but not shipped.
- **Integrate (only after the licence is cleared):** hybrid with OpenCV, upstream's quad validation, One-Euro smoothing with resets, measure on `scripts/scan-bench` (DocScanner val, owner-test, synthetic) before shipping, no regression of the gates. Cheaper reusable parts now: **One-Euro smoother and edge-snap refinement as ideas** (Apache code, no weights) for `docs/ROADMAP_2_0.md` 1.2.1 step 2. Model: Opus.

### 3. Invisible PDF text (GlyphlessFont)
- **What:** render-mode-3 text positioned on each word, with an empty-glyph font and ToUnicode maps, so scanned PDFs are searchable. Upstream: `utils/export/{PdfWriter,GlyphlessFont,PdfTextLayer,PdfTextUtils,PdfVerticalTextUtils}.java`.
- **Licence:** Apache 2.0 **usable**, but not needed: ScanPro wrote its own.
- **ScanPro today:** `imaging/InvisiblePdfTextLayer.kt` and `imaging/PdfTextGeometry.kt` (F418, adapted from the candidate in `docs/external/ScanPro_WorldClass.py`, which states it has no dependency on MakeACopy source and bundles no MakeACopy font). Status: JVM-tested, **not phone-checked**; after the 1.0 candidate `80b12bc0`, ships in 1.1.
- **Integrate/compare:** nothing to copy. Use `GlyphlessFont.java` and `PdfWriter.java` only to compare behaviour (ToUnicode for Indic, CJK, combining marks, bidi, surrogate pairs); verify text extraction in several readers. If anything is copied, follow the checklist.

### 4. OCR review and word correction
- **What:** zoomable page with word boxes, confidence highlight, word edits keeping geometry, region re-recognition. Upstream `ui/ocr/review/**` (e.g. `OcrReviewFragment` 2,172 lines, `OcrTextEdit`, `OcrDoc*`, `OcrJsonStore`).
- **Licence:** Apache 2.0, but View-based: **ideas only, rewrite in Compose, no copy** (provenance row says so).
- **ScanPro today:** OCR words kept on pages (`ocrWords`); manual correction sets text with `ocrEdited=true` and **loses geometry** (Phase 1 report: `PageEditor.kt:310`); no review screen yet.
- **Integrate:** after item 1: Compose screen with polygons, tap word, next uncertain, undo/redo, region re-read, TalkBack text list; saves tokens, text, FTS, PDF stale marker. Fix the geometry loss first. Model: Sonnet. Test: layout test (pattern `FilesTopBarLayoutTest`) plus correction unit tests.

### 5. Curved-page correction
- **What:** upstream has a **manual mesh** only: `utils/image/{DewarpModel,DewarpState}.java`; no ML dewarp model.
- **Licence:** Apache 2.0 **usable**. Models trained on UVDoc-derived data are blocked (DTD backgrounds); upstream ships none.
- **ScanPro today:** `imaging/CurvedPage.kt` (manual Coons-patch geometry) and `imaging/CurveDetector.kt`; automatic flattening not built (R148, R172).
- **Integrate:** compare meshes only; build automatic text-line flattening in ScanPro, scored in scan-bench. Owner photos needed. Model: Opus.

### 6. Accessibility capture mode
- **What:** upstream `framing/A11yStateMachine` guides a blind user to frame a page (spoken/haptic).
- **Licence:** Apache 2.0 usable (path **upstream, unverified here**; read before use).
- **ScanPro today:** no equivalent state machine; capture guidance and TalkBack pass are R132; spoken/haptic mode is in the 1.2 plan.
- **Integrate:** adapt the idea into `scanner/CaptureAssist.kt` behind a Settings option; test the state transitions; TalkBack phone check (AS-5). Model: Sonnet.

### 7. Inbox / automatic export
- **What:** `InboxExporter` and settings export finished scans to a chosen folder.
- **Licence:** Apache 2.0 usable.
- **ScanPro today:** scheduled encrypted backup to a chosen folder (F387, `backup/`, `feature/settings/ScheduledBackupSection.kt`, R152 phone check open). No automatic export of PDFs.
- **Integrate:** SAF folder picker (no INTERNET, no account), off by default, atomic writes, privacy-policy and Data-safety text updated. Model: Sonnet.

### 8. Batch OCR
- **What:** upstream `jobs/{OcrBatchController,OcrBackgroundJobs}` run OCR for many pages in the background.
- **Licence:** Apache 2.0 usable.
- **ScanPro today:** WorkManager is used (`work/`, backup); batch OCR not built. "Re-read text" exists as a foreground task.
- **Integrate:** after item 1 and the page-revision guard (so a stale result never overwrites an edit): WorkManager with recovery and revision checks, cancellation rethrown. Model: Sonnet/Opus.

### 9. Training pipeline ideas
- **What:** upstream `training/` scripts for DocQuadNet (not run by us). 
- **Licence:** check each script; datasets are the blocker (DTD).
- **ScanPro today:** its own kit `scripts/ml-detector/` and `scripts/scan-bench/`, trained on licence-clean synthetic scenes with 1,086 CC0 backgrounds (T106, `scripts/scan-bench/results/t106-backgrounds.txt`).
- **Use:** read for loss and augmentation ideas only; never take weights or data. Owner photos held out as owner-test.

## Order if the owner un-parks it
1. Provider interface (ML Kit as provider). 2. NCNN runtime. 3. PaddleOCR Latin + Devanagari. 4. OCR review in Compose. 5. Batch OCR and auto export. 6. Corner refinement ideas. DocQuadNet only after written licence clearance.
