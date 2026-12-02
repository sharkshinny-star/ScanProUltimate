# Pending work (paused 2026-12-02 at the owner's request)

Start here in the next session, then `AGENT_HANDOFF.md`.

## Done this session (pushed)
- F307: Merge "Alternate pages", Split by chapter / by file size, Redact "Find personal details", Bates numbers.
- F308: 22 fixes from a review of the nine newest tools (see `AUDIT_FINDINGS.md`).
- F309: "Same settings on another PDF" on tool results.
- Full suite 1,404 tests 0 failed; lint 0 errors; quality audit PASS.

## Still to do
1. Confirm `./gradlew :app:bundleRelease -Pscanpro.allowMissingPolicy=true --max-workers=1` passes (started, not confirmed).
2. Last change (failed editor save shows its reason before the editor reappears, `PdfToolsScreen.kt`) was compiled only: run `:app:testDebugUnitTest` once.
3. R98: Compare PDFs should ask for a protected file's password (needs remove-security + re-protect of the output).
4. R97: device check of F307-F309 on a phone (checklist in `AUDIT_FINDINGS.md` R97); R96 for F296-F306.
5. New strings in `strings_tools_advanced.xml` (hi, kn, ml, ta, te) are machine-written: native speaker review (R19).
6. Backlog: `TOOLS_IMPROVEMENTS.md` (page labels, address/name redaction suggestions, per-tool result history, E1/E3/E4/E5/E8 patches in `docs/wip-patches/`).
