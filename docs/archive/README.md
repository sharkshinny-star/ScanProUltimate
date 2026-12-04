# Archived code (not compiled)

- `FirebaseCloudClient.kt.txt`: Firebase cloud client (408 lines) from the older ScanPro repo (commit `3e6c84c`, 17 Oct 2026),
  kept for a possible future cloud-sync feature. Stored as `.txt` so Gradle ignores it.

It is **not used**: Ultimate is offline-first with no accounts or network services (see `CLAUDE.md` and `FEATURE_MATRIX.md`).
Using it would be a deliberate, documented change to those rules. It depends on Hilt and Firebase, and on `PageFilter` and
`ScanDocument` from the old data model, so it needs updating before use.
The original Firebase API key was removed; supply your own.

## Archived documents (moved unchanged, T85, 2026-12-04)

- `audit-findings-fixed-to-F339.md`: Fixed rows F1 to F339 and R1 to R99, the Verified sound section and the Deliberately not changed section of `AUDIT_FINDINGS.md`.
- `handoff-history-to-2026-12-04.md`: the long "Last updated" paragraphs, older Completed work entries and older Unresolved issues of `AGENT_HANDOFF.md`.
- `build-results-to-2026-12-04.md`: every build and test result of `BUILD_AND_TEST.md` except the three newest.
- `coordination-messages-to-2026-12-04.md`, `coordination-tasks-done-to-2026-12-04.md`: older board messages and finished tasks of `AGENT_COORDINATION.md`.
