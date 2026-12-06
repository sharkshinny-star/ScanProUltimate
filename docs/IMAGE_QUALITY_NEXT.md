# Image quality: what is done, what is next (T123, 2026-12-06)

Read this when asked to "do the pending image-quality tasks". It holds the whole context: rules, setup, measured state, dropped ideas and the next steps with acceptance tests. Also read `CLAUDE.md`, the Rules and the owner token rule on `AGENT_COORDINATION.md` (minimal tokens, no extras, report in 5 lines or fewer), and `AUDIT_FINDINGS.md` rows F425, R150, R172, R195.

## Rules that always apply
- Judge only by measurements. If a change does not measurably help, drop it; do not tune endlessly.
- Text contrast never below the original: synthetic 0/10 and DocScanner dev 0/112 must hold.
- Time per 12 MP page at most +20% p50 per filter; filter goldens unchanged unless regenerated on purpose, justified and checked by eye; memory ceiling test passes (`ImagingMemoryCeilingTest`).
- Never use the DocScanner test split (dev = `val` only). Never commit photos or train on them.
- Conservative: skip when unsure, never invent content (glare, bleed-through).
- Files: `imaging/AutoEnhance.kt`, `imaging/MatFilters.kt`, `imaging/ImageProcessor.kt`, `scripts/scan-bench/src/EnhanceBench.kt`. Claim them on the board first and reserve a new F number in `AUDIT_FINDINGS.md`.
- One push per stage (code push must not end in `[skip ci]`); `git pull --rebase` only, never merge; commit with explicit pathspecs (new files need `git add` first); branch `claude/awesome-clarke-ussjo3`.
- Update: AUDIT_FINDINGS, BUILD_AND_TEST, AGENT_HANDOFF, then `python3 -I scripts/remaining-work.py`; add a phone-look R row; board note of 5 lines or fewer with before/after; one-line message to the coordinator (`@parent`) per push.

## Setup in a fresh cloud container (what worked)
1. Bench (no Android needed): `cd scripts/scan-bench && python3 -I fetch-docscanner.py` (160 photos, hash-checked), then `gradle -q run --args="enhance"` (also `t50`, `t74`, `t74 time`, `t50 time`). Needs JDK 17+.
2. Maven Central returns 429. Put a local mirror in `~/.gradle/init.d/mirror.gradle` (not committed): use `https://maven-central.storage-download.googleapis.com/maven2/` in `pluginManagement`, `dependencyResolutionManagement` (remove the `repo.maven.apache.org` entry), and `gradle.beforeProject { buildscript.repositories }`.
3. Unit tests and lint need the Android SDK: install commandline-tools from dl.google.com, then `sdkmanager "platforms;android-37.1" "build-tools;37.0.0" "platform-tools"`, and write `sdk.dir=...` into `local.properties` (gitignored; never commit).
4. Use `./gradlew` (Gradle 9.9), one build at a time, `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`, and `./gradlew --stop` between the suite and lint. Run the full `:app:testDebugUnitTest` and `:app:lintDebug` separately.

## Measured state after stage 1 (F425, `65f360d6`)
DocScanner dev (112 photos), Auto: paper σL median 3.59 (input) → 2.00, p90 5.31 → 3.58; Colour p90 4.47 → 2.81; local text contrast median Auto 68.5 → 75.4, Colour 60.0 → 64.8, Grey 62.6 → 65.3, Whiteboard 70.5 → 73.1; photos with lower contrast 0/112; approx ΔE median 14.5 (Auto) and 11.4 (Colour) unchanged; synthetic ΔE 3.6, 0/10. Suite 2,030 tests 0 failed, lint 0 errors. Results: `scripts/scan-bench/results/t123-*.txt`. Not run: phone, bundleRelease.

What changed: pages in a large soft shadow had too little bright paper for the global page test, took the "picture" route and were never flattened. `AutoEnhance.shadedPage` (raw paper fraction at least 0.15 and fraction after dividing by the closed local light at least 0.90) now rescues them.

## Dropped (measured, not worth it; do not retry as is)
- Snapping flat near-white paper to white: σL 2.00 → 1.97, noise 2.31 → 2.19.
- Text sharpening and halo work: halo is already 0 on synthetic scenes, `sharpenText` is guarded.
- A separate soft-shadow rule in the paper mask: the shadow was already counted as paper.

## Known gaps
- A shadow below 35% of the paper level (`PAPER_FLOOR`) or with a hard edge is still not flattened. A smooth light model (fit a low-order surface to paper pixels) is the idea.
- Real-photo bench is small (112 mostly clean textbook pages) and synthetic scenes are saturated, so they no longer guide work. The `norm` threshold 0.90 comes from this data only: real shaded pages scored 0.93 to 0.99; a dense synthetic page scored 0.81.
- No picture corpus (non-page photos) to check the rescue rule never flattens a picture; only `aColourfulPictureIsNotFlattened` guards it.
- No phone check yet (R195).

## Next steps, in order, each with its acceptance test
1. **Bigger real-photo bench.** Add hard real cases (thin-paper bleed-through, glare, pencil or faint toner, coloured paper, dim rooms, non-page pictures) from licensed or own photos; keep them out of git if licence-restricted (see `scripts/scan-bench/datasets/manifest.csv` and `dataset_guard.py`). Accept: `enhance` prints per-case rows and the stage-1 numbers still reproduce.
2. **Stage 2c, R150: conservative glare and bleed-through.** New bench scenes first (glare band, mirrored back-page show-through). Accept: scene score improves, clean pages unchanged (a step that fires on clean pages is rejected, as T74b found), at most +20% time, never invent content.
3. **Stage 2d: B&W on weak ink and coloured paper.** Measure ink kept and paper noise as `t74` section 1 does. Accept: weak-ink kept share up, paper speckle not up, 0/10 and 0/112 still hold.
4. **Smooth light model for deep or hard shadows.** Accept: `hard_shadow` and the 22%-of-light synthetic case flatten; D08-like real pages not worse; goldens unchanged.
5. **Dewarping (R172)** after the above: classical text-line first, bench against curved synthetic pages.
6. **Beyond filters, only if 1 to 5 leave a measured gap:** multi-frame capture merge (needs phone memory and time check), or a small learned model (size and licence cost; APK already over budget, R161).
7. **OCR accuracy on the phone** as the final judge (cannot be run in the cloud).
