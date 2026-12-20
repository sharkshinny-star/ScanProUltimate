# Skipped UI items (archive, 2026-12-20)

Fifteen items from the 2026-12-19 UI audit (`ux_scan_journey.md`, `ux_app.md`) that were not built. The owner looked at
"now / if built" sketches of all fifteen on 2026-12-20 and chose to archive them rather than build them now. None of
this code is in the branch. Sketches (owner's private page): https://claude.ai/artifact/DQL8JdS9ZBykStJfgAfvDS

| # | Item | Why it was skipped | View at the time |
|---|------|--------------------|------------------|
| 1 | Camera: first-time tip for the × on a page | The tip's tap area would cover the page thumbnails | Small and safe if the tip sits above the strip |
| 2 | Review: clearer clean-up chips ("No fingers found") | Chips already have no tick and a spinner; the message needs an imaging change | Low value |
| 3 | Camera: page strip off the live picture (stack in the bottom bar) | Done can save without review, so the strip is the only place to see pages | Check on a phone first |
| 4 | Saved sheet: fade at the edge of the chip row | Polish, left out of the saved-sheet follow-up | Small and safe |
| 5 | Home: smaller scan card, no "Scan" badge | A test requires the badge; the owner tuned the card | Owner's call |
| 6 | Document page: one bar for all page actions | Crop moves one tap deeper | Check on a phone first |
| 7 | App lock: failure message and "Use screen lock" | Changes the unlock flow (security-sensitive; document first) | Its own careful task |
| 8 | Phone files: Move and Delete in the bottom bar | Cannot be undone for files outside the app | Only with a confirm box and no Undo |
| 9 | File sheet: "Share as images" | Extra; exists inside Share | Small and safe |
| 10 | Bin: "Empty bin" beside "Restore all" | Extra; deletes for ever, needs a confirm box | Small, with a confirm question |
| 11 | Tools tab: "Most used" as one small row | Deliberate feature with its own tests | Owner's call |
| 12 | File picker: first-page pictures | Decode cost on long lists | Needs a speed check on a phone |
| 13 | Result card: page 1 preview, one "Saved in" line | The blank preview may be a test artefact | Check on a phone first |
| 14 | Tool pages: one rule for ✕ and ← | `ToolPage` cannot tell whether there are unsaved edits | Needs each tool to report its edits |
| 15 | Organise: use the shared `SelectionMark` | `OrganizerSaveBarLayoutTest` asserts its own 20 dp pill | No visible change |

To revive one: read its entry in the audit file, build it with a layout test, and remove its row here.
