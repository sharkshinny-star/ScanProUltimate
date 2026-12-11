# ScanPro after launch: small issues and the 2.0 plan (2026-12-05)

Owner asked for the small things still open and a plan for 2.0. IDs refer to `AUDIT_FINDINGS.md`. Order inside each
release is smallest first; any P0/P1 bug from Play vitals or testers jumps the queue.

## Small issues still open (none blocks the first upload)

| # | Issue | ID | Fix in |
|---|---|---|---|
| 1 | Some shutter taps add no page (seen with simulated taps only) | R189 | 1.0.x after a finger check |
| 2 | Camera hint cut off in landscape | R190 | 1.0.x |
| 3 | HD switch: fixed in code, not checked on the phone; the OnePlus lists 12.6 MP at most, so true 50 MP needs another camera path | R191 | check now; 50 MP in 1.2 |
| 4 | "Check the page edges" safety net not checked on a phone | R192 | phone pass |
| 5 | Every page flagged "may need a retake", odd auto-titles, snack packet named "Business card" (seen on a non-paper object) | new, needs real paper | phone pass, then fix |
| 6 | Export sheet gave an empty accessibility dump for 10 s: TalkBack check | new | phone pass |
| 7 | New strings since 2026-11-21 (F407, F420 and others) are machine-translated in hi/te/kn/ta/ml | — | native read before 1.1 |
| 8 | File info tool never checked on a phone; audio tags now read-only | R92 | phone pass |
| 9 | Held-back storage-permission change | R50 | owner: drop it |
| 10 | Release signing never validated end to end | Remaining work §1.7 | tomorrow's build |
| 11 | CI off since 2026-12-04; releases rely on local test runs | — | re-enable on `main` after launch |
| 12 | Undo history across sessions: designed, not built | `docs/design/UNDO_PERSISTENCE_DESIGN.md` | 1.2 |
| 13 | Home tour restored (F426, T124); no "Show tour" entry | F379, F426 | 1.1 if testers ask |

## 1.0.x (first two weeks: stability)

- Fix every crash and ANR from Play vitals and the closed test (target under 0.5% / 0.2%).
- Finish the phone pass (AS-1 kill test, AS-2 speed, AS-3/AS-4 real paper, AS-5, AS-7 HD, AS-8) and fix what it finds.
- Items 1, 2, 5, 6 above. Re-enable CI on `main`.

## 1.1 (about weeks 2 to 4: reach the benchmark targets)

- Page detection to 90% on real photos: licence-clean learned finder + gated hybrid (T106), fairer scoring for stacks
  and bent pages, 30+ more owner photos; GPU only if the phone measurement needs it.
- Invisible positioned PDF text (F418) and crop safety net (F420) ship here if not already in 1.0.
- OCR: run the phone benchmark, language quality labels, adaptive OCR resolution, deskew.
- All files access with the Play declaration and video (owner decision).
- Competitor benchmark numbers (AS-6) and store listing claims backed by them.
- Speed fixes from AS-2 (baseline profile, start-up work).

## 1.2 (about weeks 4 to 8: quality features)

- Word-by-word OCR review and correction screen (geometry kept; R186 groundwork is in).
- Curved book pages: improve the existing tool, automatic estimate, measured on book photos.
- Capture guidance: glare, shadow, blur, too dark, move closer; steadier live outline.
- True high-resolution capture on phones whose 50 MP mode is maximum-resolution only (Camera2 path).
- Accessibility capture mode (volume-key shutter, spoken and haptic guidance).
- Glare and bleed-through removal (R150); undo history across sessions; UI/UX audit (dark mode, 200% text, RTL, TalkBack).
- Tools reliability pass: every PDF tool with large, encrypted, corrupt and 500-page files.

## 2.0 (about months 2 to 4: the big steps)

- **Offline OCR engine without Google services** (PaddleOCR + NCNN from MakeACopy, Apache 2.0): Latin and Devanagari
  bundled, other scripts as optional verified packs; structured tokens everywhere; engine choice Fast / Balanced /
  Best / Automatic. Phases 3 to 5 of `docs/MASTER_TASK_MAKEACOPY.md`.
- **Learned page finder as the main detector**, trained on our own licence-clean data, classical as the fallback.
- **Document intelligence on structured text:** invoice and receipt fields with tap-to-see-evidence, tables to Excel
  (R156), validation of dates and totals.
- **Batch and background work:** batch OCR with recovery, automatic export to a chosen folder (off by default).
- **More languages:** Indic scripts beyond Devanagari and others by measured quality only (R155).
- Security and hardening pass, migration and backup-format tests, 100/500-page stress, full benchmark report against
  the leading apps.

## What decides the dates

Google's review and the 14-day closed test; how soon the phone runs and the owner's extra photos arrive; tester
feedback. Each release ships only reviewed code with all gates green.
