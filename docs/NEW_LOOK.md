# The camera-first new look (switched off)

Owner's yes, 2027-01-01, after tappable pictures: "build it as the switched-off new look". Steps 1 and 2 are built (F1060, F1063).
Nothing of it is in a release build, and no file of the shipped app was changed for it.

## What it is

The app opens on the camera. Under the camera a drawer shows the papers fanned out like a hand of cards, the newest in
the middle; the drawer takes the colour of the paper in front. Pulled up, the drawer holds every paper, the tools and
one search for both. "Back to camera" closes it.

## Where it lives

| What | Where |
|---|---|
| Code | `app/src/newlook/java/com/example/scanpro/newlook/` |
| Words (English, hi, te, kn, ta, ml) | `app/src/newlook/res/values*/strings_newlook.xml` |
| The preview screen's manifest entry (not exported, no icon) | `app/src/newlook/AndroidManifest.xml` |
| Tests | `app/src/testDebug/java/com/example/scanpro/newlook/` |
| The build switch | the last block of `app/build.gradle.kts`: the three folders above belong to the **debug** source set only |
| The ready change that switches it on | `app/src/newlook/switch-on.patch`, applied by `scripts/newlook-switch-on.sh` |

| File | Holds |
|---|---|
| `PaperTone.kt` | the six colours, `NewLookPaper`, `NewLookTool` |
| `PullDrawer.kt` | the drawer and where it settles, sizes (`NewLookDimens`), test tags |
| `PaperFan.kt` | the fan: order, lean, drop |
| `NewLookParts.kt` | pills, search field, tabs, paper card, tool tile and row; for step 2: `ShutterRing`, `HintPill`, `DoneTray` |
| `CameraFirstHome.kt` | the screen: a camera slot, the drawer, callbacks (`CameraFirstActions`); it knows nothing of navigation |
| `NewLookHomeRoute.kt` | the screen with the app's data (papers, tools, unfinished scans) and `NewLookHost` |
| `NewLookPreviewActivity.kt` | the debug-only screen with the real camera and the real papers |

## Trying it on a phone

Not possible yet. `NewLookPreviewActivity` is in debug builds, but nothing opens it: a second icon would be a new exported
entry, which `ManifestSecurityTest` refuses until `docs/security/THREAT_MODEL.md` has a line for it, and the shipped code
may not refer to debug-only code. The way in comes with step 2 (a switch inside the app). Once opened, it shows the app's own camera (as it looks
today) and the papers of `LibraryOverview.recent`. Open, Share, a tool, "All tools", "All files" and Settings hand over to the
app itself. A finished scan is saved through `AppViewModel.importCameraSession`, as in the app.

## Privacy and the lock

- App lock on: the preview shows no paper and sends the person to the app, which asks for the lock.
- Papers in hidden folders are left out by `LibraryViewModel.overview`; papers in locked folders are left out by the
  preview (`lockedFolders`). Keep both when this moves into the app.

## Owner's rule for step 2 (2027-01-02)

Finish everything in this archive and do not touch the release build for it. So: no hook, slot or switch is added to the shipped
code now. The three connection points the new look needs (Home shows `CameraFirstHome`, the camera screen takes the new
buttons, a switch in Settings) are to be prepared as **one ready change kept here**, applied and tested on a copy of the
project, so switching on later is applying that change, then the suite, lint and the release build.

## Step 2, built in the archive (F1063)

- `NewLookHomeRoute.kt`: the home with the app's own data. Papers: `LibraryOverview.recent` (eight), never one from a locked
  folder (`newLookPapers`). Tools: every tool of `TOOL_SECTIONS` under its heading, four with a large tile. Unfinished
  scans: `keptScanCount`. `NewLookHost` is what the app lends it: the camera slot and where each button leads.
- The debug preview (`NewLookPreviewActivity`) uses the same route, with hand-overs to the app.
- **`switch-on.patch`** (beside the code) is the whole change to the shipped files: Home shows `NewLookHomeRoute` when
  `BuildConfig.NEW_LOOK` is true (`navigation/ScanProNavHost.kt`, Home's branch), the `newlook` folders move from the
  `debug` to the `main` source set and `scanpro.newLook=true` is set (`app/build.gradle.kts`, `gradle.properties`). The
  camera in Home is the app's own `CameraScannerScreen`, set up as for a plain new scan; a saved scan goes to "Saving
  your scan" as today and the camera starts afresh. The other tabs keep their bottom bar; Home has none (the drawer).
- Proven once with the change applied (on `1f592260`): the whole unit suite, 7,426 tests, 0 failed; the release variant
  compiled with the new look in it; its manifest still has no new-look entry (the preview stays debug-only).

## What is left, on purpose

1. **The camera's own buttons stay as they are.** They already do what the design shows (a ring that fills in waves over
   3, 2, 1 with the number, Done with the page count, the page flying to Done). `ShutterRing`, `HintPill` and `DoneTray`
   are ready in `NewLookParts.kt`; putting them in needs slots in `CameraScannerScreen` and a phone to check.
2. **The review after a scan, "Scan saved" and the viewer keep today's look**, for the same reason.
3. **A tool opens the Tools screen**, not the tool itself: a tool needs its file first (`ToolOpenRequest`).
4. **The drawer's own search looks at names**; "Search inside papers" opens the app's search.
5. **A paper's colour comes from its id**, the same colour family its card has in Files since F1062
   (`core/designsystem/PaperTints.kt`), not from the page.
6. Never run on a phone: device check R455.

## Switching it on later

```bash
bash scripts/newlook-switch-on.sh
```

That applies `app/src/newlook/switch-on.patch` (under a minute). Then, before pushing: the whole suite, lint, the release
build, and the phone check R455. To build with today's Home again, set `scanpro.newLook=false` in `gradle.properties`.

**Keep the change fresh.** It is a patch against three shipped files. After editing Home's branch in
`navigation/ScanProNavHost.kt`, `app/build.gradle.kts` or `gradle.properties`, run
`bash scripts/newlook-switch-on.sh --check`. If it no longer applies: apply it by hand (the patch is short and says what
goes where), run the new-look and navigation tests, and save it again with
`git diff -- app/build.gradle.kts gradle.properties app/src/main > app/src/newlook/switch-on.patch`, then put the
shipped files back (`git checkout -- app/build.gradle.kts gradle.properties app/src/main`).
