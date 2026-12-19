# UI/UX audit: everything except the scan journey (2026-12-19, checkout 0c003034)

Method: fresh Robolectric renders (`-Pscanpro.screenshots=true`: ScreenScreenshotTest, ToolsScreenshotTest,
FilesAccessScreenshotTest, SettingsPagesScreenshotTest, EditPdfScreenshotTest; 155 PNGs in `app/build/screenshots/`,
not committed) plus code reading. 18 renders viewed. Not rendered, code only: PDF viewer, merge/split/compress/protect/
sign/stamp tool pages (no screenshot test exists for them), kept scans, intro. Nothing seen on a phone.
Render run: 141 tests, 4 failed, all `ScreenScreenshotTest.filesSelection*` (the test taps a title to select, but a
long-press now opens the actions sheet, so `03c/13i` are missing and `03d-files-list-selection` shows the sheet, not
selection). That is a stale test, not an app bug; fix it with item 3.
Paths: `S/` = `app/build/screenshots/`, `F/` = `app/src/main/java/com/example/scanpro/feature/`.

Ranked by user impact. Items 1-8 are "DO FIRST".

## DO FIRST

1. **Document page at 200 % font: title cut to "Acme Sup…", preview shrinks to about a third** (P4, P6)
   - Now: `S/13c-document-text200-light.png`: title one line with an ellipsis while pencil, star and menu take 60 % of
     the bar; preview about 230 dp tall with roughly 100 dp of dead space under the thumbnails; "All pages" row gone.
   - Change: at fontScale > 1.3 move the title out of the bar onto its own full-width line under it (up to 3 lines,
     tap to rename, so the pencil icon can go); let the preview take the leftover height (weight 1, min 320 dp);
     put folder chip, meta and tags on one horizontally scrolling line.
   - Effort M. Risk: document layout tests (`document-page-200*`) need new sizes.

2. **Selection uses tick badges in Files, Phone files and Organise** (P3 "clear selection, no ticks", P9)
   - Now: `S/files-04-selection-light.png` (blue tick badge on the icon + border + fill),
     `F/library/DocumentCards.kt:127-136` (SelectionBadge tick), `core/ui/FileItem.kt:127`,
     `F/tools/pages/PageOrganizerGrid.kt:272,290` (empty radio / CheckCircle under every page),
     `F/library/DocumentActionsSheet.kt:83` ("Select" row with a tick-circle icon).
   - Change: one selection look app-wide: 2 dp primary border + tinted fill + a numbered pill (1, 2, 3 = pick order,
     which is also the merge order). Drop the tick and the always-visible empty radio circles. One shared
     `SelectionMark` composable in `core/ui`.
   - Effort M. Risk: tests that look up `lib_cd_selected`; keep the content description on the new mark.

3. **Selection actions sit at the top, out of thumb reach, and only offer Merge and Share** (P5, thumb reach)
   - Now: `S/files-04-selection-light.png`: "2 selected · Merge · share icon" in a bar at the very top of a 800 dp
     screen; Move, Delete, Favourite are not reachable from it in Phone files.
   - Change: keep the "N selected ✕ / Select all" count at the top, move actions to a bottom bar that replaces the
     nav bar while selecting: Share, Merge, Move, Delete (labelled icons, 64 dp), overflow for the rest. Same bar in
     Files (Processed and Phone) and Recycle bin. Delete gives a snackbar with Undo.
   - Effort M. Risk: bar height must be fixed (ground rule F294) and needs a layout test at 200 %.

4. **Organise pages: the page-number badge covers the page, Save is top-right, "Save (7)" is unclear** (P8, P9, P2)
   - Now: `S/20-organiser-light.png`: dark number circle sits on the heading of every page
     (`PageOrganizerGrid.kt:240`, `Alignment.TopStart`); Save is a pill in the top bar while every other tool page
     has a full-width bottom button (`F/tools/ToolPage.kt:149-176`); "Save (7)" with one page marked Removed.
   - Change: number goes in the card footer (where the empty radio is now: "1", then the ⋮); bottom action bar as on
     ToolPage with the label "Save 6 pages" and a support line "1 page removed · Undo"; keep Undo in the top bar.
   - Effort M. Risk: organiser bar tests (`organise_pages_*`), 3-column mode footers get tight: number + ⋮ only.

5. **Edit PDF: Save is an unlabelled tick, the floating menu and the tip cover the page, size stepper clipped** (P2, P8)
   - Now: `S/edit-pdf-01-main-light.png`: top-right green tick circle is the only way to save; the Edit/Format/
     Delete/More pill sits over the text above the selected paragraph; a dark tip box covers the bottom of the page;
     the font-size control is cut at the right edge ("— 1 ⌄", no plus visible); empty band under the format row.
   - Change: replace the tick with a "Save" text button (same pill as Organise today, or the bottom bar of item 4);
     place the floating menu on whichever side of the selection has free space and never over the selection's own
     paragraph block; show the tip once (P7) as a dismissible line inside the bottom panel, not over the page;
     make the format row scroll with a fade edge or shrink buttons to 44 dp so the stepper fits at 360 dp.
   - Effort M. Risk: Edit PDF is under active work by another agent; coordinate before touching `EditPdf*.kt`.

6. **Files opens with five empty folders and one document visible** (hierarchy, P6)
   - Now: `S/03-files-light.png`: chips row, count/sort row, "Folders" with 5 tiles each saying "0 documents" plus a
     dashed "New folder" tile fill 60 % of the screen; the first document card starts at 1,380 px of 2,400 and its
     grid neighbour cell is empty.
   - Change: folders become one horizontally scrolling row of compact chips (icon, name, count; count hidden when 0)
     ending in "+ New"; "See all folders" opens the tile grid. Merge "6 documents" into the sort row. Result: 4 grid
     documents visible on first paint at 360 x 800.
   - Effort M. Risk: `FilesTopBarLayoutTest`, folder drag-and-drop targets if any rely on tiles.

7. **Phone files: words broken and cut in the overview tiles and paths** (P4)
   - Now: `S/files-08-overview-light.png`: "Downloa/ds" broken mid-word, "Made with too…", "Download/Wh…",
     "Open from Google Drive, Dropbox, OneDriv…" (`F/phonepdfs/PhonePdfsScreen.kt:686` 2-line label in a third-width
     tile, `:765`, `:986`).
   - Change: tiles stack icon above label (label gets the full tile width, 2 lines, no mid-word break; shorten to
     "Downloads", "From tools"); file rows show only the last folder name with middle-ellipsis for the rest
     ("…/WhatsApp Documents"); cloud row subtitle wraps to 2 lines.
   - Effort S. Risk: low; check hi/ta/te/kn/ml strings at 200 %.

8. **PDF viewer: icon-only pencil FAB, crowded menu, tick for "Keep screen on"** (P2, P3, P9)
   - Now (code only): `F/viewer/PdfViewerScreen.kt:1167-1175` a bare pencil FAB with no label is the entry to
     markup; the ⋮ menu (`:797-880`) mixes Mark up (again), Keep screen on (state shown by a trailing tick, `:819`),
     Go to page, "Zoom in" (pinch already does it), every viewer tool, and Print.
   - Change: extended FAB "Mark up" (collapses to icon on scroll); page pill "3 / 12" tappable to open Go to page;
     remove "Zoom in/Reset zoom" and the duplicate Mark up from the menu; Keep screen on gets a Switch; group the
     tools under one "PDF tools ›" row that opens the standard tool sheet.
   - Effort S-M. Risk: `MARKUP_FAB_TAG` tests; device check needed for FAB overlap with the thumb strip.

## Next

9. **Tools tab: tools listed twice and tall empty rows** (hierarchy, scrolling)
   - Now: `S/12-tools-dark.png`, `S/tools-en-360.png`: "Most used" repeats Merge, Compress, Edit, Sign, Split, which
     appear again one card below; each grid row reserves two label lines, leaving about 40 dp of blank under
     one-line labels; the page is about 3 screens long. The PDF/Images switch shows a tick on the chosen side.
   - Change: "Most used" becomes one horizontally scrolling row of 5 small tiles (or is hidden until the user has
     used 3 tools, then shows their own); row height fits the tallest label in that row; segmented switch without
     the tick icon (`icon = {}` in `ToolsLanding.kt:308`). Effort S. Risk: `tools-*-360` layout tests.

10. **Tool file picker says only "Choose a file" and shows the same PDF icon for every file** (P2, P6)
    - Now: `S/26-tools-pick-sheet-light.png`: no tool name, six identical PDF glyphs.
    - Change: title "Choose a PDF to compress" (tool verb in the title); first-page thumbnails (56 dp, cached) with
      page count in the meta line; two tabs or chips "Your scans / On this phone" above the list; search field when
      there are more than 8 files. Effort M. Risk: thumbnail decoding cost on long lists (decode lazily, off main).

11. **Result card after a tool: preview area empty, two "Saved in" lines** (P1, P6)
    - Now: `S/result-dialog-360dp.png`: a large blank rounded area with a PDF glyph where the first page should be;
      "Saved in Files › Made with tools" and, lower, "Saved in ScanAnyTime · Save to device for other apps".
    - Change: always render page 1 in that area (tap opens the viewer); one location line with a "Change" link;
      "Save to device" becomes a third button, not a sentence. If the blank is only a test artefact, confirm on device.
      Effort S. Risk: low.

12. **Home says "0 min. ago"** (wording)
    - Now: `S/02-home-light.png`, `core/ui/RecentTime.kt:21-24` (`getRelativeTimeSpanString` with minute resolution).
    - Change: under one minute show "Just now" (string in all six languages). Effort S. Risk: none.

13. **Home hero repeats the Scan button and every thumbnail carries a "Scan" badge** (hierarchy)
    - Now: `S/02-home-light.png`: slogan card with "Start scanning" directly above a bottom bar whose centre button
      is Scan; green "Scan" pill covers the lower part of each 48 dp thumbnail (P8).
    - Change: after the first saved scan, shrink the hero to one row of mode chips (Document, ID card, Book, QR code)
      and give the space to Recent (6 rows instead of 4); show the type badge only when it is not a plain scan
      (PDF, Image, ID) and place it in the meta line, not on the picture. Effort S-M. Risk: Home tour anchors.

14. **Recycle bin: restoring one document takes two taps into a menu; "Restore all" is the loudest control** (P5)
    - Now: `S/09-trash-light.png`: full-width "Restore all", three sort chips for two documents, per-row ⋮.
    - Change: each row gets an inline "Restore" text button (48 dp) in place of the ⋮ (long-press or row tap keeps
      Delete forever); sort chips only when more than 5 items; "Restore all" and "Empty bin" side by side, outlined.
      Restore shows a snackbar "Restored to Work · Open". Effort S. Risk: low.

15. **Document page: three places for page actions** (P9)
    - Now: `S/06-document-light.png`: "This page" chip row (Crop, Adjust, Rot… clipped), "All pages" chip row
      (Watermark, Page numbers clipped), and a bottom bar with "Page options"; thumbnails half hidden behind the bar.
    - Change: one bottom bar: Share, Edit page (opens a sheet with Crop, Adjust, Rotate, Delete as a 4-across grid),
      More (Watermark, Page numbers, Add page), and give the freed 110 dp to the preview and a fully visible
      thumbnail strip with a "1 / 2" pill on the preview. Effort M. Risk: discoverability of Crop falls by one tap;
      keep "Edit page" opened by a tap on the preview too.

16. **Search with no results does not name the query or offer another place to look** (empty states)
    - Now: `S/04d-search-none-light.png`: "No matching documents" + "Clear search".
    - Change: `No documents match "zebra"`; under it two actions: "Search phone files" and "Search tools"; if filters
      are on, "Clear filters" first. Effort S. Risk: none.

17. **Document actions sheet: US-style long dates and a heavy details block before Delete** (wording, density)
    - Now: `S/03d-files-list-selection-dark.png`: "December 19, 2026 at 7:38 PM" twice (Created = Modified), 2,400 px
      tall sheet with Delete at the very bottom.
    - Change: show Modified only when it differs; short locale date ("19 Dec 2026, 19:38"); fold Details behind a
      "Details ›" row so the sheet fits without scrolling at 200 %. Add "Share as images". Effort S. Risk: low.

18. **Tool pages: close is "✕" in the top-left while editors use "←"; primary button wording varies** (P9)
    - Now: `F/tools/ToolPage.kt:134-136` (Close icon), organiser and Edit PDF use a back arrow
      (`S/20-organiser-light.png`, `S/edit-pdf-01-main-light.png`); buttons read "Save (7)", "Extract (2)",
      "Save PDF", tick.
    - Change: one rule: ← when nothing would be lost, ✕ + "Discard changes?" sheet with Keep editing / Discard when
      there are edits; button wording always verb + object + count ("Extract 2 pages", "Save 6 pages",
      "Compress PDF"). Effort S. Risk: string churn across 6 languages.

19. **Settings main page: first-screen search field for nine rows; stats tiles are not obviously tappable**
    - Now: `S/settings_light_main.png`: search bar on top of a page that fits on one and a half screens; three stat
      tiles (24 Documents / 48 MB / 3 In recycle bin) look like buttons but only the header row has a chevron.
    - Change: make each tile open its page (Files, Storage, Recycle bin) with a ripple; move search into the top bar
      as an icon. Effort S. Risk: none.

20. **Lock screen: only one way forward and no reason shown after a failed try** (error state)
    - Now: `S/11-lock-light.png`: logo, text, "Unlock". No message state rendered for a cancelled or failed prompt.
    - Change: after a cancel show "Not unlocked. Try again" in an error-coloured line above the button and a second
      text button "Use screen lock"; start the prompt automatically on show (if not already). Effort S.
      Risk: security-sensitive; document before changing, do not weaken the lock.

## Good as it is (leave alone)
Settings sub-page structure, Recycle bin notice wording, PDF info page, lock screen look, Home search placement,
bottom bar at 200 % (`bottom-bar-en-200pc.png`), dark theme contrast on the renders seen.
