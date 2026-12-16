# Owner history and decisions: scan quality, filters, Enhance and the after-scan experience (ScanAnyTime / ScanPro)

Scope: what the owner said (own words, dated), what was fixed, rejected, deferred or is still open, the decisions that constrain
future changes, failed or reverted attempts, and what is known about the Google AI Scanner (ML Kit) path after capture.

Sources and how they were read (all local, read-only):
- Main transcript `T` = `/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl`
  (covers 2026-12-09 20:22 to 2026-12-16 02:38 UTC; 273 owner text messages extracted with a Python filter, then targeted
  assistant replies). Cited as [T 2026-12-15T15:08](path) with the UTC timestamp of the message.
- Earlier history (2026-11-05 to 2026-12-06) comes only from archived docs: `docs/archive/audit-findings-fixed-to-F339.md`,
  `docs/archive/handoff-history-to-2026-12-04.md`, `docs/archive/coordination-messages-to-2026-12-04.md`.
- Current records: `AUDIT_FINDINGS.md`, `AGENT_HANDOFF.md`, `PROJECT_CONTEXT_FOR_AGENTS.md`, `AGENT_PRIORITY_RULES.md`,
  `docs/planning/SCAN_QUALITY_RESEARCH_2026-12-15.md`, `docs/APP_AUDIT_2026-12-11.md`, `docs/IMAGE_QUALITY_NEXT.md`, code in
  `MainActivity.kt`, `AppViewModel.kt`, `scanner/CompatScanner.kt`.
- Note on IDs: the 2026-12-10 camera/review batch was announced in chat as F482–F487, but after a rebase it was recorded as
  F510–F515 (`AUDIT_FINDINGS.md` F486 is now an Edit PDF row). Use the `AUDIT_FINDINGS.md` numbers below.

---

## 1. What did the owner complain about or request (scan quality, filters, Enhance, after-scan), in their words, and when?

### Takeaway
The owner has complained repeatedly since 2026-11-08 that scans look worse than Adobe Scan, Google's scanner and iLovePDF,
rarely with examples; the most recent and most specific complaint (2026-12-15) is that "auto enhance option disturbing whole
existing quality", with a request to study TapScanner's filters first. The 2026-12-16 brief widens this to filters, scanning
quality, the after-scan experience of both scanners, and the app's overall wiring.

### Cited Findings
**Latest briefs (transcript)**
- 2026-12-16 02:38, deep-research brief: "check all archived chats u get a lot context & improve the filters & scanning quality & after scan experience & improve after scan experience of google ai scanner as well & check how overall logic is mapped of everything in app if any changes needed to be done" — [T 2026-12-16T02:38](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- 2026-12-15 15:08: "Check the tapscanner app & it's filters & scanning quality before improving make a research on how to improve scanning quality & filters quality I feel now auto enhance option distrubing whole existing quality u think and figure out". The owner also attached two wide images at 15:11 (content not recoverable from text) — [T 2026-12-15T15:08](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- 2026-12-13 21:11: "can we remove share no glare aligned as well so screen be little bigger what u say?" (the live camera's "Sharp / No glare / Aligned" quality chips); 21:26: "remove the quality chips completely" — [T 2026-12-13T21:11, 21:26](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- 2026-12-13 21:04: "i can see black spacing on left & right fix it" (camera viewfinder side bars) — [T 2026-12-13T21:04](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- 2026-12-13 20:05 / 20:18 / 20:23: remove the Settings footer sentence about Google ML Kit; "instead of Google ML Kit AI Scanner, just rename it to Google AI Scanner"; "Why do I see the 'Scan with Google' button on the home screen? You can remove that." — [T 2026-12-13T20:05–20:23](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- 2026-12-12 00:55: listed for doing "Scanner: side handles in the crop editor, finding the spine in book scans, and better resolution for long receipts" and "Auto-capture refusing a next page that looks like the last one" — [T 2026-12-12T00:55](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- 2026-12-11 23:41: "run a check for all improvements required ... bugs needed to fix in scanner what needed to improve pdf quality & page detection & after scan & scan user experience & filter quality ..." then 23:48 "fix the scanner bugs and dark mode items", 00:07 "do the PDF quality improvements on the bench" — [T 2026-12-11T23:41](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- 2026-12-11 07:26: "improve quality of capturing & page detection"; 03:11: "Go ahead with white pages on pale desks & rest to improve page detection better" — [T 2026-12-11T03:11, 07:26](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- 2026-12-10 11:11 (with screenshots): "the google ai scanner never shows the blue lines of detection if it's not a page or a paper & the other options like id card 1x zoom option is not positioned correctly ... if you feel the recipts & white board should be included in scanner only why additional options then u decide & i don't see any first time animations for id card front page & passport & for book" — [T 2026-12-10T11:11](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- 2026-12-10 (screenshots of a dim checked bedsheet): Enhance made a dim photo "harsh, grainy and over-coloured" (recorded wording, F514) — [AUDIT_FINDINGS.md F514](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- 2026-12-10: "pages look much better with Google's ML Kit scanner than with our scanner" (recorded as R231, P1; no transcript quote found, likely from another session) — [AUDIT_FINDINGS.md R231](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- 2026-12-10 10:27: "F445 on by default ... u can use any real photos & go ahead & improve ... focus on end goal"; 16:03 "use any real document images in online ... end goal I needed the world best app in all aspects" — [T 2026-12-10T10:27, 16:03](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)

**Earlier history (archived docs)**
- 2026-12-04, "Round 3 (owner request): scanning quality, auto-enhance after capture, filters, post-scan experience, reliability" — owner made an exception to the feature freeze; this created Auto-enhance (T50/F360), the ML Kit pipeline fix (T51/F352) and the post-scan work (T52/F361) — [coordination-messages-to-2026-12-04.md l.247](/home/user/ScanProUltimate/docs/archive/coordination-messages-to-2026-12-04.md)
- 2026-11-19: "no proper detection of outline for paper, book, ID card, and jumpy outline" (F213) — [audit-findings-fixed-to-F339.md F213](/home/user/ScanProUltimate/docs/archive/audit-findings-fixed-to-F339.md)
- 2026-11-19: "sub options of tools are cluttered" incl. scan review panels (F214) — [audit-findings-fixed-to-F339.md F214](/home/user/ScanProUltimate/docs/archive/audit-findings-fixed-to-F339.md)
- 2026-11-18: scans "not as sharp as Adobe Scan, Google's scanner or iLovePDF" (F186); same day "capture, saved quality, filters and detection were poor (no examples given)" (F181–F185) — [handoff-history-to-2026-12-04.md l.162–163](/home/user/ScanProUltimate/docs/archive/handoff-history-to-2026-12-04.md)
- 2026-11-08: owner's scan test: "confused while scanning, 'flash never works'" (F69); request for fast save because every scan went through review (F68); "only the front of an ID scans, not the back" (F67) — [audit-findings-fixed-to-F339.md F67–F69](/home/user/ScanProUltimate/docs/archive/audit-findings-fixed-to-F339.md)
- Earlier owner reports: a cropped page "shows the full picture when opened" (F152); bottom outline hidden under the panel (F150); Auto Clean washed out a non-document photo (F25); app cluttered next to ACE, Adobe Scan, OKEN, Acrobat, Kaagaz (F28) — [audit-findings-fixed-to-F339.md](/home/user/ScanProUltimate/docs/archive/audit-findings-fixed-to-F339.md)

### Inferences
- The owner judges quality by eye on the phone and by comparison with named competitors (Adobe Scan, Google's scanner, iLovePDF, now TapScanner), not by benchmark numbers; most complaints arrived without paired example photos, which agents repeatedly asked for (R64, R81, R231).
- "Disturbing whole existing quality" (2026-12-15) is consistent with the measured double-processing cause (section 2) and the earlier F514 complaint: the owner has twice reacted to Enhance making pages harsher.

### Gaps
- No owner messages before 2026-12-09 exist in the local transcript; earlier wording comes only from agents' summaries in archived docs.
- The two images the owner attached on 2026-12-15 15:11 and 2026-12-16 01:36 cannot be read from the transcript text.
- The original wording of the R231 report (Google scanner looks better) was not found in the transcript.

---

## 2. Which items were fixed, rejected or deferred, and which are still open?

### Takeaway
Most code-reachable complaints have an F-row fix, but almost none has been seen on a phone; the open core is the Enhance look
(F636 shipped a cap, device check R322 open, Enhance still on by default), the "Google looks better" gap (R231, waiting on paired
photos since 2026-12-10), quality-warning thresholds (R25) and page-finding on hard real photos (R206). As of this writing six
local commits (chip removal, research note, F636–F638) are unpushed: branch is "ahead 6" of origin.

### Cited Findings
**Enhance and filters**
- F636 (P1, `528c9ebd`, 2026-12-16): with Enhance on, Auto-enhance stretched ink and then Auto/Colour/Grey/Whiteboard stretched it again; now filters cap their black point at 20 when the page was enhanced. On 38 DocScanner photos darkest tones 0–3 → 5–12, handwriting edge sharpness 9,168 → 7,034 (Enhance off 4,035). Cost: glare-washed ink contrast 78 → 52 (input 45); faint pencil in a dark room 107 → 94. "Enhance stays on by default." Device check R322 open — [AUDIT_FINDINGS.md F636, R322](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- The research note behind F636 measured Enhance on vs off: handwritten Auto darkest 1 % 44 → 3, edges ×2.3; Colour ×3.4; receipts ×1.6; B&W barely changes; cause "two flatteners and two ink stretches in a row" (`AutoEnhance.apply` then `smartAuto → autoDocument → cleanPage` with a second `removeShadows` and `percentileOfInk`) — [SCAN_QUALITY_RESEARCH_2026-12-15.md §1–2](/home/user/ScanProUltimate/docs/planning/SCAN_QUALITY_RESEARCH_2026-12-15.md)
- Research recommendations not yet done: (1) a true single flatten (filters skip their own `removeShadows` when enhanced — F636 only capped the black point); (3) switch Enhance off by default until fixed (not done: agent kept it on); (4) a natural "Lighten" look at ~70–75 % normalisation and a before/after tap in review; (5) bench scores for stroke width, ink hue shift, halos, paper cast — [SCAN_QUALITY_RESEARCH_2026-12-15.md §4](/home/user/ScanProUltimate/docs/planning/SCAN_QUALITY_RESEARCH_2026-12-15.md); status from [T 2026-12-16T02:38 assistant summary](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- TapScanner was never tested hands-on ("the TapScanner part of your request is not done"); public pages only list filters, B&W, brightness/contrast, shadow removal — [T 2026-12-15T15:12](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl); [AGENT_HANDOFF.md l.18](/home/user/ScanProUltimate/AGENT_HANDOFF.md)
- F514 (P1, 2026-12-10): Enhance made a dim photo harsh/grainy; the page-or-picture verdict is now made on the photo as taken and a picture in Auto Clean is not enhanced first; grain 34 → 20 on synthetic dim cloth. Device check R250 — [AUDIT_FINDINGS.md F514](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- F573 (2026-12-11, owner's yes): show-through removal on by default (`SHOW_THROUGH_DEFAULT = true`); glare step stays OFF because a helper's run contradicted the old "13 photos lose contrast" count (unresolved). Phone check R279 (faint pencil/print may be whitened; revert flag if so) — [AUDIT_FINDINGS.md l.447](/home/user/ScanProUltimate/AUDIT_FINDINGS.md); [T 2026-12-11T10:54–10:57](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- F445/F457/F461/F516: glare and show-through steps added (F445), turned off by default after review R221 (F457 `ca703e5`), narrowed (F461 `fc14326`), D15-S4/D22-S3 regressions fixed (F516); R224 remains open (acceptance "0 worse" not met for glare) — [AUDIT_FINDINGS.md F445, F457, F461, F516, R224](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- F439 (`b9e4906`, 2026-12-09): filter/Enhance taps looked ignored (spinner added), Use on all pages now copies Enhance, saved-sheet thumbnail opens pages; device check R204 open — [AUDIT_FINDINGS.md F439, R204](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- F530: Whiteboard auto-detect (after Whiteboard mode was removed); 1/126 dev photos called; no real whiteboard photos, device check R252 — [AUDIT_FINDINGS.md F530](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- R231 (P1, open since 2026-12-10): our Auto look median noise 2.31 vs 0.74 in the input; needs 3–4 paired pages (ours + Google's) from the owner — [AUDIT_FINDINGS.md R231](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- R147 (open): no stain/finger/thumb removal compared with Adobe, Google, vFlat (F561 added only an Erase-marks fill) — [AUDIT_FINDINGS.md R147, F561](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)

**Capture, detection, camera UI**
- Quality chips: `b55f4a8a` (chips only on a problem, pushed 2026-12-13) then `f108b5d9` removed `ScannerQualityIndicators.kt` and `scan_check_*` strings entirely; the hint pill still says Hold steady / Glare / Align; the removed chips also carried a spoken summary (blur guidance confirmed via hint pill in F638). Device check R324 — [T 2026-12-13T21:41](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl); [AUDIT_FINDINGS.md F638, R324](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Black side bars: only partly fixed — preview rises at most 56 dp; on short screens narrow bars remain because FIT_CENTER keeps the whole frame for correct outline maths ("cropping with FILL_CENTER would hide the page edges") — [AUDIT_FINDINGS.md R324](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- 2026-12-10 camera batch (owner's 11:11 message): F510 no blue outline over non-pages (3 agreeing frames, confidence ≥ 0.48); F511 1x pill bottom-centre; F512 Passport intro, ID/Book intros re-shown; F513 Receipt and Whiteboard modes removed (owner: "decide"); F515 combined quality notice. All device check R250 — [AUDIT_FINDINGS.md F510–F515, R250](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- F602 (2026-12-11 audit): manual shot now counted by auto-capture gate; auto shots skip the manual steady wait; new-scan OCR script follows app language; no spaces in CJK text layer. F608: auto-capture re-arms for a stack of same-looking forms (owner listed it 2026-12-12; known risk of a second shot), book split at the gutter, crop side handles, long-receipt resolution. F604: B&W pages as 1-bit lossless in PDF; true page proportions (S2) benched, not shipped — [AUDIT_FINDINGS.md F602, F604, F608](/home/user/ScanProUltimate/AUDIT_FINDINGS.md); [APP_AUDIT_2026-12-11.md §1–2](/home/user/ScanProUltimate/docs/APP_AUDIT_2026-12-11.md)
- Still-open audit items needing owner yes: S3 "PDF page size follows the scan (now always A4; a receipt becomes a strip)" and S7 "Best" PDF tier (embed page JPEG without second lossy pass) — [APP_AUDIT_2026-12-11.md §2](/home/user/ScanProUltimate/docs/APP_AUDIT_2026-12-11.md)
- R206 (P1, open): remaining real-photo detection failures are missing candidates (dark scenes, page off the frame); DocScanner dev 93/112 under 2 % — [AUDIT_FINDINGS.md R206](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- R25 (P2, open): blur/glare/darkness limits in `PageQuality.kt` were never tuned on real photos — [AUDIT_FINDINGS.md R25](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- R64 / R81 (P1, open, device checks): the owner's 2026-11-18/19 quality and outline complaints were "not reproduced"; parked until photos arrive (agent decision 2026-12-11 after the owner said "best use case decide") — [AUDIT_FINDINGS.md R64, R81](/home/user/ScanProUltimate/AUDIT_FINDINGS.md); [T 2026-12-11T17:10](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- Earlier capture fixes: F186 quality capture mode, JPEG 97, PDF Balanced 2800 px/85 and High 3400 px/92; F183 page read from its own area of the photo, 4096×3072 capture; F213 outline stability; F185 blue outline — [audit-findings-fixed-to-F339.md](/home/user/ScanProUltimate/docs/archive/audit-findings-fixed-to-F339.md)

**After-scan (review, save, saved sheet)**
- F68 (2026-11-08, owner request): "Check pages before saving": Always / If needed / Never, default If needed — the camera saves straight away unless a page needs a look — [audit-findings-fixed-to-F339.md F68](/home/user/ScanProUltimate/docs/archive/audit-findings-fixed-to-F339.md)
- F361 (T52): per-page Enhance switch in review and Document screen; bugs where sliders turned Enhance back on fixed; preview speed (12 MB LRU, 1,280 px cap) by reading, not measured; device check R144 — [AUDIT_FINDINGS.md F361, R144](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- F553: duplicate-page notice on review ("Page 3 looks the same as page 2"); device check R269 — [AUDIT_FINDINGS.md F553](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- 2026-12-11: Undo for deleting a page in review; scan review regrouping and 200 % text fixes (owner: "do the contrast check and scan review regrouping") — [T 2026-12-11T19:35, 23:46](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- F637 (2026-12-16): "Save all (3)" never cut on small phones/Tamil; Enhance caption at 200 %; landscape review scrolls; review-mode dialog explains "Always"; device check R323 — [AUDIT_FINDINGS.md F637, R323](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- R36 (open): whether OCR has finished when the "Scan saved" sheet opens is unverified on a device; the badge, Copy text and smart action may show late — [AUDIT_FINDINGS.md R36](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Open dark-mode review items from the 2026-12-11 audit: D4 unselected filter chip outline ~1.6:1; D5 "Scan review: the disabled Enhance switch reads as a hole (1.33:1)" — [APP_AUDIT_2026-12-11.md §3](/home/user/ScanProUltimate/docs/APP_AUDIT_2026-12-11.md)

### Inferences
- Every Enhance/filter fix to date is desktop-only (DocScanner + synthetic bench); the owner's verdict on phone is the missing acceptance step for R322, R279, R250, R204, R144.
- F636 is a partial remedy: it caps the second ink stretch but leaves two shadow estimators in series, which the research identified as the root cause of halos and paper cast.

### Gaps
- No record of the owner having looked at F636 output on the phone, or deciding the Enhance default after the research.
- Whether the owner ever sent the paired photos for R231/R64 is not recorded; rows still say they are needed.

---

## 3. Owner decisions that constrain future changes

### Takeaway
Hard constraints: offline-first (no uploads, analytics, accounts), no new dependency or permission without the owner's yes,
do not change UI colours, do not reopen recorded decisions, do not lower bench gates, phone portrait layout must stay. Product
decisions specific to this area: the quality chips are gone for good, the Home "Scan with Google" button is gone but Google AI
Scanner stays as a Settings engine choice, Receipt/Whiteboard modes are folded into Document, show-through removal is on, Enhance is
on by default (not yet re-decided), the first-run flow stays as it is.

### Cited Findings
- Hard limits: "No uploads, analytics, tracking, ads or accounts. No new permission or dependency without the owner's yes"; "Never lower a gate, skip a test or remove a feature to finish a task"; "New things go behind a switch or a fallback"; for scanner/filter work the benchmark floors must be green — [AGENT_PRIORITY_RULES.md](/home/user/ScanProUltimate/AGENT_PRIORITY_RULES.md)
- "Decisions already made are listed in PROJECT_CONTEXT_FOR_AGENTS.md section 8. Do not reopen them." — [AGENT_PRIORITY_RULES.md §7](/home/user/ScanProUltimate/AGENT_PRIORITY_RULES.md)
- Colours: 2026-12-13 16:04 "don't edit app UI colour just change the icon & app name"; 19:05 "OLD ANIMATION ONLY JUST CHANGE THE ICON"; reviewers since record "No colour changes ... as you required" — [T 2026-12-13T16:04, 19:05](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl); [AUDIT_FINDINGS.md F635](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Quality chips: "remove the quality chips completely" (2026-12-13 21:26), done in `f108b5d9` — [T 2026-12-13T21:26](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- Google scanner naming and placement: remove Home "Scan with Google" button; name it "Google AI Scanner" (not "Google ML Kit AI Scanner"); Settings engine options renamed "Google AI Scanner" and "ScanAnyTime Scanner" (`6d430438`); Settings privacy dialog and privacy policy still name ML Kit in full because they are the data disclosure — [T 2026-12-13T20:20, 20:37](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- Google's scanner must stay (2026-12-10, after an Android Studio session removed it without the owner, F454): "Scanner engine choice in Settings and the camera's fallbacks" — [PROJECT_CONTEXT_FOR_AGENTS.md §8](/home/user/ScanProUltimate/PROJECT_CONTEXT_FOR_AGENTS.md); [AUDIT_FINDINGS.md F454](/home/user/ScanProUltimate/AUDIT_FINDINGS.md). CONFLICT: the same §8 line still says "'Scan with Google' on Home" stays, superseded by the owner's 2026-12-13 removal (`6d430438`) — [T 2026-12-13T20:23](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- Camera modes: Receipt and Whiteboard removed (owner said "u decide"); enum values kept so saved documents still read; Whiteboard filter stays in the review strip — [AUDIT_FINDINGS.md F513](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Show-through on by default ("causes any issues? if yes turn show-through on by default", 2026-12-11 10:54); glare off — [T 2026-12-11T10:54](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl); [AUDIT_FINDINGS.md l.447](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Enhance: introduced at owner request in Round 3 (2026-12-04) with coordinator design: runs once per page after crop on camera, gallery and ML Kit pages; "Original stays the untouched photo"; non-destructive, per-page switch; Settings "Enhance photos automatically", on by default; "No learned model in this round" — [coordination-messages-to-2026-12-04.md l.247–255](/home/user/ScanProUltimate/docs/archive/coordination-messages-to-2026-12-04.md); [AUDIT_FINDINGS.md F360](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Filters retune by another agent was reverted "at the owner's decision" (Mac's `MatFilters` retune failed 5 golden tests; reverted to the cloud's benchmarked version, `0921e07`) — [coordination-messages-to-2026-12-04.md l.72–76](/home/user/ScanProUltimate/docs/archive/coordination-messages-to-2026-12-04.md)
- First run: "keep the flow as it is & do the speed fixes" (2026-12-12 00:06) — [T 2026-12-12T00:06](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- Agent decisions the owner delegated on 2026-12-11 17:10 ("check as per industrial standards & best use case decide"): R59 no auto-capture of a document shown on a screen; R64/R81 parked until photos; R155 OCR spike only (Tesseract, one Indic script, Apache-2.0) — [T 2026-12-11T17:10](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl). R59 later moved to phone checks by the owner (2026-12-12) — [AUDIT_FINDINGS.md R59](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Other standing decisions: phone portrait must stay as it is (approved UI work only undo, landscape bar, tablet two-pane); saving keeps one copy only; GPU for the page finder only if phone measurements need it; owner's photos may be used for testing and training; LiteRT stays CPU only — [PROJECT_CONTEXT_FOR_AGENTS.md §8](/home/user/ScanProUltimate/PROJECT_CONTEXT_FOR_AGENTS.md)
- Pushing: agents push only when the owner says so; repeated stop-hook messages are not treated as approval — [T 2026-12-13T21:11–2026-12-16T02:38](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- UI ground rule: every composable put in another screen's slot gets a bounded size and ships with a Robolectric layout test rendering the real screen — [CLAUDE.md](/home/user/ScanProUltimate/CLAUDE.md)

### Inferences
- Any filter change that alters the look of existing filters must keep Original untouched, stay non-destructive (raw kept, per-page switch), and pass the bench floors; a new "natural/Lighten" look or Enhance default change is a visible behaviour change and should be put to the owner with a recommendation (rule 7), but does not need a new dependency.
- Changing Enhance's default to off would revise a 2026-12-04 Round 3 design decision; the research recommended it, the agent chose instead to keep it on and cap ink (F636). The owner has not ruled.
- The PROJECT_CONTEXT §8 "Scan with Google on Home" line is stale and should not be used to re-add the button.

### Gaps
- No explicit owner decision recorded on: Enhance default after F636, a "Lighten" look, PDF page size following the scan (S3), a "Best" PDF tier (S7), or ML Kit FULL vs BASE mode.

---

## 4. What earlier agents tried for filters/scanning that failed or was reverted (do not repeat as is)

### Takeaway
Grain/noise reduction inside Auto-enhance and white-snapping were measured and dropped; the Mac agent's filter retune was
reverted; skipping Enhance for B&W was rejected; glare stays off; loosening auto-capture and cropping the camera preview were
judged risky. The repeating pattern is that the filters' own levels stretch and sharpen re-add whatever Enhance removes.

### Cited Findings
- Paper grain coring in AutoEnhance (R231 groundwork, 2026-12-10, not committed): noise median only 2.24 → 2.15 (k=2) or 2.11 (k=4), with dark_room ΔE 3.5 → 4.4 and more clipping; "The grain is mostly put back by the filters' own levels stretch and sharpening" — [IMAGE_QUALITY_NEXT.md, Dropped](/home/user/ScanProUltimate/docs/IMAGE_QUALITY_NEXT.md)
- Smoothing grain on more photos (`NOISE_LIMIT` 2.2 → 1.2): noise 2.31 → 2.13, local contrast lower on 21 photos and sharpness on 10, reverted — [AUDIT_FINDINGS.md R231](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Snapping flat near-white paper to white: σL 2.00 → 1.97, noise 2.31 → 2.19 (dropped); text sharpening/halo work dropped (halo already 0, `sharpenText` guarded) — [IMAGE_QUALITY_NEXT.md, Dropped](/home/user/ScanProUltimate/docs/IMAGE_QUALITY_NEXT.md)
- F425 stage 1: "1b and the white-snap step dropped (no measurable gain)" — [AUDIT_FINDINGS.md F425](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Skipping Enhance for Black and white was measured and rejected (DocScanner dev text contrast 95.6 → 89.7, faint marks 61 → 49) — [AUDIT_FINDINGS.md F439](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Mac agent's `MatFilters` retune failed 5 golden tests and was reverted at the owner's word — [coordination-messages-to-2026-12-04.md l.76](/home/user/ScanProUltimate/docs/archive/coordination-messages-to-2026-12-04.md)
- F445 glare/show-through went in, was turned off by default after review R221 (could whiten faint pencil, print, hairlines; glare fired on grey or coloured content), then narrowed; glare remains off with an unresolved contradiction between measurements — [AUDIT_FINDINGS.md F457, F461, l.447](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- The bench rewarded the harmful behaviour: its main score is text contrast vs the unfiltered page with target "never lower", so harder ink always scores better; nothing scored stroke weight, ink colour or halos; clean synthetic page Auto+Enhance clipped 16 % of tones — [SCAN_QUALITY_RESEARCH_2026-12-15.md §2](/home/user/ScanProUltimate/docs/planning/SCAN_QUALITY_RESEARCH_2026-12-15.md)
- Earlier F25: Auto Clean applied strong CLAHE to every picture and washed out non-documents; replaced by an adaptive page/picture split (≥45 % paper-like pixels) — [audit-findings-fixed-to-F339.md F25](/home/user/ScanProUltimate/docs/archive/audit-findings-fixed-to-F339.md)
- F182 (2026-11-18): old Colour and Grey "left grey, blotchy paper with halos", rebuilt on Auto Clean's shadow-divided page — [handoff-history-to-2026-12-04.md l.163](/home/user/ScanProUltimate/docs/archive/handoff-history-to-2026-12-04.md)
- Auto-capture "refuse a same-looking next page" was first declined (F602: it is the double-capture guard) then changed by owner request (F608) with a known risk of a second shot — [AUDIT_FINDINGS.md F602, F608](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Camera FILL_CENTER cropping rejected: would hide page edges and break outline positions — [AUDIT_FINDINGS.md R324](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- True page proportions after perspective crop (S2) benched and not shipped — [AUDIT_FINDINGS.md F604](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Swapping a manual capture for a stored preview frame not built (preview far lower resolution) — [AUDIT_FINDINGS.md R149](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Agent warning repeated since 2026-11-18: "If scans are still poor, ask for three or four photos of the same page ... run them through scripts/scan-bench before changing the detector or filters again" — [handoff-history-to-2026-12-04.md l.360](/home/user/ScanProUltimate/docs/archive/handoff-history-to-2026-12-04.md)

### Inferences
- Noise and harshness work should target the stacked second pass (filter's `removeShadows`, levels stretch, sharpen after Enhance) rather than adding more smoothing inside Enhance; three separate attempts (coring, NOISE_LIMIT, white-snap) failed for this reason.
- Any new filter work should first add naturalness scores (stroke width, hue shift, halos, paper cast) to the bench, otherwise the existing "contrast never lower" gate will keep rewarding harsher output.

### Gaps
- No OCR accuracy has ever been measured on phone output for any filter (R168), so "harder ink helps reading" is untested either way.

---

## 5. Google AI Scanner (ML Kit) pages after capture, and owner feedback on it

### Takeaway
ML Kit scanner pages skip the in-app review screen: they are imported straight into a new document with the default filter
and the Settings Enhance choice applied by the app's own renderer (ML Kit runs in BASE mode, so it applies no filters of its
own), then the "Scan saved" sheet is offered and the document opens. Owner feedback on this path: Google's pages look better than
ours (R231), the Google scanner draws no outline over non-pages (prompting F510), and naming/placement changes (rename, Home
button removed). The 2026-12-16 brief asks to "improve after scan experience of google ai scanner as well".

### Cited Findings
- Code: `MainActivity.scannerLauncher` reads `GmsDocumentScanningResult` pages and calls `importScannerResult(... import = viewModel::importScan)` through the external-import queue (respects app lock, T55-08) — [MainActivity.kt l.118–134](/home/user/ScanProUltimate/app/src/main/java/com/example/scanpro/MainActivity.kt)
- Code: `AppViewModel.importScan` gives every page `settings.defaultFilter` (else Document's default) and `settings.newPageAdjustments()` (the Enhance setting), then `operations.offerScanSaved(document.id)` and `operations.requestOpenDocument(document.id)` — no review screen step — [AppViewModel.kt l.322–336](/home/user/ScanProUltimate/app/src/main/java/com/example/scanpro/AppViewModel.kt)
- Code: scanner options `setGalleryImportAllowed(true)`, `setPageLimit(COMPAT_SCANNER_PAGE_LIMIT)`, `RESULT_FORMAT_JPEG`, `SCANNER_MODE_BASE` — [scanner/CompatScanner.kt l.213–216](/home/user/ScanProUltimate/app/src/main/java/com/example/scanpro/scanner/CompatScanner.kt)
- History: before T51 (2026-12-04) ML Kit pages were imported as Original with no default look; T51/F352 made them use the default filter, keep the raw source (Original and Undo work), go through the same renderer; ML Kit's own PDF no longer requested. Coordinator decision: "keep SCANNER_MODE_BASE. Our pipeline does the enhancement once (no double processing)"; FULL mode's stain/finger clean-up given up ("say if you want FULL back") — [coordination-messages-to-2026-12-04.md l.296–298](/home/user/ScanProUltimate/docs/archive/coordination-messages-to-2026-12-04.md)
- F356 (T51b/T51c): module-install wait, Stop notice, fallback to native camera without Play services, Settings greys the option with a reason, "Settings' enhance toggle reaches ML Kit pages" — [handoff-history-to-2026-12-04.md l.22–25](/home/user/ScanProUltimate/docs/archive/handoff-history-to-2026-12-04.md)
- Owner feedback: R231 "pages look much better with Google's ML Kit scanner than with our scanner" (2026-12-10, open, needs paired photos); agents concluded capture settings are already high, "So the gap is in the processing" — [AUDIT_FINDINGS.md R231](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Owner feedback 2026-12-10: "the google ai scanner never shows the blue lines of detection if it's not a page" (used as the benchmark for our camera; fixed by F510) — [T 2026-12-10T11:11](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl); [AUDIT_FINDINGS.md F510](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)
- Owner decisions 2026-12-13: rename to "Google AI Scanner"; remove Home "Scan with Google"; Settings options "Google AI Scanner" and "ScanAnyTime Scanner" (`f388c485`, `6d430438`) — [T 2026-12-13T20:20, 20:37](/root/.claude/projects/-home-user-ScanProUltimate/48b8629c-a9c3-57e7-a8e8-7eb3cdb32ea4.jsonl)
- Earlier rationale for fast save (F68) cited that "Google's scanner reviews only pages that need it" — [audit-findings-fixed-to-F339.md F68](/home/user/ScanProUltimate/docs/archive/audit-findings-fixed-to-F339.md)
- Device check R144 includes "On a phone without Google Play services ... the scanner shows no ML Kit scanner buttons" (open) — [AUDIT_FINDINGS.md R144](/home/user/ScanProUltimate/AUDIT_FINDINGS.md)

### Inferences
- Because Google's pages pass through the same Enhance + filter chain, the F636 double-stretch issue (and any remaining double flatten) applies to them too; this may explain part of R231 (Google's own output, before our default filter, could look cleaner than after our re-processing). Not measured.
- The Google path's after-scan experience differs from the native one: no review screen, no duplicate-page notice, no quality notice and no "Check pages before saving" step; users land on the saved sheet and the document screen, where filters/Enhance must be changed per page. Whether that is what the owner means by "improve after scan experience of google ai scanner" is not stated.

### Gaps
- No owner message describes what specifically is wrong with the Google AI Scanner's after-scan flow; the request (2026-12-16) is general.
- No measurement exists comparing ML Kit's delivered JPEG with the same page after our default filter + Enhance.
- I did not use the remote-session tools to read archived sessions before 2026-12-09; owner wording from 2026-11 is only available as agents' summaries in archived docs.
