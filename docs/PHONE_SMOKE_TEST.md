# Phone smoke test (10 minutes, after every batch of changes)

Last updated: 2026-12-06. For the agent on the owner's Mac with the phone connected (Gemini or Claude Code). This is
the quick "did we break the app" check. It does not replace `PHONE_PASS.md` (the full pass) or AS-1 to AS-9.

**Rules:** release build only; use `bash scripts/phone-release.sh --serial <serial>`; never uninstall or clear the
main app's data; record PASS, FAIL or NOT RUN for every step, with the build's short commit hash, phone model and
Android version. Never write PASS for a step you did not do. On a FAIL: save the logcat lines and a screenshot, do not
fix code, carry on with the remaining steps.

On a brand other than the owner's phone, run `bash scripts/oem-smoke.sh --serial <serial>` first (F492): it does the
adb-only checks (cold start, Open with, Share, rotation, dark theme, largest font, background) with screenshots.

## Steps

| # | Do | Expect |
|---|---|---|
| 1 | Clear logcat, install the release build, open the app | Opens to Home in about a second; no crash |
| 2 | Tap Scan; point at a printed page on a table | Outline hugs the page; auto-capture fires or the shutter works |
| 3 | On the review screen: move one corner, change the filter to Auto, then Colour, then B&W | Each change shows quickly; page stays sharp |
| 4 | Save. Open the document from Home | Page is there, the right way up |
| 5 | Add a second page to the same document | Two pages, in order |
| 6 | Export as PDF and open it from the share sheet in another app | PDF opens, two pages |
| 7 | In the document, run text recognition; search for a word from the page | Word is found |
| 8 | Tools: Merge (two PDFs), Split (one PDF), Compress, Protect with a password, then Unlock it | Each finishes with a result file that opens |
| 9 | Open each remaining tool once and go back | No crash, no blank screen |
| 10 | Rotate the phone on Home, in the scanner and in a document | Nothing resets; layout is not broken |
| 11 | Start a long job (merge large files), press Home, wait 30 seconds, return | Job finished or still progressing; no lost result |
| 12 | Settings: open and close each section; switch dark theme on and off | No crash; text readable |
| 13 | Close the app from recents, open it again | Documents still there |
| 14 | `adb logcat -d` filtered for `FATAL EXCEPTION`, `ANR`, and the app's package | Nothing found |

## Record the result

Add one block to the "Log" section of `docs/agents/ANDROID_STUDIO_TASKS.md`:

```
Smoke test <date> · build <hash> · <phone model>, Android <version>
1 PASS · 2 PASS · 3 FAIL (Colour filter took 6 s) · ... · 14 PASS
Failures: <step, what happened, logcat lines or screenshot name>
```

Commit with `[skip ci]`, `git pull --rebase`, push. A build with any FAIL in steps 1 to 8, 13 or 14 must not go to
Play until the coordinator has looked at it.
