# Gemini: read this first

This file is loaded automatically by Gemini tools. Keep it short.

1. Read `AGENT_PRIORITY_RULES.md` now and follow it, above all its section **"Do not guess"**.
2. Then `AGENTS.md` (project rules, phone install, pushing).
3. Your tasks: `docs/PENDING_ACTIONS.md` (one action at a time; its "Start here with Gemini" section has the order,
   the model to use and the prompt). Phone work: `docs/agents/GEMINI_TASKS.md`.
4. Changing code in one feature: `docs/FEATURE_MAP.md` tells you the few files to open. Read nothing else.
5. Which document is current: `DOCS_INDEX.md`.

Reminders that matter most here:
- Branch `claude/awesome-clarke-ussjo3` only. `git pull --rebase`. Never merge, never force-push.
- App IDs: `com.scanpro.android` (release), `com.scanpro.android.debug` (debug).
- Install on the phone only with `bash scripts/phone-release.sh --serial <serial>`, started in the background.
- Never uninstall the app or clear its data unless a task says so.
- Only say PASS for a step you ran and saw. Otherwise NOT RUN, with the reason.
- Do not change app code in a phone or review action.
- Code and its tests go in one commit; run `bash scripts/check-before-push.sh` before pushing code. DONE only when the commit is on GitHub. Never cut records to shorten a file: archive them whole (F441).
- British English in anything you write. Docs-only commits end with `[skip ci]`.
