# Scan journey UI/UX audit (camera → review → filters → save → saved → document)

Date 2026-12-19, HEAD `0c003034`. Read-only; nothing in the repo was changed.

**Evidence.** Renders: I did not re-run Gradle. `app/build/screenshots/` already held Robolectric renders made today at
17:12–17:16 from `f5405e60`; `git diff f5405e60..HEAD -- app/src/main` is empty (the two later commits are records only),
so they show the current code. Viewed 12: `review_redesign_360x800`, `review_redesign_text200`, `review_redesign_320x568`,
`review_redesign_landscape`, `review_undo_chip_360x800` (Filters editor), `review_reorder_panel_from_menu`,
`review_quality_notice`, `scan_saved_sheet_ux3`, `r4_scan_saved_chips`, `scan_saved_320dp_2x_folder_sign`,
`document-page-light`, `intro_camera_document_light`.
**Not rendered, judged from code only:** the live camera screen (CameraX, no render exists), the Crop panel and the
Save step (step 3). Nothing here was seen on a phone; every item needs a device check before it is called done.
Paths below are under `app/src/main/java/com/example/scanpro/`.

**Taps today, one page, defaults:** shutter → "✓ 1" pill → Next → Save → Done on the saved sheet = 5 (4 to a saved file).
Adobe Scan / Lens reach a saved file in 3. Item 2 removes one.

Effort S = under half a day, M = about a day, L = several days. Every layout change needs its Robolectric layout test
(CLAUDE.md ground rule).

## Do first (top 8)

### 1. Filters editor: selected filter is marked with a tick badge (P3, P9)
- Screen: review step 2. Render `review_undo_chip_360x800.png` and `review_redesign_landscape.png`: the chosen tile has a
  blue ring plus an 18 dp tick disc top-right (`core/ui/FilterStrip.kt:206-213`). The owner's rule is no ticks; ChoiceCards
  already dropped them (R347).
- Change: remove the tick disc. Show selection as the 2 dp primary ring plus the name bar filled with `primary`
  (white text) instead of dark grey; unselected bars stay grey. Keep `selected` semantics for TalkBack.
- Effort S. Risk low (a test may assert the tick node; update it).

### 2. Main review: "Next" carries a tick and hides what will be saved (P1, P3, taps)
- Screen: review step 1. Render `review_redesign_360x800.png`: the only button reads "✓ Next" (`SaveLabel`,
  `scanner/ui/ScanReviewScreen.kt:1604`, used for Next at :1489). A tick on a button that does not finish anything reads
  as "done". The name, folder and format are invisible until step 3.
- Change: (a) Next shows a trailing arrow (`ArrowForward`), no tick; keep the tick-free label for Save too.
  (b) Above the button add one 40 dp summary line, e.g. "Receipt 19 Dec · Work · PDF" (2 lines allowed, no ellipsis), which
  opens the Save step when tapped. (c) Owner decision: when the name is automatic and the folder/format are the remembered
  ones, make the button "Save" with the summary line as the way into step 3; that takes the journey from 5 taps to 4.
- Effort S for (a), M for (b)+(c). Risk: (c) changes the three-step decision of 2026-12-18, so ask the owner; (a) and (b)
  are safe.

### 3. Save step and saved sheet cut the document name (P4)
- Screens: review step 3 and the Scan saved sheet. Code: the Name cell is half the row with `maxLines = 1` +
  `Ellipsis` (`scanner/ui/ScanReviewParts.kt:371-372`; side by side at `ScanReviewScreen.kt:1154`), so on 360 dp
  (about 150 dp of text) "Receipt Blue Bottle Coffee 2026-12-19" is cut. Render `scan_saved_sheet_ux3.png`: the name field
  shows "Receipt Blue Bottle Coffee 2026-12" (`feature/document/ScanSavedSheet.kt:494`, `singleLine = true`).
- Change: Save step: stack Name over Folder always (full width each), name up to 2 lines, and make Name a real inline text
  field (pre-selected, IME action Done) instead of a cell that opens a dialog: one tap less to rename. Saved sheet: allow the
  field to wrap to 2 lines when not focused (or show the full name as text above it).
- Effort M. Risk: 200 % text height on 320x568 (re-run `nothingIsCutOffAt200Percent…`); `nameAndFolderShareOneLine`
  test asserts the old layout and must be rewritten.

### 4. Filters editor: floating Undo pill covers the page and collides with "Original" (P8, P9)
- Screen: review step 2. Render `review_undo_chip_360x800.png`: a dark "Undo" pill sits on the bottom of the page beside
  the "Original" compare chip (about 40 dp gap, different heights and colours, different baselines), while an Undo arrow
  is also in the top bar (`ScanReviewScreen.kt:820-823`; chip in `ScanReviewParts.kt:741`). Two Undos, and one hides page
  content for five seconds.
- Change: drop the floating pill in the editor; keep the top-bar Undo and add Redo beside it (as the document top bar
  already has, F737-F740). Pulse the top-bar Undo once (scale 1 → 1.15 → 1, 200 ms, skipped with reduced motion) when a
  change lands. Keep "Original" alone at bottom-centre of the page as "Hold to compare".
- Effort S. Risk low; `aChangeShowsABoundedUndoChip…` tests need replacing.

### 5. Filters editor: page-by-page editing needs leave-and-reopen; "Apply to all" appears and vanishes (P5, P8)
- Screen: review step 2. The page strip is only drawn in the main step (`ScanReviewScreen.kt:1173`), so on a 10-page scan
  filtering each page differently is: ✓, tap thumb, Filters, … "Apply to all pages" only exists while pages differ
  (`:1378`), sits bottom-right as a text button with a double-tick icon, and gives no confirmation.
- Change: in the editor show a slim page pager under the title, "‹ Page 2 of 10 ›" (48 dp arrows; swipe on the page also
  turns it). Replace the conditional text button with a permanent two-segment control above the filters:
  "This page | All pages" (remembered per scan, default This page); choosing All pages applies the look and shows a
  snackbar "Applied to 10 pages · Undo". No tick icon.
- Effort M. Risk: Cancel must still restore every page (`ReviewEditorStart` already keeps all pages).

### 6. Camera: finishing is a small "✓ 3" pill, and it replaces the Auto/Manual switch (P2, P3, P9, thumb reach)
- Screen: camera, after the first page. Code: `scanner/ui/CameraScannerScreen.kt:3029-3049`: the right-hand slot shows a
  mint pill with a tick and a bare number; the word "Done" exists only for TalkBack. The same slot held Auto/Manual
  before the first page (`:3050-3067`), so that switch disappears mid-scan and is only in the ⋮ menu (`:2661`).
- Change: the right slot becomes the last page's thumbnail (48x62 dp, the stack look other scanners use) with a count
  badge and the label "Done" under it; tap opens review. Move Auto/Manual to a fixed place that never changes (a chip
  centred above the shutter, or the left of the top bar) so it is there before and after the first page.
- Effort M. Risk: the fly-to-counter animation targets `counterCenter` (`:3081`); landscape panel is 232 dp wide, so
  the layout test must cover it and Tamil at 200 %.

### 7. Filters editor: three sliders, three behaviours, no numbers (P5, P9)
- Screen: review step 2. Render `review_undo_chip_360x800.png`: brightness and contrast are icon-only vertical rails over
  the page with no value and no label; Saturation is a stock Material slider below (`ScanReviewParts.kt:411`) whose
  track is filled solid blue from the left to the centre at value 0, with a mint right half: it reads as "50 %", not
  "unchanged". Reset is a hidden double-tap on the rails and a "Reset" text button that appears only after a change.
- Change: one slider style for all three: centre-origin fill (nothing filled at 0; fill grows from the middle), a centre
  detent with a light haptic tick at 0, and a value bubble (+12 / −8) beside the thumb while dragging. Under each rail icon
  show the value in 11 sp once it is not 0. Tapping a rail's icon resets that slider (keep double-tap).
- Effort M. Risk: `theSliderMapsItsTrack…` and TalkBack action tests; draw the centre-origin track with a custom `track`
  slot rather than a new slider.

### 8. No first-time tips for the hidden gestures (P7)
- Screens: camera and review. Gestures with no visible hint: long-press a camera strip thumbnail deletes it
  (`scanner/ui/CameraCapturedStrip.kt:156-162`), long-press Rotate turns the other way (`ScanReviewSteps.kt:70-72`), drag
  a thumbnail to reorder (`ScanReviewScreen.kt:1184`), double-tap a rail to reset, press and hold for Original, pinch to
  zoom. `grep CoachMark` finds nothing in `CameraScannerScreen.kt` or `ScanReviewScreen.kt`.
- Change: use the shared `CoachMarks` once each, one at a time, never over the page centre: camera after the first
  capture ("Tap a page to check it · hold to remove"); review on first multi-page scan ("Drag pages to reorder");
  editor on first open ("Hold Original to compare · double-tap a slider to reset"). Each has "Got it", is remembered,
  and is re-armed by Settings → reset tips (`resetScanIntros`). Also give the camera thumbnail a visible 20 dp "×" corner
  button (inside a 48 dp target) so delete does not depend on a long press.
- Effort M. Risk: a tip must not block auto-capture or cover the shutter; add layout tests with the tip showing.

## Next

### 9. Main review has no visible page position or step (P2, hierarchy)
- Render `review_redesign_360x800.png`: the top bar is a back arrow and ⋮ only; the title exists for screen readers alone
  (`ScanReviewScreen.kt:806-808`). With 12 pages the user cannot tell which page is on screen without finding the ringed
  thumbnail, nor that a Save step follows.
- Change: centre the title "Page 2 of 12" (titleMedium) in the bar; the quality chip moves under the bar's start or onto
  the page's top-left corner. Number badges on thumbnails stay.
- Effort S. Risk: chip + title width at 200 % on 320 dp: let the chip win and the title drop to "2/12".

### 10. Reorder panel: two identical full-width blue buttons and number-only tiles (P2, P6, P9)
- Render `review_reorder_panel_from_menu.png`: "Done" and "✓ Next" are stacked, same colour and size; the reorder row
  shows "1 ‹ ›" boxes with no picture, directly under the thumbnail strip that shows the same pages.
- Change: while the panel is open hide Next (as Crop and the editor already do, `:1548`). Merge the arrows into the strip:
  larger thumbnails (72x96 dp) each with ‹ › under it, so there is one row, not two. Done becomes the only button.
- Effort M. Risk low; TalkBack order must stay.

### 11. Saved sheet does not say where the scan went, and the preview is small (P1, P6, P10)
- Render `scan_saved_sheet_ux3.png`: "Scan saved · 1 page · 182 kB" with a 60x78 dp thumbnail
  (`ScanSavedSheet.kt:264`); no folder, no format in the default state.
- Change: second line "PDF · in Work" (tappable: opens Move to folder). Thumbnail 84x112 dp with a page-count badge.
  Pull "Scan another" out of More options into a text button beside Done ("Scan another" | "Done"): the commonest next
  step after a receipt is the next receipt.
- Effort S. Risk: sheet height at 200 % on 320x568 (render `scan_saved_320dp_2x_folder_sign.png` already scrolls).

### 12. Saved sheet button hierarchy (hierarchy, P9)
- Render `r4_scan_saved_chips.png`: gradient "Share as PDF", grey "Copy text", outlined reminder chips, and a mint "Done":
  four button styles in one sheet, and the mint Done looks like the secondary brand colour rather than the way out.
- Change: two styles only: primary (gradient) for Share, tonal for everything else including Done; reminder and name chips
  share one outlined chip style and one row height (they already nearly do). Fade the cut-off chip edge on both sides.
- Effort S. Risk low.

### 13. Review action row: Delete beside Retake, colour as the only difference (P5, reach)
- Render `review_redesign_360x800.png`: five equal 56 dp actions; red Delete is one finger-width from Rotate and Retake.
  Delete does have a snackbar Undo (`:336`), which is right.
- Change: order Retake · Crop · Filters · Rotate · Delete (destructive last, at the edge, as Lens and Adobe Scan do), with
  a 12 dp gap before Delete. Raise the Undo snackbar to 6 s and say "Page 2 removed".
- Effort S. Risk: tests keyed on order; muscle memory for existing users (small).

### 14. Filter tiles: label bar hides the bottom third of the tiny preview (P6)
- Render `review_undo_chip_360x800.png`: tiles are 66 dp wide (`FilterStrip.kt:155`), the dark name bar covers about 30 %
  (45 % for two-line "Magic Colour") of each preview, and "Auto Clean" touches both edges of its bar.
- Change: name under the preview on the plain surface (12 sp, 2 lines, centred), preview 72x72 dp showing the centre crop
  of the real page; 4 dp side padding for the text. The row still peeks a fifth tile.
- Effort S. Risk: editor height at 200 % (test `filterTilesAreAbout72dpTall…`).

### 15. Clean-up chips look unselected-or-disabled and give no progress (P2, loading)
- Render: "Remove shadows" / "Remove fingers" are outlined grey `FilterChip`s (`ScanReviewScreen.kt:1358-1369`); selected
  state in M3 adds a tick (P3) and saturation/clean-ups "wait for the render" (`ScanReviewSteps.kt:137`) with no sign of
  work.
- Change: use the app's tick-free selected style (filled `secondaryContainer`, no leading icon). While the render is
  pending show a 2 dp indeterminate bar at the top of the page area after 300 ms. If Remove fingers finds nothing, say so
  in a snackbar ("No fingers found on this page").
- Effort S–M. Risk low.

### 16. Camera strip thumbnails are small and float over the viewfinder (P6, P8)
- Code: 48x62 dp thumbs (`CameraCapturedStrip.kt:152`) in a strip aligned bottom-start above the panel
  (`CameraScannerScreen.kt:2692-2700`), i.e. over the bottom of the live picture where the page's lower edge usually is.
- Change: with item 6 (last-page thumbnail in the bottom bar) the full strip can be shown only on demand: tap the stack
  to expand it as a row inside the panel. Removes the overlay from the viewfinder entirely.
- Effort M. Risk: depends on 6; `CapturedStripTest`.

### 17. Top-bar confirm in the editor is an unlabeled blue tick; cancel is an unlabeled × (P2, P3)
- Render `review_undo_chip_360x800.png`: "× Filters ↶ ✓". Whether × keeps or discards is not stated; ✓ is far from the
  thumb at the top-right of a tall phone.
- Change: bottom bar in the editor: "Cancel" (text) left, "Done" (filled, 48 dp) right, in the place Next occupies in
  step 1, so the primary action is always in the same spot. If Cancel would discard changes on more than one page, keep
  the existing restore but confirm with a snackbar "Changes discarded · Undo" rather than a dialog.
- Effort M. Risk: editor height budget on 320x568.

### 18. Save step preview is 240 dp (140 dp at big text) (P1, P6)
- Code: `ReviewSavePager` `requiredHeight(if (bigText) 140.dp else 240.dp)` (`ScanReviewParts.kt:786`). On an 800 dp
  screen there is room for more, and 140 dp at 200 % text makes the "preview before save" a stamp.
- Change: let the pager take the height left after name, folder, format and Save (min 200 dp, no fixed max), and at big
  text keep 200 dp and let the options scroll. Show "Page 1 of 3" and the estimated file size under it ("about 420 kB").
- Effort S–M. Risk: size estimate must be honest (label it "about").

### 19. Quality note sheet: "Keep" is a faint text button; wording could offer the fix (P2)
- Render `review_quality_notice.png`: "Retake" filled, "Keep" text; two issues listed as bare sentences.
- Change: buttons equal width, "Retake page 1" (filled) and "Keep as it is" (tonal). Put the amber dot on each issue line.
  For glare add the one-line tip "Tilt the phone or turn off the flash".
- Effort S. Risk low.

### 20. Landscape editor leaves the tools column half empty and drops "Apply to all" below the fold (hierarchy)
- Render `review_redesign_landscape.png`: filters, two chips stacked one per line, Saturation, then blank space.
- Change: chips side by side (FlowRow already; widen the column from 320 dp to 360 dp when the window is ≥ 800 dp wide),
  and pin the This page / All pages control (item 5) to the column's foot.
- Effort S. Risk low.

## Checked and found good (no change proposed)
- Delete in review is undoable from a snackbar; discard on leaving uses a decision sheet with Undo, not a vague dialog.
- Quality notes are a small chip, not a box over the page (`review_redesign_text200.png`); nothing is cut at 200 %.
- The page takes most of the screen in step 1 (about 70 % on 360x800, render).
- Format choice uses ChoiceCards with examples; the folder has a one-tap suggestion chip.
- First-run "How to scan" card (`intro_camera_document_light.png`) is clear, with Skip.
