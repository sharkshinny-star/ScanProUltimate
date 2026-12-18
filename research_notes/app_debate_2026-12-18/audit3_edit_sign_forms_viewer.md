# Audit 3: Edit PDF modes, Annotate, Fill form, Fill scan, Bookmarks, Redact text, signatures, viewer (Sonnet, read-only, 2026-12-18)
Paths under app/src/main/java/com/example/scanpro/. Edit shell modes: Edit text, Add text, Mark up, Image, Sign ("Changes" is a sheet in Edit text). Standalone Annotate opens the shell's Mark up mode; Sign tool is a separate SignPdfScreen.

- E1 (M; P1,P2,P4,P10) Edit PDF save dialog EditPdfShell.kt:284 / SaveToOriginalChoice :373 vague, no preview. Fix: "How do you want to save?" sheet: "Save as a new file" (2-line editable name, .pdf) / "Replace the original" (backup kept), changed-page thumbnails, no Cancel.
- E2 (L; P1,P10) No unified final preview before save in Edit, FillScanEditor.kt:~395, FormFillDialog.kt:~143. Fix: shared "Review and save" step: paged preview from the real writer (like WatermarkEditor.kt:136), "Changed pages" filter, tap jumps back to the mode.
- E3 (L; P1,P5,P6) Fill form is a field list (FormFillDialog.kt:86-170), page never shown. Fix: page with tappable field overlays + Next/Previous strip; list as secondary; live flattened preview.
- E4 (S; P2,P10) "Flatten" jargon switch (FormFillDialog.kt:114-146). Fix: on Save two cards "Keep fillable" / "Lock the answers into the page"; remember.
- E5 (M; P5,P6,P9) Sign mode resize by slider, no handles, no zoom, tiny stamp targets (SignModePage.kt:~162, SignPdfScreen.kt:388-500). Fix: corner handles, delete chip, 48 dp halo, pinch-zoom page (reuse AnnotatePage/FillScanPage).
- E6 (M; P5,P9) Sign mode lacks every-page/duplicate (standalone has it, SignPdfScreen.kt:262-272). Fix: copy to all/next/odd/even, Duplicate, share SignPdfViewModel.copyToAllPages.
- E7 (M; P9) Two Sign UIs (SignPdfScreen vs SignModePage). Fix: route "sign" into the shell SIGN mode after parity; delete the standalone screen.
- E8 (M; P1,P2,P6) Signature pad core/ui/SignaturePad.kt:81-205: 220 dp box in an AlertDialog, jagged lines, Clear only. Fix: full-screen landscape pad, baseline, InkSmoothing, pen widths, Undo last stroke, big Done.
- E9 (M; P1,P3,P8) Typed signature SignPdfScreen.kt:538-589: Sans/Serif/Mono/Bold, no preview. Fix: live preview, 4-6 bundled handwriting fonts (offline, licence-checked), remember colour/font, save to My signatures.
- E10 (M; P2,P7) Signature library hidden (SignaturePad.kt:98-118, 223-240), long-press delete only, silent save by default. Fix: "My signatures" sheet, delete icon, default star, import from photo with background removal, "Stored only on this phone".
- E11 (S; P8) Annotate default colour yellow for all tools, not remembered (AnnotatePdfViewModel.kt:58, :383). Fix: per-tool last-used colour/width/size in prefs; Pen blue/black, Highlight yellow, Box/Note red.
- E12 (M; P3,P4,P7) Annotate ToolRow cramped 11 sp one line (AnnotatePdfEditor.kt:571-596), hint cut (~394), no coach marks in Annotate/Sign/Fill scan. Fix: 2-line labels or grouped chips, wrap hint, one-time gesture coach mark.
- E13 (S; P3) Edit mode bar chips pale selection, Sign scrolled off (EditPdfShell.kt:433-480). Fix: filled selected tab, fade edges, Undo/Redo to top bar. (Check against the R0 edit work.)
- E14 (M; P5,P9) Annotate/Sign/Fill scan use prev/next arrows (AnnotatePdfEditor.kt:~350, SignModePage.kt:183-193, FillScanEditor.kt:~265). Fix: shared thumbnail strip (viewer PageThumbStrip, PdfViewerScreen.kt:972) with marked-page dots.
- E15 (M; P5,P3) Fill scan stamps resize via -/+ only, no Redo, cramped selectors (FillScanEditor.kt:318-390, :251). Fix: pinch resize, Redo, big mode cards, auto-size to field.
- E16 (M; P1,P2,P10) Fill scan "Save (N)" and Annotate save with no name or preview. Fix: shared Review-and-save; "Review and save".
- E17 (L; P1,P6) Viewer search page-level only, no highlights (PdfViewerScreen.kt:575-620). Fix: word rects (PdfRedactTools.TextIndex), highlight boxes, real occurrence count, results sheet with snippets. (Coordinate with the viewer helper.)
- E18 (S-M; P4,P2) Viewer title one line (PdfViewerScreen.kt:555-563), flat mixed menu (:644-710), missing tools. Fix: 2-line title + tooltip, grouped menu (View/Edit/Share and export/Info), add Annotate/Bookmarks/Redact/Info.
- E19 (M; P1,P2,P10) Viewer Share sends the original at once (PdfViewerScreen.kt:638). Fix: cards Whole PDF (size) / Selected pages / Smaller copy / As images; default one tap.
- E20 (M; P1,P5) Bookmarks typed page number, arrow reorder (BookmarksEditorPage.kt:233-296). Fix: page picker grid / "this page", drag reorder and indent, thumbnails, outline preview.
- E21 (M; P1,P5,P6) Redact text preview small, no per-occurrence keep (CropRedactDialogs.kt:295-474), no OCR offer. Fix: full-screen paged preview, tap box to keep/redact, "Run OCR first".
- E22 (S; P8) Date stamp fixed format/colour (EditSignDraft.kt:131-134). Fix: format chips (18/12/2026 …), colour, remember.
- E23 (M; P8) Tap-to-drop signature can cover text (EditSignDraft.kt:213-225). Fix: overlap warning, nudge to empty area, "Suggest places" from signature lines/labels.
- E24 (S-M; P2) Three-way text-button discard dialogs (EditPdfShell.kt:248-272, AnnotatePdfEditor.kt:506-511, FillScanEditor.kt:455-460, BookmarksEditorPage.kt:116-121, FormFillDialog.kt:174-180). Fix: one shared "Unsaved changes" sheet: Save / Discard N changes / Keep editing.
- E25 (S; P8,P10) "N existing annotations" line does nothing (AnnotatePdfEditor.kt:~405); no signed/XFA hint in forms. Fix: tappable chip listing existing marks + explanation.
Missing features: signature from photo; search highlighting with snippets and text selection/copy; fill-form autofill profile (Keystore, on phone only); flatten/remove-layers/metadata clean-up options on save; viewer "next field" navigator, quick bookmark, compare original vs edited (PdfCompareTools.kt).
Cross-cutting: build one shared "Review and save" and "Unsaved changes" component in feature/tools (next to SavingEditor.kt).
