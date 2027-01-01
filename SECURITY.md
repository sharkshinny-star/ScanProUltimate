# Security

Last updated: 2026-12-06, by the coordinator session. This is the short security summary and the rules for anyone
changing the code. The full analysis is `docs/security/THREAT_MODEL.md`; Play-specific audits are in `docs/playstore-release/`
(`PLAYSTORE_SECURITY_REPORT.md`, `PLAYSTORE_PRIVACY_AUDIT.md`, `PLAYSTORE_PERMISSIONS_AUDIT.md`). If this file and
those disagree, they win; then correct this file.

## What ScanAnyTime protects

Users' scans, the text recognised in them, PDF passwords they type, and their backups. All of it stays on the phone.

## How it is protected today

| Area | State |
|---|---|
| Network | No app code uploads documents, text or metadata. Cleartext traffic is off (`usesCleartextTraffic="false"`). |
| Privacy policy | `docs/privacy-policy/index.html` v2.0 (F559): permissions table, network use, retention and erasure, rights, children, a change log; the in-app Privacy dialog says the same. Marked `[OWNER TO CONFIRM: ...]` items must be filled before publishing. Keep it in step with this table. |
| INTERNET permission | Present, for one reason: Google's on-device libraries download their own parts (ML Kit Translate language packs, text-recognition models, the Google document-scanner component, ML Kit diagnostics). Translation and recognition run on the phone. |
| Other permissions | CAMERA, USE_BIOMETRIC, POST_NOTIFICATIONS, FOREGROUND_SERVICE_DATA_SYNC. ACCESS_COARSE_LOCATION and ACCESS_FINE_LOCATION (owner's request of 2026-12-22) only for "Use my current location" in Create QR code > Location: asked when tapped, one reading from Android's own location service, never sent, no background location; kept only in the encrypted QR history on the phone if the user shares, saves or copies the code. "All files access" is **not** in the Play build (`-Pscanpro.allFilesAccess=false`). |
| Storage | App-private storage, protected by Android's sandbox and file-based encryption. The app does not add its own encryption (accepted risk R20). |
| Unfinished work | Edits left when the app closes are kept in app-private `files/kept_edits` until saved, left or removed by the person (F776). Never for the unlocked copy of a password-protected PDF: neither the copy, its text nor its password outlives the app. Pages of such a PDF added to Images to PDF stay in the cache too, and that work is not kept (F787). While a locked folder is closed, a file named after one of its scans is shown without its name (F793). Left out of cloud backup and phone transfer. |
| File pictures | The small first-page pictures of PDFs in "On this phone" and of opened PDFs are kept between starts in app-private `cache/file_thumbs` (owner's decision 2026-12-24, F798), so lists fill at once. File names there are hashes, at most 24 MB. Only for files the app reads in place (a `content://` link or a file in shared storage): never for a file inside the app's own folders, so never for the unlocked copy of a protected PDF or a tool's result; a PDF that needs a password has no picture at all. Removed with "Clear list", when a file is taken off the list, and by Android's Clear cache. Not in backups. |
| Copies on the phone | Off until the person chooses "In the app and on my phone" (asked once on Home after two scans, or Settings > Scanning; owner's request of 2027-01-01, F1021). Then new scans and tool results also go to Download/ScanAnyTime through MediaStore (Android 10+, no new permission). Never from a locked folder, never a result of a PDF opened with a password; nothing when the list of locked folders cannot be read. Other apps with file access can read that folder, and uninstalling leaves it. |
| Clipboard | Written only on a tap on Copy (F1020); nothing is read from it or put on it by itself. |
| App lock and locked folders | Biometric or device credential. They are **screen locks, not encryption**, and the app says so (S14). |
| PDF passwords | Used in memory to protect or open a file; never logged, never stored. AES-256, with an AES-128 fallback (S10). |
| Redaction | Must remove content, not cover it. Known limit: "Edit PDF text" can leave old words under a white box in nested drawings, and the result screen says so (S6). |
| Backups | Local only, user-started or scheduled to a place the user picks; no cloud backup. Device-to-device transfer rules are in `res/xml/data_extraction_rules.xml`. |
| Sharing files | Through a non-exported file provider with per-link grants (S17). |
| Crash reports | Local, redacted, sent only if the user chooses to share them (R22). |
| Third-party code | Listed in `THIRD_PARTY_NOTICES.md` and the in-app licences screen. No analytics, ads or tracking libraries. |

Accepted risks for 1.0 are listed with reasons in `docs/security/THREAT_MODEL.md` section 3. Do not "fix" one silently: changing it
is a security-sensitive change (see below).

## Rules for anyone changing the code (people and AI agents)

1. **No new network use.** No uploads, analytics, tracking, ads, accounts, remote config or cloud OCR. Do not add
   network calls behind the existing INTERNET permission.
2. **No new permission** without the owner's agreement, a line here, and an update to
   `docs/playstore-release/PLAYSTORE_PERMISSIONS_AUDIT.md` and the Play declarations.
3. **Never log or store** passwords, document text, file contents, or full file paths of user documents.
4. **Secrets never enter the repository or the chat:** signing keys, keystores, `local.properties`, the local Gradle
   mirror script, API tokens.
5. **Security-sensitive changes are documented before they are made** (in `AUDIT_FINDINGS.md` and `docs/security/THREAT_MODEL.md`):
   anything touching redaction, PDF passwords, app lock, locked folders, backup and restore, the file provider,
   exported activities or intent handling, and the manifest.
6. **Never weaken to make a test pass:** no disabling of lock checks, certificate or cleartext rules, or R8 rules.
7. **New dependency or model file:** licence checked, source and SHA-256 recorded in `docs/UPSTREAM_PROVENANCE.md`,
   added to the notices. Downloads from the internet are untrusted: never run their scripts unread.
8. **Files from outside the app** (imported PDFs, images, backups) are untrusted input: errors become messages, never
   crashes; no path from inside an archive is trusted (zip-slip); size limits apply.
9. **Before each release** run the checklist in `docs/security/THREAT_MODEL.md` section 4.
10. **Signature checks never over-claim** (P3-4, F537). The PDF signature check says a signature is intact only when
    the signed bytes verify against the signature and cover the whole file; anything else is "changed after signing",
    "broken" or "not supported". It never says a signer is trusted or not revoked: certificate trust (UIDAI, India's
    CCA roots) and revocation are shown as **not checked** until they are built and reviewed. It makes no network call,
    stores nothing, never logs the document's password or contents, and claims no link with UIDAI or any government.

## Reporting a problem

Testers and users: use "Send feedback" in the app, or the support contact on the Play listing. Do not post a
security problem in a public review. The owner decides the fix and its priority; security bugs are P0 or P1 and jump
the queue.

## Owed before production

- Phone checks of the lock, redaction and backup paths (rows in `AUDIT_FINDINGS.md`; AS-9 in `docs/agents/ANDROID_STUDIO_TASKS.md`).
- The repository made private.
- The final privacy policy published at a public address (only `docs/release/PRIVACY_POLICY_TEMPLATE.md` exists today).
