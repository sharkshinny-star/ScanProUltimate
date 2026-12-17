# UX round 3: checked proposals and build plan (2026-12-17, read-only, tip `26d1cfa8`)

## Summary in plain English

Three designers made 61 proposals today (Home and Files 12, scan journey 13, tools and Settings 36). I checked their
code claims and kept 56, parked 1 for the owner and dropped 4. Of the 56 kept, 26 repeat or fold into another item or an
O decision, leaving **30 distinct designer items**. With one new finding (tool results are not backed up) and 7 items that
come only from the adopted O decisions (O11 is already built), the build list is **38 items, U1-U38**.

The work is split into five waves. Within a wave every package owns its files, so helpers can work in parallel without
touching the same file. **Wave 1** holds quick, low-risk wins that people notice at once: the camera opens in Auto,
ID cards finish by themselves, sliders and crop corners no longer trigger Back, tapping a folder saves it, the strongest
button is the useful one, Settings lines up, and each action has one word and one icon. **Wave 2** is the medium work:
review polish, the Tools landing pass, Organise pages with selection, App lock timing, first run, Share waiting for text,
and a shared file-row component. **Waves 3-5** change the structure: Files as the one place for every file, a compact
Home with a short Recent list, the save hand-off without the Home detour, the document page rebuild, folders, tool pages,
and one search.

Nothing here changes colours, the theme, or the launch animation's colours or timing. Two questions remain for the
owner (end of this file).

Method: targeted `grep` and line reads; no Gradle, no phone. "Start" says whether a package can start now or must wait
for in-flight work; the in-flight file list is my estimate, so each helper runs `git log -3 -- <owned files>` first.

## 1. Checks against the code

Confirmed (spot-checked): camera default Manual (`CameraScannerScreen.kt:276-277`, `initialDetectMode` ignores
`freshInstall`); "ID capture ready · tap Done" (`:1346`, `strings_scanner.xml:152`) and `idCropJobs` (`:1113-1129`); no
`systemGestureExclusion` anywhere; brightness/contrast sliders live in `scanner/ui/ScanReviewSideControls.kt`, crop
corners in `core/ui/CropEditorDialog.kt:293`; folder picker tap only fills the field (`FolderPickerDialog.kt:89`);
sheet name field has no select-all or clear (`ScanSavedSheet.kt:258-266`); "Scan another" under More options
(`:363-365`, deliberate: comment at `:373`); result dialog Done is the filled full-width button (`ToolResultDialog.kt:609`);
Retake icons differ (`ScanReviewScreen.kt:1285` CameraAlt, `DocumentScreen.kt:1349` Replay); "Share PDF" vs "Share as
PDF" vs "Export “…”" (`strings_document.xml:15,194,294`, `strings_scanner.xml:53`); Reorder tab from 2 pages
(`ScanReviewScreen.kt:961`); `PageGrid.kt:75` `Adaptive(150.dp)` (also used by Merge and Images to PDF); progress count
line (`ProcessingOverlay.kt:238-244`); "PDF tools" title (`strings_tools.xml:152`); Indic verb collisions in hi/te/ml
(`tools_section_convert` vs `tools_section_edit_sign`; ta and kn fine); Settings note at 16 dp (`SettingsScanningPage.kt:146`);
glossary strings (`lib_title_files` "My files", `phone_files_tab_mine` "My documents", `phone_files_processed` "Made in
ScanAnyTime", `tools_results_title` "Your results", `lib_hero_eyebrow` "SMART SCAN"); Files switch only in the sideload
build (`LibraryScreen.kt:756`); Home tiles incl. "PDF tools" (`LibraryScreenParts.kt:411-413`); Save goes via Home
(`ScanProApp.kt:318-326`); folders are a document field only, locked folders a DataStore set (`SettingsStore.kt:308`), so
"New folder" can use a DataStore set with **no schema change**.

New finding to record (AUDIT row, data safety): **tool results are not in backups.** No file in `backup/`,
`data/DocumentExporter.kt` or the restore code refers to `ToolResultsStore` or `tool_results`; Merge/Sign/Compress outputs
live only in `filesDir/tool_results` and are lost on uninstall or phone change. Planned as W3-F.

Corrections and drops:
- **O11 (haptic on capture) is already built, fully.** The designer's correction was itself half wrong: the camera
  vibrates on lock (`:869`), on auto-capture (`:1477`), on the hardware shutter (`:1696`) **and on the on-screen shutter**
  (`:2729`). Nothing to do (switching to `CONFIRM` on API 30+ is optional polish, not planned).
- **D1 dropped**: the 16 dp library inset is the uncommitted change in `SettingsMainPage.kt` (in flight).
- **P9 "Scan next" dropped**: the owner defined the slim sheet; the code comment (`ScanSavedSheet.kt:373`) records that
  Scan another and Add pages live under More options on purpose.
- **D13 (balance groups by moving tools between them) dropped**: the group membership is the owner's order; an odd last
  row is cosmetic.
- **R11 (container-transform motion into tools) dropped**: low impact for M effort and navigation risk.
- **P7 (Google pages: fold the second review, or "If needed")** parked: owner question 1.
- D3 is partly done: the Scanning row already shows state (`SettingsMainPage.kt:133,163`); the other rows still do not.
- O7: keep the welcome pages (R193, the owner's own request); change only the asks.
- O2: only "taps pass through" is planned; "play only after install/update" changes when the launch animation plays, which
  the standing rule covers: owner question 2.
- R223: only default (1), Manual → Auto, is decided. HD on and PDF quality High stay as they are.

## 2. Merged list (38 build items)

| ID | Item | Sources merged | Package |
|---|---|---|---|
| U1 | Auto capture on for fresh installs (and whenever TalkBack is on) | P1, P8 (default part), R223(1), R165 | W1-A |
| U2 | ID card / passport finish by themselves after the last side | P3 | W1-A |
| U3 | Back-gesture exclusion on edge sliders and dragged crop corners | P4 | W1-B |
| U4 | Folder tap commits; sheet name field selects all + clear button | P5 | W1-C |
| U5 | One strong button: Share in the sheet, Open in the result dialog; result shows where it was saved | P13, D24, tools rank 4 | W1-C (sheet), W1-D (dialog) |
| U6 | Settings main page: state summaries, one version line, footer tracking, amber stale Backup row | D2, D3, D4, rank 5, O8 (row) | W1-E |
| U7 | Settings sub-pages: one row anatomy, banner as own card, switches ask for permission, open-in-new icon, Appearance alignment | D5, D6, D7, D8, D11, rank 6 | W1-E |
| U8 | Spacing tokens (Settings first) | rank 10 | W1-E |
| U9 | One word, one icon: Retake camera icon, "Share as PDF", export sheet "Share “…”", "Tools" title, "Insights" → "Details" | P10, D16, O13(b) | W1-F |
| U10 | Glossary: Files / Scans / Made with tools / On this phone; drop "SMART SCAN" | H6 | W1-F |
| U11 | Indian-language verb fix (hi, te, ml Edit ≠ Convert) | D17, rank 9 | W1-F (strings), W2-C (render test) |
| U12 | "Scan" label under the centre button | H11 | W1-G |
| U13 | Progress card says it once (percent + "File 2 of 11") | D18 | W1-H |
| U14 | Launch: taps pass through as soon as the app shows (no timing change) | O2 (part) | W1-I |
| U15 | Gentler Enhance and natural Magic Colour | O4, R331 | W1-J |
| U16 | Review: thumb-side Undo chip; Reorder tab → ⋮ "Reorder pages"; Retake front / back on a composed ID | P6, P11, P3 (tail) | W2-A |
| U17 | TalkBack edge directions on the camera | P8 | W2-B |
| U18 | Tools landing pass: no 1-2 tile folds, short labels with 2-line slot, distinct icons, Recent tools row replaces Most used | D12, D14, D15, rank 2, O12 | W2-C |
| U19 | Organise pages: 3 columns, number badge, tap-select with bottom action bar, "7 of 8 pages kept" | rank 3, D19, D20 | W2-D |
| U20 | Backup page: headings, distinct Recover icon, plain Restore text; Recover shows size + Delete (confirm) | D9, D10, O15 | W2-E |
| U21 | App lock "Lock after: Immediately / 30 s / 5 min / 15 min" | O10 | W2-F |
| U22 | First run: camera-only ask, notifications after first save, one Skip | O7 | W2-G |
| U23 | One-time Home card "Your scans live only on this phone: set up a backup" | O8 (card) | W2-H |
| U24 | Share right after saving waits up to ~10 s for text ("Adding text…", "Share now") | O1 | W2-I |
| U25 | Shared file row / grid card component (thumbnail, title without extension, "Where · size · when") | H5 | W2-K |
| U26 | Failure and empty-state renders for tools (tests only) | rank 12 | W2-J |
| U27 | Files as the one home: Scans · Made with tools · On this phone in every build; one top bar; one control row; date headers; ask for All files access only here; better no-results state | H1, H7, H8 (search part), H12 (Files part), O13(c) | W3-A |
| U28 | Compact Home: 5 newest mixed items as a list, no carousels or kind chips, third tile = most used tool, no files-access card, "Open on the camera" setting (off) | O6, H2, H10, H12 (Home part) | W3-B |
| U29 | Save hand-off without the Home detour ("Saving your scan" screen, then document + sheet) | P2 (a) | W3-C |
| U30 | "Keep using the app" during tool progress (TaskBanner + snackbar) | rank 7 | W3-D |
| U31 | Document page: large first page, title rename, details line (folder chip · pages · size · date), tags in header, Split/Merge to ⋮ | O9, H9, O13(b) tags | W3-E |
| U32 | Tool results included in backup and restore | new finding | W3-F |
| U33 | Folders as places: tiles with counts, New folder, scan into a folder, empty-folder buttons | H3, H8 (folder part) | W4-A |
| U34 | One tool page per tool (description in header, mode toggle, file step, sticky action) | rank 1 | W4-B |
| U35 | Edit PDF: compact toolbar, one colour entry, tabs Text · Insert · Page · Changes, name without ".pdf" | rank 8, D21, D22, D23 | W4-C |
| U36 | Name suggestion chips from the read text | P12 | W4-D |
| U37 | One search across Scans, Made with tools, On this phone, with filter chips | H4, H8 (results part) | W5-A |
| U38 | Suggested existing folder at save | O13(a) | W5-B |

U14, U15, U21-U24 and U38 come only from O decisions; U32 is the new finding; the other 30 come from the designers.
U5 and U11 span two packages.

## 3. Rules for every package

- **Strings:** new strings go into a package-owned file `values*/strings_ux3_<package>.xml` in all 6 locales (en, hi, ta,
  te, kn, ml); an existing string's value is changed only by the package that lists its file. British English.
- **Layout (F294 rule):** anything placed in a bar, row or slot gets bounded sizes; each layout change ships with a
  Robolectric test that renders the real screen at 360 x 640 dp and 200 % font, focuses inputs where there are any, and
  asserts sizes (pattern `FilesTopBarLayoutTest`). Device check recorded as an R row in `AUDIT_FINDINGS.md`; never
  "done" from a render alone.
- **Per package:** compile + unit tests only (no release build); update the four reference files in the same commit
  and run `python3 -I scripts/remaining-work.py`.
- No DB schema change is planned. If one turns out to be needed, it needs a tested migration and stops the package.

## Wave 0: land in-flight work (not planned here)

Commit the `SettingsMainPage.kt` inset change; merge the four FIX-NOW helpers (items 11-36) and the Tools helper (bottom
lists removed, "Choose a file" sheet, "Made with tools" list in Files, See all retargeted). Run the unit suite once.

**Conflicts to watch in the in-flight work:**
- The Tools helper's "Made with tools" list in Files must be built as **the content of a Files segment** (U27), not a
  separate route, or W3-A redoes it; its name must be exactly "Made with tools" (U10).
- Its "Choose a file" sheet is the file step U34 will reuse: keep it a standalone composable with a callback.
- Error wording (item 22) and the Recover / restore / backup-notice items (14, 23, 27) touch `strings_*` and
  `SettingsBackupPage.kt`: W1-F and W2-E wait for them.

## Wave 1: quick wins and visual defects (10 packages, all S unless stated)

| Package | Items | Files owned | Acceptance tests | Effort / risk | Start |
|---|---|---|---|---|---|
| **W1-A Camera defaults and ID finish** | U1, U2 | `scanner/ui/CameraScannerScreen.kt`, `scanner/ui/CameraScannerState.kt`, `scanner/ui/CaptureSessionPolicy.kt`, `strings_ux3_camera.xml` | `AutoCaptureDefaultTest`: fresh → AUTO, saved choice wins, updated install without a choice → MANUAL, touch exploration on → AUTO. New pure `idAutoFinish(mode, pages, limit, cropsPending)` unit test; "Both sides captured" shown ~0.8 s (0 with reduced motion) then review opens; Passport at limit too. Close R223(1) as decided; R165 device check (ten pages on a desk, no surprise captures). | S-M / M (false fires) | Now |
| **W1-B Back-gesture exclusion** | U3 | `scanner/ui/ScanReviewSideControls.kt`, `core/ui/CropEditorDialog.kt` | Robolectric: exclusion rects on each slider ≤ 200 dp tall, centred on the track; a crop corner gets a rect only while dragged. Device check: gesture navigation, 6.1" and 6.7". | S / L | Now |
| **W1-C Folder picker and sheet** | U4, U5 (sheet) | `core/ui/FolderPickerDialog.kt`, `feature/document/ScanSavedSheet.kt`, `strings_ux3_sheet.xml` | Picker test: one tap on an existing folder calls `onConfirm(name)`; the field + button only for a new name. Sheet layout test: name field selects all on first focus, clear (×) is 48 dp bounded inside the field, Share as PDF is the only filled button, Done tonal; slim sheet content unchanged (name, Share as PDF, Copy text, Done, More options). | S / L | Now |
| **W1-D Tool result dialog** | U5 (dialog) | `feature/tools/ToolResultDialog.kt`, `strings_ux3_result.xml` | Layout test at 360 dp and 200 %: Open filled first, Share tonal, Done text; "Saved in Made with tools" line opens that list; `NextToolsRow` under the actions. | S / L | After Tools helper |
| **W1-E Settings polish** | U6, U7, U8 | `feature/settings/SettingsMainPage.kt`, `SettingsScanningPage.kt`, `SettingsNotificationsPage.kt`, `SettingsAppearancePage.kt`, `SettingsAboutPage.kt`, `SettingsComponents.kt`, new `core/designsystem/Spacing.kt`, `strings_ux3_settings.xml` | New `SettingsTextColumnLayoutTest`: every sub-page row's text starts at 56 dp, notes on the text column, banner is its own card above the groups; main page summaries one line (ellipsised at 200 %), version appears once; library cards inset 16 dp. Notification switches start the permission request while blocked. Stale Backup row uses the existing `TileTone.Amber` (no new colour). Footer badge text untouched (brand). | S-M / L | After Wave 0 commit of `SettingsMainPage.kt` |
| **W1-F Words and icons** | U9, U10, U11 (strings) | `feature/document/DocumentScreen.kt` (icon at `:1349` only), existing-string edits in `values*/strings_document.xml`, `strings_scanner.xml`, `strings_library.xml`, `strings_files_access.xml`, `strings_tools.xml` | New unit test over resources: no label "Share PDF" left; export sheet title starts "Share"; in every locale `tools_section_convert` and `tools_section_edit_sign` do not share a verb; no "SMART SCAN". hi "संपादित करें", te "సవరించండి", ml "തിരുത്തുക" (native check wanted, not blocking). | S / L | After Tools helper and error-wording item 22 |
| **W1-G Scan label** | U12 | `navigation/ScanProBottomBar.kt` | `ScanProBottomBarLayoutTest`: "Scan" label inside the bar's fixed height at 100 % and 200 %, raised button position (R61) unchanged, TalkBack reads it once. | S / L | Now |
| **W1-H Progress card** | U13 | `feature/tools/ProcessingOverlay.kt` | Render test: percent + one line, no duplicate counter. | S / L | Now |
| **W1-I Launch taps** | U14 | `ui/LaunchIntro.kt` | `LaunchSmokeTest`: a tap after content is shown reaches Home; animation duration and colours asserted unchanged. | S / L | Now |
| **W1-J Gentler Enhance** | U15 | `imaging/AutoEnhance.kt`, `imaging/MatFilters.kt`, scan-bench floors | Bench: grain and halo targets from R331 met, text stays black; re-tune the low-contrast colour floor; unit tests for `stretchLut`. Device check on the owner's photos. | S-M / M | Now |

## Wave 2: medium work (10 packages)

| Package | Items | Files owned | Acceptance tests | Effort / risk | Start |
|---|---|---|---|---|---|
| **W2-A Review polish** | U16 | `scanner/ui/ScanReviewScreen.kt`, `scanner/ui/ScanReviewParts.kt`, `strings_ux3_review.xml` | Extend `ScanReviewRedesignLayoutTest`: Undo chip bounded, never over filter tiles, gone after ~5 s; tab row always Crop/Filters/Adjust; ⋮ "Reorder pages" opens the old panel (kept for 20+ pages); composed ID shows Retake front / back (uses `stashIdSides`). | S-M / L | After W1-B |
| **W2-B TalkBack camera hints** | U17 | `scanner/DocumentEdgeDetector.kt`, `scanner/ui/CameraHints.kt`, `strings_ux3_camera_a11y.xml` | Pure `edgeDirection(quad, frame)` unit test for four edges; live-region text only when touch exploration is on. | M / L | After W1-A |
| **W2-C Tools landing** | U18, U11 (render) | `feature/tools/ToolsLanding.kt`, `ToolsLandingPanel.kt`, `ToolsLandingCards.kt`, `ToolCatalogue.kt`, `strings_ux3_tools.xml` | Layout test at 360 dp: no "Show all" for 1-2 tiles, labels reserve 2 lines so rows align, no two tools share an icon (unit test over the catalogue), Recent tools row hidden until a tool was used; renders in hi, ta, te, kn, ml. | S-M / L | After Tools helper |
| **W2-D Organise pages** | U19 | `feature/tools/pages/PageOrganizer.kt`, `feature/tools/PageGrid.kt` | Layout test: 3 columns at 360 dp, number badge on the thumbnail, selection bar bounded (Rotate, Delete, Extract, Duplicate, Move to start/end, Select all); tap selects, long-press drag still reorders; Merge and Images to PDF grids still render. | M / M | Now |
| **W2-E Backup page** | U20 | `feature/settings/SettingsBackupPage.kt`, `feature/settings/ScheduledBackupSection.kt`, `strings_ux3_backup.xml` | Layout test: heading on every card, text column 56 dp; Recover lists leftovers with size and a Delete that asks first (nothing deleted silently). | S-M / L | After items 14, 23, 27 |
| **W2-F App lock timing** | U21 | `feature/settings/SettingsPrivacyPage.kt`, `feature/lock/LockScreen.kt`, `RelockClock.kt`, `data/SettingsStore.kt` | `RelockClockTest`: each choice; default stays 30 s. Security note in `ARCHITECTURE.md` before the change. | S / M (security) | Now |
| **W2-G First run** | U22 | `ui/PermissionsIntroScreen.kt`, `ui/IntroPagerScreen.kt`, `ui/WelcomeScreen.kt` | Flow test: first run asks only for the camera; notifications asked after the first save; one Skip; welcome pages kept (R193). | S-M / M | Now |
| **W2-H Backup card** | U23 | `feature/library/HomeTips.kt`, `strings_ux3_home_tips.xml` | Shown once after the 3rd document when no backup exists; dismissible; layout test at 200 %. | S / L | Now |
| **W2-I Share waits for text** | U24 | `feature/document/DocumentActions.kt`, `feature/document/DocumentViewModel.kt`, `feature/document/ScanSavedSheet.kt` | Pure share-gate unit test (text done / reading / give-up / 10 s cap); sheet layout test: "Adding text…" and "Share now" bounded. | M / L | After W1-C |
| **W2-J Tool failure renders** | U26 | tests only (`app/src/test/.../feature/tools/ToolFailureRenderTest.kt`) | One render per failure and empty state; each shows cause and next step. | S / L | After item 22 |
| **W2-K Shared file row** | U25 | new `core/ui/FileItem.kt` (row + grid card), merges `PaperThumbnail`/`PhoneThumbnails` callers only inside the new file | Layout test: title 2 lines, ".pdf" badge, meta "Where · size · when", ⋮ 48 dp; memory: thumbnails decoded at row size. | M / L | Now |

## Wave 3: structural (6 packages)

| Package | Items | Files owned | Acceptance tests | Effort / risk | Start |
|---|---|---|---|---|---|
| **W3-A Files as one home** | U27 | `feature/library/LibraryScreen.kt`, `DocumentCards.kt`, `LibraryFilters.kt`, `feature/phonepdfs/PhonePdfsScreen.kt`, `PhonePdfsViewModel.kt` | Extend `FilesTopBarLayoutTest`: one top bar on all segments with focused search; three segments in sideload, two in Play; one control row; date headers when sorted by date; files-access ask only here; all "See all" routes land on the right segment. Uses W2-K. | M / M | After W2-K |
| **W3-B Compact Home** | U28 | `feature/library/LibraryScreenParts.kt`, `feature/library/LibraryViewModel.kt` (`HomeDashboard`), `strings_ux3_home.xml` | Layout test at 360 x 640: three Recent items visible without scrolling; no carousel or kind chips; shared-element title transition still works; hero full only for an empty library or the first 3 scans. "Open on the camera" setting stored via `SettingsStore` key added in W2-F's file **after** W2-F lands. | M / M | After W2-K, W2-F |
| **W3-C Save hand-off** | U29 | `ui/ScanProApp.kt`, `navigation/ScanProNavHost.kt`, `navigation/ScanProDestinations.kt`, new `feature/document/SavingScanScreen.kt` | Flow test: Save → Saving screen → document + sheet, never Home; failure → existing Retry / Unsaved scans; the worker stays the owner of the save; a placeholder is never shown as saved. | M / M | Now (after Wave 0) |
| **W3-D Keep using the app** | U30 | `feature/tools/ProcessingOverlay.kt`, `core/designsystem/Components.kt` (`TaskBanner`), `feature/tools/PdfToolsViewModel.kt` | One job at a time still enforced (unit test); banner bounded in each tab's slot; "Merged PDF ready · Open" snackbar. | M / M | After Tools helper |
| **W3-E Document page** | U31 | `feature/document/DocumentScreen.kt`, `DocumentScreenParts.kt`, `DocumentScreenState.kt` | Layout test: large first page, title tap opens rename, details line bounded with folder chip, tags in the header, Split/Merge in ⋮. | M-L / M | After W1-F |
| **W3-F Tool results in backups** | U32 | `backup/*`, `data/DocumentExporter.kt`, restore code | AUDIT row first; old backups restore unchanged; new backups round-trip tool results; free-space check counts them. Encryption unchanged. | M / M | After items 14, 27 |

## Wave 4 (4 packages)

| Package | Items | Files owned | Acceptance tests | Effort / risk | Start |
|---|---|---|---|---|---|
| **W4-A Folders** | U33 | `feature/library/LibraryScreen.kt` (Scans part), new `feature/library/FolderTiles.kt`, `data/SettingsStore.kt` (empty-folder name set, DataStore, no schema change) | Grid inside the list bounded; New folder → empty folder with "Scan into Work" and "Move documents here"; scanning from a folder files the scan there; locked folders show a lock. | M / L | After W3-A, W3-B |
| **W4-B Tool pages** | U34 | `feature/tools/ToolFlowParts.kt`, `ToolIntroDialog.kt`, new `feature/tools/ToolPageScaffold.kt`, then one tool at a time | Per tool: no chooser or intro dialog, description in the header, sticky action names the job, file step reuses the Choose-a-file sheet; layout test per migrated tool. | L / M | After Tools helper |
| **W4-C Edit PDF** | U35 | Edit PDF editor files | Toolbar row bounded; one colour entry; tab names; layout test. | M / M | After the pending Edit PDF merge |
| **W4-D Name suggestions** | U36 | `feature/document/ScanSavedSheet.kt`, `intelligence/DocumentIntelligenceEngine.kt` | Chips appear when text arrives, one tap renames, never more than 3, bounded under the name field. | M / L | After W2-I |

## Wave 5 (2 packages)

| Package | Items | Files owned | Acceptance tests | Effort / risk | Start |
|---|---|---|---|---|---|
| **W5-A One search** | U37 | search part of `feature/library/LibraryScreen.kt`, `LibraryViewModel.kt` search, `PhonePdfsScreen.kt` (pill removed) | Sections capped at 3 with Show all; phone-name search off the main thread and capped; filter chips bounded; sideload-only phone section. | M / M | After W4-A |
| **W5-B Suggested folder** | U38 | `scanner/ui/ScanReviewScreen.kt` (Name/Folder), `core/ui/FolderPickerDialog.kt` | Suggests only an existing folder, never creates one without a tap. | M / L | After W4-A |

## Not planned (excluded by decision)

O3 and O14 (measure on a phone first), O5 (needs owner photos), O16 (Indic OCR download), O11 (already built),
P9, D13, R11, D1 (see section 1).

## Owner questions (only two)

1. **Google AI Scanner pages:** review "If needed" instead of every time (P7)? Already asked; W2-A does not depend on it.
2. **Launch animation:** play it only after an install or update (O2)? This changes when it plays, which your rule on the
   launch animation covers. Until you say yes, only "taps pass through" (W1-I) is built; colours and timing stay.

Not a decision but a wish: a native speaker's look at the Hindi, Telugu and Malayalam "Edit" words (W1-F).
