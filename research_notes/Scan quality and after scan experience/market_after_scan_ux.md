# Market research: the after-scan journey in leading scanner apps (as of December 2026)

Scope: what happens between the last shutter press and a saved, shared file in TapScanner, CamScanner, Adobe Scan,
Google Drive / Files / the ML Kit scanner, Genius Scan, Microsoft Lens (retired), Apple Notes / Files, vFlat, SwiftScan,
Tiny Scanner, Clear Scan and OKEN. Research done 2026-12-16 with about 60 web searches and page fetches, plus the Google
Play listings (text, reviews, screenshots) downloaded the same day. No app was installed or run: nothing here is a
hands-on test by the author.

Evidence labels used on every fact:

- **[official]** vendor help centre, developer documentation or vendor blog.
- **[listing]** store listing text (vendor marketing claim). **[screenshot]** what the vendor's own Play Store
  screenshots show (marketing renders; may be older than the current build).
- **[review]** a dated third-party article. **[competitor]** an article on a rival vendor's site (weak).
- **[user opinion]** a store or forum review by a user. **[inference]** my own reading; not stated by any source.

Tap counts are always **[inference]** from the documented steps, never measured.

---

## 1. Per-app findings

### 1.1 Google Drive scanner, Files by Google and the ML Kit document scanner

One engine, three hosts. Drive and Files use the Play services scanner that third-party apps embed through ML Kit
("Powered by Google Play services and also available in apps like Files by Google" — [review] 9to5Google, 2026-05-29).

**Screens after capture**
- Capture: Auto capture or Manual; a blue outline shows the crop. — [official] Drive help, fetched 2026-12-16.
- 2026 redesign: "Smart Batch Scanning" captures pages while the phone hovers, a preview appears at the bottom of the
  viewfinder, "Auto-Best Frame" swaps a blurry page for the sharpest frame, "Duplicate Detection" skips a page already
  captured, a pause button turns auto scanning off, a file picker imports existing images. Needs 8 GB RAM. — [review]
  9to5Google and Android Authority, both 2026-05-29.
- Preview/edit screen (redesign of 2025-09-01): page previews are "much larger and fullscreen" and can be swiped;
  **delete and retake sit in the bottom-right corner of each page**; a **tools carousel directly under the preview**
  (Enhance, Filter, Crop & rotate, and more) replaced the old bottom bar; a **thumbnail strip** lets the user skim and
  drag to reorder, with an **add-page button at the end of the strip**; the user can "Discard scans" or tap **Next**.
  — [review] 9to5Google 2025-09-01; [official] Workspace Updates 2025-09-01.
- Before that (2023-11-21): bottom bar in the order Crop & Rotate (Automatic crop / No crop / Rotate), Filter (None,
  Auto, Color, Grayscale), Retake, Delete; Done in the top-right opened "Save to Drive". — [review] 9to5Google.
- Tools today per Google: Crop & Rotate, Filter, Clean (erase stains, fingers), Add, Retake, Delete. — [official] Drive
  help and Files help, fetched 2026-12-16.
- Enhancement (white balance, shadow removal, contrast) is applied by default and can be turned off before saving.
  — [review] SecureScan, updated 2025-12-29; Android Authority (auto-enhancement article, undated in my fetch).

**Naming, destination, format**
- Drive: after Done, "Enter your own file name or choose a suggested title", choose **.pdf or .jpg**, optional
  **Location** (folder), then **Save**. Saved "as searchable PDFs". — [official] Drive help.
- Files by Google: Done saves automatically as a PDF in a "Scanned" folder inside Downloads; **no name, format or
  location step**. — [official] Files help. A save screen with rename, PDF/JPEG and location was found in a test build
  (JPEG gives one file per page). — [review] Android Authority teardown, 2026-07-31; not confirmed as shipped.

**ML Kit scanner (what third-party apps get)**
- The SDK supplies the whole flow: "a dedicated viewfinder screen and preview screen". The host app can only set the
  page limit, gallery import on/off, the mode (BASE: crop, rotate, reorder; BASE_WITH_FILTER: plus greyscale and auto
  enhance; FULL, the default: plus ML cleaning of stains and fingers, and the only mode that receives new features), and
  the result formats (JPEG and/or PDF). Everything runs on the device. There is no naming, folder or share step: files
  are handed back to the host. — [official] developers.google.com/ml-kit/vision/doc-scanner, fetched 2026-12-16.

**Back / recovery:** only "Discard scans" in the 2025 editor is documented. Nothing found on a confirmation dialog or
draft recovery.

**Taps, last capture → shared PDF [inference]:** Drive: Next (1), Save (2), then find the file and share it from Drive
(3 or more extra). Files: Done (1), then open Scanned and share (3 or more). Neither offers Share at the moment of saving.

**Praise / complaints**
- Sign-in is required and the file lands in Google's cloud ([review] SecureScan 2025-12-29; bestappsforandroid,
  checked 2026-09-03).
- A reader says Drive's scanner cannot save a JPG locally on a Pixel 9, only a PDF through Files. — [user opinion]
  comment quoted by 9to5Google, 2026-05-29.

### 1.2 Adobe Scan

**Screens after capture**
- Auto-capture is the default. Tapping the thumbnail ends the scan session and opens the review screen; "Keep
  scanning" adds pages. — [official] Adobe Scan Android help, "Last update May 25, 2026".
- Review ("Modify") tools: retake (lower-left), crop, rotate, filter, brightness and contrast sliders, cleanup
  (eraser with fill colour), markup, resize (paper size, applies to all pages), reorder (drag, then tick), delete (with
  confirmation), add pages. **Save PDF is at the lower-right.** A page-number banner opens a thumbnail section, which
  "pops up automatically if your scan has three or more pages". — [official] Android and iOS help, 2026-05-25.
- Filters: Original color, Auto-color, Light text, Grayscale, Whiteboard (Android); iOS adds Vintage look, Crumpled,
  Warm color, Cool color. An **"Apply to all pages" toggle** exists for filters and for brightness/contrast; multipage
  mode can rotate, filter, adjust or delete several selected pages. Crop offers Auto-Detect; re-crop keeps the
  curvature correction. — [official] same pages.
- Preview size, and whether filters are thumbnails: not stated in the docs.

**Naming, destination, format**
- Default name by scan type: "Adobe Scan + <date>", "Book + <date>". Rename before saving by tapping the pencil icon or
  the file name; suggestions come from recognised text only when OCR runs on the device. — [official] Android help
  2026-05-25; Manage scans page ("Last update Oct 08, 2024").
- Save PDF converts and uploads to Adobe cloud storage; "Save as JPEG" is the third option on the file card afterwards.
  No folder, format or quality choice at save. — [official].
- OCR: automatic text recognition; a release note is titled "OCR up to 5 pages for general users". — [official]
  navigation heading only; the limit was not read in full.

**Back / recovery**
- Home icon → "Discard this scan?" dialog; Cancel on the review screen discards the scan in progress; returning with
  unsaved captures shows a **"Scan in progress" dialog: Continue or Save now**, plus a notification. — [official] iOS
  help, 2026-05-25.
- Users still report losing whole sessions ("discard discards the complete session", staff reply 2021) and that an
  unsaved file "is not possible to recover". — [user opinion / staff] Adobe community threads, 2017 to 2024.

**Taps [inference]:** thumbnail (1), Save PDF (2), Share on the file card (3), share a copy (4), target app (5).

**Praise / complaints**
- "It wants an Adobe account, and OCR and sync run through Adobe cloud services." — [review] bestappsforandroid,
  2026-09-03.
- No recycle bin: "there is no option to recover an accidental deletion". — [user opinion] Play review, 2026-12-15.
- Auto-capture "snaps anything", ruining multi-page scans. — [user opinion] Play review, 2025-09-05.
- Book mode moved behind the subscription; 25-page limit. — [user opinion] Play review, 2026-11-30.
- SecureScan (2025-12-29) says free exports are JPEG only and that two apps are needed; this conflicts with Adobe's own
  help (Save PDF is the standard free path) and looks wrong or outdated.

### 1.3 Genius Scan

**Screens after capture**
- **Batch is the default**; the shutter shows a count of pages in the batch; tap ✓ when finished. Auto-cropping is
  always on; re-crop later via Edit → Recrop (Detect, Maximize, magnifier). — [official] help.geniusscan.com, fetched
  2026-12-16.
- Edit lives on the document screen: iOS "Edit options appear in the lower half of the screen" with **filters as a row
  of thumbnail previews**; Android: tap the page, then Edit, Filters or Format. Rotate left/right, Curvature
  Correction toggle. — [official] same.
- Whether a filter applies to one page or all, and the default filter: not stated. An older tutorial says the app
  picks black-and-white or colour by content. — [official] Grizzly Labs blog, 2013 (old).

**Naming, destination, format**
- Default name is a timestamp ("2025-05-15 09:41"). Rename by tapping the title. Genius Scan 8 (2025-05-12) moved the
  **name field lower, under the thumb**, "so scanning, renaming, and exporting can be done with one hand", and added AI
  rename suggestions (text is sent to OpenAI; optional; an auto-rename-after-scan setting exists). Name templates (date,
  time, place, custom text, prompt) are a paid tier. — [official] Grizzly Labs blog 2025-05-12; help article on templates.
- Export: iOS **Export button at the bottom** of the document; Android **Share at the top**; then pick the app. JPEG
  or PDF. Auto-export rules exist. — [official] help, fetched 2026-12-16.
- OCR is paid ($4.99/month or $39.99/year); unlimited scans and PDF export are free. — [review] Zapier, updated
  2026-10-21.

**Saving:** no Save button is documented; the document exists in the app once the batch is finished [inference from the
help flow]. **Recovery:** no Trash; deleting "will erase it permanently from your device". — [official] help.

**Taps [inference]:** ✓ (1), Share/Export (2), app (3).

**Praise / complaints**
- "The most user-friendly tested." — [review] SecureScan 2025-12-29. No ads in the free version. — [user opinion]
  Play review 2026-10-19.
- "Created a 5 page scan, no name, I have no idea where stored on phone." — [user opinion] Play review, 2026-11-29
  (auto-capture plus silent auto-save confused this user).
- "Some filters don't improve scan quality." — [review] Zapier 2026-10-21.

### 1.4 SwiftScan (formerly Scanbot)

- Review mode before saving: Add pages, colour filters, Rotate, Crop (with Reset), Delete page, Rename, Reorder,
  pinch-zoom. **Save is in the upper-right corner.** — [official] SwiftScan help, updated 2026-07-30 and 2026-11-13.
- Filters: Normal, Color Optimization, Grey, Black & White, Magic Color; **a long press applies the chosen mode to all
  pages**; applying to all pages is a Premium feature; a magnet icon restores the detected borders. — [official] help
  text as quoted in search results (the "Edit Scans" article); the fetched page lists filters as Plus-only "during
  review only".
- Annotation tools (draw, redact, text, signature) come only **after** saving. — [official] 2026-07-30.
- Default name "SwiftScan" + date and time; name templates (date, time, street, city) and AI naming (tap the name
  field after scanning) are paid. — [official] help, updated 2026-08-21.
- After Save the scan goes to OCR or background upload. — [review] The Sweet Setup, 2021 (old).
- Complaint: it asks the user "to manually confirm these adjustments" instead of applying crop and filter on its own.
  — [review] SecureScan 2025-12-29. "The naming that matters is paid." — [review] bestappsforandroid 2026-09-03.
  No upload progress bar; documents stuck "queued". — [user opinion] Play review, 2019 (old).
- Back/discard behaviour: nothing found.

### 1.5 CamScanner

- Capture has Single and Batch modes; after the shutter the crop corners can be adjusted and confirmed with a tick;
  filters named Magic Color, Grayscale, B&W. — [review] PDNob, 2026-12-11 (third-party how-to).
- Alternative description: Batch → Done → next screen → Edit → Crop → Done → Filter tab → Share in the bottom
  toolbar → Share As PDF → Save to Files. — [review] Wondershare, 2026-12-01 (third-party how-to).
- Page screen: back arrow and an editable page title ("01") top-left; crop, share and overflow icons top-right; **Image
  | Text tabs**; a **five-item bottom bar: Rotate, Markup, Word, Signature, Note**. Default document name pattern
  "CamScanner 30-04-2021 10.26". — [screenshot] Play listing, viewed 2026-12-16 (the screenshots are dated 2021).
- "Naming suggestions appear when saving files." — [review] Zapier 2026-10-21.
- Free tier: a "Scanned with CamScanner" watermark on each page; removal is Share → Remove → Premium; free OCR only
  previews text. — [review] PDNob 2026-12-11. Listing shows "Contains ads". — [listing] 2026-12-16.
- Batch pages have to be edited one by one, and batch auto-crop "can crop important portions, and you need to adjust
  every page again". — [user opinion] Software Advice snippets via search (page itself returned 403).
- "Features are implied to be working until you get to the end of the process at which point you are again asked to
  upgrade." — [user opinion] Play review, 2019. "It just gets more confusing as time goes on." — [user opinion]
  Justuseapp, undated.
- No official CamScanner help page was reached; "apply to all", back behaviour and the post-save screen are unknown.

### 1.6 TapScanner

Still no help centre found (tapscanner.com returned 503, tap.pm is a company landing page, no FAQ in search).

- Capture screen: close, grid, flash, a Manual/Auto switch, Import, shutter. — [screenshot] Play listing, 2026-12-16.
- Document screen title is an editable, underlined name in the pattern **"Jun 9, Doc 3"**; pages are selectable
  ("Selected 1"). — [screenshot].
- A file sheet shows the export name **"TapPDF-03-06-2025.pdf"**, date and page count, then **Rename, Export,
  Compress, PDF to Word, Zip, Move, Delete**. — [screenshot].
- A four-item bottom bar **Compare, Share, Copy, Save as PDF** appears under a text page. What Compare compares is not
  confirmed (probably the recognised text against the image). — [screenshot].
- "Batch scanning, one-tap renaming, and automated file organization"; brightness, contrast, shadow removal, filters;
  sharing by email, messaging apps, print. — [listing] Play, updated 2026-12-16; 100M+ downloads; contains ads.
- Auto detect-and-crop, "efficient" filters, an erase tool; saves as PDF, text or JPEG; reviewer wanted zoom for fine
  edits. — [review] SecureScan 2025-12-29.
- **Free limit confirmed by the developer:** a user could share only 5 of 12 pages; the reply was "The free limit
  helps support us. Please try splitting files or try Pro." — [user opinion + developer reply] Play, 2026-11-24.
- "Scanned by TapScanner" at the bottom of free exports. — [competitor] UPDF, 2026, unverified.
- "We used to be able to save as pdfs without having to pay but now it won't let us"; upgrade pop-ups; a barely
  visible X on the trial screen; "Cannot move smoothly from page to page to easily crop and rotate". — [user opinion]
  Justuseapp, undated.
- Unknown: the review/filter screen layout, apply-to-all, back behaviour, what is shown after saving.

### 1.7 Tiny Scanner

- **Share sheet (best documented export screen found):** editable document name at the top, a page thumbnail, **"Share
  as": PDF, password PDF, JPG, Link**, **"Quality": three options each labelled with the resulting size (3 MB, ~1 MB,
  ~400.5 KB)**, then Send Fax, Mail Me and a full-width Share button. — [screenshot] Play listing, 2026-12-16.
- "Batch scan", "Professional filters", "compressing file size and sharing"; an "Actions" page for quick access to
  functions. — [listing] Play, updated 2026-07-29. Filters Color, Black & White, Photo, Grayscale. — [listing] App Store.
- Edge detection "can be challenged by shadows" but manual adjustment is easy; filters simpler than rivals. — [review]
  SecureScan 2025-12-29. OCR needs a paid plan. — [review] Zapier 2026-10-21.
- "Easy to use, save and delete docs." — [user opinion] Play, 2026-08-31.
- Review-screen layout, save step and back behaviour: nothing found.

### 1.8 Clear Scan (Indy Mobile)

- Step 1 "Adjust Image": the photo with a green quadrilateral, corner and mid-edge handles, and a tool row (rotate
  left/right, full-page, undo, tick). — [screenshot] Play listing, 2026-12-16 (old-looking renders).
- Step 2 filter screen: a **top bar of labelled filter icons (Original, Photo, Docs, Clear) plus a B/W switch**; the
  **page fills the area between that bar and a bottom bar** (roughly four fifths of the screen, estimated from the
  screenshot); bottom bar: crop, rotate left, rotate right, tick. — [screenshot].
- Share screen: **"Share as: PDF" and "File Size: Actual (848 KB)" drop-downs** above the list of targets. — [screenshot].
- Document page: title in the top bar with crop, delete and overflow icons. — [screenshot].
- "Flexible editing, able to edit file after save"; folders and subfolders; naming; page reordering; PDF page sizes;
  manual backup and restore. — [listing] Play, updated 2026-11-16; contains ads.
- "Easy to rename each document", "convert the documents into pdf form just by one click". — [user opinion] Play,
  2021 and 2026-12-10.

### 1.9 vFlat Scan

- Auto Scan captures page after page without a tap; pages are "automatically divided and saved" in two-page mode;
  flattening, colour enhancement and finger hiding are automatic. No ads, watermarks or sign-in. Share as PDF, JPG,
  Word, TXT or ZIP. — [listing] Play, updated 2026-12-15.
- Tap the thumbnail at the bottom to open the editor; Crop icon → drag handles → Done; "AI Enhancer" (Deblur,
  Straighten, AI Eraser, Erase Notes); Share icon bottom-left → Share PDF → **set file size, page orientation and
  output quality** → Share. — [competitor] UPDF, 2026, unverified.
- Complaints of "paywalls to export PDFs, friction in saving PDFs". — [user opinion] Chrome-Stats summary via search.
  "Not the unlimited free tool it is often called." — [review] bestappsforandroid 2026-09-03.
- No official help page was found; naming and back behaviour unknown.

### 1.10 Apple Notes and Files

- Notes: Auto mode captures by itself; manual capture shows the corners to drag, then **Retake or Keep Scan**; scan
  more pages, then **Save/Done**; "The document is saved as a PDF in the note." On iOS 26 a flash and a filter can be
  chosen before capture. After an auto capture, tap the thumbnail → Adjust → Back. — [official] Apple Support,
  2026-02-13, and iPhone User Guide, fetched 2026-12-16.
- Later edits from the page menu: Rotate Left, Rotate Right, Filters, Crop Page. — [official] Apple guide, via search.
- Files: the same scanner ends with "Choose a location, then tap Save". — [official] Apple Support 2026-02-13.
- No name, format or quality step in Notes. Sharing is through the system share sheet afterwards.
- Taps [inference]: Save (1), tap the scan (2), Share (3), app (4).

### 1.11 Microsoft Lens (retired; reference only)

- Retired from 2026-01-09, removed from stores 2026-02-09, new scans impossible after 2026-03-09; OneDrive's scanner
  is the replacement and "doesn't save scans locally". — [official] Microsoft Support, fetched 2026-12-16. (This closes
  the gap noted in `after_scan_flows.md`.)
- Flow: mode → capture (up to 100 images) → **review with a lower tray: Add, Filter, Crop, Rotate, Delete, Pen/Text,
  Reorder** → orange **Done** → **Save screen with tick boxes for several destinations at once** (Gallery, PDF,
  OneNote, OneDrive, Word, PowerPoint) → Save. — [official] Microsoft Support.

### 1.12 OKEN Scanner

- Listing: scan to PDF, JPG, Word or TXT; share "in just a few taps"; folders with PIN; contains ads although the
  first screenshot says "No Ads". — [listing] Play, updated 2026-04-21.
- Its Play screenshots show the same screens as CamScanner's listing (same status bar time, "01" title, Image | Text
  tabs, Rotate / Markup / Word / Signature / Note bar). — [screenshot] both listings viewed 2026-12-16. So OKEN adds no
  independent design evidence.
- Users report documents disappearing from the account and no restore after deletion. — [user opinion] Play,
  2026-10-12, 2026-10-26, 2026-11-17.
- No walkthrough or help page found.

---

## 2. Synthesis

### 2a. What most leading apps share (market practice)

1. **Batch first.** Capture stays open and counts pages; the user ends the batch with one tick/Done/thumbnail tap.
   (Genius Scan default; Adobe "Keep scanning"; Drive Smart Batch; vFlat Auto Scan; CamScanner Batch; Lens up to 100.)
2. **One review screen, not a wizard.** A large page preview that can be swiped, a page strip, and a single row of
   tools: crop, rotate, filter, reorder, delete, add page, retake. (Drive, Adobe, Lens, SwiftScan, Genius.)
3. **Auto-crop and auto-enhance are already applied** when the review screen opens; the user only corrects. (Drive,
   Genius, vFlat, Adobe, SwiftScan listing.) SwiftScan was marked down by a reviewer for asking for confirmation.
4. **Crop is re-editable later** with a way back to auto-detect or the full photo. (Adobe Auto-Detect; Genius Detect /
   Maximize; SwiftScan magnet / Reset; Drive Automatic crop / No crop.)
5. **Four or five filters, one of them "Original/None".** That entry is the market's before/after compare; no source
   showed a dedicated press-and-hold compare in any app. (Drive None/Auto/Color/Grayscale; Adobe five; SwiftScan five;
   Clear Scan Original/Photo/Docs/Clear + B/W.)
6. **An automatic name that is visible and editable in place** by tapping it, before or right after saving.
   (Adobe pencil; Drive title field with suggestions; Genius title under the thumb; SwiftScan name field; TapScanner
   and Tiny Scanner underlined titles.) Patterns are app name or "Doc" plus a date.
7. **PDF is the default output; JPG is one tap away.** (Drive, Tiny Scanner, Clear Scan, Adobe file card, SwiftScan.)
8. **Editing after saving is expected.** (Clear Scan "able to edit file after save"; Adobe reopen and modify; Genius
   Edit on the document; Notes page menu.)

### 2b. Where they differ, and the trade-offs

| Question | Option A | Option B | Trade-off |
|---|---|---|---|
| Save | Explicit screen with name, format, folder (Drive, Lens, SwiftScan Save, Adobe Save PDF) | Automatic, name later (Genius, Files by Google, Notes, vFlat) | A gives control but costs a step and creates an "unsaved" state that can be lost (Adobe's lost-session threads). B is fastest but a user did not know where the scan went (Genius review). |
| Where tools sit | Bottom tray (Lens, Adobe, Clear Scan, CamScanner) | Carousel under the preview plus per-page corner buttons (Drive 2025) | Drive moved delete/retake onto the page to free the tool row; a bottom bar is more familiar. |
| Filter scope | Per page with an "Apply to all pages" toggle (Adobe) or long-press (SwiftScan, paid) | Per page only (CamScanner, per user complaints) | A toggle is discoverable; long-press is hidden; per-page-only is the most complained about. |
| Filter picker | Thumbnail previews (Genius iOS) | Icons or names (Clear Scan, Drive, Adobe menu) | Thumbnails show the result before choosing but cost rendering time and height. |
| Size/quality | Chosen in the share sheet with the size shown (Tiny Scanner, Clear Scan, vFlat) | Not offered (Drive, Notes, Adobe at save) | Showing the megabytes answers the "file too big to send" complaint at the moment it matters. |
| Naming help | On-device OCR suggestions (Adobe), title suggestions (Drive, CamScanner) | Templates (Genius, SwiftScan: paid) or cloud AI (Genius, SwiftScan: paid) | Suggestions need no setup; templates suit repeat work. Cloud AI is not possible offline. |
| Annotation, sign | Inside review (Adobe markup, Lens pen/text) | Only after saving (SwiftScan; CamScanner page bar) | Keeping review small makes it faster; signing is a separate job. |
| Deleted or abandoned scans | "Scan in progress: Continue / Save now" (Adobe) | Permanent delete, no Trash (Genius, Adobe library, OKEN) | Missing recovery is a complaint in recent Adobe Scan and OKEN reviews; Genius Scan's help confirms it has no Trash. |
| Money | Ads, per-page watermark, page caps at share (TapScanner 5 pages, CamScanner watermark) | None (vFlat, Genius free tier, Google, Apple) | The paywall arriving at the end of the flow is the most hated pattern; it is also ScanAnyTime's clearest advantage. |

### 2c. Checklist: best practice for an offline scanner's after-scan journey

Each item names the apps that do it. "Avoid" items name the apps criticised for it.

1. Keep capture open for the next page and show a running page count; one tap ends the batch. (Genius, Adobe, Drive, vFlat)
2. Open review with crop, deskew and the default filter already applied; never ask the user to confirm automatic
   adjustments page by page. (Drive, Genius, vFlat; avoid: SwiftScan per SecureScan)
3. Give the page most of the screen and let the user swipe between pages and pinch to zoom. (Drive 2025 "fullscreen"
   previews, SwiftScan zoom, Clear Scan; TapScanner was criticised for lacking zoom)
4. Show a thumbnail strip that doubles as drag-to-reorder, with "add page" as its last tile. (Drive 2025; Adobe opens
   its strip automatically at three or more pages)
5. Put delete and retake on the page itself or first in the tool row, and confirm delete. (Drive 2025, Adobe)
6. One row of at most five or six tools in thumb reach; push markup, sign and OCR to after saving. (Lens tray,
   CamScanner five-item bar, SwiftScan post-save tools)
7. Offer four or five named filters including Original, so the user can compare without a special gesture. (Drive,
   Adobe, Clear Scan, SwiftScan)
8. A visible "Apply to all pages" switch for filter and brightness/contrast. (Adobe; avoid: CamScanner per-page only,
   SwiftScan's hidden long-press)
9. Let the user re-crop at any time, with "auto-detect" and "whole photo" as one-tap resets. (Adobe, Genius, SwiftScan, Drive)
10. Show the automatic name where the thumb is and make it editable by tapping it; offer suggestions from on-device
    OCR. (Genius 8, Adobe, Drive, Tiny Scanner)
11. Save without asking: the document exists as soon as the batch ends, and a clear "Saved to …" message says where.
    (Genius, Files by Google, Notes; the message answers the Genius "no idea where stored" review)
12. Put Share on the screen the user lands on after saving, with PDF preselected and JPG beside it. (Genius Share/Export
    on the document, Tiny Scanner sheet, Clear Scan share screen; avoid: Drive and Files, where sharing needs a trip to
    the file list)
13. Offer two or three quality levels in the share sheet and print the resulting file size on each. (Tiny Scanner,
    Clear Scan, vFlat)
14. Keep folder and format optional and defaulted; never block saving on them. (Drive Location is "optional")
15. Back from review must never lose pages silently: ask "Discard this scan?" and keep a draft that offers "Continue
    or Save now" on return. (Adobe)
16. Give deleted documents a recoverable Trash. No app in this research documents one; users ask for it in Adobe Scan
    and OKEN reviews (late 2026) and Genius Scan's help says deletion is permanent. (differentiator, not market practice)
17. Allow editing after saving: filter, crop, reorder, add pages. (Clear Scan, Adobe, Genius, Notes)
18. No watermark, page cap, ad or account prompt anywhere between capture and share; say so in the store listing.
    (vFlat does; avoid: TapScanner, CamScanner)
19. Make the output searchable by default with on-device OCR, without delaying the save. (Drive and Files "searchable
    PDFs", vFlat; Genius, SwiftScan and Tiny Scanner charge for it)
20. Target three taps from the last capture to the system share sheet with a PDF attached. (Genius: ✓, Share, app
    [inference]; Drive and Adobe need five or more [inference])

---

## 3. Gaps (found nothing, or only weak evidence)

- **TapScanner:** no help centre or dated walkthrough. The review/filter screen layout, apply-to-all, the save step,
  back behaviour and the post-save screen are unknown. Evidence is listing text, four listing screenshots, one roundup
  and user reviews.
- **CamScanner:** no official help page reached; flow comes from third-party how-tos (December 2026) and 2021-era
  listing screenshots. "Apply to all" and back behaviour unknown.
- **vFlat, Tiny Scanner, Clear Scan, OKEN:** no official documentation; listing text and screenshots only (vFlat's
  step list comes from a competitor's site).
- **Preview size relative to the screen:** no vendor states it. Only Drive's "much larger and fullscreen" (2025) and
  rough estimates from marketing screenshots.
- **Before/after compare:** no source describes a dedicated compare control in any app; TapScanner's "Compare" button
  is unexplained.
- **Progress feedback while saving** and **what is shown immediately after saving:** almost nothing documented for
  any app (Genius's changelog mentions "export status"; Adobe has a file card).
- **Back from review:** documented only for Adobe Scan (dialogs) and Drive ("Discard scans"). Nothing for the others.
- **Tap counts** are inferred from help text, not measured. **No video transcripts** were obtained. **Wirecutter** could
  not be fetched. **Reddit** threads did not surface in search.
- Help pages are mostly iOS-first (SwiftScan, Adobe "modify", Genius); Android layouts may differ.

---

## 4. Sources (all fetched 2026-12-16)

Official
- Google Drive help, Scan documents (Android): https://support.google.com/drive/answer/3145835
- Files by Google help, scan documents: https://support.google.com/files/answer/15598575
- Google Workspace Updates, 2025-09-01: https://workspaceupdates.googleblog.com/2025/09/new-document-scanning-ui-google-drive-mobile.html
- ML Kit document scanner: https://developers.google.com/ml-kit/vision/doc-scanner
- Adobe Scan Android "Take scans" (2026-05-25): https://www.adobe.com/devnet-docs/adobescan/android/en/scan.html
- Adobe Scan iOS "Modify your scans" (2026-05-25): https://www.adobe.com/devnet-docs/adobescan/ios/en/modify.html
- Adobe Scan Android "Manage scans" (2024-10-08): https://www.adobe.com/devnet-docs/adobescan/android/en/findingfiles.html
- Genius Scan help: https://help.geniusscan.com/getting-started/quick-start-guide/scan-documents ,
  https://help.geniusscan.com/document-management/viewing-and-editing-documents/edit-crop-and-rotate-a-scan ,
  https://help.geniusscan.com/exporting-and-sharing/service-specific-guides/export-to-another-app ,
  https://help.geniusscan.com/other-topics/troubleshooting-and-faq/how-to-recover-lost-or-deleted-documents
- Genius Scan 8 blog, 2025-05-12: https://blog.thegrizzlylabs.com/2025/05/genius-scan-8-genius-renaming.html
- SwiftScan help: Edit Scans (2026-07-30) https://swiftscanapp.zendesk.com/hc/en-us/articles/7487322763291 ;
  Scan a Document (2026-11-13) https://swiftscanapp.zendesk.com/hc/en-us/articles/7479155838491 ;
  iOS Quick Start (2026-07-30) https://swiftscanapp.zendesk.com/hc/en-us/articles/22700718574491 ;
  Smart File Naming (2026-08-21) https://swiftscanapp.zendesk.com/hc/en-us/articles/7602877609627
- Apple Support, scan documents (2026-02-13): https://support.apple.com/en-us/108963 ; iPhone User Guide:
  https://support.apple.com/guide/iphone/scan-text-and-documents-iph653f28965/ios
- Microsoft Lens for Android (retirement and steps): https://support.microsoft.com/en-us/lens/microsoft-lens-for-android

Store listings (text, reviews, screenshots; Google Play, en_GB)
- TapScanner https://play.google.com/store/apps/details?id=pdf.tap.scanner ; App Store https://apps.apple.com/gb/app/id1382564905
- CamScanner `com.intsig.camscanner`; Adobe Scan `com.adobe.scan.android`; Genius Scan
  `com.thegrizzlylabs.geniusscan.free`; vFlat `com.voyagerx.scanner`; SwiftScan `net.doo.snap`; Tiny Scanner
  `com.appxy.tinyscanner`; Clear Scan `com.indymobileapp.document.scanner`; OKEN `com.cambyte.okenscan`

Reviews and articles
- 9to5Google 2026-05-29 https://9to5google.com/2026/05/29/google-drive-document-scanner-wide/ ; 2025-09-01
  https://9to5google.com/2025/09/01/google-drive-scanner-editor-redesign/ ; 2023-11-21
  https://9to5google.com/2023/11/21/google-drive-scanner-redesign/
- Android Authority 2026-05-29 https://www.androidauthority.com/google-drive-scanner-ui-upgrade-3672777/ ; 2026-07-31
  https://www.androidauthority.com/files-by-google-document-scanner-apk-teardown-3693113/
- Zapier, updated 2026-10-21: https://zapier.com/blog/best-mobile-scanning-ocr-apps/
- SecureScan, updated 2025-12-29: https://www.securescan.com/articles/records-management/the-best-mobile-scanning-apps-rated/
- bestappsforandroid, checked 2026-09-03: https://bestappsforandroid.com/best-scanner-apps-for-android/
- PDNob 2026-12-11: https://www.pdnob.com/pdf-tips/how-to-make-pdf-file-in-camscanner.html
- Wondershare 2026-12-01: https://pdf.wondershare.com/pdf-knowledge/make-pdf-in-camscanner.html
- The Sweet Setup, 2021: https://thesweetsetup.com/apps/best-scanning-app-ios/
- UPDF (competitor), 2026: https://updf.com/mobile-app/scanned-by-tapscanner/ , https://updf.com/mobile-app/vflat-scan-pdf-scanner/

User opinion
- Justuseapp review pages for TapScanner and CamScanner (mostly undated):
  https://justuseapp.com/en/app/1382564905/scanner-app-to-pdf-tapscanner/reviews ,
  https://justuseapp.com/en/app/388627783/camscanner-pdf-scanner-app/reviews
- Adobe community threads on lost and unsaved scans (2017 to 2024), e.g.
  https://community.adobe.com/questions-517/is-it-possible-to-recover-the-scanned-images-closed-before-saving-as-pdf-10167
- Google Play reviews quoted above, with their dates, from the listings.
