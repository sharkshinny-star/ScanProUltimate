# Audit A: page tools (T30)

Auditor: T3 session. Date: 2026-12-04. Tree: `3a5c50d` (branch tip when the audit started). Read-only: no code changed.

**Scope:** merge, split, organise (with insert pages), rotate, extract, remove blank pages, N-up, crop PDF, straighten,
page numbers, header/footer, bookmarks and compare. Each was traced from the screen to the file it writes.

**Method:** I read the engines and the screens that feed them. I checked the rotation and crop-origin maths by hand for
0, 90, 180 and 270 degrees, then ran two local JVM/Robolectric scratch tests as proof (not committed; their results are
quoted under each finding and in "Checked and sound").

## Findings

Severity: P0 crash, data loss or wrong output; P1 wrong or misleading result; P2 confusing; P3 polish.

| ID | Tool | Location | Type | Sev | Case: input → what happens → what should happen | Evidence | Fix proposal | Test that proves the fix | Review |
|---|---|---|---|---|---|---|---|---|---|
| A01 | Extract pages | `feature/tools/PageOrganizer.kt:354` (menu), `:394` (`extracted` = indices only); `imaging/PdfToolsEngine.kt:617` (`extractPages` takes indices) | logic / data-loss | P1 | Extract on a 5-page PDF → ⋮ menu → "Rotate all" (offered in every mode) → the thumbnails turn → tick pages 2 and 3 → Extract → **the output pages are not turned**. They should come out turned as shown. | `onSave` builds `extracted = pages.filter { it.selected }.map { it.index }`, so `item.rotation` is dropped, and `extractPages(…, selectedPageIndices: List<Int>, …)` has no rotation input. The card draws `rotationZ = item.rotation`, so the screen shows a turn the file never gets. | Pass the chosen `PageSpec`s (index and rotation) to `extractPages` and apply `floorMod(page.rotation + turn, 360)` as `organizePages` does; or hide "Rotate all" in extract mode. The first keeps the feature. | Robolectric: `extractPages` with `PageSpec(1, 90)` on a page with `/Rotate 0` → the output page has `/Rotate 90`. Compose test: in extract mode, Rotate all then Save → `onApply` receives the rotations. | |
| A02 | Organise → insert pages from another PDF | `imaging/InsertPagesEngine.kt:64-121` | data-loss | P1 | A PDF with a bookmark and a fillable field → Organise → insert 1 page from a second PDF → **the result has no bookmarks, and the form field is no longer a field**. Plain Organise on the same file keeps both. | Scratch Robolectric test running the real engines: `source: pages=3 bookmarks=1 formFields=1`; `organised: pages=3 bookmarks=1 formFields=1`; `inserted: pages=4 bookmarks=0 formFields=0`. `insertPages` never calls `PdfStructureCarry.appendOutline`/`appendForm`. With no AcroForm in the result, `dropLinksToMissingPages` → `sweepForeignPages` removes each widget's `/Parent`, so the field becomes a dead appearance. | After the page loop, call `runCatching { PdfStructureCarry.appendOutline(result, base) }` and `appendForm(result, base)` (and the same for `second`, as Merge does), before `dropLinksToMissingPages`. | Robolectric (the scratch test above, as an assertion): after insert, `bookmarks == 1`, `acroForm.fields.size == 1`, and the field's widget still has its `/Parent`. | |
| A03 | Header/footer | `imaging/PdfLayoutTools.kt:264` (`fontSize` 7–24 pt, margin 12–100 pt, unscaled) | maths / UX | P2 | A scan made from photos (page 3000 × 4000 pt) → header "Confidential", 10 pt, margin 24 pt → **the text is 0.3 % of the page width, a speck in the corner**. Page numbers (11 pt default) on the same page come out at 55 pt, because F210 scales them with the page (`PageNumberGeometry.sizeScale`, ×0.5–5). | `headerFooter` uses `config.fontSizePt.coerceIn(7f, 24f)` and `config.marginPt.coerceIn(12f, 100f)` as absolute points. `addPageNumbers` multiplies both by `sizeScale(seenW, seenH)`. | Apply the same `PageNumberGeometry.sizeScale` to size and margin in `headerFooter`; the screen's preview should use it too. | Unit test on the size maths: a 3000 × 4000 pt page at 10 pt gives 50 pt (scale capped at 5); an A4 page stays 10 pt. | |
| A04 | Split → by size | `feature/tools/PageToolPages.kt:140` (`SPLIT_SIZE_CHOICES` 1…25 MB), `:147` (`defaultSplitSize`) | UX / maths | P2 | A 30 MB PDF → Split by size → default chip "25 MB" (chosen as an email limit) → parts of up to 25 MB → **Gmail refuses a 24 MB part**, because attachments grow by about 33 % when encoded and the 25 MB limit applies to the encoded message; Outlook.com's limit is 20 MB. | The limits are offered as attachment sizes (`SPLIT_SIZE_CHOICES` comment: "attachment limits people meet most"), but the split targets the raw file size. | Either label the field "Largest file size" with a hint ("for email, pick about 3/4 of the limit: 18 MB for Gmail"), or offer "for email (Gmail 25 MB)" choices that target ≈ 0.73 × the limit. | Unit test on the chosen target: the "Gmail 25 MB" choice gives ≤ 18.7 MB parts. | |
| A05 | Remove blank pages (and any page removal that keeps the source outline) | `imaging/PdfCleanupTools.kt:186` → `imaging/PdfToolsEngine.kt:1027` | logic | P3 | A PDF with a bookmark "Chapter 2" on page 2 → page 2 is blank and removed → **the result still lists "Chapter 2", and tapping it goes nowhere**. The bookmark should be dropped, or point at the next kept page. | Scratch test: `removed page 2: pages=2 bookmarks=1 … firstBookmark=Chapter 2 page=null`. `sweepForeignPages` empties the destination's page slot (`node.set(0, COSNull.NULL)`) but leaves the outline item. | In `removePages`, rebuild the outline with `PdfStructureCarry`'s kept-pages copy (which already drops items with no kept page and no children), as Split/Organise do. | Robolectric: remove the page a bookmark points at → the outline has no item whose destination page is null. | |
| A06 | Header/footer | `imaging/PdfLayoutTools.kt:215` (`MIN_FONT_SIZE_PT = 5f`) | maths | P3 | A footer of 200 characters on a receipt-sized page (226 pt wide, margins 24 pt) → shrunk to 5 pt, still about 500 pt wide (Helvetica averages about 0.5 em per character) → **runs off both edges, with no warning**. | `fittedFontSize` clamps to 5 pt even when the line still doesn't fit. | Show a notice on the screen when the line will not fit at 5 pt (the screen can compute it), or wrap to two lines. | Unit test: `fittedFontSize` plus a width check returns "does not fit" for that case. | |
| A07 | Header/footer | `imaging/PdfLayoutTools.kt` (`headerFooter`) | UX | P3 | Run Header/footer twice on a file (e.g. after a typo) → **both texts are on the page, one over the other**. Page numbers avoid this: they are marked (`beginStamp`) and can be replaced (F295). | `headerFooter` writes plain text with no marked-content tag. | Tag it like page numbers and offer "Replace the existing header/footer". | Robolectric: run twice with replace on → one header text on the page. | |
| A08 | Page numbers | `imaging/PdfToolsEngine.kt:1249` and `:227`; screen `PageToolPages.kt` (`shownPage = if (skipCover) 2 else 1`) | UX | P3 | "Skip first page (cover)" on a 10-page PDF → the second page reads "Page 2 of 10" → people who skip a cover often expect "Page 1 of 9". The preview does show "Page 2 of 10", so it is not hidden, but there is no way to choose the other style. | `pageNum = i + 1`, `total = totalPages` whether or not the cover is skipped (Bates already counts only numbered pages). | Add "Count the cover" on/off (or a "first number" field) under the switch. | Unit test on the text per page with the cover not counted: page 2 → "Page 1 of 9". | |
| A09 | Split, Extract, Rotate, Organise (output names); page numbers | `imaging/PdfToolsEngine.kt:496`, `:516`, `:554`, `:578`, `:227`; `PdfToolsViewModel.organize` (`"extracted"`, `"rotated"`, `"organised"`) | text | P3 | Phone in Hindi → Split → **files are named "… part 1 pages 1 to 5.pdf"**, and "Page N of M" is always English. | File-name words and the page-number words are hard-coded English (page numbers by design: Latin-only standard fonts). | Take the file-name words from string resources (file-safe). For "Page N of M" in other languages, use the `PdfTextImage` picture path, as header/footer does. | Unit test with a Hindi locale: the split file name comes from resources. | |
| A10 | Bookmarks editor | `feature/tools/BookmarksEditorViewModel.kt:168` (`persist` writes every bookmark into `SavedStateHandle` on each edit) | crash (needs confirming) | P2 | A reference manual with about 8,000 bookmarks (common in technical PDFs) → open Bookmarks → switch apps → **the saved state (two lists of 8,000 strings, roughly 0.5–1 MB) can exceed the Binder limit and crash with `TransactionTooLargeException`**. | Every bookmark's title and fields are stored in the saved state with no cap. Not reproduced: it needs a large real PDF and a device. | Keep the list in a file in the cache (or in the ViewModel only) and put just a key in the saved state; or cap and fall back to re-reading the file. | Robolectric: 10,000 bookmarks → the saved-state bundle stays under 100 KB. | |

## Checked and sound (no finding)

- **Range parsing** (`PageRanges.parse`, used by Split, Add image, Watermark, Insert pages, PDF to images): empty,
  reversed `5-2`, `0`, past the end, `3-`, spaces and en dash all give a readable error; `1,1` returns two ranges. Split
  cuts overlapping ranges from a fresh load (R104); Insert pages refuses duplicates. Scratch test passes for `1,1`,
  ` 2 - 4 `, `5-2`, `0`, `6` (of 5), `3-` and an empty string.
- **Page-index bases:** UI 1-based, engines 0-based, converted once at each boundary: Organise/Rotate/Extract `PageSpec`
  and `rotations` keys, the bookmark editor (`page + 1` shown, `page - 1` stored), Insert pages, Split names and ranges.
- **Rotation** (Rotate, Organise, Insert pages): added to the page's own `/Rotate` with `Math.floorMod(…, 360)`, so
  negative values and 360+ come out in 0..359.
- **Crop PDF:** `displayRectToUserSpace` and `userRectToDisplay` are correct for 0/90/180/270 and for crop boxes with a
  non-zero origin. Trim, bleed and art boxes are clipped. AUTO renders at the crop box's aspect. Scratch test: for
  rotations 0, 90, 180, 270, -90 and 450 on a box at (30, 50), the crop mapping and N-up's `seenMatrix` are exact
  inverses at four test points each (corners and an inner point).
- **N-up:** `seenMatrix` for all four turns (checked by hand, and by the test above); `LayerUtility`'s own /Matrix is
  removed so it is not applied twice; the bbox is the crop box, so the crop origin is honoured. Grid order is top row
  first, left to right. The sheet turns sideways for 2 and 6 (for 6, it beats the portrait 2 × 3 by about 5 % in page
  scale on A4). Mixed page sizes are fitted per cell.
- **Watermark/page-number placement** (`WatermarkGeometry.toPage`, `PageNumberGeometry.place`): correct for all four
  turns. The crop-box lower-left is added when drawing, and the text angle is the page turn plus the seen angle. The
  scratch test agrees with Crop's mapping for all four turns.
- **Straighten:** the angle sign (lines falling right = positive = clockwise as seen) matches the projection score;
  the correction is an anticlockwise turn in user space about the crop-box centre (`e`, `f` checked). The measuring
  render keeps the page aspect (square pixels). /Rotate doesn't flip the direction, since a rotation keeps orientation.
- **Merge:** interleave and reverse-second order (scratch test: 3 + 2 pages reversed → 1, b2, 2, b1, 3); form field
  names de-duplicated; password per file.
- **Compare:** the Myers back-trace is correct (diagonal stops at the move's start, d = 0 handled); word boxes add
  the crop-box origin and follow the text matrix's direction.
- **Bookmarks:** heading `top` from `yDirAdj` matches PDFBox measuring from the crop box's top. Untouched bookmarks
  keep their original target.
- **Remove blank pages:** conservative (text, visible annotations, or `BlankPage` must agree); links and other references
  to removed pages are cut (but see A05 for the outline).
- **Split by size:** MB = 1,000,000 bytes on both the input and `Formatter.formatShortFileSize` (SI on Android 8+), so
  the shown limit matches; an oversized single page is reported.

## Not checked or not run

- Nothing was tried on a phone. The UX checklist (360 dp, large font, TalkBack) was not run screen by screen: T34
  covers UX across the app. I noted only UX issues met while tracing the maths.
- Compare's summary-page layout and the crop editor's touch handling were read only briefly.
- Scratch tests (`AuditAScratchTest`: 4 tests, 0 failed; `AuditAInsertScratchTest`: 1 test with printed results) were
  run locally on `3a5c50d` and not committed, as the protocol asks.
