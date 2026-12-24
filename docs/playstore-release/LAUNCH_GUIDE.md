# ScanAnyTime launch guide

24 December 2026. Written for the owner: every step left before the Play release, with the text to paste.

The project configuration, R8 rules, Play manifest stripping (`MANAGE_EXTERNAL_STORAGE` removed by default), privacy policy HTML, and tests are ready; the steps below require your signing key, hosting confirmation, physical phone smoke-test, and Play Console. Work through them in order and tick each one off.

## Where things stand

Done in the project (branch `claude/awesome-clarke-ussjo3`):

- Privacy policy in `docs/privacy-policy/index.html` (version 2.4; three gaps marked `[OWNER TO CONFIRM]` are left for you) and `scanpro.privacyPolicyUrl` set in `gradle.properties`.
- Script that creates the upload key (`scripts/setup-upload-key.sh`).
- `gradle.properties` defaults `scanpro.allFilesAccess=false` (F294) so every Play bundle omits `MANAGE_EXTERNAL_STORAGE` automatically.
- LiteRT 2.3.0 JNI/wrapper keep rules added to `app/proguard-rules.pro` and third-party notices updated in `THIRD_PARTY_NOTICES.md` (F294).
- Store listing text, app icon, feature graphic and six screenshots.
- Native speaker review of Hindi, Tamil, Telugu, Kannada and Malayalam strings completed (F253).
- Tests, lint and an unsigned release build pass; the newest numbers are at the top of `BUILD_AND_TEST.md`.

Left for you, in order:

- [x] Host `docs/privacy-policy/index.html` on GitHub Pages: live at `https://sharkshinny-star.github.io/scanpro-privacy/`, verified 2026-12-04 (HTTP 200, same bytes as the repo copy at `0a4db48`). Upload the file again whenever it changes
- [ ] Run `scripts/setup-upload-key.sh` and build the signed bundle (`./gradlew :app:bundleRelease`)
- [ ] Upload the bundle to internal testing and install it on your phone
- [ ] Do the phone pass (including the `R95` TalkBack/security checks, S69; the learned page finder is off for 1.0, R106, so there is no LiteRT GPU/CPU check) and report anything that fails
- [ ] Record the foreground service video and capture one real camera screenshot
- [ ] Fill the three gaps in the privacy page and upload it again (the live copy is older than the one here)
- [ ] Fill in the Play Console forms
- [ ] Enter the store listing text and upload the graphics
- [ ] Confirm version code 8 is higher than anything uploaded before
- [ ] Run a closed test (12 testers, 14 days): **required**, the owner confirmed on 2026-12-04 that the account is a new personal one. Steps and a message for testers: section 3a
- [ ] Submit for production and wait for Google's review

## 1. Privacy policy

The page is `docs/privacy-policy/index.html`. It will live at `https://sharkshinny-star.github.io/scanpro-privacy/`.

| Field | Value |
| --- | --- |
| Version | 2.3 of 24 December 2026 |
| Developer name | `SharkShinny`; **three gaps are left for you**: legal name and postal address (twice), and the grievance officer |
| Contact | sharkshinny@gmail.com |
| Children | Not directed at children under 13 |
| File access | The Google Play version does not ask for access to all files |

Steps (skip any already done):

1. On GitHub, create a **public** repository named exactly `scanpro-privacy` and upload `docs/privacy-policy/index.html` to it as `index.html`.
2. In that repository open Settings > Pages, choose "Deploy from a branch", pick `main` and `/ (root)`, and save.
3. Open `https://sharkshinny-star.github.io/scanpro-privacy/` in a browser to confirm it returns HTTP 200.
4. Paste the address into Play Console as the privacy policy URL.

## 2. Keystore and signed bundle

Run these on your Mac, in the project folder. Never share the key file or its password, and never paste them into a chat.

If ScanAnyTime was ever uploaded to Play before, do not make a new key: pass the old key file's path to the script instead.

Get the latest project files:

```bash
git pull
```

Create the key (it asks for your name and a password of 12 or more characters):

```bash
bash scripts/setup-upload-key.sh
```

Or, with a key you already have:

```bash
bash scripts/setup-upload-key.sh /path/to/your-existing-key.jks
```

Build the signed bundle for Play:

```bash
JAVA_HOME="/Applications/Android Studio Preview 2.app/Contents/jbr/Contents/Home" ./gradlew :app:bundleRelease -Pscanpro.allFilesAccess=false -Pscanpro.privacyPolicyUrl=https://sharkshinny-star.github.io/scanpro-privacy/
```

If that folder does not exist, use the Android Studio folder that contains `Contents/jbr/Contents/Home/bin/java`, here and in the check below.

A good build ends with the line "Play bundle check: app-release.aab does not declare MANAGE_EXTERNAL_STORAGE".

Check that it is signed (it should print your name and a certificate, not "Not a signed jar file"):

```bash
"/Applications/Android Studio Preview 2.app/Contents/jbr/Contents/Home/bin/keytool" -printcert -jarfile app/build/outputs/bundle/release/app-release.aab
```

Afterwards, save the password in a password manager and copy `~/scanpro-keys/scanpro-upload.jks` to a second safe place.

The bundle to upload is `app/build/outputs/bundle/release/app-release.aab`.

## 3. Upload to internal testing

Internal testing has no Google review, so the build is on your phone within minutes. Menu names may differ slightly in Play Console.

1. Open play.google.com/console and select ScanAnyTime. If it is not there, choose Create app: name it, pick App and Free. The package name is `com.scanpro.android`.
2. Go to Testing > Internal testing.
3. On the Testers tab, create an email list with the Google account on your phone, tick it and save.
4. On the Releases tab, choose Create new release.
5. Accept Play App Signing if asked, keeping the default where Google manages the app signing key.
6. Upload `app-release.aab` and wait for it to process.
7. Paste the release notes (section 6 of this guide).
8. Choose Next, then Save and publish.
9. On the Testers tab, copy the "Join on the web" link, open it on your phone, accept, and install from the Play Store.

What to watch for:

- Warnings are usually fine; errors are not. Send the exact text of any error.
- If Play asks for an "All files access" declaration, stop: the wrong bundle was uploaded.
- "Signed with the wrong key" means an earlier upload used a different key.
- Version code is 8 (`app/build.gradle.kts`). Play rejects a version code it has seen before: raise it by one for every new upload.

## 3a. Closed test (required: new personal account)

Google counts 14 days in a row with at least 12 testers opted in, and a tester who leaves early does not count. The
clock starts only when the twelfth tester has opted in, so start as soon as the internal build opens on your phone.

1. Testing > Closed testing > Create track (or use the default "Alpha" track).
2. Testers tab: create an email list with the testers' Google account addresses. Invite 15 to 20 people so that a few
   dropping out does not stop the count.
3. Releases tab: promote the internal-testing release (same version code) and send it for review. Closed testing is
   reviewed by Google, unlike internal testing, so the store listing, privacy policy link, Data safety form and the
   foreground service declaration must be filled in first.
4. When the review passes, copy the "Join on the web" link from the Testers tab and send it with the message below.
5. Check the Dashboard for the tester count and the day count. Updates to the closed test do not restart the clock.
6. After 14 days: Dashboard > Apply for production, and answer Google's questions about the test (who tested, what
   they reported, what was changed). Keep the testers' reports for this.

Phones to cover (`docs/release/RELEASE_PLAN.md` phase 3): Samsung A-series, Xiaomi/Redmi/POCO, Realme/OPPO, Vivo, Motorola, Pixel,
one phone with 3–4 GB of RAM, one on Android 10 or 11, one on Android 16 or later, one tablet or foldable.

Message for testers (fill in the link):

> Hi, I am testing my document scanner app, ScanAnyTime, before it goes on Google Play, and Google asks for 12 testers
> for 14 days. Could you help?
>
> 1. Open this link on your Android phone, signed in with the Google account I added: [link]
> 2. Tap "Become a tester", then install ScanAnyTime from the Play Store.
> 3. Please keep it installed and stay in the test for at least 14 days: leaving early means your test does not count.
> 4. In the first two days, scan a letter or a receipt, save it as a PDF and share it, then try one PDF tool
>    (merge, compress or sign).
> 5. If anything crashes, looks wrong or is confusing, send me your phone model, what you did and a screenshot.
>
> The app works offline and has no account or sign-in. Thank you!

## 4. Phone pass

About 40 minutes on the build installed from internal testing. Uninstall any older copy first so you see the first-run screens.

First run

- [ ] 1: Welcome screens appear and you can pick a language
- [ ] 2: The permission page asks for the camera only; nothing asks for access to all files
- [ ] 3: "Not now" still lets you into the app

Scanning

- [ ] 4: Scan a real page on a desk: the outline finds the page and the crop is straight
- [ ] 5: Scan three pages in one go, reorder them, retake one, save
- [ ] 6: After the first "Scan saved" sheet closes, the app asks once about notifications (Android 13 and later)
- [ ] 7: Try each filter; the text stays readable
- [ ] 8: Open the saved document and search for a word that is on the page

Translation and location (translation is delivered by Google Play, so only a build installed from Play can show it)

- [ ] 9: Online, open a scan with text, then Text > Translate: the translation part and a language pack download, and the translation appears. Close and reopen the app: text recognition and QR scanning still work
- [ ] 10: Create QR code > Location > Use my current location: Android asks for location only then. Tap Deny: you can still type the coordinates

PDF tools (use a PDF from your Downloads)

- [ ] 11: Merge two PDFs
- [ ] 12: Compress one and open the result
- [ ] 13: Protect one with a password, then open it in another PDF app
- [ ] 14: Redact a word, then search for it in the result in another PDF app; it must not be found
- [ ] 15: Sign a PDF and share the result to another app

Files tab

- [ ] 16: It shows a storage overview and no "allow access" card
- [ ] 17: Importing a file through the picker works

Safety

- [ ] 18: Turn on the app lock, leave, come back: it asks for your fingerprint or screen lock
- [ ] 19: Back up all documents with a password, delete one, restore the backup: it comes back
- [ ] 20: Delete a document and restore it from the Recycle bin

Robustness

- [ ] 21: In aeroplane mode, scanning and text recognition still work
- [ ] 22: Rotate the phone during a scan and on the document screen: nothing is lost
- [ ] 23: Settings > privacy policy link opens your hosted page

Blockers (do not publish until fixed): any crash or freeze, any lost scan or document, a redacted word that can still
be found, a backup that does not restore, any prompt for all-files access. Cosmetic issues can wait for an update.

For anything that fails, note the step number, what you saw, and a screenshot.

## 5. Play Console form answers

All are under Policy and programmes > App content. Question wording may differ slightly. Answers marked "your call"
need your judgement. The full version with notes is `PLAYSTORE_DECLARATIONS.md`.

| Form | Answer |
| --- | --- |
| Privacy policy | `https://sharkshinny-star.github.io/scanpro-privacy/` |
| Ads | No, my app does not contain ads |
| App access | All functionality is available without special access |
| Content rating | Category Utility / Productivity; answer No to every question |
| Target audience | 18 and over only; does not appeal to children (decided 2026-12-11; the simplest answer under India's DPDP Act, where under 18 is a child) |
| Advertising ID | No, my app does not use an advertising ID |
| Financial features | My app doesn't provide any financial features (your call) |
| Health apps | My app doesn't provide any health features (your call) |
| News, Government, COVID-19, Generative AI | No to each |
| Account deletion | Not applicable: there are no accounts |
| Trader status | Trader if you publish as a business, Non-trader if as a private individual (your call, a legal one) |

On financial features: the app only makes a QR code for a UPI ID and hands scanned payment codes to a payment app you
choose. If a reviewer disagrees, the nearest category is "Mobile payments and digital wallets". A trader's address and
phone number become public on the listing from 1 March 2027.

### Data safety

A form was submitted on 8 November. Open it and change it to this (last checked against the code on 2026-12-24).

| Question | Answer |
| --- | --- |
| Does the app collect or share user data? | Yes (through Google's ML Kit library) |
| Is all data encrypted in transit? | Yes |
| Can users request deletion? | No: there is no account and you hold nothing (your call) |
| App info and performance > Diagnostics | Collected **and** shared (with Google, through ML Kit), required, purpose: Analytics |
| App info and performance > Other app performance data | Same answers |
| Device or other IDs | Same answers |
| Photos, videos, files and docs | Not collected (processed on the phone only) |
| Location | Not collected. The app asks for it only when "Use my current location" is tapped in Create QR code, uses it on the phone and never sends it; it is kept only in the encrypted QR history on the phone if the user shares, saves or copies the code (history can be turned off or cleared); Play counts only data that leaves the phone |
| Personal info, financial info, contacts, messages, audio, health | Not collected |
| Crash logs | Not collected (your call; the cautious alternative is "collected, optional") |

### Foreground service (data sync)

Use case: Data sync > Local processing > Other.

Description:

```text
When the user starts a long task on their own document (for example saving or importing scanned pages, compressing or merging PDFs, recognising the text of a multi-page scan, or exporting), ScanAnyTime keeps it running if they switch to another app and shows a notification with the task's progress. It is also used for the encrypted automatic backup, if the user has switched that on. The work is done on the phone; nothing is uploaded.
```

Impact if deferred:

```text
The task the user just started would not finish until they come back; a half-written output file could be lost.
```

Impact if interrupted:

```text
The output file would be incomplete and the user would have to start again.
```

This form also needs the video in section 8.

## 6. Store listing

Enter these under Grow > Store presence > Main store listing. The source is `store/listing/en-GB/` (the same three texts are
there in Hindi, Kannada, Malayalam, Tamil and Telugu; claims are checked in `store/LISTING_KIT.md`). Before
publishing, check on your phone that the description's claims hold (recognition languages, widget, Quick Settings tile,
translation); none has been confirmed on a device.

App name (30 of 30 characters):

```text
Document Scanner - ScanAnyTime
```

Short description (71 of 80 characters):

```text
Scan documents, edit, merge, convert, compress and sign PDFs with ease.
```

Full description (1717 of 4,000 characters):

```text
PDF scanner and PDF tools in one app. Scan documents, edit, merge, convert, compress and sign PDFs with ease. No account, no ads, and your documents stay on your phone.

ScanAnyTime finds the edges of a page, straightens it, cleans it up and saves it as a PDF. Scan anything, anytime: one app for all your PDF needs. Scanning, text recognition and the PDF tools run on the phone itself.

WHAT YOU GET, ALL FREE
• Document scanner with a live page outline and automatic capture when the page is steady, or crop by hand
• Scan to PDF in modes for documents, whiteboards, receipts, ID cards, books and QR codes
• Image to PDF: turn photos and pictures into a PDF
• Filters that tidy shadows and colour before you save
• OCR scanner: text recognition for searchable PDFs, so you can search inside your scans (Latin and Devanagari scripts, including Hindi)
• Edit PDF: change the words, tables and pictures in a PDF
• More than 40 PDF tools: merge PDF, split PDF, compress PDF, convert, password-protect, add your signature, annotate, fill forms, redact and more
• A PDF reader to view and search the PDFs you open
• Folders, tags, favourites, full-text search and a recycle bin
• Locked folders that open with your fingerprint or face
• An encrypted backup file that you keep, in a place you choose
• A home-screen widget and quick tile for fast scanning
• No watermark, no subscription

IN YOUR LANGUAGE
The app is available in English, Hindi, Kannada, Malayalam, Tamil and Telugu.

PRIVATE BY DESIGN
There is no sign-up, no ads and no server of ours. Your documents stay on your phone. Google's ML Kit components, used for text recognition and the scanner, may send diagnostic data to Google, never your images or text.
```

Release notes for version 4.2.0 (250 of 500 characters):

```text
• Edit PDF: change words, tables and pictures, also on scanned pages
• New PDF viewer with Share, Mark up, Sign and Edit at the bottom
• Better page finding, also for open books
• Clearer dark mode
• Works offline, with app lock and encrypted backups
```

| Field | Value |
| --- | --- |
| App or game | App |
| Category | Productivity |
| Contact email | sharkshinny@gmail.com |
| Privacy policy | `https://sharkshinny-star.github.io/scanpro-privacy/` |
| Listing language | English first; the five Indian-language texts are in `store/listing/` and do not yet name Edit PDF |

## 7. Graphics and screenshots

All files are in `docs/playstore-release/assets/`. Upload them under Grow > Store presence > Main store listing > Graphics.

| Asset | File | Size |
| --- | --- | --- |
| App icon | `play-icon-512.png` | 512 × 512 |
| Feature graphic | `play-feature-graphic-1024x500.png` | 1024 × 500 |
| Screenshot 1 | `screenshots/01-review.png`: Straighten and clean every page | 1080 × 1920 |
| Screenshot 2 | `screenshots/02-files.png`: Keep every scan organised | 1080 × 1920 |
| Screenshot 3 | `screenshots/03-pdf-tools.png`: A full PDF toolkit on your phone | 1080 × 1920 |
| Screenshot 4 | `screenshots/04-document.png`: Crop, sign and share a page | 1080 × 1920 |
| Screenshot 5 | `screenshots/05-search.png`: Find the words inside your scans | 1080 × 1920 |
| Screenshot 6 | `screenshots/06-app-lock.png`: Lock the app with your fingerprint | 1080 × 1920 |

The six screenshots (24 December 2026) are the app's real screens rendered from its code with sample documents, not photos of a
phone. `store/brand/build_screenshots.py` makes them again after a redesign.
The one missing is the camera scanning a page, which only a real phone can capture. Play allows eight, so take that one
yourself and put it first.

If you retake screenshots on your phone:

- Use the release build, light theme, English, portrait.
- Use only sample documents: no real ID cards, bank letters, UPI IDs, names or addresses.
- Tidy the status bar: full battery, no notification icons.
- The long side may be at most twice the short side, so crop a little off the top or bottom.
- No claims such as "best" or "#1", and no other apps' logos.

## 8. Foreground service video

One continuous screen recording, 30 to 60 seconds, no voice-over. Use the release build and a PDF of 50 pages or more,
so the task runs for at least 10 seconds. Clear your notifications and turn on Do Not Disturb first.

| Time | What you do | What the reviewer sees |
| --- | --- | --- |
| 0:00 | Open ScanAnyTime from the home screen | The app launching |
| 0:05 | Tap Tools, then Compress PDF | The feature that needs the background service |
| 0:10 | Pick the large PDF | The file name and page count |
| 0:15 | Tap Compress | The progress indicator starting |
| 0:18 | Press Home straight away | The app leaving the screen while the task runs |
| 0:20 | Pull down the notification shade, pause 3 seconds | ScanAnyTime's notification with the task's progress |
| 0:28 | Wait until the progress moves or completes | The work continuing in the background |
| 0:40 | Tap the notification or reopen ScanAnyTime | The result screen with size before and after |
| 0:50 | Stop recording | |

Then trim anything personal, upload to YouTube as **Unlisted** (not Private), and paste the link into the foreground
service form.

On a dry run, check two things that were not verified: the notification shows progress while the app is in the
background, and returning to the app lands on the result screen.

## 9. Not verified, and what can wait

Not verified:

- The keystore script has not been run on macOS, and no signed build exists yet.
- None of the recent features, including the build without all-files access, has been seen on a phone.
- The store screenshots and graphics are awaiting your approval.

What the Play version does differently: on Android 11 and newer it has no "Files on this phone" list, so people open
files through the normal picker. Android 10 and older keep the list. The declaration draft is kept in
`docs/release/PLAY_ALL_FILES_ACCESS.md` in case you want the feature back in a later update.

Can wait until after launch:

- A native speaker's read of the Hindi, Tamil, Telugu, Kannada and Malayalam text.
- The stashed storage-permission change and the stray `widget_scan.xml` edit on your Mac.
- Tablet screenshots.

More detail is in the project: `REMAINING_WORK.md` and the other files in `docs/playstore-release/`.
