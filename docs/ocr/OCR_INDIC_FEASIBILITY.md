# Offline OCR for Kannada, Malayalam, Tamil and Telugu: feasibility study (T81, F378)

**Question (docs/planning/ROADMAP.md §0, owner's north star):** ML Kit Text Recognition has no Kannada, Malayalam, Tamil or Telugu. Can ScanPro read
those scripts offline with Tesseract and the official `tessdata_fast` models, at what size, speed and accuracy, and how would it ship?

**Answer in one paragraph:** yes, with caveats. On generated A4 pages Tesseract 5.3.4 with the fast models reads clean and phone-quality
text in all four scripts at **0.0–2.8 % character error (grapheme clusters)** for body and small print, close to its own Hindi (1.9 %) and
English (0.2 %) results. The models are small (**2.8–5.3 MB raw, 1.2–2.2 MB compressed per script, 6.6 MB compressed for all four**), a dense A4 page
takes about **1 second on one desktop core** and **47 MB** of memory. The weak points are unevenly lit, low-contrast photos (**27–69 % error
unless the page is flattened first, 3–17 % after**, Telugu worst), a few fonts (Noto Serif Kannada, Lohit Malayalam, Gargi: 4–5 %), and
Malayalam's two encodings of the chillu letters, which must be normalised (a first run without it read **17 %** on one Malayalam font; with it **2.5 %**). **Nothing here was run on a phone or on real
photographs**; the numbers say the engine is viable and where it breaks, not what users will see. A real-photo run through the T76 bench and
a phone timing are the two measurements still needed before a build decision. Recommendation: go to a prototype behind an on-demand
Play module (section 6), after those two measurements.

## 1. What was measured, and how

- **Engine:** Tesseract 5.3.4 (Ubuntu 24.04 package), LSTM mode, `--psm 6`, one thread (`OMP_THREAD_LIMIT=1`), languages `kan`, `mal`, `tam`, `tel`, `hin`, `eng`.
- **Models:** the Ubuntu/Debian packages `tesseract-ocr-<lang>` 1:4.1.0-2. Their copyright file names the upstream as
  `tessdata_fast` (Apache-2.0), and the LSTM-only files (`combine_tessdata -d` shows `lstm`, no legacy engine) have the sizes below.
  The official GitHub repository itself was **not** downloaded: this session may not read other GitHub repositories. The files are
  those of tessdata_fast according to the package metadata; compare their SHA-256 with the official ones before shipping.
- **Pages:** A4 at 200 dpi (1654 × 2339), 2,300–3,000 characters each, drawn with Pillow + raqm (HarfBuzz shaping, so conjuncts and vowel signs are correct), from 10–12 hand-written
  sentences per script (forms, bills with dates and ₹ amounts, everyday and news-style lines; `scripts/ocr-indic-bench/texts.py`), shuffled into paragraphs.
- **Fonts:** three per Indic script (two for English), the packaged Noto, Lohit, Manjari, AnjaliOldLipi, Mandali and Gargi families.
- **Sizes:** 22 px (8 pt), 28 px (10 pt body text) and 36 px (13 pt).
- **Conditions:** *clean*; *phone* (Gaussian blur σ 1.0, noise σ 9); *jpeg* (blur 0.8, noise 6, JPEG quality 30); *poor* (blur 1.4, noise 16, uneven light, less contrast, 1.2° tilt);
  *poor+flat* (the same, then the light divided out by a large blur and the contrast stretched, the kind of step ScanPro's Auto and Black and white filters already do).
- **Score:** character error rate by Levenshtein distance between the string drawn and the output, after NFC, whitespace collapse and the Malayalam chillu mapping (section 4).
  Reported over grapheme clusters (what a reader sees as one letter; the figure to quote) and, in the raw results file, over code points. Mean over the three fonts; 153 pages in all.
- **Reproduce:** `python3 scripts/ocr-indic-bench/bench.py --out results.txt` (needs `tesseract`, the `tesseract-ocr-*` packages, the fonts in `texts.py`, Pillow with raqm, numpy, `rapidfuzz`, `regex`).
  `--keep DIR` saves every page with its truth text, to score ML Kit on a phone against the same images. Results: `scripts/ocr-indic-bench/results/ocr-indic-2026-12-04.txt`.

## 2. Character error rate (percent of grapheme clusters, lower is better)

| Script | 28 px clean | 28 px phone | 28 px jpeg | 22 px clean | 22 px phone | 36 px clean | 28 px poor | 28 px poor+flat |
|---|---|---|---|---|---|---|---|---|
| Kannada | 1.4 | 1.4 | 1.2 | 2.4 | 1.5 | 2.5 | 26.9 | 3.2 |
| Malayalam | 2.6 | 2.4 | 2.7 | 2.5 | 2.8 | 2.5 | 56.6 | 10.3 |
| Tamil | 0.1 | 0.1 | 0.0 | 0.0 | 0.0 | 0.1 | 62.0 | 8.7 |
| Telugu | 0.4 | 0.2 | 1.6 | 0.1 | 2.0 | 0.5 | 68.5 | 17.3 |
| Hindi (Devanagari) | 1.9 | 1.9 | 2.2 | 2.0 | 2.0 | 1.8 | 27.5 | 8.3 |
| English (control) | 0.2 | 0.2 | 0.2 | 0.2 | 0.2 | 0.1 | 34.3 | 2.5 |

Per font (28 px, mean of clean and phone):

| Script | Font | CER % |
|---|---|---|
| kan | Lohit-Kannada.ttf | 0.2 |
| kan | NotoSansKannada-Regular.ttf | 0.0 |
| kan | NotoSerifKannada-Regular.ttf | 3.9 |
| mal | AnjaliOldLipi-Regular.ttf | 0.9 |
| mal | Lohit-Malayalam.ttf | 4.9 |
| mal | Manjari-Regular.otf | 1.8 |
| tam | Lohit-Tamil.ttf | 0.0 |
| tam | NotoSansTamil-Regular.ttf | 0.0 |
| tam | NotoSerifTamil-Regular.ttf | 0.2 |
| tel | Lohit-Telugu.ttf | 0.6 |
| tel | Mandali-Regular.ttf | 0.3 |
| tel | NotoSansTelugu-Regular.ttf | 0.0 |
| hin | Gargi.ttf | 4.4 |
| hin | Lohit-Devanagari.ttf | 0.7 |
| hin | NotoSansDevanagari-Regular.ttf | 0.6 |

What this says:
- **Clean and phone-quality pages are fine** in all four scripts: Tamil and Telugu are close to English, Kannada 1.4 %, Malayalam 2.5 %. Blur and noise at phone level cost almost nothing; JPEG quality 30 costs a little for Telugu.
- **Small print holds up** at 8 pt (200 dpi) except Telugu with noise (2 %). Below that, or at lower scan resolution, was not tested.
- **Uneven light is the failure.** Without correction the error is 27–69 %, because Tesseract's own binarisation fails on a lit gradient. With the light flattened it falls to 3–17 %: Kannada 3.2, Tamil 8.7, Hindi 8.3, Malayalam 10.3, Telugu 17.3. The step must be part of the OCR input; ScanPro's filtered page is the natural source. English falls from 34 % to 2.5 % the same way, so this is Tesseract, not the scripts.
- **Font matters more than script:** the best font per script is under 1 %, the worst 4–5 %. Real documents use fonts and print qualities that a generated set does not cover; expect the real figure to be worse than this table.

## 3. Time and memory

Dense A4 page of about 2,000–3,000 characters, phone-quality image, one thread, median of three runs, on `Intel Xeon @ 2.30 GHz` (4 cores, one used):

| Script | ms per page | characters |
|---|---|---|
| kan | 1093 | 2591 |
| mal | 898 | 2301 |
| tam | 1004 | 2334 |
| tel | 1441 | 2986 |
| hin | 1531 | 2893 |
| eng | 1080 | 2910 |

Peak memory of the process on a clean A4 page: 45–47 MB for every script. **A phone's CPU is typically several times slower than one server core; that factor was not measured**, so treat the phone as "a few seconds per A4 page" until `driver.sh` times it on the owner's phone. Four threads would shorten it on a phone with four fast cores. ML Kit's Devanagari model was **not** timed here (it only runs on Android); to compare, run the pages saved by `--keep` through both engines on the phone and score them with `bench.py`'s `cer`.

## 4. Findings that change the design

1. **Malayalam chillu letters have two encodings.** The model and some fonts use consonant + virama + ZWJ; current Unicode and this study's text use the atomic letters (ൻ ർ ൽ ൾ ൺ ൿ). Scored literally, the first Malayalam page (one font, code points) read **17 %**; with both sides mapped to the atomic letters the same kind of page scores 1.8 % over code points and **2.5 %** over grapheme clusters (three-font mean). The app must apply the same mapping (and drop stray ZWJ/ZWNJ) to OCR output before it is stored and indexed, or search will miss words that look identical. The same normalisation is needed for the search query.
2. **Pre-process for light.** Feed Tesseract the flattened, contrast-stretched page, not the raw photo (section 2).
3. **Mixed text.** Real pages mix Indic text with English words and digits. Tesseract takes `kan+eng`; this was not measured and should be (it can lower accuracy and slows the run).
4. **No layout analysis beyond Tesseract's.** Columns, tables and rotated text need `--psm 3` or a pre-step; `--psm 6` (one uniform block) was used here.
5. **Script detection is the picker's job:** Tesseract's OSD data for Indic scripts was not evaluated; ScanPro already has a per-document language/script choice.

## 5. Options for the engine on Android

| Option | Engine | Licence | State | Verdict |
|---|---|---|---|---|
| `com.rmtheis:tess-two` 9.1.0 | old Tesseract with a JNI wrapper | Apache-2.0 | last release on Maven Central **2021-02-11** (checked); unmaintained | no |
| Tesseract4Android (`adaptech-cz`) | Tesseract 5.x, Android wrapper | Apache-2.0 | maintained as far as I know, **not on Maven Central (404)**; where it is published (JitPack or GitHub) and its current version were **not verified here** because GitHub repositories outside this project are off limits in this session | the likely choice; verify first |
| Build Tesseract 5 + Leptonica ourselves with the NDK and CMake | same engine, no third-party wrapper | Apache-2.0 (Tesseract), BSD-style (Leptonica), plus libpng/libjpeg/zlib | needs NDK builds for four ABIs and a JNI file of about 150 lines | fallback if the wrapper is unsuitable; the app already builds native code for `:opencv` |
| Keep ML Kit only | none for these four scripts | n/a | no coverage | the gap this study addresses |

Licences: Tesseract Apache-2.0 (Debian copyright file read), `tessdata_fast` Apache-2.0 (same), packaged fonts used only in the bench and not shipped. `THIRD_PARTY_NOTICES.md` would need Tesseract, Leptonica and the models.

**Native size (not measured, estimate).** The x86-64 Debian libraries are 3.2 MB (`libtesseract`) and 2.7 MB (`liblept`) unstripped. A stripped `-Os` arm64 build is likely in the region of 3–5 MB per ABI; confirm with a real NDK build. Per-ABI APKs and the Play bundle's ABI splits keep this to one ABI per user; a universal sideload APK would carry all four ABIs.

## 6. Proposed integration (no code written)

- **Routing:** the existing per-document language picker chooses the engine. Latin, Devanagari, Chinese, Japanese and Korean stay on ML Kit; Kannada, Malayalam, Tamil and Telugu go to Tesseract. `OcrEngine` gets a second implementation behind the same interface; OCR text, FTS indexing and "re-OCR with another script" are unchanged.
- **Delivery, Play build:** one on-demand Play Feature Delivery module `:ocr_indic` (like `:translate`) holding the native library and the JNI wrapper, plus **one on-demand Play Asset Delivery pack per script** holding that script's `.traineddata`. The user taps a script, Google Play downloads it, and it works offline afterwards. ScanPro's own code makes **no network request** for this, and the INTERNET permission is already in the manifest.
- **Delivery, sideload APK:** no Play, so the four models are built in (about 15 MB raw, 6.6 MB compressed in the APK), as the translation module already is when `scanpro.sideload=true`. Alternative: let the user import a `.traineddata` file through the system picker.
- **Size impact (model files measured, engine estimated):**

| Item | Raw | Compressed (zip -9) |
|---|---|---|
| Kannada `kan` | 3.6 MB | 1.9 MB |
| Malayalam `mal` | 5.3 MB | 2.2 MB |
| Tamil `tam` | 3.2 MB | 1.3 MB |
| Telugu `tel` | 2.8 MB | 1.2 MB |
| **All four models** | **14.9 MB** | **6.6 MB** |
| Engine native library, one ABI | about 3–5 MB (estimate) | about 1.5–2.5 MB (estimate) |

  Play bundle (AAB): the base download does not grow, because everything is on demand. The AAB file itself grows by the models (14.9 MB) plus one engine library per ABI (estimate 3–5 MB × 4 ABIs), roughly 27–35 MB raw, against a 66.8 MB bundle today. Per-user download: 1.2–2.2 MB per script plus the shared engine. Sideload per-ABI APK: about +14.9 MB models +3–5 MB engine, uncompressed in the file but compressed in transfer; the universal APK adds all four ABIs' engines.
- **Data safety form and privacy policy:** nothing new is collected, stored off the device or shared: OCR runs on the phone and the text stays there. The only new network activity is Google Play delivering a module, which the form and policy already describe for the translation module ("Google Play may download ScanPro's translation module"). Suggested policy sentence: *"For Kannada, Malayalam, Tamil and Telugu, ScanPro reads text with its own recognition engine on your device; Google Play may download that engine and the language data the first time you choose one of these languages. Your pages are not sent anywhere."* The Data safety answers stay as they are; re-check on the day. **Whoever edits `docs/privacy-policy/index.html` tells the coordinator**; this study did not edit it.
- **Phone step:** `PHONE_PASS.md` would need a step that times a real A4 page per script, checks memory, and checks the module download over Wi-Fi and in airplane mode afterwards.

## 7. What is not known

- Accuracy on **real photographs** of real documents (fonts, paper, shadows, curl, handwriting; handwriting will fail). The T76 bench ingests labelled photos but scores corners and filters; OCR scoring on real pages needs typed transcripts of a few pages per script.
- Time and memory **on a phone**, and with four threads.
- ML Kit Devanagari on the same pages (the `--keep` images and truth files are ready for it).
- The unmeasured engine size, the Tesseract4Android distribution channel and current version, and the model checksums against the official repository.
- Mixed-script lines, tables, columns and rotated text.

## 8. Recommendation

1. Run the real-photo set (T75) through this bench with typed transcripts for two or three pages per script, and time one page per script on the owner's phone (a prototype can be a throw-away app or the desktop `tesseract` over `adb`-pulled photos for accuracy, and a quick NDK build for timing).
2. If real-page CER is under about 10 % at phone-class speed (under about 10 s per page), build the `:ocr_indic` module and the per-script asset packs behind the language picker, with the chillu normalisation and the flattening step from the start.
3. Keep ML Kit for the other scripts; do not replace what works.
