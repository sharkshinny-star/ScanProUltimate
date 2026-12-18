# Audit 2: PDF tools except edit/annotate/sign/stamp/redact (Sonnet, read-only, 2026-12-18)
Paths under app/src/main/java/com/example/scanpro/feature/tools/. Tools from ToolCatalogue.kt: Merge, Split, Compress, Rotate, Extract, Delete, Organise, Add scan, Crop, Blank pages, N-up, Bookmarks, Page numbers, Header/footer, Office→PDF, Images→PDF, PDF→images, Extract images, PDF→text/Word/Excel/PPT, Translate, Protect, Unlock, File info, Sanitise, Repair, OCR, Straighten, Greyscale, Invert, Flatten, PDF/A, Compare, Fill form, Batch.
Models to keep: CompressPdfDialog, RecolourPdfPage, ChoiceCard, ProcessingOverlay.

- T1 (S; P3) SegmentedChoice tick app-wide (ToolPage.kt:256-267). Same as audit 4 H1.
- T2 (M; P1,P6) PdfResultPreview (PdfToolParts.kt:203-280) page 1 only, 180-300 dp, no zoom. Fix: tap opens ResultPreviewScreen; inline ~45 % height.
- T3 (S; P1,P10) Swiping shows original pages for overlay tools; HeaderFooterPage.kt:191, FlattenPage, CropRedactDialogs.kt:213/435, Compress pass no uri. Fix: pass uri, per-page overlay.
- T4 (M; P1,P2,P10) File info privacy chips save at once (FileInfoScreen.kt:~117-137). Fix: stage, strike through rows, "Remove 7 fields?" cards, before/after count.
- T5 (L; P1,P6,P9) Fill form list only, not on ToolPage (FormFillDialog.kt:60-200). Same as audit 3 E3/E4.
- T6 (M; P5,P6,P9) Straighten 48×64 thumbnails, no manual angle, own dialog (StraightenPagesEditor.kt:165-310); text pages silently disabled. Fix: large before/after, angle slider/±0.5°, all/none, explain + "straighten anyway".
- T7 (M; P1-P3,P6) PDF→images typed range, 180 dp single preview (PdfToImagesDialog.kt:~203-232). Fix: thumbnail grid picker, quick chips, size per DPI.
- T8 (M; P2) Protect has open password only (PdfToolDialogs.kt:60-240, imaging/PdfSecurity.kt). Fix: "Needs a password to open" / "Opens but cannot be printed, copied or edited" (owner password); theme colours for strength bar.
- T9 (M; P1) PDF→Word/Excel/Text no output preview (PdfTextInsertDialogs.kt:95-190). Fix: sample text/table/paragraphs; page range; layout vs reading order; subtitles on every format card. (Coordinate with the converter helper.)
- T10 (M; P1,P2) OCR "script" jargon, no preview (FormFillDialog.kt:299-341, ToolChoices.kt). Fix: quick OCR of page 1 with boxes, auto-detect, "Language of the text" with examples, page range.
- T11 (S; P4) One-line names: PickedFileRow (ToolFlowParts.kt), ComparePdfsPage.kt:137, PdfAExportPage.kt:47, BatchToolPage.kt:134-141 & ~370, MergeEditor.kt:341, Straighten, Bookmarks. Fix: shared FileNameText (2 lines, middle ellipsis keeps extension, tooltip). (Check overlap with the picker helper.)
- T12 (L; P1,P5,P6) Merge: no merged preview, options in a growing bottom bar (MergeEditor.kt:190-260, 400-457). Fix: options in content, per-file page strip, deselect/rotate pages, "Preview merged result".
- T13 (M; P9) Inconsistent action labels (ToolPageScaffold.kt:85-134; PageOrganizerChrome.kt:177 "Save"). Fix: verb matching the tile + output count everywhere.
- T14 (S; P5) Rotate clockwise only (PageOrganizer.kt:400-527). Fix: left/right per page, rotate selected/all left/right, landscape/odd selectors.
- T15 (S; P2,P5) Extract/Delete only tick all/none (PageOrganizer.kt:395-440). Fix: odd/even/range/invert, "to here" range select.
- T16 (M; P5,P6,P8) Blank pages 96 dp tiles, fixed threshold (PageToolPages.kt:258-371). Fix: "How strict?" slider, 140 dp tiles, long-press enlarge.
- T17 (M; P2,P3,P5) Bookmarks typed page, six unlabelled icons (BookmarksEditorPage.kt:233-300). Same as audit 3 E20.
- T18 (L; P1,P2,P5) Batch text-heavy, no preview, limited steps (BatchToolPage.kt:90-456). Fix: live thumbnail after the chain, step cards sheet, drag reorder, add OCR/Sanitise/Blank pages, preset sentence.
- T19 (S; P1,P4,P9) PDF/A no file row or facts (PdfAExportPage.kt:30-75). Fix: PickedFileRow, facts card, size estimate.
- T20 (M; P1,P2) Compare outputs only a marked PDF (ComparePdfsPage.kt:50-110). Fix: pre-scan "12 changes on 4 pages" with thumbnails, Swap, visual diff for scans.
- T21 (S-M; P8) Greyscale/Invert/Flatten/OCR all pages only; Greyscale rasterises (EditToolPages.kt). Fix: shared page-range row, notice card above the button, keep text selectable where possible.
- T22 (M; P8,P10) Output names stack suffixes, no rename (ToolOutputNames.kt, PdfToolsViewModel.kt:506). Fix: editable "Save as", replace the previous suffix. Same as audit 4 H25.
- T23 (S; P1,P3) Compress unit toggle cramped (CompressPdfDialog.kt:245-275), one-page preview. Fix: unit chips, swipeable or "page 1 sample".
- T24 (S; P1,P3) Sanitise plain checkboxes, no example values (SanitisePdfPage.kt:130-166). Fix: tinted rows, example values, "5 items will be removed".
- T25 (M; P1,P9) Translate text only, no save, no source language (TranslatePdfPage.kt:100-176). Fix: detected language, Save as text/PDF with the usual flow.
- T26 (M; P1,P2) Extract images: no inline thumbnails, tiny images included (ConvertToolPages.kt:~441-482). Fix: thumbnail strip, "Skip tiny pictures" on by default.
- T27 (S; P2) ToolFailureDialog stacked text buttons (ToolFlowParts.kt:~139-166); StopTaskDialog weak Stop. Fix: option cards Try again / Choose another / Repair + Close.
- T28 (S; P2,P3) N-up bare numbers (PageToolPages.kt:~215). Fix: grid-icon cards, orientation, fill order, borders, swipe sheets.
Per-tool preview needs: see the full report summary: Compress per-page badge; Greyscale/Invert swipe/zoom; Flatten/Redact-auto every page; Rotate/Extract/Delete/Organise/Blank result strip; Merge boundaries; N-up sheets; PDF→images at chosen DPI; Word/Excel/Text sample; OCR boxes; Straighten before/after; Bookmarks tree; Protect/Unlock/PDF/A/Repair facts; File info/Sanitise field lists; Fill form drawn values; Header/footer/Page numbers/Crop every page; Batch chain result; Compare changed pages; Translate side by side; Office→PDF first page.
Missing features: shared page-range picker with quick selectors; split by bookmarks/blank page/every N with divider preview; Protect permissions; compress to target with "optimise for scans"; visual compare; output rename and "Replace original / Save as copy".
