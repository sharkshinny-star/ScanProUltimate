# PDF & Image Tools: improvements left to do

Last updated: 2026-11-29 (rewritten after F290–F295; the 2026-11-10 list was out of date: Sign PDF, PDF to Word and
Insert pages are built). When an item is done, record it in `AUDIT_FINDINGS.md` (F id, commit) and delete it here.
The wider plan is `ROADMAP.md` (section 4.3 lists the same PDF items with benchmark targets).

## What exists (38 tools)

Merge, Split, Organise (reorder, rotate, delete, insert), Extract pages, Remove blank pages, Compress PDF, Repair,
Protect, Unlock, Sign PDF, Fill form, Flatten, Edit PDF text, Redact text, Redact areas, Crop PDF, Watermark (add and
remove, F295), Page numbers (detects existing ones: replace, add, remove, F295), Header and footer, N-up, Greyscale,
Invert, OCR (make searchable), PDF to images, PDF to text, PDF to Excel, PDF to Word (via text), Office to PDF,
Images to PDF, Extract images, File info and metadata, PDF viewer; image tools: Compress, Convert, Resize, Crop.

## New tools missing against the leading PDF apps

| # | Tool | Priority | Notes |
|---|---|---|---|
| N1 | Compare two PDFs | P1 | text diff (added / removed / changed words, page by page) and a visual overlay; the main gap |
| N2 | Annotate PDF | P1 | highlight, underline, strike-through, comments, sticky notes, shapes, freehand, saved as real PDF annotations other readers can edit |
| N3 | Batch processing and saved tool chains | P1 | run one tool on many files, or a chain ("compress → watermark → protect") saved for reuse |
| N4 | Add image or stamp to PDF | P2 | logo, "PAID"/"APPROVED" stamps, photo placed and sized on chosen pages |
| N5 | Bookmarks editor | P2 | add, rename, reorder, nest; build a table of contents from headings |
| N6 | PDF/A export (archiving) | P2 | fonts embedded, no transparency or encryption, metadata |
| N7 | Remove hidden data / sanitise | P2 | metadata, attachments, JavaScript, hidden layers, old revisions, comments; report what was removed |
| N8 | Fill and sign scanned (flat) forms | P2 | detect boxes and lines on a scanned form, type into them, flatten |
| N9 | Deskew / straighten scanned PDF pages | P2 | auto-rotate slightly tilted scans, per page |
| N10 | Alternate (interleave) merge | P3 | front and back scans from a one-sided feeder into one document |
| N11 | Bates numbering and page labels | P3 | legal use; prefix, start number, position |
| N12 | Certificate signatures (PAdES) and signature check | P3 | offline, with a user certificate; needs a security review first |
| N13 | PDF to PowerPoint | P3 | one slide per page |

## Improvements to existing tools

| # | Tool | Priority | Improvement |
|---|---|---|---|
| E1 | Watermark (remove) | P2 | recognise a watermark inside a longer footer or drawn as vector paths; offer per-page review before removing |
| E2 | Page numbers (existing) | P2 | recognise numbers inside a longer footer line ("Confidential – Page 3") and Roman numerals (i, ii, iii) |
| E3 | Edit PDF text | P2 | paragraph reflow; text inside form XObjects (lines pushed down there do not move, F258); replace images |
| E4 | Office to PDF | P2 | embedded fonts, charts, SmartArt, footnotes, headers/footers (text boxes, tables, dates done in F291) |
| E5 | PDF to Word | P2 | keep layout: columns, tables, images (today text-based) |
| E6 | Crop PDF | P3 | option to remove the cut-away content for good (today hidden, with a note pointing to Redact) |
| E7 | Compress PDF | P3 | before/after page preview at the chosen quality; keep under a target size for every tool output |
| E8 | OCR | P2 | review of low-confidence words; layout-aware text layer (reading order, columns); more scripts (see `ROADMAP.md` T1–T3, T11) |
| E9 | Merge / Split / Extract | P3 | Split keeps the form (it keeps bookmarks since F291); split by bookmarks or by file size |
| E10 | Redact | P3 | suggestions: card numbers, IDs, phone numbers, addresses found for review (`ROADMAP.md` T9) |
| E11 | All tools | P2 | open results and history per tool; "run again with the same settings" |

## Open checks and findings that touch the tools

- Device checks owed: R7, R44, R52, R63–R73, R80, R82, R83, R86 (see `REMAINING_WORK.md`), plus F290–F295.
- R95: 'Open with ScanPro' imports a copy each time (owner decision); translations machine-written (R19).
- R92: File info's audio tag library is LGPL (owner decision).
