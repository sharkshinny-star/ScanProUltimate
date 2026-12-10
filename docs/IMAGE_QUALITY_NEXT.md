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

## Stage 2c (F445, R150, 2026-12-09): glare and show-through in `AutoEnhance`
Two steps after the light is divided out, on pages only. Each acts only where all its tests agree; otherwise the page comes out byte for byte as before (`GlareShowThroughTest`).
- Glare: on a 24-cell grid, ink lifted by at least 0.15 of the paper level (read on nearest-neighbour samples of the full-size page, so thin strokes keep their cores) where the paper is at the sensor's limit (light 250 or more) on a page whose usual paper is 235 or less, in regions of 3 cells or more, while at least a quarter of the ink cells are not lifted. Then n' = (n − 245 g) / (1 − g), g at most 0.6, in 8 bits over the glare's columns only.
- Show-through: pale (at most 0.12 deep), neutral marks on clear paper (paper-bright, flat once closed, away from print) covering at least 3% of it and at least max(4, 3 × the paper grain) below it. Not on picture-heavy pages (paper share after the light under 0.85) or with faint print (darkest print less than max(0.45, 3 × the marks' depth) deep). Only the clear paper is lifted, with a knee table on neutral pixels.

Measured (`scan-bench stage2`, `results/f445-stage2-after.txt`; zoneC and ghost in L*, steps off → on):
- glare_band, text contrast in the glare: Auto 92.6 → 99.6, Colour 86.7 → 99.1, Grey 86.7 → 99.1, Whiteboard 96.8 → 99.9, B&W 100 both; ΔE and faint text unchanged.
- show_through (0.13 deep), ghost left: Auto 6.28 → 1.35, Colour 3.49 → 0.79, Grey 3.51 → 0.80, B&W 3.80 → 3.15. show_through_light (0.07): Auto 2.01 → 0.21, Colour 0.27 → 0.03. Pencil page (0.24 deep): unchanged. `marks` show_through with Enhance: Auto 1.76 → 0.95, Colour 1.00 → 0.61.
- Fires: none on 21 clean synthetic scenes (the 10 `enhance` scenes, 11 ink and paper variants, weak ink on coloured paper included). Real photos (DocScanner dev 112, owner's 14): glare 0/126, show-through 23/126 (whole documents, across their shots). By eye: D01-S1 and D21-S1 cleaned; on D12-S1 soft crease shading was lifted, print intact.
- `enhance`: synthetic unchanged, 0/10; DocScanner dev 0/112 for every filter; contrast median Auto 75.4 → 75.4, Colour 64.8 → 64.8, Grey 65.3 → 65.6, Whiteboard 73.1 → 73.3; paper σL median / p90 Auto 2.00 / 3.58 → 1.86 / 3.72, Colour 1.33 / 2.81 → 1.20 / 2.71, B&W 5.81 / 11.55 → 5.04 / 11.29 (`results/f445-enhance-*.txt`). `t50` and `t74` sections 1 to 3 unchanged.
- Time per 12 MP look, median of 11, steps off → on (`results/f445-stage2-time.txt`): where nothing fires −1% to +5% (clean, hard_shadow); glare_band +6% to +12% (B&W 265 → 298 ms); show_through +7% to +10%. Medians of 5 on the shared 4-core container varied more (glare_band B&W +8% in one run, +22% in another).
- Not run: phone (R210); no real glare photo exists in the bench, so the glare step's real-world effect is unmeasured.

## Dropped (measured, not worth it; do not retry as is)
- Paper grain coring in `AutoEnhance` (R231 groundwork, 2026-12-10, not committed): after the light is divided out, values within t of the paper level pulled towards it (d → d³/(d²+t²), t = k × measured noise). Against `f465-*-after`: k = 2 (t 1.5–8): DocScanner Auto noise median 2.24 → 2.15, p90 4.24 → 3.99, paper σL p90 3.45 → 3.39; synthetic ΔE mean 3.4 → 3.5, worst 4.5 → 4.9 (dark_room). k = 4 (t up to 12): noise 2.24 → 2.11 only, dark_room ΔE 3.5 → 4.4 and dim_noisy 4.5 → 5.4 with more clipping. The grain is mostly put back by the filters' own levels stretch and sharpening (`MatFilters.cleanPage`, sharpen 0.80) after Auto enhance, so smoothing before them removes little. Next try belongs in the filter stage, judged on the owner's Google-versus-ScanPro pairs (R231).
- Snapping flat near-white paper to white: σL 2.00 → 1.97, noise 2.31 → 2.19.
- Text sharpening and halo work: halo is already 0 on synthetic scenes, `sharpenText` is guarded.
- A separate soft-shadow rule in the paper mask: the shadow was already counted as paper.
- Glare from lighter ink alone (F445, first version): fired on 50/126 real photos without glare. Thin strokes at low resolution, faded print and a camera's tone curve in bright light all lift ink the same way.
- Show-through with a fixed step and no page tests (F445, first version): fired on 73/126 real photos (paper grain, pictures, faint print). A later version erased faint print on D40-S4 until the print test and the 0.12 depth limit were added.
- B&W grain floor (F446, stage 2d): a stroke must also be 3 × the page's grain (`fullSizeNoise`) darker than its surroundings. Speckle with Enhance fell (pencil_light dark_room 0.69 → 0.00%, pencil_light+blue dark_room 1.57 → 0.00%, dim_noisy 2.27 → 1.59%), but weak ink kept fell too (Enhance on: weak_soft dark_room 99.3 → 99.0%, weak_soft+yellow 99.2 → 98.9%; Enhance off: pencil_light+blue dark_room 98.9 → 96.3%), so the acceptance test failed. 0/10 and 0/112 held, cost 1.1 ms per 12 MP page (`results/f446-*-grain-floor.txt`).
- The show-through lift as a soft-weighted blend (`onNeutralPixels` with a zone) and the glare correction in floating point over whole strips (F445): on 12 MP pages they cost +20% to +40% per filter (show_through) and +19% to +51% (glare_band). Replaced by a masked table look-up and 8-bit arithmetic over the glare's columns only.

## Known gaps
- Since F463 a shadow below 35% of the paper level is flattened when it carries text (blank deep-shadow paper is still left), and hard edges no longer leave a band. A hard shadow over most of the page is not treated as a page (R226); a grey textured block on a page was lightened (R225), fixed in F465.
- Real-photo bench is small (112 mostly clean textbook pages) and synthetic scenes are saturated, so they no longer guide work. The `norm` threshold 0.90 comes from this data only: real shaded pages scored 0.93 to 0.99; a dense synthetic page scored 0.81.
- No picture corpus (non-page photos) to check the rescue rule never flattens a picture; only `aColourfulPictureIsNotFlattened` guards it.
- No phone check yet (R195).
- Glare without clipped paper (the `marks` glare_wash scene, paper at 247) is not treated, and the bench has no real glare photo (the glare step fired on 0/126).
- B&W keeps show-through beside the front print (show_through B&W ghost 3.80 → 3.15 only); the show-through lift also whitens soft shading on clear paper (a crease on D12-S1).

## Next steps, in order, each with its acceptance test
1. **Bigger real-photo bench. BLOCKED: needs owner photos (2026-12-09).** The licensed sources in the manifest (DocScanner, CC BY-NC 4.0: handwritten, printed and receipt pages in four capture conditions; the owner's 14 photos) hold none of the hard cases, so stages 2c and 2d were judged on synthetic scenes and those 126 photos. Add hard real cases (thin-paper bleed-through, glare, pencil or faint toner, coloured paper, dim rooms, non-page pictures) from licensed or own photos; keep them out of git if licence-restricted (see `scripts/scan-bench/datasets/manifest.csv` and `dataset_guard.py`). Accept: `enhance` prints per-case rows and the stage-1 numbers still reproduce.
2. **Stage 2c, R150: conservative glare and bleed-through. Done (F445; phone look R217), see "Stage 2c" above.** New bench scenes first (glare band, mirrored back-page show-through). Accept: scene score improves, clean pages unchanged (a step that fires on clean pages is rejected, as T74b found), at most +20% time, never invent content.
3. **Stage 2d: B&W on weak ink and coloured paper. Measured, first try dropped (F446, 2026-12-09).** Measure ink kept and paper noise as `t74` section 1 does. Accept: weak-ink kept share up, paper speckle not up, 0/10 and 0/112 still hold. Found (`t74` sections 1 and 5, coloured paper and weak ink on it added): with Enhance on, weak ink kept is already 98.9 to 100% on white and coloured paper in all six scenes, so "kept up" has almost no headroom on the default look. The gaps are speckle where very faint ink was stretched on a dim page (0.69 to 2.27% of the paper) or under a hard shadow (0.2 to 1.07%), and with Enhance off, faint pencil under a hard shadow or haze (pencil_light+blue hard_shadow 77.6%, low_contrast 85.8%). Unverified lead for the Enhance-off loss: `removeShadows` takes only low-saturation pixels as paper, and the blue and yellow test papers are above `PAPER_MAX_SATURATION`.
4. **Deep or hard shadows. Done (F463, 2026-12-10; phone look R227): text-carrying dark areas join the paper estimate, hard edges use the closed light; a smooth surface model was not needed for the bench cases. Still open: a hard shadow over most of the page (R226).** Accept: `hard_shadow` and the 22%-of-light synthetic case flatten; D08-like real pages not worse; goldens unchanged.
5. **Dewarping (R172)** after the above: classical text-line first, bench against curved synthetic pages.
6. **Beyond filters, only if 1 to 5 leave a measured gap:** multi-frame capture merge (needs phone memory and time check), or a small learned model (size and licence cost; APK already over budget, R161).
7. **OCR accuracy on the phone** as the final judge (cannot be run in the cloud).
