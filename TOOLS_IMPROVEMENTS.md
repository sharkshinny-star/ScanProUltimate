# PDF & Image Tools: improvements left to do

Last updated: 2026-11-10. F107 added standalone Crop Image tool, pre-crop capability in Image Tools dialogs, advanced image tools optimisation (dimensions vs percent, presets, direct PDF export), and new PDF Tools suite (Watermark, Page numbers, PDF to Text). F104 added Image Tools suite (compression to target KB/MB, 100% lossless JPG to PNG conversion, dimension resizing with aspect-ratio lock, passport/avatar presets). F103 resolved Unlock background notification and Split/Export naming. When an item is done, move it to `AUDIT_FINDINGS.md` (Fixed, with its F id and commit) and delete it here.
Last updated: 2026-11-10 (items 5 to 7 built as F135 and F136, CI green, not on a device: see R44). Collected after F48 to F50 (Images to PDF on white, Merge password prompt, first-launch
permissions). Nothing here is started. When an item is done, move it to `AUDIT_FINDINGS.md` (Fixed, with its F id and
commit) and delete it here.

Suggested order: items 1 to 3 together (one change, mostly reuse of the F49 Merge work), then item 4 as the first new tool.

## Fixes to existing tools

Item 1 (every tool asks for a protected PDF's password) was built as F155 (pushed as F148), 2026-11-12.

## New tools (reuse existing code)

## What exists (47 tools; nine added in F296-F306: Compare PDFs, Annotate PDF, Batch processing, Straighten pages, Add image or stamp, Remove hidden data, Bookmarks editor, PDF/A export, Fill scanned forms)

Merge, Split, Organise (reorder, rotate, delete, insert), Extract pages, Remove blank pages, Compress PDF, Repair,
Protect, Unlock, Sign PDF, Annotate PDF, Compare PDFs, Batch processing, Straighten pages, Add image or stamp, Remove hidden data, Bookmarks editor, PDF/A export, Fill scanned forms, Fill form, Flatten, Edit PDF text, Redact text, Redact areas, Crop PDF, Watermark (add and
remove, F295), Page numbers (detects existing ones: replace, add, remove, F295), Header and footer, N-up, Greyscale,
Invert, OCR (make searchable), PDF to images, PDF to text, PDF to Excel, PDF to Word (via text), Office to PDF,
Images to PDF, Extract images, File info and metadata, PDF viewer; image tools: Compress, Convert, Resize, Crop.

## New tools missing against the leading PDF apps

| # | Tool | Priority | Notes |
|---|---|---|---|
| N10 | Alternate (interleave) merge | P3 | front and back scans from a one-sided feeder into one document |
| N11 | Bates numbering and page labels | P3 | legal use; prefix, start number, position |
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
| E9 | Merge / Split / Extract | P3 | Split keeps the form (it keeps bookmarks since F291); split by bookmarks or by file size |
| E10 | Redact | P3 | suggestions: card numbers, IDs, phone numbers, addresses found for review (`ROADMAP.md` T9) |
| E11 | All tools | P2 | open results and history per tool; "run again with the same settings" |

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
