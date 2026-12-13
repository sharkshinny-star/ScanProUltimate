# Regression audit, base 7e920e72 (2026-11-30) to tip 2116b556 (2026-12-05)

Method: name-status, manifest, dependency, string-resource and composable-name diffs, plus commit-subject search. Checked
every `R.string` used at the base but unused at the tip (32), every composable name that disappeared (8), every
deleted file (5) and the removed `IconButton`/`DropdownMenuItem` lines. No Tools-grid entry, nav route, Settings row,
permission or manifest component was removed. Static read only; nothing was run on a phone.

| # | What the user could do before | Now | Commit | Verdict |
|---|---|---|---|---|
| 1 | HD chip next to flash on the camera screen | Hidden on the owner's phone | b85be2d5 area, fixed by 2116b556 | Known R191/F419 (T109); device check AS-7 |
| 2 | Edit audio tags (title, artist) in File info | Read only (MediaMetadataRetriever) | f1dddc35 | Intended, F417 (R187, LGPL); device check AS-8.1 |
| 3 | Welcome pager, permission page, home tour | Camera-first start; tour (`ui/HomeTour.kt`), `WelcomePager`, `PermissionsPage` deleted; camera permission asked in the camera, notifications after the first save | 0c92e908 | Intended, F379 |
| 4 | GPU-accelerated document segmenter | CPU only | 8e3bf045 | Intended, F413 (R161); speed check AS-8.2 |
| 5 | Auto-capture off by default | On for new installs only, one-time hint | 537a3289 | Intended, F395 |
| 6 | Google AI Scanner entry in the camera menu on every phone | Hidden without Play services | b85be2d5, a320f12c | Intended, F352/F356; device check AS-8.3 |
| 7 | Trash kept 7 days | Default 30 days | 6ec834c1 | Intended, E03 (T44) |
| 8 | Redact matched part-words | Whole words by default (switch to turn off) | dda164fd, 22339a3b | Intended, B01 (P1) |
| 9 | Share from the saved-document sheet via top-bar export icon | Share PDF first in the export sheet; icon still at DocumentScreen.kt:685 | c20eba95 | Intended, F394; nothing removed |
| 10 | Pages scanned before 2026-12-01 | Read as Enhance off (per-page flag added) | a98e6e65 | Intended (T50); old pages look unchanged |

Not regressions: licence font text files deleted (F417 manifest), 123 unused strings removed (4c06948c), `allFilesAccess=false` was already
the base default. Suspicious regressions found beyond R191: none, so no new R rows.
