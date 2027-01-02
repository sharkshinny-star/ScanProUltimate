# The camera-first new look (switched off)

Owner's yes, 2027-01-01, after tappable pictures: "build it as the switched-off new look". Step 1 is built (F1060).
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

| File | Holds |
|---|---|
| `PaperTone.kt` | the six colours, `NewLookPaper`, `NewLookTool` |
| `PullDrawer.kt` | the drawer and where it settles, sizes (`NewLookDimens`), test tags |
| `PaperFan.kt` | the fan: order, lean, drop |
| `NewLookParts.kt` | pills, search field, tabs, paper card, tool tile and row; for step 2: `ShutterRing`, `HintPill`, `DoneTray` |
| `CameraFirstHome.kt` | the screen: a camera slot, the drawer, callbacks (`CameraFirstActions`); it knows nothing of navigation |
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

## What is not built yet (step 2)

1. The camera's own buttons in the new look: `CameraScannerScreen` has to hand over its count, its hint, its mode and its
   pages (or take slots), so `ShutterRing`, `HintPill` and `DoneTray` can replace its shutter, hint and Done.
2. The review after a scan, the "Saved" card with confetti, and the viewer in the new colours.
3. The drawer's full lists: all papers (paged, with folders), every tool from the tools catalogue, search inside papers
   (One Search). Today: the recent papers, four tools, search by name.
4. The colour from the page itself. Today a paper's colour comes from its id (`PaperTones.forKey`), so it is steady but
   not related to the page.
5. Opening on it: a hook in `navigation/ScanProNavHost.kt` (Home shows `CameraFirstHome` when the switch is on), a switch
   in Settings, and the `newlook` folders moved from the debug source set to `main`. Only then can a release build hold it.

## Switching it on later

Not a five-minute job until step 2 is done and checked on a phone (R455). After that: move the three `src/newlook`
lines in `app/build.gradle.kts` from `debug` to `main` (the preview screen's manifest entry stays debug-only), turn the
Settings switch on by default, run the whole suite, lint and the release build.
