# Camera and scanner modes: review against market practice (2026-12-17)

Read-only review based on code reading only. Nothing was built or checked on a phone. Paths are under `app/src/main/java/com/example/scanpro/`.

## 1. What each mode does today, and what is weak

- **Mode strip:** Document, ID card, Book, Text and QR (`model/Models.kt:91`). Receipt and Whiteboard were folded into Document (F513).
- **Document:** auto, manual or no edge detection (`CameraScannerScreen.kt:301`), auto-capture, flash, zoom, up to 100 pages (`model/Limits.kt:12`), the AUTO filter, and the hint pill with the glare icon (`:2203`). This mode is in good shape.
- **Book:** One page or Two pages, with A|B or B|A order and a split at the spine (`:1248-1275`). This matches vFlat-style apps. No issues found.
- **ID card, Front only and Both sides:** an ID-1 guide (ratio 0.63, `CameraOverlays.kt:200-208`) with everything outside it blacked out. Both sides puts the front above the back on an A4-shaped page (`IdCardComposer.kt:31-47`). Weak points:
  - (a) Auto-capture is turned off in ID mode (`CameraScannerScreen.kt:801-805`), although the card outline is already detected inside the guide (`:2039`).
  - (b) The hint pill, and with it the glare warning, is hidden in ID mode (`:2178`). Laminated cards are where glare hurts most.
  - (c) The card fills about 86% of the page width, so a print comes out about 2.1 times the real size, not 85.6 mm wide.
  - (d) The mode hint says "Front and back on one page" (`values/strings_scanner.xml:294`) even with Front only or Passport selected. The ID card intro also says "Scan the front, then the back" (`strings_intros_new.xml:24`).
- **ID card, Passport:** an ID-3 box (88/125 = 0.704, `CameraOverlays.kt:203`) that is almost the same shape as the card box, labelled "Photo page". It takes one page only (`CameraScannerState.kt:185`). The explainer art draws the open booklet with the two pages side by side (`core/designsystem/IntroArt.kt:202-222`). A real passport opened with its data page upright has the facing page above it, with the fold running across.
- **Text:** the same as Document, but the OCR text is copied (`work/ImportScanWorker.kt:122,170`).
- **QR:** reads codes from the Document camera frames.

## 2. Passport recommendation

**What to capture:** keep the data page, plus optional extra pages.

- Officials ask for the data page. The UK ID Check app needs the full page "including the 2 lines … at the bottom" (gov.uk). CamScanner's guide (2026-06-18) says to scan the bio page only.
- Indian offices, which matter for this app's languages, ask for the "first and last page" (Indian Embassy Paris, VFS UK) or the "first two and last two pages" (Passport Seva).
- So: the photo page first, then "Add page" for up to four pages. Each page is ID-3 shaped (125 × 88 mm, ICAO 9303 Part 4).

**Guide:** keep the kept window landscape, but draw the whole booklet held portrait (about 125 × 176 mm):

- the upper half as a faint dashed outline (the facing page, not kept), with the fold line across the middle;
- the lower half as the bright window with corner brackets;
- a dashed MRZ band in its bottom quarter with ghost `<<<` lines and the label "Two lines of letters here".

The box then reads as a passport at a glance, it matches how people hold one, and the MRZ cue answers the most common failure: the MRZ cut off (Onfido blog). The shape is my own design opinion: no SDK documents its overlay.

**Output:**

- **Default:** each page on its own, in original colour.
- **Option (owner decision):** the photo page and the last page on one A4 page, like Both sides.

**Also:** redraw `PassportArt` with the pages stacked vertically.

## 3. Ranked changes

| # | What | Where | Evidence | Effort | Risk | Owner decision? |
|---|------|-------|----------|--------|------|-----------------|
| 1 | Passport guide redrawn: portrait booklet, fold line, MRZ band | `CameraOverlays.kt` `IdCardFrame` | Owner complaint; gov.uk | M | Low (the crop is unchanged) | No |
| 2 | Passport "Add page" for the last pages, up to 4 | `CameraScannerState.kt:183`, `CameraScannerScreen.kt:2057` | Passport Seva, Indian embassies | M | Low | Yes (the limit) |
| 3 | Show the glare and too-dark hint in ID mode | `CameraScannerScreen.kt:2178` | Onfido and BlinkID glare detection | S | Low | No |
| 4 | Auto-capture in ID mode once the outline fits and holds steady | `CameraScannerScreen.kt:805` | Adobe Scan, iScanner, Onfido | S | Medium (false fires) | No |
| 5 | Fix the hint and intro text for each ID kind (6 languages) | strings | Code | S | Low | No |
| 6 | Redraw the passport intro art with stacked pages | `IntroArt.kt:202` | Geometry | S | Low | No |
| 7 | True-size print option for ID pages (85.6 mm on A4) | `IdCardComposer.kt` | Brother copiers' "2 in 1 ID" copy; iScanner | M | Low | Yes |
| 8 | Rename "Front only" to "One side" | strings | iScanner | S | Low | Yes |

## 4. Remove or merge

- Text mode overlaps Document (OCR plus copy). It could become a "Copy text" action after the scan; Lens keeps text under Actions. This is my opinion and needs the owner's decision.
- Keep Passport inside ID card; do not add a top-level mode.
- QR and Book are fine as they are.

Sources:

- https://www.gov.uk/guidance/using-the-uk-immigration-id-check-app
- https://blog.camscanner.com/2026/06/18/how-to-scan-your-passport-for-opt-pgwp-visa-applications-2026-guide
- https://www.adobe.com/devnet-docs/adobescan/android/en/scan.html
- https://iscanner.com/?p=2880 (2025-03-04)
- https://medium.com/onfido-tech/helping-people-verify-their-identity-first-time-bc27587907b
- https://documentation.onfido.com/sdk/android/7.4.0
- https://www.eoiparis.gov.in/page/passport_and_passport_related_service/
- https://portal1.passportindia.gov.in/AppOnlineProject/online/faqApplicationForm
- https://www.icao.int/publications/documents/9303_p4_cons_en.pdf
- https://support.brother.com (2-in-1 ID copy)
- https://support.microsoft.com/en-us/lens/microsoft-lens-for-android
