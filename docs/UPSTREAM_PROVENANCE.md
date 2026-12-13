# Upstream provenance (DRAFT, Phase 1, T102)

Nothing is imported yet. Rows are the plan; Phase owners fill "Our modifications" and the final destination when code lands.
Upstream: MakeACopy, https://github.com/egdels/makeacopy, commit `76fb11245b4ae985cad762e285de0934eb2269b8`
(2026-12-03, "Release notes 4.11.0 ..."), Apache 2.0, NOTICE file present. Source root: `app/src/main/`.

| Upstream path | ScanPro destination (planned) | Copyright / licence | Version / SHA-256 | Phase | Our modifications |
|---|---|---|---|---|---|
| `external/ncnn` submodule | build input, not copied | Tencent 2017, BSD-3 (+ zlib maths headers) | rev `7e36d25cb153092ba87a60530455c7376fedf452` (tag 20261020); glslang `780b6a2…`, pybind11 `d03662f…` (not used on Android) | 4 | none planned |
| `cpp/ncnn_jni.cpp`, `cpp/CMakeLists.txt`, `cpp/ncnn_config.cmake` | `app/src/main/cpp/` | Apache 2.0 (MakeACopy) | pinned commit | 4 | repackage JNI names |
| `scripts/build_ncnn_android.sh` | `scripts/` | Apache 2.0 | pinned commit | 4 | ABIs, 16 KB check |
| `java/.../ml/ncnn/NcnnNet.java` | Kotlin adapter | Apache 2.0 | pinned commit | 4 | package, lifecycle |
| `utils/ocr/paddle/{PaddleDetRunner,DbPostProcessor,PaddleQuadCropper,Letterbox,Quad,LineSplitter,WordSplitter}.java` | OCR provider | Apache 2.0 | pinned commit | 5 | TBD |
| `utils/ocr/paddle/{PaddleRecRunner,CtcDecoder,RecDictLoader,PaddleAssets,PaddleLanguageRouter,PaddleResultBuilder,PaddleOcrEngine}.java` | OCR provider | Apache 2.0 | pinned commit | 5 | confidence must stay nullable |
| `utils/ocr/{BidiWordOrder,LineGrouping,MultiColumnLayoutPolicy,VerticalTextLayoutPolicy,OCRPostProcessor}.java` | reading order | Apache 2.0 | pinned commit | 5/6 | TBD |
| `ml/docquad/*`, `ml/corners/{DocQuadDetector,OneEuroCornerSmoother,EdgeSnapCornerRefiner,Throttled…,Rotating…}.java` | scanner | Apache 2.0 | pinned commit | 7 | hybrid with OpenCV |
| `utils/export/{PdfWriter,GlyphlessFont,PdfTextLayer,PdfTextUtils,PdfVerticalTextUtils}.java` | PDF | Apache 2.0 | pinned commit | 9 | TBD |
| `utils/image/{DewarpModel,DewarpState}.java` | dewarp (manual mesh) | Apache 2.0 | pinned commit | 8 | TBD |
| `ui/ocr/review/**` | ideas only (View-based; ScanPro uses Compose) | Apache 2.0 | pinned commit | 6 | rewrite, no copy |
| `assets/paddleocr/v5/*` | `assets` or optional pack | PaddlePaddle Authors, Apache 2.0 (claimed) | see `OCR_MODEL_MANIFEST.md` | 5 | none |
| `assets/docquad/*` | `assets` | Christian Kierdorf 2026, Apache 2.0 (claimed); **training data unclear** | e48a54ab…, 121915af… | 7 | none |
| `NOTICE`, `third_party_licenses/` | `THIRD_PARTY_NOTICES.md`, `NOTICE` | Apache 2.0 / BSD-3 | pinned commit | 4+ | add entries |
