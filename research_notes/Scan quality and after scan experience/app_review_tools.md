# Tools review (2026-12-17). Read-only; no device check. Paths under app/src/main/java/com/example/scanpro/feature/tools/

Evidence limits: market web evidence was thin. iLovePDF FAQ (read 2026-12-17): server files kept up to 2 hours; naming not stated. Adobe Android help (searched 2026-12-17): Combine and Compress are paid, Compress saves a copy beside the original. Smallpdf App Store listing: explicit Save step. No source found on output naming or hub layout.

## 1. Table
| Tool | Input | Options | Progress / result | Problems (file:line) |
|---|---|---|---|---|
| Merge, Compare, Batch | multi-picker (PdfToolsScreen:510) | reorder editor | shared card, result dialog | Merge options not remembered |
| Split, PDF to images, Images to PDF | picker | modes, remembered (SplitPagesDialog:114) | shared | fine |
| Compress | picker | preset remembered (CompressPdfDialog:83) | shared, size compare | fine |
| Page numbers, Watermark, Header/footer | picker | never remembered (PageNumbersDialog:128-138) | shared | Header/footer dialog closes without discard check (HeaderFooterPage:125) |
| Organise, Rotate, Extract, Delete pages | picker, password check | organiser modes | guard on Back (PageOrganizer:342) | Delete pages tile duplicates Organise |
| Blank pages | picker, scan first | tick list | dialog, not a page | different pattern (PdfToolsScreen:1190) |
| Edit text, Annotate, Add image | picker | one session, 3 modes (PdfToolsScreen:435-439) | own save | three tiles, one editor |
| Sign, Fill, Fill scan, Redact x2, Crop | picker | editors | shared | pairs hide behind choosers (ToolCatalogue:170) |
| Greyscale, Invert, Flatten, Repair, N-up, PDF/A | picker | tiny dialogs | shared | Greyscale+Invert under "Change colours" |
| Protect, Unlock | picker | password | shared | fine |
| OCR, PDF to Word/Excel/text, Image to text | picker | script, format | shared | three OCR names |
| QR generator/history, Translate | not in Tools | | | QR only from camera (CameraScannerScreen:2291); Translate only from a document (DocumentScreen:960) |

## 2. Common pattern
Pick (system picker) -> password check -> options page -> shared progress card with Cancel and a confirm on Back (ProcessingOverlay:112) -> result dialog -> output in Your results; originals untouched (Edit PDF's save-over keeps a safety copy). Deviations: rows above; image editors close with no guard (ImageCropEditor:162).

## 3. Ranked changes
1. Unify output names to "<name> <past participle>": resized_WxH (PdfToolsViewModel:1165), no_watermark (1266), no_page_numbers (1273), extracted_text (1285), PDF-A (1444), header footer (1427), greyscale (1321). S, low, owner no.
2. Remove duplicate tiles: Most used repeats six tiles that reappear in their groups (ToolCatalogue:150; tools-landing-tall render). S, low, owner yes (order set 2026-12-11).
3. Add QR generator and Translate entries to Tools (search plus tile). M, low, owner yes.
4. Remember last options in Page numbers, Watermark, Header/footer, Merge (16 readToolChoice uses today). M, low, owner no.
5. Discard guard on Back for ImageCropEditor, HeaderFooterDialog. S, low, owner no.
6. Result dialog carries up to seven actions (ToolResultDialog:492-567); make Open and Share primary, rest in "More". M, medium, owner yes.
7. Merge Edit text, Annotate, Add image into one "Edit PDF" tile with mode tabs. M, medium, owner yes.
8. Sentence-case names: "Compress Image", "Crop Image", "Image to Text"; "Organise PDF" to "Organise pages" (strings_tools). S, low, owner no.
9. Blank pages: show the same options page as other tools; render shows empty name and "0 B" (possibly test fixture; check on device). S, low, owner no.
10. Delete unused `extractText` (PdfToolsViewModel:1283). S, none, owner no.

## 4. Merge, rename, hide, remove
- Merge: Edit/Annotate/Add image; Redact text/areas; Fill form/Fill scanned (detect form fields); Greyscale/Invert (one "Colours" tool).
- Hide tile (keep search): Delete pages (an Organise mode).
- Rename: see 8. Keep "Make searchable"; add "OCR" as search keyword if missing.
- Remove: nothing; dead code only (10).
