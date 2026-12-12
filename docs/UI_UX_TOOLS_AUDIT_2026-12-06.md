# UI, UX and tools audit (T125, 2026-12-06)

Scope: Home, scanner, crop/review, Files, viewer, PDF tools, Settings, recycle bin. Method: code and test reading only
(targeted greps over `feature/`, `scanner/ui`, `core/ui`, `core/designsystem`, `ui/`); **nothing here was seen on a phone**.
Compared with the habits of Adobe Scan, Microsoft Lens, CamScanner and Genius Scan (keyboard submits dialogs, long-press
names icons, destructive buttons are red, numeric fields open the number pad). Counts at `08b0773`: 153 `IconButton`,
0 tooltips; 64 text fields, 10 with an IME action, 9 with keyboard actions; 58 `AlertDialog`; 25 sliders.

Already good, so not listed: tool search, pins and recents; Settings search; cancel with confirmation on long jobs
(`ProcessingOverlay`); 7-day recycle bin with restore; adaptive grids in Files, phone PDFs and page pickers; the
a11y baseline tests (`a11y/`). Out of scope for T125: filters (T123), Home tour and first run (T124), the page finder.

Size: S under 1 hour, M half a day, L more. Rank 1 = highest user impact.

| Rank | Screen / tool | Problem | Fix | Size | Risk | Status |
|---|---|---|---|---|---|---|
| 1 | Password dialogs (Protect/Unlock/Merge, viewer, PDF import) | The keyboard's Done key only closes the keyboard; it does not submit, so the user must then find Open/Import. Extra taps on the most common blocked path. | `ImeAction.Done` + keyboard action that runs the same check as the button (Next on the first Protect field). | S | Low | Done, F427 (device check R194) |
| 2 | PDF import and viewer password dialogs | No show/hide password eye (the tools dialog has one); a typo means retyping blind. | Add the same eye toggle, password keyboard type kept. | S | Low | Done, F427 (R194) |
| 3 | Viewer "Go to page" | Opens the full letter keyboard for a number; Done does not jump. | Number keyboard, Done jumps. | S | Low | Done, F427 (R194) |
| 4 | Destructive confirmations (`ConfirmDialog`: delete, delete for ever, empty bin, discard kept scans, remove folder, clear QR history) | Delete and Cancel look identical; the best apps colour the destructive action. | `destructive` flag: confirm text in the error colour; set at the 6 delete call sites. | S | Low | Done, F427 (R194) |
| 5 | Every icon-only button (153, 0 tooltips) | Long-press on an icon says nothing; sighted users cannot learn what an icon does without trying it. | Tooltip on long press. Tried with Material 3 `TooltipBox` on 36 buttons (F428) and withdrawn: the app's recreate smoke test then looped for ever. Needs a phone, or a tooltip built without `TooltipBox`. | M | High until understood | Left as content descriptions only (T128): the cause of the recreate loop is not isolated and may be Robolectric-only; not retried without a phone |
| 6 | Folder dialog (move / new folder) | Done on the keyboard does not confirm. (Not focused on open on purpose: the keyboard would cover the list of existing folders.) | Done confirms when the name is not blank. | S | Low | Done, F427 (R194) |
| 7 | Split by ranges, Insert pages range | Range fields open the letter keyboard although only digits, commas and dashes are valid. | A number pad is not safe unseen: some keyboards' number pads have no comma or dash. Needs a phone to choose the keyboard type. | S | Medium | Proposal (device first) |
| 8 | Search fields: viewer text search, phone PDFs, QR history | Corrected after stage 1: a single-line field's default action already closes the keyboard, so only the key's icon (tick instead of a magnifier) is off. | `ImeAction.Search`. Cosmetic. | S | Low | Done, F431 (R198): Search key that closes the keyboard on all four fields |
| 9 | Tool editors with single-line text | WITHDRAWN: stage 1 said Done does nothing; Compose's default for a single-line field is a Done key that closes the keyboard. No defect. | None. | - | - | Withdrawn |
| 10 | Document page grid | `GridCells.Fixed(2 or 4)`: on a 600 dp-wide landscape phone two huge tiles, on a large tablet four wide ones. Files uses `Adaptive`. | `GridCells.Adaptive(min 150 dp)` as in the tool page grids. | S | Medium (drag-reorder maths may assume column count) | Done, F442 (`8cf2dc1`): `GridCells.Adaptive(150 dp)`, layout test on the real document screen; phone check R209 |
| 11 | Tool sliders (8 of 19 calls) | TalkBack read "slider, 43 per cent" with no name on watermark, add-image, signature, page-number and crop-margin sliders. (Values are shown next to most; a shared `LabelledSlider` is still a tidy-up.) | Content description = the visible label; source guard test. | S | Low | Done, F429 (device check R196) |
| 12 | Tool result dialog | After a tool finishes the next step differs per tool (Open, Share, Save a copy in varying order). | One fixed order: Open, Share, Save a copy, Done. | M | Low | No defect (T128): every tool ends in the one shared `ToolResultDialog`, already Open, Share, Save a copy, Done |
| 13 | Dialog button wording | Confirm labels mix a verb ("Delete") with generic ones ("OK", "Done", "Apply"); 1 `common_ok` left. | Verb labels everywhere; replace the last OK. | S | Low | Withdrawn: no `common_ok` use is left in the UI code; labels are verbs. |
| 14 | Feedback form, Edit text dialog | Multi-line fields: nothing to fix on IME, but no character counter or limit hint. | Supporting text with the count. | S | Low | Withdrawn (T128): neither field has a length limit, so a counter would count towards nothing |
| 15 | Tool pages in landscape | Only 3 files read the window size; most tool pages are a tall column, so in landscape the action button is below the fold. | Sticky bottom action bar on tool pages. | L | Medium | Done, F451 (`be3eb11`): checked; every full-screen editor already keeps its main action in a fixed bar; `EditorsLandscapeTest` pins it. Device check R202. |
| 16 | Tablets | Rail exists for top-level screens, but the document and viewer screens stay single-pane. | List-detail on 840 dp+. | L | Medium (navigation) | Done, F451 (`a5e812d`, `6017114`): list-detail at 840 dp+ for Files with the document and On this phone with the viewer. Device check R202. |
| 17 | Scanner controls | 61 `Color.White/Black` literals in the camera files: right over the preview, but the review screen's 9 need a dark-theme look. | Device check in both themes; replace only those on themed surfaces. | S | Low | Device check first |
| 18 | Hard-coded English | `LanguagePicker` "Choose your language" literal (deliberate before a language is chosen?), "JSON"/"CSV" chips. | Leave formats; confirm the picker text is intended. | S | Low | Question for the owner |
| 19 | Long jobs: undo | Destructive document edits (delete pages, organise) rely on the recycle bin or `docs/design/UNDO_PERSISTENCE_DESIGN.md`; tool outputs are new files, so safe. | Finish the undo design (separate task). | L | Medium (data) | Part done, F433 (R200): Undo for folder removal, QR clear-all, tool result delete; page delete and document trash already had it. Page-edit undo across sessions (`docs/design/UNDO_PERSISTENCE_DESIGN.md`) not started. |
| 20 | Fixed heights (35 uses of 30-56 dp) | Rows with a fixed height can clip text at 200 % font scale. | Replace with `heightIn(min = …)` where the row holds text; layout test at fontScale 2. | M | Medium (many screens) | Part done, F431 (R198): 12 action buttons in tool editors and sheets now grow with their label. Value boxes in `EditPdfPanels` done in F433. Left: first-run screens (out of scope) |
| 21 | Viewer top bar | Many icon actions and no labels (see 5); overflow order differs from the document screen. | Tooltips (5), then align overflow order. | M | Low | Done, F442 (`8cf2dc1`): menu order aligned with the document screen (tooltips stay out, row 5); phone check R209 |
| 22 | Empty states | Bin and Files have one; QR history and tool recent-file strips were not checked in this pass. | Check and add a one-line empty state with the primary action. | S | Low | Checked: QR history has both empty states (no entries, no matches). Tool recent-file strips still not read. |
| 23 | Contrast | `ThemeContrastTest` covers theme roles; tinted chips and the pin icon (16 dp, primary on card) are outside it. | Extend the test to those pairs. | S | Low | Done, F431: Tools panel pairs, pin icon, eight tile tones |
| 24 | Discoverability of tools from a document | Tools are reachable from the Tools tab; from an open document the route is the overflow menu. | "More tools" row in the document action bar. | M | Medium (bar width, needs layout test) | Done, F442 (`8cf2dc1`): More tools in the bottom bar (phone) or menu (wide window), opens Tools; phone check R209 |

Rows 22 and parts of 11, 12, 17 and 20 are marked where the pass did not read enough to be sure; they are leads, not findings.

## Part D: what "Edit PDF" can honestly be (T128, read from code 2026-12-06, nothing seen on a phone)

Today there are four separate editors, each with its own session, preview and save, and each save writes a **new file**
into the tool results (the original is never touched): Edit PDF text (`PdfTextEditor`), Annotate (`PdfAnnotateTools`),
Add image or stamp (`PdfAddImageTools`), Watermark. A PDF is not a Word file: text is placed line by line and does not
reflow across a page; this cannot be promised.

1. Tap a line and edit in place, font/size/colour kept: **now** (own font if it holds the letters, else nearest weight, standard or phone font).
2. Re-wrap inside its own block: **partly now** (an edited line can wrap and push the lines below down); true paragraph reflow over several original lines: **moderate work, never perfect**.
3. Drag to move: text **now**; resize is font size only; delete text **now**. Pictures already in the PDF: **cannot** move, resize or delete. A new stamp is placed by presets, drag is **moderate**. Alignment guides: none, **moderate**.
4. New text anywhere with font, size, colour, bold/italic, alignment, lists: **now**.
5. Find and replace across the document: **now**.
6. Highlight, underline, strike, pen, rectangle, arrow, note: **now**, but in the separate Annotate editor.
7. Undo/redo: **now per editor** (text keeps 50 steps across process death); one history across modes: **moderate** (needs the unified shell).
8. Save: today always a new copy. "Save" replacing the original: **moderate**; possible only where the file's provider allows writing, must ask once and keep the original recoverable; "Save a copy" stays the safe default.
9. Offline, no account: **yes**. 100-page file: one page is drawn at a time (preview capped at 10 megapixels); **not measured on a phone**.
Known limit kept visible: letters inside nested drawings are covered by a white box, not removed (the editor already says so).

Plan in steps: (1) one Edit PDF shell with a mode bar (Edit text, Add text, Mark up, Image or stamp, Watermark) that opens the existing editors, old tiles opening it in their mode; (2) Save / Save a copy with the replace question; (3) one undo history across modes.

Part D was dropped on 2026-12-06 before any code was pushed (F432 withdrawn). Notes for the next agent:
- Mode switching needs no engine work: `startTool(toolId, uri)` in `PdfToolsScreen.kt` opens any editor on any PDF, and the result dialog's `onContinue` already chains a saved result into the next tool with `Uri.fromFile(result.outputFile)`.
- "Save and continue" can ride on the existing save: set a "continue in tool" state before calling `viewModel.editPdfText` / `viewModel.annotate`, and when `lastResult` arrives open the next tool on it instead of `ResultDialog`. Clear that state when the `savingEditor` effect settles without a result, and close the editor yourself before `clearResult()` (otherwise `saveOutcome` reads REOPEN and the editor comes back with its work).
- A bar of four chips (56 dp, sideways scroll) fitted under the text editor's header and under Annotate's top bar in Robolectric at portrait, landscape and 2x text; Add image and Watermark are option pages and had no bar yet.
- Every save writes a new file to the tool results; replacing the original is not built. It is only safe for a `content://` source whose provider allows writing, never for an unlocked copy of a password PDF (it would drop the password), and the original bytes must be copied to the results first.
- The full suite ran out of memory once in a cloud container right after a targeted test run (test worker killed, 54 results written): rerun, it is not a test failure.
