# Saving behaviour: owner decisions and plan

Last updated: 2026-12-06, by the coordinator session. Status: **decisions recorded; nothing here is built yet** except
where "today" says so. Read `AGENT_PRIORITY_RULES.md` and `PROJECT_CONTEXT_FOR_AGENTS.md` first.

## Owner decisions (2026-12-06)

1. **One copy only.** A file must never exist both inside the app and on the phone. No automatic second copies.
2. **Follow iLovePDF's model:** show all the phone's PDFs, write tool results straight to a phone folder, show them
   in the app as a list of those files.
3. **"All files access" comes later, not in 1.0,** because Google reviews that permission and may delay or refuse the
   release. Do it after launch as written in `docs/release/PLAY_ALL_FILES_ACCESS.md` and `docs/AFTER_LAUNCH_CHECKLIST.md`.
   The Play build stays `-Pscanpro.allFilesAccess=false` until the owner says otherwise.
4. No cloud. Offline stays.

## Today (verified in code, 2026-12-06)

| What | Where it is saved |
|---|---|
| Scans | App library (editable pages plus originals) |
| Tool results | App storage, listed in Tools › Your results (`data/ToolResultsStore.kt`); "Save to device" writes a **second** copy to a folder the user picks |
| Edited PDF | A new copy; the original is not changed |
| Phone PDFs list | `feature/phonepdfs/` exists; full listing needs All files access, which is off in the Play build |
| Backup | Local file, manual or scheduled, to a place the user picks |

The "Save to device" second copy is the duplicate the owner does not want.

## Target (build 1.1 or later, after 1.0 is live)

| What | Single home | Notes |
|---|---|---|
| Scans | App library | Editable pages only work inside the app. "Move to phone as PDF" writes the PDF and removes the scan, after a clear warning. |
| Tool results, edited PDFs | Phone folder (default `Documents/ScanPro`) | Written straight there; "Your results" lists the folder, it does not hold copies |
| Result kept in the app (no folder access) | App | "Save to device" becomes "Move to device": the file leaves the app |
| Shared files | Temporary | Cleaned up after sharing |
| Backup | One backup file that replaces itself | The one deliberate safety copy; confirm with the owner before changing backup |

Two ways in, same one-copy rule:
- **All files access granted** (after Google approves it): all PDFs listed, results in `Documents/ScanPro`.
- **Not granted, or Google refuses:** the user picks files and one folder by hand (folder grant, no broad permission).

## Must hold

- Never fail silently: if the folder is gone or a write fails, say so and ask again.
- A file moved or deleted outside the app shows "file moved or deleted" and its entry is tidied; no crash.
- A move is copy, verify, then delete the source. Never delete first.
- The permission request explains plainly why it is asked and offers "Not now"; the app works without it.
- Nothing is uploaded. With access to every file this promise matters more: no network code touches user files.
- Existing users: results already in "Your results" stay where they are until the user moves them. No silent migration.

## Required first: compare with the iLovePDF app on a phone (owner instruction, 2026-12-06)

**No agent changes saving behaviour until this comparison is done and recorded below.** The owner will ask the phone
agent (Gemini) to do it. This plan was written from general knowledge of iLovePDF, not from the app itself.

How: install the current iLovePDF app from Play on the test phone (no account needed for the basic tools; do not sign
in, do not buy anything, use a harmless sample PDF, never a private document). Observe only; change nothing in ScanPro.
Record the iLovePDF version, phone model, Android version and date.

| # | Check in iLovePDF | What to record |
|---|---|---|
| 1 | First launch | Which permissions it asks for, in what words, and whether "All files access" can be refused |
| 2 | If refused | What still works; how files are chosen then |
| 3 | Home / files list | Does it show every PDF on the phone? Which folders and file types? How is it sorted? |
| 4 | Run Compress on a sample PDF | Where the result is written (exact folder path in the phone's Files app) and its file name |
| 5 | After the tool finishes | The result screen's buttons and wording (open, share, save, continue with another tool) |
| 6 | "Processed" (or similarly named) list | Is it a list of files on the phone or copies inside the app? Check storage: is there one copy or two? |
| 7 | Delete the result in the phone's Files app, return to iLovePDF | What the list shows; any error |
| 8 | Delete inside iLovePDF | Is the file removed from the phone too? Is there a bin or undo? |
| 9 | Its scanner, if present | Where a scan is saved: in the app, on the phone, or both |
| 10 | Edit or sign a PDF | Does saving replace the original, write beside it, or go to its own folder? |
| 11 | Share | Is a leftover copy created anywhere? |
| 12 | Uninstall and reinstall | Are processed files still on the phone? Does the list come back? |
| 13 | Anything that needs sign-in, payment or the internet | Note it; ScanPro will not copy those parts |

Then run the same 13 checks on ScanPro (release build) and fill this table:

| # | iLovePDF | ScanPro today | Same? | What ScanPro should change |
|---|---|---|---|---|
| 1 to 13 | | | | |

Record the filled tables in this file under "Comparison results" (screenshots in `docs/saving-comparison/` if useful,
with no private documents in them), commit with `[skip ci]`, and tell the coordinator. Where iLovePDF differs from the
"Target" table above, the coordinator and owner decide which to follow; the owner's rule "one copy only" wins over
copying iLovePDF.

## Comparison results

Not done yet.

## Before building

1. 1.0 is live on Play without the permission.
2. Owner confirms: go ahead with the Play declaration for All files access.
3. The iLovePDF comparison above is done, recorded, and the Target table corrected to match what was found.
4. Check `docs/release/PLAY_ALL_FILES_ACCESS.md` is still current against Play policy at that time.

Estimate: about one day on a mid model, plus phone checks on at least two phone brands. Touches the Tools screens,
so not while another task is editing them.
