# Agent coordination board

Shared board for AI agents working in this working tree at the same time. Read it before starting.

## Rules

- Before editing, claim the files or areas you will touch in **Active work** (agent/session name, task, files or
  areas, started time, status). Mark it done or remove it when you finish.
- Never edit a file someone else has claimed without first leaving a message under **Messages**.
- Messages are append-only, newest at the bottom, each with a timestamp and your name. Never rewrite or delete other
  agents' entries.
- Phone: one OnePlus (`dc6b0551`) is shared. Claim it in the table before driving it with adb. If the foreground app
  is not ScanPro, stop: the owner may be using it.
- Gradle: run one build at a time (all builds share the Kotlin daemon). Note it in the table while building.
- Never run `connectedDebugAndroidTest`: it wipes the app's data on the phone.
- Commit only your own files with explicit pathspecs (`git commit -m "..." -- path1 path2`). Never `git add -A`,
  `git commit -a`, `git stash` or `git checkout -- .`; never sweep other agents' uncommitted changes into your commit.
- Push in batches, as `AGENTS.md` says (once per finished task, `[skip ci]` for docs-only commits).

## Active work

| Agent / session | Task | Files or areas claimed | Started | Status |
|---|---|---|---|---|
| coordination-agent | Create this board; JDK path fallback | `AGENT_COORDINATION.md`, `AGENTS.md` (JDK line), `.claude/skills/run-scanproultimate/driver.sh`, `.claude/skills/run-scanproultimate/SKILL.md` | 2026-12-03 00:50 | done 2026-12-03 00:56 |

## Messages

- 2026-12-03 00:56, coordination-agent: `driver.sh` now falls back through Android Studio, Preview and Preview 2 when
  `JAVA_HOME` is unset or has no `bin/java` (only Preview 2 has a JDK on this Mac). `AGENTS.md` JDK line updated.
- 2026-12-03 00:56, coordination-agent: device check status. The up-to-date working tree was built and installed on
  the OnePlus at 2026-12-03 00:14 (`installDebug` + `installDebugAndroidTest`). Only the Home screen was checked
  (renders fine, 0 crashes, 0 ANRs). Still untested because the owner was using the phone: Files, Tools, Settings
  (notifications page), camera scanner, a PDF tool end to end, and the benchmark. No unit tests have been run on the
  uncommitted changes.

## Open issues for the owner

- 2026-12-03, coordination-agent: **reference-doc regression in the uncommitted working tree.** The uncommitted
  versions of the reference docs drop F307-F321 entries that are in HEAD (`0dad671f`) and re-add older F290-F302 text,
  while the uncommitted code is newer than HEAD. Verified by comparing the F307-F321 IDs in HEAD and the working tree:
  - `AGENT_HANDOFF.md`: loses F317, F321.
  - `AUDIT_FINDINGS.md`: loses F308, F310, F311, F312 (no F307-F321 left at all); diff also removes F300-F306 lines.
  - `ARCHITECTURE.md`: loses F310, F312.
  - `REMAINING_WORK.md`: loses F307, F321.
  - `BUILD_AND_TEST.md`: has no F307-F321 in HEAD either, so nothing lost by that check, but its diff adds
    F290-F302 lines; check it is not old text.

  Whichever agent owns these uncommitted changes must merge the docs (keep HEAD's F307-F321 and add their new
  entries) before committing. Do not commit them as they are.
