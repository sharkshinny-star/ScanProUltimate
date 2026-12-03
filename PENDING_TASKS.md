# ScanPro: what is left before the Play upload

Last verified: 2026-12-02, branch `claude/awesome-clarke-ussjo3`. This file is the short list. The full open table
is in `AUDIT_FINDINGS.md` (source of truth) and `REMAINING_WORK.md` (the same items by priority, written by
`python3 -I scripts/remaining-work.py`); the ordered work list is the Task queue in `AGENT_COORDINATION.md`, with phases and gates in `RELEASE_PLAN.md`. The 2026-11-02 version of this file described a working tree and a
233-test suite that no longer exist; it was rewritten on 2026-12-02.

Build state: **the branch does not compile (R105)**: the pushed tip `1f86e91` has 130 errors from merge damage; see
`AUDIT_FINDINGS.md` R105 for the three ways to repair it. Last good build: `d52445f` (1,364 tests, 0 failed). Nothing run on a phone.

## 0. First: make the branch compile (R105)

No bundle can be built until this is done.

## 1. Needed for the upload (owner, on the Mac)

1. **Upload key and signing.** Never created or validated. Run `bash scripts/setup-upload-key.sh` (it makes the key
   outside the repo and sets the `SCANPRO_*` values in `~/.gradle/gradle.properties`), then build the bundle and check
   it is signed. Never commit the key or the values.
2. **Privacy policy link (R103: the address `https://sharkshinny-star.github.io/scanpro-privacy/` returned HTTP 404 on 2026-12-03; Play needs a working page, and also a filed foreground service declaration for data sync).** Add the developer name in the two highlighted places of `docs/privacy-policy/index.html`,
   delete the yellow box, host the page, and pass its address to the build. The release build stops without it.
3. **Build the bundle that is uploaded:**

   ```bash
   ./gradlew :app:bundleRelease -Pscanpro.allFilesAccess=false -Pscanpro.privacyPolicyUrl=https://<hosted policy>
   ```

   The Play version ships without All files access (owner's decision, F225); the build enforces and checks it.
4. **A pass on a phone with the release build** (section 2). Nothing since F234 (2026-11-19) has run on a device.
5. **Play Console:** store listing, Data safety form, content rating and screenshots (`PLAY_STORE_CHECKLIST.md`,
   assets in `docs/playstore-release/`).

## 2. Phone checks owed, shortest useful pass first

Use a release build; a debug build of a Compose app is several times slower (`AGENTS.md`).

1. Scan a page from Home, crop, pick a filter, save, export as PDF, share (R60, R64, R81, R88).
2. Tools tab: run one tool of each group on a real PDF: Merge, Compress, Protect then Unlock, Watermark, OCR, PDF to
   Word, Office to PDF, Images to PDF (R80, R82, R86).
3. Edit PDF text on a bill or a letter: change a word, Apply, undo, Save (R71, R73).
4. The nine newest tools: Compare, Annotate, Batch, Straighten, Add image or stamp, Remove hidden data, Bookmarks,
   PDF/A, Fill scanned forms (R96); and Greyscale, Invert, Crop, Redact and PDF/A on a PDF of three or more pages (R104).
5. Files › On this phone: the search pill keeps its size (F294, R91); image tools with a camera photo (R69).
6. Android 17 device or emulator, and one tablet or foldable (R2).
7. QR scanner and generator; backup and restore with a password; app lock (R44, R7).

Name the tool and the place when something fails or stutters; a cloud session cannot see frames.

## 3. Owner decisions still open

- R92: the audio tag library in File info is LGPL 2.1; accept its terms for the Play build or drop audio tag writing.
- R95: should "Open with ScanPro" view a PDF instead of importing a copy each time?
- R59: should a document shown on a screen auto-capture?
- R50: drop the held-back permissions stash on the Mac.
- R93: the CodeAnt bot's 893 open issues; change its settings or remove it.
- A native speaker's read of the Hindi, Kannada, Malayalam, Tamil and Telugu strings (R19, `TRANSLATION_REVIEW.md`).

## 4. Work not started or stopped part-way

- `docs/wip-patches/`: three unfinished, untested patches (watermark review E1, Office charts and fonts E4, OCR
  reading order E8). Not on the branch; see the README there before applying one.
- `TOOLS_IMPROVEMENTS.md`: tools still missing (N10–N13) and improvements E1–E11.
- Undo history across sessions: design only (`UNDO_PERSISTENCE_DESIGN.md`).
- More languages (Marathi, Gujarati, Bengali, Punjabi): not started.
- Compose UI tests on an emulator in CI, and golden comparison for the screenshot renders (R7).

## 5. Commands

```bash
./gradlew -q :app:compileDebugKotlin
```

```bash
./gradlew :app:testDebugUnitTest
```

```bash
./gradlew :app:lintDebug
```

```bash
python3 -I scripts/ci/scanpro-quality-audit.py
```

Details, known build problems and the results of every run: `BUILD_AND_TEST.md`.
