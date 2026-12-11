# Blind A/B kit (T88)

ScanPro's default look against one other app, on the same real photos; the owner picks left or right per pair without
knowing which is which. Offline: the sheet loads nothing from the network. Photos, exports, sheets and choices are never
committed (`.gitignore`).

1. **Real photos** in the T76 format: a folder with the photos and `labels.json` (`docs/testing/REAL_PHOTO_SET.md`, labeller in
   `scripts/scan-bench/labeller.html`).
2. **The other app:** scan the same photos with it by hand and export each as an image into a second folder with the **same file
   names** (extension may differ: `IMG_1.jpg` can be `IMG_1.png`; JPEG, PNG or WebP, not HEIC). Use its default look, no tweaks.
3. **Build the sheet** (needs JDK 17+ and Gradle 8 for the bench, as `scripts/scan-bench`):
   ```bash
   python3 -I scripts/ab-kit/ab_kit.py prepare --photos ~/ScanProRealPhotos --other ~/OtherAppExports --out ~/ab-sheet
   ```
   It runs `scripts/scan-bench` (`look`): the detector's outline, the perspective cut, the scene's default filter with
   Enhance on, written as `scanpro_look/*.jpg`. A photo where the detector finds no page is shown whole (`pageFound` in the
   key). Photos the other app has no export for are listed and left out.
4. **Judge:** open `~/ab-sheet/sheet.html` (double-click). Left or right arrow, down arrow for "can't tell", Backspace to go
   back, then **Save choices.json**. The order and the side of each pair are shuffled; image names are anonymous.
   Keep `key.json` away from the judge until the end.
5. **Score:**
   ```bash
   python3 -I scripts/ab-kit/ab_kit.py score --out ~/ab-sheet --choices ~/Downloads/choices.json
   ```
   Writes `~/ab-sheet/scores/score_<scene>.json` per scene type (ScanPro, other, tie, share) and `score_all.json`.
   Record the figures in `PHONE_PASS.md` (plan: 30 photos, 5 judges: run `score` once per judge) and `docs/planning/FEATURE_MATRIX.md`.

`python3 -I scripts/ab-kit/ab_kit.py selftest` runs prepare, a simulated judge and score on synthetic images (no bench run, no
network) and checks the sheet is offline and blind, the shuffle is reproducible with `--seed`, and a score file is written per scene.
`gradle -q run --args="look selftest"` in `scripts/scan-bench` checks the ScanPro side.
