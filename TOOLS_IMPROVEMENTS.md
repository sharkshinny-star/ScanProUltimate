# PDF & Image Tools: improvements left to do

Last updated: 2026-11-30 (N4–N9 built, F301–F306; rewritten after F290–F295; the 2026-11-10 list was out of date: Sign PDF, PDF to Word and
Insert pages are built). When an item is done, record it in `AUDIT_FINDINGS.md` (F id, commit) and delete it here.
The wider plan is `ROADMAP.md` (section 4.3 lists the same PDF items with benchmark targets).

## What exists (47 tools, plus interleave merge, split by chapter or size, redaction suggestions and Bates numbers in existing ones (F310); nine added in F296-F306: Compare PDFs, Annotate PDF, Batch processing, Straighten pages, Add image or stamp, Remove hidden data, Bookmarks editor, PDF/A export, Fill scanned forms)

Merge, Split, Organise (reorder, rotate, delete, insert), Extract pages, Remove blank pages, Compress PDF, Repair,
Protect, Unlock, Sign PDF, Annotate PDF, Compare PDFs, Batch processing, Straighten pages, Add image or stamp, Remove hidden data, Bookmarks editor, PDF/A export, Fill scanned forms, Fill form, Flatten, Edit PDF text, Redact text, Redact areas, Crop PDF, Watermark (add and
remove, F295), Page numbers (detects existing ones: replace, add, remove, F295), Header and footer, N-up, Greyscale,
Invert, OCR (make searchable), PDF to images, PDF to text, PDF to Excel, PDF to Word (via text), Office to PDF,
Images to PDF, Extract images, File info and metadata, PDF viewer; image tools: Compress, Convert, Resize, Crop.

## New tools missing against the leading PDF apps

| # | Tool | Priority | Notes |
|---|---|---|---|
| N11b | Page labels | P3 | Bates numbers done (F310, Page numbers tool); PDF page labels (i, ii, 1, 2 in the reader's page box) and Bates across several files (continue the run) still to do |
| N12 | Certificate signatures (PAdES) and signature check | P3 | offline, with a user certificate; needs a security review first |
| N13 | PDF to PowerPoint | P3 | one slide per page |

## Improvements to existing tools

| # | Tool | Priority | Improvement |
|---|---|---|---|
| E1 | Watermark (remove) | P2 | recognise a watermark inside a longer footer or drawn as vector paths; offer per-page review before removing |
| E3 | Edit PDF text | P2 | paragraph reflow; text inside form XObjects (lines pushed down there do not move, F258); replace images |
| E4 | Office to PDF | P2 | embedded fonts, charts, SmartArt, footnotes, headers/footers (text boxes, tables, dates done in F291) |
| E5 | PDF to Word | P2 | keep layout: columns, tables, images (today text-based) |
| E6 | Crop PDF | P3 | option to remove the cut-away content for good (today hidden, with a note pointing to Redact) |
| E7 | Compress PDF | P3 | before/after page preview at the chosen quality; keep under a target size for every tool output |
| E8 | OCR | P2 | review of low-confidence words; layout-aware text layer (reading order, columns); more scripts (see `ROADMAP.md` T1–T3, T11) |
| E9 | Merge / Split / Extract | P3 | Split keeps the form (it keeps bookmarks since F291); split by chapter and by file size done (F310) |
| E10b | Redact | P3 | suggestions done for emails, phones, cards, Aadhaar, PAN, SSN and IBAN (F310); postal addresses and names still to do (`ROADMAP.md` T9) |
| E11 | All tools | P2 | open results and history per tool ("Same settings on another PDF" done in F312, memory only) |

## Added 2026-11-27 (F295)

`ImagesToPdfEditor` now tracks `OrderedImage.unstyled` alongside `OrderedImage.filter` (`OrderedImageListSaver` `chunked(7)`) so geometry crops/rotations remain non-destructive, exposes a live `FilterStrip` and `"Use <Filter> on all pages"` inside scrollable `PageActionsSheet` (`PageGrid.kt`), and adds `"Use Auto Clean on all pages"` to the overflow menu (`applyFilterAll`). `MergeEditor` shows a centred empty state with an Add PDFs action when empty, and `WatermarkEditor` avoids flagging an empty newly chosen `"Custom"` range as invalid before input.

## Open checks and findings that touch the tools

- **R28:** no file-size estimate per quality setting when exporting (competitors show one).
- **R7:** PDF tools never checked on a device; `ScreenScreenshotTest` does not render the Tools screen or its dialogs.

## Device checks still owed for the latest tool work

- **F48:** a transparent PNG (logo, signature, screenshot) through Images to PDF comes out on white; a rotated phone
  photo is upright; Cancel works part-way.
- **F49:** Merge with one and with two password-protected PDFs; wrong password asks again; the merged file opens
  without a password; the background notice when you switch apps.
- **F50:** fresh install: launch animation, language, welcome, permission page; Allow, Not now and Back; Android 12
  (camera only) and Android 13+.
