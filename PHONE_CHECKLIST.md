# Phone checklist: R2, R113, R144 and T52c

Written 2026-12-04 by the T6 session. These checks could not be done in the cloud: there is no phone or working emulator
there. Use a **release build**, not debug. **The same checks are in `PHONE_PASS.md`, which is the runbook to follow and
where results are recorded:** baseline profile S01b, section 1 in S40, section 2 in S51, section 3 in S28b, section 4 in
S67. This file is the same list on one page, for ticking off.

## Before you start

- [ ] Build and install the release build on the OnePlus.
- [ ] While the phone is connected, record the measured baseline profile:
  `./gradlew :app:generateReleaseBaselineProfile -Pscanpro.allowMissingPolicy=true`
  (the bundle still ships the hand-written rules; the cloud emulator attempt failed, see F361).

## 1. The release build opens every tool (R2)

- [ ] Open every PDF tool once: none crashes or closes straight away. The R8 keep rules were checked against the
  mapping only (F330), never on a phone.
- [ ] In particular: text recognition (OCR), the QR scanner, Translate, and one PDF tool that uses fonts (Edit PDF text
  or Fill forms).

## 2. Editors changed by the tools audit (R113, `PHONE_PASS.md` S51)

**Redact text**
- [ ] Redact "Ann" in a document that also says "Annual": with Whole words on, only "Ann" is blacked out.
- [ ] Turn Whole words off: "Annual" is now included too.
- [ ] The row of matched pages scrolls, and each page shows its black boxes.

**Redact areas**
- [ ] Draw a box, then press Back: it asks "Discard your boxes?".
- [ ] Keep editing keeps the box.
- [ ] Pinch-zoom about your fingers, up to 5×; pan with two fingers.
- [ ] At about 3×, draw a box over small (8 pt) text: in the saved copy the black box covers it exactly.

**Straighten pages**
- [ ] Change a page's choice, then press Back: it asks first.
- [ ] Open it again and press Back without changing anything: it just closes.

**Annotate**
- [ ] Pinch-zoom at a corner of the page: that corner stays under your fingers.

**Sign PDF**
- [ ] Drag a signature to each edge and each corner: it stays whole on the page.
- [ ] Save and open the copy: nothing is cut off.

## 3. Scanning and review (R144, plus T52c / F363)

**Enhance switch**
- [ ] In Settings › Scanning, turn "Enhance photos automatically" off.
- [ ] Scan a page and move a slider in the review: the Enhance switch stays off and the saved page is not enhanced.
- [ ] Turn Enhance on for one page only: only that page changes.
- [ ] Choose the Original filter: the switch is greyed out, with the note "Original always shows the photo as taken".
- [ ] Choose another filter: the switch works again, its setting kept.

**Large text**
- [ ] Set the phone's font size to the largest. On Original, the note sits inside the Enhance row, not cut off or
  overlapping, both in the review and in the Document screen's page sheet.

**Document screen page sheet**
- [ ] Toggle Enhance: the page redraws.
- [ ] Open Clean-up and press Apply: the Enhance switch keeps its setting.

**Speed**
- [ ] Swipe to the next review page and back: the filter strip appears at once on return.
- [ ] If possible, time the filter strip and the finished-page preview with Perfetto against a build from before T52
  (expected faster, never measured).

**Phone without Google Play services** (or with Play services disabled)
- [ ] The scanner shows no Google ML Kit scanner buttons: none in the camera, the overflow menu or the camera
  permission screen.
- [ ] If the camera fails to open or stops, the message says "Try again, or import photos instead." and does not
  mention ML Kit.

## 4. Android 17 and large screens (R2, `PHONE_PASS.md` S67)

Needs a device on Android 17; mark `BLOCKED (no device)` in `PHONE_PASS.md` if none is available.

- [ ] On a tablet or foldable: the camera and the editors work in portrait and landscape; nothing is cut off or locked
  to one orientation.
- [ ] Start a long job (a big merge or compress): the "Working…" notification stays up while it runs, and the job
  survives leaving the app.
- [ ] Predictive back: on every full-screen editor the back-swipe preview shows and Back goes to the right place.
- [ ] Notifications arrive and their buttons work.
- [ ] App lock works when you leave the app and come back.
