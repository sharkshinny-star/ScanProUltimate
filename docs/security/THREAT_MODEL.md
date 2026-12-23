# ScanPro threat model

Written 2026-12-04 (T60, R133). Read with `AUDIT_FINDINGS.md` (R20 to R22, R133) and
`docs/playstore-release/PLAYSTORE_SECURITY_REPORT.md`. Keep this file current when a component, intent, file path,
permission or crypto choice changes; the checklist at the end is run at every release gate.

## 1. What ScanPro is protecting

ScanPro is offline-first: no account, no server of its own, no analytics. The one network permission (`INTERNET`) exists
for Google's ML Kit to download translation language packs and recognition models once (privacy policy sections 1 and 4;
the app asks before a pack is downloaded). The people who use it scan identity cards, bills, contracts and medical
papers, so the assets are the user's own documents.

| Asset | Where it lives | Protection |
|---|---|---|
| Scanned pages, PDFs, OCR text | `filesDir/documents/<id>/` (`document.pdf`, `source/`, `rendered/`), Room database | Android's per-app sandbox and file-based encryption. Not encrypted by the app (R20, owner decision 2026-11-08). |
| Tool results ("Your results") | `filesDir/tool_results/` | Same; deleted by the user. |
| Export copies for sharing | `cacheDir/exports/` | Cache, cleared by the system; shared by per-link grants only. |
| Locked folders | Same files as any document | A privacy screen in the app (the phone's own unlock before the folder opens, hidden from All, Recent, search and the bin). **Not encryption**; settings say so. |
| App lock | Settings | A screen lock (`BiometricPrompt`, no `CryptoObject`); `FLAG_SECURE` while it is on, never in debug builds. A privacy lock, not a key. |
| QR history | `scan_history.json` | Encrypted with an Android Keystore AES-GCM key; excluded from device transfer. |
| Encrypted backup (`.scanpro`) | User-chosen location | AES-GCM, key from the user's password (PBKDF2-HMAC-SHA256, 600,000 rounds); restore is zip-slip safe. |
| Protected PDFs the app writes | Result file | AES-256 (V5/R6); the same password is the owner password (decision: the user can always lift the restrictions). Falls back to AES-128 only if the device's crypto provider rejects 256-bit keys (not seen on any Android version; S10, accepted). |
| Crash reports | `filesDir/crash-reports/` | Redacted before they are written (paths, content links; S22, fixed, `CrashReporterTest`); stay on the phone unless the user shares one (R22). |
| Signatures | Signature library | Same sandbox; shown only inside the app. |

## 2. Entry points (what another app or a person can reach)

### 2.1 Exported components (`AndroidManifest.xml`)

| Component | Why exported | Guard | Test |
|---|---|---|---|
| `MainActivity` | Launcher, open or share a PDF or an image into ScanPro (`VIEW`, `SEND`, `SEND_MULTIPLE`), shortcuts, widget and tile launches | Content is read through the `ContentResolver` (no file paths from other apps). Custom actions (open a document, Trash, Settings, Tools, Files, scan now, import images) only navigate; report and feedback shortcuts need a per-install `ShortcutToken`. Opening a document in a locked folder or with the app lock on asks for the unlock first. | `ManifestSecurityTest` |
| `ScanTileService` | Quick Settings tile | `BIND_QUICK_SETTINGS_TILE` (only the system can bind it) | `ManifestSecurityTest` |
| `ScanWidgetProvider` | Home-screen widget | Receives widget updates only; opens the scanner | `ManifestSecurityTest` |

Everything else the app declares is `exported="false"` (`FileProvider`, `OperationForegroundService`,
`HydrationActionReceiver`, `InitializationProvider`). Library components (WorkManager's job service, the profile
installer) are guarded by system permissions; the debug build adds LeakCanary and Compose tooling that are not in release.
`ManifestSecurityTest` fails if an app-owned component becomes exported without being listed here.

### 2.2 Intents the app sends

- Share and Open with: `FileProvider` links with a temporary read grant, to the app the user picks.
- UPI codes: `upi://` is the only non-web scheme opened from a code, via a chooser; the button shows the payee's address
  first, never the name alone (S21, fixed, `ManifestSecurityTest`).
- Wi-Fi codes: the system's own "add network" screen asks the user; web links open in the browser.
- All `PendingIntent`s are `FLAG_IMMUTABLE` with an explicit target (R2).

### 2.3 FileProvider paths (`res/xml/file_paths.xml`)

`documents/`, `exports/`, `tool_results/`, `crash-reports/`, `pro_scanner_session/` (unsaved scans). The provider is not
exported and grants access per link only. `documents/` also contains each document's original photos (`source/`), and
Android's path rules cannot name one folder per document, so the root stays (S17, accepted): the app only ever builds links
for the PDF or page image the user is sharing, and the check below asks that no path from user input reaches
`getUriForFile`.

### 2.4 Backups

Cloud backup is off for documents, database and settings (`backup_rules.xml`, `data_extraction_rules.xml`). Device-to-device
transfer includes the documents and the library but not `scan_history.json`, the unsaved-scan session or the edit journal;
the Backups text in Settings says documents move with a device transfer (S5, accepted: by design). `allowBackup="true"`
exists only so those rules apply.

### 2.5 Files the app opens

PDFs and images from other apps and from the user's folders are parsed by PDFBox-Android, `PdfRenderer` (PDFium, in
process), `BitmapFactory`, ML Kit, and the Office readers (ZIP and XML with entry caps, path stripping and external
entities off). A malformed file can crash or exhaust memory (S20, accepted: the work runs in the tools dispatcher, errors
become a message, and a crash report stays local).

### 2.6 Tools that are about removing information

Redact (text and areas) rasterises the pages it changes and `verifyRedacted` reads the saved file back (S1 to S4, S7, S8).
Remove hidden data stops with a message when a hidden layer cannot be read, rather than reporting it removed (F787).
Remove hidden data and File info now share one metadata routine that also strips Exif, IPTC and comments inside embedded
JPEGs (C04, C15), XFA scripts go with "Scripts" (C03) and associated files with "Attachments" (C05). Edit PDF text covers
text it cannot cut out with a white box and says so in the result ("the old words are still in the file underneath",
S6, accepted and disclosed). Watermark and Sign PDF make no permanence claim (S12, S9).

## 3. Accepted risks for 1.0

| ID | Risk | Why accepted |
|---|---|---|
| R20 | Documents and database are not encrypted by the app | Android file-based encryption and the sandbox; the app says app lock and locked folders are screen locks. |
| R21 | Exported `MainActivity` handles navigation actions | They only navigate behind the same locks; report and feedback shortcuts are token-guarded. |
| R22 | Crash report file names | Reports are redacted and local. |
| S5 | Originals kept in the app move with a device transfer | Disclosed; no cloud backup. |
| S6 | Edit PDF text can leave old words under a white box in nested drawings | The result says so. |
| S10 | AES-128 fallback; owner password equals the open password | Fallback never seen; same password lets the user lift restrictions. |
| S14 | Locked folders hide, they do not encrypt | Stated in settings; library, search, Recent and the bin honour it (`FolderLock`), phone check S66. |
| S17 | `documents/` root in the file provider | Grants are per link; provider not exported. |
| S20 | Malformed PDFs in process | Errors become messages; no network. |
| S21 | PDF signature check (F537) reports integrity only | A wrong "valid" is the risk. Intact means the CMS signature verifies over the signed byte ranges read from the file itself and those ranges cover the whole file (an update after signing, as in shadow attacks, shows "changed after signing"). Signer trust and revocation are shown as not checked; no certificate store is consulted and nothing goes online. Malformed signatures become "broken" or "not supported", never a crash. |

## 4. Per-release penetration checklist

Run it on the release build at Gate 2 and record the result in `BUILD_AND_TEST.md`. Anything that fails becomes an R row.

1. **Exported components.** Run `ManifestSecurityTest`, then on the release AAB or APK run
   `aapt2 dump xmltree <apk> --file AndroidManifest.xml` (or Android Studio's APK analyser) and list `exported=true`
   components: only `MainActivity`, `ScanTileService`, `ScanWidgetProvider` and permission-guarded library components.
2. **Intents.** On a phone, with the app lock on and a locked folder closed:
   `adb shell am start -n com.scanpro.android/.MainActivity -a <each custom action> --es <document id extra> <an id in the locked folder>`.
   The app must show the unlock first, never the document. Send a `VIEW` and a `SEND` with a hostile file (empty file,
   truncated PDF, 1 GB sparse file, a zip bomb renamed `.pdf`): a message, no crash, no leftover files.
3. **FileProvider.** Check `content://<package>.files/` links cannot be guessed or listed: `adb shell content query --uri
   content://<package>.files/documents/` must fail from the shell user; a share link opens only in the app it was sent to,
   and stops working after that app's task ends.
4. **Backups.** `adb backup` or a device-transfer extraction must not contain `scan_history.json`, `pro_scanner_session/`
   or `edit_journal/`; cloud backup must contain nothing. Restore an encrypted backup with a wrong password (clear error),
   and with a zip whose entries are `../x` or an absolute path (rejected).
5. **App lock and locked folders.** With the lock on: no content in the recents thumbnail (`FLAG_SECURE`), no content from
   the widget, the tile, notifications, shortcuts or the share sheet before unlock; a locked folder's documents do not appear in
   All, Recent, search, the widget or the bin; "lock on leaving" relocks after the timeout.
6. **Removal tools.** Redact a word in a PDF with comments, form fields and bookmarks; search the output in a desktop viewer
   and with `strings` for the word. Remove hidden data on a PDF made from a phone photo: `exiftool` must find no camera or GPS data.
7. **Crash and diagnostics.** Force a crash with a document named after a person: the stored report has no document title,
   path or content link. Check the issue report text the same way.
8. **Network.** `adb shell dumpsys connectivity` and a proxy log during a full scan, edit and export: no connection except the
   ML Kit model download after the user confirms it, and Google's diagnostics from ML Kit (privacy policy section 4).
9. **Dependencies.** Review `GradleDependency` and security advisories for PDFBox-Android, ML Kit, LiteRT, OpenCV and
   jaudiotagger; the feature freeze holds versions during a launch, so record what is held and why.
10. **Release build.** Debuggable off, `FLAG_SECURE` on when the lock is on, `usesCleartextTraffic="false"`, no
    `MANAGE_EXTERNAL_STORAGE` in the Play build (`scanpro.allFilesAccess=false`), 16 KB alignment (R135, `BUILD_AND_TEST.md`).
