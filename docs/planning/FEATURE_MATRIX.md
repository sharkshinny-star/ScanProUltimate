# Feature matrix

Two parts: the **competitive benchmark** (dated 2026-12-04, T80) and, below it, ScanPro's own **implementation list**
(last revised 2026-11-18). Owner's north star: the best scanner on Google Play (`docs/planning/ROADMAP.md` section 0).

## Competitive benchmark, 2026-12-04

**Method and limits.** Public sources only: store and vendor pages, official help pages, press and a few review
aggregators, all read on 2026-12-04 and cited at the end. Google Play pages could not be read (truncated or 404), so
ratings, installs and sizes come from third-party mirrors or from App Store listings, and are marked. Where no source
said a thing the cell says "not stated"; that is not the same as "absent". No competitor text, names of marketing
features or artwork were copied: everything is paraphrased. ScanPro's own cells come from the code and the audit
rows, **not from a phone**: "lead" and "equal" claims about speed, quality or accessibility are unverified until
`PHONE_PASS.md` and the real-photo set (T75, T76) say so.

Apps: **Adobe Scan**, **Microsoft Lens** (retired: new scans ended on 9 March 2026 [A1]), **Genius Scan**, **vFlat**,
**CamScanner**, **Google's scanner** (the Drive scan screen and the ML Kit document scanner). Cites use the prefix of
the source list: A (Adobe, Lens), G (Genius, vFlat), C (CamScanner, Google).

Verdict key: **Lead** = ScanPro ahead on what the sources show; **Equal**; **Trail** = a gap, with an R row;
**Unverified** = needs a phone or data before any claim.

### Capture and detection

| Feature | ScanPro | Competitors | Verdict |
|---|---|---|---|
| Edge detection, perspective, auto-capture | Live outline, auto-capture on a steady page, manual crop with loupe, batch session | All six have edge detection; auto-capture at Adobe [A5], Genius [G2], vFlat [G12], Google [C3] | Equal; accuracy is **Unverified** (T75) |
| Modes: whiteboard, receipt, ID card, book, QR | All five, plus a document mode | Adobe: whiteboard, book, ID, business card [A5]; Lens had whiteboard, business card, actions [A7]; CamScanner: book, ID, whiteboard, slides, test papers [C1]; Genius ID not stated [G1]; Google: none stated [C3] | Equal |
| Book spread: split into two pages | Splits a two-page spread; curved-edge crop exists in code | Adobe splits a spread [A5]; vFlat splits and flattens curved pages [G12]; CamScanner has a book mode [C1]; a Genius reviewer found curved pages hard [G2] | **Trail** on flattening: R148 |
| Hands-free capture on page turn | Auto-capture needs a steady page; page-turn behaviour not checked | vFlat captures when the page is turned, hands-free [G12][G13] | **Trail**, unverified: R151 |
| Best-frame pick during capture | Not found in code | Google's scanner swaps a blurry capture for a better frame [C5] | **Trail**: R149 |
| Duplicate-page warning in a batch | Not checked in the capture session | Google Drive detects duplicate pages [C5] | **Trail**, small: R153 |
| Home-screen scan entry | Widget and quick tile | Google has a scan widget [C2] | Equal |

### Image quality

| Feature | ScanPro | Competitors | Verdict |
|---|---|---|---|
| Filters and enhancement | Named filters, AutoEnhance before every filter (F360), per-page switch | Adobe: sharpening and AI correction [A4]; Google: auto enhancement [C6][C7]; Genius: auto filter [G2]; CamScanner: AI clean-up [C1] | Equal; quality **Unverified** (T75 blind A/B) |
| Stain, finger and thumb removal | Not found in code | Adobe removes thumbs, stains and creases [A6]; Google's Clean tool removes stains and fingers [C2][C6]; vFlat removes fingers [G12] | **Trail**: R147 |
| Glare and bleed-through removal | Glare handled only by the general filters; shadows by AutoEnhance | Adobe removes glare and shadows [A4]; CamScanner removes glare, creases and bleed-through [C1] | **Trail**: R150 |

### OCR

| Feature | ScanPro | Competitors | Verdict |
|---|---|---|---|
| Free, unlimited, offline OCR | On-device, no page limit, no account | Adobe: 25 free OCR pages [A8]; Genius: none on the free plan [G3]; vFlat: daily and pack limits [G12][G13]; CamScanner: limited free OCR, cloud-linked [C1][C11]; Google: on-device but OCR not stated [C3] | **Lead** |
| Languages | Latin, Devanagari (Hindi), Chinese, Japanese, Korean. No Kannada, Malayalam, Tamil or Telugu OCR (ML Kit has none) | CamScanner claims 41 languages (vendor claim) [C1]; Lens about 20 [A7]; others not stated | **Trail** on breadth: R155. Indian-language OCR would be a unique edge (no source claims it) |
| Searchable PDF, search inside scans | Text layer, full-text search | Adobe, vFlat, Genius (Ultra), CamScanner, Google all state searchable output [A4][G12][G3][C1][C2] | Equal |

### PDF tools

| Feature | ScanPro | Competitors | Verdict |
|---|---|---|---|
| Merge, split, compress, protect, sign, annotate, forms, redact, flatten, PDF/A, bookmarks, batch (50+ tools, `ALL_TOOLS` in `ToolCatalogue.kt`) | All on the device, free | Adobe: sign, forms, reorder, combine; protection and export to Office are premium [A5][A8]; CamScanner: a wide set, some premium [C1]; Genius: merge, reorder, protect and PDF/A on paid plans [G3]; vFlat, Google: very few stated [G12][C9] | **Lead** on breadth and price |
| Export to Word, Excel, PowerPoint | PDF to text, Word, Excel (marked beta) and PowerPoint (F566; slides hold text only); scans also export to Excel | Adobe (premium) [A6]; CamScanner [C1] | Built (R156 closed); **unverified** on a phone (Excel: R346) |

### Organisation

| Feature | ScanPro | Competitors | Verdict |
|---|---|---|---|
| Folders, tags, favourites, full-text search, recycle bin, locked folders | All, local | Adobe folders [A4]; Genius tags and OCR search, no folders [G1][G2]; CamScanner folders and search [C1]; vFlat: trash only stated [G12] | Equal to lead |
| Sync across devices | None by design; encrypted portable backup file | Adobe Document Cloud [A4]; Genius Cloud (Ultra, account) [G3]; CamScanner cloud sync [C1]; Google: Drive [C2] | **Trail**: R152 |
| Smart file names | Smart titles from the text | Adobe suggests names [A4]; Genius AI renaming (Ultra, iOS) [G3] | Equal |

### Speed and size

| Feature | ScanPro | Competitors | Verdict |
|---|---|---|---|
| Download and install size | Release bundle 67 MB (unsigned AAB, `BUILD_AND_TEST.md`); Play download size not measured; target under 20 MB (ROADMAP section 0) | CamScanner builds 134 to 165 MB [C12]; Adobe 460 MB (iOS) [A6]; vFlat 235 MB (iOS) [G12]; others not stated | **Lead** on the sources; still above ScanPro's own target |
| Launch and capture speed | Not measured on a phone | Not stated by any source | **Unverified** (T13, R139) |

### Privacy

| Feature | ScanPro | Competitors | Verdict |
|---|---|---|---|
| Account, cloud, ads, tracking | No account, no ads, no servers; Google ML Kit diagnostics disclosed (policy section 4) | Adobe: Adobe ID, cloud, iOS label lists tracking [A5][A6]; CamScanner: ads on the free plan, a 2019 malware report [C13][C14]; vFlat: five trackers in a 2024 report [G14]; Genius: ad-free, account for cloud [G3][G6]; Google: Google account for Drive [C2] | **Lead** |

### Accessibility and price

| Feature | ScanPro | Competitors | Verdict |
|---|---|---|---|
| Accessibility | TalkBack labels, 48 dp targets, contrast work (F40, F72); no full pass yet (R132) | Lens had read-aloud (Immersive Reader) [A7]; others not stated | **Unverified**; read-aloud gap: R154 |
| Price | Free, no watermark, no ads, no subscription | Adobe: about 10 USD a month for premium [A5]; CamScanner: ads, watermark, 49.99 USD a year [C9][C16]; Genius: 39.99 USD a year for Ultra [G7]; vFlat: 36 to 40 USD a year [G12] | **Lead** |

## Gaps, ranked by value per size

Value H/M/L (what it does for users and ratings), size S/M/L (cloud work, with a phone check). Score = value (H 3, M 2,
L 1) divided by size (S 1, M 2, L 3). Each has an R row in `AUDIT_FINDINGS.md`.

| Rank | Gap | Row | Value | Size | Score |
|---|---|---|---|---|---|
| 1 | Stain, finger and thumb removal | R147 | H | M | 1.5 |
| 2 | Curved book-page flattening | R148 | H | L | 1.0 |
| 3 | Best-frame pick during capture | R149 | M | M | 1.0 |
| 4 | Glare and bleed-through removal | R150 | M | M | 1.0 |
| 5 | Page-turn hands-free capture | R151 | M | M | 1.0 |
| 6 | Scheduled encrypted backup to a folder the user picks | R152 | M | M | 1.0 |
| 7 | Duplicate-page warning | R153 | L | S | 1.0 |
| 8 | Read aloud of recognised text | R154 | L | S | 1.0 |
| 9 | OCR language breadth | R155 | M | L | 0.67 |
| 10 | ~~PDF to Excel and PowerPoint~~ built (F566); phone check left (Excel: R346) | ~~R156~~ | M | L | done |

Where ScanPro already leads on what the sources show: free unlimited offline OCR, 45+ free PDF tools, no account and no
ads, price, and bundle size. Opportunities nobody claims: OCR for Kannada, Malayalam, Tamil and Telugu.

## Sources (all read 2026-12-04)

Adobe Scan and Microsoft Lens (A):
A1 https://support.microsoft.com/en-gb/topic/retirement-of-microsoft-lens-fc965de7-499d-4d38-aeae-f6e48271652d ·
A3 https://techcrunch.com/2025/08/08/rip-microsoft-lens-a-simple-little-app-thats-getting-replaced-by-ai/ ·
A4 https://www.adobe.com/acrobat/mobile/scanner-app.html ·
A5 https://www.techradar.com/pro/software-services/adobe-scan-2025-review (2025-07-20) ·
A6 https://apps.apple.com/in/app/apple-store/id1199564834 (iOS listing) ·
A7 https://support.microsoft.com/en-us/lens/microsoft-lens-for-android ·
A8 https://www.adobe.com/devnet-docs/adobescan/ios/en/managingsubscriptions.html (search snippet only)

Genius Scan and vFlat (G):
G1 https://thegrizzlylabs.com/genius-scan · G2 https://www.macstories.net/reviews/genius-scan-6-0-a-sophisticated-iphone-and-ipad-scanning-app-for-all-kinds-of-users/ ·
G3 https://help.geniusscan.com/subscription-plans-and-account-management/plan-details-and-comparison.md ·
G6 https://help.geniusscan.com/subscription-plans-and-account-management · G7 https://thegrizzlylabs.com/genius-scan/pricing ·
G12 https://apps.apple.com/us/app/vflat-scan-pdf-scanner/id1540238220 (iOS listing) ·
G13 https://justuseapp.com/en/app/1540238220/vflat-scan-pdf-scanner/reviews (undated reviews) ·
G14 https://reports.exodus-privacy.eu.org/en/reports/468135 (a 2024 build; read through a search summary)

CamScanner and Google (C):
C1 https://www.camscanner.com/ · C2 https://support.google.com/drive/answer/3145835?hl=en ·
C3 https://developers.google.com/ml-kit/vision/doc-scanner · C5 https://heise.de/-11313237 (2026-06-01) ·
C6 https://www.androidauthority.com/galaxy-s26-scanner-already-on-every-android-phone-3644956/ (2026-02-27) ·
C7 https://9to5google.com/2024/12/15/google-drive-scanner-enhance/ (search summary only) ·
C9 https://workspaceupdates.googleblog.com/2025/09/new-document-scanning-ui-google-drive-mobile.html ·
C11 https://apps.apple.com/ca/app/id388627783?l=en-ca (search summary only) ·
C12 https://www.apkmirror.com/apk/camsoft-information/camscanner-phone-pdf-creator (search summary only) ·
C13 https://apppricinglab.com/app/google_play/com.intsig.camscanner (tracker copy of the Play listing) ·
C14 https://www.kaspersky.com/blog/camscanner-malicious-android-app/28156/ (2019-08-27) ·
C16 https://v3.camscanner.com/team/price (search summary only)

Caveats: ratings and install counts were left out of the table because no Play page could be read; the per-app
research notes list third-party figures (for example Genius Scan about 4.8 from 570k votes, CamScanner 4.6 to 4.7)
that disagree between mirrors. Review themes were paraphrased and are undated for several aggregators.

## ScanPro implementation list (revised 2026-11-18)

| Area                                   | Status                          | Implementation                                               |
| -------------------------------------- | ------------------------------- | ------------------------------------------------------------ |
| CameraX preview                        | Implemented                     | Native CameraX                                               |
| Live edge detection                    | Implemented                     | OpenCV greyscale contour/quadrilateral pipeline              |
| Auto capture                           | Implemented                     | Corner stability + quality gate                              |
| Manual capture                         | Implemented                     | CameraX ImageCapture                                         |
| Flash / zoom / focus / exposure        | Implemented                     | CameraControl                                                |
| Low-light / blur guidance              | Implemented                     | mean brightness + Laplacian variance                         |
| Gallery import                         | Implemented                     | Android Photo Picker                                         |
| Multi-page / batch                     | Implemented                     | Scanner session list                                         |
| Perspective correction                 | Implemented                     | full-res second-pass + matrix transform                      |
| Manual four-corner crop                | Implemented                     | loupe + undo/redo                                            |
| Non-destructive edits                  | Implemented                     | retained source + edit metadata                              |
| Document filters                       | Implemented                     | OpenCV + adaptive thresholding                               |
| Manual brightness/contrast/saturation  | Implemented                     | low-res live preview + full-res commit                       |
| PDF creation                           | Implemented                     | Android PdfDocument                                          |
| Searchable PDFs                        | Implemented                     | OCR page text layer; word-level geometry is a hardening item |
| PDF import                             | Implemented                     | PdfRenderer -> editable page workspace                       |
| Merge / split / page extract           | Implemented                     | Repository page operations                                   |
| Compression presets                    | Implemented                     | max dimension + JPEG quality controls                        |
| A4 / Letter / Auto                     | Implemented                     | PDF layout controls                                          |
| Watermark                              | Implemented                     | non-destructive annotation pipeline                          |
| Signature                              | Implemented                     | drawn signature overlay                                      |
| Text / highlight / redaction           | Implemented                     | normalised page annotations                                  |
| Password-protected PDF                 | Implemented                     | PDFBox AES-256 policy                                        |
| Print                                  | Implemented                     | Android Print Framework                                      |
| JPG / long image / ID copy             | Implemented                     | special exporters                                            |
| OCR                                    | Implemented                     | bundled Latin/Devanagari/Chinese/Japanese/Korean models      |
| Editable OCR                           | Implemented                     | page OCR text update + FTS refresh                           |
| Full-text search                       | Implemented                     | Room FTS4                                                    |
| TXT export                             | Implemented                     | local export file                                            |
| Translation                            | Implemented                     | ML Kit; model may need initial download                      |
| Local document classification          | Implemented                     | source-grounded rules                                        |
| Fact extraction                        | Implemented                     | exact OCR substrings                                         |
| Extractive summary                     | Implemented                     | offline/source-grounded                                      |
| Action-item suggestions                | Implemented                     | source lines containing action markers                       |
| Q&A                                    | Implemented                     | extracts best matching OCR passages, no generative invention |
| Folders / rename folders               | Implemented                     | Room metadata                                                |
| Favourites / tags                       | Implemented                     | Room metadata                                                |
| Grid / list / sort                     | Implemented                     | Compose library                                              |
| Multi-select / bulk share/delete       | Implemented                     | Compose library                                              |
| Trash / restore / cleanup              | Implemented                     | Room + WorkManager                                           |
| Biometric app gate                     | Implemented                     | AndroidX Biometric                                           |
| Encrypted portable backup              | Implemented                     | AES-GCM `.scanpro` package                                   |
| Forced login                           | Not used                        | Core app is account-free                                     |
| Automatic cloud sync                   | Requires backend                | Intentionally not faked                                      |
| Collaboration                          | Requires backend                | Intentionally not faked                                      |
| Play subscription entitlement          | Requires Play product IDs       | Intentionally not faked                                      |
| Server generative AI                   | Requires secure backend/consent | Intentionally not faked                                      |
| DOCX/XLSX cloud conversion             | Requires service/library choice | Not faked                                                    |
| APK/AAB validation in this environment | Not available                   | Android SDK/Gradle/hardware unavailable                      |
