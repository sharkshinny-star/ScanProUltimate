# Edit PDF: document mode (Word-like editing, PDF out). Plan, 2026-12-18

Read-only design by an Opus planner; nothing built or seen on a phone. Builds on `editpdf_audit.md`, `review_editpdf1.md`,
`review_editpdf2.md` and AUDIT_FINDINGS R340/R342/F699.

Owner's request (2026-12-18): Edit PDF should feel like editing a Word document; the output stays a PDF and the user never
sees a conversion.

## 0. What the owner sees today (screenshot, 360 dp phone, 4-page text PDF)
- One blue box per word (`PageCanvas`, `EditPdfTextEditor.kt` ~l. 834-842 draws every `PageBox`): PDFs that place each word
  with its own matrix or switch subset fonts mid-line make `Reader.writeString` emit one `Span` per word (~l. 983-987).
- The page is small; "Fit page" (~l. 735) and "1 / 4" (~l. 744) pills sit over the text.
- Two header rows (`EditorHeader` + `ModeRow`); "Add t…" cut off.
- A tabbed bottom sheet (`FormatPanel`, `EditPdfPanels.kt`) always open; its stepper cut off.
- You pick a line or word; text is typed in `TextSheet`, away from the page.

## 1. Approaches compared

| | (a) Full round trip | (b) Hybrid, all text re-laid | (c) **Edit on touch** (chosen) |
|---|---|---|---|
| How | Rebuild every page from the model | Page minus all text as background; every block re-laid | Original page kept; only touched blocks and blocks they push are cut (existing cut-not-cover) and re-laid |
| Resumes | Fair (drift everywhere) | Good, slight drift on every page | Identical except edited paragraphs |
| Invoices, tables | Poor | Good background, drift risk in every cell | Only edited cells change |
| Forms | High risk | Fields kept | Fields kept, untouched |
| Multi-column | Detection errors visible everywhere | Same | Only where the user edits |
| Effort | Very large | Large | Medium: reuses `PdfTextEditor.apply`, `paragraph`, `linesBelow`, fonts, shaper |
| APK size | 0 MB | 0 MB | 0 MB |
| Privacy | Best | Good | Good with cut-not-cover, ActualText removal (F481/F699) and the new byte check |

Rejected: PDF→DOCX→PDF (LibreOffice/pdf2docx: over 100 MB or cloud); WebView `contenteditable` (second layout engine, screen
cannot match save); native rich-text/PDF SDK (licence, 10-30 MB, against size and offline rules).

## 2. Document model (`imaging/doc/`, pure Kotlin, JVM-testable)
```
DocModel(pages: List<DocPage>)
DocPage(index, width, height, rotation, kind: VECTOR | SCANNED | MIXED,
        blocks: List<TextBlock>, fixed: List<FixedItem>, columns: List<ColumnBand>)
TextBlock(id, region: RectF, column: Int, order: Int, sourceSpans: List<Int>,
          paragraphs: List<DocParagraph>, kind: BODY | CELL | HEADER_FOOTER | OCR | SHAPED, dirty: Boolean, shiftY: Float)
DocParagraph(runs: List<DocRun>, align, indentLeft, indentRight, firstIndent, spaceBefore, spaceAfter, lineSpacing, list: ListStyle)
DocRun(text, style: RunStyle)
RunStyle(fontRef, family: PdfTextEditor.Family, size, bold, italic, colour, underline, strike, highlight, script)
FixedItem = Image(rect) | Rule(rect) | Fill(rect, colour) | Link(annot, rect) | Annot(annot, rect) | Widget(rect)
ColumnBand(left, right, top, bottom)
```
Extraction (`DocExtractor.kt`):
1. New `PdfTextEditor.lines(doc, page)`: join spans on the same baseline (same direction, |Δbaseline| < 0.2·size, gap under
   about 0.8 em); each span keeps its style as one `DocRun`. This fixes per-word boxes at the root.
2. Columns: recursive XY-cut on line boxes with white gaps of at least 1.5 em; reading order bands top to bottom, columns left
   to right.
3. Paragraphs: generalise `paragraphOf` to lines (step 0.95-1.65 × size, matching left edge; first-line indent, hanging
   bullet, short last line). Justified when 80 % or more of lines end within 1 pt of the column's right edge.
4. Fixed items from a light `PDFStreamEngine` pass (images, `re`/`l` paths) and `page.annotations`.
5. Hidden OCR spans → `OCR` blocks (§5); this app's shaped text (`SHAPED_TAG`) → one `SHAPED` block.
6. Header/footer: a block repeated on at least 60 % of pages in the top or bottom 8 % → `HEADER_FOOTER` (editable, never
   reflowed across pages).

## 3. Editor UI (`feature/tools/edit/doc/`)
- `DocEditScreen.kt` replaces Edit text mode content in `EditPdfSession`.
- One 56 dp top bar: Back, title or "Page n of N" while scrolling, Undo, Redo, Save; Annotate, Sign and Layout in `⋯` (icons
  when room). No second row.
- Pages: `LazyColumn`, full width (`aspectRatio(w/h)`), 8 dp gaps, pinch zoom 1-3x, fit-width default; no pills over text
  (counter in the bar, double-tap to fit).
- Per page: `Image(background)` + `Canvas` for dirty blocks from `DocLayout` + at most one focused `BasicTextField`.
  Background is the original render until the page has dirty blocks, then a render of the cut copy (one-page copy cache,
  150 ms debounce); meanwhile the field sits on an opaque patch of `backgroundAround(...)` so old text never shows twice.
- No per-word boxes: only the focused block gets a faint 1 dp primary outline at 40 % alpha; changed blocks a small margin tick.
- Tap: hit-test blocks (8 dp slack); focus, then `selection = TextRange(layout.getOffsetForPosition(tap))`. Long-press selects
  a word. Tap blank space in a column → new block ("click and type"). Tap outside or Back → blur.
- Field ↔ model: `RichBlockState` = `TextFieldState` + style ranges + paragraph attributes. `InputTransformation` maps
  changes onto style ranges (inserted text takes the style at the cursor); `OutputTransformation` applies `SpanStyle`s
  (`TextFieldBuffer.addStyle`, foundation 1.9+; fallback `TextFieldValue` + `AnnotatedString`). Enter splits a paragraph,
  Backspace at its start merges. On blur, write back to the model and mark dirty.
- Screen fonts: embedded TrueType/OpenType extracted to cache (`Typeface.createFromFile`) when it holds every glyph, else the
  carried family; Indian scripts use the same system fonts as `PhoneTextShaper`.
- `DocFormatBar.kt`: only while a block is focused, on the keyboard (`imePadding`), one 48 dp scrollable row: B, I, U, size
  −/+, colour, align, bullets, numbering, Done. Hints once as a snackbar.
- Undo: immutable model snapshots, 100 steps, typing coalesced by 1 s or word boundary, kept on disk for process death.
- Annotate, Sign, Layout unchanged; the old line editor stays one release as "Move or resize line…" in the long-press menu.
- TalkBack: one node per block, actions Edit and Delete.

## 4. Save (`imaging/doc/DocSaver.kt` + small engine changes)
1. `DocLayout.kt`: one layout for screen and PDF; greedy line breaking with the real font widths (`PDFont.getStringWidth`,
   shaper advances); justify by Tw; hanging list indents (reuse `PdfTextEditor.layout` Block/Row code).
2. Each dirty block → a paragraph `Edit` over its `sourceSpans`. Engine: `Edit.runs: List<StyledRange>` (Tf/rg per range).
3. Reflow: a block that grows by Δ moves later blocks in the same column band down (`BlockShift(spans, dy)`, generalising
   `linesBelow`/`pushBelow`). Plain images or rules wholly in the band move too (`cm`); anything else stops the flow, and the
   user is told. Shrinking pulls blocks up within the band.
4. Overflow: blocks pushed past the bottom margin go to an inserted continuation page (same size and margins, header/footer
   copied). Tables and images move whole.
5. Fonts: existing chain (own font if `canShow`, sibling weight, carried font subset, standard 14, `phoneUnicodeFont`).
6. Indian scripts: `PhoneTextShaper` outlines + `ShapedTextLayer` invisible text, tagged `SHAPED_TAG` so they stay editable.
7. Links/annotations in shifted blocks move by dy; an edited block keeps a link only if its text survives; markup on edited
   text is dropped (save notice says so); widgets are fixed items.
8. Privacy: cut not cover; ActualText, `/Alt` and structure tree scrubbed (`goneWords`/`mentions`); full rewrite, never
   incremental; cache copies deleted on Save and exit. New test helper `PdfByteScan` inflates every stream and decodes every
   string to assert no deleted word survives.

## 5. Scanned PDFs (hidden OCR layer)
- `SCANNED` when all text is invisible and one image covers over 85 % of the page.
- A first tap shows a one-time note: "This page is a scan. Edited words are retyped in a similar font."
- Save paints the image pixels under each edited line with the paper colour and re-encodes the image (old ink gone from the
  file), writes the new words in a matched carried font, and replaces the block's hidden OCR words. No reflow on scans:
  wrap within the line, shrink to 70 % at most, grow over white paper only, else warn. Reuse `FillScanEditor` where it fits.

## 6. Build rounds (each shippable; JVM or Robolectric tests, no device)
- **R0, quick fixes to today's editor (Sonnet).** `EditPdfTextEditor.kt`, `EditPdfShell.kt`, `EditPdfPanels.kt`: no per-span
  boxes (group by `paragraphOf`, outline only the selected paragraph); a tap selects the whole paragraph; fit-width with
  vertical scroll; no pills over the page; one header bar with "Add text" as an icon; `FormatPanel` collapsed until something
  is selected; hint as a one-time snackbar. Tests: layout tests updated; 0 or 1 outline drawn; no pill inside the page at 360 dp.
- **R1, model and extraction (Opus).** `DocModel.kt`, `DocExtractor.kt`, `PdfTextEditor.lines()`, `FixedItemScanner.kt`;
  fixtures in `app/src/test/resources/docmode/` (two-column resume, invoice, letter, form, app-made Hindi/Tamil PDF, scanned
  page with OCR, per-word-positioned PDF). Tests: model text equals `PDFTextStripper` text; columns and reading order;
  paragraph counts; one line per baseline.
- **R2, save path, no UI (Opus).** `DocLayout.kt`, `DocSaver.kt`, `Edit.runs`, `BlockShift`, overflow pages, link shifting.
  Tests: positions within 0.5 pt; untouched pages byte-equal; inserted paragraphs move later blocks by Δ and overflow makes
  page n+1; deleted paragraphs absent from all bytes (`PdfByteScan`); mixed-run styles read back; shaped edits searchable
  and re-editable.
- **R3, Word-like screen (Sonnet).** `DocEditScreen.kt`, `DocEditViewModel.kt`, `RichBlockState.kt`, `DocPageView.kt`, wiring
  in `EditPdfSession.kt`: typing, tap-to-cursor, blur and redraw, undo/redo, Save. Tests: tap puts the cursor at the expected
  offset; typing updates the model; undo restores; bar only while focused; page full width at 360 dp; range mapping units.
- **R4, formatting (Sonnet, Opus reviews `RichBlockState`).** B/I/U, size, colour, align, lists, Enter/Backspace, new and
  deleted blocks; style round trip through save.
- **R5, fonts and Indian scripts (Opus).** Embedded fonts to `Typeface`; shared fallback chain; shaped widths in `DocLayout`.
  Tests for all five scripts; screen and save line breaks equal (fake shaper).
- **R6, scanned pages (Opus).** `DocScanPatch.kt`; tests: edited pixels equal paper colour, old OCR words absent, new words
  in the text layer, untouched OCR intact.
- **R7, tables and cleanup (Sonnet).** Cell grid from ruled fixed items (a growing cell moves the whole table below); links
  follow moved text; retire the old line editor after the device check.

Each round runs the `*Doc*`, `*PdfTextEditor*` and `*EditPdf*` tests, then the full suite before the push; device checks go
into AUDIT_FINDINGS as R-items.

## 7. Risks
- Screen and save line breaks differ: one `DocLayout`, the PDF's own fonts on screen.
- `TextFieldBuffer.addStyle` availability: check at R3; fallback `TextFieldValue` + `AnnotatedString`.
- Unusual layouts confuse column or paragraph detection: harm limited to edited blocks; long-press "Split here" / "Join with
  next" (R4).
- Reflow past drawings is limited by design: flow stops at complex obstacles and says so.
- Signed PDFs keep the existing warning; large PDFs extract lazily per visible page on `Dispatchers.Default`.

Default chosen (owner may change): text that no longer fits continues on a new page rather than shrinking.
