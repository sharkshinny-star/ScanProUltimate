# External best practice for mobile document scanning quality and filters (as of December 2026)

Scope: how leading scanner apps' filters behave, and the on-device technical state of the art, to guide an offline,
OpenCV-based Android scanner. Research done 2026-12-16 with about 22 web searches and page fetches. Many vendor pages are
undated help articles; older sources are marked. User opinions are marked as such. Several requested items (TapScanner,
Retinex, Su binarisation, show-through removal, super-resolution) have no verified source here and are listed under Gaps.

## 1. What visual targets do the best apps aim for per filter, and which defaults do they pick?

### Takeaway
The leading apps converge on a small set of looks: an "auto" or "colour enhanced" default that whitens the paper but
keeps colour, a greyscale or B&W text mode that clears the background, an untouched "original", and a photo mode. Most
choose the filter automatically per page (colour vs black-and-white content). Big-name apps now market one-tap AI
"fix everything" filters (CamScanner Omnifix, ML Kit's full mode) that remove shadows, stains and fingers. The engineers
behind Scanner Pro say outright that colour should be preserved even at the cost of leaving some shadow.

### Cited Findings
**Genius Scan (Grizzly Labs), official help, undated**
- Filters: None ("No filter will be applied"); Black and White (clears the background and converts to greyscale, with
  Soft and Strong variants); Color ("clears up the background but keeps the colors", Soft and Strong); Photo (boosts
  colours so photos look more vivid); Dark background ("clears the background and evens its color to contrast sharply
  with the light text", for light text on dark backgrounds); Auto (Android only), which "chooses the best filter to apply
  to the document". — [Genius Scan help](https://help.thegrizzlylabs.com/article/16-change-the-image-enhancement)
- Default behaviour: the app tries to detect the right filter automatically, greyscale for black-and-white documents and
  colour enhancement for colour documents. Users can set a default under Settings > General > Default Filter. —
  [Genius Scan help](https://help.thegrizzlylabs.com/article/16-change-the-image-enhancement)
- Note: Genius Scan's "Black and White" is really a cleaned greyscale, not a 1-bit threshold. —
  [Genius Scan help](https://help.thegrizzlylabs.com/article/16-change-the-image-enhancement)

**Adobe Scan, official iOS docs, undated**
- Filters: Original color ("to keep the colors as is"), Auto-color ("to let the Scan app make the adjustments"), Vintage
  look, Light text ("to highlight light text or drawings"), Crumpled (adds a crumpled paper texture), Warm color, Cool
  color, Grayscale ("to remove color"), Whiteboard ("to increase the contrast"). —
  [Adobe Scan: modify your scans](https://www.adobe.com/es/devnet-docs/adobescan/ios/en/modify.html)
- Cleanup tool: an eraser brush with "Fill with surrounding color" (the app picks the background) or "Fill with selected
  color" (colour picker or eyedropper). The default filter can be set under Preferences > Default Filter. —
  [Adobe Scan: modify your scans](https://www.adobe.com/es/devnet-docs/adobescan/ios/en/modify.html)
- Users have asked in Adobe's forum for an auto filter that removes shadows (a feature-request thread). —
  [Adobe community thread](https://community.adobe.com/questions-517/auto-filter-feature-to-remove-shadows-12781)

**Google ML Kit document scanner (Android; also behind Google's own scan flows), official docs, current**
- Three modes. `SCANNER_MODE_BASE`: "basic editing capabilities (crop, rotate, reorder pages, etc...)".
  `SCANNER_MODE_BASE_WITH_FILTER`: "adds image filters (grayscale, auto image enhancement, etc...)".
  `SCANNER_MODE_FULL` (the default): "adds ML-enabled image cleaning capabilities (erase stains, fingers, etc...)". Only
  full mode receives new major features through Play services updates. —
  [ML Kit document scanner](https://developers.google.com/ml-kit/vision/doc-scanner)
- Example captions show shadow removal, stain removal, finger removal and wrinkle removal. Models are downloaded through
  Google Play services ("Low binary size impact"), and the whole flow runs on-device. —
  [ML Kit document scanner](https://developers.google.com/ml-kit/vision/doc-scanner)

**CamScanner (press releases, so marketing claims)**
- Feb 2024: the "Magic Pro" filter was described as AI-powered. It automatically detects blur and shadows and removes
  them, and adapts to exam papers, invoices, memos and reports. —
  [GlobeNewswire, 2024-02-22](https://www.globenewswire.com/news-release/2024/02/22/2833742/0/en/camscanner-launches-magic-pro-filter-to-make-scanned-documents-perfect-with-just-one-click.html)
- June 2025: Magic Pro was renamed and upgraded to "Omnifix". Claimed features: lifting finger shadows, removing hand
  shadows and room glare from whiteboard and slide captures, moiré removal for printed material, "curved surface
  correction", "image impurity elimination" (folded or stained receipts), and brightness balance in low light. The
  release does not say whether processing is on-device or in the cloud. —
  [PR Newswire, Omnifix](https://www.prnewswire.com/news-releases/camscanner-upgrades-magic-pro-filter-to-omnifix-for-one-click-document-perfection-302492113.html)
- I found no official CamScanner page describing Magic Color, Lighten, B&W or Grayscale. Search results suggest those
  names may have been overtaken by the Magic Pro/Omnifix branding. —
  [Taiwan News](https://www.taiwannews.com.tw/news/6143480)

**Microsoft Lens (older docs; Lens's role is shrinking)**
- Capture modes on Android: Whiteboard, Document, Actions, Business Card, Photo. Document mode suits "small printed or
  handwritten words", forms, receipts and menus. —
  [Microsoft Lens for Android](https://support.microsoft.com/en-us/lens/microsoft-lens-for-android);
  [Microsoft Lens for iOS](https://support.microsoft.com/en-us/lens/microsoft-lens-for-ios)
- Whiteboard mode removes glare and shadows (older Office Lens material). —
  [Microsoft 365 blog (older)](https://www.microsoft.com/en-us/microsoft-365/blog/?p=15931)
- Whiteboard and document scanning is now also in the OneDrive app (Document, Whiteboard, Business Card, Photo). The
  source is a secondary site. — [veroniiiica.com (third party)](https://veroniiiica.com/microsoft-office-lens)

**Apple Notes / Files scanner**
- Four filters: Color, Grayscale, Black & White, Photo. Colour is the default, and the filter can be changed after the
  scan. — [Apple Notes user guide (Mac)](https://support.apple.com/en-kg/guide/notes/apdd655f4242/4.9/mac);
  [MacRumors (2017, older)](https://www.macrumors.com/how-to/ios-11-document-scanner-notes/)
- User opinion: Black & White gives the smallest files but "looked poor"; Grayscale is often recommended as the best
  balance of clarity and size. Users complained that scans became much larger after iOS 18. —
  [Apple Community: scans large after iOS 18](https://discussions.apple.com/thread/255814046)

**Readdle Scanner Pro (iOS, engineering blog)**
- B&W gives a strict two-tone image; Grayscale suits photos and illustrations with subtle tones. —
  [Readdle: change colour mode](https://readdle.com/scannerpro/how-to-change-color-mode)
- Full shadow removal ships only in B&W mode, because it "altered" colour appearance on colour documents. The colour
  path is: pre-processing (automatic white balance, statistics), then enhancement (shadow removal, brightness, contrast),
  then post-processing ("localized sharpening and subtle denoising"). A lightweight detector finds colour-dense areas,
  which get a coarser shadow pass. Guiding principle: "Preserve color where it matters", even if some shadows remain. —
  [Readdle: tech behind cleaner scans](https://readdle.com/blog/scanner-pro-shadow)

**vFlat Scan (books)**
- Automatically flattens curved book pages; two-page capture splits a spread into separate pages. The App Store reviews
  praise finger removal ("just too good"). One user said book scans still fail to give acceptable results "a good chunk
  of the time" (user opinion). OCR has a reported 100-page limit (user report). —
  [vFlat App Store listing](https://apps.apple.com/app/id1540238220)

**Scanbot SDK (a commercial SDK many apps embed): what a reference filter set looks like**
- Color Document Filter ("a good starting point for most use cases"); Color Document Shadow Removal Filter (removes
  shadows while keeping colourful elements, "usually whitens the paper"); Scanbot Binarization Filter (output `binary` or
  `antialiased`); Custom Binarization Filter with presets (preset1 for no shadows, presets 2 to 4 robust to shadows);
  Brightness; Contrast; Grayscale (optional auto-contrast); White Black Point (remap the value channel: below the black
  point becomes 0, above the white point becomes 255, linear in between). —
  [Scanbot iOS filters](https://docs.scanbot.io/ios/document-scanner-sdk/filters-and-image-processing/available-image-filters/)

### Inferences
- Defaults per content type, as the sources suggest: documents get an automatic colour/greyscale decision per page
  (Genius Scan, Adobe Auto-color, ML Kit auto enhance). Whiteboards get high contrast plus glare and shadow removal
  (Adobe, Lens). Photos get a "Photo" mode that boosts colour without flattening (Genius, Apple). Light-on-dark material
  gets an inverted-contrast mode (Genius "Dark background"). Receipts and handwriting were not given a distinct default by
  any official source found; Lens files them under Document mode.
- "Antialiased" binarisation (Scanbot) and Genius's greyscale "B&W" both suggest a strict 1-bit output is no longer the
  premium default for B&W. A cleaned greyscale with a white background and near-black ink reads better. Strict 1-bit
  suits only file size and fax-like needs.
- Visual target for the colour filter: the paper reaches near white (Scanbot notes the shadow-removal filter "whitens the
  paper"), while stamps, logos and highlighter colours keep their saturation (Readdle).
- Two features are now baseline for a premium-feeling scanner: an eraser that fills with the surrounding colour (Adobe)
  and finger and stain removal (ML Kit full mode, vFlat, CamScanner).

### Gaps
- TapScanner: no official filter documentation found.
- CamScanner's current filter list and exact visuals (Magic Color, Lighten): no official help page found.
- No source gave numeric targets (paper L* value, ink darkness, percentile clipping) for any app's filters.
- Whether Microsoft Lens mobile is formally retired in 2026 was not confirmed.

## 2. Which classic algorithms give the best quality per millisecond on a phone, and with what parameters?

### Takeaway
The proven classic pipeline is: estimate the smooth paper background at low resolution, divide the image by it, then
apply a white/black-point stretch, colour-preserving correction, light local sharpening and denoising. Scanner Pro ships
exactly this kind of hand-crafted, coarse-to-fine background model and fits it into about 400 ms at 12 MP on the GPU.
For B&W, Sauvola or Wolf thresholding with integral images costs about the same as a global Otsu threshold. Typical
parameters are w ≈ 15 px and k ≈ 0.2 to 0.5, with no consensus.

### Cited Findings
- Scanner Pro's shadow removal is classical, not a neural network. It models "the illumination background", assumes a
  roughly Lambertian page, and scales the result to a target brightness C. It works coarse-to-fine from about 32×32 up to
  full resolution, skips regions whose background estimate has converged, and runs a corrective pass when levels
  disagree. Runtime: about 10 s at 4032×3024 on the CPU, about 5 s after porting to Metal, and about 400 ms after mipmap
  traversal and skipping, which was the team's budget. — [Readdle engineering blog](https://readdle.com/blog/scanner-pro-shadow)
- Failure cases reported for that classical approach: ringing around text at folds, curved pages and textured
  backgrounds; inconsistent lighting across folds; washed-out logos, stamps and photos inside shadows; complex shadows on
  textured or coloured paper. The team plans lightweight learned models for shadow masks, background estimation and
  colour normalisation on fast devices, with the classical path kept as a fallback. —
  [Readdle engineering blog](https://readdle.com/blog/scanner-pro-shadow)
- White/black-point remap as a standard final step (Scanbot White Black Point filter). —
  [Scanbot filters](https://docs.scanbot.io/ios/document-scanner-sdk/filters-and-image-processing/available-image-filters/)
- Sauvola needs two user parameters (w, k), and there is no consensus on values. Badekas and Papamarkos found w = 14,
  k = 0.34 the best compromise; others use w = 15, k = 0.5. —
  [Géraud et al., IJDAR 2014 (older)](https://hal.archives-ouvertes.fr/hal-02181880/file/geraud.2014.ijdar.pdf)
- Integral-image Sauvola runs close to global Otsu and does not depend on window size (Shafait et al., SPIE 2008, older).
  — [Shafait, Keysers, Breuel 2008](https://www-live.dfki.de/fileadmin/user_upload/import/2676_FsDkTmbEfficientImplSpie2008.pdf)
- Multiscale Sauvola makes results "almost insensible to the window size whatever the object sizes", which helps when
  text size varies (headings vs body text). —
  [Lazzara and Géraud, IJDAR (older)](https://www.lrde.epita.fr/wiki/Publications/lazzara.13.ijdar)
- Wolf's variant takes the same (w, k) inputs. One binarisation package documents it as best-working, with a default
  k = 0.5. — [R image.binarization docs](https://search.r-project.org/CRAN/packages/image.binarization/image.binarization.pdf)
- A 2023 ICASSP paper and a 2023 Optical Review paper use classic background estimation (a selective median filter plus
  black-top-hat) for deshadowing; both are listed in a curated survey. —
  [Recommendations-Document-Image-Processing](https://www.github.com/ZZZHANG-jx/Recommendations-Document-Image-Processing)

### Inferences
- The ringing Readdle reports at folds is what any division by a smooth background produces when the background estimate
  is too smooth across a crease. Coarse-to-fine estimation with a convergence check is their mitigation. For an OpenCV
  app, the equivalent is a downscaled morphological close or median background, upsampled, with a per-pixel cap on the
  gain.
- Readdle's choice (full flattening only in B&W; a gentler, colour-protecting pass in colour mode) is directly
  transferable: detect saturated regions and limit the background division there.
- Apply sharpening locally (Readdle says "localized sharpening") and after illumination correction, so that it does not
  amplify the shadow edges. This is an engineering inference, not a cited benchmark.

### Gaps
- Retinex (single-scale or multi-scale), Su's binarisation and modern unsharp-mask halo control: no current, citable
  source was fetched in this session.
- Glare and specular removal: only vendor claims (Lens whiteboard, CamScanner Omnifix, ML Kit); no algorithm source.
- Show-through (bleed-through) removal: no source found.
- Multi-frame capture and super-resolution for documents on phones: no source found.
- No head-to-head millisecond table for Sauvola vs Wolf vs background division on a phone CPU.

## 3. Which offline learned models are realistic for an Android app, and what gains do benchmarks report?

### Takeaway
For dewarping, UVDoc (SIGGRAPH Asia 2023, MIT-licensed code, "relatively small") is the most practical open model. It
beats DocTr and DocGeoNet on the UVDoc benchmark, and PaddleX ships it as a 30.3 MB model (about 870 ms on a server CPU,
so expect slower on a phone). DocRes (CVPR 2024, MIT) is a single generalist model for dewarping, deshadowing, appearance,
deblurring and binarisation, but no size or runtime is published. For shadow removal, Samsung's LP-IOANet is the only
paper found that claims real-time mobile performance (768×1024 on a Galaxy S22 Ultra GPU). I found no released code or
licence for it.

### Cited Findings
- UVDoc: code under the MIT licence. Corrected UVDoc-benchmark results: UVDoc MS-SSIM 0.785 / AD 0.119, DocGeoNet
  0.706 / 0.168, DocTr 0.697 / 0.160, RDGR 0.610 / 0.280, DewarpNet 0.589 / 0.193, DDCP 0.585 / 0.290. —
  [UVDoc GitHub](https://github.com/tanguymagne/UVDoc)
- UVDoc's abstract describes the network as "relatively small" and claims state of the art on DocUNet. —
  [arXiv 2302.02887](https://arxiv.org/abs/2302.02887)
- PaddleX/PaddleOCR packages UVDoc as the "text image unwarping" module: 30.3 MB storage, CER 0.179 on DocUNet,
  19.05 ms on an NVIDIA T4 GPU and 869.82 ms on an Intel Xeon Gold 6271C CPU (inference only, without pre- or
  post-processing). — [PaddleX text image unwarping](https://paddlepaddle.github.io/PaddleX/latest/en/module_usage/tutorials/ocr_modules/text_image_unwarping.html);
  weights about 32 MB on [Hugging Face PaddlePaddle/UVDoc](https://huggingface.co/PaddlePaddle/UVDoc/tree/main)
- DocTr (ACM MM 2021): about 26.9M parameters. On DocUNet: MS-SSIM 0.511, LD 7.77, AD 0.404, CER 0.278 (per Polar-Doc's
  table). Other papers report 0.497 to 0.509 MS-SSIM depending on the evaluation protocol. —
  [Polar-Doc arXiv 2312.07925](https://arxiv.org/pdf/2312.07925); [DocTr arXiv 2110.12942](https://arxiv.org/pdf/2110.12942)
- DocRes (CVPR 2024): MIT licence. Tasks: dewarping, deshadowing, appearance, deblurring, binarisation, end2end. Uses a
  "Dynamic Task-Specific Prompt" concatenated with the input. It sets records on several dewarping, deshadowing,
  deblurring and appearance benchmarks, but trails the specialised GDB model on binarisation. Checkpoints (`docres.pkl`,
  `mbd.pkl`) are on OneDrive; no size or runtime is stated. — [DocRes GitHub](https://github.com/ZZZHANG-jx/DocRes);
  [DocRes arXiv 2405.04408](https://arxiv.org/html/2405.04408v1)
- Appearance enhancement (illumination correction), SSIM / PSNR on DocUNet and on RealDAE: Uni-DocDiff (ACM MM 2025)
  0.7682 / 18.22 and 0.9485 / 24.97; DocRes 0.7598 / 17.60 and 0.9219 / 24.65; GCDRNet (TAI 2023) 0.7658 / 17.09 and
  0.9423 / 24.42. The scraped table had misaligned columns, so verify against the papers. —
  [Recommendations-Document-Image-Processing](https://www.github.com/ZZZHANG-jx/Recommendations-Document-Image-Processing)
- The 2026 dewarping state of the art in the same survey: SyntheticDoc (ECCV 2026, by the UVDoc authors) reaches DocUNet
  MS-SSIM 0.558, LD 5.98, AD 0.252; AADD (AAAI 2026) and D2Dewarp (CVPR 2026) are also listed. The survey names no model
  as mobile or lightweight. —
  [Recommendations-Document-Image-Processing](https://www.github.com/ZZZHANG-jx/Recommendations-Document-Image-Processing);
  [SyntheticDoc arXiv 2609.15503](https://arxiv.org/pdf/2609.15503)
- LP-IOANet (Samsung, ICASSP 2023), shadow removal: runs a small encoder-decoder with input and output attention at
  192×256, then a device-optimised Laplacian pyramid upsamples 4× to 768×1024. It reports a 35% relative MAE improvement
  over BEDSR, about 3× faster upsampling with about 20× fewer GFLOPs than existing upsamplers, "nearly 85 FPS" at high
  resolution, and "the only solution that performs real-time on mobile devices". Measured on a Galaxy S22 Ultra GPU.
  Model size is not stated in the text. —
  [Samsung Research blog](https://research.samsung.com/blog/LP-IOANet-Efficient-High-Resolution-Document-Shadow-Removal)
- Google ships its learned cleaning models (stains, fingers, shadows) through Play services rather than in the app. —
  [ML Kit document scanner](https://developers.google.com/ml-kit/vision/doc-scanner)

### Inferences
- The pattern that makes learned enhancement affordable on a phone is the one LP-IOANet and Scanner Pro share: run the
  expensive estimation at low resolution (192×256 to 32×32) and transfer it to full resolution with a cheap upsampler or
  pyramid. An OpenCV app can do the same with a tiny TFLite/LiteRT background-estimation net plus its existing division
  step.
- UVDoc at about 30 MB is a realistic optional download or a separate dynamic feature module for book pages. At 870 ms on
  a server CPU, expect several seconds per page on mid-range phone CPUs unless it runs on the GPU or NNAPI delegate with
  quantisation. This is unmeasured: benchmark it on a device before committing.
- DocRes is attractive (one model, MIT) but has no published size or speed. Treat it as a quality reference or offline
  teacher, not a shipping model, until measured.
- Code under MIT does not guarantee the trained weights are licence-clean. Training data provenance (Doc3D and others)
  should be checked before commercial use.

### Gaps
- Model sizes and phone runtimes for DocRes, DocTr and UVDoc's original weights: not published in the sources fetched.
- Licence of the PaddlePaddle UVDoc weights and of LP-IOANet (code availability not confirmed).
- No source found for small document U-Nets already packaged as TFLite/LiteRT, or for on-device document super-resolution.
- DIR300 numbers for UVDoc and DocRes were not extracted.

## 4. What do users most often complain about after scanning, and which post-scan features do they value?

### Takeaway
Users' complaints (opinions from forums and review aggregators) cluster around auto-enhancement that cannot cope with
uneven light (washed-out or too-dark areas), blur, scans too light or jagged, missing manual brightness and contrast
controls, and file sizes too big to send. The features they praise are book flattening, finger removal, the choice of
filter after capture, and greyscale as a size/quality compromise.

### Cited Findings (user opinion unless stated)
- Adobe Scan, Android: the left side of pages comes out "blurry, severely faded or completely washed out", reported as
  persisting since 2019. The app fails to compensate for "even the slightest variations" in lighting. —
  [Adobe community: poor image quality](https://community.adobe.com/questions-517/poor-image-quality-in-adobe-scan-android-10270)
- Adobe Scan: scans too dark even in good light, worse after an update. —
  [Adobe community: scans too dark](https://community.adobe.com/questions-517/scans-too-dark-even-when-taken-in-good-light-10465)
- Adobe Scan: a user wanted "More/less contrast" controls and switched to CamScanner. —
  [Adobe community: poor image quality](https://community.adobe.com/questions-517/poor-image-quality-in-adobe-scan-android-10270)
- Adobe Scan: green and red pen marks not captured properly (thread title). —
  [Adobe community](https://community.adobe.com/questions-517/adobe-scan-not-capturing-green-and-red-pen-markings-properly-1553036)
- Genius Scan: "Scans are too light", "jagged lines", poor low-light results; users want in-app brightness and contrast
  editing. This is an automated summary of reviews, so weak evidence. —
  [Justuseapp: Genius Scan reviews](https://justuseapp.com/en/app/377672876/genius-scan-pdf-scanner/reviews)
- File size: Dropbox Scan files were more than twice as big (1.5 MB vs 525 KB) at highest quality. iScanner reviewers
  said files were too big to send online. iOS 18 Notes scans got much larger. —
  [Dropbox forum](https://www.dropboxforum.com/t5/Latest-news/What-s-new-Scanner-App/m-p/466628);
  [Capterra iScanner](https://www.capterra.com/p/10005668/iScanner/reviews/);
  [Apple Community](https://discussions.apple.com/thread/255814046)
- Praise: vFlat's flattening and finger removal ("just too good"). —
  [vFlat App Store](https://apps.apple.com/app/id1540238220)
- Vendor view (not user opinion): the classical colour path washes out logos, stamps and photos in shadow, so Readdle
  holds back flattening on colour pages. — [Readdle engineering blog](https://readdle.com/blog/scanner-pro-shadow)

### Inferences
- The most damaging failure is a non-uniform result: one side washed out and the other fine. A robust illumination
  flattening step plus a gain cap matters more than a fancier binariser.
- Over-processing of colour (pen colours, stamps and highlights lost) is a recurring theme in both user and vendor
  sources. The default should protect saturated ink.
- Users want quick manual overrides after the automatic filter: a brightness/contrast (or white/black point) slider, a
  filter switch after capture, an eraser.
- Sensible default compression (greyscale JPEG at moderate quality, 1-bit only on request) answers the file-size
  complaints without a visible quality loss. This is an inference, not a measured result.

### Gaps
- No systematic, quantitative review study (for example, coded app-store complaints by category) was found. The evidence
  here is anecdotal and partly old (2019 to 2020 forum threads).
- No sources on file-naming complaints or on which post-scan features (OCR, naming, sharing, splitting) users value most
  in 2026.
