# Scan and filter pipeline audit: capture to exported page (2026-12-16, tip `8da93838`)

Method: code reading (file:line citations are repo-relative, at `8da93838`), the committed bench results, and new desktop
experiments on a scratch copy of `scripts/scan-bench` (app sources copied, three switches added to the copy of
`MatFilters.cleanPage`; repo left unchanged, `git status` clean apart from `research_notes/`). Experiment code:
`/tmp/claude-0/s/455063306718/scratchpad/bench/src/Exp.kt` (scratch, may be cleared; key tables are copied below).
Every number is desktop JVM and desktop OpenCV 4.9, not a phone. No OCR, no device, no TapScanner.

Pipeline in order (as of `8da93838`):
1. CameraX capture: 4:3, standard ~12 MP (4096x3072 target), HD up to 8000x6000, `CAPTURE_MODE_MAXIMIZE_QUALITY`, JPEG 97 (HD 98).
2. Live detection at 1280x960 analysis frames, detector works at 900 px long side; auto-capture waits for a steady, sharp frame.
3. Render (`ImageProcessor.renderPage`): page's bounding box region-decoded (power-of-two `inSampleSize`, then bilinear scale
   to the limit), perspective warp `INTER_CUBIC` (flat) or Coons-patch `remap` `INTER_LINEAR` (curved), then the look.
4. Look (`MatFilters.look`): optional finger/shadow clean-up → `AutoEnhance.apply` (if Enhance on and filter ≠ Original) →
   named filter (Auto/Colour/Grey/B&W/Whiteboard) → user tonal adjustments.
5. Stored page JPEG 96 at 3400 px (HD 4600; B&W 2200, HD B&W 3200).
6. PDF: page JPEG decoded again, scaled to `PdfQuality` (3400/2800/1400) and re-encoded JPEG 92/85/65; true two-tone B&W
   pages packed as 1-bit Flate.

## Where does quality get lost today?

### Takeaway
F636 removed the worst stack (the second ink-to-black stretch), but four stacked or lossy steps remain: (a) a second
full light division (`removeShadows`) in every document filter after Enhance's own divide, and a second divide in B&W;
(b) hard clipping of mid tones (Auto clips 32 % of the photo's mid-tone pixels to pure white/black on 126 real photos,
68 % on printed A4); (c) noise roughly doubled by the chain (paper noise 0.76 → 1.70) with sharpening on top; (d) a
double JPEG generation at export (stored q96, PDF re-encode) that costs 1–2.5 dB at High/Balanced and ~5.6 dB at Small.
Colourful pages (posters, brochures) are the scene the chain hurts most: Enhance lowers their text contrast.

### Cited Findings

**Capture (camera)**
- Capture uses `CAPTURE_MODE_MAXIMIZE_QUALITY` and JPEG 97 (98 in HD); standard targets 4096x3072 with closest-lower
  fallback; HD targets 8000x6000 with `PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE` — `app/src/main/java/com/example/scanpro/scanner/ui/CameraScannerScreen.kt:1313-1334`, `scanner/CaptureSizes.kt:24-29`.
- The only `FocusMeteringAction` in the camera is tap-to-focus (AF+AE at the tapped point, auto-cancel 3 s); there is no
  automatic AF/AE metering on the detected page before capture — `scanner/ui/CameraScannerScreen.kt:1786-1790` (grep for
  `MeteringPoint|FLAG_AE` finds no other use in `scanner/`).
- CameraX: a metering point can set AF, AE and AWB regions; with FLAG_AF it triggers an AF scan and locks focus; default
  auto-cancel 5 s — [CameraX FocusMeteringAction reference](https://developer.android.com/reference/androidx/camera/core/FocusMeteringAction).
- Frame selection: auto-capture and the manual shutter use preview-frame sharpness (variance of the Laplacian at 900 px,
  `BLUR_LIMIT` 87) and a steady-wait ring buffer that waits for a frame at least a share of the best recent one —
  `scanner/PageQuality.kt:41-46,116-164`, `scanner/ShutterSteadyWait.kt:11-35`. The captured still is re-scored on the
  page area (`photoSharpness`); if blurred, up to 2 extra shots within 1.5 s are taken and the sharpest kept (not with a
  flash that may fire, nor where a shutter sound is mandatory) — `scanner/ui/CameraScannerScreen.kt:1172-1198`,
  `scanner/CaptureAssist.kt:97-115,247-258`.
- Glare is detected live as a hint (`PageQuality.GLARE_*`, `PageQuality.kt:56-62`); Enhance's glare lift is off by default
  since R221 (`imaging/AutoEnhance.kt:129-133`).

**Detection and crop**
- Detector analysis size is 900 px long side (`scanner/DocumentEdgeDetector.kt:147`); sides are refined with subpixel
  peaks at that scale (`DocumentEdgeDetector.kt:985,1397`). No full-resolution corner/edge refinement on the captured
  still was found (grep `cornerSubPix|refineCorners` finds nothing). One pixel at 900 px ≈ 4.5 px on a 4096 px photo.
- Detection accuracy (committed): DocScanner dev 110/112 found, 97/112 under 2 % corner error, textbook 19/28 and S4
  (poor conditions) 20/28 under 2 % — `scripts/scan-bench/results/f548-docscanner-val.txt`. Held-out test (2026-12-09):
  44/48 found, 32/48 under 2 %; receipts 9/12 found, 7/12 under 2 %, IoU 0.59; textbook 4/12 under 2 % —
  `results/bench-2026-12-09-docscanner-test-heldout.txt:6-14`. Owner held-out 14: 5/14 under 2 %; multi-page stacks 0/3,
  curved 1/2 — `results/bench-2026-12-09-owner-test-heldout.txt:6-13`.

**Resampling (decode + warp)**
- Render decodes only the page's bounding box (`decodePageArea`), at the smallest power-of-two sample that keeps ≤ 2x
  the limit, then `Bitmap.scale` (bilinear) to the limit — `imaging/ImageProcessor.kt:481-546`. The limit applies to the
  axis-aligned box, so a tilted page's warped output is smaller than the limit.
- Flat pages: `warpPerspective(..., INTER_CUBIC, BORDER_REPLICATE)`; output size = mean of opposite edges, capped 5000x7000;
  no aspect-ratio correction from the homography — `ImageProcessor.kt:889-950`.
- Curved pages: Coons patch of four quadratic-Bézier edges, `remap(..., INTER_LINEAR)` in 128-row strips —
  `ImageProcessor.kt:723-777`. Arc-length spacing is along the 2D edge, not the 3D surface (foreshortening near a book
  gutter is not undone) — `imaging/CurvedPage.kt` via `evenlySpaced`.
- **Experiment (new, synthetic):** a 4400x6222 text page (8 pt at full size, 1/6 lines blue) warped into a 3000x4000
  "photo" with tilt (2x supersampled, σ 0.6 blur, noise σ 2, JPEG 97), then cut out; PSNR / gradient-PSNR against the clean
  page area-resized to the output size:

  | limit | app (bilinear pre-scale + CUBIC warp) | AREA + CUBIC | AREA + LINEAR (curved path) | AREA + LANCZOS4 | full-res CUBIC warp, then AREA down |
  |---|---|---|---|---|---|
  | 3400 | 25.59 / 23.22 | 25.59 / 23.22 | 24.41 / 21.42 | 25.74 / 23.34 | 25.59 / 23.22 |
  | 2200 | 26.35 / 25.35 | 25.81 / 24.43 | 24.58 / 22.31 | 26.18 / 24.95 | 27.27 / 25.74 |
  | 1400 | 24.51 / 26.08 | 24.96 / 26.30 | 24.62 / 25.04 | 25.02 / 26.57 | 31.90 / 32.69 |

  (Absolute PSNR is low because of the simulated blur, noise and JPEG; compare rows. The 1400 "app" row pre-scales directly,
  whereas the app would first use `inSampleSize` 2, so it overstates the app's loss there.)

**AutoEnhance (Enhance on by default)**
- Enhance estimates paper light on a ≤ 600 px copy (21 px close), divides the full page to paper 245, smooths flat areas with
  a 3x3 median only when full-size noise > 2.2, stretches ink to 28 when the 1 % ink level is above 70, lifts show-through
  (on by default) and re-applies a kept paper tint — `imaging/AutoEnhance.kt:36-77,266-323`.
- Enhance is on by default for new pages — `data/SettingsStore.kt:104`; `model/Models.kt:213-216`.

**Named filters (`MatFilters`)**
- After Enhance, Auto/Colour/Grey/Whiteboard still run `cleanPage`: white-balance gains, a **second** full light division
  `removeShadows` (600 px estimate, 7x7 dilate, median 9, σ 30 normalised convolution, divide to 255), levels with black
  point capped at 20 after Enhance (F636) and white at 250/246/244, then `sharpenText` 0.80/0.70/0.60 —
  `imaging/MatFilters.kt:191-217,591-640`; `ENHANCED_INK_CAP` `MatFilters.kt:914`.
- B&W ignores the `enhanced` flag: after Enhance it runs `removeShadows` again then Sauvola (k 0.07, window statistics on a
  ≤ 1000 px copy) plus a solid-ink rule at 128 with a 5x5 median — `MatFilters.kt:249-275`; `style` sends B&W through
  Enhance (`MatFilters.kt:72-83`).
- The optional "Remove shadows" adjustment runs `removeShadows` before Enhance, i.e. a third division when combined —
  `MatFilters.kt:61-66`.
- `sharpenText` is a luminance unsharp mask, σ = max(1, long side/1500) (≈2.3 px at 3400), clamped to the local min/max of
  the original (no halo overshoot) — `MatFilters.kt:476-520`.
- Grey = Colour then `RGB2GRAY` (no colour-aware conversion) — `MatFilters.kt:227-240`.

**Measured on real photos — new experiment** (DocScanner dev 112 + owner 14 photos with ink, page cut at ≤ 1400 px,
`RealBench.blindScores` plus new metrics; medians). `ring` = L* of paper 2–6 px outside strokes below far paper (positive
= darker ring); `clip%` = share of the photo's mid-tone pixels sent to L* < 1 or > 99 (note: "mid" also contains shaded
paper that should go white, so clip% overstates harm); `inkChr` = ink chroma.

  | variant (126 photos) | contrast | paper σL* | noise | sharp (Lap. var.) | clip% | ring | inkChr | ink L* |
  |---|---|---|---|---|---|---|---|---|
  | input (cut-out photo) | 26.9 | 3.61 | 0.76 | 1,795 | 0.0 | 1.01 | 6.8 | 52.1 |
  | Auto, Enhance off | 49.7 | 1.90 | 1.27 | 12,413 | 17.6 | 1.36 | 5.4 | 41.6 |
  | **Auto, current (Enhance on)** | 58.9 | 1.43 | 1.70 | 15,702 | 31.8 | 0.79 | 6.1 | 38.1 |
  | Auto, no 2nd flatten after Enhance | 59.3 | 1.51 | 1.82 | 15,570 | 26.7 | 0.75 | 6.1 | 37.6 |
  | Auto, sharpen x0.5 after Enhance | 57.9 | 1.40 | 1.59 | 13,302 | 31.0 | 0.78 | 6.2 | 39.4 |
  | Auto, no 2nd flatten + sharpen x0.5 | 58.1 | 1.48 | 1.68 | 13,415 | 25.4 | 0.73 | 6.2 | 38.9 |
  | Colour, Enhance off | 38.1 | 0.99 | 0.81 | 6,799 | 28.8 | 0.68 | 5.7 | 57.3 |
  | **Colour, current** | 58.0 | 1.15 | 1.45 | 15,381 | 38.9 | 0.55 | 6.2 | 39.2 |
  | Colour, no 2nd flatten | 59.0 | 1.50 | 1.77 | 15,036 | 26.2 | 0.74 | 6.1 | 38.4 |

  Per category (Auto, current → no 2nd flatten): printed A4 clip 67.6 → 62.2 %; textbook 50.1 → 43.6 %; handwritten
  15.3 → 12.6 %; receipts 8.9 → 6.4 %. Posters (n=2): contrast **off 47.3 vs current 32.9**, clip 0 vs 55 %; brochures
  (n=4): contrast off 44.3 vs current 39.8, clip 0 vs 28 %; textbook: off 55.4 vs current 50.6. Per photo, no-2nd-flatten
  changed Auto contrast by −0.4 to +3.5 L*; ring worse by +1.9 to +2.8 L* on owner-04/05/07 (colourful/brochure pages) and
  better by up to −0.7 on some DocScanner photos. Source: scratch `exp-real.txt` (run 2026-12-16, 2 min 54 s).
- Current committed run (`gradle -q run --args="enhance"`, re-run today, unchanged code): DocScanner dev 112, Auto local
  contrast median 59.4 (+32.1), noise 0.74 → 1.66, sharp 1,981 → 16,790, B&W paper σL* 5.45 and noise 8.44 (speckle);
  worst Auto paper photos D21-S3 (σL* 3.8 → 5.9, noise 6.1), D29-S3 — same values as `results/floors-enhance.txt` region.
- Synthetic (committed floors, Enhance on): Auto clips 14.25 % of tones that should survive on the *clean* page (original
  0 %); Grey keeps only 37 % of the faint marks (pencil + highlighter) against 107 % for Colour; B&W 51 % —
  `scripts/scan-bench/results/floors-enhance.txt` ("clean", summary).
- Synthetic with no 2nd flatten (new): colour error ΔE mean 3.4 → 2.4 (Auto and Colour), contrast 94.5 → 94.8, clip
  14.25 → 14.21 %, faint 107 → 106; marks: show-through residual dL Auto 1.24 → 1.51, Colour 0.85 → 1.49; glare-washed ink
  52.4 → 53.0 — scratch `synth-noflat2.txt` and marks run.
- F636 cost recorded: glare-washed ink contrast 78 → 52 (input 45), faint pencil in dark room 107 → 94 —
  `AUDIT_FINDINGS.md:207`; `results/floors-marks.txt` (glare_wash AUTO off 77.7 vs on 52.4).
- B&W with Enhance on merges strokes: fragmentation (components / truth) 0.64–0.70 with Enhance vs 0.90–1.20 without on
  pencil/light pencil in dim, low-contrast scenes; paper specks up to 1.09 % (pencil_light dim_noisy, on) —
  `results/t74-after.txt` (rows 2-40; recorded at T74, B&W path unchanged since).

**Export**
- Stored page: `saveJpeg(bitmap, destination, 96)` — `imaging/ImageProcessor.kt:120-126`; limits 3400 (HD 4600), B&W 2200
  (HD 3200), low-memory phones never HD — `ImageProcessor.kt:56-71`.
- PDF: `PdfQuality` HIGH 3400, BALANCED 2800, SMALL 1400 px (A4 ≈ 290/240/120 dpi) — `model/Models.kt:29-37`; JPEG 92/85/65
  — `imaging/PdfExporter.kt:58-70`; default `pdfQuality = HIGH` — `model/Models.kt:349`. Pages are re-decoded via
  `decodePageScaled` (power-of-two sample then bilinear) and re-encoded — `PdfExporter.kt:87,220-262`.
- HD pages (4600 px) are cut to 3400 at High: the extra HD detail never reaches a PDF (inference from the two caps above).
- B&W: tried at max(quality, 3200) for 1-bit Flate (`BILEVEL_DIMENSION` 3200, `PdfExporter.kt:62,212-222`), but a standard
  B&W page is stored at 2200 px (≈188 dpi on A4) and decoding never upscales (`decodeScaled`, `ImageProcessor.kt:574-626`).
- **Experiment (new):** 2550x3400 Auto-filtered dense text page, OpenCV libjpeg 4:2:0 (reference = filtered page before JPEG):

  | path | KB | PSNR | grad-PSNR |
  |---|---|---|---|
  | stored JPEG 96 | 3,053 | 39.77 | 51.50 |
  | single JPEG 92 | 2,365 | 38.94 | 46.66 |
  | 96 → 92 (app High) | 2,345 | 36.47 | 44.86 |
  | single 85 | 1,916 | 37.03 | 41.44 |
  | 96 → 85 | 1,904 | 35.16 | 40.63 |
  | Balanced: 96 → bilinear 2800 → 85 (app) | 1,220 | 32.65 | 34.41 |
  | Balanced: area 2800 → single 85 | 1,194 | 37.44 | 42.15 |
  | Balanced: area 2800 → single 90 | 1,391 | 39.44 | 45.44 |
  | Small: 96 → sample-2 + bilinear 1400 → 65 (app) | 207 | 25.66 | 26.78 |
  | Small: area 1400 → single 65 | 219 | 31.30 | 34.94 |
  | single 92, 4:4:4 chroma | 2,612 | 44.07 | 46.87 |
  | grey page: PNG 552 KB, grey JPEG 92 2,271 KB | | | |

  The page is denser than a real one (absolute KB are high); relative effects are the point.
- ML Kit: "each character should be at least 16x16 pixels", no benefit above 24x24; "poor image focus can affect text
  recognition accuracy" — [ML Kit Text Recognition v2](https://developers.google.com/ml-kit/vision/text-recognition/v2/android).

### Inferences
- **Remaining stacks after F636**: (1) Enhance divide + `removeShadows` divide in Auto/Colour/Grey/Whiteboard; (2) the same in
  B&W, plus Enhance's ink stretch before Sauvola (merged strokes); (3) Enhance ink stretch (to 28) + filter levels (black
  ≤ 20, white 250) — still two tone curves, though the second is capped; (4) sharpen: Enhance has none (ARCHITECTURE §5
  item 6), so only one sharpen remains — but the levels' contrast gain multiplies its visible effect; (5) noise: Enhance's
  median fires only above noise 2.2 and the ink stretch/levels/sharpen then amplify the rest (0.76 → 1.70 median).
- Most of the 8.7x Laplacian-variance rise is contrast, not sharpening: contrast rises ~2.2x (26.9 → 58.9), which alone
  scales Laplacian variance ~4.8x; halving the sharpen took 15.7k → 13.3k. So "harshness" is mainly tone (levels and clip),
  secondarily the 0.8 sharpen.
- Skipping the second flatten is not a free win: better colour (ΔE −1.0 synthetic), less clipping (−5 to −13 points real),
  same contrast, one full-size pass saved; but paper slightly less even (σL* +0.08), noise +0.12, and dark rings on
  colourful pages up to +2.8 L*. It needs a guarded version (keep it for pages where Enhance found much non-paper area).
- Hard white clip (levels to 250 after paper 255) is the main mid-tone loss: anti-aliased stroke edges and light grey graphics
  become pure white, which reads as jaggy, "photocopied" text at 100 % zoom. A soft knee (roll-off from ~235 to 255) would
  keep paper white while keeping edge grades.
- Colourful pages are mis-routed: `paperFraction ≥ 0.45` sends posters and brochures down the page path, where flattening
  treats coloured panels as shadow; Enhance off scores higher contrast on them.
- Curved (book) pages are softer than flat ones (LINEAR remap: −1.2 dB PSNR, −1.8 dB gradient-PSNR vs CUBIC at the same
  size) and keep gutter compression.
- At B&W's 2200 limit and on HD photos (8000 → 4600, ratio 1.7), pre-scaling before the warp loses ~0.9 dB versus warping at
  full resolution then area-downscaling; at standard 3400 there is no pre-scale and no loss.
- Export: the second JPEG costs 2.5 dB PSNR (High) and 1.9 dB (85) for under 1 % size saving, because the q96 stored page
  already fixed the blocks; at Balanced, bilinear 3400 → 2800 plus 96 → 85 costs 4.8 dB versus area-resize + single JPEG
  at a similar size; Small loses ~5.6 dB versus a clean area resize. 4:2:0 chroma subsampling costs ~5 dB PSNR on blue/red
  ink edges at q92 for +10 % size.

### Gaps
- No full-resolution real photos in the bench: DocScanner photos are 1280x960 JPEGs and owner photos 2000x1500 (checked with
  `file`), and pages are cut at ≤ 1400 px, so noise, sharpening (σ fixed at 1 px there vs 2.3 px in the app) and clipping
  are measured at ~1/2.5 of the app's working size. Results at 3400 px may differ.
- Android's Skia JPEG encoder and bilinear `Bitmap.scale` were emulated with OpenCV libjpeg and `INTER_LINEAR`; exact device
  numbers were not measured.
- No OCR word accuracy (needs the phone); no perceptual (human) rating; the ring and clip metrics are proxies.
- Whether CameraX's quality mode gets the device's multi-frame noise reduction on the owner's phone was not checked.

## Which steps are already measured in scripts/scan-bench, and what do the committed results say about weak scenes?

### Takeaway
The bench measures filters (enhance, t50, t74, marks, stage2), detection (extra/hard/real/docscanner/smartdoc), dewarp
finders (T103/T106/T121) and timing, but it scores contrast, colour error, clip and faint marks — not noise growth,
mid-tone clipping on real photos, halos, stroke weight, resampling sharpness or JPEG/PDF generation loss. Weak scenes:
dark room and glare-washed ink (filters), colourful posters/brochures (Enhance), receipts, textbook pages, poor light S4,
multi-page stacks and curved pages (detection).

### Cited Findings
- Modes: `enhance` (10 synthetic scenes: contrast vs unfiltered, CIE76 ΔE of 5 patches, clip%, faint marks; plus DocScanner
  dev local contrast and approximate ΔE and blind measures), `t50`, `t74` (B&W on weak ink, sharpen overshoot, coloured
  paper, 12 MP time), `marks` (finger, coffee stain, glare wash, show-through), `stage2`, `real`, `look` (A/B kit), `timing`
  — `scripts/scan-bench/README.md`; dispatch `src/Bench.kt:427-454`.
- The bench compiles `MatFilters.kt`, `AutoEnhance.kt`, `CurvedPage.kt`, `CurveDetector.kt`, `WhiteboardLook.kt` unchanged —
  `scripts/scan-bench/build.gradle.kts:16-21`. `ImageProcessor` (decode, warp, JPEG) and `PdfExporter` are not in the bench.
- Floors (Enhance on, synthetic): Auto contrast mean 94.5, dE mean 3.4 (worst dark_room 4.5), 0/10 scenes lower contrast;
  dark_room and dim_noisy have the lowest contrast (91.9 / 92.5) — `results/floors-enhance.txt` (summary).
- Marks floors: glare-washed ink contrast Auto off 77.7 vs on 52.4; show-through residual dL 1.24 (on) vs input 1.64 —
  `results/floors-marks.txt`.
- Timing (desktop, 3000x4000): Auto 403 ms on vs 296 off; B&W 296 vs 194; Whiteboard 439 vs 354 —
  `results/bench-2026-12-09-timing-head-run2.txt`.
- Dewarp/finder: classical detector 93/112 under 2 % on val; a UVDoc-fine-tuned finder 85/112 val but 9/14 vs 5/14 on owner
  held-out; parked — `results/t103-summary.txt`.
- Prior research ranked "one flatten, one ink stretch" first and asked for stroke width, ink hue, halo and paper-cast metrics
  with floors — `docs/planning/SCAN_QUALITY_RESEARCH_2026-12-15.md` §4.

### Inferences
- The `enhance` score's target ("text contrast never lower than unfiltered") still rewards harder tones; no floor guards noise
  growth (2.2x), mid-tone clip on real photos (32 %), or colourful-page contrast loss, which is why those regressions are
  invisible to `check-floors.sh`.
- Exporter quality (double JPEG, bilinear resize, 4:2:0, B&W at 188 dpi) has no bench at all; `ExportTimingTest` measures time
  only.

### Gaps
- No committed `real` results file for owner photos with the filter table (README says results may be committed as
  `results/real-<date>.txt`; none found).
- No bench scene for curved-page sharpness or gutter compression (CurvedBench exists, but no committed result summarising
  output sharpness was found).

## What do the export settings do to sharpness and file size?

### Takeaway
High (default) keeps 3400 px (~290 dpi A4) but re-encodes an already-q96 JPEG at q92 (−2.5 dB, ~same size); Balanced
adds a bilinear 3400 → 2800 resize (−4.8 dB vs a clean path at the same size); Small (1400 px, q65) is ~120 dpi and below
ML Kit's 16 px/character for 8–9 pt text. HD pages lose their extra detail at every PDF quality; B&W pages are stored at
only 2200 px, so their lossless 1-bit PDF picture is ~188 dpi.

### Cited Findings
- Caps and JPEG levels: see `model/Models.kt:29-37`, `imaging/PdfExporter.kt:58-70`, `ImageProcessor.kt:56-71,120-126`.
- F604: B&W pages that are truly two-tone go into the PDF as 1-bit Flate at full stored size; bench 1-bit 54 KB vs JPEG High
  ~740 KB for a 1556x2200 text page — `AUDIT_FINDINGS.md:491`.
- New JPEG experiment table above (single vs double generation, area vs bilinear, 4:2:0 vs 4:4:4).
- ML Kit 16x16 px per character guidance — [ML Kit Text Recognition v2](https://developers.google.com/ml-kit/vision/text-recognition/v2/android).

### Inferences
- Embedding the stored page JPEG bytes unchanged when the page is already within the quality's cap (High, standard pages)
  would remove the second generation entirely, at the stored file's size (≈ +30 % vs q92 in the experiment) — or store pages
  losslessly/at q98 and encode once at export. PDFBox `JPEGFactory.createFromStream` already embeds a JPEG stream as is
  (`PdfExporter.kt:170`), so pass-through needs no new dependency.
- At 8 pt on A4, x-height is ~1.5 mm; at 120 dpi (Small) that is ~7 px, under the 16 px advice; at 240 dpi ~14 px; at 290
  dpi ~17 px (arithmetic from the caps).
- Rendering B&W at 3200 (already `BILEVEL_DIMENSION`) and storing it as PNG/1-bit instead of JPEG 96 would raise B&W to
  ~275 dpi with no PDF size penalty (1-bit Flate scales with edges, not pixels) and remove JPEG ringing that `pack` must
  tolerate.

### Gaps
- Real-page PDF sizes per quality on a device were not measured here (the synthetic page is unusually dense).

## What quick, low-risk changes would most improve perceived quality, and what bigger changes are worth it?

### Takeaway
Quick wins are in resampling and export (no change to the look): cubic remap for curved pages, single JPEG generation,
area-resize at export, B&W at 3200 px. In the look, the best measured levers are a soft white knee instead of the hard
250 clip, a guarded skip of the second flatten after Enhance, and a smaller sharpen after Enhance. Bigger: page-aware AF/AE
metering, full-resolution edge refinement, colourful-page routing, an Enhance-aware B&W path, and new bench metrics.

### Cited Findings
- All numbers referenced below come from the tables in the first section (experiments of 2026-12-16) and the committed results
  cited there.

### Inferences
Ranked list (effect / risk / how to verify). "Look-neutral" means the filter look is unchanged.

**Quick, low risk**
1. *Curved pages: `remap` with `INTER_CUBIC`* (`ImageProcessor.kt:768`). Effect: +1.2 dB PSNR, +1.8 dB gradient-PSNR at
   the same size (book pages visibly crisper). Risk: very low (time +~20 % on that step). Verify: bench interpolation
   experiment; golden for curved crop; device check on a book page at 100 %.
2. *Single JPEG generation at PDF export*: pass the stored JPEG through when its long side ≤ the quality cap and quality is
   High (or store pages at q98/lossless and encode once). Effect: +2.5 dB at High, same file size class, faster export.
   Risk: low (size +~30 % if passing q96 through; keep q92 re-encode for Balanced/Small). Verify: PDF byte size and
   PSNR on 10 real pages; `ExportTimingTest`.
3. *Area (or mipmapped) downscale at export and render pre-scale* instead of bilinear `Bitmap.scale` for ratios > 1.2.
   Effect: Balanced +4.8 dB at ~same size; Small +5.6 dB. Risk: low (OpenCV `INTER_AREA` on a strip-sized Mat; memory).
   Verify: JPEG experiment on real pages; visual at 200 %.
4. *B&W rendered at 3200 px and stored lossless (PNG or 1-bit)*: ~188 → ~275 dpi on A4, smoother stroke edges, no JPEG
   ringing for `BilevelPdfImage.pack`. Risk: low-medium (memory on low-RAM phones — keep 2200 there). Verify: t74 frag/ink
   kept at both sizes; PDF size (1-bit Flate); OCR on device.
5. *Sharpen after Enhance x0.5–0.6* (amount 0.8 → ~0.45 in Auto). Effect: noise 1.70 → 1.59, Laplacian 15.7k → 13.3k, contrast
   −1.0 L*. Risk: low (look slightly softer). Verify: `enhance` floors (contrast stays above unfiltered), blind A/B.
6. *Use the 4:4:4 JPEG option where available* for colour pages at High. Effect: +5 dB on coloured ink edges, +10 % size.
   Risk: low, but Android's `Bitmap.compress` exposes no subsampling switch (would need libjpeg-turbo via OpenCV
   `imencode`, which the app already ships). Verify: size/PSNR on coloured-pen pages.

**Medium (change the look; device A/B needed)**
7. *Soft white knee instead of hard clip* in `documentLevels` (roll off 235→255 instead of clipping ≥ 250). Effect: expected
   large reduction of the 32 % (printed A4 68 %) mid-tone clip, smoother text edges, light grey graphics kept. Risk: medium
   (paper may look slightly off-white if the knee is too wide). Verify: add clip% on real photos as a floor; synthetic
   paper L stays ≥ 99.
8. *Guarded skip of the second flatten after Enhance* (skip `removeShadows` in `cleanPage`/B&W when Enhance ran and its paper
   share was high; keep it on colourful pages). Effect: ΔE −1.0, clip −5 to −13 points, one full-size pass (~tens of ms)
   saved. Risk: medium (rings +2–3 L* on colourful pages if unguarded; show-through residual +0.3). Verify: the scratch
   experiment's ring/clip table + `marks` + `stage2` floors.
9. *Colourful-page routing*: posters/brochures (high `colourfulFraction`) should take the photo path or skip Enhance's
   divide; measured Enhance contrast loss 47 → 33 (posters), 44 → 40 (brochures). Risk: medium (n=6 photos only). Verify:
   collect more owner colourful pages; `real` bench.
10. *Enhance-aware B&W*: skip Enhance's ink stretch (or the second divide) before Sauvola. Effect: expected fragmentation
   back from 0.64–0.70 towards 0.9 on pencil (less letter merging), fewer specks. Risk: medium (faint ink kept? t74 shows
   ink kept 100 % on either path). Verify: `t74` B&W table.
11. *Noise*: lower `NOISE_LIMIT` (2.2) or apply a light edge-preserving smoothing on flat paper before the levels (noise
   doubles today). Risk: medium (thin pencil). Verify: blind noise metric + t74 faint pencil.
12. *Grey filter keeps highlighter*: colour-aware grey conversion (e.g., luminance plus a saturation term) — faint% 37 vs
   107 for Colour today. Risk: low-medium. Verify: `enhance` faint% for GRAY.

**Bigger changes worth it**
13. *Page-aware 3A before capture*: once the page is steady, `startFocusAndMetering` with AF+AE (+AWB) points on the detected
   page (centre and corners), then capture. Effect: correct exposure for white paper on dark desks (less clipped paper, so
   faint pencil survives), sharper far corners on tilted shots. Risk: medium (shutter lag +100–500 ms, device variance;
   CameraX locks AF until cancel). Verify: device A/B of paper L histogram and corner sharpness; phone only.
14. *Full-resolution edge refinement after capture*: re-fit each side in a narrow band of the 12 MP still (the 900 px
   detector is ±4.5 px per analysis pixel). Effect: fewer desk slivers / clipped page edges. Risk: medium (time). Verify:
   DocScanner corner error on full-size crops.
15. *Warp at full resolution then area-downscale* for B&W and HD pages (where the box exceeds the limit). Effect: +0.9 dB at
   2200; larger when the ratio is bigger. Risk: memory (strip-wise warp needed). Verify: interpolation experiment.
16. *Aspect-ratio correction* from the homography (with an assumed focal length) instead of averaging edge lengths; and a 3D
   cylinder model for book pages (gutter compression). Risk: medium-high. Verify: synthetic tilted A4 aspect error.
17. *Bench additions* (prerequisite for 7–12): real-photo clip%, noise growth, ring, stroke-weight and ink-hue floors in
   `check-floors.sh`; an export bench (generation loss, size); a few full-resolution (12 MP) owner photos labelled with
   `labeller.html`.

### Gaps
- Effects of items 7, 10, 11, 13, 14 are expectations from code and the measured mechanisms, not measured outcomes.
- Every look change needs the owner's device check (CLAUDE.md: no smoothness or look claim from the cloud); OCR accuracy as
  the real test of "harder ink helps reading" is still unmeasured.
