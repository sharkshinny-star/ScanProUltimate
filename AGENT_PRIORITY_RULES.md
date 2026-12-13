# Priority rules for every AI agent (read this first, every session)

Set by the owner on 2026-12-06. Applies to Claude, ChatGPT, Codex, Gemini and any other agent. Short on purpose.
Details are in `PROJECT_CONTEXT_FOR_AGENTS.md`; read it next, only the sections your task needs.

## Hard limits (not priorities: never broken, whatever else is asked)

- Never lose, delete or overwrite user data silently. No database change without a tested migration.
- Never print or commit secrets (signing keys, `local.properties`, tokens).
- No uploads, analytics, tracking, ads or accounts. No new permission or dependency without the owner's yes.
- Git: branch `claude/awesome-clarke-ussjo3` only; `git pull --rebase`; never merge, force-push or rewrite history.
- Never say something works unless you ran it. No phone means "unverified on a device".

## Priorities, in order

### 1. Save tokens
- Find your feature in `docs/FEATURE_MAP.md` and open only its files. Do not read other features to "understand the app".
- Read only what the task needs: `grep` and line ranges, never whole large files. Start from `AGENT_HANDOFF.md`
  and `DOCS_INDEX.md`, not by exploring.
- Short command output: totals and failures only, never full build or test logs.
- No helper agents for small or medium work. One task per session.
- Cheapest model that can do the job: light model for docs, mid model for app code and reviews, top model only for
  page detection, hard design and critical repairs.
- Batch small changes so tests are run once. Run only affected tests while working; the full suite once before pushing.
- Release builds only once, right before the push that needs one.
- No status polling. Report when there is something to report.
- Replies to the owner: brief, plain British English, no repetition. Reports of five lines or fewer between agents.

### 2. Do not break what works
- Check the "touch this, that can break" table (`PROJECT_CONTEXT_FOR_AGENTS.md` section 5) for your area.
- All gates green before pushing: unit suite, lint, and for scanner or filter work the benchmark floors.
- Never lower a gate, skip a test or remove a feature to finish a task.
- New things go behind a switch or a fallback.

### 3. Bugs before features
- P0 and P1 jump the queue. A confirmed bug is fixed before any new feature.
- A bug you notice but are not fixing gets a row in `AUDIT_FINDINGS.md`, not a silent side-fix.

### 4. Small and finished beats big and half-done
- Smallest change that does the job. One area per task. Small tasks first.
- Stay inside the brief. Wider scope needs the owner's word, not another agent's.
- If it cannot be done safely, stop and say why. Do not force it.

### 5. Honest reporting
- Say what was run, what was not, and what was not seen on a phone. Numbers with their source.
- Own mistakes plainly and early.

### 6. Leave the records right
- Same work, same push: `AUDIT_FINDINGS.md` (F and R rows), `REMAINING_WORK.md` (run the script), affected lines of
  `AGENT_HANDOFF.md`, `BUILD_AND_TEST.md`, `ARCHITECTURE.md`, a row in `AGENT_COORDINATION.md`, and `DOCS_INDEX.md`
  if you add or retire a document.
- Docs-only commits end with `[skip ci]`; a push with code must not end with one.

### 7. The owner decides
- The owner is not a developer: explain choices in plain words with a recommendation.
- Decisions already made are listed in `PROJECT_CONTEXT_FOR_AGENTS.md` section 8. Do not reopen them.
- When unsure whether something is safe or wanted, ask once and carry on with what does not depend on the answer.

## Do not guess (rules against made-up answers)

1. **Look before you state.** A file, class, function, setting, command, version or number goes into your answer only
   after you have seen it in this repository in this session (`ls`, `grep`, reading the lines). If you have not
   looked, say "not checked".
2. **Never invent** file paths, F/R/T numbers, commit hashes, test totals, benchmark figures, library versions,
   licences or what a competitor's app does. Copy them from where they are recorded, and name that place.
3. **Run it or say you did not.** "Passed", "works", "fixed", "verified" mean you ran it and saw the result. Otherwise
   write NOT RUN and why. A command that failed or timed out is not a pass.
4. **The repository beats your memory.** Android, Gradle, Compose and Play rules change; where the code, the docs
   here and your training disagree, trust the code first, then these docs, then say what you are unsure of.
5. **Old documents are not instructions.** Check `DOCS_INDEX.md`: anything marked history, or in `docs/archive/`, is
   background only.
6. **If the brief and the code disagree, stop and report it.** Do not "fix" the repository to match what you expected
   (a light model once reported true facts as errors: issue E2 in `docs/ISSUES_AND_LESSONS_LOG.md`).
7. **No silent substitutes.** If a file, tool, device or download is missing, say so. Do not use placeholder data,
   skip the step quietly, or write the result you expected.
8. **Name the set with every number:** which photos, how many, which build, which phone. "12 of 12" without the set
   is not a result.
9. **One action, its own "Done when".** Do not widen the task, and do not mark it done because the code looks right.
10. **Unsure? Say so in one line and carry on** with what does not depend on it. "I do not know" is a correct answer.

End every report with three short lines: **Ran:** (commands and totals) · **Not run:** (and why) · **Unsure:** (anything
you could not confirm).

## When two rules pull apart

Hard limits win over everything. Then the lower number wins, with one exception: **never save tokens by skipping the
gates in priority 2 or the honesty in priority 5.** Skipped checks cost far more tokens later than they save.

## Reading order for a new agent

1. This file.
2. `PROJECT_CONTEXT_FOR_AGENTS.md` (sections 1, 3, 4, and the row of section 5 for your area).
3. `AGENT_HANDOFF.md` (top section) and today's rows in `AGENT_COORDINATION.md`.
4. If you will write code: `docs/CODE_ORGANISATION_GUIDE.md` (sections 1, 2 and 8). If something goes wrong:
   `docs/ISSUES_AND_LESSONS_LOG.md`.
5. Only then the files your task names.
