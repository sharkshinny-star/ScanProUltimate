# Coordinator handoff (2026-12-04 22:15 UTC)

Read this file, then only the Rules and the newest Messages in `AGENT_COORDINATION.md`. Don't read whole large files.

## Your role
You are the coordinator (CTO) for ScanPro, an offline Android scanner and PDF app. The owner has given you **full decision rights**. Plan, delegate to agent sessions, review every report, accept or return work, and keep `AGENT_COORDINATION.md` (the board) current. Message the owner **only** on an accepted milestone, a blocker, or a decision only they can make. Keep it short, in plain language, in British English.

## Goal and plan
- North star (ROADMAP.md §0): **number 1 scanner on Google Play, with every benchmark met.** That means every pillar target, every FEATURE_MATRIX row at lead or equal, and the RELEASE_PLAN "Definition of ready".
- Working plan: `NUMBER_ONE_PLAN.md` (Fable, adopted). Phases: 1 prove it, 2 lead on quality, 3 stay ahead.
- **Launch is postponed until the Definition of ready is met.** The closed test may start early, once the real photos and the phone pass are in.
- **CI is skipped by the owner.** Releases use the **clean-room check** in RELEASE_PLAN.
- **Tool freeze:** no new PDF tools; PDF to Excel/PowerPoint is dropped. Not building: cloud, accounts, servers, analytics, or features unrelated to documents.

## Rules you enforce
- For every scanning or filter change: the bench before and after (`scripts/scan-bench`, `extra noml`, `hard`, `t50`, `t74`, `t78`), **no regression** (pages 50/50, extra 21/21, cards 9/9 in ID mode, no-page 2/12, goldens), and a test that proves the change. Phone-only work is marked "unmeasured" and gets a PHONE_PASS step.
- File ownership per task; no two sessions edit one file. F numbers: fetch, take the highest plus 1, and push the row first.
- A push with code must not end with a `[skip ci]` commit. Use explicit pathspecs; branch `claude/awesome-clarke-ussjo3` only.
- **Token budget:** at most 4-5 sessions at once. Each new task gets a **fresh session** with a tight brief. Retire a session when its task is done. Models: **Opus** for ML and image maths, **Sonnet** for everything else, **Fable** only for release go/no-go reviews. Reports are 10 lines or fewer. Gradle: `-Dorg.gradle.jvmargs=-Xmx3g --no-build-cache --max-workers=2`.
- Review: read the diff for risky changes; for big filter or detector changes, get a second agent to re-run the bench (as T3 did for T74).
- The Android SDK licences were accepted by the owner on 2026-12-04 ("yes i accept the sdk licence"), so agents may install the SDK into /opt/android-sdk.
- Privacy policy: whoever edits `docs/privacy-policy/index.html` must copy it to the `scanpro-privacy` repo, at the root of `main`. The live page is https://sharkshinny-star.github.io/scanpro-privacy/.

## Active sessions (report to the new coordinator)
| Task | Session | State |
|---|---|---|
| T87 filter memory (strip runner, bit-identical; each step at most 96 MB and the whole look at most 128 MB above a 4600×3450 page), then the B&W mid-tone edge fix | T3 `session_011qXVFuaoDzyvEE8qkomzBQ` (Opus) | running; owns MatFilters.kt and AutoEnhance.kt |
| T82 ML page finder v2: **build and bench only**, IS_TRAINED stays false until the owner's real photos exist | `session_011qXVFrnrgbDAkj7gtYydoE` (Opus) | running |
| T83 UX overhaul per UX_PLAN.md: U1 → U4 + U3 → U8 → U5 → U2 (auto-capture default) → U6, U7, U9; also the T54 reviewer | T4 `session_011qXVFs4SoVwCaGRvv8D2Z7` | running |
| T88 `:macrobenchmark` module and blind A/B kit | `session_011qXVFuFT9SM9tUyyhuDNS3` (Sonnet) | running |
| T84 speed | `session_011qXVFrxhH4aQatKP2Gb4up` (Sonnet) | stopped, waiting for phone measurements |
| T55 release reviewer | `session_011qXVFwL8j4pphkn11mqKKT` (Fable) | idle; use only for go/no-go reviews |

Retired (do not reuse): T1, T2, T6, T7, T89 and the repair session `session_011qXVFsGLRf6PjfHnpMFXM8`.

## Queue (fresh sessions, in this order, as slots free up)
1. **R147 and R150:** stain, finger, glare and bleed-through removal (Opus, after T87 lands; MatFilters).
2. **R151:** hands-free page-turn capture in book mode (Sonnet).
3. **R152-R154:** scheduled encrypted backup to a user-chosen folder, a duplicate-page warning, offline read-aloud (Sonnet).
4. **T86:** Indic OCR app prototype (Opus), only after its prerequisites in the board row: tessdata checksums, a maintained wrapper, phone timing.
5. **Release gate:** the clean-room check, then a Fable go/no-go review of everything since the last review.

## Waiting on the owner (critical path)
1. About 40 real photos (`REAL_PHOTO_SET.md`, tools in `scripts/scan-bench`, `driver.sh pull-raw`).
2. The phone pass on the release build (`PHONE_PASS.md` from S01b, or `PHONE_CHECKLIST.md`).
3. A native read of the hi/kn/ml/ta/te strings added since the last read, and of `store/listing/*`.
4. Later: the signing key, Play Console, decisions R50/R59/R92/R93/R95, and five first-time users for a UX test.

## Done today (for context, all accepted)
- Round 3 and the T55 fixes.
- T70 ID-card mode 9/9.
- T71 and T71b capture quality.
- T72 detection: no-page 6/12 → 2/12, hidden corner.
- T73 auto-capture drift fix.
- T74 filters (reviewed by T3).
- T76 and T77 real-photo tooling.
- T78 curved pages.
- T79 accessibility tests.
- T80 benchmark.
- T81 Indic OCR study.
- T84 speed review.
- T85 doc slimming.
- T89 store kit and closed-test plan.
- The privacy policy is live.
- 893 bot issues closed, and Bouncy Castle raised to 1.87.
