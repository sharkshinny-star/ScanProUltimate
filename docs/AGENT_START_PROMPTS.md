# Prompts to start any AI agent on this project

Last updated: 2026-12-06. For the owner: copy, change the parts in `<angle brackets>`, paste. Works for Gemini,
ChatGPT/Codex, Claude and others. Each prompt makes the agent read the few right files first, so it does not explore
the whole repository (saves tokens) and does not guess.

## 1. First message of every conversation

```
You are working on the ScanPro Android project in this folder.
Before anything else, read these, in this order, and nothing more:
1. AGENT_PRIORITY_RULES.md (all of it: rule 1 is save tokens; follow the "Do not guess" section)
2. PROJECT_CONTEXT_FOR_AGENTS.md (sections 1, 3 and 4 only)
3. docs/PENDING_ACTIONS.md (the "How to use this file" part and the P0 to P3 tables only)
Then reply with at most 8 lines: the branch you are on and its latest commit, which pending actions you are able
to do in this environment (say whether you can reach a phone over adb), and which one you recommend first.
Do not change anything yet.
```

## 2. To do one pending action

```
Do action <P1-2> from docs/PENDING_ACTIONS.md, and only that action.
Follow its "How". If it changes code, first open docs/FEATURE_MAP.md and read only that feature's row files, and
read docs/CODE_ORGANISATION_GUIDE.md sections 2 and 8.
Stop when its "Done when" is true. Record the result where the action says, commit, git pull --rebase, push.
End with three lines: Ran: / Not run: / Unsure:
```

## 3. To change one feature (not from the pending list)

```
Task: <what to change> in <feature name, e.g. the Edit PDF text tool>.
Read AGENT_PRIORITY_RULES.md. Then use docs/FEATURE_MAP.md: open only that feature's row files; do not read other
features' code. Follow docs/CODE_ORGANISATION_GUIDE.md sections 2 and 8.
Before pushing: that feature's tests, the tests of anything in its "Shared with" column, then the full unit suite
and lint. Add an F row and a device-check R row in AUDIT_FINDINGS.md.
Report: files changed, shared files touched, Ran: / Not run: / Unsure:
```

## 4. Phone work (agent on the Mac, phone connected)

```
Read GEMINI.md and docs/agents/GEMINI_TASKS.md. Then do <action P1-2 / the smoke test in docs/PHONE_SMOKE_TEST.md>.
Release build only, installed with scripts/phone-release.sh run in the background. Observe and record; do not change
app code. Record PASS, FAIL or NOT RUN for every step with the build hash, phone model and Android version.
Stop and tell me if a build fails, adb shows no phone, or a step needs my hands.
```

## 5. Review someone else's work

```
Read AGENT_PRIORITY_RULES.md. Review the commits for <F430> on this branch: find them with
git log --oneline --grep="<F430>". Read the diffs only. Check: does the change do more than its AUDIT_FINDINGS.md row
says; is user data, saving or security touched; are tests missing; was any feature removed; does it follow
docs/CODE_ORGANISATION_GUIDE.md section 8. Change no code. Give a verdict: accept, or return with reasons.
```

## 6. Something went wrong

```
Stop. Do not try another fix yet. Read docs/ISSUES_AND_LESSONS_LOG.md and AGENT_DEBUGGING_LESSONS.md for a matching
case. Then tell me in 5 lines: what you saw (exact error), what you have already tried, the likely cause, and the
smallest next step. Do not merge, reset, force-push or delete anything.
```

## 7. End of every session

```
Before you finish: is everything committed and pushed (git status, git log origin/claude/awesome-clarke-ussjo3 -1)?
Update the affected lines of AGENT_HANDOFF.md and tick the action in docs/PENDING_ACTIONS.md. Then give me:
what is done, what is not, what the next agent should do first. Ran: / Not run: / Unsure:
```

## Running several agents at once

It can be done; it is also how most of this project's accidents happened. Rules:

1. **One branch only** (`claude/awesome-clarke-ussjo3`). Agents do not create branches or pull requests; they
   `git pull --rebase` and push small, tested commits. If a tool insists on its own branch or a pull request (some
   cloud agents do), do not use it for code here; use it for reviews and documents only, or ask the coordinator.
2. **At most two at a time, in different areas.** Good pairs: one phone action + one code action; one code action +
   one review. Never two agents in the same feature row of `docs/FEATURE_MAP.md` or the same shared file.
3. **Claim before starting:** each agent adds a row to `AGENT_COORDINATION.md` (action, area, date) and pushes it
   first. An agent that finds a claim on its area picks another action.
4. **Rebase before every push;** on a conflict in a file it did not mean to change, the agent stops and reports.
5. **A second agent reviews** any code before it goes into a build (prompt 5).
6. Reserve F/R numbers by pushing the row first.

Prompt to add when running two:

```
Another agent is working on <area> right now. Do not open or change files in that area. Add your own row to
AGENT_COORDINATION.md and push it before you start. git pull --rebase before every push; if a conflict appears in a
file you did not change on purpose, stop and tell me.
```
