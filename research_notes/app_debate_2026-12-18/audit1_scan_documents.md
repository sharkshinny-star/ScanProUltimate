# Audit 1: camera, review, scan-saved, document screen, ID/Book/QR (Sonnet, read-only, 2026-12-18)
Paths under app/src/main/java/com/example/scanpro/. Principles P1-P10 as in the brief (preview before save; no vague dialogs; clear selection; no truncation; direct manipulation; big previews; first-time tips; never over content; consistency; saved = previewed).

- S1 (L; P1,P2,P10) Export/Share sheet DocumentScreen.kt:1257-1292 is a flat 12-row list; Share PDF shares at once with no preview. Fix: 3-4 big cards (Share PDF / Save to device / Send as images / More formats) → one "Preview and send" step (first page, page count, size, name.ext); rarer rows under More; Word text preview like TablePreviewSheet.
- S2 (M; P2,P9) Page options sheet DocumentScreen.kt:1300-1350, 17 flat rows. Fix: sections Look / Mark up / Page / Danger, big tiles for the top six.
- S3 (M; P1,P5,P8) Text annotation typed blind in TextInputDialog (DocumentScreen.kt:1497), placed at fixed x=.08,y=.08 (data/PageEditor.kt:169-181) over content. Fix: place-on-page screen, smart blank-area drop, drag/pinch, size/colour.
- S4 (M; P5) MarkupEditorDialog.kt:120-170 no undo/redo, no zoom, one-axis resize; SignaturePlacement.kt no rotate; EditTextDialog.kt no undo. Fix: undo/redo, pinch zoom/pan, two-finger rotate, nudge.
- S5 (M; P5,P6,P9) PagePreviewDialog.kt:134-175 and LargePageCard (DocumentPagesPane.kt:150-192) no swipe; pan can lose the page. Fix: HorizontalPager + filmstrip; clamp pan.
- S6 (M; P5) PageStrip reorders with earlier/later arrows; reuse review drag-reorder (ScanReviewParts.kt:223). Check overlap with Organise preview.
- S7 (M; P1,P2,P6,P10) Review Save step ScanReviewScreen.kt:1486-1515: fixed 200 dp one-page preview, disabled "Format: PDF" cell looks broken. Fix: large pager of final pages, "3 pages, about 1.2 MB", PDF vs Images (JPG) cards, size estimate shared with SharePdfSheet.
- S8 (S; P4) Single-line names: DocumentScreenParts.kt:153-157, DocumentScreen.kt:1688 and 1264, ScanSavedSheet.kt:493, ScanSavedSuggestions.kt:71/191, DocumentPagesPane.kt:109-134. Fix: maxLines 2, show .pdf, TooltipBox full name, multi-line name field with .pdf suffix.
- S9 (M; P1-P4) Merge dialog DocumentScreen.kt:1664-1694: lonely Cancel, text rows. Fix: sheet with cover cards, "Result: 5 pages = 3 + 2", append/prepend, Merge button.
- S10 (S; P2) Camera quit dialog CameraScannerScreen.kt:1961-2000 three text buttons. Fix: bottom sheet cards Save (filled) / Discard (red outline) / Keep scanning.
- S11 (S; P2,P9) Review delete confirm AlertDialog ScanReviewScreen.kt:711-728 vs Undo snackbar elsewhere; file deleted at once on a Thread. Fix: delete with Undo, defer the file delete.
- S12 (S; P3) Tiny ticks: Curve icon swap ScanReviewScreen.kt:1319; clean-up chips 1348-1360; camera overflow ticks CameraScannerScreen.kt:2562-2568; share-page badge SharePdfSheet.kt:131-142; OCR script menu DocumentScreen.kt:955. Fix: tinted toggles, Switch rows, 24 dp badge + outline.
- S13 (M; P1-P3) PDF settings chips DocumentScreen.kt:1405-1420 without examples. Fix: SharePdfSheet card pattern with sizes and a mode thumbnail.
- S14 (M; P1,P2,P5,P8) BookSplitDialog.kt:59-104: no result preview, default 0.5, lonely Cancel. Fix: live A/B halves, auto gutter, "Split into 2 pages".
- S15 (M; P1-P3,P6) AdjustmentsDialog.kt:122-171 cramped alert. Fix: full-screen editor like Filters, hold to compare, "Apply to all N pages" card.
- S16 (S; P5,P9) Undo/redo hidden in document overflow (DocumentScreen.kt:~722). Fix: top-bar Undo/Redo icons while possible.
- S17 (S; P7,P2) No QR first-use intro (CameraScannerParts.kt:228-234); LinkPreviewDialog (BarcodeResultSheet.kt:242-300) three text buttons. Fix: one-time QR coach mark; sheet with Open site / Copy link / Not now.
- S18 (M; P1,P8,P10) ID card composed at Done (CameraScannerScreen.kt:1223-1250) with no layout preview; ID copy export row no preview. Fix: A4 preview with draggable sides, layout and real-size options, optional "for X, dated" watermark, masked number.
- S19 (M; P2,P6,P9) Document Pages tab 9-chip LazyRow (DocumentScreen.kt:826-851) mixes page and document actions. Fix: "This page" vs "All pages" groups or a contextual bottom bar.
- S20 (M; P7) No first-time tips in document/review. Fix: FirstTimeTip helper on ScannerPrefs, reset via "Show introductions again".
Delight: D1 per-page quality check in Save step ("Retake page 3?"); D2 tap-to-copy OCR text on the page image; D3 in-document search with highlights; D4 privacy-safe ID share (mask number, watermark, strip metadata); D5 content-based name and folder chips.
