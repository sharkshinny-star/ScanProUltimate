# MakeACopy integration: Phase 1 report (T102, 2026-12-05)

Docs only. Upstream was cloned to the scratchpad, read only; no upstream build, script or binary was run.
Pinned: MakeACopy `76fb11245b4ae985cad762e285de0934eb2269b8` (2026-12-03, 4.11.0). NCNN submodule `7e36d25cb153092ba87a60530455c7376fedf452` (tag 20261020),
nested glslang `780b6a209132dc74e99458f62ebe5fa7e57c41cf`, pybind11 `d03662f0984f652b60e7ddce53d3868002275197`.
Git LFS: not used (`git lfs ls-files` empty); models are real binaries, SHA-256 in `OCR_MODEL_MANIFEST.md`.
Upstream has **no OpenCV, Tesseract or ONNX Runtime any more** (NOTICE items 1, 3-6); runtime is NCNN only, CPU, static link, 4 ABIs by default. minSdk 29, compileSdk/targetSdk 36, NDK 28.0.13004108.

## Source map (all under `app/src/main/`)
- NCNN: `cpp/ncnn_jni.cpp` (165 lines), `cpp/CMakeLists.txt`, `cpp/ncnn_config.cmake` (reduced layer set), `scripts/build_ncnn_android.sh`, `java/de/schliweb/makeacopy/ml/ncnn/NcnnNet.java` (175).
- PaddleOCR (`utils/ocr/paddle/`): detection `PaddleDetRunner`, `Letterbox`; DB post-processing and polygons `DbPostProcessor`, `Quad`; crop/rectify `PaddleQuadCropper`; recognition `PaddleRecRunner` (653), CTC `CtcDecoder`, dictionaries `RecDictLoader`, `PaddleAssets`; model selection `PaddleLanguageRouter`; line/word splitting `LineSplitter`, `WordSplitter`; confidence, v6 retry (`V6_CHECK_BELOW`), word correction `PaddleResultBuilder` (1,694, largest and riskiest) plus `utils/ocr/OCRPostProcessor`; reading order and bidi `utils/ocr/{LineGrouping,BidiWordOrder,MultiColumnLayoutPolicy,VerticalTextLayoutPolicy}`, `ui/ocr/review/model/OcrDocReadingOrder`. **No text-angle classifier class or model was found**; orientation handling is not a separate stage (to verify in Phase 5).
- DocQuadNet (`ml/docquad/`): `DocQuadRunner` inference, `DocQuadLetterbox`, `DocQuadPostprocessor` (1,113: corner decoding, mask agreement, validation), `DocQuadScore`; `ml/corners/{DocQuadDetector,RotatingDocQuadDetector,EdgeSnapCornerRefiner,OneEuroCornerSmoother,ThrottledDocQuadLiveDetector}`.
- PDF: `utils/export/{PdfWriter(317),GlyphlessFont(282),PdfTextLayer,PdfTextUtils,PdfVerticalTextUtils,PdfCreator}`. Dewarp: `utils/image/{DewarpModel,DewarpState}` (manual mesh, no ML dewarp model). OCR review: `ui/ocr/review/` (`OcrReviewFragment` 2,172, `OcrTextEdit` 498, `OcrDoc*`, `OcrJsonStore`, views). Region re-OCR is in `OcrReviewFragment` (~l.1358, word-region crop then OCR). Batch OCR `jobs/{OcrBatchController,OcrBackgroundJobs}`. Auto export: `InboxExporter` and settings (inbox mode). Accessibility mode: `framing/A11yStateMachine`.
- API needs: no `SDK_INT`/`@RequiresApi` gating found in the NCNN, Paddle, DocQuad or PDF classes (grep only; java.* API use not audited). Upstream is built for minSdk 29; **ScanPro is 24 and must not be raised**: Phase 4 must compile the adapters at minSdk 24 and run lint. NCNN native code needs nothing above API 24 in principle (NDK 28 needs API 21+), not verified.

## Licences (flag = unclear for commercial redistribution)
| Item | Licence | Status |
|---|---|---|
| MakeACopy code | Apache 2.0, NOTICE | OK: keep headers, mark changes, carry NOTICE text |
| NCNN | BSD-3 (+ zlib maths headers, LLVM OpenMP/libc++ with LLVM exception) | OK |
| PP-OCRv5 mobile det + 8 rec, dictionaries | Apache 2.0 (PaddlePaddle), per upstream README | OK, but only upstream's claim; confirm against PaddleOCR repo per model before release |
| PP-OCRv6 small rec | Apache 2.0 claimed; source Hugging Face `PaddlePaddle/PP-OCRv6_small_rec_onnx` | **Not verified**: model card not read |
| DocQuadNet-256 weights | Apache 2.0, author-owned | **FLAG**: trained on UVDoc (CC BY 4.0, attribution needed), SmartDoc 2015 (upstream says CC BY 4.0, not verified) and DTD backgrounds |
| Describable Textures Dataset | Its page limits use to research purposes; images from web sources | **FLAG: unclear for commercial redistribution of derived weights.** Ask upstream author, or retrain without DTD, or treat as unknown and keep DocQuadNet out of release builds |
| Own images (optional in README) | unknown | **FLAG**: ask what was used |
| Tesseract / tessdata / OpenCV in upstream | removed upstream | n/a (ScanPro keeps its own OpenCV) |
Attribution owed for UVDoc (CC BY 4.0) and SmartDoc: add to `THIRD_PARTY_NOTICES.md` if DocQuadNet ships. Training scripts (`training/`) were not run.

## Size table (bytes from the checked-out files; per script = det + recognition + dictionary)
| Pack | MB (MiB) | Notes |
|---|---|---|
| Detection (all scripts) | 4.49 | shared |
| Latin rec | 7.60 | det + Latin = 12.1 |
| Cyrillic / East Slavic / Arabic / Devanagari / Thai / Greek | 7.61 / 7.45 / 7.56 / 7.48 / 7.46 / 7.38 | each plus det 4.49 |
| PP-OCRv5 generic (Chinese/Japanese) | 15.77 | plus det 4.49 |
| PP-OCRv6 small (retry pass) | 20.18 | Latin+CJK |
| All Paddle assets | 92.9 total (88.5 models + dicts) | upstream measured 94 MB |
| DocQuadNet-256 | 12.66 | |
| NCNN lib per ABI | **estimate 2-4 MB, not measured** | upstream builds a reduced static lib; we did not build. Measure in Phase 4 (`build_ncnn_android.sh` prints sizes) |
Budgets: sideload 40 MB (dropped later, see below), Play 25 MB per ABI; current ScanPro 44.2 MB before T101's LiteRT removal (saving not yet known). Consequences: even Latin only (12.1) + DocQuadNet (12.7) + NCNN (~3) = ~28 MB is over the Play budget on top of the app. Full set cannot ship in the APK; v6 (20 MB) and CJK (15.8) need an optional, checksum-verified pack, an owner decision (see MASTER_TASK size strategy). FP16 or int8 conversion could halve weights but must be measured for accuracy; not done.

## Owner decisions of 2026-12-05 applied (end of `MASTER_ROADMAP.md`)
40 MB sideload limit dropped. Arabic, Persian, Russian (East Slavic/Cyrillic), Thai and Greek PaddleOCR are out of scope. Plan: bundle PaddleOCR detection + Latin + Devanagari; ML Kit stays for CJK and Fast mode; other languages possibly optional Play asset packs later.
Bundled set, exact bytes (param + bin + dictionary): detection 4,709,386; Latin 7,971,450; Devanagari 7,841,072; **models total 20,521,908 B = 19.57 MiB**. DocQuadNet 13,289,122 B (12.67 MiB) if bundled, NCNN lib per ABI estimate 2-4 MiB (not built): roughly 34-36 MiB of additions per ABI, to be set against the 44.2 MB app. Not bundled and not needed: v5 generic/CJK 15.8, v6 small 20.2 (the retry pass needs it; either bundle it for Latin or drop the retry, owner decision), the five out-of-scope groups (about 7.4-7.6 each).
**Play Asset Delivery (from general knowledge, not verified this session; check Play docs before Phase 5):** needs an Android App Bundle and the Play Core asset-pack library; Google lists asset packs as working on API 21+, so minSdk 24 should be compatible. Install-time packs ship with the install; fast-follow and on-demand packs are fetched by Play, not by the app. The sideload APK has no Play, so packs there must be bundled or absent. Whether this meets "explicit, checksum-verified, no user data" and the offline-first rule is an owner call; the app would still verify SHA-256 itself.

## ScanPro P0 check (read-only, targeted)
| Suspected bug | Verdict | Evidence |
|---|---|---|
| Stale OCR after crop/rotate/filter/replace | Mostly fixed: every edit goes through `renderAndOcr` which re-reads | `data/DocumentStore.kt:159-193`. Gaps: (a) on a **failed** OCR of a non-redacted page the old text and word boxes are kept (l.190), stale after crop/rotate; (b) hand-corrected pages (`ocrEdited`) keep old text and old `ocrWords` boxes through crop/rotate (l.173). Filed R184 |
| Async OCR overwrite | **Exists** | `data/PageEditor.kt:411-424`: `editSinglePage` reads the document, awaits OCR (seconds), then saves the whole snapshot; no lock or revision. A concurrent edit, rename or page edit in that window is overwritten. Filed R185 |
| Redacted text reaches OCR/export/search/clipboard/intelligence | Fixed for the paths read | OCR runs on the flattened `imagePath` and failure clears text on redacted pages (`DocumentStore.kt:170-190`); `PdfExporter` decodes `imagePath` (l.161); copy and insights use `ocrText` (`DocumentScreen.kt:507,862`). Not audited: print/share-image paths, backups (they store the unredacted source by design, `EncryptedDocumentPackage.kt:238`), previews that open `sourcePath` (`PagePreviewDialog.kt:98`, `AdjustmentsDialog.kt:71`: check whether they show covered content) |
| Manual correction discards geometry | **Exists** | `PageEditor.kt:310` sets text with `ocrEdited=true`; `PdfExporter.kt:212` then puts the whole page text in the edge strip, no word positions. Filed R186 |
| Silent truncation (6,000-word / 160-chunk) | Fixed | R175/F402 (T93): no caps in `PdfTextLayer.kt:201`, `PdfExporter.planStrip`. Translation chunks are 30,000 chars at boundaries (`TranslationEngine.kt:20`). Remaining quiet cap: OCR input is downscaled to 2,400 px (`imaging/OcrEngine.kt:162`; Phase 8). Intelligence lists `take(8)` are display limits |
| Bitmap recycle while in use | Not found | 118 `recycle()` sites; the PDF export one checked is after the draw (`PdfExporter.kt:186`). Not individually audited |
| Swallowed cancellation | Fixed at the OCR edit path | `DocumentStore.kt:177-183` rethrows `CancellationException`; 100 other mentions exist, 67 broad `catch Throwable/Exception` sites not audited |

## Reuse plan per phase
2: ScanPro-only (revisions, lock around edit-OCR-save, structured corrections). 3: provider interface; ML Kit stays. 4: take cpp/, script, `NcnnNet` (Kotlin adapter), measure lib. 5: Paddle runners, CTC, DB post-processing, router; read `PaddleResultBuilder` for confidence (do not invent per-word confidence). 6: ideas from `ui/ocr/review`, written in Compose. 7: `ml/docquad` + One-Euro, hybrid with OpenCV, only after the DTD question is answered. 9: `GlyphlessFont`/`PdfTextLayer` as reference, verify ToUnicode ourselves. 10-11: batch/auto export ideas.

## Risks
Licence of DocQuadNet training data; size over budget without a model pack; minSdk 29 vs 24; upstream is Java with a 1,694-line result builder and a 2,172-line fragment (maintenance load); no angle classifier; NCNN layer reduction must match the models shipped; upstream hashes of models only enforced in its Gradle task (not run); upstream's Hugging Face v6 card unchecked.

## T103: own finder trained on UVDoc (2026-12-05, measurement only)
Rescoped: DocQuadNet bench dropped with the integration parked. T95's v2 finder (0.22M params, 932 KB tflite) trained on 16,000 synthetic scenes, then fine-tuned on 3,000 UVDoc photos (UVDoc held-out IoU 0.870 → 0.957). Bench on `75bb239`, `<2%` corner error:

| Candidate | DocScanner val (112) | Owner-test (14, held out) | Synthetic hard / no-page crops |
|---|---|---|---|
| Classical (shipping) | 93 | 5 | 12/12, 0/12 |
| Synthetic only | 82 | 5 | 11/12, 0/12 |
| + UVDoc | 85 | 9 | 11/12, 1/12 |

**Recommendation: do not ship.** UVDoc helps the finder (+3 val, +4 owner-test, receipts 27 vs classical 21) but it still loses to classical on val and adds a no-page crop. Classical or finder is right on 101/112 val, so a gated hybrid is the follow-up to try, tuned on val only. Licence: UVDoc states MIT (not CC BY 4.0), but its backgrounds are DTD (research-use terms), the same flag as DocQuadNet, so UVDoc-trained weights stay out of releases until that is cleared. DocScanner test not spent. Details, hashes, UVDoc subset ids: `scripts/scan-bench/results/t103-summary.txt`, `t103-uvdoc-subset.txt`.
