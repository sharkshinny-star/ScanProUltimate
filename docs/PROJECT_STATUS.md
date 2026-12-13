# Project status (one-page snapshot)

Current state of ScanPro Ultimate (updated 2026-12-10). When a detailed log disagrees, `AUDIT_FINDINGS.md`, `BUILD_AND_TEST.md`, and `git log` win.

- **App identity:** `com.scanpro.android` (debug `com.scanpro.android.debug`), version `4.2.0` (`versionCode` 7), `minSdk` 24, `targetSdk` 37, branch `claude/awesome-clarke-ussjo3`.
- **1.0 baseline & recent work:** Play baseline commit is `c8b595e6`; post-baseline verified changes cover Light theme default (`F435`), `ACTION_VIEW` external PDF viewer + document grid/menu polish (`F434` / `P2-2`), Tools redesign (`F430`), dialog/a11y fixes (`F427`, `F429`, `F431`, `F433`), Home tour + camera-first flow (`F426`), shadow flattening (`F425`), and docs tidy-up (`P3-6`, 2026-12-08). Google's scanner (`CompatScanner`, P2-4) stays by the owner's decision of 2026-12-10 (F454); P2-5 remains open.
- **Uncommitted working tree (`P2-3` / `R202`):** Short-landscape side rails and `840.dp+` tablet two-pane layouts written across 13 Kotlin UI files; Gradle compile/tests/lint (`DocumentScreenF434Test` `w900dp` update) and `git` push are still pending from a terminal.
- **Automated JVM gates:** Last full suite (`2,059` run, `0` failed) passed on 2026-12-06; `F434`/`F435`/`a11y` Robolectric batches (`12 + 12 + 69` passed) passed on 2026-12-08 prior to `P2-3` edits (`BUILD_AND_TEST.md`).
- **Blocked on Play release (`P0`):** Owner Console declarations and privacy-policy URL entry (`R103`, `P0-1`, `P0-2`).
- **Blocked on physical device (`P1`–`P3`):** Remaining steps of `P1-2` (`docs/PHONE_SMOKE_TEST.md`), `P1-3` (`R193`–`R198`, `R200`, `R201`, plus `R202`), `P1-4` (`AS-1`–`AS-9`, OCR/speed baselines `R167`/`R168`), real-photo scanning checks (`R81`, `R157`), and `P2-6` / `P2-10` / `P2-11`.
- **Next planned code work:** Finish & test `P2-3`, then see `docs/PENDING_ACTIONS.md` (`P2-1` unified Edit PDF, `P2-8` filters stage 2, `P3-1` / `P3-2` new tools & merges, `P3-4` PDF signature verify, `P3-8` app size).
