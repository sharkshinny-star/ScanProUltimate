# Build and test

Last updated: 2027-01-02 (F1064 to F1085: whole unit suite 7,471 tests, 0 failed, 213 skipped; lint 0 errors; `bundleRelease` 72,939,296 bytes, unsigned; R8 keep check and 16 KB check passed)

Earlier: 2027-01-02 (F1086, F1087: shipped code unchanged since `bb1a3705` (whole suite there: 7,425 tests, 0 failed). On `84d556e6`: the 13 new-look tests pass, `lintDebug` 0 errors, 242 warnings; with `switch-on.patch` applied 62 new-look, navigation and security tests pass and the release variant compiles; the patch was taken out again and `newlook-switch-on.sh --check` passes. Library versions checked: 44 of 46 are the newest; nothing was changed (F1087, R471). Not run: the whole suite again (no shipped file changed), a release build, a phone, CI.)

Earlier: 2027-01-02 (F1063: the shipped code is as in `bb1a3705`, whose whole suite passed (7,425 tests, 0 failed, 213 skipped). With `switch-on.patch` applied on `1f592260` the whole suite ran again: 7,426 tests, 0 failed, 213 skipped, and the release variant compiled with the new look in it. After the patch was taken out again and two lint errors in the archive were fixed: the 12 new-look tests pass, `lintDebug` 0 errors, 241 warnings, source audit PASS, and `newlook-switch-on.sh --check` says the patch applies. Not run: a release build, a phone, CI, scan floors (no image or page-finder change).)

Earlier: 2027-01-02 (F1061, F1062: whole suite in one clean pass on `bb1a3705`: 7,425 tests, 0 failed, 213 skipped; `lintDebug` 0 errors, 240 warnings; source audit PASS. Scan floors not run (the camera change only draws the ring; no image or page-finder change). Not run: a release build, a phone, CI.)

Earlier: 2027-01-01 (F1060 with F1052 to F1059 merged: whole suite on `83bc955d` (both sessions merged): 7,417 tests, 1 failed, 213 skipped; the one, `ToolPagesLayoutSweepTest` for Images to PDF in Tamil with text at 2x ("still more below after scrolling to the end"), passed when its class ran alone (84 tests, 0 failed), so not one clean pass (R456); `lintDebug` 0 errors, 240 warnings; source audit PASS. The release variant was compiled on `999b2f53` and searched: no new-look class, word or manifest entry. Scan floors not run (no image or page-finder change). Not run: a release bundle, a phone, CI.)

Earlier: 2027-01-01 (F1052 to F1059: on `1076c05e`: whole suite 7,406 tests, 0 failed, 213 skipped, 1,045 classes, in one pass; `lintDebug` 0 errors, 242 warnings; `bundleRelease` OK, 72.5 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI)

Last updated: 2027-01-01 (F1049, F1050, F1051: whole suite on `3e8a8a87`, the same app code as `99fa917a`: 7,377 tests, 2 failed, 213 skipped, 1,042 classes, in one pass; both failures are one test, `PickedFilePreviewTest.theHandShowsOnceAndATapOpensTheFile`, whose test clock ran 13 s ahead on a busy computer; the test steps its clock by hand since `99fa917a` and its class passed three times under load, the whole suite was not run again after that; on `99fa917a`: `lintDebug` 0 errors, 242 warnings; `bundleRelease` OK, 72.4 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI)

Last updated: 2027-01-01 (F1038, F1046, F1047, F1048: whole suite on `e465261d`: 7,373 tests, 0 failed, 213 skipped, 1,041 classes, in one pass; `lintDebug` 0 errors, 242 warnings; `bundleRelease` OK, 72.4 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI)

Last updated: 2027-01-01 (F1035, F1036, F1037, F1039: whole suite on `78515557`: 7,357 tests, 0 failed, 213 skipped, 1,040 classes, in one pass; `lintDebug` 0 errors, 239 warnings; `bundleRelease` OK, 72.4 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI)

Last updated: 2027-01-01 (F1041-F1045: whole suite in one clean pass on `8a32149e`: 7,326 tests, 0 failed, 213 skipped; `lintDebug` 0 errors, 236 warnings; source audit PASS. Scan floors not run again: the page finder and the image code have not changed since `ea7a2923`. Measured with the new `livevideo` bench on a computer. Not run: a release build, a phone, CI.)

Earlier: 2027-01-01 (F1040: whole suite on `3cb8d063` (both sessions merged): 7,314 tests, 1 failed, 213 skipped; the one, `ToolChoicesMemoryTest`, tapped while the page was still loading, is mended in `d3c74856` (test only), and the whole `feature.tools` part then ran again on it: 1,810 tests, 0 failed; the other four parts were not run again, so not one clean pass. `lintDebug` 0 errors, 236 warnings; source audit PASS; scan floors kept on `ea7a2923` (no image code changed since). Not run: a release build, a phone, CI. Earlier runs of the tools part this day had 1 or 2 failures each, every time other tests that tapped or measured while a page was loading; mended, except R446, which did not come back.)

Last updated: 2027-01-01 (F1031-F1034: whole suite on `98e200bd`: 7,305 tests, 0 failed, 213 skipped, 1,034 classes; `lintDebug` 0 errors, 238 warnings; `bundleRelease` OK, 72.3 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Two whole runs before it had 2 and 1 failures, tests that did not wait for work on another thread (the two titles by assumption, R442 by reading the page); they wait now. Not run: a phone, CI.)

Last updated: 2027-01-01 (F993, F1030, on the merged code of both sessions: whole suite on `2de36781`: 7,268 tests, 0 failed, 213 skipped, 1,032 classes; `lintDebug` 0 errors, 237 warnings; `bundleRelease` OK, 72.2 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI.)

Last updated: 2027-01-01 (F990, F991: whole suite on `0cd99c65`: 7,123 tests, 0 failed, 213 skipped, 1,015 classes; `lintDebug` 0 errors, 223 warnings; `bundleRelease` OK, 72.0 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI.)

Last updated: 2026-12-28 (F878-F880: suite in five parts: parts 1 to 3 on code `be197b11`, parts 4 and 5 again whole on `e0aec32d` after the page-order fix; together 6,979 tests, 0 failed, 213 skipped, 992 classes, no test process aborted (the first full run, on `be197b11`, had 1 failure, a real fault, fixed by F880); on `e0aec32d` `lintDebug` 0 errors, 238 warnings; `bundleRelease` OK, 67.9 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-27 (F876, F877: suite in five parts on `a8c49f8c` (code `901ddf17`), not one clean pass: the scanner part's test process was ended by the known `FloatBuffer`/`LongBuffer` abort in every one of five runs, each time in another class, and what it cut off passed in another run or in a fresh process; put together 6,975 tests, 0 failed, 213 skipped, 990 classes; `lintDebug` 0 errors, 238 warnings; `bundleRelease` OK, 67.9 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-27 (F868-F875: suite in five parts on `1815db6c`: 6,967 tests, 1 failed (`EditTextDialogSwitchLineTest`, the known occasional failure, R422; passed alone), 213 skipped, 989 classes; the feature part then ran again whole on `0d42216a` (one test file changed since): 1,067 tests, 0 failed, so not one clean pass; `lintDebug` 0 errors, 238 warnings; `bundleRelease` OK, 67.9 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-27 (Edit text F948-F957: full suite in five parts on `ea924ce0`: 6,930 tests, 0 failed, 209 skipped, no test file without a result (the scanner part's test process was ended once by the known native abort and ran again whole); `lintDebug` 0 errors, 238 warnings; release bundle built, 67.9 MB, and sideload arm64 49.4 MB, both unsigned and not for upload, R8 keep check PASS, 16 KB alignment 0 misaligned. Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-27 (F908-F947 on `801bda6f`: full suite in five parts on `1f29a467`: 6,866 tests, 4 failed (one Crop layout check in four variants), 209 skipped; after the fix `801bda6f` (one screen file) the `feature.tools` part and the rest part ran again: 3,103 tests, 0 failed, so not one clean pass of the whole suite; `lintDebug` 0 errors, 238 warnings; release bundle built, 67.8 MB, and sideload arm64 49.4 MB, both unsigned and with `allowMissingPolicy` (not for upload), R8 keep check PASS, 16 KB alignment 0 misaligned. Not run: a phone, the scan bench, CI.) Then merged with F867 as `b77faee9`: the `feature.tools` part and the other feature parts ran on it: 2,696 tests, 1 failed (`DocumentPageLayoutTest.theFolderChipOpensMoveToFolder`, Compose not idle in 60 s; passed alone), and the feature part ran again whole, 1,058 tests, 0 failed; lint and release build of the merge: see the next entry or commit. Of the merge `b77faee9`: `lintDebug` 0 errors, 238 warnings, release bundle 67.8 MB and sideload built, R8 keep check PASS, 16 KB 0 misaligned.
Last updated: 2026-12-27 (F867: suite in five parts on `bb99020b`, not one clean pass: `R7cLayoutTamilTest.straightenAt200` ran out of its 30 s once (passed alone), and part 4's test process aborted twice (known `FloatBuffer`/`LongBuffer` fault); parts 1 and 4 then ran again whole and passed: together 6,752 tests, 0 failed, 209 skipped, 967 classes; `lintDebug` 0 errors; `bundleRelease` OK, 67.8 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-26 (F907 on `54079e28`: full suite in one clean pass on `d5d2f73a` (with run 14 merged): 6,736 tests, 0 failed, 209 skipped; `lintDebug` 0 errors, 239 warnings; release bundle built, 67.8 MB, R8 check and 16 KB check good. Then merged with run 15 as `795844f2`: 179 tests of the parts both batches touch, 0 failed; the full suite, lint and release build were not run again on that merge. Nothing was run on a phone.)
Last updated: 2026-12-26 (run 15, F865 and F866: suite in five parts on `ce50f469`, part 4 run again whole after the known `FloatBuffer` abort of its test process: together 6,745 tests, 0 failed, 209 skipped, 965 classes, not one clean pass; `lintDebug` 0 errors; `bundleRelease` OK, 67.8 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-26 (run 14, F859-F864, with F904-F906 merged: suite once in five parts on `1491320a` plus part 4 again after a test process crash: together 6,734 tests, 2 failed, 209 skipped, not one clean pass; both failed classes passed alone; `lintDebug` 0 errors. `3bc0874e` then fixes both test faults (test files only): the whole `feature.tools` and `imaging` parts ran again there, 2,966 tests, 0 failed, 6 skipped, lint 0 errors; `bundleRelease` on `3bc0874e` OK, 67.8 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. See "Latest results (2026-12-26, run 14)". Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-26 (F904-F906 on `3f14791c`: full suite in five parts, 6,656 tests, 209 skipped, 2 failed (`CompressCustomTargetTest` and one row of `ToolPagesLayoutSweepTest`, screens not changed here); both classes passed twice when run again alone, so not one clean pass; `lintDebug` 0 errors, 239 warnings; release bundle built, R8 check and 16 KB check good. Nothing was run on a phone.)
Last updated: 2026-12-25 (run 13, F855-F858: suite once in five parts on `6d2da6bf` plus the 32 classes lost or cut off in a test process crash run again: together 6,641 tests, 0 failed, 203 skipped, not one clean pass; `lintDebug` 0 errors. See "Latest results (2026-12-25, run 13)". `bundleRelease` on `6d2da6bf` OK, 67.7 MB, unsigned, R8 keep check PASS. Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-24 (run 12, F851-F854: suite once in five parts on `1eb9797a` plus the 31 classes lost in a test process crash run again: together 6,589 tests, 0 failed, 204 skipped, not one clean pass; `lintDebug` 0 errors on `cb56f9a6`, which fixes the 1 error found on `1eb9797a`. Also recorded: the check of the merged and pushed run 11, `c8ae8c19`. See "Latest results (2026-12-24, run 12)". `bundleRelease` on `cb56f9a6` OK, 67.7 MB, R8 keep check PASS, 16 KB alignment good. Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-24 (run 11, F846-F850, on `7783335a`: suite once in five parts plus part 4 again after a test process crash: together 6,487 tests, 1 failed, 203 skipped, from two runs and not one clean pass; `lintDebug` 0 errors. The bundle built on `d4f6803b` must not be used for the closed test, F846. See "Latest results (2026-12-24, run 11)". Not run: a phone, a release build, the scan bench, CI.)
Last updated: 2026-12-24 (run 10 merged with F819-F821, `7ed91aef`: full suite in five parts: 6,443 tests, 1 failed, 203 skipped, no test file without a result; `lintDebug` 0 errors; the SQLite open error did not come back. The failure was timing in `EditPdfShellTest` (the PDF was read before the check), fixed in `d4f6803b` (test file only), its 23 tests then passed 3 times in a row; the whole suite was not repeated. On `d4f6803b`: `bundleRelease` OK, 67.6 MB, unsigned; R8 keep check PASS. Not run: a phone, sideload build, 16 KB check, scan bench, CI.)
Last updated: 2026-12-24 (run 10, fixes F842-F845 on `b585cdec` to `9e902f9c`: full suite once, in five parts, on `9e902f9c`: 6,441 tests, 201 skipped; 90 failed in part 5 from a native SQLite open error in Robolectric, and part 5 re-run in full passed 1,658 with 0 failures; lint 0 errors. So not one clean full run. See "Latest results (2026-12-24, run 10)". Not run: a phone, a release build, the scan bench, CI.)
Last updated: 2026-12-24 (own scanner is the default again F819, launch papers and store screenshots F820, scan-bench baselines F821: full suite on `54fec5a5` (with run 9 of another session merged), in five parts: 6,351 tests, 1 failed, 203 skipped, no test file without a result; the failed one, `SharedOtherFilesTest` (a PDF and a document shared together), passed when its class ran again alone; the cause was test order (an earlier test left App Lock on), fixed in `736029ae`; `lintDebug` 0 errors, 233 warnings; `bundleRelease` 67.6 MB (`allowMissingPolicy`, not for upload), sideload arm64 49.2 MB unsigned, R8 keep check PASS, 16 KB alignment 0 misaligned. `check-floors.sh --update` wrote new filter baselines. Not run: a phone, CI.)
Last updated: 2026-12-24 (run 9, fixes F836-F841 on `4349609e` to `736029ae`: full suite once, in five parts, on `1859ddfd` (run 9 merged with the other session's Edit PDF additions F814-F817 and fold cut F818): 6,359 tests, 1 failed, 0 errors, 201 skipped, no test file without a result; lint 0 errors. The failure was a set-up fault in this run's own new `SharedOtherFilesTest`, fixed in `736029ae` (test file only); after it only part 5 ran again (1,634 tests, 0 failed), not the whole suite or lint. See "Latest results (2026-12-24, run 9)". Not run: a phone, a release build, the scan bench, CI.)
Last updated: 2026-12-24 (Document mode cuts an open book at the fold, F818: full suite on `bc588090`, in five parts: 6,263 tests, 0 failed, 201 skipped, no test file without a result (the scanner part was ended once by the known native `FloatBuffer` crash and ran again); `lintDebug` 0 errors, 233 warnings; `bundleRelease` 67.5 MB (`allowMissingPolicy`, not for upload), sideload arm64 49.1 MB unsigned, R8 keep check PASS, 16 KB alignment 0 misaligned. Scan bench: all 8 page-finder gates kept, the two new fold ones included (13 of 13 flat pages whole, 4 of 4 books cut); DocScanner dev 112 found, 107 within 2 %; SmartDoc dev 584 and 565; `check-floors.sh` still exits 1 for the stale filter baselines (R381). Not run: a phone, CI.)
Last updated: 2026-12-24 (Edit PDF on scans F814, tables without rules F815, pictures F816, review fixes F817: full suite on `8ef7886f` (the three Edit PDF additions and their review fixes, merged with run 8 of another session, F830-F835), in five parts: 6,263 tests, 0 failed, 201 skipped, no test file without a result; `lintDebug` 0 errors, 233 warnings; `bundleRelease` 67.5 MB (`allowMissingPolicy`, not for upload), sideload arm64 49.1 MB unsigned, R8 keep check PASS, 16 KB alignment 0 misaligned. Before the merge: the Edit PDF area (`feature.tools.edit.*`, `imaging.doc.*`, `ArchitectureRulesTest`) on `32dd01ab` 491 tests, 0 failed. Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-24 (run 8, fixes F830-F835 on `4a317319` to `e9b47a4b`: unit suite in five parts on `e9b47a4b`: 6,184 tests, 1 failed, 0 errors, 201 skipped; the failed class passed alone; lint 0 errors, 14 warnings. See "Latest results (2026-12-24, run 8)". Not run: a phone, a release build, the scan bench, CI.)

Last updated: 2026-12-24 (Google's scanner as the default F812, the plan switch F813: full suite on `5f11af33` (this batch merged with run 7 of another session, F806-F811), in five parts: 6,117 tests, 0 failed, 201 skipped, no test file without a result; `lintDebug` 0 errors, 232 warnings; `bundleRelease` 67.4 MB (`allowMissingPolicy`, not for upload), sideload arm64 49.1 MB unsigned, R8 keep check PASS, 16 KB alignment 0 misaligned; the release manifest has no billing permission. Before the merge the same batch alone (`c2b80845`): 6,058 tests, 0 failed, lint 0 errors, release build good. Not run: a phone, the scan bench, CI.)
Last updated: 2026-12-24 (run 7, fixes F806-F811 on `d0169045` to `b23ac015`: unit suite in parts on `b23ac015`: 6,108 tests, 1 failed, 0 errors, 201 skipped; the failed class passed alone; lint 0 errors. See "Latest results (2026-12-24, run 7)". Not run: a phone, a release build, the scan bench, CI.)

Last updated: 2026-12-24 (dark mode F805 with the theme switch, merged with run 6: full suite on `bc41244b` (the dark mode batch merged with run 6 of another session, F800-F804), in five parts: 6,050 tests, 2 failed, 201 skipped, no test file without a result. Both failures were in `ViewerFirstPageOrderTest` (`theFirstPageIsDrawnBeforeThumbnailsAndPageSizes`, `aOnePagePdfIsDrawnAndReported`: the first page was opened twice, once for its quick picture and once for the sharp one, where one opening is expected). On the same commit the class alone passed (12 tests), the viewer, recycle bin and document packages together passed (419), and the whole part of the suite the class runs in passed when run again (930 tests, 0 failed): it shows only under the load of the full run (R383). Before the merge, the full suite on `cfd8932d` had 6,030 tests and 1 failed, `EnhanceImagePageSmallScreenTest.tamil2`: a slider of exactly 44 dp measured 43.99997 after the page moved one pixel; the check now allows 43.9 (`71c73f28`, that class 5 tests, 0 failed). `lintDebug` on `bc41244b` 0 errors, 232 warnings; `bundleRelease` 67.4 MB (`allowMissingPolicy`, not for upload), sideload arm64 49.1 MB unsigned, R8 keep check PASS, 16 KB alignment 0 misaligned. Scan bench on `37acb5a9`: every page-finder floor kept; the filter floors differ from stale baselines (R381). Not run: a phone, CI.)
Last updated: 2026-12-24 (run 6, fixes F800-F804 on `8016a520` to `c6489c36`: full suite and lint once on `8974df8f`: 5,994 tests, 2 failed, 0 errors, 201 skipped; lint 0 errors (SARIF 245 results, none at error level). See "Latest results (2026-12-24, run 6)". Not run: a phone, a release build, the scan bench, CI.)
Last updated: 2026-12-24 (viewer bars F795, review fixes F796, speed F797, kept PDF pictures F798, name fix F799: full suite on `e5d78260`, in five parts: 6,029 tests, 1 failed, 201 skipped, no test file without a result. The failure, `EveryEditorAsksBeforeLeavingTest.saveSavesAndDoesNotLeaveOnItsOwn[straighten]` (a 60 s wait that ran out while two test workers shared the machine), passed when its class was run again alone on the same commit: 80 tests, 0 failed. Two earlier full runs the same day each had one failure of their own, both fixed before this run: a tablet test that looked for Share in the viewer's old place, and the ID copy test that expected the old creator name; one run hit the known Compose flake "recordModificationsOf and applyChanges concurrently" in `A11yToolsTest`, after which the filter tiles were made to write their state on the main thread only. `lintDebug` 0 errors, 232 warnings; `bundleRelease` 67.4 MB (`allowMissingPolicy`, not for upload), sideload arm64 49.1 MB unsigned, R8 keep check PASS, 16 KB alignment 0 misaligned. Not run: a phone, the scan bench floors, CI.)

Last updated: 2026-12-24 (better scanning F794 and private names F793: full suite on `a3b6f250`, in five parts: 5,974 tests, 0 failed, 201 skipped, no test file without a result; `lintDebug` 0 errors, 231 warnings; `bundleRelease` 67.3 MB (`allowMissingPolicy`, not for upload), sideload arm64 49.1 MB unsigned, R8 keep check PASS, 16 KB alignment 0 misaligned; page finder bench (before the last change to the page shape, which it does not use): "extra noml hard" floors kept, DocScanner val 112 found and 101 within 2 %, SmartDoc dev 584 and 565. Not run: a phone, the filter bench, CI.)

Last updated: 2026-12-23 (design ideas F788-F792, merged with F787: full suite on `c471eb94`, in five parts: 5,946 tests, 0 failed, 201 skipped, no test file without a result; `lintDebug` 0 errors, 231 warnings; `bundleRelease` 67.3 MB (`allowMissingPolicy`, not for upload), sideload arm64 49.0 MB unsigned, R8 keep check PASS, 16 KB alignment 0 misaligned. Not run: a phone, scan bench, CI.)

Last updated: 2026-12-23 (review fixes F787: full suite on `2e01a2b`, in five parts: 5,872 tests, 0 failed, 201 skipped, no test class without a result; `lintDebug` 0 errors, 232 warnings; source audit passed; release build: `assembleRelease` (sideload) and `bundleRelease` 67.3 MB (`allowMissingPolicy`, so not for upload) built, R8 keep check passed. Not run: a phone, 16 KB alignment check, scan bench, CI. In a cloud container the Maven Central mirror script must also cover the root `buildscript` repositories: `allprojects { buildscript.repositories.mirror() }`.)
Last updated: 2026-12-22 (crop fix F785 and unfinished work F786: full suite on `441833f6`, in five parts (the scanner part was cut off by low memory once and run again): 5,860 tests, 0 failed, 201 skipped, no test file without a result; `lintDebug` found one error in a test file there, fixed in `00b21b89`: 0 errors, and `KeptWorkStoreTest` passes again; release build on `441833f6` (the later commit touches a test only): `bundleRelease` 67.3 MB (with `allowMissingPolicy`, not for upload), sideload arm64 49.0 MB unsigned, R8 keep check PASS, 16 KB alignment 0 misaligned. Not run: a phone.)

Last updated: 2026-12-22 (scan filters F783 and small loaders F784: full suite on `332818d0`, run in five parts after one run was cut off by low memory: 5,827 tests, 0 failed, 201 skipped, no test file without a result; `lintDebug` 0 errors, 232 warnings; filter floors unchanged and page-finder floors kept (6 gates; DocScanner and SmartDoc skipped, photos not downloaded). Release build on `a876020d`: `bundleRelease` 67.3 MB (built with `allowMissingPolicy`, so not for upload) and the sideload APKs (arm64 49.0 MB, unsigned) built, R8 keep check PASS; two earlier tries stopped for lack of memory. Not run: a phone.)

Last updated: 2026-12-22 (loading animation F782 on `16ec6253`: design system, core UI, viewer, Edit PDF, redact, page, image and convert tool tests in three parts, 825, 0 failed, 2 skipped; the full suite, lint, a release build and a phone were not run for it)

Last updated: 2026-12-22 (dd2f8777, library updates: Full suite on `8787777a`: 5,808 tests, 1 failed (F781, fixed since), 201 skipped; `lintDebug` 0 errors there. On `dd2f8777` only the viewer, lock and launch tests were re-run: 201, 1 failed (Compose test-tool threading error, passed when repeated). The library commit's test bundle built, R8 check and 16 KB alignment passed. Not run: a phone.)

Last updated: 2026-12-22 (addb41bb: Full suite on `74317a2e`: 5,808 tests, 2 failed (one real, F779; one test that checked too early), 201 skipped; both fixed in `0a31e81c` and all tools tests re-run there: 1,435, 0 failed, 3 skipped; the full suite was not repeated after that fix. `lintDebug` 0 errors on `74317a2e`. Not run: a release build, a phone.) Earlier: 2026-12-21 (load test for the `UncaughtExceptionsBeforeTest` flake: 5 more full runs of 4,800 tests, each with two CPU-burning processes alongside, all 0 failures and nothing in `app/build/leaked-coroutines.log`. With the earlier runs, 1 failure in about 14 full runs; not reproduced, cause unknown; decision: leave it, the logger stays in and names the code if it recurs. Earlier: 2026-12-21 (hunt for the `LicenceScreenTest` / `UncaughtExceptionsBeforeTest` flake of 2026-12-20: 4 more full runs of 4,800 tests with a leak logger, all 0 failures, no leak recorded; not reproduced, culprit unknown. A test-only logger now stays in: `app/src/test/java/com/example/scanpro/diagnostics/LeakedCoroutineLogger.kt` plus its service file; it appends any unhandled coroutine exception to `app/build/leaked-coroutines.log`. If a full run fails with `UncaughtExceptionsBeforeTest`, read that file first (and copy `app/build/test-results` aside before any re-run). Earlier: 2026-12-20 (repeat full unit suite on `af36d713`: 4,800 tests, 201 skipped, 0 failures; the LicenceScreenTest leaked-exception failure of the run before did not recur and its cause is still unknown. Earlier: 2026-12-20 (full unit suite on `af36d713`, the pushed and released code: 4,800 tests, 1 failure, `LicenceScreenTest.parserRejectsMissingTextAndEmptyAndWrongSchema` with `UncaughtExceptionsBeforeTest`: an uncaught coroutine exception left by an EARLIER test in the same test process was reported on this one; the class passes alone (EXIT 0). Which test left it is NOT known: the single-class re-run replaced the result files before the cause was read. First seen in this run; if it recurs, copy `app/build/test-results` aside before any re-run and read the suppressed exception. Earlier: 2026-12-20 (release builds on `c3e5560f`, gestures batch included: `bundleRelease` 66.0 MB (unsigned test build), R8 keep check PASS; sideload arm64 APK 48.3 MB; 16 KB check 10 libraries, 0 misaligned, zipalign OK; bundle 16 KB check not run (no bundletool here). Earlier: 2026-12-20 (gestures batch on `0d5f3334`: full unit suite 4,800 tests; run 1 killed for memory (exit 137), run 2 had 1 failure (DocEditViewModelTest restore wait, fixed and re-run alone); ScanSavedSuccessTest fixed for shared haptics; full suite not repeated after the last test-only fix; `lintDebug` clean. Covers F766. Before it, release builds on `66f37706`: `bundleRelease` 65.9 MB, R8 keep check PASS, arm64 APK 48.3 MB, 16 KB check 10 libraries 0 misaligned. Nothing run on a device. Earlier: 2026-12-19 (leftover fixes on `77ed2068`: full unit suite 4,756 tests, 0 failed; `lintDebug` clean. Covers F765. Release bundle not rebuilt after this commit. Nothing run on a device. Earlier: 2026-12-19 (release builds on `04c62008`: `bundleRelease` 65.9 MB (unsigned test build), R8 keep check PASS; sideload `assembleRelease` arm64 48.2 MB; 16 KB check on arm64: 10 libraries, 0 misaligned, zipalign OK; bundle 16 KB check not run (no bundletool here). Nothing run on a device. Earlier: 2026-12-19 (UI round: full unit suite 4,742 tests, 1 failure (ScanJourneyUxLayoutTest.aTipShowsOnceEver; passes alone, test made to reset and wait, class re-run 8/0); `lintDebug` 1 error fixed (FileItem Just now string) and re-run clean, FileItem/RecentTime tests re-run; full suite not repeated after those two small changes. Covers F761-F764. Nothing run on a device. Earlier: 2026-12-19 (whole-app review fixes: full unit suite 4,682 tests, 2 failures (ScanSavedSuggestionsTest, SignModeLayoutTest: timing, both pass alone); `lintDebug` clean. Covers F758-F760. Nothing run on a device. Earlier: 2026-12-19 (Edit PDF review fixes: full unit suite 4,638 tests, 0 failed; `lintDebug` clean. Covers F757. Nothing run on a device. Earlier: 2026-12-19 (release builds on `61923ebf`: `bundleRelease` 65.8 MB (unsigned test build), R8 keep check PASS against the fresh mapping.txt (13,539 classes); sideload `assembleRelease` arm64 48.2 MB, universal 112.0 MB; 16 KB check on arm64: 10 libraries, 0 misaligned, zipalign OK; bundle 16 KB check not run (no bundletool here). Nothing run on a device. Earlier: 2026-12-19 (Edit PDF R7: full unit suite 4,628 tests, 1 failure (ScanSavedSuggestionsTest, timing; passes alone); `lintDebug` clean. Covers F756. Nothing run on a device. Earlier: 2026-12-19 (Edit PDF R6: full unit suite 4,621 tests, 0 failed; `lintDebug` clean. Covers F755. Nothing run on a device. Earlier: 2026-12-19 (Edit PDF R5: full unit suite 4,600 tests, 0 failed; `lintDebug` clean. Covers F754. Nothing run on a device. Earlier: 2026-12-19 (Edit PDF R4: full unit suite 4,585 tests, 1 failure (ToolsPickStepHiltTest, timing; passes alone); `lintDebug` clean. Covers F753. Nothing run on a device. Earlier: 2026-12-19 (Edit PDF R2-R3 and leftovers: full unit suite 4,558 tests, 2 failures fixed (architecture import; SignModeLayoutTest timing, passes alone) and re-run; `lintDebug` clean. Covers F750-F752. Nothing run on a device. Earlier: 2026-12-19 (Stamp & watermark merge: full unit suite 4,477 tests, 1 timeout under load in R7cLayoutTest which passes alone 6/6; `lintDebug` clean. Covers F749. Nothing run on a device. Earlier: 2026-12-19 (round 7: full unit suite 4,456 tests, 1 failure fixed (SliderNamesTest) and re-run; `lintDebug` clean. Covers F745-F748. Nothing run on a device. Earlier: 2026-12-19 (round 6: full unit suite 4,384 tests, 201 skipped, 0 failures; `lintDebug` clean. Covers F741-F744. Nothing run on a device. Earlier: 2026-12-19 (round 5: full unit suite 4,354 tests, 1 failure fixed and re-run (FillStampsEditorTest); `lintDebug` clean. Covers F737-F740. Nothing run on a device. Earlier: 2026-12-19 (round 4: full unit suite 4,288 tests, 201 skipped, 0 failures; `lintDebug` clean. Covers F733-F736. Nothing run on a device. Earlier: 2026-12-18 (round 3: full unit suite 4,220 tests, 201 skipped, 0 failures; `lintDebug` clean. Covers F730-F732. Nothing run on a device. Earlier: 2026-12-18 (round 2: full unit suite 4,194 tests, 201 skipped, 0 failures; `lintDebug` clean. Covers F725-F729. Nothing run on a device. Earlier: 2026-12-18 (round 1: full unit suite 4,158 tests, 201 skipped, 0 failures; later settings/scanner fixes re-tested with their classes; `lintDebug` clean. Covers F720-F724. Nothing run on a device. Earlier: 2026-12-18 (full unit suite on `44908782`: 4,109 tests, 201 skipped, 0 failures; `lintDebug` clean. Covers F701-F719. Release bundle not rebuilt; nothing run on a device. Earlier: 2026-12-18 (full unit suite on `c874e00e` plus focused overlay and `InitOrderTest` runs and `lintDebug` on `b0fca7b1`: 3,912 tests, 201 skipped, 0 failures, lint clean. Covers F698 crash fix, F699 Edit PDF review fixes, F700 camera highlight. Release bundle not rebuilt for this push; nothing run on a device. Earlier: 2026-12-18 (full unit suite + `lintDebug` on `d86d8627`: 3,898 tests, 201 skipped, 0 failures, lint clean. Covers F695-F697, Edit PDF round 2. Pushed at the owner's request with the round's Opus review findings M1-M3 (privacy) open and being fixed (R342). Release bundle not rebuilt for this push. Nothing run on a phone). Previous: 2026-12-18 (full unit suite on `bad60545`: 3,818 tests, 202 skipped, 0 failures; `lintDebug` clean on the same code (run alone); release bundle 63.8 MB (unsigned test build) and R8 keep check PASS; doc links 0 new; quality audit PASS. Covers F688-F694: round 6 (layout polish, every PDF tool on its page, resume keeps edits, backup leftovers, app lock own trips, screen-off receiver fix for API < 33 found by LaunchSmokeTest) and Edit PDF round 1. Two earlier full runs were killed for lack of memory (exit 137); the idle Kotlin compile daemon (3.3 GB) was stopped before the clean run. Nothing run on a phone). Previous: 2026-12-18 (full unit suite on `050d13a7`: 3,726 tests, 201 skipped, 0 failures; `lintDebug` run alone, clean; release bundle 63.8 MB (unsigned test build) and R8 keep check PASS; doc links 0 new; quality audit PASS. Covers F682-F687: gallery staging, camera diagnostics and sweeps, tool pages for six tools, Edit PDF toolbar, pen-ink remover, stamps, suggested folder, round 5 review fixes. Nothing run on a phone). Previous: 2026-12-18 (full unit suite + `lintDebug` on `56701a76`: 3,574 tests, 200 skipped, 0 failures, lint clean; release bundle 63.7 MB (unsigned test build) and R8 keep check PASS; doc links 0 new; quality audit PASS. Covers F676-F681: receipts and Export expenses, name suggestions, date reminders, document page, table review, folders, one search, round 4 review fixes. Nothing run on a phone). Previous: 2026-12-18 (full unit suite + `lintDebug` on `dbd95a01`: 3,414 tests, 200 skipped, 0 failures, lint clean; release bundle 63.5 MB (unsigned test build) and R8 keep check PASS; doc links 0 new; quality audit PASS. Covers F671-F675: save hand-off, keep using the app, phone-brand stability, Files and Home, round 3 review fixes. Nothing run on a phone). Previous: 2026-12-17, night (full unit suite + `lintDebug` on `2b873dc8`: 3,296 tests, 195 skipped, 2 failures, both fixed and re-run: `ArchitectureRulesTest` (core/ui/FileItem imported a feature helper; moved to `core/ui/RecentTime.kt`) and `FillScanEditorTest` (timing flake: passes alone); lint clean; release bundle 63.4 MB (unsigned test build) and R8 keep check PASS; doc links 0 new; quality audit PASS. Covers F665-F670 (UX round 2, owner decisions, wording, review fixes). Combining `bundleRelease` with lint in one Gradle call ran R8 out of heap; run it alone. Nothing run on a phone). Previous: 2026-12-17 (full unit suite + `lintDebug` on `99507a2f` (plus the `d5bc6b62` lint fix, its lint and affected tests re-run): 3,156 tests, 195 skipped, 0 failures; lint clean after the fix; release bundle 63.3 MB (unsigned test build) and R8 keep check PASS on `d5bc6b62`; doc links 0 new; quality audit PASS. Covers F656-F664 (debate fixes, Tools pick sheet and Files > Processed, Indian-language tools, UX wave 1, gentler Enhance, review batch 3 fixes). Two earlier full runs were killed by the kernel for lack of memory while helper builds ran (exit 137); idle scan-bench Gradle/Kotlin daemons were stopped before the clean run. Nothing run on a phone). Previous: 2026-12-17 (full unit suite + `lintDebug` on `72ef18dc` plus the `BookSpreadStoreTest` age fix: 3,053 tests, 191 skipped, 0 failures, lint exit 0, after F645-F655 (deferred text reading, review redesign, ID/passport camera, tools polish, Google full mode, filter fidelity, whole-app debate fixes); scan-bench floors unchanged on `67a9a22c`; release bundle built (`bundleRelease`, unsigned test build, 63.2 MB) and R8 keep check PASS; nothing run on a phone). Previous: 2026-12-16 (full unit suite + `lintDebug` on `2dd03a2f`: 2,811 tests, 177 skipped, 0 failures, lint exit 0, after F639 (filters after Enhance), F640 (bicubic curved pages; High PDF pass-through built, off), F641 (after-scan and wiring, Google pages follow review setting, gallery default look); first full run had 4 failures in two new tests (OpenCV loaded in a second Robolectric sandbox; a string assertion that depended on test order), fixed in `2dd03a2f`; imaging tests 779 pass; scan-bench floors (enhance, stage2, marks) updated as an intended change. Not run: `connectedDebugAndroidTest`, anything on a phone. Earlier the same day: full unit suite + `lintDebug` on `bfa86d1b`: 2,778 tests, 177 skipped, 0 failures, lint exit 0, after F636 Auto enhance ink cap, F637 design review fixes, F638 code-review fixes; imaging tests 779 pass with the 4 enhanced goldens re-accepted; `scan-bench` floors updated (enhance, marks) as an intended change; screenshot tests re-rendered (245 PNGs) for the design review. Not run: release bundle until after this entry, `connectedDebugAndroidTest`, anything on a phone. Earlier, 2026-12-13: camera quality chips removed: camera/scanner/string/translation unit tests and `lintDebug` pass, full suite and release bundle not re-run after it; Home "Scan with Google" button removed; scanner engine options renamed to "Google AI Scanner" and "ScanAnyTime Scanner"; Settings footer ML Kit sentence removed; F635. Full `lintDebug` + unit suite on the tree: 2,750 tests, 177 skipped, 1 failure: `PageToolsAuditFixesTest.removeWatermarkStopsWhenCancelledMidScan` (lateinit race in the test; two re-runs of the class passed, so treated as flaky, not fixed); lint clean. NOT run: release builds since `f49a6667`, `connectedDebugAndroidTest`, any phone check) Earlier: 2026-12-13 (launch animation shows the new icon, colours unchanged; system splash uses `@mipmap/ic_launcher`, `ic_launcher_splash.xml` removed, F635. Full unit suite 2,750 tests, 177 skipped, 0 failures; the first lint run failed on a leftover `drawable-night/ic_launcher_splash.xml` (no base declaration), which was removed, then `lintDebug` plus the launch tests (`LaunchIntroTest`, `LaunchWordmarkLayoutTest`, `LaunchSmokeTest`) exit 0 (the full suite was not repeated after the file removal, which touches no code). Real animation frames rendered and viewed. NOT run: release builds since `7b3b38c8`, `connectedDebugAndroidTest`, any phone check) Earlier: 2026-12-13 (name decision: app name ScanAnyTime everywhere in the app, Play title "Document Scanner - ScanAnyTime"; F635. Run on the working tree on top of `32e0e866` (committed after this run): `:app:lintDebug :app:testDebugUnitTest` exit 0, 2,750 tests, 177 skipped, 0 failures; the screenshot render (`-Pscanpro.screenshots=true`, `ScreenScreenshotTest`) and `:app:assembleDebug` ok; `aapt2 dump badging` on the debug APK: application-label `ScanAnyTime`, package `com.scanpro.android.debug`, versionCode 8. Earlier in the session `BrandLockupLayoutTest` failed twice (2,750 tests, 2 failures) because the Home wordmark could clip at 200% font size; fixed by capping the font scale in `BrandWordmark` and shrinking to fit. NOT run after this change: `assembleRelease`, `bundleRelease`, `r8-keep-check.py` (the last full release run was on `32e0e866`; this change only touches strings, one composable and the icon layers), `connectedDebugAndroidTest`, any phone check.)

Last updated: 2026-12-13 (merged tree with the other session's F624 review fixes and the merge-marker fix: full suite 2,738 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors (first compile of F624); NOT run: a phone (R319, R320), release gate. After F626–F627 (Save to the original uncancellable, notification refusal, Edit PDF hint, bench floor check, Tools hand-over and organiser tests): full suite 2,736 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors (`daad554d`); NOT run: a phone, release gate. After F622–F623 (bug hunt: library copy and recovery, auto-capture, book spread): full suite 2,724 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors (`38f4cbe8`); NOT run: a phone (R319), release gate. After F614–F618 (fingerprint pool, DocumentActions, book split line and kept spread, Hilt test harness): full suite 2,719 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors (merged tree, `c1f90612`); NOT run: a phone (R315), release gate. After F613 (Tools screen state holder), on the tree merged with the other session's detector change: full suite 2,708 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors; NOT run: a phone (R313, R314), release gate. After F612 (camera and document screen state holders, Tools landing through ToolUiPrefs): full suite 2,681 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors; NOT run: a phone (R313), release gate. After F611 (R307 library kept on mid-session corruption, R310 source audit, R311 helpers to core/util and qualified-name rule): full suite 2,634 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors; `scripts/ci/scanpro-quality-audit.py` PASS; NOT run: a phone (R312), release gate. After F610 (about 1,780 inline fully-qualified names replaced with imports): full suite 2,629 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors. The first run after a container restart had two failures: `ArchitectureRulesTest` (two cross-layer uses in `imaging/` the clean-up had turned into imports, put back fully qualified, R311) and `AnnotateSessionTest.aSmallSessionStaysInTheSavedState` once (timing; passed alone and in the final run). NOT run: a phone, release gate. After F609 (structure step 8, settings stores): full suite 2,629 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors. The first run died with the native JVM abort (`Class not found: java/nio/FloatBuffer`, exit 134) after 105 passing tests, not a test failure; the re-run passed. `scripts/ci/scanpro-quality-audit.py` fails with the same five errors before and after (R310). NOT run: a phone, release gate. After F607 and F608 (helper-agent batches: form restore, dark Tools panels, star amber, thumbnails, preview helper, auto-capture, book spine, crop side handles, receipts, detection priority): full suite 2,622 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors; NOT run: a phone, real books or receipts, release gate. After F606 (structure plan steps 5 to 7, move-only): full suite 2,588 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors; release gate (16 KB bundle, R8 keep check) NOT run, no phone. After F605 (small UX items, animation durations on the motion tokens): full suite 2,588 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors; motion NOT seen (no phone), TalkBack not run. After F604 (black-and-white pages as 1-bit pictures in the PDF): full suite 2,588 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors; bench on synthetic pages only, NOT run: a real scan, a phone, other PDF viewers. After F603 (storage total on demand, CameraX warm-up after the first frame, intro wording) on the tree merged with the R206 gate revert: full suite 2,585 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors; nothing timed, NOT run: a phone, TalkBack. After F601 and F602 (audit fixes: 200 % text, review Undo, protected-PDF tool bugs, auto-capture, OCR script, CJK text layer, dark mode): full suite 2,584 tests, 177 skipped, 0 failures; `:app:lintDebug` 0 errors. One targeted run before it died with a native JVM abort (SIGABRT, exit 134), not a test failure; the re-run passed. NOT run: a phone, TalkBack. After F598 (contrast test, pill fix, scan review save area): full suite 2,564 tests, 165 skipped, 0 failures; `:app:lintDebug` 0 errors; NOT run: a phone, TalkBack. After F597 (Home polish): full suite 2,562 tests, 165 skipped, 0 failures; `:app:lintDebug` 0 errors; NOT run: a phone, TalkBack. After F596 (UI pass items 1 to 5): full suite 2,562 tests, 165 skipped, 0 failures; `:app:lintDebug` 0 errors; NOT run: a phone, TalkBack. After F595 (card selection motion): full suite 2,562 tests, 165 skipped, 0 failures; `:app:lintDebug` 0 errors. The `ImageToTextPageLayoutTest` flake was a race (the test checked the picture's description before it loaded); the test now waits for it. NOT run: a phone, TalkBack, a signed release. After F594 (undo history saved per document): full suite 2,560 tests, 165 skipped, 0 failures; `:app:lintDebug` 0 errors. An earlier run of the same tree had 1 failure in `ImageToTextPageLayoutTest.boundedPreviewAndTouchTargetsAndTheScriptReachesReadText`, an order-dependent flake that passes alone and on re-run, not investigated; after F593: scan-bench floors run, filter baselines updated, page-finder floors kept; after F592: full suite 2,548 tests, 165 skipped, 0 failures; `:app:lintDebug` 0 errors. One earlier full run died with a native JVM abort after 105 tests and one had 7 real migration-test failures from my first R289 check; both are explained in F592. NOT run: a phone, TalkBack, a fresh signed release build). Earlier entries below.
had ever been built).

## Toolchain

| Tool | Version |
|---|---|
| JDK | 17 or newer |
| Gradle (wrapper) | 9.9.4 |
| Android Gradle Plugin | 9.6.0-alpha08 (raised from alpha06 in `804e698` without a mention in its message; that commit's full unit suite ran on alpha08) |
| Kotlin / Compose compiler | 2.4.21 |
| KSP | 2.3.16 |
| Android SDK | platform 37 (`compileSdk 37`), `targetSdk 37`, `minSdk 24` |

`local.properties` (gitignored) must contain `sdk.dir=<path to Android SDK>`.

## Commands

```bash
./gradlew :app:compileDebugKotlin                 # fast compile check
./gradlew :app:testDebugUnitTest                  # JVM unit tests
./gradlew :app:lintDebug                          # Android lint (config: app/lint.xml)
bash scripts/check-before-push.sh [--release]       # pre-push gates; refuses uncommitted code (F441)
./gradlew :app:bundleRelease                      # Play bundle, R8 on, with :translate as on-demand module
python3 -I scripts/ci/r8-keep-check.py            # after a release build: classes reached by name kept by R8 (F330)
#   gradle.properties already defaults scanpro.allFilesAccess=false and scanpro.privacyPolicyUrl=https://... (F225/F294)
#   a test bundle that will not be uploaded: -Pscanpro.allowMissingPolicy=true (what CI passes)
bash scripts/setup-upload-key.sh                  # once, on the owner's computer: upload key + SCANPRO_* signing values (outside the repo)
./gradlew -Pscanpro.sideload=true :app:assembleRelease   # per-ABI + universal APKs, translation built in
scripts/ci/size-report.sh app/build/outputs/apk/release app/build/outputs/bundle/release   # lists the sizes only, no size limit (F811); fails when there is no arm64 APK
python3 -I scripts/remaining-work.py              # rewrite the open-items block of REMAINING_WORK.md from AUDIT_FINDINGS.md (--check: only compare)
```

Gradle properties:

| Property | Effect |
|---|---|
| `-Pscanpro.sideload=true` | Per-CPU APKs, no dynamic feature (Android disallows both together) |
| `-Pscanpro.bundledMl=true` | ML Kit models inside the APK (~16 MB larger per ABI) instead of Play-services downloads |
| `-Pscanpro.photoDir=<dir>` | Enables `RealPhotoEquivalenceTest` (skipped otherwise) |
| `-Pscanpro.updateGoldens=true` | Rewrites golden images for `MatFiltersGoldenTest` |
| `-Pscanpro.screenshots=true` | Enables `ScreenScreenshotTest` (run it with `--tests '*ScreenScreenshotTest*'`, about 3 min): 12 real screens × light/dark to `app/build/screenshots/*.png`, 1080 × 2400 px (360 × 800 dp at 3x) |
| `-Pscanpro.composeMetrics=true` | Compose compiler metrics in `build/compose_metrics` |
| `-Pscanpro.privacyPolicyUrl=…`, `-Pscanpro.termsUrl=…` | Settings links (hidden when empty) |

CI: `.github/workflows/android.yml` runs the full build (Room schema check, unit tests, lint, `bundleRelease`, sideload build, size report) on pushes to `main` and manual runs; pull requests to `main` (not from the working branch) run the checks, tests and lint only. A push to the working branch starts nothing (set for a private repository, 2026-12-22; `docs/GITHUB_ACTIONS_BUDGET.md`). Docs-only changes are skipped. 45-minute timeout; artifacts only on manual runs or test reports on failure, kept 1 day; the repository variable `CI_PAUSED=true` stops all runs. Not run with these settings; every run since 2026-12-04 ended `startup_failure` (R145).

## Latest results (2027-01-02, F1064-F1085)

- Whole unit suite 7,471 tests, 0 failed, 213 skipped; lint 0 errors; `bundleRelease` 72,939,296 bytes, unsigned; R8 keep check and 16 KB check passed.
- Scan floors with the finder off: every number as before; the filters' as well (run in a copy of the bench against the same sources, because Maven Central refused the OpenCV download in the checkout: HTTP 429). SmartDoc's floor was not judged: the copy holds 417 of its 639 frames. Edit PDF sweep: 950 edits on 105 public PDFs, 0 errors, 167 with something to look at. The scan floors were run before the last change to the finder's own class (F1085), which is not called while it is off. A first whole run had 2 failures: `PdfTranslateFormTest` (a real fault of this run, fixed: F1084) and `CompressCustomTargetTest` (a tap while the page was still loading, as on 2026-12-26: the test waits for it now); a second had 1, `PickedFilePreviewTest` (it took the symbol that stands there while the file is read for the picture: the test waits for the picture now, and passed four times on a busy computer). Nothing was run on a phone.

## Latest results (2027-01-01, F1052-F1059)

- On `1076c05e`: whole suite 7,406 tests, 0 failed, 213 skipped, 1,045 classes, in one pass; `lintDebug` 0 errors, 242 warnings; `bundleRelease` OK, 72.5 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI.

## Latest results (2027-01-01, F1049-F1051)

- Whole suite on `3e8a8a87`, the same app code as `99fa917a`: 7,377 tests, 2 failed, 213 skipped, 1,042 classes, in one pass; both failures are one test, `PickedFilePreviewTest.theHandShowsOnceAndATapOpensTheFile`, whose test clock ran 13 s ahead on a busy computer; the test steps its clock by hand since `99fa917a` and its class passed three times under load, the whole suite was not run again after that; on `99fa917a`: `lintDebug` 0 errors, 242 warnings; `bundleRelease` OK, 72.4 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI.

## Latest results (2027-01-01, F1038, F1046, F1047, F1048)

- Whole suite on `e465261d`: 7,373 tests, 0 failed, 213 skipped, 1,041 classes, in one pass; `lintDebug` 0 errors, 242 warnings; `bundleRelease` OK, 72.4 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI.

## Latest results (2027-01-01, F1035, F1036, F1037, F1039)

- Whole suite on `78515557`: 7,357 tests, 0 failed, 213 skipped, 1,040 classes, in one pass; `lintDebug` 0 errors, 239 warnings; `bundleRelease` OK, 72.4 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI.

## Latest results (2027-01-01, Edit PDF: F1031-F1034)

- Whole suite on `98e200bd`: 7,305 tests, 0 failed, 213 skipped, 1,034 classes; `lintDebug` 0 errors, 238 warnings; `bundleRelease` OK, 72.3 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Two whole runs before it had 2 and 1 failures, tests that did not wait for work on another thread (the two titles by assumption, R442 by reading the page); they wait now. Not run: a phone, CI.

## Latest results (2027-01-01, last of all: F993, F1030)

- Whole suite on `2de36781`: 7,268 tests, 0 failed, 213 skipped, 1,032 classes; `lintDebug` 0 errors, 237 warnings; `bundleRelease` OK, 72.2 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI. `ScanSavedSuggestionsTest` failed now and then on a busy machine; it now waits for the names.

## Latest results (2027-01-01, last: F1001-F1029, both sessions merged)

- Code `65629493`: whole suite on `bcd14823` (this session's work merged with the other's): 7,250 tests, 1 failed, 213 skipped; the one, `ViewerFirstPageOrderTest`, counted a page read twice as two, is mended in this commit and its 13 tests pass (the whole suite was not run again after that test-only change). `lintDebug` 0 errors, 224 warnings; source audit PASS.
- Scan-bench on `bcd14823`: enhance, stage2 and marks unchanged, page-finder floors kept (DocScanner val 112/112 found, 108 under 2 %; SmartDoc dev 589/639, 567 under 2 %). `natural`: four `owner` lines moved slightly; the same run with `SheetFinder` (F986) off gave the old figures, so it is the outline and not a filter; baseline refreshed. Not run: `bundleRelease` (the owner asked to wait), a phone, connected tests.

## Latest results (2027-01-01, later: F990, F991)

- Whole suite on `0cd99c65`: 7,123 tests, 0 failed, 213 skipped, 1,015 classes; `lintDebug` 0 errors, 223 warnings; `bundleRelease` OK, 72.0 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. Not run: a phone, CI.

## Latest results (2027-01-01: F881-F899, F958-F989)

- Whole suite on `7c814345`: 7,117 tests, 1 failure, 213 skipped, 1,015 classes; the failure was a real fault (a Tamil word broken in large text), fixed by F992 in `9c94fd9f`, on which the affected tests were run again (112 tests, 0 failed), not the whole suite. On `9c94fd9f`: `lintDebug` 0 errors, 223 warnings; `bundleRelease` OK, 71.9 MB, unsigned (67.9 MB before: the seven font families added to Edit PDF by the other session are the likely cause, not measured), R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned. A first `bundleRelease` stopped when the build process was lost, most likely out of memory beside other work; run on its own it passed.
- Page finder on the desktop: the owner's envelope 0.77 to 0.98 and 0.70 to 0.96 of the page found, the bill 0.74 to 0.93; 112 DocScanner photos none worse, one better; SmartDoc dev 378 to 379 of 417. Edit PDF: 4,564 trial edits on real PDFs, 0 errors, then 1,446 again on the 34 flagged ones after F989, 0 errors. Not run: a phone, CI.

## Latest results (2026-12-28: F878-F880)

- Suite in five parts: parts 1 to 3 on code `be197b11`, parts 4 and 5 again whole on `e0aec32d` after the page-order fix; together 6,979 tests, 0 failed, 213 skipped, 992 classes, no test process aborted (the first full run, on `be197b11`, had 1 failure, a real fault, fixed by F880); on `e0aec32d` `lintDebug` 0 errors, 238 warnings; `bundleRelease` OK, 67.9 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned.
- Not run: a phone (R424), the scan bench, CI.

## Latest results (2026-12-27: F876, F877)

- Suite in five parts on `a8c49f8c` (code `901ddf17`), not one clean pass: the scanner part's test process was ended by the known `FloatBuffer`/`LongBuffer` abort in every one of five runs, each time in another class, and what it cut off passed in another run or in a fresh process; put together 6,975 tests, 0 failed, 213 skipped, 990 classes; `lintDebug` 0 errors, 238 warnings; `bundleRelease` OK, 67.9 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned.
- Not run: a phone (R423), the scan bench, CI.

## Latest results (2026-12-27: F868-F875)

- Suite in five parts on `1815db6c`: 6,967 tests, 1 failed (`EditTextDialogSwitchLineTest`, the known occasional failure, R422; passed alone), 213 skipped, 989 classes; the feature part then ran again whole on `0d42216a` (one test file changed since): 1,067 tests, 0 failed, so not one clean pass; `lintDebug` 0 errors, 238 warnings; `bundleRelease` OK, 67.9 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned.
- Not run: a phone (R421), the scan bench, CI.

## Latest results (2026-12-27: F867)

- Suite in five parts on `bb99020b`, not one clean pass: `R7cLayoutTamilTest.straightenAt200` ran out of its 30 s once (passed alone), and part 4's test process aborted twice (known `FloatBuffer`/`LongBuffer` fault); parts 1 and 4 then ran again whole and passed: together 6,752 tests, 0 failed, 209 skipped, 967 classes; `lintDebug` 0 errors; `bundleRelease` OK, 67.8 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned.
- Not run: a phone (R418), the scan bench, CI.

## Latest results (2026-12-26, run 15: F865, F866)

- Suite in five parts on `ce50f469`, part 4 run again whole after the known `FloatBuffer` abort of its test process: together 6,745 tests, 0 failed, 209 skipped, 965 classes, not one clean pass; `lintDebug` 0 errors; `bundleRelease` OK, 67.8 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned.
- The new tests were also run with the fixes switched off: 8 of 64 tests failed, as they should; with the fixes on, 0 failed.
- Not run: a phone (R418), the scan bench, CI.

## Latest results (2026-12-26, run 14: F859-F864)

- Full unit suite, once, in five parts on `1491320a` (13:24 to 13:48 UTC, working tree clean): 6,538 tests, 2 failures, 0 errors, 210 skipped; 935 classes, no duplicates. **Not one clean pass:** 2 tests failed and part 4's test process aborted.

| Part | Exit | Tests | Failures | Errors | Skipped | Classes |
|---|---|---|---|---|---|---|
| 1 `feature.tools` | 1 | 1,607 | 1 | 0 | 3 | 212 |
| 2 other `feature` | 0 | 1,035 | 0 | 0 | 0 | 177 |
| 3 `imaging` | 1 | 1,359 | 1 | 0 | 3 | 188 |
| 4 `scanner`, `work` | 1 (test process exit value 134) | 799 | 0 | 0 | 1 | 114 |
| 5 the rest | 0 | 1,738 | 0 | 0 | 203 | 244 |

- The abort: `JniConstants: Class not found: java/nio/FloatBuffer`, the known Robolectric fault (see Known errors); 26 scanner test files (30 classes) had no result. Part 4 run again, whole, with the same settings: exit 0, 995 tests, 0 failures, 0 errors, 0 skipped, 144 classes.
- Together (parts 1, 2, 3 and 5, and part 4 from the second run): 6,734 tests, 2 failures, 0 errors, 209 skipped, 965 classes, no duplicates; no test class is left without a result.
- `3bc0874e` then fixes both test faults (test files only): the whole `feature.tools` and `imaging` parts ran again there, 2,966 tests, 0 failed, 6 skipped, lint 0 errors; `bundleRelease` on `3bc0874e` OK, 67.8 MB, unsigned, R8 keep check PASS, 16 KB alignment 20 libraries, 0 misaligned.
- The two failures on `1491320a`, both fixed in `3bc0874e` and not from this run's commits: `KeptWorkStoreTest.wordsStillInTheLineEditorsSheetAreKeptAndTheCloseButtonDropsThem` (`NoClassDefFoundError`, `PDType1Font`; depends on test order, reproduced) and `PageToolsAuditFixesTest.removeWatermarkStopsWhenCancelledMidScan` (a timing race inside the test, read from the code, not forced). Run again alone: 21 of 21 and 10 of 10 passed.
- `:app:lintDebug` on `1491320a`: exit 0, 0 errors; the report holds 254 results, none an error.
- Per-fix targeted tests: see F859-F864 in `AUDIT_FINDINGS.md`.
- Not run: a phone (R416), the scan bench, CI.

## Latest results (2026-12-25, run 13: F855-F858)

- Full unit suite, once, in five parts on `6d2da6bf` (00:23 to 00:49 UTC, working tree clean): 6,432 tests, 0 failures, 0 errors, 204 skipped; 922 classes, no duplicates. **Not one clean pass:** part 4's test process aborted.

| Part | Exit | Classes | Tests | Skipped |
|---|---|---|---|---|
| 1 | 0 | 208 | 1,582 | 3 |
| 2 | 0 | 173 | 1,007 | 0 |
| 3 | 0 | 186 | 1,346 | 3 |
| 4 (`scanner`, `work`) | 1 (test process exit value 134) | 112 | 779 | 1 |
| 5 | 0 | 243 | 1,718 | 197 |

- The abort: SIGABRT, `JniConstants: Class not found: java/nio/FloatBuffer`, in `ReviewCardLayoutActionTest.atNormalText`, the known Robolectric fault (see Known errors). 31 classes had no result (27 test files, and 4 classes a check by file does not see) and `ReviewCardLayoutActionTest` was cut off in its first test, which is the 1 "skipped" of part 4.
- Those 32 classes run again, one class per test JVM: 210 tests, 0 failures, 0 errors, 0 skipped. This took more than one Gradle run, because the abort came back in several of them. Part 4 with them: 988 tests, 0 failures, 0 skipped.
- Together: 6,641 tests, 0 failures, 0 errors, 203 skipped, 953 classes; no compiled test class is left without a result, except 6 abstract `*Base` classes, which do not run by themselves.
- `ScanReviewStepsLayoutTest`, which `90cf6b80` changed, aborted once in the re-run and in 2 of 8 forced runs on its own; the other 6 passed 26 of 26. Each abort was in its first, older test, not in the new one. Judged not to come from this run's commits (the fault is older and comes and goes); `026d9793` was not run to confirm it.
- `:app:lintDebug` on `6d2da6bf`: exit 0, 0 errors.
- Per-fix targeted tests: see F855-F858 in `AUDIT_FINDINGS.md`.
- Release build on the pushed code `6d2da6bf` (2026-12-25, 01:24 UTC): `bundleRelease` OK, 67.7 MB, unsigned, R8 keep check PASS.
- Not run: a phone (R414), the scan bench, CI.

## Latest results (2026-12-24, run 12: F851-F854)

- Full unit suite, once, in five parts on `1eb9797a` (22:47 to 23:15 UTC, working tree clean): 6,385 tests, 0 failures, 0 errors, 204 skipped; 915 classes, no duplicates. Parts 1, 2, 3 and 5 exited 0. **Not one clean pass:** the test process of part 4 (`scanner`, `work`) aborted with exit value 134, `JniConstants: Class not found: java/nio/FloatBuffer`, the known Robolectric fault (see Known errors).
- The 31 classes lost in the crash (27 test files, and 4 classes a check by file does not see) run again: 204 tests, 0 failures, 0 errors, 0 skipped.
- Both together: 6,589 tests, 0 failures, 0 errors, 204 skipped, 946 classes; no compiled test class is left without a result.
- `:app:lintDebug` on `1eb9797a`: 1 error, `ViewModelConstructorInComposable` in `EditPdfShellTest.kt:418`, from `7bb60cfb`. Fixed in `cb56f9a6` (test file only): `EditPdfShellTest` 24 tests, 0 failures; lint again on that commit: exit 0, 0 errors (23:19:38).
- The full suite was not repeated on `cb56f9a6`.
- Per-fix targeted tests: see F851-F854 in `AUDIT_FINDINGS.md`.
- Release build on the pushed code `cb56f9a6` (23:31 UTC): `bundleRelease` OK, 67.7 MB, unsigned; R8 keep check PASS; 16 KB alignment: 20 64-bit libraries, 0 misaligned.
- Not run: a phone (R411), the sideload build, the scan bench, CI.

## Latest results (2026-12-24, run 11 merged and pushed: `c8ae8c19`)

- Parts 1 to 3: passed.
- Part 4: aborted twice with the known Robolectric `FloatBuffer` crash. It passed with 979 tests, 0 failed, once each test JVM was limited to 40 classes (Gradle `forkEvery = 40` with `maxParallelForks = 2`, in a local init script); it was also faster.
- Part 5: 108 failures from the native SQLite open error; run again it passed in full: 1,689 tests, 0 failed, 197 skipped.
- Lint: 0 errors.
- Not run: a phone, a release build. (The other session's merge `fc885c6c`, which holds this commit, has both suite and release build results below.)

## Latest results (2026-12-24, run 11: F846-F850)

- Full unit suite, once, in five parts on `7783335a` (19:59 to about 20:20 UTC, working tree clean): 6,254 tests, 1 failure, 0 errors, 204 skipped; 903 classes, no duplicates. **Not a clean run:** the test process of part 4 crashed (exit value 134), so 29 test files in `scanner` and `work` had no result.
- Part 4 run again in full, once, same settings: exit 0, 979 tests, 0 failures, 0 errors, 0 skipped, 142 classes.
- Both together (parts 1, 2, 3 and 5 of the first run, part 4 of the second): 6,487 tests, 1 failure, 0 errors, 203 skipped, 934 classes, no test file without a result. These figures come from two runs, not one clean pass.

  | Part | Tests | Failures | Skipped | Classes |
  |---|---|---|---|---|
  | 1 | 1,533 | 0 | 3 | 199 |
  | 2 | 977 | 1 | 0 | 167 |
  | 3 | 1,309 | 0 | 3 | 186 |
  | 4 (run again) | 979 | 0 | 0 | 142 |
  | 5 | 1,689 | 0 | 197 | 240 |

- `:app:lintDebug` on the same commit: exit 0, 0 errors (report stamped 2026-12-24T20:19:51).
- The failure: `EditTextDialogSwitchLineTest.anUnchangedLineSwitchesAtOnce`, `ComposeTimeoutException` after 10 s in the `@Before` set-up, waiting for the page picture; the test body never ran. Its class passed when run again alone, and run 11 touches neither the test nor the main code of `feature/document`. Judged timing; why the picture loaded slowly was not found (R410).
- The crash: SIGABRT, `JniConstants: Class not found: java/nio/FloatBuffer`, during `ReviewCardLayoutActionTamilTest.atNormalText`: the known Robolectric native graphics fault recorded further down in this file. Not fixed.
- Per-fix targeted tests: see F846-F849 in `AUDIT_FINDINGS.md`.
- Not run: a phone (R408), a release build (`bundleRelease`, sideload), R8 keep and 16 KB checks, the scan bench, CI.
## Latest results (2026-12-24, the owner's phone report: F824-F829, F900-F903)

- On `40c3644b` (before the merge with run 11): full suite in five parts, 6,465 tests, 0 failed, 203 skipped.
- On `fc885c6c` (merged with run 11): full suite in five parts, 6,509 tests, 0 failed, 203 skipped, every test file gave
  a result.
- Same commit: lint 0 errors, 236 warnings; `bundleRelease` succeeded (unsigned, 67.7 MB); R8 keep check PASS; sideload build
  succeeded; 16 KB check good for `arm64-v8a` and `x86_64`.
- Remove shadows: 310 of 310 real page photos (202 dev, 108 held) are still judged pages.
- Not run: anything on a phone (R390, R391), the scan bench, CI.

## Latest results (2026-12-24, filters for poor light: F822)

On `22c67f25` (F822 merged with runs 9 and 10):

- Full suite in five parts: 6,447 tests, 0 failed, 203 skipped, every test file gave a result. Two earlier full runs
  (`97ab39dc`, `b427fc5e`) each failed the same 2 cases of `WaitingSharesRestoreTest`: `GalleryImportLookTest` left
  "Review after scan" on Never in the settings the tests share. Not a fault in the app; both tests fixed in `22c67f25`.
- Lint: 0 errors, 234 warnings. `bundleRelease`: succeeded (unsigned); R8 keep check PASS.
- Scan bench, 202 dev pages: 197 byte-identical in Auto, 5 changed; floors updated (`natural` only).
- Not run: anything on a phone (R389); the sideload build and the 16 KB check had not finished when this was written.

## Latest results (2026-12-24, run 10: F842-F845)

- Full unit suite, once, in five parts on `9e902f9c` (17:06 to about 17:28 UTC): 6,441 tests, 90 failures, 0 errors, 201 skipped; 928 classes, no duplicates, no test file without a result. The full run was not clean and was not repeated as a whole; part 5 was, and passed.

  | Part | Tests | Failures | Skipped |
  |---|---|---|---|
  | `feature.tools` | 1,527 | 0 | 3 |
  | other `feature` | 977 | 0 | 0 |
  | `imaging` | 1,301 | 0 | 3 |
  | `scanner` and `work` | 978 | 0 | 0 |
  | the rest (part 5) | 1,658 | 90 | 195 |

- `:app:lintDebug` on the same commit: exit 0, 0 errors (report stamped 2026-12-24T17:27:26; 249 results below error level, not compared with an earlier run).
- The 90 failures: 12 classes, all in `com.example.scanpro.data` (`DocumentRepositoryTest` 20, `FolderRestoreTest` 19, `RepositoryEditsTest` 12, `BackupAllTest` 6, `ImportBackupTest` 6, `ImportScanPipelineTest` 6, `MovedAsideLibraryTest` 5, `ListedFoldersBackupTest` 4, `RepositoryStructureMergeTest` 4, `UnfinishedImportsTest` 4, `ScanNamePreviewTest` 3, `MetadataLockConcurrencyTest` 1), one after another between 17:17:37 and 17:18:27. All have the same error, `android.database.sqlite.SQLiteException: not an error (code 0 SQLITE_OK): Could not register Android SQL functions`, from Robolectric's native `nativeOpen`: the database could not be opened, no assertion failed.
- Run again on the same commit: the 12 classes alone, 0 failures; all of part 5 with the same settings (two JVMs, 2 GB heap), 1,658 tests, 0 failures, 0 errors, 195 skipped. Judged an intermittent failure in one test JVM, not a regression; what sets it off was not found, and a link with test order or timing is not ruled out (R407).
- Per-fix targeted tests: see F842-F845 in `AUDIT_FINDINGS.md`.
- Not run: a phone (R406), a release build (`bundleRelease`, sideload), R8 keep and 16 KB checks, the scan bench, CI.

## Latest results (2026-12-24, run 9: F836-F841)

- Pushed since: code up to `736029ae`, records `057864ca`.
- Full unit suite, once, in five parts on `1859ddfd` (15:03 to about 15:27 UTC): 6,359 tests, 1 failure, 0 errors, 201 skipped; 917 classes, no duplicates, no test file without a result. This is the merged tree: run 9 with the other session's Edit PDF additions (F814-F817, merge `18ba8e00`) and fold cut (F818, merge `a8433090`). The full run was not fully green and was not repeated.

  | Part | Tests | Failures | Skipped |
  |---|---|---|---|
  | `feature.tools` | 1,503 | 0 | 3 |
  | other `feature` | 963 | 0 | 0 |
  | `imaging` | 1,299 | 0 | 3 |
  | `scanner` and `work` | 960 | 0 | 0 |
  | the rest | 1,634 | 1 | 195 |

- `:app:lintDebug` on the same commit: exit 0, 0 errors, 233 warnings (report stamped 2026-12-24T15:26:26).
- The failure: `SharedOtherFilesTest`, "a pdf and a document shared together, the pdf is imported and the document is mentioned" (new in this run). It depends on test order, not on timing: the settings store is one per test JVM and `AppLockRelockTest` leaves the app lock on. It failed in all 3 runs of part 5 without the fix and passed alone 5 of 5. A test set-up fault, not an app fault.
- Fixed in `736029ae` (test file only, no assertion changed): run straight after `AppLockRelockTest`, the class fails without the new line and passes with it. Part 5 with the fix: 1,634 tests, 0 failed, 195 skipped; there the class happened to run before the lock tests, so the control run is the proof. The whole suite and lint were not run on `736029ae`.
- Per-fix targeted tests: see F836-F841 in `AUDIT_FINDINGS.md`.
- Not run: a phone (R404), a release build (`bundleRelease`, sideload), R8 keep and 16 KB checks, the scan bench, CI.

## Latest results (2026-12-24, run 8: F830-F835)

- Unit suite on `e9b47a4b` (pushed since, in merge `bfc09fa2`), once, in five parts (11:36 to about 11:56 UTC): 6,184 tests, 1 failure, 0 errors, 201 skipped; 902 classes, no duplicates, no test file without a result. The full run was not fully green and was not repeated.

  | Part | Tests | Failures | Skipped |
  |---|---|---|---|
  | `feature.tools` | 1,469 | 1 | 3 |
  | other `feature` | 948 | 0 | 0 |
  | `imaging` | 1,240 | 0 | 3 |
  | `scanner` and `work` | 952 | 0 | 0 |
  | the rest | 1,575 | 0 | 195 |

- `:app:lintDebug`: exit 0, 0 errors, 14 warnings (report stamped 2026-12-24T11:55:51).
- The failure: `ProtectedSourceToolsTest.formEntriesComeBackWhenLockingTheResultAgainFails` (line 185, "the form window closes while the fill runs expected null"). The class passes alone, 4 of 4. Run 8 changes neither the test nor the form code; judged timing dependent from reading the code, not reproduced, test unchanged at the time; fixed in run 9 (F841).
- Per-fix targeted tests: see F830-F835 in `AUDIT_FINDINGS.md`.
- Merged check on `bfc09fa2` (run 8 merged with the scanner default F812 and the plan switch F813; pushed): 6,192 tests, 0 failed, 201 skipped; lint 0 errors. Not run on it: a phone, a release build.
- Not run: a phone (R400, R401), a release build (`bundleRelease`, sideload), R8 keep and 16 KB checks, the scan bench, CI.

## Latest results (2026-12-24, run 7: F806-F811)

- Unit suite on `b23ac015` (pushed since, in merge `4ca34bf9`), in parts with two test JVMs: 6,108 tests, 1 failure, 0 errors, 201 skipped; 895 result files, no duplicates, no test file without a result. `lintDebug`: exit 0, 0 errors (report stamped 2026-12-24T09:50:29 UTC).
- The failure: `FilesSelectionBarLayoutTest.marksAndBarAtTwiceTheTextSize`, a `NullPointerException` in Robolectric's `ActivityController.windowFocusChanged` while the test activity started, before any assertion. The class passes alone on the same commit (4 of 4). This run changes nothing in `feature/library` main code; judged timing or order dependent, root cause not found, test unchanged (R385).
- Caused by this run and fixed: `ArchitectureRulesTest.noNewDependencyViolationsAndBaselineOnlyShrinks` failed on `4b5a65ac` because `d39f851d` made `work/KeptScans.kt` import from `scanner.ui`. Fixed in `b23ac015` without touching the baseline.
- Two earlier full runs do not count. The first gave 0 tests: the kernel killed the Gradle daemon for lack of memory (5.5 GB, 95th build), and the lint figure it printed came from an old report. The second was partial: 4,361 tests, 1 failure (`ArchitectureRulesTest`), 161 skipped, one test JVM killed for memory (exit 137). Lint beside two test JVMs ran out of memory both times.
- The scanner and work part first aborted with `Class not found: java/nio/FloatBuffer` (known, see below); run again together with imaging it passed, and the totals use that run.
- Per-fix targeted tests: see F806-F811 in `AUDIT_FINDINGS.md`. The size report test runs the script through Gradle, which does not track the script: after a script-only edit use `--rerun`.
- Merged check on `4ca34bf9` (run 7 merged with the remote branch, dark mode F805; pushed): 6,109 tests, 0 failed, 201 skipped, no test file without a result; lint 0 errors. Not run on it: a phone, a release build.
- Not run: a phone (R384), a release build (`bundleRelease`, sideload), R8 keep and 16 KB checks, the scan bench, CI.

## Latest results (2026-12-24, run 6: F800-F804)

- Full unit suite and `lintDebug`, once, on `8974df8f`: 5,994 tests run, 2 failed, 0 errors, 201 skipped. Lint 0 errors; the SARIF has 245 results, none at error level. Gradle ended with exit 1 only because of the two test failures.
- Failure 1: `FirstRunBackTest.backOnAFirstRunStepReturnsToTheIntroAndAColdStartSkipsTheWelcome` (new in this run) depended on test order: `AppLockAfterStoreTest` leaves the app lock on in the shared settings store. Fixed in `c6489c36` (test `@Before` turns the lock off and resets the welcome flag). Re-run after the fix: `AppLockAfterStoreTest`, `FirstRunBackTest`, `LaunchSmokeTest`, `AppLockRelockTest` together 79 tests, 0 failed.
- Failure 2: `IdCardTwoSidesFlowTest.aSideShotAgainIsAskedAboutAgain` timed out under suite load; passed when its class was re-run alone. Not from this run's commits; no change (R379).
- Per-fix targeted tests: see F800-F804 in `AUDIT_FINDINGS.md`.
- Merged check on `bb83fa7b` (run 6 merged with the remote branch, pushed): 6,049 tests, 2 failed, 201 skipped; lint 0 errors. Both failures (`ViewerFirstPageOrderTest`, `ViewerMenuAndMarkupButtonLayoutTest`) passed when their classes were run alone; causes found and fixed in run 7 (F809).
- Not run: a phone (R378), a release build (`bundleRelease`, sideload), R8 keep and 16 KB checks, the scan bench, CI.

## Latest results (2026-12-12, confidence gate 0.42, dev only, no code change)

- **2026-12-13, F631 (cloud, working tree before its commit):** scan bench only. `check-floors.sh` passed: SmartDoc dev found 584/639, within 2 % 565/639; DocScanner val 112/112 and 101/112; `extra noml hard` 6 gates kept; marks and stage2 unchanged. `extra noml smallobj`: 0/7, 50/50, 9/9, 0/12. NOT run: `:app` compile, unit tests, lint, release build, phone (no Android SDK); F624 to F631 app changes are uncompiled.

- Scan-bench (desktop JVM): gate 0.42: SmartDoc dev 538 found / 529 within 2 % (0.34: 587 / 555); DocScanner dev 102 / 95 (111 / 101); synthetic pages 49/50, cards 8/9; reverted, held-out not run (see R206). Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-12, confidence gate 0.41, dev only, no code change)

- Scan-bench (desktop JVM): gate 0.41: SmartDoc dev 541 found / 532 within 2 % (0.34: 587 / 555); DocScanner dev 104 / 95 (111 / 101); synthetic pages 49/50, cards 8/9; reverted, held-out not run (see R206). Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-12, confidence gate 0.40, dev only, no code change)

- Scan-bench (desktop JVM): gate 0.40: SmartDoc dev 580 found / 552 within 2 % (0.34: 587 / 555); DocScanner dev 109 / 99 (111 / 101); synthetic pages 49/50, cards 8/9; reverted, held-out not run (see R206). Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-12, confidence gate 0.39, dev only, no code change)

- Scan-bench (desktop JVM): gate 0.39: SmartDoc dev 580 found / 552 within 2 % (0.34: 587 / 555); DocScanner dev 109 / 99 (111 / 101); synthetic pages cropped 49/50 (50/50); reverted, held-out not run (see R206). Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-12, confidence gate 0.38, dev only, no code change)

- Scan-bench (desktop JVM): gate 0.38: SmartDoc dev 580 found / 552 within 2 % (0.34: 587 / 555); DocScanner dev 110 / 100 (111 / 101); synthetic unchanged; reverted, held-out not run (see R206). Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-12, confidence gate 0.37, dev only, no code change)

- Scan-bench (desktop JVM): gate 0.37 on SmartDoc dev: 583 found / 554 within 2 % (0.34: 587 / 555); synthetic and DocScanner dev unchanged; reverted, held-out not run (see R206). Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-12, confidence gate 0.36, dev only, no code change)

- Scan-bench (desktop JVM): gate 0.36 on SmartDoc dev: 584 found (0.34: 587), 555 within 2 % (555); synthetic and DocScanner dev unchanged; reverted, held-out not run (see R206). Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-12, confidence gate 0.35, dev only, no code change)

- Scan-bench (desktop JVM): gate 0.35 on SmartDoc dev: 585 found (0.34: 587), 555 within 2 % (555); synthetic and DocScanner dev unchanged; reverted, held-out not run (see R206). Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-11, confidence gate 0.33, dev only, no code change)

- Scan-bench (desktop JVM): gate 0.33 identical to 0.34 on SmartDoc dev (587 found / 555 within 2 %), the synthetic scenes (no-page 0/12, small objects 0/7, extra 21/21) and DocScanner dev (111 / 101); reverted, held-out not run (see R206). Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-12, F620: six page-finder gate values)

- Scan-bench (desktop JVM) with the six values in the code, `bash scripts/scan-bench/check-floors.sh` exit 0: SmartDoc dev found 589/639, within 2 % 563/639 (was 587 / 555); DocScanner val found 112/112, within 2 % 101/112; `extra noml hard` kept (6 gates); enhance, stage2 and marks floors unchanged. Held-out, run once: `smartdoc split=test heldout` found 391/430, within 2 % 375/430 (was 379 / 359); `docscanner split=test heldout` found 46/48, within 2 % 37/48 (unchanged). App unit tests (the `:app` suite, including `LiveOutlineGateTest` and the real-photo ranking tests), lint, release build and phone NOT run: the Android Gradle plugin cannot be resolved offline here.

## Latest results (2026-12-12, ready bar, ready area, frame-fill, framed-object and rescue gate sweeps, no behaviour change)

- Scan-bench (desktop JVM, dev and synthetic only, originals restored): every gate swept stays (numbers in R206). New bench switches `ready` and `crop` (`smartdoc split=dev crop`, `docscanner split=val ready`, `extra noml smallobj crop`); `smartdoc split=dev` default scoring unchanged at 587 found / 555 within 2 %. Refactor `READY_CONFIDENCE` and `FILLS_FRAME_AREA` (same values) compiled in the bench only; app unit tests, lint, release build and phone not run.

## Latest results (2026-12-12, far-page gate sweeps, no code change)

- Scan-bench (desktop JVM, dev and synthetic only, originals restored): `MIN_FAR_PAGE_AREA` 0.03 / 0.04 / 0.07 gave SmartDoc dev within 2 % 555 / 555 / 539 (0.05: 555); `MIN_CLEAR_PAGE_CONFIDENCE` 0.26 / 0.28 / 0.32 gave 555 / 555 / 553 (0.30: 555); synthetic and DocScanner dev unchanged except 0.07 (99). Both stay. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-12, F619: live outline bar 0.44)

- Scan-bench (desktop JVM) with `LIVE_OUTLINE_CONFIDENCE` 0.44 in the code: `smartdoc split=dev live` 421 drawn / 412 correct; `docscanner split=val live` 97 / 91; `extra noml smallobj live` pages 46/50, cards 8/9, no-page 0/12, small objects 0/7. `LiveOutlineGateTest` (new case added) NOT run: Android Gradle plugin cannot be resolved offline. Lint, release build and phone not run.

## Latest results (2026-12-12, area gate and live outline bar sweeps, no code change)

- Scan-bench (desktop JVM, dev and synthetic only, one gate at a time, originals restored): `MIN_PAGE_AREA` 0.08 / 0.10 / 0.12 / 0.15 gave SmartDoc dev within 2 % 565 / 563 / 555 / 510 and small objects cropped 1/7, 1/7, 0/7, 0/7 (rule: 0/7), so 0.12 stays. `LIVE_OUTLINE_CONFIDENCE` 0.40 / 0.44 / 0.48 / 0.52 with the new `live` switch (`smartdoc split=dev live`, `docscanner split=val live`, `extra noml smallobj live`) drew correct outlines on 515 / 412 / 212 / 63 SmartDoc dev frames; 0.48 stays (see R206). App unit tests (including `LiveOutlineGateTest`), lint, release build and phone not run.

## Latest results (2026-12-12, gate 0.30 against 0.34 on dev, no code change)

- Scan-bench (desktop JVM, dev only): 0.34: SmartDoc dev 587 found / 555 within 2 %, outcomes refused-wrong 37 / wrong 32; 0.30: 590 / 555, 34 / 35 (three background 05 stack frames at 3.2 % become wrong crops). `extra noml smallobj` identical at both (no-page 0/12, confidence alone 7/12, small objects 0/7). Kept 0.34. App unit tests, lint, release build and phone not run. An area-gate sweep was started and stopped (its filter dropped the result rows); no area result exists.

## Latest results (2026-12-11, F599 reverted: gate back to 0.34)

- Scan-bench (desktop JVM, dev only, after the revert): SmartDoc dev 587 found / 555 within 2 %; `extra noml smallobj` no-page cropped 0/12, small light objects 0/7, extra 21/21; DocScanner val 111 / 101. Identical to F591. Held-out not run again (the gate runs below already used it to choose a value; their held-out numbers are contaminated). Not run: `:app` unit tests (Android plugin unavailable offline), lint, release build, phone.

## Latest results (2026-12-11, confidence gate 0.32 experiment, no code change)

- Scan-bench (desktop JVM): gate 0.32: SmartDoc dev found 589, within 2 % 555; held-out 380 / 359 (0.30: 384 / 362); DocScanner unchanged; no-page cropped 0/12; reverted (see R206). Code was then F599 (gate 0.30, misnamed F592 at the time); F599 was itself reverted to 0.34, so these runs compare against a gate that is no longer live. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-11, confidence gate 0.28 experiment, no code change)

- Scan-bench (desktop JVM): gate 0.28 gave the same as 0.26: SmartDoc dev found 591, within 2 % 555; held-out 385 / 363 (0.30: 384 / 362); DocScanner unchanged; no-page cropped 0/12; reverted (see R206). Code was then F599 (gate 0.30, misnamed F592 at the time); F599 was itself reverted to 0.34, so these runs compare against a gate that is no longer live. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-11, confidence gate 0.26 experiment, no code change)

- Scan-bench (desktop JVM): gate 0.26 against 0.30: SmartDoc dev found 591 (590), within 2 % 555 (555); held-out 385 / 363 (384 / 362); DocScanner unchanged; no-page scenes passing on confidence alone 11/12 (7/12); reverted (see R206). Code was then F599 (gate 0.30, misnamed F592 at the time); F599 was itself reverted to 0.34, so these runs compare against a gate that is no longer live. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-11, after F599, pushed as "F592"; reverted the same day, see below)

- Scan-bench (desktop JVM, not a phone): SmartDoc dev 590 found / 555 within 2 % (was 587 / 555); held-out 384 / 362 (was 379 / 359, run once each way); DocScanner val 111 / 101 and test 46 / 37 unchanged; no-page scenes cropped 0/12, small light objects 0/7, extra 21/21. Not run: `:app` unit tests (Android plugin unavailable offline), lint, release build, phone.

## Latest results (2026-12-11, dark-object experiment, no code change)

- Scan-bench (desktop JVM): dark-object replacement on SmartDoc dev, within 2 %: 555 to 555 (see R206); reverted, no held-out run. Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-11, learned-finder run on SmartDoc dev)

- Scan-bench (desktop JVM): `smartdoc split=dev ml` with `scanpro_doc_seg_v2.tflite`: 541 within 2 % against 555 without (see R206). v1 model: 539 (background 05 5/72, background 04 86/109); held-out not run. Bench-only `ml` switch added; detector unchanged. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-11, shadow-cue probe, no code change)

- Scan-bench (desktop JVM): a bench-only grey-profile probe on three SmartDoc background 05 dev frames found no shadow or step at the truth sides (see R206); nothing built or measured on a split. Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-11, whole-quad tint fit experiment, no code change)

- Scan-bench (desktop JVM): bench-only prototype on SmartDoc dev, within 2 %: 555 to 555-557 over five settings (see R206); not ported, no held-out run. Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-11, tint-plane refinement experiment, no code change)

- Scan-bench (desktop JVM): bench-only prototype on SmartDoc dev, within 2 %: 553 to 557 against 555 without (see R206); not ported, no held-out run. Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-11, background 05 experiments, no code change)

- Scan-bench (desktop JVM): two background 05 experiments run on SmartDoc dev and reverted (see R206): the rescue relaxation gave dev 555 to 558 but held-out SmartDoc 359 and DocScanner 37 unchanged; the text-extension gave dev 556. Code is as in F591. App unit tests, lint, release build and phone not run.

## Latest results (2026-12-11, after F591)

- Scan-bench (desktop JVM, this container, not a phone): SmartDoc dev 587 found / 555 within 2 % (was 572 / 540); held-out 379 / 359 (was 370 / 350, run once each way); DocScanner val 111 / 101 (was 100), test 46 / 37 unchanged; `extra noml smallobj`: no-page scenes cropped 0/12, small light objects 0/7, extra 21/21, IoU 0.991. `check-floors.sh` floors raised to 587 / 555; the script itself was not run as a whole (its parts were run one by one).
- Not run: `:app` unit tests (Android Gradle plugin 9.6.0-alpha08 cannot be resolved offline here), lint, release build, phone.

## Latest results (2026-12-11, after F588)

- Full `:app:testDebugUnitTest`: 2,530 tests, 165 skipped, 0 failures. `:app:lintDebug`: 0 errors. Release build and the phone were not run for this change.

## Latest results (2026-12-11, after F587)

- Full `:app:testDebugUnitTest`: 2,515 tests, 165 skipped, 0 failures. Lint, release build and the phone were not run for this change.

## Latest results (2026-12-11, after F586)

- Full `:app:testDebugUnitTest`: 2,506 tests, 165 skipped, 0 failures. Lint, release build and the phone were not run for this change.

## Latest results (2026-12-11, final end-to-end check after F580, Linux cloud container)

- Full `:app:testDebugUnitTest`: 2,494 tests, 165 skipped, 0 failures.
- `:app:lintDebug`: 0 errors.
- `:app:assembleRelease` (unsigned): fresh APK about 61 MB; `scripts/ci/check-16kb-alignment.sh`: 16 64-bit libraries, 0 misaligned, `zipalign -P 16` OK. (A first attempt died with the Gradle daemon after the test suite left about 10 GB in use; run alone after `./gradlew --stop` it succeeds.)
- Scan-bench (desktop JVM): SmartDoc dev 572 found / 540 within 2%, held-out 370 / 350; DocScanner val 111 / 101, test 46 / 37; `extra noml hard` 6 gates kept. `floors-enhance.txt` and `floors-stage2.txt` still differ only by rounding plus the paper-share change (owner's `--update`).
- NOT run: anything on a phone; signed release; a `.pptx` opened in PowerPoint/Slides/LibreOffice; TalkBack.

## Latest results (2026-12-11, final end-to-end check after F573, Linux cloud container)

- Full `:app:testDebugUnitTest`: 2,478 tests, 165 skipped, 0 failures (the earlier `FilesTopBarLayoutTest` Compose-idle stall did not recur).
- `:app:lintDebug`: 0 errors.
- `:app:assembleRelease` (unsigned): succeeds; `scripts/ci/check-16kb-alignment.sh`: 16 64-bit libraries, 0 misaligned, `zipalign -P 16` OK.
- Scan-bench (desktop JVM): SmartDoc dev 558 found / 508 within 2%, held-out 369 / 346; DocScanner val 111 / 100, test 46 / 37; `extra noml hard` 6 gates kept. `floors-enhance.txt` and `floors-stage2.txt` were already stale before F573 (tiny float differences) and need an intentional `--update` by the owner.
- NOT run: anything on a phone; signed release; a `.pptx` opened in PowerPoint/Slides/LibreOffice; TalkBack.

## Latest results (2026-12-11, end-to-end check after F569, Linux cloud container)

- Full `:app:testDebugUnitTest` at F569: 2,468 tests, 165 skipped, 1 failure: `FilesTopBarLayoutTest.onThisPhoneKeepsTheSearchInsideTheTopBar` ("Compose did not get idle in 60 seconds", 662 s). Re-run alone it passes in 4 s (2/2); not reproduced, so treated as a stalled run, not a layout regression, but unexplained. An earlier full run (F562-era) failed 2 `LaunchSmokeTest` tests, fixed in F565 (74/74).
- `:app:lintDebug`: first run 6 `MissingTranslation` errors (fixed in F569), then 0 errors. A first lint and release attempt died with the Gradle daemon gone (about 11 GB of leftover helper daemons on a 15 GB container); stopping the daemons fixed it.
- `:app:assembleRelease` (unsigned, -Xmx4g): succeeds, APK about 61 MB; `scripts/ci/check-16kb-alignment.sh`: 16 64-bit libraries, 0 misaligned, `zipalign -P 16` OK.
- Scan-bench (desktop JVM): `check-floors.sh` kept at SmartDoc dev found 547 / within 2% 497, DocScanner val 111 / 100; held-out SmartDoc 361 found / 338 within 2%, DocScanner test 46 found / 37 within 2%.
- NOT run: anything on a phone; signed release; PptxExporter output in PowerPoint/Slides/LibreOffice.

## Latest results (2026-12-11, F561, Linux cloud container)

Ran `:app:testDebugUnitTest` for `EraseMarksTest` (3), `MarksOnThePageTest` (4), `EraserDialogLayoutTest` (2): 9 passed, 0 failed. Not run: full suite, lint, scan-bench, release build, a phone.

## Latest results (2026-12-11, F554 text audit, Linux cloud container)

- `:app:testDebugUnitTest --tests '*ContentDescriptionLocalesTest*' --tests '*LocaleTest*'`: 5 tests, 0 failed. Full suite, lint, release build and phone not run.
## Latest results (2026-12-11, F555 tools code-reading pass, Linux cloud container)

- `./gradlew :app:testDebugUnitTest --tests '*CacheCleanerTest' --tests '*FileSafeNameTest' --tests '*CompressPdf*' --tests '*ImageToolsEngine*' --tests '*PageRanges*'` (`-Xmx2g`, test heap 2560m, 2 workers): 33 passed, 0 failed (5 classes). Not run: full suite, lint, release build, any phone or emulator.
## Latest results (2026-12-11, F557 shutter steady wait, Linux cloud container)

- `:app:testDebugUnitTest --tests *ShutterSteadyWaitTest`: 7 tests, 0 failed (also compiled `CameraScannerScreen.kt`). Not run: full suite, lint, release build, any phone or emulator check (R271).

## Latest results (2026-12-11, F562: `*DeletePagesModeLayoutTest` and `*PageOrganizer*` only, 6 tests, 0 failed; no full suite, lint, release build or phone)

## Latest results, earlier on 2026-12-11 (F558 stack and clutter rescue, desktop bench)

- SmartDoc dev 477/639 within 2 % (was 467), found 527, IoU 0.761, background 05 8/72 (was 0); held-out 321/430 (was 315); DocScanner dev 100/112 and held-out 37/48 within 2 % unchanged (held-out found 47 to 46); synthetic unchanged. Floors in `check-floors.sh` raised to 525/475 (SmartDoc found/within 2 %).

## Latest results (2026-12-11, F552 tint source for pale-on-pale pages, desktop bench)
## Latest results (2026-12-11, F556 review leftovers: `CountTextUnitsTest` 4, `CameraPermissionResultTest` 1, `ImageToTextPageLayoutTest` 1, `RenderableCopyTest` 6, all passed; no full suite, lint, release build or phone). Earlier: (F552 tint source for pale-on-pale pages, desktop bench)

- SmartDoc dev 467/639 within 2 % (was 422), found 512, IoU 0.735; held-out 315/430 (was 291); DocScanner dev 100/112 (was 97), found 111; DocScanner held-out 37/48 unchanged; synthetic `extra noml smallobj` unchanged. Floors in `check-floors.sh` raised to 510/465 (SmartDoc) and 111/100 (DocScanner).
- Not run: scanner unit tests under `:app`, the full suite, lint, a phone.

## Latest results (2026-12-11, F551 first-run language screen, Linux cloud container)

- `./gradlew :app:testDebugUnitTest --tests '*WelcomeCameraFirstTest'`: 5 passed, 0 failed. Not run: the full suite, lint, a phone.
## Latest results (2026-12-11, F553 duplicate-page notice `484a27eb`, Linux cloud container)

- `./gradlew :app:testDebugUnitTest --tests '*PageFingerprintTest' --tests '*DuplicatePagesTest' --tests '*ScanReviewDuplicateNoticeLayoutTest' --tests '*ScanReviewTouchTargetLayoutTest' --tests '*ScannerNamesAndWordsTest'` (`-Xmx2g`, test heap 2560m, 2 workers): 5 + 4 + 4 + 7 + 2 passed, 0 failed.
- Not run: the full suite, lint, a release build, a phone.

## Latest results (2026-12-11, F550 password prompt for signatures, Linux cloud container)

- `./gradlew :app:testDebugUnitTest --tests '*SignatureSectionTest' --tests '*FileInfoLabelsLocaleTest'`: `SignatureSectionTest` 6 passed, `FileInfoLabelsLocaleTest` 3 passed, 0 failed.
- Not run: the full suite, lint, a release build, a phone.
- Also 2026-12-11: a "desk rescue" for white pages on cream desks was benched and dropped (SmartDoc dev 422 to 428, held-out 291 to 291, found 333 to 328; DocScanner and synthetic unchanged); see R206.

## Latest results (2026-12-10, F549 page-finder fixes and the SmartDoc bench, Linux cloud container)

- Scan-bench, SmartDoc 2015 (new, `smartdoc split=dev`, 639 frames): within 2 % error 310 -> 422, found 396 -> 497, IoU 0.501 -> 0.671. Held-out (`smartdoc split=test heldout`, 430 frames): 209 -> 291, found 263 -> 333, IoU 0.500 -> 0.682.
- DocScanner: dev 97 -> 97/112 within 2 % (found 110 -> 109, IoU 0.923 -> 0.925); held-out 32 -> 37/48 (found 44 -> 47, IoU 0.824 -> 0.901). Synthetic (`extra noml smallobj`): identical; no-page scenes cropped 0/12, small light objects 0/7. Detect median 22 to 30 ms on the desktop JVM, not a device claim.
- `check-floors.sh`: page-finder floors kept (DocScanner found 109 and within 2 % 97; SmartDoc found 497 and within 2 % 422; floors 109/97 and 495/420). The `enhance` and `stage2` filter floors still differ from their baselines by tiny amounts (drift from other work, also on the unchanged detector); not updated here.
- Full suite (`:app:testDebugUnitTest`): 2,418 tests, 0 failed, 165 skipped. Lint: 0 errors, 118 warnings. `assembleRelease` passed (unsigned APK 61.3 MB); 16 KB check: 16 libraries, 0 misaligned, zipalign OK.
- Not run: anything on a phone (R268), the Play bundle.

## Earlier results (2026-12-10, F548 page outline ranking fixes (R206), Linux cloud container)

- Scan-bench DocScanner dev (`docscanner split=val diag`): 94 -> 97/112 under 2 % error, found 108 -> 110/112, IoU 0.905 -> 0.923; result `scripts/scan-bench/results/f548-docscanner-val.txt`.
- Synthetic (`extra noml smallobj`): identical to before apart from timing (no-page and small-object scenes: none cropped).
- Held-out test (`docscanner split=test heldout`, once, reporting only): 32/48, unchanged.
- `check-floors.sh`: page-finder floors kept (DocScanner floors raised to found 110, under 2 % 97). The `enhance` and `stage2` floors differ from their baselines by tiny amounts (GRAY 9.51 -> 9.50, a probe's paper 0.92 -> 0.98) **with or without F548** (checked by running them on the unchanged detector): drift already on the branch from other work; baselines not updated here.
- Unit tests `*scanner*` and `*DocumentEdgeDetector*`: 379 run, 0 failed. `assembleRelease` passed; 16 KB check: 16 libraries, 0 misaligned, zipalign OK. Full suite and lint not run for this change. No phone.

## Earlier results (2026-12-10, F538-F544 and F547 camera, first-run, tools and UX run, code `bc64f1b` to `9af90c2`, Linux cloud container)

- Full `:app:testDebugUnitTest` + `:app:lintDebug` on the merged tip `9f9833f`: 2,418 tests, 0 failed, 165 skipped; lint passed. Nothing run on a phone (R266); no release build.
Each item: `:app:compileDebugKotlin :app:compileDebugUnitTestKotlin` clean and its targeted test classes passed (counts in F538-F544 and F547). Full `:app:testDebugUnitTest` on `9cfe7ce`: 2,121 tests, 1 failed, 7 skipped (Gradle and the XML results agree). The failure was `PdfAExportToolsTest.ownerRestrictedInputIsExportedWithoutItsRestrictions`, a class-order dependence on the process-wide AppStrings; fixed in the test only (`9af90c2`, F544) and that class rerun alone: 7 tests, 0 failed. The full suite was not rerun after the fix. The total (2,121, 7 skipped) is lower than the 2,312 (165 skipped) on `7e46309`; the cause was not looked into. `XlsxExporterTest` rerun after the review fix `9cfe7ce`: 6 tests, 0 failed. `:app:lintDebug` on `9af90c2`: exit 0, 0 errors, 118 warnings (not gone through one by one). Not run: release build (`assembleRelease`/`bundleRelease`) and anything on a phone (R266).

## Earlier results (2026-12-10, full suite and lint on `7e46309` (F534-F536), Linux cloud container)
## Latest results (2026-12-10, F531 dim-page outline and F537 PDF signature check, Linux cloud container)

- Full `:app:testDebugUnitTest` + `:app:lintDebug` on `855f6773` (F531): 2,304 tests, 0 failed, 165 skipped; lint passed. Its `assembleRelease` in the same chain failed only because the F537 file, being written meanwhile, did not compile yet (fixed); see the F537 release run below.
- F537: `PdfSignatureCheckTest` 6/6, `SignatureSectionTest` 3/3. Full suite, lint and release for F537: see the next entry.
- scan-bench for F531: DocScanner dev 93 → 94/112 within 2 %, held-out test 32/48 (unchanged), synthetic bench identical.
- NOT RUN: anything on a phone (R253, R258).
## Latest results (2026-12-10, full suite and lint on `7e46309` (F534-F536), Linux cloud container)

`:app:testDebugUnitTest` exited 0; all 410 result files were rewritten in the run: 2,312 tests, 2,147 passed, 165 skipped, 0 failures or errors. `:app:lintDebug` exited 0: 0 errors, 114 warnings (not gone through one by one). Not run: release build (`assembleRelease`/`bundleRelease`) and anything on a phone (R256).

## Earlier results (2026-12-10, F534-F536 Delete pages mode and Add scan to PDF with its review fix, Linux cloud container)

`:app:compileDebugKotlin :app:compileDebugUnitTestKotlin` passed. Targeted tests: `AddScanHandBackTest` 3, `AddScanEngineTest` 1, `DeletePagesModeLayoutTest` 3, `ToolCatalogueTest` 12: 19 tests, 0 failed. Not run: full suite, lint, release build, phone (R256).

## Earlier results (2026-12-10, full suite and lint after the new tools run, `d886d26` and `0804b60` (F495), Linux cloud container)
## Latest results (2026-12-10, F545 200% text check and F546 Lock footer, code `12a7e6f`, Linux cloud container, SDK 37.1)

- `scripts/check-before-push.sh` on `12a7e6f`: 2,312 tests, 0 failed, 165 skipped; lint passed. `A11yScreensTest` now fails on cut text (0 at 200%), `A11yToolsTest` runs at 200% (0 findings), new `LockScreenLayoutTest` (2).
- Not run: release build on this commit, anything on a phone at the largest font (S69, R256).

## Latest results (2026-12-10, F532 low-memory image limits, code `bd14d25`, Linux cloud container, SDK 37.1)

- `scripts/check-before-push.sh` on `bd14d25`: 2,309 tests, 0 failed, 165 skipped; lint passed. New `DeviceMemoryTest` (4), `RenderLimitTest` +1.
- Not run: release build on this commit, anything on a low-memory phone (R254).

## Latest results (2026-12-10, F530 whiteboard auto-detect, code `6ab0c93` (pushed rebased as `a5806ec0`), Linux cloud container)

- Full `:app:testDebugUnitTest` on `6ab0c93`: 2,288 tests, 0 failed, 165 skipped. A first run in the same chain aborted (test JVM exit 134, no crash log) after 92 tests with 0 failed; the rerun alone passed. `lintDebug` was not rerun after that abort (it passed on the earlier merged tip, 2,282/0/165).
- `:app:assembleRelease` on `6ab0c93`: passed; 16 KB check 16 libraries, 0 misaligned, `zipalign -P 16` OK.
- `WhiteboardLookTest` 5/5. scan-bench `whiteboard`: DocScanner dev + owner 1/126 called (owner-08, a marker notice), DocScanner test (held out) 0/48.
- Earlier the same day on the merged tip `afdc9de`-equivalent: full suite 2,282/0/165, lint passed, release passed; targeted tests on pushed `c15b201` 158/0.
- NOT RUN: anything on a phone (R250, R252), the Play bundle, the suite on the rebased `a5806ec0` (it adds only the other session's F523 commits).

## Latest results (2026-12-10, full suite and lint after the new tools run, `d886d26` and `0804b60` (F495), Linux cloud container)

`:app:testDebugUnitTest` at the default 4g test heap: the test JVM was OOM-killed (exit 137, memory-cgroup kill in dmesg) with no failures so far (2,078 tests, 7 skipped). Re-run with `-Pscanpro.testHeap=2g` on `d886d26`: exit 0, 2,277 tests, 0 failures or errors, 165 skipped (mostly screenshot classes, off by default), 401 result files. `:app:lintDebug`: 1 error (`LocalContextGetResourceValueCall`, `ToolResultDialog.kt:436`, from `191fbc4`), fixed in `0804b60`; lint then exit 0, 0 errors, 114 warnings. `ResultCopyTextTest` 2/2 after the fix. Not run: the full suite after `0804b60` (one-line change), any release build, anything on a phone (R237).

## Latest results (2026-12-10, new tools run `b78f7b5` to `c4c80bb` (F494, F495, F519-F522), Linux cloud container)

Targeted tests re-run on `c4c80bb` while recording: `ToolPageNamesTest` 4, `ToolCatalogueTest` 11, `ToolEnginesEndToEndTest` 6, `ImageEnhanceEngineTest` 5, `EnhanceImagePageLayoutTest` 1, `ImageToTextEngineTest` 2, `ImageToTextPageLayoutTest` 1, `ResultCopyTextTest` 2, `NextToolsTest` 4, `ToolsLandingLayoutTest` 9, `PdfToolsFeaturesTest` 18: 63 tests, 0 failed. `check-floors.sh` on `191fbc4`: page-finder floors kept (DocScanner val 107/112 found, 93/112 under 2 %); filter floors reported CHANGED (drift older than F494, not explained; `scripts/scan-bench/results/floors-finder-2026-12-10.txt`). Not run: the full suite, lint, any release build, anything on a phone (R237).
## Latest results (2026-12-10, F523 rebased onto the F493 tip, tree `9d42c3c`, Linux cloud container)

- Full `:app:testDebugUnitTest`: 2,288 tests, 1 failed, 165 skipped. The failure, `AnnotateSessionTest.aSmallSessionStaysInTheSavedState` (expected 3, was 1), passed when re-run alone and does not touch the F523 code: recorded as a flake. `:app:lintDebug` passed (run separately, since the gate stops at the first failure).
- Not run: release build on this tip, anything on a phone (R238, R251).

## Latest results (2026-12-10, F533 on `90f55a8`, Linux cloud container)

`bash scripts/check-before-push.sh`: SUCCESS, `:app:testDebugUnitTest` 2,305 run, 0 failed, 165 skipped; lint passed. Not run: release build, phone.

## Latest results (2026-12-10, F493 on `ceed7fb`, Linux cloud container)

`bash scripts/check-before-push.sh`: SUCCESS, `:app:testDebugUnitTest` 2,270 run, 0 failed, 165 skipped; lint passed. Not run: release build, phone.

## Latest results (2026-12-10, camera batch F510-F518, code to `4620206`, Linux cloud container)

- Full `:app:testDebugUnitTest` on `56d2845`: 2,235 tests, 0 failed, 165 skipped. `lintDebug` passed (exit 0).
- On `4620206` (F517/F518): crop tests (`*Crop*`, incl. `CropShapeTest`) 53 tests, 0 failed; `lintDebug` passed. Full suite NOT re-run after F517/F518.
- `:app:assembleRelease` on `4620206`: passed (first try died with a daemon OOM; re-run alone with `-Xmx4g`). 16 KB check on the fresh `app-release-unsigned.apk` (61.1 MB): 16 64-bit libraries, 0 misaligned, `zipalign -P 16` OK.
- NOT RUN: Play bundle, `check-before-push.sh`, anything on a phone (R250).
## Latest results (2026-12-10, F523 phones without Play services, code `20c398a`, Linux cloud container, SDK 37.1)

- `scripts/check-before-push.sh` on `20c398a`: 2,269 tests, 0 failed, 165 skipped; lint passed. New `OcrWithoutPlayServicesTest` (2).
- Not run: release build on this commit (last on `cf3a380`, F483), anything on a phone without Google services (R239).

## Latest results (2026-12-10, F490 and F491 on `f62bcc0`, Linux cloud container)

`bash scripts/check-before-push.sh`: SUCCESS, `:app:testDebugUnitTest` 2,261 run, 0 failed, 165 skipped; lint passed. Scan bench enhance, t50, t74, marks identical to F465. Not run: release build, phone.
## Latest results (2026-12-10, F492 OEM smoke kit, Linux cloud container, no phone)

- `scripts/oem-smoke.sh`: `bash -n` passed; dry runs against a fake adb (a scripted Samsung SM-A546E): all steps ran, settings restore calls issued on exit, test files removed, exit 0 without crashes and exit 5 with a fake crash. No app code changed, so no Gradle run.
- Not run: the script on any real phone (R237), shellcheck (not installed).

## Latest results (2026-12-10, full suite and lint on `00646b0` (quality-plan run plus F485), Linux cloud container)

`:app:testDebugUnitTest` exited 0; all 395 result XML files were rewritten in the run: 2,252 tests, 0 failures or errors, 165 skipped. `:app:lintDebug` exited 0: 0 errors, 113 warnings (counted from `lint-results-debug.sarif`; not compared with the previous 110). No fixes were needed. Targeted tests run with each plan commit are in F486-F489. Scan bench: DocScanner `split=val diag` headline 93/112 under 2 %, as before; `dataset selftest` passed. Not run: any release build (`assembleRelease`, `bundleRelease`) after `579b4e4`, anything on a phone (R235).

## Latest results (2026-12-10, quality-plan review fixes F485 on top of `7aa2d50`, Linux cloud container)

`:app:compileDebugKotlin` and `:app:compileDebugUnitTestKotlin` passed. Targeted tests: `OriginalPdfReplaceTest` 6 tests 0 failed, `PendingSignatureSaverTest` 4 tests 0 failed, `PdfTextEditorTest` 40 tests 0 failed. Not run: the full suite, lint, any release build, anything on a phone (R235). The tests run for the plan commits `427950a` to `7aa2d50` themselves were not recorded.
## Latest results (2026-12-10, F483 release build and 16 KB check, code `cf3a380`, Linux cloud container, SDK 37.0 installed in the session, Maven Central via Google mirror)

- `scripts/check-before-push.sh --release` on `cf3a380`: unit suite, lint, sideload `assembleRelease`, Play `bundleRelease` (privacy policy check waived for a test bundle), R8 keep check: all passed.
- 16 KB: `check-16kb-alignment.sh` on the sideload APKs: universal 20, arm64-v8a 10, x86_64 10 libraries, 0 misaligned, `zipalign -P 16` OK. New `check-16kb-bundle.sh` on the Play bundle (bundletool 1.18.3): 12 64-bit split APKs (base and `translate`), 60 libraries, 0 misaligned, zipalign OK on each.
- Not run: a 16 KB device or emulator, any phone, CI.

## Latest results (2026-12-10, F482 photo review from other apps, code `e568cc0`, Linux cloud container, SDK 37.0 installed in the session, Maven Central via Google mirror)

- `scripts/check-before-push.sh` on `e568cc0`: 2,227 tests, 0 failed, 165 skipped; lint passed. Not run: release build, device checks (R234), CI.
## Latest results (2026-12-10, full suite on tip `69d69f8`, plus a dropped grain experiment)

- `scripts/check-before-push.sh` on `69d69f8` (F465 records, after the F480 merge): 2,222 tests, 0 failed, 165 skipped; `:app:lintDebug` passed.
- scan-bench `enhance`, `t50`, `t74`, `marks` for an uncommitted paper-grain change (R231 groundwork): too small a gain for the cost; figures in `docs/IMAGE_QUALITY_NEXT.md` (Dropped). No app code changed.
- Not run: release build, anything on a phone.

## Latest results (2026-12-10, F481 viewer-only start, code `4b0855c`, Linux cloud container, SDK 37.0 installed in the session, Maven Central via Google mirror)

- `scripts/check-before-push.sh` on `4b0855c`: 2,224 tests, 0 failed, 165 skipped; lint passed. Not run: release build, device checks (R232), CI.

## Latest results (2026-12-10, F465 grey photos on a page (R225), code `5c9d741` on top of the merged open-items and UI/UX runs)

- `scripts/check-before-push.sh`: 2,219 tests, 0 failed, 165 skipped; `:app:lintDebug` passed.
- scan-bench `enhance`, `t50`, `t74`, `marks` against `f463-*-after`: synthetic identical; DocScanner figures in F465 (`results/f465-*-after.txt`).
- Not run: release build on this tip, anything on a phone (R233).
## Latest results (2026-12-10, F480 external PDFs, code `2a0fd27`, Linux cloud container, SDK 37.0 installed in the session, Maven Central via Google mirror)

- `scripts/check-before-push.sh` on `2a0fd27`: 2,221 tests, 0 failed, 165 skipped; lint passed. Not run: release build, device checks (R232), CI.

## Latest results (2026-12-10, open-items run and UI/UX and tools run, code `028c6fc`, Linux cloud container, SDK 37.1)

- Full `:app:testDebugUnitTest` on `964a1ee`: **2,202 tests, 1 failed, 165 skipped** (Gradle summary and the JUnit XML agree). The first attempt ran nothing: the Gradle daemon was killed for lack of memory.
  The failure: `SignPdfScreenTest.addingATextStampEnablesSaveAndSignsOnePlacement` (line 119; the stamp node was not yet in the merged semantics tree). The class passes alone, 3/3. `866937d` makes the test wait for the merged node; class 3/3 alone. **The full suite was not re-run after `866937d`.**
- `:app:lintDebug`: first run 1 error (`LocalContextGetResourceValueCall`, `PdfToolsScreen.kt:602`, from `a46cbe6`), 110 warnings; after `028c6fc` **0 errors, 110 warnings**. Tools tests after the fix: 25 tests, 0 failures.
- Per-item targeted tests (compile plus the named classes) for F471-F479 are listed in `AUDIT_FINDINGS.md`. Some Robolectric runs aborted with `Class not found: java/nio/FloatBuffer` / SIGABRT (exit 134) before running any test and passed on re-run (environment, already known as flaky).
- NOT RUN: release build (`assembleRelease`, `bundleRelease`) on this code, scan-bench, macrobenchmark, anything on a phone (device check R229).

## Latest results (2026-12-10, F454 branch repair, Mac, Android Studio agent, JBR of Android Studio Preview 2)
## Latest results (2026-12-10, F464 Home header motion, code `6a26dc4` (tested as `fdbaab9`, same code before a docs-only rebase), Linux cloud container, SDK 37.0 installed in the session, Maven Central via Google mirror)

- `scripts/check-before-push.sh` on `fdbaab9`: 2,162 tests, 1 failed, 165 skipped. The failure, `ToolChoicesMemoryTest.imagesToPdfKeepsSizeQualityAndMargin` (Compose internal error "calling recordModificationsOf and applyChanges concurrently"), passed when run again on its own together with `ImageToolChoicesMemoryTest` and the header tests, so it looks like a flake. The gate stops after a failed suite, so `:app:lintDebug` was run separately: 0 errors, 109 warnings. New `HeaderSceneMotionTest` 5/5 pass. Not run: release build, device checks (R89), CI.
## Latest results (2026-12-10, pushed tip `596e568`: F463 on top of the R224 navigation work)

- `scripts/check-before-push.sh`: 2,157 tests, 1 failed (`SignPdfScreenTest.addingATextStampEnablesSaveAndSignsOnePlacement`), 165 skipped; the same test class then passed twice on its own (3/3 each time), so it is recorded as intermittent (R228). `:app:lintDebug` run separately: passed.
- Not run: release build on this tip, anything on a phone.

## Latest results (2026-12-10, F463 deep and hard-edged shadows, code `0f76fb6`, Linux cloud container, SDK 37.1)

- `scripts/check-before-push.sh` on the combined tip `612814c` (F463 on top of the F461 narrowing): 2,156 tests, 0 failed, 165 skipped, lint passed. Earlier, before that rebase: 2,152 tests, 0 failed, 165 skipped; `:app:lintDebug` passed. A first attempt stopped at 888 tests: a leftover Gradle daemon from a targeted run plus the gate's own ran out of memory; stop daemons before the gate.
- scan-bench before/after on the same tip (`scripts/scan-bench/results/f463-*-before/after.txt`): `enhance`, `t50`, `t74`, `marks`; figures in F463. `t74 time` on this machine: Auto with Enhance 473 ms before, 466 and 492 ms after (noise).
- Not run: release build (done on `e5556cf` the same day, before F461), page-finder bench (no detector change), anything on a phone (R227).

## Latest results (2026-12-10, `c5403e0`: R224 minors; full suite 2,109 tests, 0 failed, 165 skipped; `:app:lintDebug` passed; no release build, nothing on a phone)
## Latest results (2026-12-10, `fc14326`: F445 narrowing; full suite 2,153 tests, 0 failed, 165 skipped; `:app:lintDebug` passed; no release build, scan-bench not run, nothing on a phone)
## Latest results (2026-12-10, F462 on top of `fc14326`: full suite 2,154 tests, 0 failed, 165 skipped; `:app:lintDebug` passed; no release build, nothing on a phone)
## Latest results (2026-12-10, real-photo bench of F445 and a noise experiment, on `2bbcc0d`)

- `scan-bench enhance` on the 112 DocScanner dev photos (downloaded into the ignored folder; bench only), steps off against on, photo by photo with the new `BENCH_DUMP=<file>` option: see R224. Noise experiment (`NOISE_LIMIT` 1.2): see R231. Neither changed the app. Not run: a phone.

## Earlier results (2026-12-10, `f17abc1`: Edit-text tests, scan-bench floors, `--bench`; full suite 2,156 tests, 0 failed, 165 skipped; `:app:lintDebug` passed; sideload `assembleRelease` passed, 16 KB check on its universal APK: 20 libraries, 0 misaligned, zipalign OK; scan-bench floors baselines made and checked twice (enhance, stage2, marks); not run: the bundle and R8 keep check, anything on a phone). This is the commit to name for the next upload once the phone checks pass (P1-5).

## Earlier results (2026-12-10, F462 on top of `fc14326`: full suite 2,154 tests, 0 failed, 165 skipped; `:app:lintDebug` passed; no release build, nothing on a phone)

## Earlier results (2026-12-10, `fc14326`: F445 narrowing; full suite 2,153 tests, 0 failed, 165 skipped; `:app:lintDebug` passed; no release build, scan-bench not run, nothing on a phone)

## Earlier results (2026-12-10, `c5403e0`: R224 minors; full suite 2,109 tests, 0 failed, 165 skipped; `:app:lintDebug` passed; no release build, nothing on a phone)

## Earlier results (2026-12-10, F454 branch repair, Mac, Android Studio agent, JBR of Android Studio Preview 2)

- Tree: cloud tip `e5556cf` plus F454 (Mac's Enhance switch and chip, notification fix, R223 defaults, `versionCode` 8, records); the Mac's duplicate P2-3/F434 layouts dropped after they failed `EditPdfShellTest`, `DocumentToolsAndGridLayoutTest` and `PdfViewerAddToLibraryLayoutTest`. No phone connected.
- Full `:app:testDebugUnitTest`: **2,103 tests, 0 failed, 0 errors, 290 skipped** (BUILD SUCCESSFUL in 6 min 12 s; totals summed from the JUnit XML).
- `:app:lintDebug` on the earlier repaired tree (before the rebase onto `e5556cf`): 0 errors, 100 warnings. Not re-run on the final tree; the release build below runs `lintVitalRelease`.
- `:app:bundleRelease -Pscanpro.allFilesAccess=false`: **BUILD SUCCESSFUL** (21 min 34 s; R8 `minifyReleaseWithR8` and `lintVitalRelease` passed). `app-release.aab` 62,628,177 bytes, **unsigned** (no `SCANPRO_*` signing keys on the Mac; the owner runs `scripts/setup-upload-key.sh`). `versionCode` 8. Closes the R184 check for this tip.
- NOT RUN: phone checks (R203, R223), macrobenchmark, scan-bench (no scanner or filter code changed).

## Latest results (2026-12-10, P2-3 uncommitted working tree, Android Studio IDE session — no shell or ADB)

- Edited 13 UI files in the working tree for short-landscape side rails (`isShortLandscapeWindow()`, `>= 600.dp` wide & `< 480.dp` tall) and `840.dp+` tablet two-pane layouts (`isExpandedWindow()`).
- `studio_analyze_file` reported 0 errors on 6 checked files (`ImageCropEditor.kt`, `RedactBoxesEditor.kt`, `MergeEditor.kt`, `StraightenPagesEditor.kt`, `DocumentScreen.kt`, `PdfViewerScreen.kt`); not re-run on the earlier 7 files (`ScanProBottomBar.kt`, `AnnotatePdfEditor.kt`, `FillScanEditor.kt`, `WatermarkEditor.kt`, `EditPdfTextEditor.kt`, `EditPdfPanels.kt`, `SignPdfScreen.kt`).
- NOT RUN since `P2-3` edits began: `:app:compileDebugKotlin`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:bundleRelease`, `python3 -I scripts/remaining-work.py`, and device checks (`R202`). Known pending test adjustment: `DocumentScreenF434Test` (`w900dp` now renders two-pane ~3 grid columns beside the `360.dp` detail pane rather than 5 single-pane columns).

## Latest results (2026-12-08, F434 / F435 / P2-2 + P3-6 docs, before P2-3 edits)

- Targeted Robolectric batches passed: `DocumentScreenF434Test`, `ActionViewPdfRoutingTest`, `PdfViewerAddToLibraryLayoutTest`, `HomeGoogleScanLayoutTest`, `ScannerNamesAndWordsTest` (**12 passed, 0 failed, 0 skipped**); `ShareInThreeTapsTest`, `ThumbReachTest`, `DocumentMarkupChipTest`, `EnhanceRowLargeFontTest` (**12 passed, 0 failed, 0 skipped**); `com.example.scanpro.a11y.*` (**69 passed, 0 failed, 0 skipped**).
- `P3-6` documentation tidy-up completed (no code changes). Full `:app:testDebugUnitTest`, `:app:lintDebug` and device checks were not run in this session.




## Latest results (2026-12-10, `ca703e5`: R221 and R222 fixes, Linux cloud container, SDK 37.1)

- `:app:testDebugUnitTest` (full, `-Pscanpro.testHeap=2560m`): 2,107 tests, 0 failed, 165 skipped. `:app:lintDebug`: passed. `:app:assembleRelease`: passed; `check-16kb-alignment.sh` on the release APK: 16 libraries, 0 misaligned, zipalign OK.
- Not run: `scripts/check-before-push.sh`, scan-bench after the F445 default change, anything on a phone. Note: two earlier full runs were OOM-killed by stray Gradle processes; kill them before a run.

## Previous results (2026-12-09, combined tip `1f8f307`: F443 plus the P2 batch, Linux cloud container, SDK 37.1)

## Latest results (2026-12-10, release build and filter bench on `e5556cf`, Linux cloud container, SDK 37.1)

- `-Pscanpro.sideload=true :app:assembleRelease`: passed (unsigned here, no upload key: arm64 46.1 MB, armeabi-v7a 35.6 MB, x86_64 54.4 MB, universal 109.9 MB).
- `-Pscanpro.allowMissingPolicy=true :app:bundleRelease`: passed, `app-release.aab` 62.7 MB; `scripts/ci/r8-keep-check.py`: PASS (12,717 classes, 22 named classes, 2 packages, 7 ML Kit registrars).
- scan-bench `enhance` (DocScanner dev included), `t50`, `t74`, `marks`, `stage2`: identical to `f445-*-after` apart from timing lines, so F443 (R216 colour guard) and F445 together change nothing on the bench. Page finder not re-run (no detector change since `b9e4906`).
- Not run: Play download size per phone (no bundletool here), anything on a phone (R201, R202, R217, R219, R220).

## Latest results (2026-12-09, combined tip `1f8f307`: F443 plus the P2 batch, Linux cloud container, SDK 37.1)

- `scripts/check-before-push.sh` on `1f8f307`: 2,102 tests, 0 failed, 165 skipped; `:app:lintDebug` passed. This is the full run the P2 batch had not finished.
- Not run: release builds, scan-bench after F445, anything on a phone (R201, R202, R217, R219, R220).

## Latest results (2026-12-09, P2 batch rebased onto F441 and F442, tip `f3f1688` for code, Linux cloud container, SDK 37.1)

- `:app:lintDebug` on `f3f1688`: BUILD SUCCESSFUL, 0 errors (an earlier run had failed on `EditPdfShellTest` constructing a view model in a composable; fixed in `f3f1688`).
- `:app:testDebugUnitTest` full suite: passed (2,097 tests, 0 failed, 165 skipped) on the batch before the second rebase (`d5d8c05`). On the final code (`f3f1688`) the run was killed by the container's memory limit, and the re-run had NOT finished when the owner asked to push: the final code's unit suite is NOT verified. Changes since the passing run: the other session's F441/F442 commits, this batch's copy of P2-2 dropped (with its Tools hand-off branch in `PdfToolsScreen.kt`), and the lint fix in a test.
- P2-8 helper (on `b88caca`): 73 targeted imaging tests, 0 failed, 2 skipped; scan-bench `enhance`, `t50`, `t74`, `marks`, `stage2` (results `f445-*`, `f446-*`).
- NOT RUN: release build, 16 KB check on release libraries, `scripts/check-before-push.sh`, phone checks, connected tests.

## Latest results (2026-12-09, F443 review fixes, code `f7ff3e2`, Linux cloud container, SDK 37.1 installed in the session)

- `scripts/check-before-push.sh` (run finished with HEAD at `bea4dcb`, a docs-only commit on top of `f7ff3e2`): 2,079 tests, 0 failed, 165 skipped; `:app:lintDebug` passed.
- scan-bench `enhance` (synthetic and DocScanner dev, 160/160 fetched), `t50`, `t74`, `marks`: identical to `t123-*-after` / `t98-marks-after` apart from timing lines; saved as `scripts/scan-bench/results/bench-2026-12-09-r216-enhance.txt`.
- Not run: release builds, page-finder bench (detector unchanged), anything on a phone (R220).

## Latest results (2026-12-09, P1-1 review, Linux cloud container)

- Ran one temporary JVM probe of `AutoEnhance.isPage` on four synthetic images (deleted afterwards, not committed): a photo with 21% white wall and saturated colour blocks gave `isPage = true` (R216); the plain page control gave true; two colour photos with no white gave false. Nothing else was run: no full suite, lint, release build, scan-bench or phone (no app code changed).

## Latest results (2026-12-09, F442 audit rows 10, 21, 24, on `8cf2dc1`, Linux cloud container, SDK 37.1 installed in the session)

- `bash scripts/check-before-push.sh` on `8cf2dc1` (clean tree): `:app:testDebugUnitTest` 2,073 run, 0 failed, 165 skipped;
  `:app:lintDebug` passed. New: `DocumentToolsAndGridLayoutTest` (3), `PdfViewerAddToLibraryLayoutTest.menuOrderMatchesTheDocumentScreen`.
  Not run: release builds, scan-bench (no scanner or filter code), anything on a phone (R209).

## Latest results (2026-12-09, F441 records and safety script, on `8743df0` plus F441 (`8b20a0c`), Linux cloud container)

- `bash scripts/check-before-push.sh` (no `--release`) on the tip `8743df0`, F441's docs and the script itself uncommitted
  (outside the guarded paths): `:app:testDebugUnitTest` 2,069 run, 0 failed, 165 skipped; `:app:lintDebug` passed; SUCCESS.
  Also: `bash -n` passes; with uncommitted test files it stopped at the guard (exit 1) before any Gradle step; an unknown option
  exits 2; without an SDK path it printed FAILED and the log tail. Not run: `--release` (release builds, R8 keep check).
- Earlier in the same session, on `50b48e2` (superseded by F436 and F437, recorded here as an independent check): the unit
  tests did not compile (30 errors, only in the three tests pushed without their code); with those tests set aside, the full
  suite ran 2,061 tests with the one `RealPhotoRankingTest` failure that F437 later fixed; lint 0 errors, 98 warnings.
  Not run: release builds, scan-bench, anything on a phone.

## Latest results (2026-12-09, F438-F440, tree after `b9e4906` plus the tools fixes, Linux cloud container, SDK 37.1)

- `:app:testDebugUnitTest --max-workers=1`: 2,069 tests, 0 failed, 165 skipped.
- `:app:lintDebug`: 0 errors (re-run alone; the first run was killed by the memory limit).
- `:app:assembleRelease` on `579b4e4`: succeeds, R8 included (unsigned: no upload key in the cloud). R184 confirmed fixed.
- scan-bench `enhance`: Enhance off for Black and white measured and rejected (DocScanner dev text contrast 95.6 to 89.7).
- scan-bench `docscanner split=val`: 93/112 under 2 % (unchanged); failures traced in R206.
- Not run: `bundleRelease` signed, phone checks.

## Latest results (2026-12-09, F436 + F437, on `df994f1`, Linux cloud container, SDK 37.1 installed in the session)

- `:app:testDebugUnitTest --max-workers=1` (one worker: two workers ran out of memory): 2,069 tests, 0 failed, 165 skipped.
- `:app:lintDebug`: 0 errors.
- `scripts/scan-bench` `extra noml hard`: every scene identical to the run before F437 (pages 50/50, extra 21/21, cards 9/9, hard 12/12, no-page 0/12).
- Not run: release build, `bundleRelease`, phone checks.
## Latest results (2026-12-09, benchmark check on `50b48e2`, page finder and timing repeated on `b9e4906` (after F437), Linux cloud container, no Android SDK, no phone)

Desktop `scripts/scan-bench` only (desktop JVM, not a device claim); files `scripts/scan-bench/results/bench-2026-12-09-*.txt`.
- Page finder, all gates kept: `extra noml hard smallobj marginrule stack`: pages 50/50 (worst err 0.58%), extra 21/21, cards 9/9, colour 17/17, hard 12/12, no-page cropped 0/12, small light objects 0/7, margin rule 8/10 (same as `t97-f415c`), stacks 4/4 (T120 recorded 3/4). `docscanner split=val` 93/112 (gate 93). Report only: `split=test heldout` 32/48, `split=owner-test heldout` 5/14 (T120's "Owner-test 12/12" above does not match; this run agrees with `PROJECT_CONTEXT_FOR_AGENTS.md` section 6).
- Filters: `enhance`, `t50`, `t74`, `marks` identical to `t123-*-after` / `t98-marks-after` apart from timing lines (Auto paper σL p90 3.58, contrast median 75.4, 0/112 lower).
- `dataset selftest` PASS, `dataset check` 174 rows 0 problems, `real selftest` PASS; DocScanner 160/160 fetched and verified.
- Repeated on `b9e4906` (F437 changed `DocumentEdgeDetector.kt`; filter code unchanged since `50b48e2`): synthetic set, DocScanner val, held-out and owner-test give the same per-photo results (ms column aside); frame p50 19.97 ms (`bench-2026-12-09-timing-tip-b9e4906.txt`).
- `timing`: this machine (2.10 GHz) is slower than the earlier ones (2.30 GHz), so compare on one machine: frame p50 now 19.41 / 23.49 ms (two runs) vs 21.31 ms on pre-F423 `4661a09`: within noise, no slowdown seen.
- Not run: `ExportTimingTest` and unit tests/lint (no Android SDK here), every phone benchmark (macrobenchmark, `OcrAccuracyBenchmarkTest`, `ScanDetectionBenchmarkTest`, R167b), competitor kit.

## Latest results (2026-12-06, T125 F429 slider names, on `5f0f7f99`, Linux cloud container, SDK 37.1 installed in the session, Maven Central via Google mirror)

- `:app:testDebugUnitTest` (`-Xmx3g --no-build-cache --max-workers=2`): 2,041 run, 0 failed, 165 skipped; `:app:lintDebug` run separately: 0 errors, 97 warnings. Ran before the final `git pull --rebase`. Not run: release build, device checks, CI. Known: with Material 3 `TooltipBox` on Home's icon buttons (F428, withdrawn) `LaunchSmokeTest` recreate never finishes.

## Latest results (2026-12-06, T128 F433, on `34d354f`, fresh Linux cloud container, SDK 37.1 installed in the session, Maven Central via Google mirror)

- `:app:testDebugUnitTest` 2,059 run, 0 failed, 165 skipped; `:app:lintDebug` run separately: 0 errors, 97 warnings. Not run: release builds, device tests.

## Latest results (2026-12-06, T128 F430 + F431, on `5a14777f` rebased onto `f59a9a98`, Linux cloud container, SDK 37.1 installed in the session, Maven Central via Google mirror)

- `:app:testDebugUnitTest` 2,055 run, 0 failed, 165 skipped (this is also the first full run that includes T120's F423 page-finder change: passes); `:app:lintDebug` run separately: 0 errors, 97 warnings. Not run: release builds, device tests.

## Latest results (2026-12-06, T120 / F423 stack top-sheet rule + curved-aware bench, on tip + T120 changes, Linux cloud container, Android SDK installed in the session)

- Scan-bench: pages 50/50, extra 21/21, ID 9/9, hard 12/12, no-page 0/12, small 0/7, stacks 3/4 <2% err (4/4 cropped). DocScanner val 93/112. Owner-test 12/12. Timing 12.39 ms p50 (baseline 13.65 ms). Scanner unit tests 326 pass. `:app:lintDebug` 0 errors. Full `:app:testDebugUnitTest` NOT RUN (Maven Central rate-limited Robolectric `nativeruntime-dist-compat-1.0.20.jar`; scanner tests pass, Robolectric UI tests not reached).

## Latest results (2026-12-06, T125 F427 dialog keyboards, on `ff169bd7`, Linux cloud container, SDK 37.1 installed in the session, Maven Central via Google mirror)

- `:app:testDebugUnitTest` (`-Xmx3g --no-build-cache --max-workers=2`): 2,039 run, 0 failed, 165 skipped; `:app:lintDebug` run separately: 0 errors, 97 warnings. Both ran on the tree before the rebase onto `65f360d6` (T123, two imaging files); not re-run after it. Not run: release build, device checks, CI.

## Latest results (2026-12-06, T124 / F426 Home tour restored + camera-first hand-off, on `4c407b32`, Linux cloud container, SDK 37 installed in the session, Maven Central via Google mirror)

- `:app:testDebugUnitTest` 2,032 tests in 344 classes, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 96 warnings. New: `FirstRunHintsTest` (2 cases), `HomeTourLayoutTest`. Note: `-Xmx3g` must come before the task name (`-Dorg.gradle.jvmargs=-Xmx3g`). Device check R193.

## Latest results (2026-12-06, T123 / F425 stage 1, tree `da3499eb` plus the T123 change, Linux cloud container, SDK 37.1 installed in the session, Google Maven mirror)
- `:app:testDebugUnitTest`: 2,030 tests, 0 failed, 165 skipped (goldens unchanged, memory ceiling passes). `:app:lintDebug`: 0 errors, 105 warnings. `scan-bench enhance`, `t50`, `t74` before/after in `scripts/scan-bench/results/t123-*.txt`: DocScanner dev Auto paper σL p90 5.94 → 3.58, local text contrast median 68.5 → 75.4, 0/112 lower than original; synthetic and t50/t74 unchanged. Not run: phone, bundleRelease, DocScanner test split.

## Latest results (2026-12-05, T118 F423 application ID change to com.scanpro.android, tip after `247c3bab`)

- `:app:testDebugUnitTest` 2,029 run, 0 failed; `:app:lintDebug` exit 0; `bundleRelease` (R8, `allowMissingPolicy`) OK; `r8-keep-check.py` PASS. Bundle manifest confirms `com.scanpro.android` only. Not run: device checks.

## Latest results (2026-12-05, T118 re-verification of T117 steps 1-11 on tip `caa77e69`, Linux cloud container)

- Compile and unit-test compile clean, no fixes needed; `:app:testDebugUnitTest` 2,029 run, 0 failed, 165 skipped; `:app:lintDebug` exit 0; scan-bench gates unchanged (50/50, 9/9, no-page 0/12, extra 21/21, hard 12/12); `bundleRelease` (R8, `allowMissingPolicy`) OK; `r8-keep-check.py` PASS. Suite, lint and bundle run separately with Gradle stopped between. Not run: device checks, CI.

## Latest results (2026-12-05, T118 verification of T117 steps 1-4 at `dbde60e8`, Linux cloud container)

- At `dbde60e8` (steps 1-4 only; later steps and the revert/re-apply were not run by T118): compile and unit-test compile clean with no source fixes, no persisted class names moved, `:app:testDebugUnitTest` 2,029 run, 0 failed, 165 skipped, `:app:lintDebug` exit 0, `assembleRelease` (R8) OK, `r8-keep-check.py` PASS, scan-bench gates unchanged (50/50, 9/9, 0/12 no-page, extra 21/21, hard 12/12). The scan-bench stub `R.kt` lacked `scan_quality_check_edges` (T107), so scan-bench did not compile; added in the next commit. Run suite and lint separately after `./gradlew --stop`, with `-Pscanpro.testHeap=3g -Pkotlin.compiler.execution.strategy=in-process` (daemons held ~8 GB; a test worker was OOM-killed). Not re-verified on the current tip.

## Latest results (2026-12-05, T117 code-structure tidy-up, tree `a1297e9`, run locally by the owner)

Steps 1 to 11 of `docs/CODE_STRUCTURE_AUDIT_2026-12-05.md` (step 12 not started; steps 8 to 10 partial). Each step was re-applied one at a time and the owner ran the checks after it; the final tip `a1297e9` was checked as a whole. Reported by the owner (the agent has no working Gradle in the cloud container): `:app:compileDebugKotlin`, the full unit suite, `lintDebug` and the screenshot tests PASS. Intermediate steps also passed compile and the unit suite, with scan-bench after steps 2b, 3, 6 and 10, layout tests after steps 4, 7, 8 and 9. Test and warning totals were not reported to the agent, so none are recorded here. NOT run: a phone pass of camera, review, tools, library and document screens (the camera and review checks for step 6 and step 10 are still owed, see `PHONE_PASS.md`), `bundleRelease`. A first attempt of steps 2 to 11 in one batch failed to compile (step 8 lacked an `android.net.Uri` import) and was reverted before this series.

## Latest results (2026-12-05, T113 / F421, on `1857c89` plus the T113 test and docs, Linux cloud container, SDK 37 installed in the session, Google Maven Central mirror)

- `:app:testDebugUnitTest` (run alone; with lint in parallel a test worker was killed for memory): 2,028 tests, 0 failed. `:app:lintDebug`: exit 0. New: `BackupFixtureTest` (v1 and v2 samples). Not run: device checks, release build.

## Latest results (2026-12-05, T115 repair, tree `1857c89`, Linux cloud container, SDK 37.1 installed in the session, Google Maven Central mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`: `:app:testDebugUnitTest` 2,027 run, 0 failed, 165 skipped (test heap 3 GB); `:app:lintDebug` 0 errors, 106 warnings; `:app:assembleDebug` OK. Not run: release builds, device tests, CI.

## Latest results (2026-12-05, T112 / F422 R190 hint pill + P3 triage, on `15cda07`, Linux cloud container, SDK 37.0 installed in the session, Google Maven Central mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`: `:app:testDebugUnitTest` 1,995 run, 0 failed, 165 skipped; `:app:lintDebug` 0 errors. **Re-run on the repaired tip `ef5c9566` (after T115's `1857c89`): 2,027 run, 0 failed, 165 skipped; lint 0 errors; the caveat below no longer applies.** Earlier caveat: the tip `15cda07` did not compile (`PdfExporter.kt:220` calls `planStrip`, which the merge `adf938a` dropped; T108's file, not touched here). Both gates ran with `PdfExporter.kt` and `PdfTextGeometry.kt` taken from `2c623ef` in the working tree only (not committed). Not run: device, scan-bench, release build.

## Latest results (2026-12-05, T107 / F420 crop safety net, tree `56838e8` on `57f13bc`, Linux cloud container, SDK 37.1 installed in the session, Google Maven mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`: `:app:testDebugUnitTest` 2,024 run, 0 failed, 165 skipped on the merged tree (tip `57f13bc` + this change, incl. the T111 flag-clearing fix; a first combined suite+lint run lost its Gradle daemon and was repeated separately); `:app:lintDebug` 0 errors, 105 warnings (an earlier lint run failed MissingTranslation until the five locale rows were added). Not run: device, scan-bench (no detector change), release build.

## Latest results (2026-12-05, T109 F419 on top of `4018fdf`, Linux cloud container, SDK 37.1 installed in the session, Maven Central via Google mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`: `:app:testDebugUnitTest` 2,003 tests in 336 classes, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings. Not run: device check of the HD switch, release build.
- Merged tree `2116b55` (T109 on top of T108 `ddbc6bd`): `:app:testDebugUnitTest` 2,015 tests in 338 classes, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings. One earlier run of the same tree aborted the test JVM (SIGABRT, `Class not found: java/nio/ShortBuffer`, native, after 83 tests); the identical re-run passed, cause not found.
## Latest results (2026-12-05, T108 F418, on `4d4ef95` plus the T108 code commit, Linux cloud container, Android SDK 37.1 installed in the session)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`, daemons stopped first, tests and lint as separate runs: `:app:testDebugUnitTest` 2,012 tests in 338 classes, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings. After merge `adf938a` reverted `PdfExporter.kt` (tip did not compile), T108 restored it on `328ec23`: full `:app:testDebugUnitTest` 1,992 tests in 336 classes, 0 failed, 165 skipped (fewer than 2,016 because the tip no longer contains `RepositoryStaleSnapshotTest`, `RepositoryStructureMergeTest`, `LicenceScreenTest`, `GutterFinderTest`: other merge losses, not touched by T108); `:app:lintDebug` 0 errors, 105 warnings. Re-run on the earlier tip `2c623ef` (after the review fix for an unmappable redaction mark, clean tree): `:app:testDebugUnitTest` 2,016 tests in 338 classes, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings. `pdftotext -bbox` (poppler) read the exported PDF's words and positions. Not run: release builds, a phone, other PDF viewers, CI.

## Latest results (2026-12-05, branch tips `114c561`, `ef087f1` and `1a5ee0f`, run one after another by T96, Linux cloud container, SDK 37 installed in the session, local Maven mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`, test heap 3 GB, idle daemons stopped before each run. `:app:testDebugUnitTest` / `:app:lintDebug`:
  - `114c561` (T104 R185/R184/R186 first round, F415 shade check): 1,987 tests in 334 classes, 0 failed, 165 skipped; lint 0 errors, 105 warnings.
  - `ef087f1` (adds T105 F417, Jaudiotagger removed, licences screen): 1,992 tests in 335 classes, 0 failed, 165 skipped; lint 0 errors, 105 warnings.
  - `1a5ee0f` (adds T104's correction-race fix and R188, F415 in Book mode only): 2,000 tests in 336 classes, 0 failed, 165 skipped; lint 0 errors, 105 warnings.
- Not run: release builds, device tests, CI.

## Latest results (2026-12-05, T104 T96 fix and R188, tree `5ca3459` on `f1dddc3`, Linux cloud container, SDK 37 installed in the session, Maven mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`, idle daemons stopped first: full `:app:testDebugUnitTest` **1,995 tests in 335 classes, 0 failed, 165 skipped**; `:app:lintDebug` **0 errors, 105 warnings**. This full run was on the tree before the last rebase onto `f1dddc3` (F417, Jaudiotagger removal, other files); after the rebase the `Repository*`, `DocumentRepositoryRedrawTest`, `MigrationChainTest` and `EditHistoryTest` classes were run again: 86 tests, 0 failed. The full suite was then run on the pushed tip `6647468` (clean tree, idle daemons stopped first): **2,000 tests in 336 classes, 0 failed, 165 skipped**; `:app:lintDebug` **0 errors, 105 warnings**. Not run: release builds, a phone, CI.
- New: `RepositoryStaleSnapshotTest` 18 (4 for T96's correction races: filter, crop, re-read, and a redaction still replacing a correction), `RepositoryStructureMergeTest` 4. A first run of the crop race failed because the test cropped to the default quad (no word moves); the test now uses a real crop.
- Not run: release builds, a phone, CI.

## Latest results (2026-12-05, T105 / F417 licences and R187, tree `f1dddc3` (rebased onto T104), Linux cloud container, SDK 37 installed in the session, local Maven mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --max-workers=2`, tests and lint as separate runs (a first combined run lost its daemon): `:app:testDebugUnitTest` 1,992 tests, 0 failed, 165 skipped (includes the 5 new `LicenceScreenTest` cases); `:app:lintDebug` and `:translate:compileReleaseKotlin` BUILD SUCCESSFUL (lint has no error-level results; the SARIF holds 105 warnings, as before).
- `python3 -I tools/licence-catalog.py check` passes (asset and `THIRD_PARTY_NOTICES.md` match the manifest). Regenerate with `resolve` then `build` after any dependency change.
- `-Dorg.gradle.jvmargs=-Xmx3g --max-workers=1 :app:bundleRelease -Pscanpro.allowMissingPolicy=true` (R8 on, unsigned test bundle, with `:translate`) BUILD SUCCESSFUL in 8 m 30 s: `app-release.aab` 62,462,244 B (62.5 MB; not compared with earlier bundles, other trees, and no size gate was run). It contains `base/assets/third_party/licence_catalog.json` (123,996 B).
- `python3 -I scripts/ci/r8-keep-check.py`: PASS (12,665 classes in `mapping.txt`, 22 named classes, 2 packages, 7 ML Kit registrars). It first failed because it still required `org.jaudiotagger.*`; that expectation is removed (the package has 0 entries in `mapping.txt`, as intended for R187).
- Not run: device tests (including the licences screen on a phone), CI, the bundle's `inventory` command, `size-report.sh`.
## Latest results (2026-12-05, T104 R185/R184/R186, tree `d5bbbb3` rebased on `d9793aa`, Linux cloud container, SDK 37 installed in the session, Maven mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`, idle daemons stopped first (a run with a 5 GB leftover JVM resident was SIGKILLed with exit 137 and is not counted): `:app:testDebugUnitTest` **1,987 tests in 334 classes, 0 failed, 165 skipped**; `:app:lintDebug` **0 errors, 105 warnings**.
- Targeted: `RepositoryStaleSnapshotTest` 14, `MigrationChainTest` 5, `RepositoryEditsTest` 12 pass; on the pre-change tree 4 of the 7 new tests that compile there failed. An earlier full run (before the rebase) had 2 failures, `DocumentRepositoryRedrawTest.anOrdinaryEditKeepsTheOldTextWhenReadingFails` and `RepositoryBugFixesTest.aFailedReadStillSavesTheEditWithoutNewText`, from clearing text after any failed read; fixed by `wordsMoved`.
- Not run: release builds, a phone, CI.

## Latest results (2026-12-05, branch tip `ef0a895` (includes F414 fix, F415), run by T96, Linux cloud container, SDK 37 installed in the session, local Maven mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`, test heap 3 GB, idle daemons stopped first: `:app:testDebugUnitTest` 1,972 tests in 333 classes, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings.
- Not run: release builds, device tests, CI.
## Latest results (2026-12-05, Android Studio agent, Mac, `e5c7f145` (code as `2ee8d594`), `scripts/phone-release.sh`)

- `:app:assembleRelease -Pscanpro.sideload=true -Pscanpro.allFilesAccess=false -Pscanpro.allowMissingPolicy=true`: BUILD SUCCESSFUL, about 70 min on the Mac (R8 and `lintVitalRelease` the longest), no local R8 rule needed. Universal APK 110,262,421 bytes, signed with the shared QA key, `apksigner verify` passes.
- Install on OnePlus CPH2569 (`dc6b0551`): NOT installed. `INSTALL_FAILED_UPDATE_INCOMPATIBLE`: the phone's `com.scanpro.android` (eb12f1e0) has a throwaway key whose password is lost; stopped under stop rule 7, waiting for the owner. Not run: launch, logcat check, `installDebug`, unit tests (docs and script only).

## Latest results (2026-12-05, Mac terminal agent, release build on the Mac, commit `eb12f1e0` in a separate clean worktree, local-only R8 rule)

- `-Pscanpro.sideload=true -Pscanpro.allFilesAccess=false :app:assembleRelease` **FAILED in R8 on the plain commit**: missing class `com.google.android.gms.common.annotation.NoNullnessRewrite` (R184). With AGP's generated `-dontwarn` rule added locally (not committed) it **succeeded** (EXIT 0; about 12 minutes on a Mac that was also running another session's Gradle; the first two attempts were killed when IDE shell calls timed out, so use a fully detached process).
- APK sizes (unsigned): universal 119.7 MB, arm64-v8a 49.6 MB, armeabi-v7a 38.1 MB, x86_64 58.6 MB (T84 had arm64-v8a 47.2 MB). `zipalign -c -P 16 4` accepted the universal APK. Signed with a throw-away key kept outside the repo (`apksigner verify` OK), installed on the OnePlus CPH2569 with `adb install` (Success).
- On the phone: `AS-1` to `AS-5` results are in `docs/agents/ANDROID_STUDIO_TASKS.md`; 0 crashes and 0 ANRs for `com.scanpro.android` over the session.
- **Not run:** unit tests, lint, `bundleRelease`, the macrobenchmark module, any run on a second phone, the baseline-profile task.

## Latest results (2026-12-05, branch tip `a6ffecb` (includes F410, F411 rounds 1-4, F413), run by T96, Linux cloud container, SDK 37 installed in the session, local Maven mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`, test heap 3 GB: `:app:testDebugUnitTest` 1,967 tests in 332 classes, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings.
- The first suite attempt died before any test ran ("Gradle build daemon disappeared unexpectedly"): idle Gradle, Kotlin and scan-bench daemons from earlier runs held about 12 of the container's 15 GB. After `./gradlew --stop`, `gradle --stop` in `scripts/scan-bench` and stopping the Kotlin daemon, the re-run passed. Stop daemons between long builds and bench runs in a 15 GB container.
- Not run: release builds (T96 ran `:app:assembleRelease` and `r8-keep-check.py` on `75de6b5` for the F413 review: both PASS), device tests, CI.

## Latest results (2026-12-05, T98 / F412 filter fidelity, R183, on `1358707`, Linux cloud container, SDK 37 installed in the session, local Maven mirror; gates on the T98 tree before merging T97/T99/T100, see the merge check below)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`: `:app:compileDebugKotlin` PASS; full `:app:testDebugUnitTest` 1,961 tests, 0 failed, 165 skipped (new `FilterFidelityT98Test` 4; 10 filter goldens regenerated on purpose with `-Pscanpro.updateGoldens=true`, mean change 1.7-2.8 of 255, checked by eye; the old whiteboard equivalence check removed, its rule changed); `:app:lintDebug` 0 errors, 106 warnings.
- Merge check on `70206bd` (T98 merged with T97 F411/F414-claim, T99 F413, T100): full `:app:testDebugUnitTest` 1,967 tests, 0 failed, 165 skipped (the first attempt lost its Gradle daemon to the memory limit; re-run after stopping it). `:app:lintDebug` on `bbe2643` (app sources identical to `70206bd`/`0fd05e4`): 0 errors, 105 warnings.
- `scan-bench` before/after (`results/t98-*.txt`): `enhance` (rewritten metrics, synthetic + DocScanner dev, never test), `t50`, `t74`, `marks`, `timing` (filters p50 within +20 %; Whiteboard enhance-on +17 %). Not run: `bundleRelease`, any phone (filter look and speed on a device), the DocScanner test split (filters were not tuned on it and it was not measured).

## Competitor benchmark kit (2026-12-05, T100, R171)

`python3 -I scripts/competitor-bench/compare.py selftest`: 14 checks, SELFTEST OK (synthetic inputs, no network). Not run: any competitor app or real export (BLOCKED (phone), AS-6). No Gradle build or app test run for this change (docs and Python only).
## Latest results (2026-12-05, T97 / F415 review fix, tree `6b5d24a`, Linux cloud container, SDK 37 installed in the session, `--no-build-cache --max-workers=2`, `-Xmx3g`)

- Scanner tests + `MatFiltersGoldenTest` 340 run, 0 failed. Full `:app:testDebugUnitTest` 1,972 run, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings. Both PASS.
- `scan-bench`: `extra noml hard smallobj marginrule`: pages 50/50, extra 21/21, cards 9/9, hard 12/12, no-page 0/12, small light objects 0/7, flat pages with a margin rule 5/5 (none cut); `docscanner split=val` 94/112 (measured with a temporary manifest copy without the owner-* rows; the same 94/112 with the real manifest on `ef0a895`, where `dataset check` passes: T95 fixed the rows in `9f83189`). Frame p50 alternating pre-round-3 / now: 14.53 / 14.91 / 14.45 / 15.85 ms (vs T94's 13.65 ms: +9 %, +16 %, cap +20 %). Held-out split not scored.
- Not run: release builds, any device test.

## Latest results (2026-12-05, T97 / F415 open-book gutter + F414 review fix, tree `2bcf92f`, Linux cloud container, SDK 37 installed in the session, `--no-build-cache --max-workers=2`, `-Xmx3g`)

- Scanner tests + `MatFiltersGoldenTest` 339 run, 0 failed. Full `:app:testDebugUnitTest` 1,971 run, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings. Both PASS.
- `scan-bench`: `docscanner split=val` 94/112 in Document, Receipt, Book, Whiteboard and Text modes (pre-T97 61/112 in each); `extra noml hard smallobj` Document: pages 50/50, extra 21/21, cards 9/9, hard 12/12, no-page 0/12, small light objects 0/7; other modes no count worse than pre-T97. Held-out third look 32/48. Timing within noise of the pre-round-3 detector.
- Correction (later the same day): the owner-* rows were already fixed by T95 in `9f83189` (labels, `owner-test` split in the check, guard and bench); T97's failing runs used a checkout from before it. On `ef0a895` `dataset check` passes (174 rows, 0 problems) and `docscanner split=val` gives the same 94/112.
- Not run: release builds, any device test.

## Latest results (2026-12-05, T97 / F414 detector round 2, tree `dc4cfea`, Linux cloud container, SDK 37 installed in the session, `--no-build-cache --max-workers=2`, `-Xmx3g`)

- Scanner tests + `MatFiltersGoldenTest` 336 run, 0 failed (one intermediate run failed `ScanModeFinderTest` when the new steps were keyed to document mode only; fixed before the push). Full `:app:testDebugUnitTest` 1,965 run, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings. Both PASS.
- `scan-bench`: `docscanner split=val` 93/112; `extra noml hard smallobj`: pages 50/50, extra 21/21, cards 9/9, hard 12/12, no-page 0/12, small light objects 0/7; held-out second look 32/48; `timing` p50 13.27 / 14.04 ms (desktop JVM, not a device claim).
- Not run: release builds, any device test.

## Latest results (2026-12-05, T97 / F411 classical detector on real photos, tree `9041b5b`, Linux cloud container, SDK 37 installed in the session, `--no-build-cache --max-workers=2`, `-Xmx3g`)

- Targeted scanner tests (`RealPhotoRankingTest`, `PageLikenessTest`, `ScanModeFinderTest`, `DetectorMapSizeTest`, `LiveChromaTest`, `PageQualityTest`, `MlScannerModelTest`, `MatFiltersGoldenTest`) 63 run, 0 failed. Full `:app:testDebugUnitTest` 1,964 run, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings. Both PASS. One earlier full run was killed by the container's memory limit; re-run after stopping the Gradle daemons.
- `scan-bench`: `docscanner split=val` 91/112 under 2 % (was 61); `extra noml hard smallobj`: pages 50/50, extra 21/21, cards 9/9, hard 12/12, no-page 0/12, small light objects 1/6; `docscanner split=test heldout` 32/48 on the final code; `timing` frame p50 13.65 / 14.84 ms (desktop JVM, not a device claim). Files in `scripts/scan-bench/results/t97*`.
- Build notes: Maven Central 429 again; a session-only init script in `~/.gradle/init.d/` points Central at `maven-central.storage-download.googleapis.com` (not committed). Android SDK installed with cmdline-tools 13114758 (`platforms;android-37.0`, `build-tools;36.0.0`, platform-tools; licences accepted, as in earlier sessions).
- Not run: release builds, any device test.

## Latest results (2026-12-05, T99 / F413 R161 LiteRT GPU dropped, tree `8e3bf04`, Linux cloud container, SDK 37.1 installed in the session, `--max-workers=2`, `-Xmx3g`)

- `:app:testDebugUnitTest` 1,958 run, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 105 warnings. Both PASS.
- Sideload `-Pscanpro.sideload=true :app:assembleRelease` (unsigned): arm64-v8a 49,582,865 B (47.3 MB) before, 46,322,362 B (44.2 MB) after. Over the 40 MB budget in `size-report.sh`, which was not raised.
- `:app:bundleRelease -Pscanpro.allowMissingPolicy=true`: 46.3 MB bundle (unsigned). `bundletool-all` 1.18.3 `build-apks` (throw-away key) then `get-size total --dimensions=ABI`: arm64-v8a 15.65 to 15.70 MB, armeabi-v7a 14.61 to 14.66 MB, x86_64 18.23 to 18.28 MB (base only).
- Build notes: the baseline release build first failed in R8 on `com.google.android.gms.common.annotation.NoNullnessRewrite` (fixed with a `-dontwarn`). Maven Central answered 429 for the 165 MB Robolectric `nativeruntime-dist-compat` jar; an init script adding `maven-central.storage-download.googleapis.com` as a repository fixed it (not committed).
- Not run: `r8-keep-check.py`, `release-check.sh`, any device test.

## Latest results (2026-12-05, F411 code (`4bed6fd`, T97), run by T96 for the F411 review, Linux cloud container, SDK 37 installed in the session, local Maven mirror)

- Tree: `eb12f1e`, whose app and build files are identical to `4bed6fd` (only board commits on top).
- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`, test heap 3 GB: `:app:testDebugUnitTest` 1,960 tests in 331 classes, 0 failed, 165 skipped; `:app:lintDebug` 0 errors, 106 warnings.
- Not run: release builds, device tests, CI.

### Previous results (2026-12-05, T96 / F410 OCR benchmark (R168), gates on `0607583`, rebased unchanged as `f145118`, Linux cloud container, SDK 37 installed in the session, local Maven mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`, test heap 3 GB: `:app:compileDebugUnitTestKotlin` and `:app:compileDebugAndroidTestKotlin` PASS; targeted `OcrScoringTest` 10, `OcrBenchReportTest` 10, `OcrLanguageTierLayoutTest` 2 PASS, `OcrSavedOutputScoringTest` skipped (no run folder; it was run once by hand on a made-up folder and wrote its table). Full `:app:testDebugUnitTest` 1,957 tests, 0 failed, 164 skipped; `:app:lintDebug` 0 errors, 106 warnings.
- On the rebased tree (adds T94's `ExportTimingTest`): the OCR tests above plus `ExportTimingTest` (1, skipped by its own switch) PASS.
- Full suite re-run on the branch tip `580ed13` (R168 code plus T94, T95, T97, T98 and board commits since): `:app:testDebugUnitTest` 1,958 tests in 330 classes, 0 failed, 165 skipped. Lint not re-run.
- Not run: `OcrAccuracyBenchmarkTest` (needs the phone; every OCR number is BLOCKED (phone)), release builds, CI.

### Previous results (2026-12-05, T94 / F403-F405 measurement, on `499261c`, Linux cloud container, Android SDK installed in the session)

- Gates (`-Dorg.gradle.jvmargs=-Xmx3g`, test heap 3 GB, `--no-build-cache --max-workers=2`, Maven Central through Google's mirror by a temporary init script, not committed): targeted `SCANPRO_TIMING=1 :app:testDebugUnitTest --tests '*ExportTimingTest*'` PASS; full `:app:testDebugUnitTest` 1,912 run, 0 failed, 164 skipped (ExportTimingTest skips without its variable, as intended); `:app:lintDebug` 0 errors, 106 warnings (the last record said 75; T94's only app change is a test file, which `lintDebug` does not check, so the rise comes from other commits or the lint version). The first full run was killed by the container's memory limit (orphaned test worker); re-run after stopping it.
- Bench (desktop JVM, not a device claim): `timing` (two runs, `results/t94-timing.txt`, `t94-timing-run1.txt`), `docscanner split=val` and, once, `split=test heldout` (`results/t94-docscanner-*.txt`), `extra noml hard` (`results/t94-extra-noml-hard.txt`, summary identical to `t72-after.txt`), `dataset selftest` 12/12, `dataset check` 160 rows 0 problems, `real selftest` PASS. `enhance` ran but its output is degenerate (R183), not used.
- Not run: `bundleRelease`, any phone step (R167b procedure in `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md`).

### Previous results (2026-12-05, F406–F409: F399 review fixes, R177, R176, R174, on `aec6866`, Linux cloud container)

- `-Dorg.gradle.jvmargs=-Xmx3g --max-workers=2`, test heap 3 GB, clean results folder: `:app:compileDebugKotlin` PASS;
  `:app:testDebugUnitTest` 1,924 tests in 322 classes, 0 failed, 163 skipped; `:app:lintDebug` 0 errors, 106 warnings.
- scan-bench `extra noml hard` before (F399 review, unchanged inputs) and after: pages 50/50, extra 21/21, ID 9/9,
  no-page 2/12, hard 11/12 both times. The after run needed `scan_quality_not_checked` in the bench stub `R.kt`, added
  locally and reverted (T94 owns the bench); without it the bench does not compile.
- Not run: release builds, device tests, CI (R178, R182).

### Previous results (2026-12-05, T93 / F401 low storage + F402 text caps, on `2e1e402`, Linux cloud container, SDK 37 installed in the session, local Maven mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`: targeted tests `PdfExportStorageTest` (5), `PdfTextCompleteTest` (3), `ImportLowStorageTest` (2), `PdfJpegEmbedTest`, `ImportScanPipelineTest`: PASS. Full `:app:testDebugUnitTest`: 1,921 tests, 0 failed, 163 skipped; `:app:lintDebug`: exit 0 (both on the tree rebased onto the board's latest). Not run: device check, release build, instrumented tests.

### Previous results
### Previous results (2026-12-05, T92 / F400 safe release logs, on `9370ccc` before its rebase to `2455180`, Linux cloud container)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`, clean results folder: `SafeLogTest` 4/4; `:app:testDebugUnitTest`
  1,894 tests in 315 classes, 0 failed, 163 skipped; `:app:lintDebug` 0 errors, 105 warnings. Not run: release builds, scan bench (no scan or filter change), a phone.

### Previous results (2026-12-05, U6 / F396, U7 / F397, U9 / F398, on `281111e`, Linux cloud container)

- `-Dorg.gradle.jvmargs=-Xmx3g --max-workers=2`, test heap 3 GB, clean results folder: `:app:compileDebugKotlin` PASS;
  `:app:testDebugUnitTest` 1,899 tests in 317 classes, 0 failed, 163 skipped; `:app:lintDebug` 0 errors, 106 warnings.
- Not run: release builds, device tests, CI; the U7 shared transition was not measured (R179, R180, R181).

### Previous results (2026-12-05, T91 / F399 page-turn capture on `383535b9`, Linux cloud container, local Maven mirror)

- `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`: `:app:testDebugUnitTest` 1,898 tests, 0 failed, 163 skipped (run before rebasing onto docs-only changes); `:app:lintDebug` 0 errors. Not run: any phone check (R178 / S25b), release build.

### Previous results (2026-12-05, U5 / F394 share in 3 taps + U2 / F395 auto-capture default, on `537a328`, Linux cloud container)

- `-Dorg.gradle.jvmargs=-Xmx3g --max-workers=2`, test heap 3 GB, clean results folder: `:app:compileDebugKotlin` PASS;
  `:app:testDebugUnitTest` 1,890 tests in 314 classes, 0 failed, 163 skipped; `:app:lintDebug` 0 errors, 105 warnings.
- A first run broke on `in-progress-results-generic.bin` missing: two Gradle runs had shared the results folder (a
  backgrounded duplicate); not a test failure. Not run: release builds, device tests, CI (R164, R165).

### Previous results (2026-12-05, F392 rating sheet + U8 / F393 empty states, on `cb9c176`, Linux cloud container)

- `-Dorg.gradle.jvmargs=-Xmx3g --max-workers=2`, test heap 3 GB, local Maven mirror: `:app:compileDebugKotlin` PASS;
  `:app:testDebugUnitTest` 1,882 tests in 312 classes, 0 failed, 163 skipped; `:app:lintDebug` 0 errors, 104 warnings.
- Not run: release builds, device tests, CI (R162, R163).

### Previous results (2026-12-05, full unit suite on merge `52e8537` (T74c, backup, read-aloud), Linux cloud container)

- `:app:testDebugUnitTest` (`-Xmx3g`, `--max-workers=1`, clean results folder): 1,874 run, 0 failed, 163 skipped. Not run: lint, `bundleRelease`, a phone.

### Previous results (2026-12-05, U4+U3 / F391 "Scan saved" and the prompt budget, on `d41a94c`, Linux cloud container)

- `-Dorg.gradle.jvmargs=-Xmx3g --max-workers=2`, test heap 3 GB, local Maven mirror: `:app:compileDebugKotlin` PASS;
  `:app:testDebugUnitTest` 1,876 tests in 310 classes, 0 failed, 163 skipped; `:app:lintDebug` 0 errors, 104 warnings.
- Not run: release builds, device tests, CI; Play's review card cannot show in Robolectric (R162).

### Previous results (2026-12-05, U1 / F379 camera-first first run, on `a4a700b`, Linux cloud container, local Maven mirror)

- `:app:compileDebugKotlin` PASS; `:app:testDebugUnitTest` 1,770 tests in 296 classes, 0 failed, 163 skipped; `:app:lintDebug` 0 errors, 99 warnings.
- Found on the way: `LaunchSmokeTest` "survives being recreated" hung (SDK 24, over 50 min) once a fresh start showed the welcome, whose
  picture looped forever and kept Robolectric's `recreate()` from going idle. Fixed in `a4a700b` (no endless intro-art loop when animations are
  off; the smoke test turns animations off): 70 cases in 130 s. An earlier run was killed by the container's memory limit (a stale Gradle daemon
  and an orphaned test JVM; both stopped).
- After merging the branch (merge `199ef34`, `-Dorg.gradle.jvmargs=-Xmx3g --max-workers=2`, test heap 3 GB): compile PASS; `:app:testDebugUnitTest`
  1,871 tests in 308 classes, 0 failed, 163 skipped; `:app:lintDebug` 0 errors, 104 warnings.
- Not run: release builds, device tests, CI. The U1 change was not checked on a phone (R160).

## Latest results (2026-12-04, T74c / F386, Linux cloud container)

- At `9d83236` (`-Xmx3g`, `--max-workers=1`): `:app:testDebugUnitTest` 1,859 run, 0 failed, 163 skipped; `:app:lintDebug` 0 errors, 75 warnings; quality audit PASS. Benches marks, t50, t74: `scripts/scan-bench/results/t74c.txt`. Not run: `bundleRelease`, a phone.

## Latest results (2026-12-04, T87 / F383 memory ceilings and the B&W fix, Linux cloud container)
## Latest results (2026-12-04, T82 / F390 learned page finder v2, Linux cloud container)

- Gates on `5510f35` (`-Dorg.gradle.jvmargs=-Xmx3g --max-workers=2`, SDK installed in the session, local Maven mirror): `:app:compileDebugKotlin` 0 errors; `:app:testDebugUnitTest` 1,773 tests, 0 failed, 163 skipped; `:app:lintDebug` 0 errors. Running these while TensorFlow training held about 11 GB was killed by the memory limit: train and build one at a time.
- scan-bench `extra noml hard` vs `extra hard` with v1 and v2 (`model=` option): numbers in F390, files `scripts/scan-bench/results/t82-*.txt`. `train_seg.py check` vs `modelcheck`: input identical, output within 1e-7.
- Not run: `bundleRelease`, a phone, real photos (none yet).

### Previous results (2026-12-04, T87 / F383 memory ceilings and the B&W fix, Linux cloud container)

- At `335b63c` (`-Dorg.gradle.jvmargs=-Xmx3g`): `:app:testDebugUnitTest --max-workers=2`: 1,855 run, 0 failed, 163 skipped (`ImagingMemoryCeilingTest` 8/8 on Linux). `:app:lintDebug`: 0 errors, 75 warnings. Quality audit: PASS. `scan-bench t74`: `results/t74-bwfix.txt`. Not run: `bundleRelease`, a phone (R159).
## Latest results (2026-12-04, FULL GATE on `cf7154a`, Linux cloud container, Android SDK installed in the session, `--max-workers=1`, local Maven mirror; CI's steps in CI's order)

- 2026-12-04, T90 R152 (commit after `6eb3b40`): `:app:testDebugUnitTest --tests '*ScheduledBackup*' --tests '*BackupAllTest*'` PASS (3 + 2 + BackupAllTest). Full suite and lintDebug not run yet (T90 runs them once before pushing).
- 2026-12-04, T90 R153: `:app:testDebugUnitTest --tests '*DuplicatePages*'` PASS (4 + 1 layout). Full suite and lintDebug not run yet.
- 2026-12-04, T90 R154: `:app:testDebugUnitTest --tests '*ReadAloud*'` PASS (5). Full `:app:testDebugUnitTest` on `533314d`: 1,872 tests, 171 skipped, 0 failed; `:app:lintDebug`: 0 errors (80 warnings). Not run: release build, R8, connected tests, any phone check.

1. `scripts/ci/scanpro-quality-audit.py`: PASS.
2. `scripts/ci/check-room-schema.sh`: schema files 1 to 5 present.
3. `:app:testDebugUnitTest` (full, clean results folder): 1,773 tests, 0 failed, 163 skipped (opt-in).
4. `:app:lintDebug`: 0 errors, 75 warnings.
5. `:app:bundleRelease -Pscanpro.allowMissingPolicy=true`: built with R8; `app-release.aab` 67,429,479 bytes (64.3 MiB), unsigned; the bundle does not declare `MANAGE_EXTERNAL_STORAGE`.
6. `scripts/ci/r8-keep-check.py`: PASS (13,182 classes; 22 named classes, 3 packages, 7 ML Kit registrars).
7. `check-room-schema.sh --after-build`: the exported schemas match the committed files (version 5).
8. `-Pscanpro.sideload=true :app:assembleRelease`: built; arm64-v8a 47.2 MB, armeabi-v7a 36.3 MB, x86_64 55.8 MB, universal 114.1 MB (unsigned).
9. `scripts/ci/size-report.sh`: **FAILED**: the arm64 sideload APK is 47.2 MB, over the script's 40 MB budget (R161). It was 34.2 MB on `d2dfded` (2026-11-12); when it passed 40 MB was not traced. CI runs this step, so a CI run on this commit would fail here.
10. 16 KB pages: all 22 64-bit `.so` files in the bundle have LOAD alignment 0x4000 or more (ELF program headers read with a short Python script; no NDK here, so `release-check.sh` itself was not run).

Not run: a signed bundle, `bundletool get-size` (the Play download size), `zipalign -c -P 16` on the APKs, the opt-in tests, any phone. The branch has app or build changes after `cf7154a` (38 files by the time this was recorded); they are not covered.

## Latest results (2026-12-04, T74b / F385 marks on the page, Linux cloud container, `--max-workers=2`)

- Merged tree: compile 0 errors; `:app:testDebugUnitTest` 1,857 tests, 0 failed, 171 skipped (new `MarksOnThePageTest`, 3; goldens `fingers` and `chain` regenerated, see F385); `:app:lintDebug` 0 errors, 75 warnings; quality audit PASS.
- Desktop bench (`marks`, `t74`, `t50`, `enhance`) before and after in `scripts/scan-bench/results/t74b-*.txt` and `t74-*.txt`: T50 table 0 of 110 rows beyond tolerance, enhance step 37 to 65 ms per 12 MP page.
- One test run ended with a JVM abort (exit 134) while memory was nearly used up by two large daemons; repeated after stopping them and passed.

## Latest results (2026-12-04, T88 / F384 macrobenchmark and A/B kit, Linux cloud container)

- `:macrobenchmark:compileBenchmarkReleaseKotlin`, `:app:compileDebugKotlin`, `:app:testDebugUnitTest` and `:app:lintDebug`: passed (exit 0) twice: on the tree before the rebase, and again on the rebased tree `a8bfdac` (2026-12-05). Maven Central returned 429 for one Robolectric jar (`nativeruntime-dist-compat`); both runs resolved through the Google mirror of Central via a temporary Gradle init script (not committed). Test and lint counts were not recorded (quiet output).
- `python3 -I scripts/ab-kit/ab_kit.py selftest` ok; `gradle -q run --args="look selftest"` ok; `prepare` end to end on one synthetic photo ok.
- **Not run:** `:macrobenchmark` on a phone (no device here: the three numbers are `not run` in the table above), a release build, the A/B kit on real photos. Gates were not re-run after the later docs commit.

## Macrobenchmark (T88 / F384): cold start, Files scroll, shutter to review

Module `:macrobenchmark` (`ScanProBenchmarks`), release-like app `com.scanpro.android` (variant `benchmarkRelease`: R8 on, profileable, shipped baseline profile). **It cannot run in a cloud session (no phone); it compiles there.** One command, for the Mac agent, OnePlus connected, app **not** being used by the owner, screen on and unlocked, charged, aimed at a page:

```bash
./gradlew :macrobenchmark:connectedBenchmarkReleaseAndroidTest
```

It installs the benchmark-release app (`com.scanpro.android`, its data may be reset; the debug app `com.scanpro.android.debug` is untouched) and runs 5 iterations of each test. Results: `macrobenchmark/build/outputs/connected_android_test_additional_output/.../*.json` and the console. Record the three numbers in the table below with the **commit hash, device and date** (a cloud session never fills this table):

| Metric (test) | Number to take | OnePlus (build, date) | 3-4 GB phone (build, date) |
|---|---|---|---|
| Cold start (`coldStart`) | `timeToInitialDisplayMs` median | not run | not run |
| Files scroll (`filesScroll`) | `frameDurationCpuMs` P50 / P90 / P99 and `frameOverrunMs` P90 | not run | not run |
| Shutter to review (`shutterToReview`) | trace section `ScanPro.shutterToReview` median ms (also `ScanPro.shutterToPage`) | not run | not run |

Notes: `ScanPro.shutterToReview` runs from the shutter press to the review screen being composed; the journey taps Done straight after the shot, so it includes the photo save and a UiAutomator tap (`ScanPro.shutterToPage`, shutter to page counted, has neither). The Files scroll needs documents in the app; first-run screens are skipped by label ("Skip", "Start scanning", "Got it"), so a changed label needs the test updated. The app code only added `scanner/ShutterTrace.kt` and three trace calls in `CameraScannerScreen.kt` (no behaviour change).

## OCR benchmark (R168, F410): CER, WER, reading order and latency per script

`app/src/androidTest/.../ocr/OcrAccuracyBenchmarkTest.kt`. ML Kit runs only on Android, so this is an instrumented test:
**it compiles in the cloud (`:app:compileDebugAndroidTestKotlin`) but needs the phone to run.** Steps for the Mac agent,
OnePlus connected by USB, screen on and unlocked:

```bash
# 1. Install the debug app and its test APK (ML Kit models come from Play services on a normal debug build;
#    add -Pscanpro.bundledMl=true to both commands to test the bundled models instead, and say which in the results).
./gradlew :app:installDebug :app:installDebugAndroidTest
# 2. Let Play services fetch the models once (prepare times then show the download only on the first run).
#    Wi-Fi on. Run the benchmark (about 5-10 minutes; all 10 scripts, 16 recognitions per ML Kit script):
adb shell am instrument -w -e class com.example.scanpro.ocr.OcrAccuracyBenchmarkTest \
  com.scanpro.android.debug.test/androidx.test.runner.AndroidJUnitRunner
#    Optional: -e ocrBenchScripts latin,devanagari to run only some scripts.
# 3. Read the summary and pull the run (images, truth and output text, cases.tsv, summary.md):
adb logcat -d -s OCRBENCH:I
adb pull /sdcard/Android/data/com.scanpro.android.debug/files/ocr-bench ./ocr-bench
# 4. Run it a second time (models now on the phone) for clean cold/warm latency; keep both runs.
# 5. Optional, on the Mac: rescore the pulled runs with the current scorer (writes summary-rescored.md):
./gradlew :app:testDebugUnitTest --tests '*OcrSavedOutputScoringTest' -Pscanpro.ocrBenchDir=$PWD/ocr-bench
```

Record the second run's `summary.md` (device, Android version, debug build, Play-services or bundled models, date) in
`docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md` "OCR accuracy and language tiers", and only then fill
`OcrLanguageTiers.measured` (and update `OcrBenchReportTest.noTierIsShownBeforeAPhoneRun`). The test fails only when
no page could be recognised at all (models missing); a high CER is a measurement, not a failure. Latency is from a debug
build; ML Kit inference is native, so the effect should be small, but say so with the numbers.

## Latest results (2026-12-04, F381 / T79 accessibility pass (T1), Linux cloud container)

- Tree `05fe071` merged with the remote tip as of 22:30 (compile `:app:compileDebugKotlin` and `:app:compileDebugUnitTestKotlin` 0 errors after the merge). On `05fe071` before the merge: `:app:testDebugUnitTest` 1,823 tests, 163 skipped, 0 failed; `:app:lintDebug` 0 errors, 75 warnings.
- New: `A11yScreensTest` (4 variants x 13 screens), `A11yToolsTest` (5), `ThemeContrastTest`, `ContentDescriptionLocalesTest`. Run with `--no-build-cache`: Gradle's build cache restored an incomplete Kotlin output after overlapping builds and gave "cannot find symbol AppViewModel" in generated Hilt code; removing `app/build` and a cache-free run fixed it.
- Not run: `bundleRelease`, TalkBack, a phone, the full suite after the merge.

## Latest results (2026-12-04, T78 / F380 curved pages, Linux cloud container)

- At `8b2c665` (`-Dorg.gradle.jvmargs=-Xmx3g`): `:app:testDebugUnitTest --max-workers=2`: 1,779 run, 0 failed, 163 skipped. `:app:lintDebug`: 0 errors, 75 warnings. Quality audit: PASS. `scan-bench t78`: see `results/t78.txt`; `extra noml hard` identical to `results/t72-after.txt` apart from timings. Not run: `bundleRelease`, a phone, real book photos.
## Latest results (2026-12-04, release build, R8 check, full unit suite and lint on `2e8ce27`, Linux cloud container, `--max-workers=1`, local Maven mirror)

- `:app:bundleRelease -Pscanpro.allowMissingPolicy=true`: built with R8; `app-release.aab` 67,421,399 bytes (64.3 MiB), unsigned (no key here); the bundle does not declare `MANAGE_EXTERNAL_STORAGE`.
- `python3 -I scripts/ci/r8-keep-check.py`: PASS (13,178 classes; 22 named classes, 3 packages, 7 ML Kit registrars).
- `:app:testDebugUnitTest` (full, clean results folder): 1,764 tests, 0 failed, 163 skipped (opt-in). `:app:lintDebug`: 0 errors, 75 warnings.
- Not run: the sideload build, the 16 KB alignment check, the size report, a signed bundle, any phone.
- The branch has app changes after `2e8ce27` (23 files by the time this was recorded); they are not covered by this run.

## Latest results (2026-12-04, T81 / F378 Indic OCR feasibility, Linux cloud container)

- `python3 scripts/ocr-indic-bench/bench.py --out ...`: 153 pages, Tesseract 5.3.4; results in `scripts/ocr-indic-bench/results/ocr-indic-2026-12-04.txt` (summary in `docs/ocr/OCR_INDIC_FEASIBILITY.md`). Docs and bench only: the app's tests, lint and builds were not run; nothing on a phone.

### Previous results (2026-12-04, T71b / F377, Linux cloud container)

- At `29fd8bb`: `:app:testDebugUnitTest --max-workers=2`: 1,756 run, 0 failed, 163 skipped. `:app:lintDebug`: 0 errors, 75 warnings. Quality audit: PASS. Not run: `bundleRelease`, a phone.

### Previous results (2026-12-04, T72 / F374 page-detection robustness on `063c463`, Linux cloud container, `--max-workers=2`)

- `:app:testDebugUnitTest` (full): 1,740 tests, 0 failed, 163 skipped; includes `PageLikenessTest` (8). `:app:lintDebug`: 0 errors, 71 warnings. Quality audit: PASS.
- **Cloud sessions: pass `-Dorg.gradle.jvmargs=-Xmx3g`** (as CI does). With the new 6 GB default (F373, for CodeQL) the first full test and lint run was killed by the container's memory limit; the 3 GB run passed.
- Desktop bench `cd scripts/scan-bench && gradle -q run --args="extra noml hard"` before/after in `scripts/scan-bench/results/t72-baseline.txt` and `t72-after.txt`: no-page crops 6/12 → 2/12, hard cases 10/12 → 11/12 under 2 %, standard set unchanged (50/50, 9/9, 21/21, 17/17); `colour` and `jitter` checked (see F374).
- CodeQL (GitHub default setup) "Analyze (java-kotlin)" succeeded on `5415fcf` with the 6 GB heap (F373); it had failed with OutOfMemoryError at 4 GB.
- After merging the tip (T71, T73, T76, F375): bench numbers identical, scanner tests 284 run, 0 failed.
- Not run: release bundle and R8 check (no keep-rule or dependency change), any phone (R157).
## Latest results (2026-12-04, T84 batch 1, Linux cloud container, SDK installed in the session)

- `:app:compileDebugKotlin`, `:baselineprofile:compileNonMinifiedReleaseKotlin`, `:app:bundleRelease` (before the profile change): OK. bundletool 1.18.3 `get-size total --dimensions=ABI` before: arm64-v8a 17.1 MB, armeabi-v7a 15.9 MB, x86_64 19.9 MB. Compose metrics (before): 3,178 composables, 2,230 skippable, all non-lambda ones skippable. Unit suite and lint: attempted three times (15 tries in all, the last 8 spaced 150 s apart), none ran: Maven Central answered HTTP 429 for `org.robolectric:nativeruntime-dist-compat:1.0.20`, so no tests executed and nothing is recorded as passing. Not run: any phone, the phone. After the profile change: arm64-v8a 17.117, armeabi-v7a 15.869, x86_64 19.863 MB.

## Latest results (2026-12-04, full unit suite and lint on `10e0ea8` (F375), Linux cloud container, `--max-workers=1`, local Maven mirror)

- `:app:testDebugUnitTest` (full): 1,756 tests, 0 failed, 163 skipped (opt-in). `:app:lintDebug`: 0 errors, 75 warnings. A first run with `--max-workers=2` lost its Gradle daemon to the container's memory limit before any test ran; this is the re-run on a clean results folder. Same app code as the tip `6fc749c` (only docs and bench files since). Not run: release build, R8 check, any phone.

## Latest results (2026-12-04, T76 / F376 real-photo bench, Linux cloud container)

- `cd scripts/scan-bench && gradle -q run --args="real selftest"`: PASS (16 checks). Labeller driven with headless Chromium and its `labels.json` read by `real photos=`. Quality audit PASS. The app's unit tests and lint were not re-run: no app code changed.

### Previous results (2026-12-04, F375 T55 remaining MINORs, on `6c9a08b` plus the F375 changes, Linux cloud container, `--max-workers=2`, local Maven mirror)

- Targeted: `:app:testDebugUnitTest --tests "*BookmarksSavedStateTest" --tests "*AdvancedToolPagesLayoutTest" --tests "*PostScanEnhanceTest" --tests "*ScanReview*"`: 33 tests, 0 failed. Not run: the full suite, lint, any release build, any phone.

### Previous results (2026-12-04, T73 / F372 auto-capture steadiness, Linux cloud container, `--max-workers=2`)
## Latest results (2026-12-04, full unit suite on merge `ae2ee8a` (T71 + T70/T72/T73 + F373), Linux cloud container)

- `:app:testDebugUnitTest --max-workers=1` on a clean results folder: 1,755 run, 0 failed, 163 skipped. Not run: lint, `bundleRelease`, a phone.

*Older results (every earlier "Latest results", "Earlier results" and CI run) were moved unchanged to `docs/archive/build-results-to-2026-12-04.md` on 2026-12-04 (T85).*

## Release metrics (one row per release build; filled at Gate 2, R139)

Full record, latest desktop numbers and the template: `docs/RELEASE_METRICS.md`.

Record one row for every build that goes to testers or to Play. Source of each number: corner error, IoU and shutter to saved from the real-photo set (T11, `docs/testing/SCAN_QUALITY_TEST_PLAN.md`); cold start from `$D cold-start 5` on the release build (S62); peak PSS and battery from S63; size from `scripts/ci/size-report.sh`; OCR error from the S28 pages. Leave a cell empty when it was not measured; never copy an old number.

| Build (version, commit) | Date | Corner error (px, median) | IoU (median) | Page found untouched | Shutter to saved (s) | OCR error (CER, printed) | Cold start (s) | Peak PSS 10-page scan (MB) | Battery and heat, 50 pages | AAB size (MB) |
|---|---|---|---|---|---|---|---|---|---|---|
| 4.2.0 (7), `75584a0` (unsigned) | 2026-12-04 | | | | | | | | | 66.9 |

## Unit test inventory

`app/src/test`: imaging (`MatFiltersGoldenTest`, `MatFiltersEquivalenceTest`, `RealPhotoEquivalenceTest`, `CurvedPageTest`,
`PaperColorsTest`, `CropQuadTest`, `PageAdjustmentsTest`), geometry (`QuadMathTest`, `QuadGeometryTest`, `RectMathTest`),
documents/PDF (`PageRangesTest`, `PdfTextLayerMathTest`, `WordPlacementTest`, `FormFieldRulesTest`, `AnnotationRemapTest`,
`DocxExporterTest`, `XlsxExporterTest`, `EditHistoryTest`, `FileSafeNameTest`, `SmartTitleTest`), intelligence
(`DocumentIntelligenceEngineTest`, `BusinessCardParserTest`, `OcrLayoutTest`), library (`LibraryFiltersTest`,
`TrashCountdownTest`), backup (`EncryptedDocumentPackageTest`, 12 tests), crash (`CrashReporterTest`), work (`CacheCleanerTest`, 4 tests; `KeptScanStoreTest`, 4 tests), edit queue (`EditJournalTest`, 5; `DocumentEditTest`, 3).

`app/src/androidTest`: `AppSmokeTest` (needs a device).

## Known errors and workarounds

| CI runs 80-82 (2026-11-08) failed in under a minute: `Downloading https://services.gradle.org/distributions/gradle-9.8.2-bin.zip failed: timeout (10000ms)`, one attempt | The wrapper's 10 s timeout with `retries=0`, and CI's cache was read-only off `main`, so the distribution was fetched every run. Fixed: `networkTimeout=60000`, `retries=3`, `retryBackOffMs=2000` in `gradle-wrapper.properties`; the cache is written from the working branch too. Not a code failure; re-run if it recurs. |
| Problem | Fix |
|---|---|
| Maven Central HTTP 429 in cloud containers | Add `~/.gradle/init.d/central-mirror.gradle` that replaces `mavenCentral()` with `https://maven-central.storage-download.googleapis.com/maven2/`. Local only; never commit it. |
| `sdkmanager` 9862592 can't find `platforms;android-37` | Unzip `platform-37.0_r02.zip` into `platforms/android-37` and `build-tools_r37_linux.zip` into `build-tools/37.0.0` (from `dl.google.com/android/repository/`); Build-Tools 36 likewise if AGP's own download is slow. |
| Upgrading Gradle | The wrapper pins `distributionSha256Sum`. Run `./gradlew wrapper --gradle-version <v> --gradle-distribution-sha256-sum <sum>` with the sum from `https://services.gradle.org/distributions/gradle-<v>-bin.zip.sha256`, or the wrapper refuses the download. |
| A dependency "could not be found" although Google's Maven repository has it | `google()` only serves `com.android.*`, `com.google.*` and `androidx.*`; add the new group to both filters in `settings.gradle.kts`. |
| Dependency downloads crawl (a few MB per minute) in a cloud container | Keep the `google()` content filters in `settings.gradle.kts`: without them every Maven Central artifact first waits about 2 s on a miss at Google's repository. |
| `ScreenScreenshotTest`: Files grid empty | Keep the v1 `createComposeRule` (deprecated, suppressed): under the v2 rule the grid never got Paging's first page. |
| `EditTextDialogSwitchLineTest`: the first test times out after 10 s now and then in a small mixed run | Seen on `fd8155a5` too; passes alone and in the full suite. Cause not found | Run the class again alone |
| Test JVM aborts (exit 134, "Class not found: java/nio/LongBuffer") | Robolectric native graphics, when only some `ScreenScreenshotTest` cases run (e.g. `--tests '*files*'`); run the whole class. |
| Compose UI test never goes idle (`AppNotIdleException`) once a dialog with a text field is open | Robolectric limitation here: even a plain Material `AlertDialog` + `OutlinedTextField` hangs, with or without focus and with a manual clock. Test the state around the dialog instead (as `ScanReviewNamingTest` does) and check typing on a device. |
| `CONNECT tunnel failed, response 403` for `dl.google.com` (2026-11-05; reachable again on 2026-11-11, SDK installed with cmdline-tools 13114758) | The cloud environment's network policy blocks it. Google's Maven (`maven.google.com`) redirects every artifact there, and the SDK zips live there, so nothing builds. Add `dl.google.com` under Allowed domains in the environment's Network access settings. |
| `SDK location not found` | Install platform 37 and write `local.properties`. |
| `Could not resolve` / HTTP 429 from repo.maven.apache.org on a first build | Same Maven Central rate limit as above: create the local mirror init script, then rebuild (a first build with it took about 4 minutes). |
| `Package platforms;android-37 not found` in `sdkmanager` | Newer SDK managers call it `platforms;android-37.0`. |
| `primaryClip = clip` fails to compile (`val cannot be reassigned`) | `ClipboardManager` getter is nullable and setter non-null, so Kotlin exposes no settable property; keep `setPrimaryClip(clip)` despite the IDE hint. |
| IDE reports thousands of OpenCV warnings | Open the project so the shared profile in `.idea/inspectionProfiles/` loads, or run Inspect Code on the "App code" scope. |
| JVM tests see `#<id> args` instead of text | `AppStrings` has no Context in JVM tests; assert against `AppStrings.get(R.string.x, …)` or the exception's `messageRes`/args. |
| Lint `TrustAllX509TrustManager` in `bcpkix-jdk15to18` | Suppressed in `app/lint.xml`: BouncyCastle's TLS tooling is never reached (PDFBox uses it only for certificate-encrypted PDFs). |
| Material3 `@OptIn` "unnecessary" hints in the IDE | Keep them in `DocumentScreen`, `LibraryScreen` and two `PdfToolsScreen` functions: the compiler needs them. |
| OpenCV Java wrapper warnings | Ignore: generated from upstream by `scripts/opencv`; edits would be overwritten. |
| Test JVM aborts (exit 134, `JniConstants: Class not found: java/nio/FloatBuffer`), mostly in the `scanner` and `work` part | **Fixed 2026-12-28 by F879** (a race in Robolectric's native library, not a stack or memory limit). If it comes back after a Robolectric upgrade, `NativeStartOnOneThreadTest` says why. Older notes: Robolectric native graphics; comes back often, cause not found. Give each test JVM fewer classes with a local init script (`--init-script`, not committed): `allprojects { tasks.withType(Test).configureEach { maxParallelForks = 2; forkEvery = 40 } }`. With it part 4 passed on `c8ae8c19` after two aborts, and faster. It is not a cure: with the same script part 4 aborted again in the run 12 suite on `1eb9797a`. One class per test JVM is no cure either: on `6d2da6bf` `ScanReviewStepsLayoutTest` alone aborted in 2 of 8 runs; run the class again until it finishes. Classes after the crash have no result: compare with the compiled classes, not only the test files, and run the missing ones again. |
| `SQLiteException: not an error (code 0 SQLITE_OK): Could not register Android SQL functions` in many `data` tests at once | Seen twice (2026-12-24: run 10, 90 failures; the check of `c8ae8c19`, 108 failures in part 5): Robolectric's native SQLite could not open a database in one test JVM. Cause not found (R407). Keep the results, then run the whole part again; it passed both times. The `forkEvery = 40` init script of the row above should help here too, as fewer classes share a JVM, but it has not been tried on this error. |
| `NoClassDefFoundError: Could not initialize class PDType1Font` in a test that passes alone (`KeptWorkStoreTest`, 2026-12-26) | An earlier test in the same JVM laid out the document editor without `PDFBoxResourceLoader.init`, and the class then stays broken for that JVM. Seen after `DocEditScreen*`, `DocFieldDisplayTest` and `DocScanScreen*`; call the init in a `@Before`, as `DocPagesComingLayoutTest` does (done for these three in `3bc0874e`). |
| Building while files are mid-edit | Release builds compile whatever is on disk; rerun after edits finish. |

## How to record a new run

Update the "Latest results" table (date, commit, each check), move anything newly verified out of the "Not run" rows, and note
new failures in "Known errors". Mirror important outcomes in `AGENT_HANDOFF.md`.

## Driving the app from an agent

`.claude/skills/run-scanproultimate/` (SKILL.md and driver.sh): build and install in the background, launch, tap by label, pick test files, screenshots, logcat crashes, cold start, unit tests and the on-device edge benchmark, on a phone over adb. Every command in its SKILL.md was run on the OnePlus on 2026-11-12.

2026-11-12: after merging the Dependabot Gradle wrapper 9.9.0 and zxing 3.5.4 bumps, `:app:compileDebugKotlin` passed (first run downloads Gradle 9.9.0, about 6 min). Unit tests, instrumented tests and the release build were not run after the merge.
