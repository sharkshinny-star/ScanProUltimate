# UX round 2: the core journey, scan → review → save → share (2026-12-17, read-only, tip `0edd5f31`)

Scope: camera, review (as rebuilt in `770681a8`), crop, filters, naming, save, Scan saved sheet, export sheet, and the way back
to the document, for both engines. **Nothing was run on a phone; no Gradle.** Evidence is code (paths relative to
`app/src/main/java/com/example/scanpro/`) and renders in `app/build/screenshots/`. The `review_redesign_*`,
`scan_saved_*`, `u5_share_sheet_*` renders are from 2026-12-17 13:23-13:26, after `770681a8` (12:44), so they show today's
review. There is no camera render (CameraX does not run under Robolectric), so the camera was read from the code.
Fixture artefacts in renders (grey pages, blank filter tiles, "Automatic" name) are not counted as bugs.

Not repeated here: R1 UX findings 1-18 and decisions O1-O16 (`r2_final_report.md`), problems 1-18 of
`docs/AFTER_SCAN_JOURNEY.md`, the market notes and the camera-modes review. Owner decisions taken as fixed: review every
time, the slim Scan saved sheet, Google pages start as Original, edge sliders, no quality chips or blurry hint.

Effort: S under a day, M a few days, L a week or more. "Gen" marks a general-knowledge claim that was not re-checked today.

## 1. Tap counts for the five most common tasks

Counted from Home with the app open, to the end of the task. Typing is not counted. The target app in Android's share
sheet counts as one tap. Today's camera default is **Manual** (`scanner/ui/CameraScannerScreen.kt:276-277`, open owner
decision R223); the Auto figure is in brackets.

| Task | ScanAnyTime today | Google AI today | Best competitor (source) | After proposals P1-P5 |
|---|---|---|---|---|
| A. Scan 1 page, share as PDF | Scan, shutter, Done, Save, *wait: Home, then document + sheet*, Share as PDF, app = **6** (5) | Scan, Google shutter, Google Save, *copying*, review Save, Share as PDF, app = **6** (Google auto-capture: 5) (Gen) | Genius Scan: Scan, auto, ✓, Share, app = **4** (market notes 2c #20, inference); Adobe opens on the camera, so about 4-5 | **5** with Auto (P1); 4 with O6's "Open on the camera". The main gain is one screen change fewer (P2), not a tap |
| B. Scan 5 pages and save | Scan, 5 shutters, Done, Save, sheet Done = **9** (4) | Scan, capture, then Add page + capture × 4, Google Save, review Save, sheet Done = **13** (Gen: ML Kit's preview has Add page) | Adobe: on camera, auto × 5, thumbnail, Save PDF = **2** (Adobe help: auto-capture) | **4** (P1) |
| C. ID card, both sides | Home "ID card" chip, front, back, Done, Save = **5** (3) | No ID mode; the ID shortcut opens the ScanAnyTime camera | Adobe: ID card type, auto front, auto back, Save PDF = **2** (Adobe Android help) | **2** with Auto and P3 (chip, Save) |
| D. Retake one page (5-page scan, in review) | Thumbnail, Retake, shutter = **3** (2); after saving: page, Page options, Retake, shutter = **4** | Same in the review (Retake now goes via Google, `66ab9b52`) | Adobe: page, Retake, capture = 2-3 (Gen) | No change needed; parity |
| E. Rename and move to a folder | In review: Name, Done, Folder, folder, Done = **5**. In the sheet: name field, clear old name (about 2), keyboard Done, More options, Folder, folder, Done = **about 8**. From Files: ⋮, Rename, Rename, ⋮, Move, folder, Done = **7** | Same | Drive save screen: title, Location, folder, Select, Save = about 4-5 (market notes 1.1, Gen for the exact count) | Review **4**, sheet **6**, Files **6** (P5) |

What the table says: the app is at or near parity for A and D; it loses clearly on B and C because the camera opens in
Manual and the ID flow ends with a Done the app could press itself. The step that *feels* worst in A is not a tap: after
Save the camera closes, Home appears with a saving line, then the document opens and the sheet slides up
(`ui/ScanProApp.kt:318-339`): four screen changes in a few seconds.

## 2. Ranked proposals

### P1. Settle R223: Auto capture on by default for new installs
- **Screen:** camera.
- **Today the user feels:** "Why do I have to press for every page?" The steadiness ring that fills, the lock tick and the
  auto-capture haptic are built (`CameraScannerScreen.kt:866-869`, `:1474-1480`), but a new install never sees them,
  because the default went back to Manual in `8c617dc` without a record (R223, `AUDIT_FINDINGS.md:81`).
- **Change:** a fresh install opens in Auto, with the existing first-time line (`scan_guidance_auto_first`) and the
  Auto/Manual pill. Updated installs keep their saved choice. This is what F395 shipped and R165 asks to check on a phone.
- **Market:** Adobe Scan auto-capture is on by default and toggled on the capture screen (Adobe Android help); Genius
  Scan's auto-capture "helps to move to next page quickly" (App Store reviews); Google's scanner auto-captures (Gen).
- **Impact H · Effort S · Risk M** (false fires on a desk; R165 lists the check: ten pages, no surprise captures).
  **Owner decision: yes** (R223 is waiting for it).

### P2. One hand-off from Save to "Scan saved", without the Home detour
- **Screen:** review → (Home) → document + sheet.
- **Today:** Save closes the camera; the shell jumps to Home or Files to show a saving line (`ScanProApp.kt:318-324`);
  when the PDF exists the document opens and the sheet slides up (`:330-339`). If the user taps anything on Home in
  between, they get a "Scan saved · Open" message instead. It feels like the app is jumping around, and "where did my
  scan go?" is a known complaint in Genius reviews (market notes 2b).
- **Change (two sizes):**
  - (a) **M:** after Save, open one "Saving your scan" screen (the first page large, the strip below, "Making the PDF ·
    page 2 of 5", the name and folder) and go from there straight to the document and sheet. No Home in between.
  - (b) **L:** open the document and the Scan saved sheet at once, from the session's photos already on disk; Share as
    PDF shows a filling bar and, if tapped early, shares as soon as the PDF exists ("Will share when ready"). On failure
    the sheet turns into the existing Retry / Unsaved scans message. This fits with O1 (wait for the text).
- **Market:** Genius Scan and Files by Google land on the document straight after ✓ (market notes 2a #11); Adobe stays
  on its own screen while it saves the PDF (Gen).
- **Impact H · Effort M (a) / L (b) · Risk M** (a placeholder document must never be mistaken for a saved one; the
  worker stays the owner of the save). **Owner decision: yes** (changes the flow he knows).

### P3. ID card and passport finish by themselves after the last side
- **Screen:** camera, ID card mode.
- **Today:** Done stays disabled until both sides exist, then the status says "ID capture ready · tap Done"
  (`strings_scanner.xml:152`, `CameraScannerScreen.kt:1346`). The app knows the scan is complete and still asks for a tap.
- **Change:** when the back is captured and its crop is found (`idCropJobs`, `:1128-1129`), show "Both sides captured"
  for about 0.8 s while the two halves slide onto one page (the intro story art already shows this), then open the review
  by itself. Same for Passport at its page limit. The review's Retake on the composed page should offer "Retake front /
  Retake back" (check that `stashIdSides` makes that possible; not verified).
- **Market:** Adobe captures the first side, prompts for the second, then goes to the pages to edit and Save PDF (Adobe
  Android help, "Take scans").
- **Impact M-H · Effort S · Risk L-M** (someone who wanted to retake the back before Done does it in the review).
  **Owner decision: no.**

### P4. Edge sliders and crop corners fight Android's Back gesture
- **Screen:** review (Filters and Adjust tabs; Crop).
- **Today:** the brightness slider sits about 16 dp from the left edge (`review_redesign_360x800.png`), the contrast one
  the same from the right, and crop corners can sit at the edge too. No `systemGestureExclusion` exists anywhere in the app
  (grep). With gesture navigation, a slightly sideways drag on a slider can fire Back, which leaves the review for the
  camera (or asks "Quit scanning?" for Google pages).
- **Change:** `Modifier.systemGestureExclusion` on each slider's track (Android takes at most 200 dp per edge, so the
  middle of the track) and on a crop corner while it is dragged.
- **Market/evidence:** Android's gesture-navigation guidance and the `systemGestureExclusion` modifier; Android Image
  Cropper split its 200 dp budget the same way.
- **Impact M · Effort S · Risk L.** **Owner decision: no.** Device check needed (gesture navigation on, 6.1" and 6.7").

### P5. Naming and moving: fewer taps, no clearing by hand
- **Screen:** review Name and Folder, Scan saved sheet, folder picker everywhere.
- **Today:** in the folder picker, tapping an existing folder only copies its name into the text field; a second tap
  confirms (`core/ui/FolderPickerDialog.kt:89`, `:59`). The sheet's name field keeps the old name with the cursor where
  the finger landed, with no select-all or clear button (`feature/document/ScanSavedSheet.kt:258-266`), so a new name means
  deleting about 30 characters first. (The review's name dialog already selects all: `core/designsystem/Components.kt:199`.)
- **Change:** (a) tapping an existing folder commits it; the text field and its button are for a new folder only;
  (b) the sheet's name field selects all on first focus and has a clear (×) button.
- **Market:** Drive's title field with suggestions and a one-tap Location (market notes 1.1); the one-tap rename in
  Genius 8 and TapScanner's underlined title (market notes 2a #6).
- **Impact M · Effort S · Risk L.** **Owner decision: no.** Needs the layout-test rule (the picker is a dialog, not a slot).

### P6. Undo where the thumb is
- **Screen:** review.
- **Today:** Undo is in the top-right corner (`review_redesign_360x800.png`). On a 6.5" phone held in one hand, that is
  the hardest spot to reach, just after a slip on a crop corner, a filter or a slider.
- **Change:** after each change, a small "Undo" chip shows above the tool tabs on the thumb side for about 5 s. The
  top-bar Undo stays for TalkBack and keyboards.
- **Market:** the Material snackbar-with-Undo pattern (Gen).
- **Impact M · Effort S · Risk L** (it must not cover the filter tiles: needs a bounded size and a layout test).
  **Owner decision: no.**

### P7. Google engine: two review screens back to back
- **Screen:** Google's preview → "Copying photos…" → the app's review.
- **Today:** with Always, the user crops, rotates and filters on Google's preview and taps its Save, then gets the app's
  full review with another Save (`docs/AFTER_SCAN_JOURNEY.md` 3.1-3.3). That is two "check your pages" screens and two
  Saves for one scan; in task B it adds 1 tap per page.
- **Change (owner picks one):** (a) for Google pages only, the review opens with its tools folded ("Looks right? **Save**
  · Edit pages"); (b) Google pages follow "If needed" unless the user changes it.
- **Market:** no leader shows a second review after its own capture preview (Gen).
- **Impact M · Effort S · Risk M** (it revisits "review every time"). **Owner decision: yes.**

### P8. TalkBack: Auto capture and edge directions for people who cannot see the frame
- **Screen:** camera.
- **Today:** the hints are spoken through live regions (`CameraHints.kt:95`, `CameraScannerScreen.kt:1999`), but the
  guidance has no direction: "Point at document", "Move closer", "Align page" (`scanner/DocumentEdgeDetector.kt:125-136`).
  A blind user cannot tell which edge is cut off, and with the Manual default must also find the shutter.
- **Change:** when touch exploration is on, open in Auto whatever R223 decides, and add four directional lines from the
  detected outline against the frame ("Top edge cut off, move the phone up").
- **Market:** Microsoft Seeing AI's document mode speaks edge guidance (Gen, not re-fetched).
- **Impact M · Effort M · Risk L** (six languages to translate). **Owner decision: no.**

### P9. "Scan next" for a run of separate documents
- **Screen:** Scan saved sheet.
- **Today:** "Scan another" is under More options (`ScanSavedSheet.kt:365`), so ten receipts as ten documents cost 2 taps
  each just to get back to the camera.
- **Change:** a text button "Scan next" on the same line as Done (no new row; Share as PDF stays the only filled button).
- **Market:** Adobe keeps the user in capture between documents (Gen).
- **Impact M · Effort S · Risk L.** **Owner decision: yes** (it touches the slim sheet he defined).

### P10. One word and one icon for each action
- **Today:** Retake is a camera icon in the review (chosen because the circular arrow read as Rotate,
  `scanner/ui/ScanReviewScreen.kt:1283`) but `Icons.Default.Replay` in the document's page options
  (`feature/document/DocumentScreen.kt:1349`). "Share as PDF" (sheet), "Share PDF" (export sheet) and a bottom-bar
  "Share" that opens a sheet titled "Export "…"" (`u5_share_sheet_dark_2x.png`).
- **Change:** a camera icon for Retake everywhere; "Share as PDF" everywhere; title the export sheet "Share "…"".
- **Impact L-M · Effort S** (strings in six languages) **· Risk L.** **Owner decision: no.**

### P11. The Reorder tab repeats the strip
- **Today:** the strip already reorders with a long press and drag (`scanner/ui/ScanReviewParts.kt:223`), ⋮ has Move
  earlier/later (`ScanReviewScreen.kt:687-692`), and a fourth Reorder tab appears from 2 pages up (`:960`), so the tab row
  changes between 1-page and multi-page scans.
- **Change:** drop the tab; show "Hold and drag to reorder" once on the strip at 3+ pages; keep Move earlier/later as
  TalkBack actions on each thumbnail.
- **Market:** Drive 2025's strip doubles as drag-to-reorder (market notes 2c #4).
- **Impact L-M · Effort S · Risk L** (check what the Reorder panel offers for 20+ pages first). **Owner decision: light.**

### P12. Name suggestions from the read text
- **Today:** one automatic name; the text is read after the sheet shows (`0d5112c9`).
- **Change:** when the text arrives, two or three chips under the sheet's name field (first heading line, a merchant and
  total, the date). One tap renames.
- **Market:** Adobe's on-device OCR name suggestions, Drive's title suggestions (market notes 2b).
- **Impact M · Effort M · Risk L.** **Owner decision: yes** (new element in the slim sheet).

### P13. One strong button in the sheet
- **Today:** Share as PDF and Done are both full-width filled buttons at the top and the bottom (`scan_saved_card.png`).
- **Change:** Done becomes a tonal or text button in the existing theme colours, so the eye lands on Share. Emphasis
  only: no new colours.
- **Impact L · Effort S · Risk L.** **Owner decision: yes** (visible styling).

### A correction for O11 (not a new item)
The camera already vibrates when the page locks (`TextHandleMove`, `CameraScannerScreen.kt:869`) and on each
auto-capture (`LongPress`, `:1477`). Only the manual shutter has no haptic. Android's guidance is `CONFIRM` for a
completed action (API 30+), following the system touch-feedback setting.

## 3. Sketches for the top three

P1: camera, new install (bottom panel unchanged, only the default differs)
```
 ┌────────────────────────────────┐
 │ ✕   [Google AI]        ⚡  ⋮    │
 │                                │
 │   ┌──────────────────────┐     │
 │   │  outline locks: tick │     │   "Hold still, capturing…" (first time:
 │   │  ring fills, shot    │     │    the one-time Auto explanation)
 │   └──────────────────────┘     │
 │  [p1][p2][p3]                  │   strip, tap = review that page
 │ Document  ID card  Book  Text  QR
 │ [Gallery]   ( ◉ 72dp )  [✓ 3 Done]
 └────────────────────────────────┘   before the first page: [Auto ▾] where Done is
```

P2 (a): one hand-off screen after Save, then straight to the document and sheet
```
 ┌────────────────────────────────┐
 │        Saving your scan        │
 │   ┌──────────────────────┐     │
 │   │   page 1, large      │     │
 │   └──────────────────────┘     │
 │  [p1✓][p2✓][p3…][p4][p5]       │   ticks fill as pages are done
 │  Making the PDF · page 3 of 5  │
 │  Name: Invoice Acme 17 Dec     │
 │  Folder: Work                  │
 └────────────────────────────────┘
        ↓ PDF on disk (no Home in between)
 Document + "Scan saved" sheet: [ Share as PDF ]  Copy text  More options  Done
```

P3: ID card, after the back side
```
 ┌────────────────────────────────┐
 │  Back ✓  ·  Both sides captured │
 │   ┌──────────┐                 │
 │   │  FRONT   │  ← halves slide  │
 │   ├──────────┤    together      │
 │   │  BACK    │    (0.8 s; none  │
 │   └──────────┘    with reduced  │
 │                    motion)      │
 └────────────────────────────────┘
        ↓ review opens by itself
 Review: [Retake ▾ front / back]  [Delete]  [Rotate]  [ Save ]
```

## 4. Sources (searched 2026-12-17)

- Adobe Scan for Android, "Take scans" (ID card: first side, prompt for the second; auto-capture toggle; Save PDF):
  https://www.adobe.com/devnet-docs/adobescan/android/en/scan.html
- CamScanner ID card mode, front then back then review (vendor blog): https://blog.camscanner.com/?p=561
- Genius Scan App Store listing and reviews (auto-capture, batch, export): https://apps.apple.com/app/377672876
- ML Kit document scanner (modes, page limit, on-device): https://developers.google.com/ml-kit/vision/doc-scanner/android
- Android haptics principles and `CONFIRM`/`REJECT`: https://developer.android.com/develop/ui/views/haptics/haptics-principles ,
  https://developer.android.com/develop/ui/views/haptics/haptic-feedback
- Gesture navigation and `systemGestureExclusion` (200 dp cap): https://developer.android.com/training/gestures/gesturenav ,
  https://developer.android.com/reference/kotlin/androidx/compose/foundation/systemGestureExclusion.modifier ,
  https://github.com/CanHub/Android-Image-Cropper/pull/425
- TapScanner: no help centre or flow description found today; Play reviews describe a strong upsell
  (https://justuseapp.com/en/app/1382564905/pdf-scanner-app-tapscanner/reviews). Its review, filter and save screens
  remain unknown, so it is not used as the "best competitor" in the table.
- From the existing notes: `research_notes/Scan quality and after scan experience/market_after_scan_ux.md` (Drive, Genius,
  Adobe, TapScanner sections and the checklist in 2c).
