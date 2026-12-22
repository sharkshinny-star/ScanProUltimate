# GitHub Actions budget: workflow rules

Moved out of `AGENTS.md` on 2026-12-06 so it is not loaded in every session. Read it before creating or editing
anything in `.github/workflows/`. The pushing rules (section 1) stay in `AGENTS.md`. The account is on GitHub Free:
2,000 Actions minutes and 0.5 GB storage a month, shared by all private repos.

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
5. `timeout-minutes` on every job: 10 for web, 20 for Android (45 for this repo's `android.yml`: about 4,800 tests), 10 for deploys.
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

## This repository, once it is private (prepared 2026-12-22)

- `android.yml` starts on a push to `main`, a pull request to `main` (not from the working branch) or by hand; never on a push
  to `claude/awesome-clarke-ussjo3`. `release-check.yml` is by hand only. Nothing runs on a timer except Dependabot (monthly).
- Budget: at most 45 minutes a run, so about 20 hand-started runs a month stay under the 1,000-minute target.
- Stop everything at once: set the repository variable `CI_PAUSED` to `true`.
- CodeQL default setup is off (checked 2026-12-22). Leave it off: it was the largest user of runner time here (84 runs, about
  2,300 minutes in the last 100 automatic runs).
- The privacy policy page is served by a SEPARATE repository, `scanpro-privacy`, not by this one. That one must stay public:
  GitHub Free serves Pages from public repositories only, and the app and Google Play both open that page.

## 6. Rough budget check

Web CI ~3 min, Android build ~12 min, Supabase deploy ~1 min.
Example: 5 private repos, each with ~15 runs on main/PRs a month, is about 15 x 5 x 5 min
= 375 minutes, which leaves plenty of headroom. If you notice a repo running far more
often than this, tell the owner.
