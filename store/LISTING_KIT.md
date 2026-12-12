# Play listing kit (draft, nothing published)

> **Owner action needed.** The hi, kn, ml, ta and te texts were written by an AI and have **not** had a native read.
> Have a native reader check every line (grammar, tone, the product words) before anything goes into Play Console.
> The English (en-GB) text is the source. Nothing here has been uploaded anywhere.

Files: `store/listing/<locale>/{title,short,full}.txt` for en-GB, hi-IN, kn-IN, ml-IN, ta-IN, te-IN.
Limits (Play): title 30, short 80, full 4,000 characters. Checked by script on 2026-12-04:

| Locale | Title | Short | Full |
|---|---|---|---|
| en-GB | 28 | 62 | 1346 |
| hi-IN | 27 | 70 | 1301 |
| kn-IN | 22 | 76 | 1408 |
| ml-IN | 27 | 76 | 1479 |
| ta-IN | 29 | 80 (at the limit) | 1534 |
| te-IN | 29 | 75 | 1330 |

Kannada's title omits "offline" to fit; the short description carries it for the other five, and none of the Kannada
text claims more than the English does.

## Policy check (Play metadata policy)
- No "best", "#1", "top", award or ranking claims; no competitor names; no price or promotion words in the title.
- No repeated keywords, no emoji or symbols in the title or short description. The full description uses bullets only.
- Every claim is about the build on sale (below). If a feature is removed, edit the text first.
- The privacy paragraph keeps the ML Kit diagnostics disclosure (R134). Do not shorten it to "nothing leaves your phone".

## Claim-truth checklist (checked against the repository, 2026-12-04)
| Claim in the text | Evidence | Status |
|---|---|---|
| No account | `docs/planning/FEATURE_MATRIX.md` row "Account, cloud, ads, tracking"; strings `lib_privacy_line` (`strings_library.xml:52`) | True in code |
| No ads, no tracking, no ScanPro server | same row; `build.gradle.kts` dependencies hold no ads or analytics SDK (checked 2026-12-04 with grep of the dependency block) | True |
| Documents stay on the phone | `strings_library.xml:232`, `docs/release/PRIVACY_POLICY_TEMPLATE.md:40`; INTERNET permission is for Play-services model downloads, translation packs and ML Kit diagnostics only (manifest comment, `AndroidManifest.xml:10-13`) | True, with the diagnostics disclosure kept |
| ML Kit may send diagnostics, never images or text | R134 (`AUDIT_FINDINGS.md`), `settings_footer_privacy` | True |
| Scanning, OCR and PDF tools run on the phone | `docs/planning/FEATURE_MATRIX.md` rows "Free, unlimited, offline OCR" and tools; first use of some ML Kit components may need a connection (Play services download) | **Owner device check: airplane-mode run after a fresh install.** The text says "run on the phone", not "no internet ever" |
| Live outline, auto-capture, manual crop | `docs/planning/FEATURE_MATRIX.md:27` | True |
| Modes: document, whiteboard, receipt, ID, book, QR | `docs/planning/FEATURE_MATRIX.md:28` | True |
| Filters tidy shadow and colour | `docs/planning/FEATURE_MATRIX.md:39` (AutoEnhance, F360) | True |
| Searchable PDF, search inside scans | `docs/planning/FEATURE_MATRIX.md:49` | True |
| OCR in Latin and Devanagari (Hindi) | `docs/planning/FEATURE_MATRIX.md:48`; no Kannada, Malayalam, Tamil or Telugu OCR exists, so no text claims it | True; **do not add** OCR for the four |
| 45+ PDF tools | `docs/planning/FEATURE_MATRIX.md:55` (ROADMAP section 0) | True per matrix; recount before launch |
| Folders, tags, favourites, search, recycle bin, locked folders | `docs/planning/FEATURE_MATRIX.md:62` | True |
| Fingerprint or face to open locked folders | `USE_BIOMETRIC` in the manifest, `androidx.biometric` in `build.gradle.kts` | True in code; **confirm on a phone** |
| Encrypted backup file in a place you choose | `docs/planning/FEATURE_MATRIX.md:63` ("encrypted portable backup file"); R152 is the scheduled variant and is not claimed | True for manual backup |
| Widget and quick tile | `docs/planning/FEATURE_MATRIX.md:33`; `ScanTileService` in the manifest | True |
| No watermark, no page limit, no subscription | `docs/planning/FEATURE_MATRIX.md:47,84` | True |
| App in English, Hindi, Kannada, Malayalam, Tamil, Telugu | `res/values`, `values-hi`, `-kn`, `-ml`, `-ta`, `-te` | True |
| Not claimed (not true or unverified) | Cloud sync, Excel or PowerPoint export (R156), stain removal (R147), launch speed or size numbers, ratings, "fastest" | Left out on purpose |

## Screenshot shot list (8, from the release build, one message each)
Made with `store/screenshots.sh <locale>` (uses `.claude/skills/run-scanproultimate/driver.sh`, `PKG=com.scanpro.android`).
Run it once per language: en hi kn ml ta te (48 images). It asks you to show each screen, then captures it; output goes to
`~/ScanProStoreShots/<locale>/`, outside the repository. **Not run yet:** this cloud session has no phone.

| # | Name | Screen | Message (caption, drawn later in Play Console or a design tool) |
|---|---|---|---|
| 1 | 01-scan | Live outline on a paper page | Scan paper to PDF in seconds |
| 2 | 02-crop | Manual crop with loupe | Fix any edge by hand |
| 3 | 03-filters | Filter applied | Clean pages, clear colour |
| 4 | 04-search | Search result inside a scan | Search the words inside your scans |
| 5 | 05-tools | PDF tools grid | Free PDF tools, no limits |
| 6 | 06-private | Privacy card | No account. No ads. Stays on your phone |
| 7 | 07-folders | Folders, tags, locked folder | Keep it organised and locked |
| 8 | 08-language | Language list or localised screen | In Hindi, Kannada, Malayalam, Tamil, Telugu |

Rules: sample pages only (no real names, ID numbers or faces); captions are translated by a native reader; shots must show
what the app really does (no mock-ups). Do not name Google Play awards or ratings in captions.

## Release notes and "What's new" (en-GB, for each update)
One headline improvement, then fixes users asked for. Never claim speed, accuracy or "AI" without a measurement in `AUDIT_FINDINGS.md`.
