# Scan and filter quality: why Auto enhance can spoil a good scan (research, 2026-12-15)

Research only: no app code was changed. Desktop renders (`scripts/scan-bench` compiles `MatFilters.kt` and `AutoEnhance.kt`
unchanged); nothing here was seen on a phone.

## 1. What was measured

38 real photos from the DocScanner dev split (handwritten 10, printed A4 9, receipts 9, textbook pages 10), each cut out by
the app's detector, shrunk to 1,600 px, then run through Auto, Colour and B&W with Enhance **off** and **on** (the app's
default is on). Differences, averaged per group (Enhance on against off):

| Group, filter | Darkest 1 % of tones | Edge sharpness (Laplacian variance) | Mean change in the image |
|---|---|---|---|
| Handwritten, Auto | 44 → 3 | 4,035 → 9,168 (×2.3) | 19.6 grey levels |
| Handwritten, Colour | 88 → 6 | 2,323 → 7,873 (×3.4) | 19.7 |
| Receipts, Auto | 16 → 1 | 2,508 → 3,892 (×1.6) | 17.5 |
| Printed A4, Auto | 18 → 3 | 4,905 → 7,343 (×1.5) | 6.8 |
| Textbook, Auto | 13 → 0 | 6,304 → 8,800 (×1.4) | 7.1 |
| Any group, B&W | 0 → 0 | about equal | 3.2–3.9 |

Reading it: with Enhance on, ink is pushed to pure black and edges become 1.4 to 3.4 times harder. B&W barely changes
(it thresholds anyway); Auto and Colour change most, and handwriting and receipts most of all.

Looking at the images (handwritten page D03_S3 and a 100 % crop of D01_S1, original | Enhance off | Enhance on):
off keeps thin strokes, the pen's blue, and clean white paper; on makes the strokes visibly heavier and darker, the blue
turns towards black, and the paper picks up a faint grey-cream cast. This matches the owner's feeling that Enhance
"disturbs the existing quality". The percentage of dark pixels is not a reliable thickness measure here (some "off"
renders are not flattened, so it moved the wrong way for handwriting); the pictures are the evidence for heavier strokes.

## 2. Why: two flatteners and two ink stretches in a row

`MatFilters.style` runs `AutoEnhance.apply` first, then the named filter. For Auto and Colour the filter then does the same
jobs again on the already-corrected page:

1. Enhance divides out the light with its own estimate (600 px copy, 21 px close) to a paper of 245, stretches ink to 28 when
   it is above 70, smooths noise on flat areas, and lifts glare and show-through marks.
2. `smartAuto` → `autoDocument` → `cleanPage` then runs `paperStats`, a **second** light division (`removeShadows`, a
   different estimator), a **second** ink stretch (`percentileOfInk`, 2 % quantile, to black) with `documentLevels`
   (white at 250), and a 0.80 text sharpen.

Two stacked estimators and two stacks of levels compound: ink is crushed past what either step intended, edges harden, and
small estimation errors from the first step (halos next to strokes, 245 against 250 paper) are baked in and amplified by
the second. The documented design (ARCHITECTURE.md §5, "Clarity: none in the step itself") assumes the filter keeps its
levels gentle, but the filter's own levels were tuned for an un-enhanced page.

The bench also rewards this. Its main score is text contrast against the unfiltered page with the target "never lower",
so harder ink always scores better, and nothing scores stroke weight, ink colour or halos. Its own numbers show the
side effect: clean synthetic page, Auto with Enhance on: 16 % of tones that should survive are clipped (original 0 %).
Enhance has never been compared with "off" on real photos with a score for naturalness; the T88 blind A/B kit compares
only against another app.

## 3. TapScanner and other scanners

TapScanner could not be installed or run here (cloud session, no phone), so **no hands-on comparison was made**. Public
pages ([Google Play listing](https://play.google.com/store/apps/details?id=pdf.tap.scanner),
[App Store listing](https://apps.apple.com/us/app/scanner-app-to-pdf-tapscanner/id1382564905),
[Reviewed.app](https://reviewed.app/app/pdf-scanner-app-tapscanner/)) only say it offers filters, black and white,
brightness and contrast and shadow removal; no independent image-quality test was found. A reviewer there notes that
keeping the image natural is often more useful than a dramatic look. What other scanners document:

- [CamScanner's manual](http://s.intsig.net/r/manual/CamScanner_Android3.0_en-us.html): five modes (original, lighten, Magic
  Color, greyscale, B&W); Lighten for bright colourful scans.
- Open-source scanners ([re-cam](https://github.com/Harshit-888/re-cam/pull/7), [quickscan](https://github.com/motiko/quickscan/pull/13)):
  one shared background estimate (dilate to remove ink, blur, divide), **Lighten as partial normalisation (about 72 %) so some
  shading stays**, Magic Color as flatten, unsharp mask and a tone curve, B&W as an Otsu or Sauvola threshold with a soft edge.
  ScanPro's B&W already uses Sauvola; the missing idea is a **partial, natural** option and a **single** flatten.

## 4. Recommendations, in order

1. **One flatten, one ink stretch.** With Enhance on, the named filters should start from the flattened page and skip their
   own `removeShadows` and ink-to-black stretch (keep only a light white point and the sharpen), or Enhance should stop at
   exposure and cast and leave flattening to the filter. Either removes the compounding. Smallest change, biggest effect.
2. **Gentler ink.** Do not force the darkest 1 % to 0: keep a floor of about 15–25 and keep the ink's hue (blue pen stays
   blue); cap the sharpen on handwriting and receipts, where edges already doubled.
3. **Until that is fixed, switch "Enhance photos automatically" off by default** (one line in settings defaults); Auto
   already flattens the light on its own. Existing pages keep their stored choice.
4. **Add a natural option**: a "Lighten" look at roughly 70–75 % normalisation (keeps paper tone and pen colour), and a
   before/after tap in the review so the user sees what Enhance does.
5. **Measure what matters**: extend `scan-bench enhance` with an on/off real-photo A/B scoring stroke width ratio, ink hue
   shift, halo energy and paper cast, add floors for them to `check-floors.sh`, then judge on a phone with the blind kit.
   OCR word accuracy on the phone is the real test of whether harder ink helps reading.

Limits: one dataset, 38 photos, 1,600 px, desktop JVM, no OCR, no phone screen, no TapScanner. The numbers show a clear
direction; the owner's phone check decides whether the look is better or worse.
