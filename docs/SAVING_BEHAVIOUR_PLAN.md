# Saving behaviour: owner decisions and plan

Last updated: 2026-12-06, by the coordinator session. Status: **decisions recorded; nothing here is built yet** except
where "today" says so. Read `AGENT_PRIORITY_RULES.md` and `PROJECT_CONTEXT_FOR_AGENTS.md` first.

## Owner decisions (2026-12-06)

1. **One copy only.** A file must never exist both inside the app and on the phone. No automatic second copies.
2. **Follow iLovePDF's model:** show all the phone's PDFs, write tool results straight to a phone folder, show them
   in the app as a list of those files.
3. **"All files access" comes later, not in 1.0,** because Google reviews that permission and may delay or refuse the
   release. Do it after launch as written in `PLAY_ALL_FILES_ACCESS.md` and `docs/AFTER_LAUNCH_CHECKLIST.md`.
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

## Before building

1. 1.0 is live on Play without the permission.
2. Owner confirms: go ahead with the Play declaration for All files access.
3. Confirm iLovePDF's current behaviour on a phone (this plan is from general knowledge of that app).
4. Check `PLAY_ALL_FILES_ACCESS.md` is still current against Play policy at that time.

Estimate: about one day on a mid model, plus phone checks on at least two phone brands. Touches the Tools screens,
so not while another task is editing them.
