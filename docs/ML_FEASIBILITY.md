# Learned models for ScanPro: feasibility study (corners, OCR scripts, enhancement, dewarping)

Written 2026-12-11 in a cloud container (no phone, no GPU). Study only: no app code, no dependency and no weights were added.
Every external claim carries a source URL; **"unverified"** means I could not confirm it from a primary source in this
session, **"estimate"** means my own arithmetic or judgement, **"measured here"** means I ran it in this container
(Xeon-class CPU, one thread, not a phone). Anything about phone speed, 16 KB alignment of a third-party `.so`, or accuracy
on real photographs is unmeasured unless said otherwise.

## 0. What already exists (read first; this study builds on it)

| File | What it already decided or measured | How this study relates |
|---|---|---|
| `docs/ml/ML_DETECTION_PLAN.md` (F307) | Train our **own** small page model (MobileNetV3-Small/EfficientNet-Lite0 + small decoder, 256 x 256, int8 TFLite, < 3 MB, <= 15 ms), model for *presence*, classical step for *corners*; Phase 0 = a real labelled photo set (not done); only Apache/MIT/BSD code and data; owner chose Colab for training. | **Confirmed.** Nothing found here makes a third-party model better than that plan for shipping. New: a third-party corner model (DocAligner) exists and can serve as a *yardstick* (section 7), and its licence picture is worse than the plan assumed. |
| `docs/ml/ML_PENDING.md` | Owner must photograph ~2,000 scenes and label them; LiteRT is already in the app (F292); since F1082 for `scanpro_page_net_v3.tflite`, switched off (R106). | **Confirmed.** `app/build.gradle.kts` has `libs.litert` (2.3.0 in `gradle/libs.versions.toml`), so a TFLite model needs **no new dependency**; an ONNX or NCNN model would. |
| `AUDIT_FINDINGS.md` R106, F390 | Learned finder v1/v2 kept **off**: v1 rejected every no-page scene but reordered good outlines (shadow scenes 0.05-0.2 % -> 0.5-2.3 % error) and gave a tablet screen in a dark bezel page-probability 0.94; v2 is 0.22 M params, 35 M MACs (4-8 ms estimated, not measured), 932 KB fp32. | **Confirmed and sharpened:** the risk to design around is *a learned model harming outlines the classical detector already gets right*, so section 9 only lets the model act when the classical detector is unsure. |
| `docs/ocr/OCR_INDIC_FEASIBILITY.md` (F378) | Tesseract 5.3.4 + `tessdata_fast` on generated A4 pages: Kannada/Malayalam/Tamil/Telugu 0.0-2.8 % CER on clean/phone-quality text, 27-69 % on unevenly lit photos unless flattened (3-17 % after), ~1 s per dense A4 page on one desktop core, 1.2-2.2 MB compressed per script; Play on-demand module + asset packs; Tesseract4Android distribution unverified. | **Confirmed and extended** to the scripts that study did not cover (Arabic, Cyrillic, Hebrew, Thai, Bengali, Gujarati, Punjabi, Greek): file sizes measured (section 4), PaddleOCR alternative assessed. New facts on Tesseract4Android (section 4.3). |
| `docs/OCR_MODEL_MANIFEST.md` (T102) | Lists MakeACopy's NCNN-converted PP-OCRv5 files (Arabic 7.9 MB, Cyrillic 8.0 MB, Thai 7.8 MB, Greek 7.7 MB, Devanagari 7.8 MB, detector 4.7 MB; no Hebrew, Bengali, Gujarati, Punjabi). Nothing was copied into ScanPro. | **Confirmed.** The sizes match the original PaddlePaddle files on Hugging Face (section 4.2). The same language gaps appear in PaddleOCR's own language list. |

Current classical numbers used as the bar (`BUILD_AND_TEST.md`, F572): SmartDoc 2015 dev split **508 / 639 frames within 2 %
corner error** (558 found, IoU about 0.8), held-out **346 / 430** (369 found). "Within 2 %" = mean corner distance as a
share of the image diagonal (`RealBench.cornerErrorPct`). The classical detector can also say "no page"; a learned corner
model always returns four points, so its "found" is always 100 % and only the 2 % count is comparable.

## 1. Constraints applied to every candidate

- **Offline-first:** no download at run time by ScanPro's own code, no accounts, no telemetry (`CLAUDE.md`). Play Feature/Asset Delivery is the established exception (`:translate`).
- **APK:** release APK about 61 MB today (owner's brief); every MB counts, and a universal sideload APK carries all ABIs.
- **16 KB pages:** Google Play requires apps targeting API 35+ to support 16 KB page sizes on 64-bit devices; from **1 February 2027** updates that do not will be refused ([Android docs](https://developer.android.com/guide/practices/page-sizes)). Every prebuilt `.so` we add must be checked (`zipalign -P 16`, `llvm-objdump -p | grep LOAD` shows `align 2**14`). NDK r28+ builds aligned by default (same page).
- **Licences:** commercial use must be allowed; **weights are licensed separately from code**, and a repo's Apache-2.0 badge does not by itself license a weights file downloaded from elsewhere.
- **Training data:** no training on DocScanner (its licence prohibits commercial use, section 2.1) or on SmartDoc 2015 *test* data (bench only, owner's rule).
- **Privacy of this study:** only generic public model names and terms were sent to web tools.

## 2. Runtimes (shared cost, assessed once)

| Runtime | Licence | Size cost | 16 KB status | Verdict |
|---|---|---|---|---|
| **LiteRT** (TFLite), already in the app (`libs.litert` 2.3.0) | Apache-2.0 ([LICENSE](https://raw.githubusercontent.com/google-ai-edge/LiteRT/main/LICENSE)) | 0 MB new | Older TFLite 2.17 JNI libs were 4 KB aligned per a [forum report](https://discuss.ai.google.dev/t/tensorflow-lite-and-16-kb-page-size-support/93052); a third-party [PR](https://github.com/tensorflow/flutter-tflite/pull/299) says LiteRT 1.4.0 fixed it. **Whether 2.3.0's `.so` is aligned: unverified; run the alignment check on the release APK** (the owner's Play pre-launch gate needs this anyway). | Preferred: model must be converted to `.tflite`. |
| **ONNX Runtime Mobile** | MIT (unverified here; check the repo LICENSE before use) | ORT 1.18.0 Android: prebuilt AAR 24.4 MB, `arm64-v8a` `libonnxruntime.so` 16.3 MB; **custom reduced-operator build** AAR 7.5 MB, arm64 `.so` 4.0 MB ([ORT docs](https://onnxruntime.ai/docs/tutorials/mobile/)) | A [commit](https://app.semanticdiff.com/gh/microsoft/onnxruntime/pull/24947/overview) says `libonnxruntime.so` was already 16 KB-compatible and fixed the separate JNI lib; **which release carries it: unverified** | New dependency (owner's yes needed). Only worth it if a model cannot be converted to TFLite. |
| **NCNN** | BSD-3-Clause ([repo](https://github.com/Tencent/ncnn)) | Not stated on the page (estimate: small, a few MB per ABI; the T102 manifest says MakeACopy ships NCNN models) | **Unverified** | New native dependency; the best fit only for PaddleOCR models, which MakeACopy already converted. |
| **ML Kit** | Google proprietary SDK terms (not reviewed here) | Per-script models via Play services | n/a | Supports **five** scripts only: Latin, Chinese, Devanagari, Japanese, Korean ([ML Kit text recognition v2](https://developers.google.com/ml-kit/vision/text-recognition/v2)). |

## 3. Area 1: page / document corner detection

### 3.1 Candidates

| Candidate | Code licence | Weights licence | Size | Runtime | Latency class | Published accuracy | Training data issue |
|---|---|---|---|---|---|---|---|
| **DocAligner** heatmap models (PP-LCNet100 / FastViT-T8 / FastViT-SA24, 256 x 256 input, 4 heatmaps) | Apache-2.0 ([LICENSE](https://github.com/DocsaidLab/DocAligner/blob/main/LICENSE)) | **Not stated anywhere I could read.** The package downloads the `.onnx` files from Google Drive ids hard-coded in `docaligner/heatmap_reg/infer.py` (wheel on [PyPI](https://pypi.org/project/docaligner-docsaid/), Apache 2.0 metadata). Treat as **unlicensed for shipping until the author confirms in writing**. | fp32 ONNX, **measured here**: LCNet100 **4.77 MB**, FastViT-T8 **13.2 MB**, FastViT-SA24 **83.1 MB**; int8 would be roughly a quarter (estimate) | ONNX Runtime in the project's own pipeline; convertible to TFLite in principle (operator support: unverified) | LCNet-class models are mobile-sized; **no published phone numbers** (the [README](https://raw.githubusercontent.com/DocsaidLab/DocAligner/main/README.md) gives none). Desktop single-thread time is in section 7 (measured). | The README states no accuracy table; the docs page I could read does not either. SmartDoc/MIDV frames are listed as datasets "for training and testing" ([dataset page](https://docsaid.org/en/docs/docaligner/dataset)), so **SmartDoc results for it are contaminated and cannot be compared fairly**. | Uses SmartDoc 2015, MIDV-500/2019, MIDV-2020, CORD v0 and synthetic composites; licences of these are not stated on the page. The SmartDoc part conflicts with the owner's bench-only rule if we were to retrain it. |
| **DocScanner** localisation module (2.6 / 5.2 / 8.5 M params) | Custom "All Rights Reserved", **commercial use prohibited without written permission** ([LICENSE.md](https://raw.githubusercontent.com/fh2019ustc/DocScanner/main/LICENSE.md), section 2.2). (The owner's brief says CC BY-NC; the file is a bespoke non-commercial licence, same effect.) | Same | n/a | PyTorch | Not reported | DocUNet benchmark only, no SmartDoc ([README](https://github.com/fh2019ustc/DocScanner)) | **No-go on licence.** |
| **LDRNet** (MobileNetV2 alpha 0.35-1.4, regression of ~100 border points) | Code at `github.com/niuwagege/LDRNet` (licence **unverified**; the repo was not fetched) | Unverified | LDRNet-1.4: "only 10 MB" ([paper](https://arxiv.org/abs/2206.02136)) | TNN on iPhone 11 | Within one 30 FPS frame interval on an iPhone 11 with the TNN engine (Fig. 3 of the [PDF](https://arxiv.org/pdf/2206.02136); no Android number) | **SmartDoc 2015 Challenge 1 overall Jaccard 0.9849** (backgrounds 0.980-0.988), vs 0.9743 SEECS-NUST-2, 0.9716 LRDE, 0.9923 HU-PageScan (8.9 M params, PC GPU) (Table 1). The SmartDoc split used for training/testing is not stated in what I read: unverified whether it is held-out. | Unverified. |
| **U-2-Net-lite (u2netp)** (salient-object segmentation, not a document model) | Apache-2.0 ([repo](https://github.com/xuebinqin/U-2-Net), [LICENSE](https://raw.githubusercontent.com/xuebinqin/U-2-Net/master/LICENSE)) | Same repo (no separate weights licence stated) | `u2netp.pth` **4.7 MB** (u2net: 176.3 MB) | PyTorch; ONNX/TFLite conversion possible, unverified | No numbers in the README | None for documents. Trained on DUTS ([README](https://github.com/xuebinqin/U-2-Net)); would need fine-tuning on document masks. | DUTS licence not checked. Generic saliency, would fire on laptops and desks, which is the exact failure `docs/ml/ML_DETECTION_PLAN.md` wants to cure. |
| **PP-LCNet / MobileNetV3 + heatmap head, trained by us** | Apache-2.0 backbones | Ours | 1-5 MB int8 (estimate; DocAligner's LCNet100 is 4.8 MB fp32 as above) | LiteRT, already shipped | Estimate: tens of ms on a mid-range phone at 256 x 256; the repo's own v2 model is 35 M MACs for 4-8 ms (estimate in F390) | We would publish our own numbers on the owner's real set | We control it: owner's photos, synthetic data, public data with clean licences |
| **Google ML Kit Document Scanner** | Already in the app as `scanner/CompatScanner.kt` (F454) | Google | In Play services | n/a | n/a | Not published | Not retrainable; it is the on-device comparison the plan names |

Other published numbers worth knowing: classical/morphology methods on SmartDoc reach Jaccard about 0.90 at 40 ms per frame
(Puybareau and Geraud, quoted in [arXiv 2106.09987](https://arxiv.org/pdf/2106.09987)), so the learned numbers above are
a step up, but all of them are tuned to SmartDoc's five backgrounds and printed A4 sheets, which is why `docs/ml/ML_DETECTION_PLAN.md`
puts a real photo set first.

### 3.2 Assessment

- **Gain:** the classical detector returns an outline for 558 of 639 dev frames (81 refused) and 508 are within 2 %, so 50 are
  "found but wrong" and 81 refused; those 131 frames are where a model could help (the remaining F572 failures are far/tilted/weak-side pages
  and desk 05). A model has a plausible gain exactly on those, **and a plausible loss on frames the classical detector gets
  right** (R106, F390). The measurement in section 7 quantifies the first part only for one third-party model.
- **Licence is the blocker for third-party weights.** DocAligner: weights licence unstated; DocScanner/DocTr: prohibited. The
  defensible path is **our own model** trained on owner-collected photos plus synthetic and clean-licence public data
  (`docs/ml/ML_DETECTION_PLAN.md` Phase 0-1), possibly with DocAligner/LDRNet architectures as *ideas* (architecture ideas are not
  covered by code licences, but copying weights is).
- **Cost:** 1-5 MB model, no new runtime if exported to LiteRT.
- **Risk:** medium-high (negatives, tablet screens, R106). Needs the real labelled set first.

## 4. Area 2: OCR for scripts ML Kit lacks

ML Kit covers Latin, Chinese, Devanagari, Japanese, Korean only ([source](https://developers.google.com/ml-kit/vision/text-recognition/v2)). The gaps the owner listed: Arabic, Cyrillic, Hebrew, Thai, Bengali, Gujarati, Punjabi (plus Greek, Persian, and the four south Indian scripts `docs/ocr/OCR_INDIC_FEASIBILITY.md` covers).

### 4.1 Tesseract with `tessdata_fast`

- **Licence:** Tesseract Apache-2.0 ([LICENSE](https://raw.githubusercontent.com/tesseract-ocr/tesseract/main/LICENSE)); `tessdata_fast` "all data ... Apache-2.0" ([repo](https://github.com/tesseract-ocr/tessdata_fast)). Clean, models included.
- **File sizes, measured here** (HTTP `content-length` of the raw files on `tesseract-ocr/tessdata_fast`, main branch, 2026-12-11; raw, before zip): Arabic `ara` **1.43 MB**, Russian `rus` **3.86 MB**, Hebrew `heb` **0.96 MB**, Thai `tha` **1.07 MB**, Bengali `ben` **0.86 MB**, Gujarati `guj` **1.42 MB**, Punjabi `pan` **0.50 MB**, Greek `ell` **1.42 MB**, Persian `fas` **0.43 MB**, Hindi `hin` **1.12 MB**. All eight requested scripts together: about 11.5 MB raw (`ara+rus+heb+tha+ben+guj+pan+ell`), and compressed a little over half of that (estimate from `docs/ocr/OCR_INDIC_FEASIBILITY.md`'s ratio of 6.6 / 14.9). `rus` covers Cyrillic for Russian only; other Cyrillic languages (`ukr`, `bul`, `srp`, `bel`, `kaz`) have their own files (not measured).
- **Accuracy:** no published Arabic/Hebrew/Thai/Bengali/Gujarati/Punjabi figures were gathered here. `docs/ocr/OCR_INDIC_FEASIBILITY.md` measured Kannada, Malayalam, Tamil, Telugu and Hindi on generated pages: 0.1-2.8 % CER clean, large failures on unflattened uneven-light photos. **Arabic and Hebrew are right-to-left and joined (Arabic); the generated-page benchmark in `scripts/ocr-indic-bench` has not been run for them: unverified.**
- **Latency:** about 1 s per dense A4 page per desktop core (measured in F378); phone: not measured (several times slower: estimate).

### 4.2 PaddleOCR PP-OCRv5 mobile recognisers (learned detection + recognition)

- **Licence:** code Apache-2.0 ([repo](https://github.com/PaddlePaddle/PaddleOCR)); the model cards for the files below state **License: apache-2.0**, so code and weights are both Apache here ([Arabic](https://huggingface.co/PaddlePaddle/arabic_PP-OCRv5_mobile_rec), [Cyrillic](https://huggingface.co/PaddlePaddle/cyrillic_PP-OCRv5_mobile_rec), [Thai](https://huggingface.co/PaddlePaddle/th_PP-OCRv5_mobile_rec), [detector](https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_det)). Training data of these models is not described on the cards: unverified.
- **Scripts:** the [PP-OCRv5 multilingual page](https://raw.githubusercontent.com/PaddlePaddle/PaddleOCR/main/docs/version3.x/algorithm/PP-OCRv5/PP-OCRv5_multi_languages.en.md) lists Arabic (also Persian, Urdu, Pashto...), Cyrillic (many languages), Thai, Greek, Devanagari, Tamil, Telugu, Latin, Korean. **It does not list Hebrew, Bengali, Gujarati, Punjabi, Kannada or Malayalam.** (Bengali appears only in the heavy PaddleOCR-VL-1.5 expansion mentioned on the [repo page](https://github.com/PaddlePaddle/PaddleOCR); a vision-language model, not a phone candidate.)
- **Sizes (Hugging Face file listing, `inference.pdiparams`, measured here):** Arabic **7.92 MB**, Cyrillic **7.97 MB**, Thai **7.81 MB**, detector **4.69 MB** (fp32, Paddle format). NCNN-converted copies in `docs/OCR_MODEL_MANIFEST.md` are about the same (7.8-8.0 MB; det 4.7 MB). So each script costs about 8 MB plus a shared 4.7 MB detector; fp16/int8 would shrink it (estimate, not tried).
- **Runtime:** Paddle format needs conversion (NCNN via MakeACopy's route, or ONNX; `PaddlePaddle/PP-OCRv5_mobile_rec_onnx` exists on Hugging Face per [search result](https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_rec_onnx), licence not checked). Needs ONNX Runtime or NCNN: **a new native dependency**, plus about 500 lines of detection post-processing (DB box extraction), crop/rotate, CTC decode. Much more integration work than Tesseract's single call.
- **Published accuracy:** Paddle's own tables, each on its own test set so not comparable: Arabic 81.27 %, Cyrillic 80.27 %, Thai 82.68 %, Greek 89.28 %, Devanagari 84.96 %, Telugu 87.65 %, Tamil 94.2 % (same multilingual page). These are line-recognition accuracy on Paddle's data, **not** CER on photographed documents.
- **Latency:** on-phone numbers: **none found** (searched; only desktop). Paddle's own CPU pipeline table gives 1.75 s per image for the v5 mobile pipeline on its (unstated in what I read) reference CPU ([PP-OCRv5 docs](https://raw.githubusercontent.com/PaddlePaddle/PaddleOCR/main/docs/version3.x/algorithm/PP-OCRv5/PP-OCRv5.en.md)), which says nothing reliable about a phone. Latency class on a mid-range phone: **unknown, plausibly seconds per page**.
- **Why consider it at all:** learned text *detection* is far more robust to uneven light than Tesseract's built-in binarisation, which was the main Tesseract failure in F378 (27-69 % CER unflattened). This is an inference from architecture, **not measured**.

### 4.3 Other options checked

| Option | Verdict |
|---|---|
| **EasyOCR** (CRAFT + CRNN) | Apache-2.0 ([LICENSE](https://raw.githubusercontent.com/JaidedAI/EasyOCR/master/LICENSE)). Its [config](https://raw.githubusercontent.com/JaidedAI/EasyOCR/master/easyocr/config.py) lists Arabic, Bengali, Cyrillic, Thai, Tamil, Telugu, Kannada; **no Hebrew, Gujarati or Punjabi**. PyTorch models (tens of MB, size not checked), no mobile runtime. Not a candidate. |
| **Tesseract4Android** (`adaptech-cz`) | Apache-2.0; README gives version 4.9.0 on **JitPack**, Tesseract **5.5.1**, Leptonica 1.85.0 ([repo](https://github.com/adaptech-cz/Tesseract4Android)). This resolves the open question in `docs/ocr/OCR_INDIC_FEASIBILITY.md` section 5 (distribution channel: JitPack, not Maven Central). **16 KB alignment and AAR size: not stated, unverified.** A JitPack dependency also conflicts with a "no new repository" policy if one exists (owner question 6). Fallback: build Tesseract + Leptonica ourselves with NDK r28+ (aligned by default). |
| **tess-two** | Unmaintained since 2021 (per `docs/ocr/OCR_INDIC_FEASIBILITY.md`), 4 KB era. No. |
| **Surya / large VLM OCR** | Not evaluated (licence/size clearly beyond a phone's budget; unverified). |

### 4.4 Assessment

- **Gain:** the biggest user-visible gain in this study: today these scripts get no OCR at all, so searchable PDFs, FTS and copy-text do nothing for them.
- **Hebrew, Bengali, Gujarati and Punjabi are covered only by Tesseract** among everything checked.
- **Cost:** about 0.5-3.9 MB per script (Tesseract, measured sizes) + engine (3-5 MB per ABI, estimate from `docs/ocr/OCR_INDIC_FEASIBILITY.md`), delivered on demand.
- **Risk:** accuracy on real photos is the unknown; flatten the page first (F378); Arabic joining and RTL ordering and Thai word segmentation need their own checks.

## 5. Area 3: shadow / show-through / denoise enhancement networks

| Candidate | Licence | Size / speed | Notes |
|---|---|---|---|
| **LP-IOANet** (shadow removal) | No code or weights found: the [arXiv page](https://arxiv.org/abs/2303.12862) links none | Paper: 12.1 ms (RTX 3090) at 768 x 1024, and **57.5 ms on a Samsung Galaxy S22 Ultra GPU** at 768 x 1024 (Tables 2-4 of the [PDF](https://arxiv.org/pdf/2303.12862)); a 2023 flagship's GPU, not a mid-range CPU. | Trained on BSDD plus two other sets and its own synthetic data; dataset licences not checked. **Cannot be used: nothing to download.** |
| **BEDSR-Net** (CVPR 2020) | Paper says code/weights "will be released" (promise only) | 119 ms and 2.3 GB on an RTX 3090 at low resolution; **out of memory at 768 x 1024** (LP-IOANet Table 2) | Not a phone model. |
| **DocRes** (dewarp, deshadow, appearance, deblur, binarise in one model) | Code MIT ([repo](https://github.com/ZZZHANG-jx/DocRes)); **weights on OneDrive, licence not stated**; training data not stated | Parameter count / size not stated | Evaluated on dir300, realdae, tdd, dibco18 etc. Heavy multi-task model; no mobile export mentioned. Not a candidate. |
| Show-through removal nets | **No ready model with code and a licence was found** | n/a | The classical lift in `AutoEnhance` (F573, on by default) is benched on 112 photos: changed 8, improved 6, none lost > 0.05 local contrast, pending device check R279. |
| Generic denoisers (NAFNet, Restormer etc.) | Not checked | n/a | Not documents-specific; `MatFilters` already denoises. Skipped. |

**Assessment.** No candidate is both downloadable and licensed for commercial use; the only mobile-class model (LP-IOANet) has
no code. The classical filters have a **bench with floors** (`scan-bench enhance`) and a device-check plan, and F573 just
turned show-through removal on. A learned enhancer would have **no floor to defend** until the bench grows a learned
comparison. Gain: small and unproven; cost: runtime + model; risk: over-processing faint pencil and hairlines (the R221/R279
concern applies doubly to a net). **No-go.** Re-open only if a licensed, small, downloadable model appears.

## 6. Area 4: learned dewarping

| Candidate | Licence | Size | Latency | Accuracy |
|---|---|---|---|---|
| **DocTr / DocScanner rectification** | **Commercial use prohibited** ([DocTr LICENSE.md](https://raw.githubusercontent.com/fh2019ustc/DocTr/main/LICENSE.md), section 2.2) | n/a | no numbers | DocUNet benchmark |
| **UVDoc** (original, ETH) | Code MIT ([repo](https://github.com/tanguymagne/UVDoc)); **weights licence not stated** (`model/best_model.pkl`); UVDoc dataset licence **unverified** (its repo was inaccessible); trained on UVDoc data + Doc3D | not stated; "relatively small" ([paper](https://arxiv.org/abs/2302.02887)) | none published | top results on DocUNet benchmark (paper) |
| **UVDoc as packaged by PaddlePaddle** | **Apache-2.0** on the [model card](https://huggingface.co/PaddlePaddle/UVDoc) | `inference.pdiparams` **32.05 MB** fp32 (measured here via the Hugging Face file API; fp16 ~16 MB, int8 ~8 MB are estimates) | none published | **CER 0.179 on the DocUNet benchmark** (card; MS-SSIM not given). Training data not stated on the card: unverified. |
| **Doc3D** (training data) | MIT per the repo sidebar/`LICENSE` and Hugging Face tag; textures credited "under Creative Commons Licence" ([repo](https://github.com/cvlab-stonybrook/doc3D-dataset)) | 100 k images | | The licence of the *textures* means MIT may not tell the whole story: unverified. |

**Assessment.** A dewarper changes the page geometry, so a bad warp destroys the page; it also needs a good page crop first
(back to area 1), plus 8-32 MB and a new runtime (Paddle format must be converted: tool licence unverified). Real gain only
for open books and curled pages, a niche in ScanPro's flows; `docs/ml/ML_DETECTION_PLAN.md` Phase 3.4 already parks it as "optional
later, only if flat-page results are at target". **No-go for the next release; research spike later** around the
Apache-2.0 PaddleX UVDoc (the only candidate with an explicit weights licence), measured on curved pages from the owner's set.

## 7. Experiment: DocAligner (PP-LCNet100) on SmartDoc dev

**What was run.** DocAligner's published ONNX heatmap models (`lcnet100_h_e_bifpn_256_fp32.onnx`, `fastvit_t8_h_e_bifpn_256_fp32.onnx`;
downloaded from the Drive ids in the package, fp32, into a scratch directory outside the repo; **never committed, deleted afterwards**)
with ONNX Runtime CPU, one thread, DocAligner's own pre- and post-processing re-implemented in OpenCV (resize to 256 x 256, BGR /255,
heatmap threshold 0.3, Otsu, largest blob centroid per corner). Data: the repo's own `fetch-smartdoc.py` (stride 25, MD5-checked
against Zenodo): dev = documents 001-003 (639 frames), test = documents 004-005 (430 frames). Metric identical to
`RealBench.cornerErrorPct` (mean corner distance over the diagonal, within 2 %). The weights licence is **unstated** (section 3.1), so this was a
private desktop evaluation only; nothing derived from the weights is kept or shipped. Script: scratch only (not in the repo).

| Model | Split | Frames | Corners returned | Within 2 % | Median error | Mean IoU | Desktop time per frame (1 thread, not a phone) |
|---|---|---|---|---|---|---|---|
| Classical detector (BUILD_AND_TEST, F572) | dev | 639 | 558 | **508** | n/a here | not re-run (0.775 at F564, earlier; found only) | a few ms (estimate) |
| Classical detector | held-out | 430 | 369 | **346** | n/a here | 0.810 (found only, F572) | a few ms (estimate) |
| DocAligner LCNet100 (4.8 MB) | dev | 639 | 639 | **639** | 0.10 % | 0.990 | 59 ms (median) |
| DocAligner LCNet100 | held-out | 430 | 430 | **429** | 0.11 % | 0.988 | 53 ms |
| DocAligner FastViT-T8 (13.2 MB) | dev | 639 | 639 | **639** | 0.09 % | 0.991 | 27 ms |
| DocAligner FastViT-T8 | held-out | 430 | 430 | **430** | 0.09 % | 0.990 | 31 ms |

**How to read this (it is not a "learned beats classical" result):**

1. **The comparison is contaminated.** DocAligner's own dataset page lists SmartDoc 2015 among its training/testing data
   ([source](https://docsaid.org/en/docs/docaligner/dataset)); the split is not stated. Near-perfect scores on both our dev
   and held-out documents are what a model that has seen these sheets and desks would produce. This shows SmartDoc is **saturated
   for learned models and cannot judge them**; it does not show what the model does on the owner's photos.
2. **SmartDoc has no negatives.** Every frame has a page, so it cannot show the false-outline and tablet-in-bezel failures
   that switched the earlier learned finder off (R106). A four-image probe (flat grey, noise, gradient, an upscaled desk-only patch)
   returned **no corners** for all four (the 0.3 heatmap threshold rejects them), which is encouraging but is **not** a negatives
   benchmark.
3. **What it does tell us:** a 4.8 MB, MobileNet-class heatmap model can localise a printed A4 sheet on these five desk
   backgrounds to about 0.1 % of the diagonal at 256 x 256 input, including desk 05 (strong occlusions), where the classical
   detector still has open failures (F572). So a model that is **trained on clean, licensed data** has headroom on exactly the
   frames the classical detector refuses. Speed: 27-59 ms on one Xeon thread; a phone is typically several times slower (estimate,
   unmeasured), so the model must run on the still or at a reduced frame rate, not on every preview frame.
4. Not done: per-desk breakdown, a side-by-side with the classical outline per frame (the Kotlin bench would need a model hook), int8/TFLite conversion, a phone run.

## 8. Ranked recommendation

Ranked by gain for the owner's goals vs size vs licence vs risk:

| Rank | Item | Gain | Size | Licence | Risk | Go / no-go |
|---|---|---|---|---|---|---|
| 1 | **Tesseract (`tessdata_fast`) for Arabic, Cyrillic, Hebrew, Thai, Bengali, Gujarati, Punjabi, Greek (+ the four Indic scripts of F378)** behind the language picker | High: those scripts get OCR at all | 0.4-3.9 MB per script raw (measured) + engine 3-5 MB per ABI (estimate), on demand | Apache-2.0, clean | Medium: real-photo accuracy, RTL/joining, phone speed, JitPack vs own NDK build, 16 KB alignment unverified | **GO for a prototype** (after the F378 real-photo and phone-timing measurements) |
| 2 | **Own corner/mask model, used only when the classical detector is unsure** (`docs/ml/ML_DETECTION_PLAN.md`, via LiteRT already shipped) | Medium: can rescue some of the 81 refused / 50 found-but-wrong dev frames and the "no-page" false crops; harm possible (R106) | 1-5 MB, no new runtime | Ours; no third-party weights | Medium-high | **GO for the data phase and a bench spike; NO-GO for shipping** until the owner's real set exists (Phase 0) and "harm" is measured |
| 3 | PaddleOCR PP-OCRv5 mobile (Arabic, Cyrillic, Thai, Greek) via NCNN | Medium: more robust to uneven light (inference, unmeasured) | ~8 MB per script + 4.7 MB detector, plus new runtime | Apache-2.0 weights | High: new native dependency, detector code, no phone numbers, 16 KB unknown | **Conditional**: only if Tesseract's real-photo CER is bad on these scripts |
| 4 | Third-party corner weights (DocAligner, LDRNet) | Unknown | 4.8-13 MB | **Weights licence unstated / unverified** | High (SmartDoc-contaminated, licence) | **NO-GO to ship**; use only as a desktop yardstick |
| 5 | Learned dewarp (PaddleX UVDoc) | Low-medium (books) | 8-32 MB | Apache-2.0 | High | **NO-GO now**; spike later |
| 6 | Shadow / show-through / denoise nets | Low, unproven | unknown | no usable candidate | High (over-processing) | **NO-GO** |

## 9. Proposed integration (classical detector stays primary and fallback)

Principle: **the classical detector decides first; a model is consulted only when it is unsure, and can only add, never
override, a confident classical outline.** Everything behind a setting, off until the gates pass; missing model file = today's behaviour.

1. **Unsure signal (no model needed):** classical result is unusable or refused; or it passed only on the loosest rules
   (F572 rule (b) "one weak side", the far-page paths F564/F568); or its edge support on the weakest side is below a
   threshold; or outline area is outside the plausible range. These fields already exist in the detection result.
2. **When unsure, run the model once on the still frame** (not the live preview), 256 x 256, off the main thread. On the
   preview it may run at most at the analyser's existing 6-10 fps cadence in `docs/ml/ML_DETECTION_PLAN.md` Phase 2.
3. **Accept the model quad only if it passes its own sanity gates:** four corners each with heatmap peak above a threshold, convex, not the whole frame, plausible aspect, and **a presence score that rejects the tablet-in-bezel and empty-desk negatives** (R106).
4. **Combine:** (a) classical confident -> classical, ignore the model; (b) classical unsure and model accepted -> model quad, then snap each corner to the nearest classical line intersection within about 2 % of the diagonal (`combine.py`'s rule in `scripts/ml-detector`); (c) both unsure -> manual crop with the best guess pre-filled.
5. **Bench gates before enabling:** SmartDoc dev/held-out floors unchanged (558/508, 369/346), no-page false crops 6/12 not worse, plus two new numbers the bench must report: **rescued** (classical wrong or absent, combined within 2 %) and **harmed** (classical within 2 %, combined not). Harmed must be 0 on dev by construction of step 4(a); a non-zero count means the unsure signal is wrong. Held-out run once.
6. **OCR:** keep ML Kit for its five scripts; the language picker routes the other scripts to Tesseract through the same `OcrEngine` interface (as `docs/ocr/OCR_INDIC_FEASIBILITY.md` section 6 proposes); feed it the flattened page; on-demand module and per-script asset packs on Play, built in on the sideload APK.
7. **Native-library gate:** every new `.so` (Tesseract, any runtime) must pass the 16 KB check before it enters a release.

## 10. Questions for the owner

1. **Real photo set (R97):** will you photograph and label the ~2,000 scenes (`docs/ml/ML_PENDING.md`)? Nothing in area 1 can ship without it, and "harmed" cannot be measured on SmartDoc alone.
2. **Third-party weights:** do you want me to write to the DocAligner author to ask for the weights licence in writing? Until then no DocAligner file may be shipped or used in training. (Also: is a desktop-only yardstick use acceptable to you?)
3. **SmartDoc as training data:** the repo notes (`fetch-smartdoc.py`, `docs/TRAINING_DATA_SOURCES.md`) say its CC BY 4.0 licence would allow training; your rule says bench only. Keep bench only? (This also decides whether our own model's SmartDoc score stays honest.)
4. **OCR scripts and order:** which of Arabic, Cyrillic, Hebrew, Thai, Bengali, Gujarati, Punjabi, Greek matter most for launch? Do you want all eight, or the top two or three first?
5. **OCR accuracy bar:** what character error rate on real photos and what seconds per page on your phone is acceptable (F378 suggested under 10 % and under 10 s)? Can you provide typed transcripts of two or three real pages per script?
6. **Dependencies:** may I add (a) the Tesseract engine (via JitPack `Tesseract4Android` or our own NDK build, your choice), (b) ONNX Runtime or NCNN if a later model needs it? Each is a new native library that must pass the 16 KB check.
7. **Delivery:** Play on-demand module and asset packs for OCR models (as `:translate`), with models built into the sideload APK? Accept the +11.5 MB (all eight, raw) in the sideload APK, or per-script import by file picker?
8. **Run-time ML on the main scan path:** is it acceptable for the page finder to depend on a bundled model (about 1-5 MB), given R106 turned the last one off for launch? Who signs off the negatives set (tablets, laptops, desks)?
9. **Enhancement and dewarping:** agree to park both (no-go above) until a licensed, downloadable, small model exists?
