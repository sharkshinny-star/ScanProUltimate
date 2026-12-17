# UX round 2: first impressions and finding things (Home, Files, folders, search, navigation, document page)

2026-12-17, read-only, branch tip `0edd5f31`. Method: code reading (`grep` plus line ranges), Robolectric renders in
`app/build/screenshots/`, and a few web searches. **Nothing was run on a phone; no Gradle run.** Effort: S under a day,
M a few days, L a week or more. "Owner" = needs the owner's decision.

**Render dates.** `02-home`, `03-files`, `03b-files-list`, `04*-search`, `05-home-empty`, `06-document` and all `files-0*`
are from 2026-12-16 01:27-01:28. `light_home_indigo.png`, `intro_welcome_light.png` and `u8_files_clear_filters_light.png`
are from 2026-12-17 13:24-13:26 and match today's code. Renders use fixture data: blank thumbnails, a Files list that shows
"6 documents" over a placeholder (a loading frame, already raised as R1 UX 7), generic icons for phone files. These are
not counted as bugs here.

**Not repeated** (already decided or in progress): compact Home and "Open on the camera" (O6), first-run asks and Skip
(O7), backup card (O8), document page large first page and title rename (O9), suggested folder, "Insights" rename and
date headers in Files (O13), loading skeletons and error wording (R1 UX 7), header scenes (R1 UX 18), the unsaved banner
colour (R1 UX 1), Tools tab losing its bottom file lists, Settings library stat cards, the review screen. Where a proposal
below builds on one of these, it says so and adds only what is new.

**Owner rules kept:** no change to colours, theme, or the launch animation's colours or timing. Every layout change below
falls under the F294 rule: bounded sizes inside bars and slots, a Robolectric layout test on the real screen, and a device
check recorded in `AUDIT_FINDINGS.md` before it is called done.

## What already works (keep)

- Search reads titles, tags, folders and recognised text, shows the matching sentence with the word highlighted
  (`DocumentCards.kt:217-226`, row snippet `:296-300`) and keeps recent searches. Few rivals show why a result matched;
  Genius Scan searches text too (its help, 2025-03-05 post).
- List rows give two title lines, so "Acme Supplies invoice 4471" is not cut before the number (`DocumentCards.kt:277-283`).
- The "No matching documents" state explains what search looks through and offers "Clear filters"
  (`u8_files_clear_filters_light.png`, today).
- First-run "You're ready to scan" is a clear page with one big action and "Not now" (`intro_welcome_light.png`, today).

## Ranked proposals

### 1. Files becomes the one place for every file: Scans, Made with tools, On this phone
- **Screen:** Files tab, Home "See all", Tools results.
- **What a user feels today:** "I merged and signed a PDF yesterday. Where is it?"
- **Evidence:** the outputs of Merge, Compress, Sign and the rest go to app-private storage (`data/ToolResultsStore.kt:9-13`,
  folder `filesDir/tool_results`, `:97`) and are listed only on the Tools tab ("Your results", `strings_tools.xml:487`). Every
  route to them jumps tabs into Tools: Home "Recent > Results / Opened > See all" sets `ToolsFocusRequest` and opens Tools
  (`LibraryScreenParts.kt:451-464`), and the "Made in ScanAnyTime" tile on On this phone does the same
  (`PhonePdfsScreen.kt:260`, tile `:647`). **The Tools tab is losing its bottom file lists now, so these three "See all"
  links will lead to a screen that no longer lists the files.** In the Play build (no All files access,
  `PhonePdfSource.kt:47-51`) the On this phone half is gone too, so Files shows scans only and tool results have no
  browsable home at all. A grep of the backup code found no reference to `ToolResultsStore` or `tool_results`, so tool
  results are probably not in backups either (verify; out of this area, would need an `AUDIT_FINDINGS` row).
- **Proposed change:** the segmented switch at the top of Files (`LibraryScreen.kt:754-770`) gets three parts, shown in
  every build: **Scans · Made with tools · On this phone** (the third only where All files access is offered). "Made with
  tools" is the existing `ToolResultsStore` list with the same row component as scans (see 5): icon or first-page thumbnail,
  name, "Merge · 2.1 MB · Yesterday", and a ⋮ with Open, Share, Save to device, Add to Scans, Delete. "Opened" PDFs (from
  `RecentPdfStore`) appear as a section at the top of On this phone, or in Made with tools under "Recently opened" in the
  Play build. Home's "See all" for Results and Opened, and the "Made in ScanAnyTime" tile, open this view instead of Tools.
- **Market:** Google Drive and Smallpdf keep files in one "Files" place that is separate from tools (Drive: Workspace
  blog, 2023-11, "Suggested" and "Files"; Smallpdf: general knowledge, not re-checked). The code's own comment models
  results on iLovePDF's "Processed files" (`ToolResultsStore.kt:10`); iLovePDF's mobile help could not be found
  (searched 2026-12-17), so the placement there is general knowledge only. Genius Scan keeps everything in one document
  list with folders (help, "Create and manage folders").
- **Impact:** H. **Effort:** M. **Risk:** medium: touches the Files tab, Home and the phone-files pane, all shared with the
  in-progress Tools change; three `See all` routes must be retargeted in the same change, or they break. No data moves.
- **Owner:** yes (information architecture; coordinate with the Tools list removal so the routes never dangle).

### 2. Home "Recent": one short vertical list of mixed items instead of a sideways carousel with hidden kinds
- **Screen:** Home (builds on O6, which moves Recent up; this says what Recent should contain).
- **What a user feels today:** "I see three cards; the file I opened from WhatsApp is hidden behind a chip I never tapped."
- **Evidence:** Recent is a sideways row of page-shaped cards, about 3 visible (`light_home_indigo.png`, today). Opened
  PDFs and tool results hide behind "Scans / Opened / Results" chips that appear only when there is more than one kind
  (`LibraryScreenParts.kt:441-476`, `strings_library.xml:323-324`). Below it come "Files on this phone" (another sideways
  row, `files-05-home-light.png`) and the tip card, so Home has two carousels and two "See all" for files.
- **Proposed change:** Recent shows the **5 newest items of any kind in time order** as a compact vertical list (thumbnail
  48 dp, title, one meta line, small type badge "Scan" / "PDF" / "Merged"), with "See all" to Files (proposal 1). Drop the
  kind chips and the separate "Files on this phone" row (its newest file simply appears in Recent when it was opened in the
  app). Keep long-press selection. The tip card moves below Recent and shrinks to one line with a chevron.
- **Market:** Drive replaced large preview cards with a compact list so about ten suggested files fit on screen (Workspace
  blog 2023-11; Android Central). Adobe Scan's Home is a "Recent scans" list (Adobe help, iOS "Manage scans"); April 2026
  notes add quick tool access on Home, not more carousels.
- **Impact:** H. **Effort:** S-M (the data is already in `HomeDashboard`: `recent`, `recentPdfs`, `toolResults`).
  **Risk:** low; Home shared-element title transition (`sharedDocumentTitle`) must keep working for scans.
- **Owner:** yes, as part of O6.

### 3. Folders as first-class places: tiles with counts, "New folder", scan into a folder
- **Screen:** Files > Scans, folder view, Move to folder dialog.
- **What a user feels today:** "How do I make a folder? And how many are there?"
- **Evidence:** folders are only filter chips in a sideways row after All and Favourites (`03-files-light.png`: "All ·
  Favourites · Work · Hom…", cut at the edge). There is no "New folder" action anywhere: a folder is born only by typing a
  new name in Move to folder (`lib_folder_name_placeholder` "New or existing folder", `strings_library.xml:185`;
  no `new_folder` string or `createFolder` in the code except an error string). No document count per folder. An empty
  folder shows the hint "Select documents on Files and choose Move to folder…" with **no button** (`LibraryScreenParts.kt:274`,
  buttons only when `fresh`, `:287-300`), although scanning straight into a folder already exists in navigation
  (`ScanProDestinations.cameraInFolder`, `:52`).
- **Proposed change:** at the top of Scans, a "Folders" block: up to 6 folder tiles in a 2- or 3-column grid (name, count,
  lock icon for locked folders), a "New folder" tile as the last tile, and "All folders (n)" when there are more. Chips
  keep only All and Favourites (and tags). Inside a folder: the top bar shows the folder name, and the Scan button scans
  into it (say so once: "New scans go to Work"). Empty folder: "Scan into Work" (primary) and "Move documents here"
  (opens the list in selection mode). Folders list sortable by name; no nesting in this step.
- **Market:** Genius Scan puts folders at the top of the document list, has "New folder" in the main menu, and lets you scan
  from inside a folder (help article 400; blog 2025-03-05). TapScanner's store listing advertises folders and tags (App
  Store, searched 2026-12-17). CamScanner and Adobe have folder creation too (general knowledge).
- **Impact:** H. **Effort:** M. **Risk:** low for data (folders stay a document field; an empty folder created with "New
  folder" needs a stored name list: check `DocumentRepository` before choosing; **no schema change without a tested
  migration**). Layout test required (grid inside a list).
- **Owner:** no for the tiles and empty-state buttons; yes if empty folders need a new stored list.

### 4. One search for everything, with filter chips and sections
- **Screen:** Search (from Home, Files), On this phone search.
- **What a user feels today:** "I typed 'electricity' on Home and got nothing, but the bill is in my Downloads."
- **Evidence:** Home's search pill says "Search titles, tags and text" (`lib_home_search_launcher`) and searches the library
  only; the library ViewModel holds `recentPdfs` and `toolResults` (`LibraryViewModel.kt:69-70`) but search does not use
  them. On this phone has its own separate search pill inside the list (`files-02-list-light.png`, `phone_pdfs_search_hint`
  "Search files"). So the app has two searches with different scopes and different looks, and tool results are not
  searchable anywhere. Empty query shows only recent searches (`LibraryScreen.kt:781-793`).
- **Proposed change:** one Search screen. Results in sections: **Scans (n)** (title, tags, text, as today, with snippet),
  **Made with tools (n)** and **On this phone (n)** (file name only), each section capped at 3 with "Show all". Filter chips
  under the field, like Drive: Type (Scans, PDF, Images, Office), Folder, Date (Today, This week, This month). Empty query:
  recent searches, then "Folders" and "Tags" chips to browse. On this phone loses its own pill and uses the top-bar search
  like Scans (see 7).
- **Market:** Drive search has filter chips for type, people, modified date and location (Workspace blog 2023-11). Genius
  Scan searches across the whole app or within one folder (help, blog 2025-03-05).
- **Impact:** H. **Effort:** M. **Risk:** medium: name search over phone files must stay off the main thread and be capped;
  sideload build only for the phone section. Offline, no new permission.
- **Owner:** no.

### 5. One "document item" look on every screen
- **Screen:** Home, Files (Scans), On this phone, Search, Unsaved scans.
- **What a user feels today:** "Every list looks a little different, so it feels like several apps stitched together."
- **Evidence:** the same kind of object is drawn four ways: Home Recent = outlined page-shaped card with the title under it
  (`light_home_indigo.png`); Files = filled rounded row with a 50 x 66 dp paper thumbnail and bold title
  (`DocumentCards.kt:255-290`); On this phone = row with a coloured square icon tile, filename with extension and folder
  path first (`files-02-list-light.png`); Home phone files = square grey tile with a centred icon (`files-05-home-light.png`).
  Meta order differs too: "2 pages · Oct 2025" on Home, "pages · size · date" in Files, "folder · size · date" on the phone.
- **Proposed change:** one row component and one grid card, used everywhere: thumbnail of the first page when it can be
  read (scans, PDFs, images), else the type tile; title without extension (show ".pdf" as a small badge); meta always
  "Where · size · when" with relative dates ("Yesterday", "16 Dec"); the same ⋮ position. Two densities only: list and grid.
- **Market:** Drive, Genius Scan and Adobe each use one item style across Home, folders and search (general knowledge,
  consistent with the Drive 2023 compact list).
- **Impact:** M. **Effort:** M. **Risk:** low to medium: `PaperThumbnail` and `PhoneThumbnails` merge; check memory with large
  thumbnail lists (device check).
- **Owner:** no.

### 6. Say each thing one way: a short glossary for these screens
- **Screen:** bottom bar, Files title, segments, Home sections, quick tiles.
- **What a user feels today:** "Files, My files, My documents, Files on this phone, Made in ScanAnyTime: are these different places?"
- **Evidence:** tab "Files" (`nav_tab_files`), title "My files" (`lib_title_files`), segment "My documents"
  (`phone_files_tab_mine`), Home section "Files on this phone" (`phone_pdfs_title`), tile "Made in ScanAnyTime"
  (`phone_files_processed`), Tools "Your results" (`tools_results_title`), Home chip "Results"; Home tile "PDF tools" next to
  a "Tools" tab; hero eyebrow "SMART SCAN" names a mode that does not exist anywhere else.
- **Proposed change:** Files tab and title "Files"; segments "Scans" / "Made with tools" / "On this phone"; tool output
  everywhere "Made with tools"; Home tile "Tools" or removed (see 10); drop the "SMART SCAN" eyebrow. Six languages: about
  10 strings each.
- **Market:** general good practice; no single source.
- **Impact:** M. **Effort:** S. **Risk:** low (strings only; resource names unchanged per the spelling rule).
- **Owner:** yes (wording the owner sees daily).

### 7. The two halves of Files behave the same
- **Screen:** Files (Scans vs On this phone).
- **What a user feels today:** "On this tab the search is a big pill; on the other it is an icon. Sorting moved."
- **Evidence:** Scans: search, sort, view and ⋮ as icons in the top bar, title with count (`03-files-light.png`). On this
  phone: a full-width search pill inside the content, type chips, then "7 files · Date ↓ · grid" as a text row
  (`files-02-list-light.png`, `files-08-overview-light.png`); storage tiles and "Cloud drives and other apps" sit between the
  chips and the list.
- **Proposed change:** one top bar for both (title, search icon, ⋮); under the switch, the chip row, then one control row
  "n items · Date ↓ · list/grid" in both halves. Storage tiles shrink to one row of chips ("Downloads 4", "Internal 7") or
  move under ⋮ "Browse folders". "Cloud drives and other apps" becomes an item in ⋮ and in the empty state.
- **Market:** Files by Google and Drive keep one top bar with search across tabs (general knowledge).
- **Impact:** M. **Effort:** S-M. **Risk:** low; F294 layout test for the top bar with focused search.
- **Owner:** no.

### 8. Every empty state offers the next step
- **Screen:** empty folder, no search results, empty Favourites, On this phone with nothing found.
- **What a user feels today:** "It tells me what to do elsewhere, but gives me no button here."
- **Evidence:** empty folder: text only (`LibraryScreenParts.kt:274`, buttons only when nothing is filtered, `:287-300`).
  No results: "Clear filters" only (`u8_files_clear_filters_light.png`); no hint that scans still being read
  ("Reading text…", `doc_reading_text`) may match later, no offer to look on the phone.
- **Proposed change:** empty folder: "Scan into Work" and "Move documents here" (as in 3). No results: "Search On this
  phone" (where offered), and when any scan is still being read: "2 scans are still being read; they may match in a
  moment". Empty Favourites: "Star a document from its ⋮ menu" plus a small illustration of the star. Keep the existing
  layout and illustration style.
- **Market:** general practice (Material guidance on empty states: say what and offer one action; general knowledge).
- **Impact:** M. **Effort:** S. **Risk:** low.
- **Owner:** no.

### 9. Document page: show where the document lives and what it is
- **Screen:** document page (adds to O9, which changes the page layout and title rename).
- **What a user feels today:** "Which folder is this in? How big is it? When did I scan it?"
- **Evidence:** the page shows the cut title, a star, ⋮, three tabs, tool chips, page cards and "Split / Merge" buttons
  (`06-document-light.png`); no folder, date, size or tags are visible without opening menus. Opening from a folder and
  pressing back is the only clue to its folder.
- **Proposed change:** one line under the title: "[folder icon] Work · 2 pages · 412 kB · 16 Dec" where the folder is a tappable chip
  (opens Move to folder) and tags follow as chips (O13 already moves tags to the header; this sets the line). "Split" and
  "Merge" move into ⋮ or the page tools, out of the main column.
- **Market:** Genius Scan 8 shows name and details under the thumbnail (2025-05-12 note in R1); Drive's details line
  (general knowledge).
- **Impact:** M. **Effort:** S (inside O9's rebuild). **Risk:** low.
- **Owner:** decided with O9.

### 10. Home quick tiles: nothing that duplicates the bottom bar
- **Screen:** Home.
- **What a user feels today:** "PDF tools here and Tools down there: same thing?"
- **Evidence:** tiles "Import photos · Import PDF · PDF tools" (`LibraryScreenParts.kt:411-413`); "PDF tools" opens the Tools
  tab, already one tap away in the bottom bar.
- **Proposed change:** third tile = the user's most used tool (the Tools "Most used" data already exists), defaulting to
  "Merge" until there is history; or two tiles only. Adobe's April 2026 notes add "quicker access to key tools on Home",
  i.e. specific tools, not a link to the tool list.
- **Market:** Adobe Scan iOS release notes (April 2026 heading "Quicker access to key tools on Home screen"; quick menu with
  Create scan, Combine files, Create from photos).
- **Impact:** L-M. **Effort:** S. **Risk:** low.
- **Owner:** yes (Home content, part of O6).

### 11. Give the centre Scan button a visible label
- **Screen:** bottom bar on Home, Files, Tools, Settings.
- **What a user feels today:** small, but it is the only unlabelled item in a labelled bar.
- **Evidence:** the four tabs have text labels; the raised centre button shows only a camera icon
  (`light_home_indigo.png`; it has a spoken label, `ScanProBottomBar.kt:274`).
- **Proposed change:** "Scan" in the same label style under the raised button, inside the bar's fixed height (F294 rule:
  bounded size, layout test at 200 % text).
- **Market:** Material navigation bar guidance: label all destinations or none (general knowledge).
- **Impact:** L. **Effort:** S. **Risk:** low (bar height at large text).
- **Owner:** no.

### 12. Ask for All files access in one place only (sideload build)
- **Screen:** Home and Files.
- **What a user feels today:** "It asked me on Home, and again on Files."
- **Evidence:** the "See all your files here" card with Allow access sits on Home (`files-05-home-light.png`) and a files
  access card on Files (`LibraryScreen.kt:796`, `filesAccessCard`).
- **Proposed change:** keep the ask only in Files > On this phone (where the user went looking for files) and on its empty
  state; Home shows nothing about it.
- **Market:** Android guidance to ask in context (general knowledge, same reasoning as O7).
- **Impact:** L-M. **Effort:** S. **Risk:** low.
- **Owner:** no.

### Considered and not proposed
- **Moving Settings out of the bottom bar** (CamScanner keeps settings under "Me", Adobe in a menu; CamScanner showcase and
  developer replies, searched 2026-12-17). Not worth the change: the bar works, Settings has its own search, and the owner
  knows it.
- **Opening on the camera** and **a smaller hero**: already O6.
- **Smart folders by document type**: O13 (later).

## Rough sketches of the top 3

**1. Files (new), top to bottom:** top bar "Files" with search and ⋮. A three-part switch: Scans · Made with tools · On this
phone. Under Made with tools: control row "8 files · Date ↓ · list/grid"; then rows "Contract signed.pdf, Signed ·
1.2 MB · Yesterday", "Bills merged.pdf, Merged · 3.4 MB · 12 Dec", each with ⋮ (Open, Share, Save to device, Add to Scans,
Delete). Empty: "Files you make with Merge, Compress, Sign and the other tools appear here" plus "Open Tools". Bottom bar as
today. Home "See all" for results lands here.

**2. Home (with documents), top to bottom:** brand header as today; search pill; the compact scan row from O6 (one line:
Scan, ID card, Book, QR); "Recent" header with "See all"; five compact rows of mixed items, each a 48 dp thumbnail, title,
one meta line and a small badge (Scan / PDF / Merged); the two or three quick tiles (Import photos, Import PDF, most used
tool); a one-line tip at the end. No carousels, no kind chips, no "Files on this phone" row. On a 360 x 640 dp phone the
first three Recent items are visible without scrolling (to be proved by a layout test, not assumed).

**3. Files > Scans, top to bottom:** top bar "Files" with search, sort, view, ⋮. Switch. Chips: All · Favourites · tags.
"Folders" header with "All folders (7)"; a grid of 4-6 tiles (folder icon, "Work", "12 documents", a lock where locked) and
a dashed "New folder" tile. "Documents" header with sort and view; the list, with date headers per O13. Inside a folder:
title "Work", a one-time line "New scans go to Work"; empty folder shows "Scan into Work" and "Move documents here".

## Sources (searched 2026-12-17)

- Adobe Scan release notes, iOS (April 2026 "Quicker access to key tools on Home screen"; quick menu; Recent scans view):
  https://www.adobe.com/go/scan-ios-release-notes ; Android: https://www.adobe.com/uk/devnet-docs/adobescan/android/en/releasenotes.html
- Adobe Scan "Manage scans" (Home shows Recent scans): https://www.adobe.com/devnet-docs/adobescan/ios/en/manage.html
- Genius Scan, "Create and manage folders": https://help.thegrizzlylabs.com/article/400-create-and-manage-folders ;
  "Organizing documents" (2025-03-05: New folder, nested folders, scan into a folder, search in app or folder):
  https://blog.thegrizzlylabs.com/2025/03/organizing-documents.html
- Google Drive homepage (compact suggested list, search filter chips), 2023-11:
  https://workspaceupdates.googleblog.com/2023/11/new-homepage-in-google-drive-app.html ;
  Drive Material 3 Expressive 2025: https://9to5google.com/2025/08/16/google-drive-material-3-expressive/
- CamScanner (Me tab, Tools section; developer replies and showcase, weak):
  https://apps.apple.com/app/388627783 , https://screensdesign.com/showcase/camscanner-pdf-scanner-app
- TapScanner (folders and tags in store listing): https://apps.apple.com/app/1382564905
- Not found: iLovePDF mobile "Processed files" help; TapScanner or Smallpdf Home layout documentation. Claims about them are
  general knowledge and marked so.
