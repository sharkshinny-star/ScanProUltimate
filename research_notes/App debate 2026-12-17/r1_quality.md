# Debate round 1: scan and filter quality (2026-12-17, tip `befe8602`)

Scope: what still separates ScanAnyTime's output from the best scanner apps, measured where possible.
All numbers are desktop JVM (OpenCV 4.9, `scripts/scan-bench` copied to a scratch folder with experiment switches; no
repo file changed). Not seen on a phone. Real photos: DocScanner dev (1280 px) and owner photos (2000 px), so pages are
900-1700 px, not the app's 3400 px; see finding 8.

Experiment switches (scratch copies of `AutoEnhance.kt` / `MatFilters.kt` only):
- `noink`: Enhance's `stretchInk` skipped.
- `V1`: no Enhance stretch, filters use their own black point (no `ENHANCED_INK_CAP`).
- `toe 0.2` / `toe 0.4`: Enhance's stretch LUT keeps slope 1 above `k = paper - t*(paper - ink)`, so paper-near tones (grain)
  are not amplified; ink still goes to `INK_TARGET`.
- `V4`: toe 0.4 plus no per-channel step (neutral pixels only).

## Ranked findings

### 1. Enhance's ink stretch amplifies paper grain and halos (fix: toe-shaped stretch)
- **What:** `AutoEnhance.stretchLut` (`AutoEnhance.kt:1198`) maps ink→28 and paper(245)→245 *linearly*. Its slope near paper
  is (245-28)/(245-ink): about 1.9 for a typical ink level of 130. Paper grain is multiplied by that slope, and the filter's
  sharpen then works on it. The stretch fires on almost every real page: Enhance's ink level (1 % of the blurred 600 px copy)
  was above 70 on about 60 of 70 pages, so it is not a "hazy page only" step.
- **Evidence (fidelity, 70 pages, medians):**

  | variant | dEab | noise | halo99 | ink L* | handwritten noise | owner halo99 |
  |---|---|---|---|---|---|---|
  | base (Enhance on) | 11.6 | 1.37 | 5.7 | 0.1 | 2.06 | 7.9 |
  | Enhance off (plain) | 8.6 | 1.41 | 5.8 | 0.1 | 1.34 | 2.7 |
  | noink | 7.5 | 0.65 | 3.2 | 25.0 (handwriting 40) | 0.58 | 2.5 |
  | toe 0.2 | 11.6 | 0.66 | 3.6 | 0.1 | 0.63 | 2.4 |
  | toe 0.4 | 11.6 | 0.65 | 3.8 | 0.1 | 0.58 | 2.4 |

  `enhance` bench, DocScanner dev 112: noise 1.53 → 0.82 (input 0.74), paper ΔL 1.38 → 0.67, local contrast 57.8 → 51.5
  (input +26, no photo lower than the input except the one already lower). Synthetic: contrast mean 93.8 → 93.7, 0/10 scenes
  lower, **worst dE 4.1 → 8.3 (low_contrast)**: a floor to re-tune. `t74` B&W: pencil fragmentation 0.87 → 0.95-1.02 (closer
  to 1, fewer merged strokes), specks 0. `marks`: unchanged.
- **Looked at:** handwritten D05_S1 at 3×: base strokes bold, navy turned near-black, grey specks on paper; toe strokes
  slightly thinner, still dark blue, paper clean.
- **Rejected alternatives:** `noink` leaves handwriting grey (L* 40). `V1` (one stretch, in the filter) fails the synthetic
  low_contrast scene (Auto contrast 70, dE 32; Colour 48) and Whiteboard loses contrast on 19/112 photos.
- **Fix:** toe-shaped `stretchLut`/`stretched` with t ≈ 0.2-0.3, tuned on the dev split against the `enhance` floors; maybe
  keep the linear per-channel step only when the stroke cores are hazy (`inkLevel` > 100; synthetic low_contrast 126).
- **Gain:** about half the grain, a third less halo, same black text. **Risk:** hazy colour pages get less colour back.
  **Effort:** S. **Look change:** mild (cleaner paper, slightly lighter strokes). Owner A/B needed.

### 2. Page detection on the owner's own photos is the largest remaining quality gap
- **Evidence:** `results/t103-summary.txt`: classical finder 5/14 owner photos under 2 % corner error (DocScanner val
  93/112). Today's fidelity run: owner-08, 14 and 15 got no page; owner-01 cropped the notebook instead of the sheet
  (label 0.20-0.77 x), and owner-02 kept the whole frame with the wall tiles. SmartDoc dev: 565/639, but background05
  (clutter) 11/72. The default engine is `SCANPRO_NATIVE` (`data/SettingsStore.kt:80`), so this crop is what most scans get.
- **Fix:** the gated hybrid from T103 (learned finder only when classical is unsure): classical plus uvdoc are right on
  101/112 val, and uvdoc gets 9/14 owner photos. UVDoc weights have a licence blocker (DTD textures), so retrain on synthetic
  data plus the owner's own photos with consent. Tune on dev and owner-dev only.
- **Gain:** largest real-world effect: a wrong crop spoils every filter. **Risk:** new false pages (uvdoc gave 1 no-page
  crop). **Effort:** L. **Look:** none.

### 3. With Enhance on, Magic Colour is almost the same as Auto Clean, so there is no natural colour option
- **Evidence:** fidelity base: AUTO and COLOR rows match (detail 1.00/0.99, noise 1.37/1.37, ink 0.1/0.1, halo99 5.7/5.7).
  With Enhance off they differ (Colour handwriting noise 0.60, ink L* 28.5, halo99 0.4). Both cap ink at
  `ENHANCED_INK_CAP` after the same Enhance stretch (`MatFilters.kt:234`).
- **Fix:** make Magic Colour the Apple Notes Color / Genius Color look: Enhance flattening, toe stretch on neutral pixels
  only (V4), sharpen ×0.5. V4 numbers: dEab 11.6 → 7.5, chroma 1.13 → 1.11, noise 0.64, ink still dark (0.6 L*).
  Keep Auto Clean as the crisp look.
- **Risk:** V4's synthetic low_contrast dE is 29.6 (hazy colour patches not restored); allow per-channel restore only when
  the cores are hazy. **Effort:** S-M. **Look change:** yes; owner A/B.

### 4. Folds: Enhance leaves a band and the crease line; B&W draws the crease as a black line
- **Evidence:** synthetic folds on two real pages (`crease/`): Enhance removes the far shading but leaves a 1-2 mm grey band
  beside the crease and the crease line itself; Enhance off leaves the whole shaded half; **B&W turns a 15 % crease line into
  a solid black line across the page** (textbook D27).
- **Cause:** the light map is estimated at 600 px (close 21, σ 5, `AutoEnhance.kt:403`), so it cannot follow a sharp step.
- **Fix:** (a) edge-aware upsampling of the light map (guided filter on a text-closed 1200-1600 px grey) so a crease step is
  divided out; (b) for B&W, erase faint long lines (span > 40 % of the page, darker than paper by < 20 %, not periodic and
  not parallel to the edges like ruled lines). Google's FULL mode already does this with a model.
- **Risk:** ruled notebook lines and table rules. **Effort:** M (a), M-L (b). **Look:** yes. Needs the owner's folded-page
  photos; synthetic folds are only a proxy.

### 5. R328 poster wash-out is the shaded-page division, not the ink stretch
- **Evidence:** owner-07 viewed at full page: base, V1 and noink all wash the dark blue picture pale and mottled; only
  Enhance off is right. Owner-12 (colourful flyer) is fine in every variant (photo path).
- **Fix idea:** after Enhance, compare L* in the textured areas (`dropTexturedAreas` mask) before and after the division. If a
  large textured area was lifted by more than about 25 L*, it was a picture, not a shadow: fall back to the unflattened page.
  This is a self-check on the result, not a new classifier. Tune on the 12 shaded-path photos (dev) and owner-07.
- **Effort:** M. **Risk:** a real deep shadow over a photo. **Look:** only on affected pages.

### 6. The desktop bench does not compile at HEAD
- `66ab9b52` added `R.string.scan_a11y_issue_*` to `PageQuality.kt`; `scripts/scan-bench/stubs/com/example/scanpro/R.kt`
  lacks them, so `gradle run` and `check-floors.sh` fail. Fixed only in the scratch copy for this work.
  **Fix:** add the six constants. **Effort:** S. **Look:** none.

### 7. Smooth-tone clipping rises with Enhance, but the metric cannot tell a shadow from a picture
- Auto pclip 0.8 → 8.2 with Enhance on (printed_a4 7.9 → 34.7, textbook 4.6 → 12.4, owner 1.0 → 0.6). On documents that
  partly counts shadowed paper turning white, which is wanted. Owner pages (photos on pages) are not clipped.
- **Fix:** bench first: count clipping only inside picture areas (textured mask). Then, if it is real, add a soft knee above
  `FLATTENED_WHITE` (242) for textured pixels. **Effort:** S (bench). **Look:** none until proven.

### 8. Real-photo benches run at 1/3 of the app's resolution
- DocScanner photos are 1280 px and owner photos 2000 px, so cut-out pages are 300-1700 px. The app renders 3400 px pages
  from 12 MP. Per-pixel sensor noise and JPEG blocks are larger at full size, and `NOISE_LIMIT` (2.2 grey levels at full
  size) and grain numbers will differ. Sharpen σ scales with page size (`sharpenSigma`), so it is consistent.
- **Ask:** 5-10 full-resolution raw captures from the owner's phone (printed, handwritten, receipt, folded, poster) to repeat
  findings 1, 3, 4 and 5. **Effort:** S for the owner.

### 9. Capture: exposure is metered at one point, on a page that is mostly white
- `CaptureAssist.focusBeforeShutter` (`CaptureAssist.kt:224-245`) runs AF+AE at the page centre, one point. The burst only
  runs when the first photo is blurry (`MAX_EXTRA` 2, 1.5 s). There is no exposure bias for white paper: AE pulls a white page
  towards mid-grey, so Enhance probably has to lift the paper more, which brings more grain (not measured).
- **Fix:** an AE metering region over the page quad (2-4 points), and +0.3 EV when the page fills more than half the frame
  and no glare is detected. Cannot be measured here; device A/B (raw paper level and grain). **Effort:** M. **Look:**
  brighter photos.

### 10. Corner precision: sub-pixel refinement at full resolution would help only the tail
- SmartDoc dev: median corner error 0.15 % of the diagonal (about 7 px at 12 MP), mean 0.40 % (about 20 px: thin background
  slivers). The detector runs at 900-1280 px. A narrow-band edge re-fit on the full-size still would cut the tail, but the
  gross failures in finding 2 matter more. **Effort:** M. **Look:** none.

## Not re-measured here (already open)
- R327: High PDF pass-through (+3.7 dB, +36-39 % size), owner decision. 4:4:4 JPEG for colour pages (+3.7 dB on coloured
  edges, +28 % size).
- B&W on picture pages (owner B&W halo99 100, dcorr 0.34) is expected for a two-tone filter; an "anti-aliased grey B&W" was
  suggested before (report b4).

## What cannot be judged without the owner's phone
Full-resolution grain and halo (finding 8), real folds (finding 4), exposure (finding 9), and whether the owner prefers the
bold strokes of today's Auto or the toe variant (findings 1 and 3). Suggested A/B set: the same 6 photos rendered base / toe
0.2 / V4-Colour, shown side by side in the review.
