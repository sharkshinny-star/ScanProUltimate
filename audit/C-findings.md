# Audit C: file, convert and security tools (T32)

Auditor: cloud session (repair). Date: 2026-12-04. Tree: `3a5c50d` (board tip when the audit started). Read-only round: no
source file was changed. Proof tests were written as a temporary test class, run locally with
`:app:testDebugUnitTest --tests '*AuditCProofTest'` (Robolectric, native graphics, PDFBox-Android 2.0.27 in the JVM), and
**not committed**; the assertion and the measured result are pasted under each finding, and the whole class is in the appendix.
Nothing was run on a phone.

Scope: compress PDF, image tools (crop, compress, convert, resize), images to PDF, Office to PDF, extract images, PDF/A,
protect, unlock, PDF info, sanitise, repair, batch, greyscale and invert. Depth differs, see "Coverage" at the end.

## Summary

| ID | Tool | file:line | Type | Sev | In one line | Review |
|---|---|---|---|---|---|---|
| C01 | Compress PDF | `CompressPdfEngine.kt:462` (estimate), `CompressPdfDialog.kt:115-116,240` | logic | P1 | The size estimate ignores pictures inside form XObjects: it says "no gain" for a file the real pass shrinks by 96 %, and hides the target sizes | confirmed (B re-ran: estimate imageBytes=0, Maximum estimate = original 1,584,152 B, real Maximum 65,796 B) — **fixed in 84cbb56** |
| C02 | Images to PDF | `PdfExporter.kt:138`, `ImageProcessor.kt:480-491` | maths | P1 | A tall or wide picture is capped on its longer side, so a 1080 × 8000 screenshot is stored 378 px wide (35 %) | confirmed (B re-ran: `decodePicture` of 1080 × 8000 at cap 2800 → 378 × 2800) — **fixed in 84cbb56** |
| C03 | Remove hidden data | `PdfSanitiseTools.kt:89,374,441-443` | logic | P1 | XFA form scripts are dropped only under "Form data"; ticking "Scripts" (the default) leaves them | confirmed (B re-ran: scan Scripts 0, Form data 1; `/XFA` still present after removal with the defaults) — **fixed in 84cbb56** |
| C04 | Remove hidden data, File info | `PdfSanitiseTools.kt:359-364`, `PdfMetadataEngine.kt:83-88` | logic | P1 | The EXIF (camera, GPS) inside embedded JPEGs survives "Remove metadata" | confirmed (B re-ran: after Metadata removal the saved PDF still holds the `Exif` segment and the maker string) — **fixed in 84cbb56** |
| C05 | Remove hidden data | `PdfSanitiseTools.kt:365-370` | logic | P2 | A page's or annotation's PDF 2.0 `/AF` associated file survives "Attachments" | confirmed (B re-ran: attachments counted 0; page `/AF` still present after removal) — **fixed in 84cbb56** |
| C06 | Batch | `BatchToolPage.kt:339`, `strings_tools_new.xml:300` | UX | P2 | The Greyscale step says "Colours become shades of grey"; it really turns every page into a 150 dpi picture | confirmed (string reads "Colours become shades of grey"; the step rasterises) — **fixed in 84cbb56** |
| C07 | Batch | `BatchTools.kt:235-239` | data-loss | P2 | A full phone (or Cancel) deletes every file the batch had already finished | confirmed by reading (`BatchTools.kt:235-239` deletes every finished output on any stop); P2 agreed, Cancel behaviour is a product decision — **fixed in 84cbb56 (full phone keeps finished files; Cancel still removes them, a product choice)** |
| C08 | Compress PDF | `CompressPdfDialog.kt:117-118` | UX | P3 | "Text may be lost" is shown for targets where the engine keeps the text | confirmed by reading (`textMayGo` ignores that the image pass returns text-intact results, `CompressPdfEngine.kt:125-133`) — **fixed in 84cbb56** |
| C09 | Compress PDF, Split | `CompressPdfDialog.kt:249`, `PageToolPages.kt:148,285` | maths | P3 | On Android 7 (API 24–25) the size chips and MB figures use 1000 where the phone shows 1024 | confirmed by reading (API 24–25 only); P3 agreed — **fixed in 84cbb56** |
| C10 | Images to PDF | `PdfExporter.kt:306-309` | maths | P3 | The AUTO page keeps a 200 pt short side, so pictures wider than 4.2 : 1 sit in a white strip | confirmed (`max(200, …)` at `PdfExporter.kt:308-309`) — **fixed in 84cbb56** |
| C11 | Compress PDF | `CompressPdfEngine.kt:125-146`, `CompressPdfDialog.kt:240` | UX | P3 | A text PDF can never be compressed below what its pictures allow, with no way to choose "let the text become pictures" | confirmed by reading; a product choice, P3 agreed — **not changed (product choice)** |
| C12 | Protect | `PdfSecurity.kt:32` | maths | P3 | Unproven risk: non-ASCII passwords (Hindi, Tamil…) on AES-256 may not open in other readers | agreed as an unproven risk; needs the device/desktop check described — **proved NOT a bug by `AuditCFixesTest` (NFC/NFD and Hindi passwords open), no change** |
| C13 | Office to PDF | `HtmlToPdf.kt` (`A4`) | logic | P3 | Unproven: every document is laid out on A4, wide spreadsheets may not scale | agreed as unproven; needs real documents on a device — **parked to T12 (needs real Office files)** |
| C14 | Remove hidden data | `PdfSanitiseTools.kt:89` | logic | P3 | `Rendition`, rich-media and 3D scripts are not in the script list | confirmed by reading (`SCRIPT_ACTIONS` = JavaScript, Launch only) — **fixed in 84cbb56** |
| C15 | File info vs Remove hidden data | `PdfMetadataEngine.kt:83-88` | UX | P3 | Two tools promise "remove metadata" and remove different things | confirmed by reading; best fixed together with C04 in one shared routine — **fixed in 84cbb56** |

Severity: P0 crash, data loss or wrong output; P1 wrong or misleading result; P2 confusing; P3 polish.
The `Review` column is for the cross-checking auditor (B), who marks each `confirmed`, `not a bug (why)` or `different severity (why)`.

## Findings

### C01. Compress PDF: the estimate cannot see pictures inside forms (P1, logic)

- **Where:** `CompressPdfEngine.estimate`, `CompressPdfEngine.kt:459-468` walks only `page.resources.xObjectNames`; the real pass,
  `recompressEmbeddedImages` (`:249-259`), also recurses into form XObjects. The dialog turns the estimate into the notice
  `pages_compress_no_gain` (`CompressPdfDialog.kt:115,168`) and, for a typed target, `pages_compress_target_unreachable`
  and a hidden list of quick targets (`:116,240,257`).
- **Case:** input: a Letter PDF with a line of text and a 1600 × 1200 JPEG placed through a form XObject (how Word, InDesign and
  N-up exports place photos), 975,539 bytes. Estimate: `imageBytes = 0`, Maximum "975,539 bytes", so the screen says
  *"This PDF is unlikely to get smaller at this level, so you would get a copy the same size."* and, with a custom target,
  *"The smallest this PDF is likely to get is about 976 kB"* with no quick targets. Real Maximum run: **41,194 bytes (96 % smaller)**.
  Should: an estimate near the real size, and the 100 kB, 200 kB… targets offered.
- **Evidence (run locally):** `AUDITC compress: original=975539 B, estimate imageBytes=0, estimate(MAXIMUM)=975539, real result=41194`;
  assertion `estimate.imageBytes > 0` fails ("imageBytes=0").
- **Effect:** users of exactly the PDFs that compress best are told the tool will not help (the button stays enabled, so it is
  misleading rather than blocking).
- **Fix:** collect pictures with the engine's own walk, e.g. `PdfCleanupTools.pageImages(page, seen, out)` (it recurses into forms
  once each); keep `imageBytes` and the samples on that list.
- **Test that proves it:** the temporary `compressEstimateCountsPicturesInsideForms`; keep it, plus
  `assertTrue(estimate.bytes[MAXIMUM]!! < original * 0.5)`.

### C02. Images to PDF: pictures with an extreme shape lose their resolution (P1, maths)

- **Where:** `PdfExporter.write` `:138` decodes each page at `quality.maxImageDimension` (High 3400, Balanced 2800, Small 1400)
  through `decodePicture` → `ImageProcessor.decodeScaled` (`:480-491`), which caps the **longer** side. The page is then
  laid out by `layoutPage` (`:287-299`) from the decoded size.
- **Case:** input: a 1080 × 8000 px chat or web screenshot, Balanced. Decoded **378 × 2800** (35 % of its width). Page `AUTO`: 200 × 842 pt,
  the picture 108.8 × 806 pt. The text that was readable at 1080 px is stored at 378 px across: blurred and unreadable when zoomed
  in. A 12000 × 1500 panorama loses height in the same way. Should: the width of a long screenshot kept up to a sensible total pixel
  budget (or the cap applied to the shorter side with a pixel limit).
- **Evidence:** `AUDITC tall decode: 378 x 2800 (source 1080 x 8000, Balanced cap 2800)`, `AUDITC tall layout: page 200 x 842 pt, picture 108.81 x 806.0 pt`;
  assertion `assertEquals(1080, decoded.width)` fails: `expected:<1080> but was:<378>`.
- **Fix:** replace the longest-side rule in the exporter by a rule on pixels, e.g. scale = `min(1, maxDim / max(w, h)` for normal pages but
  never below `min(1, maxDim * 0.5 / min(w, h))`, with a cap such as 12 MP; for `AUTO` pages scale the page, not only the picture (see C10).
- **Test that proves it:** `PdfExporter.decodePicture(path, 2800)` of a 1080 × 8000 picture keeps width 1080 (or at least 1080 × 0.8).

### C03. Remove hidden data: XFA scripts survive "Scripts" (P1, logic)

- **Where:** the script list is `SCRIPT_ACTIONS = {JavaScript, Launch}` (`PdfSanitiseTools.kt:89`); the scripts branch of `remove` (`:373-385`)
  removes the `/Names /JavaScript` tree and actions only. `/XFA` (the form's XML, which carries XFA scripts) is removed only by
  `clearFormData` (`:441-443`) and counted under *Form data* (`:142-143`); "Form data" is not ticked by default (`DEFAULT_ON`, `:54-56`).
- **Case:** input: a hybrid AcroForm + XFA PDF whose template holds `<script>app.alert('hi')</script>`; options as shipped (Scripts on,
  Form data off). The scan says Scripts 0, Form data 1; after the run the `/XFA` entry is still in the file and an XFA-aware reader
  runs the script. Should: the XFA scripts counted and removed with Scripts (a pure-XFA form then has nothing left to show, which
  the page should say).
- **Evidence:** `AUDITC xfa: scripts counted=0, formData counted=1, XFA still present after removing Scripts=true`; assertion
  "the XFA script container must go when Scripts is chosen" fails.
- **Fix:** count `/XFA` under Scripts too and remove it in the Scripts branch (keep removing it under Form data); add a line to the
  Scripts description. **Test:** the temporary `xfaScriptsAreRemovedWhenScriptsIsChosen`.

### C04. "Remove metadata" leaves the camera and GPS details inside embedded JPEGs (P1, logic)

- **Where:** `PdfSanitiseTools.remove` (`:359-364`: Info dictionary, XMP of catalogue, pages and placed objects) and
  `PdfMetadataEngine.apply(removeAll)` (`:83-88`) never look inside image streams. A DCT picture embedded as it came from a camera
  keeps its own EXIF/XMP segments.
- **Case:** input: a PDF holding a phone photo whose EXIF carries GPS and the camera make (any "Save as PDF" of a camera picture that keeps the
  JPEG bytes, or a Word document with a photo). After "Remove hidden data" with Metadata ticked, the picture's stream still has the
  `Exif` segment, the GPS tags and the maker. The screen reports the metadata as removed. Should: the picture's EXIF/XMP
  removed (a byte-level JPEG segment strip loses no quality), or the screen says pictures keep their own details.
- **Evidence:** `AUDITC exif: raw JPEG 58037 bytes, 'Exif' marker=true, camera maker string=true`; assertion
  "EXIF (camera, GPS) must not survive remove metadata" fails. (ScanPro's own PDFs re-encode every page, so they are not affected.)
- **Fix:** for each image whose filter is only `DCTDecode`, copy the stream dropping APP1 (EXIF, XMP) and APP13 segments; do it in both tools. **Test:** the
  temporary `embeddedJpegExifIsRemovedWithMetadata`.

### C05. Remove hidden data: page-level associated files survive "Attachments" (P2, logic)

- **Where:** `PdfSanitiseTools.kt:365-370` removes the name tree, the catalogue `/AF`, `/Collection` and `FileAttachment` annotations. PDF 2.0
  allows `/AF` on pages, annotations and XObjects.
- **Case:** input: a page whose `/AF` holds a file spec with an embedded file; the scan counts 0 attachments, and after removal the page still carries
  the embedded file. Should: counted and removed.
- **Evidence:** `AUDITC af: attachments counted=0, page /AF with an embedded file still present after removing Attachments=true`.
- **Fix:** remove `/AF` from every page, annotation and `placedObjects` (the walk already exists for PieceInfo) and count them.
  **Test:** `pageLevelAssociatedFilesGoWithAttachments`.

### C06. Batch: the Greyscale step is described as a colour change (P2, UX)

- **Where:** `strings_tools_new.xml:300` (`tools_batch_sum_greyscale`: "Colours become shades of grey"), shown by `BatchToolPage.kt:339`.
  The step runs `PdfCleanupTools.greyscale` which redraws each page as a 150 dpi JPEG (`PdfCleanupTools.kt:53,225-262`).
- **Case:** a chain "Greyscale, Page numbers" on a 40-page report: every output has no selectable or searchable text, no links and no bookmarks,
  and can be larger than the input. The single tool says so (`tools_grey_confirm_body`: "Text becomes part of the page image…"); the batch page does not.
- **Fix:** use the same sentence in the step summary. **Test:** a Robolectric string assertion that the batch summary contains the word "image".

### C07. Batch: a full phone discards the files already finished (P2, data-loss of work)

- **Where:** `BatchTools.run` `:235-239`: any `Throwable` (cancel or `isOutOfSpace`, `:227`) deletes every entry of `outputs`.
- **Case:** 50 files, the phone fills at file 41: the 40 good outputs are deleted and the user sees "Not enough free space"; the originals
  are untouched, but the work (and the time) is gone. Should: keep the finished files, say "40 of 50 done, stopped: phone full".
  (For Cancel the current rule may be right; it is a product decision.)
- **Fix:** on out-of-space return a `BatchOutcome` with the finished files and a `stoppedFull` flag instead of throwing.
  **Test:** `BatchTools.run` with an injected out-of-space error on the third file keeps outputs 1 and 2.

### C08. Compress PDF: "text may be lost" is shown when the text is kept (P3, UX; by reading)

- **Where:** `CompressPdfDialog.kt:117-118` shows the warning for any custom target below Maximum's estimate on a text PDF. The engine returns the
  image-pass result, text intact, whenever the pictures shrink at all (`CompressPdfEngine.kt:125-133`); only a PDF whose pictures cannot shrink is rebuilt from
  pictures. The warning is wrong for the first group. Not run.
- **Fix:** show it only when `est.imageBytes` leaves no way to reach the target (the case where `smallestBytes` came from the picture pass).

### C09. Size base differs on Android 7 (P3, maths; by reading)

- **Where:** `CompressPdfDialog.kt:249` decides "MB" with `kb % 1000 == 0` although `displayedKiloByte()` is 1024 below API 26 (the chip 1000 kB = 1,024,000 bytes
  becomes "1 MB" = 1,048,576 bytes and no longer matches `customBytes == bytes`); `PageToolPages.kt:148,285` (Split by size suggestions) and `PdfSplitPlans.kt:150` (`megabytesToBytes`) use 1,000,000 while `formatBytes` shows 1024 units there.
  Android 8+ is consistent (checked: `UiUtils.kt:164-171`). **Fix:** use `displayedKiloByte()` in all of them.

### C10. Images to PDF: the AUTO page has a 200 pt floor on its short side (P3, maths)

- **Where:** `PdfExporter.kt:306-309`. A picture wider than 842 : 200 (4.2 : 1) gets a 200 pt strip and is letterboxed with white bars
  (see C02: picture 108.8 pt wide on a 200 pt page). **Fix:** scale the page to the picture (`short = longSide / aspect`, minimum about 50 pt) or document the strip.

### C11. Compress PDF: no way to choose "let the text become pictures" (P3, UX; by reading)

- **Where:** `CompressPdfEngine.kt:125-146`: for a text PDF the picture pass is the only route unless it cannot shrink at all; `CompressPdfDialog.kt:240`
  hides targets below it. A 10 MB text PDF with 300 KB of pictures cannot be compressed below about 9.7 MB, even if the user would accept a
  searchable-text-free 1 MB copy (Greyscale-like pass). **Fix:** an explicit choice ("also rebuild text pages as pictures") that sets `rasterTextPages`.

### C12. Protect: non-ASCII passwords (P3, unproven risk)

- **Where:** `PdfSecurity.kt:32` (`StandardProtectionPolicy(password, password, …)`, AES-256, V5 R6). Checked: V=5, R=6, key length 256, the same password is the
  owner password, a wrong password is refused (`AUDITC protect: V=5 R=6 keyLength=256 filter=Standard ownerPermission=true`).
  PDF 2.0 asks for the password as UTF-8 after SASLprep normalisation; whether PDFBox-Android does that was not verified, and a PDFBox round trip proves nothing about other readers.
- **Check on a phone / desktop:** protect with a Hindi or Tamil password and open the file in Acrobat Reader and macOS Preview; if it fails, normalise the typed password (NFKC) before use.

### C13. Office to PDF: always A4 (P3, unproven)

- **Where:** `HtmlToPdf.kt` (`A4` print attributes, CSS `@page` margin 16 mm). A US Letter document is re-laid out on A4; a wide Excel table has no rule to fit the page width in `OfficeToHtml.kt` (the table CSS has none). Needs a device with a real spreadsheet to see whether the print engine shrinks it.

### C14. Remove hidden data: more script carriers (P3, by reading)

- **Where:** `PdfSanitiseTools.kt:89` lists JavaScript and Launch actions only. `Rendition` actions (`/JS`), rich-media and 3D annotations can carry script. Rare in phone use; add them to the list or say so on the page.

### C15. File info "Remove all metadata" removes less than Remove hidden data (P3, UX)

- **Where:** `PdfMetadataEngine.kt:83-88` (Info, catalogue and page XMP) vs `PdfSanitiseTools.kt:359-364` (also pictures' and forms' XMP, and `PieceInfo`). Same promise, different result. **Fix:** one shared metadata routine, and C04 applied in both.

## Verified sound (read end to end or measured; no change needed)

| Area | What was checked |
|---|---|
| Protect | Measured: V5/R6, 256-bit AES, user and owner password are the typed one (so the user can lift restrictions later), a wrong password is refused, a failed save deletes the partial output (`PdfSecurity.kt:22-47`). The minimum of 8 characters is skipped only when re-locking with a password the user already typed. |
| Sanitise scripts | Measured: JavaScript in the open action, a page trigger and a link action: scan 3, after removal 0 (`javascriptActionsAreRemoved`). |
| Resize | `ImageToolsEngine.resizeImage` `:565-653`: FIT, FILL and STRETCH formulas, decode scale from the upright size, EXIF applied before sizing, pixel cap 24 MP, the 1-px rounding comment is right. FILL cuts before it scales, so a panorama is not grown past the box. |
| Crop | `applyCrop` `:152-169`: rotation before mirror as documented, fractions clamped, a 1-px floor on width and height; `cropToFile` bakes EXIF first. |
| Image compress | The target loop `:403-450`: highest quality that fits (binary search 40–95), then 0.8 steps of the side from the decoded size, floor quality 10 only at 320 px or the last try, and a missed target is reported (`tools_compress_img_target_missed`). |
| Size units in the compress dialog | `displayedKiloByte()` is used for typed targets and the chips on Android 8+; consistent with `formatBytes`. |
| Greyscale and Invert | 150 dpi capped at 3500 px, page size kept from the renderer (rotation already applied), the PdfRenderer one-page rule honoured (F323). Both screens warn that text becomes part of the image. |
| PDF info | `shownSize` `:76-80`: crop box origin handled by `width`/`height`, `rotation` reduced mod 180 correctly for 90, 270, 180, -90; paper names within 3 pt; mm and inch conversions right. |
| Repair | The decision flow (rewrite, pictures, nothing) and the page-count yardstick `:50-64`; pictures at 144 dpi at their own page size. |
| Cancel in Convert and Images to PDF | They throw `InterruptedException`, which the launcher reports as "cancelled" (`PdfToolsViewModel.launchTool`). |
| Batch | Passwords never saved; protected inputs skipped with a note; each step's file deleted as the next starts; unique output names; a failing file is reported with its step; Rotate adds to the page's own rotation modulo 360. |

## Coverage and limits

Read end to end: `PdfSecurity`, `CompressPdfEngine` (target loop, estimate, both passes), `ImageToolsEngine` (resize, crop, compress, convert),
`PdfExporter` layout and decode, `PdfMetadataEngine`, `PdfRepairEngine`, `BatchTools`, the greyscale writer, `HtmlToPdf`. Read for the claims only:
`PdfSanitiseTools` (scripts, attachments, metadata, forms), extract images (`saveImage`), the compress and image dialogs' estimate code.
**Not audited in depth:** PDF/A export (reviewed in F305/F323), Office conversion fidelity (needs real documents on a device), extract-images edge cases
(`/Decode` arrays on JPEGs), the image-compress estimate against a real 12 MP photo (it scales a 1280 px sample by area, `ImageToolParts.kt:201-206`, which
tends to over-estimate JPEG sizes because a downscaled picture is denser per pixel; measure it in the phone pass, step S44), unlock beyond reading `PdfSecurity.unlock`.

## Appendix: the temporary proof class (not committed)

`app/src/test/java/com/example/scanpro/imaging/AuditCProofTest.kt`, `@RunWith(RobolectricTestRunner)`, `@GraphicsMode(NATIVE)`, `@Config(sdk = [34])`. Seven tests:
`tallScreenshotKeepsItsWidthInImagesToPdf` (C02), `xfaScriptsAreRemovedWhenScriptsIsChosen` (C03), `embeddedJpegExifIsRemovedWithMetadata` (C04),
`compressEstimateCountsPicturesInsideForms` (C01), `pageLevelAssociatedFilesGoWithAttachments` (C05), and the two passing ones, `protectUsesAes256` and
`javascriptActionsAreRemoved`. Results of the last run: 7 run, 5 failed (the five findings above), 2 passed. Builders used: a 1080 × 8000 PNG with 200 text lines;
a PDF with `PDAcroForm` and an `/XFA` stream; a noisy JPEG given `TAG_MAKE` and GPS tags with `androidx.exifinterface` and embedded with `JPEGFactory.createFromStream`;
a page with a form XObject holding a 1600 × 1200 JPEG (`PDFormXObject`, `PDResources`, `drawForm`); a page `/AF` array with an embedded `Filespec`. The fixing agent can
rebuild each as a regression test from these descriptions and the assertions quoted above.

## Cross-check by auditor B (T31), 2026-12-04

All 15 findings reviewed on tip `56f8a47`; each verdict is in the summary's Review column. **15 confirmed or agreed, 0 rejected, no severity changes.**

C's proof class was not committed, so B rebuilt the five failing proofs from the descriptions above as a temporary Robolectric class (`AuditCRecheckTest`, native graphics, SDK 34), ran it, and deleted it (not committed). 5 tests run, each reproducing C's failure:

- C01: `original=1584152 imageBytes=0 estMax=1584152 real=65796` (a Letter page with a line of text and a 1600 × 1200 noisy JPEG drawn through a form XObject). Without the text line the engine takes the raster path, whose `PdfRenderer` output under Robolectric is not meaningful (329 B), so the text line matters for this proof.
- C02: `decoded 378 x 2800 from 1080 x 8000 (cap 2800)`.
- C03: `scan scripts=0 formData=1; XFA after default removal=true`.
- C04: `Exif marker in saved PDF=true maker string=true` (EXIF make and GPS written with `ExifInterface`, embedded with `JPEGFactory.createFromStream`, then `remove(METADATA)`).
- C05: `attachments counted=0; page /AF after removal=true`.

Not re-run: C's two passing controls (Protect AES-256, JavaScript actions), and C08–C15 (by reading, as in C).

