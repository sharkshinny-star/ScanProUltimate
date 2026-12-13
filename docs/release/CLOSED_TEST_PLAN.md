# Closed test plan (draft; the owner runs it)

Source: `docs/planning/NUMBER_ONE_PLAN.md` section 11, step 3. Nothing here is uploaded or sent; the owner picks the testers and
opens the track.

## Play's rule
A new personal developer account needs a closed test with **at least 12 testers opted in for 14 continuous days**
before it can apply for production access. Recruit **16-20** so drop-outs do not reset the count. The 14 days run in
parallel with phase 2 work. Start only after the release candidate and internal track pass (steps 1 and 2: 0 crashes,
0 ANRs, no unexplained accessibility or security warning).

## Tester list (fill in names; one person can fill several rows)
| # | Slot | Android | Language tested | Notes |
|---|---|---|---|---|
| 1-2 | Samsung Galaxy A series | 13-15 | English, Hindi | One-handed use |
| 3-4 | Xiaomi / Redmi (MIUI or HyperOS) | 10/11 and 13-15 | Hindi, Tamil | Aggressive battery and permission prompts |
| 5-6 | Realme / OPPO (ColorOS) | 13-15 | Telugu, Kannada | |
| 7-8 | Vivo (Funtouch / OriginOS) | 10/11 and 13-15 | Malayalam, Hindi | |
| 9 | Motorola | 13-15 | English | Near-stock Android |
| 10 | Pixel | 16+ | English | Newest Android; edge-to-edge |
| 11 | Any maker | 16+ | Kannada | |
| 12 | **A 3-4 GB RAM phone** (any maker) | 10/11 | any | Low-memory behaviour, large PDFs |
| 13-16 | Spares, any of the above | mixed | Tamil, Telugu, Malayalam, Kannada | Cover every language at least twice |

Coverage check before opening: all six makers; Android 10/11, 13-15 and 16+ each at least twice; each of Hindi, Kannada,
Malayalam, Tamil and Telugu at least twice; one 3-4 GB phone. Testers need a Google account email for the Play track
list; do not collect anything else.

## One-page tester guide (send as text; translate with a native reader)
**Thank you for testing Document Scanner-PDF Converter.** It scans paper to PDF on your phone. No account, no ads. About 15 minutes, then use it
normally for 14 days.
1. Accept the invitation, install from the Play link, and **stay opted in for 14 days**. Please do not leave early.
2. Open the app. Use your own language in the phone's settings or in the app.
3. Scan three different pages (a printed page, a receipt, a handwritten note) in a normal room and in dim light.
4. Try two PDF tools (for example merge two scans, compress one). Search for a word inside a scan.
5. Close and reopen the app. Check your scans are still there.
6. Note anything slow, confusing, cut off, in the wrong language, or that crashes. A screenshot helps; **hide anything private**.
7. Send feedback by email (template below). One email after day 3 and one after day 14 is plenty.

## Feedback email template (plain email; no tracking, no form, no analytics)
> Subject: Document Scanner-PDF Converter test feedback
> Phone (maker and model): ... Android version: ... Language used: ...
> What I did: ...
> What worked well: ...
> What went wrong or confused me (screen and steps): ...
> Did it crash or freeze? yes / no. When: ...
> Pages scanned: ... Scan quality 1-5: ...  Would I keep using it? yes / no, why: ...
> I may be quoted without my name: yes / no

## Tester photos for the real set (optional, with written consent)
The 60 tester photos in the exit test grow the real photo set (`docs/testing/REAL_PHOTO_SET.md`). Rules:
- Only if the tester says yes in writing (an email reply is enough) to: which photos, that the photos are used only to
  tune Document Scanner-PDF Converter's page detection and filters, that they may be deleted on request, and that no name is kept.
- Photos must be of pages the tester owns, with no personal data visible (no ID numbers, faces, addresses, bank details).
  Testers should use sample or blanked pages.
- Photos arrive by email or a private link they choose; the owner moves them to `~/ScanProRealPhotos` (as the real-set
  process does), strips names and EXIF location, and records only a consent reference. **Photos and consent emails are
  never committed to the repository.**
- A tester who says no loses nothing; their feedback is still used.

## Exit figures (NUMBER_ONE_PLAN section 11, step 3)
- Android vitals: crash rate **under 0.5%** and ANR rate **under 0.2%** over the test.
- **60 tester photos** added to the real set (with consent as above).
- **5 first-run sessions watched** (in person or on a video call), one per language ideally.
- 12+ testers opted in for 14 continuous days; the coverage check above holds.
Then apply for production (staged 5%, 10%, 25%, 50%, 100%, at least 3 days each; halt if crash-free users fall under 99.5%
or new-review rating under 4.3). Nothing is claimed as passed until the figures are recorded in `BUILD_AND_TEST.md`.
