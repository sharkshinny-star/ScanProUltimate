# Notes for AI agents (any tool)

This project's rules and context live in files every agent should read before working:

**First, every session: `AGENT_PRIORITY_RULES.md`** (the owner's priority rules; rule 1 is to save tokens).

0. `PROJECT_CONTEXT_FOR_AGENTS.md`: the whole picture in one file (what must not break, what breaks what, targets not met, recent changes). Read it first if you are new here.
1. `AGENT_HANDOFF.md`: current state, completed work, open issues, next steps. Start here.
2. `CLAUDE.md`: project rules (branch `claude/awesome-clarke-ussjo3` only, British English, offline-first, keep the four reference files current, never commit signing credentials or `local.properties`). They apply to every agent, not only Claude.
3. `AUDIT_FINDINGS.md`, `BUILD_AND_TEST.md`, `ARCHITECTURE.md`: findings with stable IDs, build and test commands and results, structure.
4. `AGENT_DEBUGGING_LESSONS.md`: how hard bugs were actually found and fixed (read it when a bug shows no error, or before spending more than one attempt on a guess).

Gradle needs `JAVA_HOME` set to Android Studio's bundled JDK:
`/Applications/Android Studio Preview 2.app/Contents/jbr/Contents/Home` on the owner's Mac (the only install with `bin/java` as of 2026-12-03); elsewhere use `Android Studio.app` or `Android Studio Preview.app`, whichever has `Contents/jbr/Contents/Home/bin/java`.

## Installing on the phone (any agent)

- **Release build on the phone: `bash scripts/phone-release.sh --serial <serial>`** (add `--debug-too` for
  `com.scanpro.android.debug`). Do not use `:app:installRelease`: without the upload key it does not exist and Gradle answers
  `Ambiguous task name`. The script signs with the shared QA key in `~/ScanProQA` (never with a new one-off key, which
  makes the next install fail with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`), and exits 3 instead of uninstalling (stop rule 7).
- **Android Studio (Gemini or Claude) agents:** the IDE tools stop waiting after about 3 minutes, and a release build or
  `installDebug` takes longer. Start Gradle and this script with `run_shell_command(runInBackground = true)` and poll with
  `interact_shell(action = "wait")`; do not use `gradle_build` for them.
- **Before building, run `git status`.** Android Studio's upgrade assistant edits `build.gradle.kts` (AGP version) and
  `gradle/wrapper/gradle-wrapper.properties` (and drops `distributionSha256Sum`). Never commit those edits; an AGP or Gradle
  upgrade is its own task with the checksum kept. Pull with `git pull --rebase` so a local board commit does not block it.

## Performance and smoothness: what an agent in the cloud cannot know

- **Frames cannot be measured in the cloud container.** There is no phone or emulator there, so an agent cannot see
  dropped frames, jank or stutter. Performance changes made there come from reading the code (work on the main thread,
  state read in composition, unbounded thread pools, large bitmaps), not from measurements.
- **So never promise a fix.** Do not tell the owner a stutter is gone. Say the change should help, that it was not
  measured, and record it as unverified (a device-check item, e.g. R55, in `AUDIT_FINDINGS.md`).
- **If particular tools still stutter after a fix, the owner reports which tools and where** (for example, "while the
  Merge progress dialog runs" or "when Organise pages scrolls"). Another agent with a device, or the owner's phone, then
  traces them (Perfetto, or `adb shell dumpsys gfxinfo com.scanpro.android.debug framestats`). Ask for that detail rather
  than guessing again.
- **Judge smoothness on a release build.** A debug build of a Compose app runs several times slower (no R8, no baseline
  profile, extra checks), so stutter seen only in a debug build may not exist in release. Compare both before
  deciding that something needs fixing.

# GitHub Actions budget rules

Copy this file into the root of EVERY private repo (as `AGENTS.md`, or paste it into `CLAUDE.md`).
These rules are mandatory for any coding agent working in this repo.

## Why

The account is on GitHub Free. ALL private repos share one monthly allowance:

- 2,000 Actions minutes per month (Linux runners count 1x; Windows 2x; macOS 10x)
- 0.5 GB Actions storage (artifacts + caches, all private repos together)

Going over blocks CI for every private repo until the next month. The goal is to never
come close: keep total usage under about 1,000 minutes and 0.3 GB.

## 1. Pushing (most important)

- Commit locally as often as you like, but PUSH in batches: once when a task is done,
  not after every commit.
- Never push just to see whether CI passes. Run the build, lint, typecheck and tests
  locally first.
- If CI fails, reproduce and fix it locally, then push once. Never push repeated
  "try again" commits.
- Commits that only touch docs, notes, comments or markdown: add `[skip ci]` to the
  commit message.
- **A push that contains code must not end with a `[skip ci]` commit.** GitHub reads only
  the last commit of a push: if its message has `[skip ci]`, the whole push is skipped,
  code commits included. Most pushes here ended with a docs commit, so this skipped many
  of them (it is not the whole story: a code-only push, `c799013` on 2026-12-04, started
  no run either; see `AGENT_HANDOFF.md`). So either push the code
  commits first and the docs in a later push, or leave `[skip ci]` off the docs commit
  that ends a push with code in it. After pushing code, check that a run started (CI is deferred by the owner since 2026-12-04, so it may not start; do not chase it).
- If any run fails with a quota, billing, "spending limit" or "storage" message:
  stop pushing and tell the owner. Do not retry.

## 2. Configure this repo's workflows by repo type

Before creating or editing anything in `.github/workflows/`, check what the repo contains
and use ONLY the matching templates from the budget kit:

| The repo has...                                   | Use                     |
|---------------------------------------------------|-------------------------|
| `package.json` (web / Node / Vite / Next, etc.)   | `ci-web.yml`            |
| Android / Gradle (`gradlew`, `build.gradle*`)     | `android.yml`           |
| A `supabase/` folder (migrations or functions)    | `supabase-deploy.yml`   |
| No `supabase/` folder                             | NO Supabase workflow. Delete any Supabase workflow that exists. |
| Only docs / no build step                         | No workflow at all      |

A repo can need more than one (for example web + Supabase).
Do not add any other workflow (scheduled jobs, matrix builds, extra OS) without asking the owner.

## 3. Rules every workflow must follow

1. Triggers: `push` to `main` only, `pull_request` to `main`, and `workflow_dispatch`.
   Never `push` on all branches. Never `schedule:` (cron) unless the owner asks.
2. `paths` or `paths-ignore` so docs-only changes don't run anything:
   `paths-ignore: ['**.md', 'docs/**', '.github/ISSUE_TEMPLATE/**']`
3. Concurrency on every build/test workflow so a new push cancels the old run:
   ```yaml
   concurrency:
     group: ${{ github.workflow }}-${{ github.ref }}
     cancel-in-progress: true
   ```
   EXCEPTION: deploy workflows (Supabase) use `cancel-in-progress: false`.
   Cancelling a deploy halfway can leave a database migration half-applied.
4. `runs-on: ubuntu-latest` only. Never `macos-*` or `windows-*`.
5. `timeout-minutes` on every job: 10 for web, 20 for Android, 10 for deploys.
6. No matrix builds (several Node or Java versions). Test one version.
7. Skip work that isn't needed: no Android/web build when only Supabase files changed,
   and the reverse (use `paths:` filters).

## 4. Storage rules (artifacts and caches)

- `actions/upload-artifact`: always `retention-days: 1`. Upload only the single file
  needed (for example the APK), never `node_modules`, `build/` or `.gradle/`.
  Prefer not uploading artifacts at all unless the owner needs them.
- Gradle: `gradle/actions/setup-gradle` with
  `cache-read-only: ${{ github.ref != 'refs/heads/main' }}` (only `main` writes the cache).
- Node: `actions/setup-node` with `cache: npm` (or pnpm/yarn) is fine. Do not add a
  separate `actions/cache` step for `node_modules`.
- Never cache build output folders.

## 5. When you change a workflow

Tell the owner, before pushing:
- which workflow files changed and why
- roughly how many minutes one run takes and when it will run

## 6. Rough budget check

Web CI ~3 min, Android build ~12 min, Supabase deploy ~1 min.
Example: 5 private repos, each with ~15 runs on main/PRs a month, is about 15 x 5 x 5 min
= 375 minutes, which leaves plenty of headroom. If you notice a repo running far more
often than this, tell the owner.
