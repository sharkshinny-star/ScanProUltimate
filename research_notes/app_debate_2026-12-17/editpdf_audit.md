# Edit PDF: audit and build plan (2026-12-18)

Read-only audit of HEAD `5f63f73d` on `claude/awesome-clarke-ussjo3`. Nothing was built, run or seen on a phone. Line
numbers are as of that commit. "Needs a phone" marks anything that a Robolectric or desktop test cannot settle.
The renders in `app/build/screenshots/edit-pdf-*.png` are dated 2026-12-16 and **predate W4-C** (`bbae5239`, 2026-12-18):
they still show the old Home/Insert/Layout/Review panel, so the current toolbar has no render.

## 1. What the tool is today

| Part | Files | Notes |
|---|---|---|
| Shell, mode bar (Edit text, Add text, Mark up, Image or stamp), Undo/Redo/Save | `feature/tools/edit/EditPdfShell.kt`, `EditPdfSession.kt`, `EditPdfSessionViewModel.kt` | Leaving a mode with changes writes a **full new working PDF** (segment). Undo steps back across segments; Redo does not. |
| Edit/Add text editor | `EditPdfTextEditor.kt` (page, tap, drag, zoom), `EditPdfPanels.kt` (W4-C: tabs Text · Insert · Page · Changes, one 48 dp toolbar row, one colour entry), `EditPdfSheets.kt`, `EditPdfControls.kt`, `EditPdfTextViewModel.kt` | Words are typed in a bottom sheet (`TextSheet`, 2–6 lines, 2,000 chars), not on the page. Preview = engine applied to a one-page copy, then `PdfRenderer`, debounced 150 ms. 50 undo steps survive process death. |
| Text engine | `imaging/PdfTextEditor.kt` (1,366 lines), `PdfTextEditTool.kt` (session, save, `PhoneTextShaper`, `CarriedFonts`) | Line spans from `PDFTextStripper`; glyphs cut from the page's own content by rewriting TJ; new words drawn appended. Font: own font if it has the letters, sibling weight from page resources, carried font (Roboto/Inter/Gelasio/Montserrat, Latin only), standard 14, phone font; joined scripts (U+0590–U+109F, Khmer) drawn as **outlines** by Android's shaper. Paragraph edit, push-down of lines below, lists, justify, super/subscript, highlight, underline, strike. Hidden OCR text refused. |
| Mark up | `AnnotatePdfEditor.kt`, `AnnotatePdfViewModel.kt`, `imaging/PdfAnnotateTools.kt` | Highlight/underline/strike (snap to words), pen, rectangle, arrow, note. Real PDF annotations with appearance streams and Print flag. 100 undo steps. |
| Image or stamp | `feature/tools/image/AddImagePage.kt`, `imaging/PdfAddImageTools.kt` | Drag and pinch on a preview of **page 1**; burned into page content at once. |
| Save | `PdfToolsViewModel.saveEditSession` (l. 1564), `saveOverOriginal` (l. 1602), `imaging/OriginalPdfReplace.kt` | Save a copy (Made with tools) or Save to original (writable providers, safety copy kept, signed-PDF warning, re-lock of protected PDFs, never for owner-password PDFs). |

What works well (keep it): offline and free; cut-not-cover for ordinary content with correct TJ maths (Tc/Tw/Th handled
in `withoutGlyphs`, l. 741); F290 operator counting; rotated pages and offset crop boxes mapped (`PageShape`); fake-bold
copies removed; sibling-weight font reuse; preview equals the saved result; per-page copy cache (PLAN-perf-1); bounded
preview bitmaps (10 MP); undo survives process death; protected PDFs re-locked (F458); safety copy on overwrite; honest
notes ("similar font", "written over a white box"); 40 engine tests in `PdfTextEditorTest.kt` plus save/session/layout tests.

## 2. Market comparison

| Capability | Best in market (source) | ScanPro now |
|---|---|---|
| Tap-to-edit existing text | Acrobat Android: move, resize, restyle text **blocks**, edit part of a block, bullets, copy/paste text, undo/redo ([Adobe devnet](https://www.adobe.com/devnet-docs/acrobat/android/en/editpdf.html)); paid only ([Adobe help](https://helpx.adobe.com/acrobat/mobile/edit-text-images/edit-text.html)). iLovePDF mobile: "Content Editor" edits real text matching font and layout ([iLovePDF guide](https://www.ilovepdf.com/blog/pdf-editor-android-ios)). PDFelement: edit text "keeping layout" ([Wondershare](https://pdf.wondershare.com/pdfelement-android)). Xodo 10.x: "advanced text editing" ([APKMirror notes](https://www.apkmirror.com/apk/apryse-software-inc/xodo-pdf-reader-editor/all-pdf-editor-reader-xodo-10-1-0-release)). | Line or paragraph level, edited in a sheet, not on the page. Free. |
| Font match | Even Acrobat mobile swaps to a default font when the font is not on the device ([Adobe community](https://community.adobe.com/t5/acrobat-reader-mobile-discussions/is-futura-pt-not-compatible-with-mobile-app/td-p/12749983), [Adobe KB](https://helpx.adobe.com/acrobat/kb/error-no-available-system-font.html)). | Same limit, but the **whole line** switches font even for a one-letter fix. |
| Images | Acrobat: add, move, resize, rotate, delete, edit existing images (devnet above). | Add only, page 1 preview, no move/rotate after adding. Existing images: not editable (P6, leave out). |
| Shapes, lines, arrows, freehand | iLovePDF: lines, arrows, shapes, freehand ([guide](https://www.ilovepdf.com/blog/pdf-editor-android-ios)); Smallpdf: text, images, shapes ([App Store](https://apps.apple.com/app/id1485259500)); Foxit: text, images, shapes ([App Store](https://apps.apple.com/us/app/foxit-mobilepdf-pdf-reader/id507040546)). | Rectangle, arrow, pen. No ellipse, line, text box, callout, eraser. |
| Stylus | Google Drive Android: annotate with stylus or finger ([Google help](https://support.google.com/drive/answer/13207179)); Xodo praised for stylus notes ([G2](https://www.g2.com/products/Xodo/reviews)). | No stylus mode, no palm rejection, no smoothing. |
| Signatures | Foxit Fill & Sign keeps saved signatures ([App Store](https://apps.apple.com/us/app/foxit-mobilepdf-pdf-reader/id507040546)); Smallpdf, iLovePDF e-sign in editor. | Separate Sign tool; not a mode of Edit PDF. |
| Redaction | Xodo: true redaction of text, areas, pages, search terms ([Xodo blog](https://www.xodo.com/blog/how-to-use-xodo-pdf-reader-and-editor-mobile-app)). | Separate Redact tool (good); Edit's "delete" can leave words in the file. |
| Undo, autosave, save | Acrobat: undo/redo, tap outside to commit (devnet). General knowledge (not verified for 2026): Acrobat and Xodo save to the same file and keep you in the document. | Undo across modes, no redo across modes; Save leaves the editor (routes to the Saving screen); good crash recovery. |
| Snapping, guides, multi-select, copy/paste objects | General knowledge: desktop editors have guides; mobile editors mostly offer copy/paste and duplicate, few have guides. | Duplicate only; arrows to nudge; no guides, no multi-select. |

Positioning stays as in `docs/PENDING_ACTIONS.md` §1: never promise Word-like reflow; win on free, offline, no account,
fewer taps, honest notes, Indian scripts.

## 3. Problems, ranked (bugs first)

Severity: P1 = wrong or unsafe result, P2 = clearly worse than competitors or broken for a group of users, P3 = polish.

| # | Sev | Problem | Where | Failure scenario |
|---|---|---|---|---|
| B1 | P1 | "Delete" or edit of text inside a nested drawing (Form XObject) is only **covered by a white box**; the old words stay in the file and extract, and the box is white on any background. | `PdfTextEditor.kt:830` (`cover`), `Reader.showForm` depth (l. 527, 537: `ref = null`) | A PDF whose page was wrapped as a form by an overlay, N-up or stamping tool, or a letterhead in a form: the user deletes a phone number, saves, shares; the number is still searchable and copyable, and a white rectangle sits on the coloured header. The note appears only after Save. |
| B2 | P1 | Edited **Tamil, Hindi, Telugu, Malayalam, Kannada, Bengali, Arabic** text is written as filled outlines with no text: not searchable, not copyable, not read by screen readers; Find and replace cannot find it next time. | `PdfTextEditor.kt:1244-1260` (shaper branch), `needsShaping` l. 210 | Edit a name in a Tamil ration form; the saved PDF looks right, but searching the new name finds nothing and a reader app reads silence. For an India-first app this is the main market. |
| B3 | P2 | Replacement ignores the line's own character spacing (Tc), word spacing (Tw) and horizontal scaling (Tz). | `unchanged()` l. 949 (no spacing copied), `plan`/`drawBlock` l. 1111, 1175 | A justified paragraph (Tw) or a tracked heading (Tc) or condensed table text (Tz 80 %): fix one word and the line becomes wider or narrower than its neighbours, ragged or overlapping. |
| B4 | P2 | Longer text runs into the **next column on the same baseline**; wrap is off by default and, when on, wraps at the page's right edge, not at the neighbour. | `PdfTextEditor.kt:369`, `326`, `Edit.wrap = false` l. 136 | Invoice row "Widget" → "Widget deluxe edition" draws over the Qty and Price cells. |
| B5 | P2 | One substitute letter changes the **whole line's** font; kerning of the original TJ is lost even in the same font. | `chooseFont` l. 868, `drawBlock` `showText` l. 1274 | Subset font lacks "₹": the whole line becomes Helvetica in a Calibri document. |
| B6 | P2 | Pen strokes are jagged and drop samples: only `change.position` per event, no historical points, no smoothing or simplification; every point is stored. | `AnnotatePdfEditor.kt:586`, `660`; `PdfAnnotateTools.kt:421` | Fast signature-like scribble shows corners; long strokes bloat the session JSON and the PDF. |
| B7 | P2 | Annotations already in the file (including those made in an earlier Mark up stint of the same session) cannot be selected, moved, recoloured or deleted. | `AnnotatePdfViewModel.kt:339-350` (hit test on new only), `AnnotatePdfEditor.kt:620` (existing drawn only) | Highlight, switch to Edit text, come back: the highlight cannot be removed except by Undo through everything since. |
| B8 | P2 | TalkBack cannot reach a line of text: the page is a `Canvas` with tap gestures and no semantics (0 `semantics` in `EditPdfTextEditor.kt`). | `EditPdfTextEditor.kt:784-810` | A blind user can only use Find and replace. |
| B9 | P2 | Image or stamp always previews and places on **page 1** and uses page 1's shape for every chosen page. | `AddImagePage.kt:187`, `239`; `EditPdfShell.kt:195` (no page passed) | On page 7 (landscape) the user adds a logo; the preview shows page 1 (portrait); the placement is clamped to the wrong shape. |
| B10 | P2 | Each mode switch writes a **full PDF** and each editor copies the file again into cache. | `EditPdfSessionViewModel.kt:201-232`, `PdfTextEditSession.open`, `AnnotatePdfViewModel.openCopy` | 150-page 80 MB scan: every switch is a long spinner and several copies on disk. Unmeasured; needs a phone. |
| B11 | P3 | Redo does not cross modes (a stepped-back segment is deleted). | `EditPdfSession.kt:82`, `EditPdfSessionViewModel.kt:179-185` | Undo one step too far into the previous mode: that work cannot be redone. |
| B12 | P3 | Page bitmap is 1,600 px wide and zoom only scales it (up to 5×). | `EditPdfTextEditor.kt:240`, `781` | 8 pt footnotes blur above about 1.6× on a 1080 px phone. Needs a phone. |
| B13 | P3 | Tap targets are the line boxes plus 4 pt slack. | `EditPdfTextEditor.kt:794` | At fit zoom a 9 pt line is about 5 dp tall; mis-taps on dense pages. |
| B14 | P3 | Copy says "Your original PDF is not changed" even when Save to original is offered. | `EditPdfPanels.kt:419`, `EditPdfSheets.kt:507` | Contradicts the Save dialog. |
| B15 | P3 | Signed-PDF warning only on Save to original; Save a copy of a signed PDF silently makes a copy whose signature shows as invalid. | `EditPdfShell.kt:101`, `PdfToolsScreen.kt:795` | Shared copy shows "signature invalid" in Acrobat. |
| B16 | P3 | Tagged PDFs: new words are appended at the end of the content, outside the structure tree; `/ActualText` on cut glyphs may keep the old words extractable (not tested). | `apply` l. 307 (append stream) | Screen readers read the edited line last; possible leak of old words. Needs an engine test with a Word-exported tagged PDF. |
| B17 | P3 | CJK and emoji: no phone font fits (`PdfTextLayer.kt:165` lists Roboto, NotoSans, DroidSans) so the line is skipped. | `chooseStandard` l. 913 | Low priority for the market; the note must say why. |
| B18 | P3 | Each Save to original adds a full "before edit" copy to Made with tools; they pile up. | `PdfToolsViewModel.kt:1606` | Ten saves of a 40 MB PDF = 400 MB. |
| B19 | P3 | Save leaves the editor (Saving screen) and the in-editor Save sheet asks for a name, then the shell's Save dialog asks again (likely; verify on a phone). | `EditPdfSheets.kt:497`, `EditPdfShell.kt:254`, `PdfToolsScreen.kt:803` | Two dialogs, then the user must reopen the file to keep editing. |
| B20 | P3 | Mode bar: four chips scroll sideways in a 56 dp row beside Undo, Redo, Save; at 360 dp and 200 % text only one or two show. Tab "Page" holds paragraph, lists and position, not page tools. | `EditPdfShell.kt:345`, `EditPdfPanels.kt:227` | Modes are hard to find; "Page" misleads. Needs a render after W4-C. |

Checked and fine: TJ cut maths with Tc/Tw/Th; Type3 char procs not miscounted (nested guard); rotated and cropped pages;
annotation Print flag set (`PdfAnnotateTools.kt:473`); protected PDFs re-locked (F458), `isAllSecurityToBeRemoved`
in `PdfTextEditTool.kt:301` is only reached through the session, which refuses to save when it cannot re-lock; old
content streams are not kept by PDFBox's full save; hidden OCR text refused.

## 4. Improvements, ranked

| # | Improvement | Market example | Impact | Effort | Risk |
|---|---|---|---|---|---|
| I1 | **Minimal-diff replacement**: cut and redraw only the changed words; keep unchanged glyphs in the original font with their kerning; carry Tc, Tw, Tz; wrap at the nearest span on the same baseline (fixes B3, B4, B5). | Acrobat, iLovePDF "matches the original font and layout" | High | L | M (engine) |
| I2 | **True delete in nested drawings**: on edited pages, inline the Form XObjects that hold the touched text (replace `Do` with `q cm … Q` of the form's content, merge resources), then cut as usual; if inlining fails, sample the background colour from the render for the cover and warn **before** Save (fixes B1). | Xodo true redaction | High (trust) | M | M |
| I3 | **Searchable Indian-script edits**: keep the shaped outlines and add the same words as invisible text (render mode 3) over them with the app's `UnicodeTextFont`/`InvisiblePdfTextLayer` path; later, embed a subset Noto Indic font with glyph IDs and ToUnicode (fixes B2). | None of the big editors handles Indic well (general knowledge): a real edge | High (India) | S–M | L |
| I4 | **Inline on-page editing**: the selected line becomes a text field at its place and size (zoom to it), word-level tap selects a word, a side handle sets wrap width; the bottom sheet stays for formatting. | Acrobat devnet: edit a selected portion, resize blocks | High | L | M (UI) |
| I5 | **Objects stay objects until Save**: added text boxes, images, stamps, shapes and signatures are selectable, movable, resizable, rotatable and deletable for the whole session (one op log), on the current page (fixes B9). | Acrobat images: move, resize, rotate | High | L | M |
| I6 | **Mark-up upgrade**: historical points, smoothing and simplification, stylus-only switch; eraser; select/move/resize/recolour/delete any annotation incl. existing ones; ellipse, line, text box (FreeText), callout (fixes B6, B7). | Google Drive stylus annotate; iLovePDF shapes, Xodo | High | M | L |
| I7 | **Sign and initials as a mode** of Edit PDF, reusing `SignPdfEngine` and saved signatures; date stamp. | Foxit Fill & Sign, Smallpdf, iLovePDF | Med-High | M | L |
| I8 | **Page view**: continuous vertical scroll with a thumbnail strip; crisp tiled re-render at zoom; page tools in the editor (rotate, delete, insert blank, reorder) reusing existing page engines (fixes B12, B20 "Page"). | Xodo, Acrobat | Med-High | M–L | M |
| I9 | **Save model**: one Save (overwrite where allowed) + Save a copy, one dialog, stay in the editor after saving; incremental save for annotation-only changes (keeps signatures valid where the PDF allows); keep only the newest safety copy per file (fixes B14, B15, B18, B19). | General knowledge: Acrobat and Xodo save in place | Med | M | M (data safety) |
| I10 | **Accessibility**: a TalkBack node per line ("Line 3 of 24, Total ₹4,500"), custom actions Edit, Delete, Move; larger hit slack at fit zoom; 200 % text layout of every panel (fixes B8, B13). | Android accessibility guidelines | Med | M | L |
| I11 | One session op log applied once at Save: no full PDF per mode switch, Redo across modes, page kept across modes (fixes B10, B11). | — | Med | L | H (architecture) |
| I12 | Smaller: copy/paste and multi-select of added objects; alignment guides and snapping to page centre and text lines; links (add/edit URL and page links); comments list; flatten option at Save; tap a form field to fill it. | General knowledge | Low–Med | S–M each | L |

## 5. Build plan

Rules for every package: British English; bounded sizes in bars and slots; Robolectric layout test of the real screen at
**360 dp, 200 % font scale and Tamil** (pattern `FilesTopBarLayoutTest`, see `EditPdfToolbarLayoutTest`); engine work ships
with desktop engine tests in `PdfTextEditorTest.kt`-style files; update the four reference files; device check recorded
in `AUDIT_FINDINGS.md` as unverified until seen on a phone. Packages in one wave own disjoint files.

### Wave 1: fix what is wrong (parallel, small to medium)

| Pkg | Scope | Files owned | Acceptance tests |
|---|---|---|---|
| W1-A Engine fidelity | B3, B4, B16 (ActualText of cut glyphs dropped from the marked-content property list; test with tagged sample), B17 note | `imaging/PdfTextEditor.kt`, `test/.../PdfTextEditorTest.kt` | Tc/Tw/Tz line: edited line width within 2 % of the same text set with those values; invoice row: new text wraps before the next cell's left edge, cell untouched; tagged PDF: old word not in `PDFTextStripper` output nor in any `/ActualText`. |
| W1-B Searchable Indic | B2 via invisible text over shaped edits, done after `apply` from its `placed` boxes (no engine change) | `imaging/PdfTextEditTool.kt`, new `imaging/ShapedTextLayer.kt`, new test | Tamil and Devanagari edit: `PDFTextStripper` finds the new words on that page; invisible text sits inside the placed box; file growth < 60 KB. Needs a phone: Android shaper output. |
| W1-C Ink quality | B6: historical points, Catmull-Rom smoothing, Douglas-Peucker simplification (tolerance 0.3 pt), stylus-only switch | `AnnotatePdfEditor.kt` (gesture and draw only), new `imaging/InkSmoothing.kt`, new test | 1,000-point stroke simplified to < 200 points with max deviation ≤ 0.3 pt; layout test of the pen bar at 360 dp/200 %/Tamil. Feel needs a phone. |
| W1-D Screen fixes | B8 (semantics per line, custom actions), B9 (current page passed to Image mode), B13 (min 24 dp hit slack at fit zoom), B14 copy, B15 warning on Save a copy too, B20 tab renamed ("Paragraph") | `EditPdfTextEditor.kt`, `EditPdfShell.kt`, `EditPdfPanels.kt`, `EditPdfSheets.kt`, `feature/tools/image/AddImagePage.kt`, strings (6 locales) | TalkBack node count = visible lines, custom actions fire; Image mode opens on the shown page with its aspect; Save copy text varies with the choice; layout tests at 360 dp/200 %/Tamil of mode bar, toolbar row, Image mode. |

### Wave 2: core upgrades (parallel)

| Pkg | Scope | Files owned | Acceptance tests |
|---|---|---|---|
| W2-A Minimal diff + true delete | I1, I2: per-word diff, keep unchanged glyphs, kerning from the font's kern data for drawn runs; Form XObject inlining on touched pages; background-sampled cover as fallback with pre-Save warning | `imaging/PdfTextEditor.kt`, new `imaging/PdfFormInliner.kt`, engine tests | One-letter fix in a subset font: only that word changes font (glyph count of other words unchanged); delete inside a form: word absent from extraction, `covered == 0`; nested forms 3 deep; shared form used on 2 pages unchanged on the other page. |
| W2-B Mark-up objects | I6 rest: select/move/resize/recolour/delete existing and new annotations, eraser, ellipse, line, FreeText, callout | `imaging/PdfAnnotateTools.kt`, `AnnotatePdfViewModel.kt`, `AnnotatePdfEditor.kt` | Round trip: read existing annotation, move it, save, re-read at the new rect; eraser removes a crossed ink stroke; FreeText has an appearance stream and prints; layout tests of the tool row. |
| W2-C Sign mode | I7: Sign and initials mode using `SignPdfEngine` and saved signatures | `EditPdfSession.kt` (enum), new `feature/tools/edit/SignModePage.kt`, `SignPdfEngine.kt` (read-only use) | Mode switch keeps text edits; signature placed on the shown page; layout test 360 dp/200 %/Tamil. |
| W2-D Page view | I8: continuous scroll, thumbnail strip, tiled re-render at zoom ≥ 1.5×, page rotate/delete/insert blank in the editor | new `feature/tools/edit/EditPdfPageView.kt`, `EditPdfTextEditor.kt` (swap view), `PdfTextEditTool.kt` render API | Tile bitmaps ≤ 10 MP total; 100-page fixture scrolls without loading more than 5 pages; page rotate keeps edits on later pages. Smoothness needs a phone (release build). |

W2-D touches `EditPdfTextEditor.kt` and `PdfTextEditTool.kt`, so it starts after W1-B and W1-D are merged.

### Wave 3: architecture and editing feel (W3-A first, then B and C in parallel)

| Pkg | Scope | Files owned | Acceptance tests |
|---|---|---|---|
| W3-A One op log | I11 and I5: every change (text edit, annotation, image, signature) is an op; applied once at Save; Redo across modes; page kept across modes; added objects editable all session | `EditPdfSession.kt`, `EditPdfSessionViewModel.kt`, `EditPdfShell.kt`, `PdfAddImageTools.kt` | Switching modes 10 times writes no PDF; undo/redo across 3 modes in order; process death restores ops; 100 MB fixture: mode switch < 100 ms on desktop. ARCHITECTURE.md change first (documented decision). |
| W3-B Save model | I9: one dialog, stay in editor, incremental save for annotation-only changes, newest safety copy only | `imaging/OriginalPdfReplace.kt`, save part of `PdfToolsViewModel.kt`, `EditSaveDialog` in `EditPdfShell.kt` (after W3-A) | Signed fixture + highlight only: signature still validates with PDFBox; after Save the editor is open with Undo cleared and changes count 0; safety copies per file ≤ 1. Security-sensitive: write it up before coding. |
| W3-C Inline editing | I4: field on the page at the span's place, word tap, wrap-width handle | `EditPdfTextEditor.kt`, new `feature/tools/edit/InlineTextField.kt` | Focused field keeps its bounded size (`requiredHeight`), keyboard does not push the toolbar off at 360 dp/200 %/Tamil; IME composition for Tamil keeps preview in step. Needs a phone (IME). |
| W3-D Extras | I12: copy/paste, multi-select, guides, links, flatten on Save, tap field to fill | split per item, each its own files | Per item. |

### Needs a phone

B10 and W2-D/W3-A timings on 100-page and 100 MB PDFs; B12 sharpness; W1-B shaping on real Android fonts; W1-C pen feel
and stylus; W3-C IME behaviour (Tamil, Hindi keyboards); TalkBack walk-through of W1-D; Save to original through
Files, Drive and WhatsApp providers; the W4-C toolbar itself (no render after `bbae5239`).
