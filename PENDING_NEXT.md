# Pending work (paused 2026-12-02 at the owner's request)

Start here in the next session, then `AGENT_HANDOFF.md`.

## Done this session (pushed)
- F310: Merge "Alternate pages", Split by chapter / by file size, Redact "Find personal details", Bates numbers.
- F311: 22 fixes from a review of the nine newest tools (see `AUDIT_FINDINGS.md`).
- F312: "Same settings on another PDF" on tool results.
- Full suite 1,404 tests 0 failed; lint 0 errors; quality audit PASS.

## Still to do
1. Confirm `./gradlew :app:bundleRelease -Pscanpro.allowMissingPolicy=true --max-workers=1` passes (started, not confirmed).
2. Last change (failed editor save shows its reason before the editor reappears, `PdfToolsScreen.kt`) was compiled only: run `:app:testDebugUnitTest` once.
3. R100: Compare PDFs should ask for a protected file's password (needs remove-security + re-protect of the output).
4. R99: device check of F310-F312 on a phone (checklist in `AUDIT_FINDINGS.md` R99); R96 for F296-F306.
5. New strings in `strings_tools_advanced.xml` (hi, kn, ml, ta, te) are machine-written: native speaker review (R19).
6. Backlog: `TOOLS_IMPROVEMENTS.md` (page labels, address/name redaction suggestions, per-tool result history, E1/E3/E4/E5/E8 patches in `docs/wip-patches/`).

Note: this session's commits fe41a5d, db75b58 and b116787 say F307/F308/F309 in their messages; those IDs were taken by another session the same day, so the docs call them F310, F311, F312 (and R99, R100).
