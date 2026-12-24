# Number one plan

Written 2026-12-04 by the T55 review session at the owner's request, as a one-off brainstorm. It is advice to the
coordinator and the owner, not a record of work done. It builds on `docs/planning/ROADMAP.md` §0 (pillars and targets),
`docs/planning/FEATURE_MATRIX.md` (gaps R147 to R156), `docs/release/RELEASE_PLAN.md` (Definition of ready) and `docs/planning/UX_PLAN.md`; where it gives a
different order from those files, the reason is stated. Nothing here was measured: every target is something to
measure, and no item counts as done on a cloud agent's word.

Project rules hold throughout: offline-first, no accounts, ads or tracking, British English, nothing copied from other
apps (their features are described from public sources and built from scratch).

## The argument in one page

1. **"Number 1" is decided after launch, by users.** Ratings, retention and vitals do not exist until real people use
   the app. The fastest route to number 1 is therefore a small, very reliable 1.0 in a closed test soon, then a steady
   run of measured improvements, not a long private build-up of features nobody outside has tried.
2. **The bottleneck is evidence, not ideas.** One phone, no CI run for days, a real-photo set that does not exist yet,
   and dozens of "device check open" rows. Every hour spent on measurement (real photos, a phone pass, Play's
   pre-launch report, a macrobenchmark) is worth more than an hour on a new feature, because it tells every later
   hour where to go.
3. **Win where the leaders cannot follow.** Fully offline, no account, free tools, and Indian languages. Adobe and
   Google will not ship an offline Kannada, Malayalam, Tamil and Telugu OCR without an account; that is ScanPro's
   one clear, defensible lead. Matching them on detection and quality is the entry ticket, not the differentiator.
4. **Do less, better.** The app already has 45+ tools. Each extra tool adds test surface and translation work and does
   little for a rating. The scan path (open, shoot, look, save, share) is what a review is written about.

Phases used below:

- **Phase 1, "prove it":** up to and including the closed test. Measurement, stability, the core scan path. No new
  features except those already in flight.
- **Phase 2, "lead on quality":** production launch and the first three updates. The quality gaps and the Indic OCR.
- **Phase 3, "stay ahead":** growth, more languages, the long tail.

Value H/M/L is the effect on ratings and retention; size S/M/L is cloud work plus its phone check, as in
`docs/planning/FEATURE_MATRIX.md`.

## 1. Capture and detection

| Item | Value | Size | Depends on | Target | Phase |
|---|---|---|---|---|---|
| Real-photo set of 100+ (owner 40, testers 60), labelled, never committed | H | S | T75, T76, the closed test | Set exists; bench runs on it in under 5 minutes | 1 |
| Classical finder tuned on the real set only | H | M | the set | Page found ≥ 95%, corners under 2% on ≥ 90% (ready), then 98% / 95% (pillar) | 1 → 2 |
| Learned finder v2 (T82), on only if it beats the classical finder on the real set with no row worse | M | L | the set, R106 | Wins on the hard scenes, median time under 60 ms on a 3-4 GB phone, model under 2 MB | 2 |
| Auto-capture that never fires on a moving page and fires within 1 s of a steady one | H | S | F372, a phone | 0 moving captures in 50 tries; median wait under 1 s | 1 |
| Best-frame pick (R149) | M | M | F370 | Blurred saved pages under 2% in the phone pass | 2 |
| Hands-free page turn (R151) | M | M | steady auto-capture | 20-page book in under 90 s without touching the phone | 2 |
| Book spread split and curved-page flattening (T78, R148) | H | L | real book photos | Text lines straight within 1% of page height on 9 of 10 book photos | 2 |
| Duplicate-page warning (R153) | L | S | none | Warns on a repeated page, never on two different forms of the same layout | 3 |

Order note: the learned finder is in flight now, but it cannot be judged before the real set exists. Finish the set
first; until then T82 should only build and bench, not ship.

## 2. Image quality

| Item | Value | Size | Depends on | Target | Phase |
|---|---|---|---|---|---|
| Blind A/B sheet: the same 30 photos through ScanPro and one leading app, shuffled, judged by the owner and 4 others | H | S | the real set | ScanPro's default preferred 7 times in 10 | 1 (first sheet), then each release |
| Default look per scene: "no filter makes text harder to read than the photo" as a bench rule | H | M | F371, the bench | 0 scenes where a filter lowers text contrast or OCR accuracy | 1 |
| Stain, finger and thumb removal (R147) | H | M | classical first; a learned mask later | Finger gone on 9 of 10 edge-held pages, no text removed | 2 |
| Glare and bleed-through (R150) | M | M | F370 glare detection | Glare spot readable or the user told to tilt; show-through invisible at normal zoom | 2 |
| Memory ceiling for every full-size step | H | S | F365 pattern | No imaging step holds more than 64 MB above the page; a test like `EnhanceMemoryTest` per step | 1 |
| Colour fidelity for photos and coloured paper | M | S | F371 | Lab ΔE under 6 on the bench patches | 2 |

## 3. OCR and on-device intelligence

| Item | Value | Size | Depends on | Target | Phase |
|---|---|---|---|---|---|
| Offline OCR for Tamil, Telugu, Kannada and Malayalam (T86) | H | L | an Apache-licensed engine, models delivered on demand so the base stays small | Character error rate under 8% on a printed-text set per script; under 10 MB per language; 3 s or less per page | 2 |
| A text set per script (50 printed pages each, typed truth) | H | M | native readers | Exists for all 6 app languages; error rate reported each release | 1 (Latin, Hindi), 2 (the four) |
| Search that finds text in every scan, including Indic scripts | H | S | F265 | A word typed in any of the 6 languages finds its page | 1 |
| Smart titles, receipts, ID and form fields | M | M | OCR quality | Title right on 8 of 10 documents; never a wrong value filled without the user seeing it | 2 |
| Read aloud (R154) | L | S | Android TextToSpeech, offline voices only | Works with the network off | 3 |
| Bengali, Marathi (Devanagari, already recognised), Gujarati OCR | M | M | the same engine | Same error-rate target | 3 |

Risk to manage: an OCR engine is native code and models. Keep it in its own on-demand module, with the same 16 KB
alignment and R8 checks as the rest, and say in the privacy policy exactly what is downloaded and from where.

## 4. PDF tools

| Item | Value | Size | Depends on | Target | Phase |
|---|---|---|---|---|---|
| Every tool passes its phone step (S40) on the release build | H | M | the Mac agent | 45 of 45 pass, each with a hostile file (locked, 500 pages, 200 MB, broken) | 1 |
| Tool freeze: no new tool until the above is done | H | none | owner's decision | 0 new tools in phase 1 | 1 |
| The 10 most-used tools get a second pass for speed and clarity (merge, split, compress, sign, protect, organise, images to PDF, redact, fill, OCR) | M | M | usage is not tracked, so "most used" comes from the closed test's feedback form | Each finishes a 20-page file in under 5 s on the OnePlus | 2 |
| Redaction audit by a second reviewer (fail-closed check, whole words, images) | H | S | F375 | No recoverable text in 20 test files | 1 |
| Scheduled encrypted backup to a folder the user picks (R152) | M | M | SAF, WorkManager | A restore on a second phone brings back every document | 2 |
| PDF to Excel or PowerPoint (R156) | L | L | none | Built (F566): PDF to Excel is beta, PowerPoint slides hold text only. Left: open the files on a phone (Excel: R346) | done |

## 5. UI, UX and onboarding

| Item | Value | Size | Depends on | Target | Phase |
|---|---|---|---|---|---|
| Three taps from launch to a saved PDF (`docs/planning/UX_PLAN.md`) | H | M | T83 | Counted on a phone: 3 or fewer | 1 |
| First-run that asks for nothing until it is needed (camera at the first scan, notifications at the first long job) | H | S | T83 | No permission dialog before the first screen is usable | 1 |
| Five first-time users finish scan, edit, share without help | H | S | 5 people, a phone, a stopwatch | 5 of 5, median under 60 s | 1 (closed test) |
| One visual system: spacing, type, motion and haptics from one set of tokens | M | M | T83 | No screen with its own spacing or colours (checked by the layout tests) | 2 |
| Layout tests for every composable placed in a bar or slot (the F294 rule) | H | M | pattern `FilesTopBarLayoutTest` | Every such composable has one | 1 → 2 |
| Decorative header scenes reviewed for cost | M | S | T84 measurements | Kept only if cold start and jank targets are met with them on | 1 |
| Tablet and foldable layouts | M | M | Play requires good large-screen behaviour for visibility | No letterboxing; two-pane Files on 600 dp and wider | 3 |

## 6. Speed, size and battery

| Item | Value | Size | Depends on | Target | Phase |
|---|---|---|---|---|---|
| Macrobenchmark module (cold start, shutter to review, Files scroll) run on the OnePlus for every release candidate | H | M | the Mac agent, a release build | Numbers in `BUILD_AND_TEST.md` for every candidate | 1 |
| Cold start | H | M | T84, baseline profile measured, not assumed | Under 1.5 s (ready), under 1.0 s (pillar) | 1 → 2 |
| Shutter to review | H | M | F329 | Under 1.5 s, under 1.0 s later | 1 → 2 |
| Jank | H | M | Compose stability reports (T84) | Janky frames under 5%, then 3%, on Home, Files, Organise | 1 → 2 |
| Download size | M | M | ML Kit models through Play services, on-demand modules, resource shrinking | Under 25 MB download at launch, under 20 MB later (measured from the bundle, per ABI) | 2 |
| Battery and heat in a long session | M | S | a phone | 50-page session uses under 6% battery; analyser frame rate drops when the page is steady | 2 |
| Memory | H | S | section 2's ceiling | Idle under 250 MB, 10-page scan peak under 400 MB, 3-4 GB phone finishes 20 pages | 1 |

## 7. Reliability and data safety

| Item | Value | Size | Depends on | Target | Phase |
|---|---|---|---|---|---|
| CI green on every code push (R145) | H | S | the owner's GitHub settings | A run starts and passes for the release commit | 1 |
| One gate per release candidate on one commit: full tests, lint, release build, R8 check, 16 KB, size | H | S | CI or one session | All recorded against the same hash | 1 |
| Zero data loss: atomic writes, kept originals, "Unsaved scans", migrations 1 to 5 tested | H | done, keep | F354 | A kill at any point in save, import or backup loses nothing (fault-injection tests) | 1 |
| Kill tests on a phone: force-stop and low-memory kill during scan save, import, export and backup | H | S | the Mac agent | 0 lost or half-written documents in 20 kills | 1 |
| Crash and ANR | H | M | closed test, pre-launch report | Under 0.5% and 0.2% in the closed test; 99.9% crash-free and ANR under 0.1% in production | 1 → 2 |
| Fewer agents on the same files at once | H | none | the coordinator | No two sessions own the same file in a round; merges build before the next task starts | 1 |
| An independent review before every production release | H | S | a fresh session | GO with no BLOCKER or MAJOR | every release |

## 8. Accessibility and localisation

| Item | Value | Size | Depends on | Target | Phase |
|---|---|---|---|---|---|
| TalkBack and 200% font on scan, review, Files, Settings and the 10 main tools (T79, S69) | H | M | a phone | All pass; the camera announces "page found" and "hold still" | 1 |
| Native-speaker read of every string in the 5 Indian languages | H | M | 5 readers (the closed test can supply them) | 0 open strings; new strings read before each release | 1 |
| Pseudo-locale and long-text layout tests | M | S | Robolectric | No clipped label in `en-XA` at 200% | 1 |
| Next UI languages, in this order: Bengali, Marathi, Gujarati; then Spanish, Portuguese (Brazil), Indonesian; then Arabic | M | M each | readers; Arabic needs a right-to-left pass | Listing and app in the language together, never one without the other | 2 (first three), 3 |

Why that order: the app's lead is Indian languages, and Bengali, Marathi and Gujarati are the largest Indian
languages it lacks; Marathi's script is already recognised. Spanish, Portuguese and Indonesian are the largest
Android markets where scanner apps are used heavily and the layout work is small. Arabic is valuable but needs the
whole app checked right to left, so it comes when the layout tests are in place.

## 9. Privacy as a selling point

| Item | Value | Size | Depends on | Target | Phase |
|---|---|---|---|---|---|
| Policy, in-app wording, manifest and Data safety form say the same thing, checked by a test and a checklist at each release | H | S | `ManifestSecurityTest`, T63 | 0 differences (the T55 review found two; both fixed) | 1 |
| "Works in aeroplane mode" as a tested promise: scan, OCR in bundled languages, every tool, export | H | S | a phone | The whole phone pass repeated with the network off | 1 |
| A plain "What leaves this phone" page in Settings: nothing of yours; Google's diagnostics, named | M | S | T63 wording | Matches the policy sentence for sentence | 1 |
| The bundled-models build (`scanpro.bundledMl`) considered as the Play default, so recognition needs no download | M | M | size budget | Decision recorded with the size cost | 2 |
| Independent security review of backup encryption, app lock and the FileProvider each year | M | S | a fresh session | No finding above low | 2, then yearly |
| No analytics, ever; feedback comes from the user's own email and the Play review | H | none | owner | Unchanged | always |

## 10. Play store presence

Everything here stays inside Play policy: no paid, traded or incentivised reviews, no asking only happy users to
rate, no keyword stuffing, no claims that are not true in the build on sale.

| Item | Value | Size | Depends on | Target | Phase |
|---|---|---|---|---|---|
| Listing that leads with the true advantages: offline, no account, no ads, free tools, Indian languages | H | S | T20 materials | Title 30 characters, short description 80, each naming one real advantage | 1 |
| Eight screenshots from the real release build, one message each, in all 6 languages | H | M | a phone, the final UI | Made by a script from the app, not drawn | 1 |
| A 30-second video: paper to shared PDF in one take, no narration needed | M | S | a phone | Under 30 s, shows the real app | 2 |
| Localised listings for every app language | H | S | readers | 6 at launch | 1 |
| In-app review prompt through Play's own API, after a completed scan, at most once a quarter, shown to everyone alike | H | done, check | `FeedbackPrompts` | Follows Play's review-API rules; never before the third saved scan | 1 |
| Reply to every review within 2 days; each fixed complaint mentioned in the release notes | H | S, ongoing | owner | Median reply under 48 h | 2 |
| Rating | H | outcome | everything above | ≥ 4.5 in the first 3 months, ≥ 4.7 after | 2 → 3 |
| Store experiments (icon, first screenshot) through Play Console only | M | S | traffic | One experiment at a time, 2 weeks each | 3 |

## 11. Release and testing strategy

| Step | What | Exit test | Phase |
|---|---|---|---|
| 1 | Release candidate on one green commit; phone pass on the OnePlus, release build | Definition of ready rows for stability, tools and speed measured on that build | 1 |
| 2 | Internal test track; Play's pre-launch report on its device farm | 0 crashes, 0 ANRs, no accessibility or security warning left unexplained | 1 |
| 3 | Closed test, 12+ testers for 14 days (required for a new personal account); testers chosen to cover Samsung, Xiaomi, Realme or OPPO, Vivo, Motorola, a 3-4 GB phone and each of the 5 Indian languages | Vitals under 0.5% crash and 0.2% ANR; 60 tester photos added to the set; 5 first-run sessions watched | 1 |
| 4 | Production at 5%, then 10%, 25%, 50%, 100%, at least 3 days each | Halt if crash-free users fall under 99.5% or the rating of new reviews falls under 4.3 | 2 |
| 5 | An update every 3 to 4 weeks, each with one headline improvement and the fixes users asked for | Same gate and staged steps every time | 2 → 3 |

The closed test should start as soon as steps 1 and 2 pass, even though more features are planned. It is the only
source of other phones, other hands, native readers and real photos, and its 14 days run in parallel with phase 2 work.

## 12. What to measure, and how

| Measure | How | Where it is recorded |
|---|---|---|
| Page found, corner error, ID cards, false crops | `scripts/scan-bench` on the real set | `BUILD_AND_TEST.md`, per release |
| Preference against a leading app | Blind A/B sheet, 30 photos, 5 judges | `PHONE_PASS.md` |
| OCR character error rate per script | Text set with typed truth, a script that compares | `BUILD_AND_TEST.md` |
| Cold start, shutter to review, jank | Macrobenchmark and `dumpsys gfxinfo` on a release build, OnePlus and a 3-4 GB phone | `BUILD_AND_TEST.md` |
| Memory | `dumpsys meminfo` at idle and at the peak of a 10-page scan; native-peak tests per imaging step | same |
| Download size | `bundletool get-size` per ABI | same |
| Crash, ANR, start-up, rating, uninstalls | Play Console vitals and statistics (Google's own figures; no SDK added) | weekly note in `AGENT_HANDOFF.md` |
| Task success | 5 first-time users, stopwatch, no help | `PHONE_PASS.md` |
| "As good as Google and Adobe" | The same real set and the same A/B sheet run through their apps by hand: found or not, corners by eye against the label, preference blind. ScanPro must be equal or better on each scene type before the claim is made anywhere | `docs/planning/FEATURE_MATRIX.md` |

A rule for all of them: a number is quoted only with its build hash, device and date, and a cloud session never
reports a frame, a start-up time or a look as measured.

## 13. What not to build

- **Cloud sync, accounts, web or desktop companions.** They break the promise the app is chosen for. The encrypted
  backup file and a scheduled backup to a folder the user picks cover the need.
- **Anything that needs a server to think:** online OCR, chat with a document through a remote model, online
  translation. On-device only, or not at all.
- **Analytics, crash SDKs, advertising, paywalls with tricks.** Play's own vitals are enough.
- **More PDF tools** until all 45 pass on a phone. (PDF to Excel and PowerPoint were on this list; both have since been
  built, F566.)
- **Features unrelated to documents.** The drink-water reminders are off by default since E02; they should leave the
  app, or at least the listing, because a reviewer reads them as clutter.
- **A second scanner engine as a product.** Google's scanner stays a fallback; work goes into the app's own camera.
- **Decoration that costs frames or megabytes.** Any animation that cannot meet the jank and size targets on the
  3-4 GB phone goes.
- **Anything "like app X" pixel for pixel.** Patterns are described and rebuilt; nothing is copied.

## Top risks in the current direction

1. **Unverified work piling up.** Many changes a day, one phone, no CI. A bug found late in the scan path costs more
   than every feature added that day. Remedy: the phone pass and CI before the next feature round.
2. **Parallel sessions on one branch.** Merges have already broken the build once (R105). Remedy: file ownership per
   round and a compile after each merge.
3. **Native and model code** (learned finder, flattening, Indic OCR): crashes that tests in the cloud cannot see,
   and memory on small phones. Remedy: each behind a switch, off until it passes the real set and a 3-4 GB phone.

## The first 10 tasks

Each is written to be handed to a fresh session. All work goes to `claude/awesome-clarke-ussjo3`; read `CLAUDE.md`
and `AGENT_HANDOFF.md` first.

1. **CI back on (owner, 10 minutes, then a cloud session).** Resolve R145 in GitHub settings; the session pushes one
   code commit, confirms a run starts and passes, and records the run id. Done when the release commit has a green run.
2. **Real-photo set (owner and Mac agent, T75).** 40 non-private photos with ScanPro on the OnePlus, covering the
   scene list in `docs/testing/REAL_PHOTO_SET.md`; label with `scripts/scan-bench/labeller.html`; run the bench and record the
   four detection figures. Photos are never committed.
3. **Phone pass on the release build (Mac agent).** Install the signed or debug-signed release build of the current
   green commit; run `PHONE_PASS.md` and `docs/archive/PHONE_CHECKLIST.md`, including the open device checks from F361 to F375,
   once with the network off. Record every step as pass, fail or not run.
4. **Macrobenchmark (cloud to write, Mac agent to run).** Add a `:macrobenchmark` module measuring cold start,
   shutter to review and Files scroll; no change to app behaviour. Done when three numbers per device are in
   `BUILD_AND_TEST.md` with the build hash.
5. **Kill and low-memory tests (Mac agent).** Force-stop and `am send-trim-memory` during scan save, gallery import,
   export and backup, 5 times each; afterwards every document opens or is listed under "Unsaved scans". Record
   results; open an R row for each loss.
6. **Memory ceiling tests (cloud).** For every full-size imaging step (filters, clean-up, perspective, export
   decode), a test in the style of `EnhanceMemoryTest` that fails above 64 MB over the page. Fix any step that fails
   by working in strips. No look may change (bit-identical output asserted).
7. **Blind A/B kit (cloud to write, owner to judge).** A script that takes the real set, runs ScanPro's default look
   through `scripts/scan-bench`, takes a folder of the same photos exported from one other app by hand, shuffles the
   pairs into an HTML sheet and writes a score file. Done when the first sheet is judged and the result recorded.
8. **Indic OCR prototype (cloud, T86).** In `scripts/`, not in the app: an Apache-licensed offline engine on 50
   printed pages each of Tamil, Telugu, Kannada and Malayalam; report character error rate, time per page and model
   size, and a recommendation for delivery as an on-demand module. No app change.
9. **Store listing kit (cloud to write, owner to approve).** Title, short and full descriptions in the 6 languages,
   a script that takes the 8 screenshots from the release build on a connected phone, and a checklist that each
   claim is true in that build. Nothing is published by the session.
10. **Closed-test plan (cloud to write, owner to run).** The tester list by phone maker, Android version and
    language; a one-page tester guide; a feedback form that is an email template (no tracking); how tester photos
    reach the real set with consent; the exit figures from section 11. Done when the owner can start the test the
    day tasks 1 and 3 pass.
