# Whole-app UX plan, ranked (Opus, 2026-12-18)

Inputs: audits 1-4 in this folder (IDs S*, T*, E*, H*), the owner's principles P1-P10 from today's phone testing, and
the list of work already in progress (excluded below, but named where a round depends on it). Paths are under
`app/src/main/java/com/example/scanpro/` unless stated. Nothing here is built yet; every UI item still needs its
device check recorded in `AUDIT_FINDINGS.md` (CLAUDE.md ground rules).

## 0. Excluded (in progress elsewhere) and what depends on it

| In progress | Plan items that wait for it |
|---|---|
| Review screen in 3 steps (commit 0a2d681e) | S7 reduced to "pager + format cards" in R2 |
| Camera highlight + 3-2-1 countdown | S10 camera quit sheet (R1) touches the same file: merge after it lands |
| Files segments and empty states (fdeb561a) | H7, H8 (R7) |
| Tools file picker (order badges, 2-line names, tooltip) | A2 `FileNameText` is lifted out of it, not written twice |
| Tools tab Most used + pins, group chooser sheets | T13 labels (R7) must keep pins untouched |
| Result-card Save/Share first-time tips (`CoachMarks`) | A8 `FirstTimeTip`, H18, S20, E12 |
| PDF viewer immersive + markup toolbar + Save/Save copy sheet | A3 `SaveSheet` starts from that sheet; A6 strip; E17, E18, E19 |
| Edit PDF R0 declutter, document mode, PDF→Word/Excel/Text rebuild | E13 (check first), T9 (dropped from this plan) |
| Generic `ResultPreviewScreen` (Organise/Delete/Add scan/Crop/Page numbers) | A3 "Review and save" extends it; T2, T3 |
| Sign PDF swipe, Match font, two-finger rotate, stamp+watermark merge | R6 starts only after it lands |
| Header/footer make-room; Redact move/resize/solid/verified; Split ZIP/separate | T3 (header/footer part), E21 later |

## 1. The debate

### Voice 1: new-user advocate (first-time user in India, mid-range phone, Tamil UI, font at 200 %)
Top 10: H1/T1 (ticks squash Tamil labels to "…"), S8/T11/H10 names cut off, E24/S10/T27 three-text-button dialogs
("which one keeps my work?"), H2 radio lists with a lonely Cancel, A3 one save pattern ("did it overwrite my
original?"), S1 export sheet of 12 rows, H14 five first-run pop-ups, S3 text typed blind and dropped over the content,
E8 tiny signature box, E4 "Flatten".
Challenges the power user: "Batch and Compare are for you; I cannot even tell which segment is selected." Challenges
the engineer: "A shared component that still truncates at 2x font is not done: test at 2x and in Tamil, not English."

### Voice 2: power user (50 PDFs a week)
Top 10: T15/T7/T21 quick page ranges (odd/even/range/invert), T22/H25 sane output names with rename, T12 Merge with
page strip and preview, T14 rotate left/right per page, E6 signature on every page, T18 Batch with OCR/Sanitise,
T20 Compare "12 changes on 4 pages", E17 search with highlights, T8 Protect permissions, H5 batch image compress.
Challenges the advocate: "Big cards everywhere cost me taps. Keep one-tap defaults, remember my last choice (P8),
and never make me pass a preview screen I did not ask for." Challenges the engineer: "Name suffix stacking
(`_compressed_rotated_compressed`) is a bug, not a feature; fix it first."

### Voice 3: engineer (cost, risk, tests, tokens)
Top 10: A1 by re-implementing `SegmentedChoice`/`SettingsSegmentedChoice` in place (18 files fixed, 0 call sites
edited), A2 lifted from the picker work, A4 one `DecisionSheet` for five dialog families, A3 built on
`ResultPreviewScreen` + the viewer save sheet (not a third save UI), A6 promote the viewer strip, A7 one `UndoStack`,
H19 delete dead `MoveToFolderDialog`, T22 names (pure function, unit-testable), E7 retire the second Sign UI only after
parity, H12 restore summary (data safety).
Challenges the advocate: "Full-screen previews on a mid-range phone must render at screen size, not 300 dpi; and a
preview must come from the real writer (P10) or it lies." Challenges the power user: "Batch and Compare are L items
with engine risk; they go last, and Compare's visual diff for scans is parked."

### Where they agreed and how conflicts were settled
- **Cards vs speed (advocate vs power user):** cards appear only where a choice changes the output. Every sheet opens
  with the remembered or best option preselected, so the common path stays one tap (P8). 2-3 short options stay
  inline pills (fill only, no tick); cards appear at 4+ options, any caption, or fontScale > 1.15.
- **Preview before save (P1) vs speed:** tools that change content open `ResultPreviewScreen`; tools that only
  repackage (Protect, Unlock, PDF/A, Repair, File info) show a facts card instead of a page preview.
- **Replace the original:** allowed only for the app's own documents and files the app has write access to. A backup
  goes to Trash for 30 days (never silent loss); "Save as a new file" is the default.
- **Discard dialogs:** no Cancel button anywhere; sheets close with swipe-down, scrim tap or Back, and these mean
  "keep editing".
- **Undo:** in-editor actions use Undo/Redo icons in the top bar; destructive actions outside editors (delete page,
  delete document) use an Undo snackbar instead of a confirm dialog (S11 pattern).

## A. Shared components (build once, use everywhere)

| ID | Component | Extends | Replaces / serves |
|---|---|---|---|
| A1 | `ChoiceCards` (pills / cards / page-shape cards) and `ChoiceSheet` | existing `ChoiceCard` in `feature/tools/ToolPage.kt` | H1, T1, H2, H20, T23, T28, H17 |
| A2 | `FileNameText` (2 lines, middle ellipsis that keeps `.pdf`, `TooltipBox` with full name) + `FileNameField` (2-3 lines, select-all on focus, fixed `.pdf` suffix) | picker helper's 2-line name in `feature/tools/ToolFileRows.kt`; move to `core/designsystem` | S8, T11, H10, H11, H8, E18 title, T19 row |
| A3 | `SaveSheet` ("How do you want to save?": Save as a new file / Replace the original) + "Review and save" mode of `ResultPreviewScreen` (pages from the real writer, "Changed pages" filter, tap a page to go back to it) + `OutputName` rules | viewer Save/Save copy sheet + `ResultPreviewScreen` (both in progress) | E1, E2, E4, E16, S7, T2, T22, H25, H13 |
| A4 | `DecisionSheet`: 2-4 big action cards, one filled primary, destructive in red outline, optional thumbnail and count; no Cancel | new, `core/ui`; style from `CompressPdfDialog` cards | E24 (5 editors), S10, T27 + StopTaskDialog, S17 link sheet, H8/H9 confirms |
| A5 | `PageRangePicker`: chips All / Odd / Even / This page / Custom, thumbnail grid, long-press then tap "to here" range, Invert, summary "4 of 12 pages: 1-3, 7" | selection model in `feature/tools/pages/PageOrganizer.kt` + range parser in `PdfToImagesDialog.kt` | T7, T15, T21, T14 selectors, E6, T10, T26 |
| A6 | `PageThumbStrip` in `core/ui`: current page ring, marked-page dot, selection badge, drag to reorder (optional) | viewer `PageThumbStrip` (`feature/viewer/PdfViewerScreen.kt:972`, after the viewer work lands) + review drag-reorder (`ScanReviewParts.kt:223`) | E14, S5, S6, H6, T12, T6 |
| A7 | `UndoStack<T>` (snapshot, cap 50) + `UndoRedoActions` top-bar pair, always left of Save | existing `EditorUndo` (`feature/tools/edit/EditPdfShell.kt`) | S4, S16, H3, E13, E15 |
| A8 | `FirstTimeTip(key)`: one tip per screen visit, stored in `ScannerPrefs`, reset by "Show introductions again", never placed over the item being edited | `CoachMarks` (result-card tips, in progress) | S20, S17, E12, H22, H18 |

Failure dialog (T27) is a `DecisionSheet` preset: Try again (filled) / Choose another file / Repair this PDF (only for
a damaged-file error) / Close. Every component ships with a Robolectric test at 360 dp, fontScale 2.0, locale `ta`.

## B. Ranked backlog in 7 rounds

Rule for every round: helpers own disjoint files (listed); a file needed by two helpers goes to the first, the second
waits. Models: Sonnet for UI builds, Opus for engine, privacy, data safety and the tricky gesture or save logic.
Standard UI acceptance (call it **UI-3**): Robolectric layout test of the real screen at 360 x 640 dp, at fontScale
1.0 and 2.0, in English and Tamil: no clipped primary action, names wrap to at most 2 lines with the extension
visible, touch targets at least 48 dp, sheet content scrolls.

### R1. One look for choices, names and decisions (cheapest, app-wide) - 12 items
| Item | Decision |
|---|---|
| A1 + H1/T1 | Re-implement `SegmentedChoice` and `SettingsSegmentedChoice` in place on `ChoiceCards`: fill-only selection, no tick, 2-line labels; switch to vertical cards at 4+ options or fontScale > 1.15. No call-site edits. |
| H2 | Settings radio dialogs become `ChoiceSheet`: title + example per option ("About 1.2 MB per page"), tap selects and closes, X in the corner. |
| H20, T28, T23 | Page size as page-shaped mini cards with "210 x 297 mm"; N-up as grid-icon cards (2, 4, 6, 9) with orientation; Compress units as chips. |
| A2 + S8, T11, H10, H11, H8 | `FileNameText` on every file/document title; `FileNameField` in rename, scan-saved and tool save fields. |
| A4 + E24 | One unsaved-changes sheet in Edit shell, Annotate, Fill scan, Bookmarks, Form fill: Save / Discard 3 changes / (swipe = keep editing). |
| S10 | Camera quit: Save 4 pages (filled) / Discard (red outline); merge after the countdown work lands. |
| T27 | Failure sheet preset; StopTaskDialog: Stop (filled red) / Keep running. |
| S17 | Link sheet: Open site / Copy link / (swipe = not now), with the full URL in 2 lines. |
| S11 | Review page delete: Undo snackbar, file deleted only after the snackbar ends. |
| S12 | Tinted toggles and 24 dp badges instead of tiny ticks (curve, clean-up chips, camera overflow, share badge, OCR menu). |
| H19 | Delete dead `MoveToFolderDialog`; folder picker loses its lonely Cancel. |
| H7 | "Wasn't saved" banner: amber container + thumbnail + "Review 4 pages". |

Helpers (parallel): **R1-a Sonnet** `feature/tools/ToolPage.kt`, `feature/settings/*` (A1, H2), plus the four page-size
files `ImagesToPdfDialog.kt`, `PageNumbersDialog.kt`, `CropPdfEditor.kt`, `PageToolPages.kt`, `CompressPdfDialog.kt`.
**R1-b Sonnet** `core/designsystem/Components.kt`, `ToolFileRows.kt`, `ToolFlowParts.kt` name rows, library
`DocumentCards.kt`, `FolderTiles.kt`, `TrashScreen.kt`, `LibraryScreen*.kt`, `ComparePdfsPage.kt`, `PdfAExportPage.kt`,
`MergeEditor.kt`, `BatchToolPage.kt` (names only; A1 does not touch them since `SegmentedChoice` is re-implemented in
place). **R1-c Sonnet** `core/ui/DecisionSheet.kt` and the dialog sites in `EditPdfShell.kt`, `AnnotatePdfEditor.kt`,
`FillScanEditor.kt`, `BookmarksEditorPage.kt`, `FormFillDialog.kt`, `CameraScannerScreen.kt`, `BarcodeResultSheet.kt`,
`ScanReviewScreen.kt`, `PdfToolsScreen.kt` (failure, stop).
Acceptance: UI-3 on Settings Scanning, Compress, Page numbers, Library, Trash, Edit shell exit, camera quit; unit test
that `SegmentedChoice` picks the card layout at fontScale 1.2 and with 4 options; S11 test that the file still
exists while Undo is showing.

### R2. One save pattern: see it, name it, then save (P1, P10) - 9 items
| Item | Decision |
|---|---|
| A3 `SaveSheet` | Two cards. "Save as a new file" (default; `FileNameField`; folder chip) and "Replace the original" (only for own documents or writable files; "a copy of the old version stays in Trash for 30 days"). Remember the last choice per tool family. |
| A3 Review and save | `ResultPreviewScreen` gains an editor mode: pages rendered from the writer's real output at screen size, "Changed pages only" filter, tap a page to return to that page in the editor, bottom bar = Save. |
| E1, E2 | Edit PDF Save goes through Review and save, then `SaveSheet`. Replaces `SaveToOriginalChoice`. |
| E16 | Annotate and Fill scan: "Review and save" button text; same flow. |
| E4 | Form fill: `SaveSheet` gets a third row only for forms: "Keep fillable" / "Lock the answers into the page" (remembered). The word Flatten goes. |
| T22, H25 | `OutputName`: one suffix per tool, replacing the previous tool's suffix; never stack; collision gives "(2)". Shown as "Will be saved as Invoice_small.pdf", tap to edit. |
| T2, H13 | Inline result preview at about 45 % height, tap opens `ResultPreviewScreen`; result card thumbnail 2x larger, tick beside the title, no particles over the page. |
| S7 | Review Save step (after the 3-step work): pager of final pages, "3 pages, about 1.2 MB", PDF vs Images (JPG) cards; size estimate shared with `SharePdfSheet`. |
| T3 | Flatten and Compress pass the output uri so swiping shows result pages, not the originals. |

Helpers: **R2-a Opus** `SaveSheet`, `OutputName` (`ToolOutputNames.kt`, `PdfToolsViewModel.kt` naming), backup-to-Trash
path. **R2-b Sonnet** `ResultPreviewScreen` editor mode + `EditPdfShell.kt` save path + `AnnotatePdfEditor.kt`,
`FillScanEditor.kt`, `FormFillDialog.kt` save buttons (after R1-c merged). **R2-c Sonnet** `PdfToolParts.kt`
`PdfResultPreview`, `ToolResultDialog.kt`, `ScanReviewScreen.kt` save step, Flatten/Compress pages.
Acceptance: UI-3 on SaveSheet, Review and save, result card. Engine: (1) Replace keeps a Trash backup whose bytes equal
the old file and restore brings it back; (2) the bitmap shown in Review and save equals a render of the saved file
(page hash) for Edit, Annotate, Fill scan; (3) `OutputName` table test (stacking, collisions, non-Latin names, 2x
same tool); (4) form "Lock answers" output has no AcroForm fields, "Keep fillable" keeps them.

### R3. Share, export and document menus - 8 items
| Item | Decision |
|---|---|
| S1 | Export sheet: 4 cards (Share PDF / Save to device / Send as images / More formats); each opens one "Preview and send" step: first page, page count, size, `name.pdf`. Rare rows live under More. |
| H18 | `SharePdfSheet`: page-stack preview, "Share as: Invoice.pdf (1.2 MB)", Save to device beside Share (tips from the CoachMarks work). |
| E19 | Viewer Share uses the same sheet: Whole PDF (size) preselected / Selected pages / Smaller copy / As images. |
| Delight 1 | Size guard: if a share is over 16 MB (common chat limit) offer "Make it smaller (about 3 MB)" in the same sheet, offline. |
| S13 | PDF settings: cards with size per page and a mode thumbnail (same pattern as Compress). |
| S2, S19 | Page options sheet: sections Look / Mark up / Page / Delete, six big tiles on top. Pages tab chips split into "This page" and "All pages". |
| H9 | Document menu becomes a sheet with thumbnail + full name, grouped icon rows; add Tags, Duplicate, Save to device, Details; "In Trash for 30 days" under Delete. |
| S9 | Merge-into dialog becomes a sheet with cover cards, "Result: 5 pages = 3 + 2", Add at start/end. |

Helpers: **R3-a Sonnet** `DocumentScreen.kt` sheets (S1, S2, S13, S19, S9). **R3-b Sonnet** `SharePdfSheet.kt`,
viewer share entry (after the viewer work lands), size guard. **R3-c Sonnet** library `DocumentCards.kt` menu (H9).
Acceptance: UI-3 on every sheet; engine: "Selected pages" share produces exactly those pages; size-guard copy is
under the limit for a 40-page scan fixture.

### R4. Pages: ranges, strips, swiping and Merge (P3, P5) - 10 items
| Item | Decision |
|---|---|
| A5 | `PageRangePicker` built once, then wired below. |
| T15 | Extract/Delete: All / Odd / Even / Range / Invert and "to here". |
| T14 | Rotate: per-page left/right, "Rotate selected left/right", select landscape/odd pages. |
| T7 | PDF→images: thumbnail grid picker, quick chips, "about 450 KB per page at 150 dpi". |
| T21 | Greyscale/Invert/Flatten/OCR: shared page-range row; notice card above the button when output becomes images. |
| A6 + E14 | `PageThumbStrip` replaces prev/next arrows in Annotate, Sign mode, Fill scan; dot on marked pages. |
| S5 | Page preview: `HorizontalPager` + strip, pan clamped so the page can't be lost. |
| S6 | Document page strip: drag reorder (from review); arrows only for TalkBack. |
| T16 | Blank pages: "How strict?" slider, 140 dp tiles, long-press to enlarge. |
| T12 | Merge: options move into the content, per-file page strip, untick/rotate pages, "Preview merged result" via `ResultPreviewScreen`. |

Helpers: **R4-a Sonnet** `PageRangePicker` + `PageOrganizer.kt`, `PageToolPages.kt` (T14, T15, T16). **R4-b Sonnet**
`core/ui/PageThumbStrip.kt` + `AnnotatePdfEditor.kt`, `SignModePage.kt`, `FillScanEditor.kt`, `PagePreviewDialog.kt`,
`DocumentPagesPane.kt`. **R4-c Sonnet** `PdfToImagesDialog.kt`, `EditToolPages.kt` (T7, T21). **R4-d Sonnet**
`MergeEditor.kt` (T12, after R4-a merged).
Acceptance: UI-3; unit tests for the range model (odd/even/invert/"to here", 1-page and 500-page files); engine:
rotate-left then rotate-right is a no-op on page rotation; merged preview page count equals the saved file.

### R5. Direct manipulation and undo in editors (P5, P8) - 11 items
| Item | Decision |
|---|---|
| A7 | `UndoStack` + top-bar Undo/Redo, left of Save, in every editor. |
| S16, E13 | Document and Edit shell: Undo/Redo out of the overflow; filled selected mode tab (check against R0 first). |
| S4 | Markup editor: undo/redo, pinch zoom/pan, two-corner resize; signature placement rotate (reuse the in-progress two-finger rotate). |
| H3 | Image crop and Add image: undo/redo. |
| E15 | Fill scan: pinch resize, Redo, big mode cards, stamp auto-sized to the box under the finger. |
| S3 | Add text on a page: type on the page, dropped in the largest blank area (never over text, P8), drag/pinch, size and colour. |
| E11 | Annotate remembers colour/width per tool; defaults Pen blue, Highlight yellow, Box/Note red. |
| E12 | Annotate tool row: 2-line labels, hint wraps, one-time gesture tip (A8). |
| E25 | "3 existing annotations" becomes a tappable chip listing them. |
| S14 | Book split: live A/B halves, gutter found automatically, "Split into 2 pages". |
| S15, H4 | Adjustments and Enhance image: full-screen editor like Filters, hold to compare, Reset, "Apply to all 6 pages" card. |

Helpers: **R5-a Opus** `UndoStack` + S3 blank-area placement (engine) + S4 `MarkupEditorDialog.kt`, `PageEditor.kt`.
**R5-b Sonnet** `AnnotatePdfEditor.kt`, `AnnotatePdfViewModel.kt` (E11, E12, E25). **R5-c Sonnet** `FillScanEditor.kt`
(E15), `ImageCropEditor.kt`, `AddImagePage.kt` (H3). **R5-d Sonnet** `BookSplitDialog.kt`, `AdjustmentsDialog.kt`,
`EnhanceImagePage.kt`.
Acceptance: UI-3; unit tests: undo/redo round trip of 50 mixed actions returns the start state; blank-area finder
never overlaps a text box on 5 fixture pages; gesture tests (pinch, two-finger rotate) with Robolectric touch injection.

### R6. Signatures, forms and IDs (starts after the Sign swipe/rotate work) - 9 items
| Item | Decision |
|---|---|
| E8 | Signature pad full screen in landscape, baseline, `InkSmoothing`, 3 pen widths, Undo stroke, big Done. |
| E9 | Typed signature with live preview; handwriting fonts only if the owner says yes (Q3), otherwise the existing fonts. |
| E10 | "My signatures" sheet: default star, delete icon, import from photo with background removal, "Stored only on this phone". |
| E5 | Sign placement: corner handles, delete chip, 48 dp halo, pinch-zoom page. |
| E6 | Put on: this page / every page / odd / even / chosen pages (A5), Duplicate. |
| E23 | Never over text: warn on overlap, nudge to the nearest blank area, "Suggest places" from signature lines and labels. |
| E22 | Date stamp format chips (18/12/2026, 18 Dec 2026, 2026-12-18), colour, remembered. |
| E7 | After parity tests pass, the Sign tool opens the Edit shell's Sign mode; delete `SignPdfScreen.kt`. |
| S18 + Delight 2 | ID card: A4 preview with draggable sides, real-size option; privacy-safe ID share (mask the number, "For X, dated" watermark, strip metadata). |

Helpers: **R6-a Sonnet** `core/ui/SignaturePad.kt`, signature library (E8, E10, E9). **R6-b Opus** `SignModePage.kt`,
`EditSignDraft.kt` (E5, E6, E22, E23, then E7). **R6-c Opus** ID compose path in `CameraScannerScreen.kt` (S18,
privacy share).
Acceptance: UI-3; engine: signature placed on "every page" appears once per page in the saved PDF; overlap check
against the text index; masked ID output contains no unmasked digits in text or metadata (round trip with PDFBox).

### R7. Trust, privacy and tool depth - 14 items
| Item | Decision |
|---|---|
| T4 | File info: stage removals, strike through rows, "Remove 7 fields?" sheet, before/after count. |
| T24 | Sanitise: tinted rows with example values, "5 items will be removed". |
| T8 | Protect: "Needs a password to open" / "Opens, but can't be printed, copied or edited" (owner password); theme colours on the strength bar. |
| H12 | Restore reads the backup header first: "Restore 42 documents (180 MB)", Skip duplicates / Replace. Backup size line. |
| H23, H24 | "Stays on your phone" badges on permission explainers; privacy dialog as 4 icon rows; "Remember searches" toggle with Clear. |
| H14 | First run: intro + camera permission only; notifications after the first saved scan; files access on the first Phone tab; tour later. Launch animation unchanged (Q2). |
| H22 | Intro ends with "Scan your first page". |
| T10 + Delight 3 | OCR: quick OCR of page 1 with boxes, auto-detect, "Language of the text" with examples; tap a word box to copy (tap-to-copy text, D2). |
| T6 | Straighten: large before/after, angle slider and ±0.5°, all/none, explain text pages + "Straighten anyway". |
| E20/T17 | Bookmarks: "This page" / page grid instead of typed numbers, drag reorder and indent, labelled actions. |
| E21 | Redact text: full-screen paged preview, tap a box to keep it, "Run OCR first" when no text (after the Redact areas work). |
| E17 | Viewer search: highlight boxes, real count, results sheet with snippets (after the viewer work). |
| T26, T19 | Extract images thumbnails, "Skip tiny pictures" on; PDF/A file row and facts card. |
| T13 | Action button = tile verb + output count ("Rotate 3 pages"); pins and Most used untouched. |

Helpers: **R7-a Opus** `FileInfoScreen.kt`, `SanitisePdfPage.kt`, `PdfToolDialogs.kt` + `imaging/PdfSecurity.kt`,
`SettingsBackupPage.kt` (privacy and data safety). **R7-b Sonnet** onboarding (`ui/ScanProApp.kt` first-run order,
`IntroPagerScreen.kt`, `PermissionsIntroScreen.kt`, `SettingsPrivacyPage.kt`, `LibraryViewModel.kt` searches).
**R7-c Sonnet** `FormFillDialog.kt` OCR part, `StraightenPagesEditor.kt`, `BookmarksEditorPage.kt`,
`ConvertToolPages.kt`, `PdfAExportPage.kt`, `ToolPageScaffold.kt`. **R7-d Opus** viewer search + Redact text
(`PdfViewerScreen.kt`, `CropRedactDialogs.kt` text part).
Acceptance: UI-3; engine: Protect owner password → PDFBox reads print/copy/modify denied and opens without a password;
Sanitise and File info round trip leaves none of the removed keys (Info dict and XMP); restore of a fixture backup
into a library with duplicates gives the stated counts and loses nothing; OCR word-box copy returns the expected
text on the fixture; first-run test shows at most 2 screens before the camera.

### Parked (decided, not scheduled), with reasons
- E3 Fill form on the page (L): wait until R2's Review and save and R4's strip exist; then one Opus round of its own.
- T18 Batch rebuild, T20 Compare pre-scan, T25 Translate save, H5 batch image compress: L items for power users;
  after R7, in that order. Visual diff for scans is dropped (engine risk, low use).
- H16 tag management, H17 theme live preview, H21 recent-scans widget: nice to have; after Batch.
- T9 PDF→Word/Excel/Text preview: owned by the converter rebuild in progress.
- E18 grouped viewer menu: give to the viewer helper as a follow-up (same file).

## C. Owner decisions (only these three)

1. **Drink-water reminders (H15).** Default: keep them as they are (you asked for them). Alternative: move them under
   Settings > Notifications > "Extras", off for new installs. Say "move" only if you want that.
2. **Launch animation (H14).** Default: keep your rule (once per install/update and once per day). R7 changes only
   the first-run pop-ups, not the animation.
3. **Handwriting fonts for typed signatures (E9).** Bundle 4 open-licence (OFL) handwriting fonts, about 400 KB in
   the app, offline. Default if you don't answer: no new fonts; typed signatures get the live preview only.

Everything else in this plan is decided.

## D. Delight features (offline only, at most 4)

| # | Feature | Round |
|---|---|---|
| 1 | Share size guard: "This PDF is 22 MB; send a 3 MB copy instead?" in the share sheet | R3 |
| 2 | Privacy-safe ID share: mask the number, "For X, dated" watermark, metadata stripped | R6 |
| 3 | Tap a word on a page to copy it (from the OCR word boxes) | R7 |
| 4 | Per-page quality check in the review Save step: "Page 3 looks blurred. Retake?" (Opus; uses the existing sharpness and glare signals, never blocks saving) | R2 follow-up, after S7 |

Not chosen: smart Home shelf, natural-language search, receipt/ID vault with expiry reminders (reminders need
notifications and more data handling; revisit after R7).

## Order and why
R1 first: about 30 files improve with almost no call-site edits, and every later round uses A1, A2 and A4. R2 next:
it answers the owner's main ask (P1, P10) and gives every editor one save path. R3 and R4 are high-traffic screens
built on R1/R2. R5 and R6 are gesture-heavy and wait for the Sign and viewer work in progress. R7 holds the privacy
and data-safety items that need Opus and engine round trips. Release builds only once, before the push that ends
each round (CLAUDE.md).

## Owner additions after the plan (2026-12-18)
- N-up (Pages per sheet), owner screenshot: (1) with 9 per sheet on a 7-page PDF the empty slots 8-9 are not shown: draw every slot of the last sheet as an outlined empty cell, and render real thumbnails for all placed pages (today only page 1 is a picture, 2-7 are numbered placeholders); (2) after 2/4/6/9 add "Custom" where the user types any count (1-16, or rows × columns), with a live preview and the scale % note; (3) final check-before-saving preview of every sheet (ResultPreviewScreen). Schedule in R4 (pages), after the in-flight page-tools helper merges (same files: `feature/tools/pages/PageToolPages.kt`).
- Owner (2026-12-18): YES, bundle 4 OFL handwriting fonts (about 400 KB) for typed signatures (R6). Ship each font's OFL licence text and credit it in the app's open-source licences screen; subset if large; check every font covers Latin (Indian-script names fall back to a system font).
