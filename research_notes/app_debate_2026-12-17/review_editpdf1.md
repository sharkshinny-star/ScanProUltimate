# Review: Edit PDF round 1 (W1-A to W1-D), commits e68db1e6..3793f4fe

Date 2026-12-18. Read-only review: no Gradle, no tests run, no device. Commits reviewed: 16df857c (B3), eb3c0f52 (B4),
01dedc24 (B5), be3d6280 (B16), 6befc0e1 (W1-B), 60b00d08 (W1-C), 3793f4fe (W1-D). Line numbers are at HEAD 3793f4fe.

**Verdict: go**, with M1 and M2 fixed or recorded as open before the round is reported as done. No blocker found: no path
was found by which a deleted or replaced word survives in the saved file through the new code. The paths that still
leak are older ones (form XObject text is covered, not cut; outlines, annotations and metadata are not touched), and the
tool already reports them as "covered".

## Privacy check (focus 1)

- **Run logic and kerning (B5):** `show()` (PdfTextEditor.kt:1600-1617) writes only the new row text. A TJ array
  holds pieces of that text and numbers, never old characters. `buildSpans`' new `spaced` and `chars` bookkeeping
  (:727-760) affects only kerning lookup; which glyphs are removed is unchanged (`run.subList(from, to + 1)` is the
  same as the old `dropWhile` and `dropLastWhile`). OK.
- **ActualText, Alt and E (B16, :818-931):** these are dropped from every open BDC property list (inline, or by name
  from /Properties) around an instruction with glyphs cut, and from the MCID owner in the ParentTree. They are written
  before the tokens, so the inline dictionaries in `out` are the edited ones. Ancestors' alternative texts are dropped
  only on an exact word match against `gone` (see m4). OK for the common Word or Acrobat tagging.
- **ShapedTextLayer (W1-B):** this writes `edit.text`, the new words, never the old ones. `PdfTextEditTool.save`
  always loads from `uri` (the segment's base), so saving again in the same segment does not duplicate words. The test
  `theEditToolWritesTheLayerWithThePhonesShaper` covers this. A later segment applies only its own edits, so there is no
  duplication across segments either. Rotation and crop offset: `placedOf` (:502) and
  `PdfTextLayerMath.toPageSpace` both work in crop-box display points. Rotation 90 is tested; a non-zero crop-box
  origin is not (plausible OK).
- **Accessibility of untouched content:** dropping a BDC's or a /P owner's /ActualText also removes it for the
  untouched glyphs in the same marked content, or for every page that shares a named /Properties entry. Readers then
  fall back to the glyphs' ToUnicode. This is an accepted trade-off (privacy first). New words are still appended
  untagged, so tag-based readers may skip the edited line (the rest of B16, still open).

## Findings

### M1 (major) A shaped edit turns into a "hidden OCR" line in every later pass: it can't be edited or deleted, the toast is wrong, and Replace all skips it silently
- `ShapedTextLayer.append` writes the words with render mode 3, so `makeSpan` (PdfTextEditor.kt:801) marks them
  `invisible`. Later, `apply` skips them (:274), `replaceAll` skips them (:1275), and a tap shows
  `tools_edit_hidden_text` ("hidden OCR text over a scanned photo…", EditPdfTextEditor.kt:484).
- Scenario: the user types a Tamil name in Edit text, goes to Mark up, then comes back to Edit text (a new segment
  whose base has the layer). Tapping the Tamil words says it is a scanned photo. Find lists the name, but Replace all
  changes 0 of those hits with no message. Covering the outline with a whiteout or a stamp leaves the name searchable and
  copyable underneath. Before W1-B the outline was a picture with no text; now the editor has text it cannot remove,
  and the only way out is Undo across segments.
- Minimal fix: mark the layer (wrap it in `/ShapedText <</MCID…>> BDC` or a private marked-content tag, or keep the
  per-session list of placed boxes). Treat those spans as "shaped edit": on tap, say that edited Indian-script or Arabic
  text cannot be changed again and offer Delete. Delete cuts the invisible glyphs (they are in the page's own content,
  so `withoutGlyphs` can remove them) and covers the outline. At least, give these spans their own toast, and let
  `replaceAll` report the skipped count.

### M2 (major, process) Reference files, device check and CI hygiene not done for this round
- AUDIT_FINDINGS.md, BUILD_AND_TEST.md and AGENT_HANDOFF.md have no entries for B3, B4, B5, B16, W1-B, W1-C or
  W1-D. The last records commit is 8ec31506 (round 6). CLAUDE.md requires them in the same commit.
- W1-D changes UI (tab row, chip heights, floating bar width, LineNodes). The ground rule asks for a device check
  recorded in AUDIT_FINDINGS (R-item); none is recorded.
- 6befc0e1 is a code commit marked `[skip ci]`. Harmless only while it is not the last commit of a push.
- Fix: add F-entries (and an R-item for the device check of TalkBack lines, tap reach, the tab row at 200 %, and Image
  on the current page), update "Latest results" with what was actually run, then run `scripts/remaining-work.py`.

### m1 (minor) Right- and centre-aligned edits are not held by the column limit (B4)
- `fit()` (PdfTextEditor.kt:157-175, `reach = along + width`) and `neighbour()` (:138-148) only look right. For
  Align.RIGHT, `along = box - width`, so `reach == box <= limit` and nothing shrinks. The text grows left into the
  previous cell. CENTRE checks only the right half.
- Scenario: a right-aligned Total column, where the user sets the line to Right and types a longer amount; it overlaps
  the Price cell.
- Fix: also find the left neighbour (`o.right <= span.left - 0.8 * size`) and, for RIGHT or CENTRE, test
  `along >= leftLimit`. Or limit the B4 claim in the docs to left-aligned lines.

### m2 (minor) The half-size fallback wraps and pushes rows, which the doc says it avoids
- `fit()` :172-174 breaks at `limit` at half size when even half size does not fit. With `pushBelow` the extra advance
  (:289-292, using `plan.drawn`) pushes the lines below in one column only, the table break the KDoc says was rejected.
- Fix: do not push for a fitted block (`plan.drawn.size < plan.edit.size`), or allow overflow at the floor size and
  report it.

### m3 (minor, plausible) Negative or zero Tz makes edited text 5 % wide
- `Spacing(..., (horizontalScaling / 100f).coerceIn(0.05f, 10f))` (:121) and `kernOf` (:577): Tz 0 or negative
  (mirrored or hidden text tricks) becomes 0.05.
- Fix: when `tz <= 0` or the value is not finite, fall back to 1f (do not carry it).

### m4 (minor, plausible) Ancestor /ActualText and /Alt are matched by exact words only
- `dropAlternatives` (:381-385) removes an ancestor's text only if `words(value).any { it in gone }`. This misses CJK
  (no spaces, so a whole line is one "word"), hyphenated words ("confi-" plus "dential" against "confidential"), and
  numbers written differently ("4111 1111" against "41111111").
- The own MCID element is always cleared, so this matters only for ActualText on a /Sect, /Div or /Table level, which
  is rare.
- Fix: for ancestors, also match when the value with non-letters stripped contains any gone word with non-letters
  stripped (of 3 or more characters).

### m5 (minor) letterSpacing changed meaning: preview and restored sessions differ on lines with Tc ≠ 0
- `Edit.letterSpacing` is now added to the line's own Tc and then scaled by Tz (:121, and the Spacing KDoc). The format
  sheet's preview (EditPdfPanels.kt:207) still draws `letterSpacing.sp` alone, and the -2 clamp
  (EditPdfSheets.kt:277) now works relative to the line's own Tc.
- Edits restored from before the update (rememberSaveable, resumed sessions, F690) come out with the line's Tc added.
  Old Tc was 0 for most lines, so the impact is small.
- There are no other callers (PdfStampTools does not use it). The KDoc says "in points", but on a Tz 50 % line +2 gives
  1 pt.
- Fix: note in the KDoc that the value is scaled by Tz. Optionally add the line's Tc to the preview.

### m6 (minor) The tap reach now selects lines from about 30 pt away; tapping blank space rarely deselects
- `pickBox` with `TAP_MIN_DP = 48` (EditPdfTextEditor.kt:807-809, 891-909): at zoom 1 on a 411 dp phone, 48 dp is
  about 71 page points. A 12 pt line counts as about 71 pt tall and a short word as about 71 pt wide (plus 8 dp of
  slack). On a dense page almost no tap "lets go".
- Choosing the nearest line is correct, at page edges and at zoom too (reach divides by `zoom * perPoint`).
- Fix: apply the 48 dp minimum only when no box is within the 8 dp slack, or cap the padding at half the gap to the
  next line.

### m7 (minor) TalkBack lines include hidden OCR spans and offer actions that only toast
- `boxes` (:409-428) is not filtered for `invisible`, so on a scanned and OCR'd PDF every OCR line gets a LineNode with
  Edit, Delete and Move. Each action calls `onSelect`, which toasts and selects nothing. Delete and Move are then
  no-ops (`change` returns on a null selection), so there is no data risk.
- Touch is not blocked: LineNode has semantics only and no pointer input, so taps reach the Canvas' `detectTapGestures`.
- Fix: skip invisible spans in LineNode, or give them a read-only description with no actions.

### m8 (minor, plausible) Ink smoothing runs on every frame of the live preview
- AnnotatePdfEditor.kt:658 calls `dragToAnnotation` (Catmull-Rom plus RDP, up to 9 passes when there are more than 400
  points) on the whole `draft` each draw. Historical samples make `draft` 2 to 4 times longer.
- `InkSmoothing.smooth` itself cannot throw or produce NaN for real input:
  - n < 3 returns early.
  - Jitter-only strokes return 2 points.
  - Knot gaps are at least 1e-3.
  - Zero or negative page size returns early.
  - A NaN page size ends up as the two endpoints.
  - `maxPoints = 1` would divide by zero, but only the default is used.
- Not measured. Fix: draw the raw polyline while drawing and smooth once on release, or smooth only the tail since the
  last fixed point.

### m9 (minor) Shaped invisible words lie across a box whose text runs vertically
- `tokensOf` (ShapedTextLayer.kt:52-103) always lays rows horizontally on the shown page. On a line that does not read
  across (a vertical heading, or text drawn unrotated on a /Rotate 90 page, as in the test sample), each word is
  squeezed into a 12 pt-wide, tall box. Search and copy work, but selection and highlight boxes look wrong.
- The rotation test only checks left and right containment.
- Fix: carry the edit's direction in `Placed`, or skip the layer and log it when `across` is false.

### m10 (minor) Signature check now parses every opened PDF in full
- PdfToolsScreen.kt:794-797 now runs `isDigitallySigned` (a full `PDDocument.load`) for every Edit PDF session, not
  only for writable originals. On a large file this competes with the editor's own load. Until it finishes,
  `originalSigned` is false, so a very fast Save a copy goes through without the warning.
- The flow cannot block or loop: Cancel returns to the Save dialog, and Confirm saves once.
- Fix: check only the trailer and AcroForm `/SigFlags`, or `/Sig` fields (load with a lenient, light parse), or cache
  the result per source.

### m11 (minor, plausible) Image on the current page: edge cases
- `loadPdfFactsFor` (AddImagePage.kt:146-154) falls back to page 1's facts if `PdfPreviewSession.open` fails, while
  `pagesMode = "this"` still places on page N, so the preview's aspect is wrong when page sizes differ.
- `sizeBytes = 0L` is passed, which is harmless here.
- In "all" mode the preview uses page N's aspect for every page (as before with page 1).
- Fix: on the fallback, use `pageIndex = null` so the choice reads "First page".

## Correctness notes verified OK (focus 2)
- Tc and Tw units: `perUnit = |Trm along| / (Tfs·Th)` gives |Tm×CTM| along the line. Tc and Tw are stored in points
  without Th, and are drawn with Tc and Tw in page space (q, identity CTM, unit Tm) and with `Tz = scale·100`.
  `measure` multiplies the sum by `scale`, which matches PDF tx = ((w0·Tfs)+Tc+Tw)·Th.
- Tw is counted only for spaces in non-Type0 fonts, per run (fallback runs included). Code 32 is assumed for U+0020,
  which is right for standard encodings.
- Kerning:
  - It is kept only for the shared head and tail, between two characters that each have a single glyph, in the line's
    own font object.
  - Gaps larger than one font size are skipped.
  - The TJ numbers are relative to font size, so they stay right after fit shrinking.
  - It is applied only when the row equals the whole text (not wrapped, not justified pieces).
  - RTL and ligature lines get no `chars`.
- Font runs: the fallback is used only when bold and italic match, no shaper is needed, and no synthetic style is used.
  `canShow` checks `hasGlyph` for embedded subsets, so a missing glyph falls back instead of drawing .notdef.
- Column detection: same-style text is split only past 2 em, and other-font words in the same sentence are under
  0.8 em, so they don't count. A right-hand number or header is a real stop. Paragraphs, moved lines and lines that do
  not read across are excluded, and so is invisible text.
- Signed-copy warning, Layout tab, Save note: wording is consistent across en, hi, kn, ml, ta and te. Placeholders
  `%1$d %2$d %3$s` are the same in all six. `tools_edit_tab_layout` is an older, unused string with the same values.

Not run: unit tests, Robolectric, any build, any device check.
