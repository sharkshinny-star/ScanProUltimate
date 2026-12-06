# If a release goes wrong: rollback plan

Last updated: 2026-12-06. For the owner and any agent helping. Read it before the first production release.

## The facts that shape everything

- **Play cannot put an older version back on users' phones.** A fix is always a *new* build with a *higher* version
  code. Current: 4.2.0, code 7.
- **A database downgrade is not possible.** The app's database is schema 6. A newer build that changed the schema
  cannot be replaced by an older one without losing data. So: no schema change ships without a tested migration.
- **Never tell users to uninstall.** Uninstalling deletes their scans.
- The upload key must never be lost; `scripts/setup-upload-key.sh` and Play App Signing are the safety net.

## Before every release (so a rollback is possible)

1. Use staged rollout for production: 5% → 20% → 50% → 100%, a day or more between steps.
2. Write down the commit hash of the build being replaced; keep its `.aab`.
3. Run `docs/PHONE_SMOKE_TEST.md` on the release build.
4. If the build changes saved data in any way, confirm the migration test exists and passes.

## When something goes wrong

| Severity | Examples | Do |
|---|---|---|
| **Critical** | Crash on start, scans lost or corrupted, a privacy leak | **Halt the rollout now** (Play Console → Production → Releases → Halt rollout). Then fix forward. |
| **Serious** | One main feature broken (camera, save, export) | Pause the rollout at its current percentage. Fix forward within a day or two. |
| **Minor** | Wrong text, a tool misbehaving in a rare case | Keep rolling. Fix in the next normal build. |

### Fix forward, step by step

1. Record the problem as a P0 or P1 row in `AUDIT_FINDINGS.md` (what, which build, how to reproduce).
2. Choose the smallest fix: either revert the one commit that caused it (`git revert`, never a history rewrite or
   force-push) or a targeted patch. Do not bundle other changes.
3. Raise `versionCode` by 1 (and the patch number of `versionName`).
4. Run the full gates (`PROJECT_CONTEXT_FOR_AGENTS.md` section 4) plus `bundleRelease` and the phone smoke test.
5. Upload to internal testing, install it over the broken build on the phone, check the data is intact.
6. Promote to production with staged rollout again.
7. Write what happened and what now prevents it in `AGENT_DEBUGGING_LESSONS.md`.

### If user data was damaged

Stop the rollout first. Do not ship a "clean-up" that deletes anything. Find out exactly which files or rows are
affected, write a recovery that keeps the originals, test it on a copy of real affected data, and tell users plainly
in the release notes what happened and what the update does.

## Watch after each rollout step

Play Console → Quality → Android vitals: crash rate and ANR rate, compared with the previous build; new 1-star reviews;
feedback sent from the app. Any jump means pause first, investigate second.
