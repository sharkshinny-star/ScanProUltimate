# Glossary

Plain-English definitions of ScanPro terms used in the project docs (`DOCS_INDEX.md`).

| Term | Meaning |
|---|---|
| **F / R / V IDs** | Stable IDs in `AUDIT_FINDINGS.md`: **F** = fixed item, **R** = open item or phone check, **V** = verified check. |
| **T / AS IDs** | **T** = coding task ID on `AGENT_COORDINATION.md`; **AS-1 to AS-9** = phone verification tasks in `docs/agents/ANDROID_STUDIO_TASKS.md`. |
| **Play build / Sideload build** | Play bundle uses `scanpro.allFilesAccess=false` and `:translate` as an on-demand module; sideload uses `-Pscanpro.sideload=true` for per-ABI APKs. |
| **Room schema 6** | The current local SQLite database version (`DocumentDatabase.kt`) storing documents, FTS text (`page_fts`), and `image_revision`. |
| **`scan-bench`** | Standalone desktop JVM benchmark in `scripts/scan-bench/` scoring page corner detection without needing a phone. |
| **EnhanceBench** | `scan-bench enhance` command scoring filter contrast, paper evenness, and ΔE colour error against originals. |
| **DocScanner val / test** | Benchmark sets in `scan-bench`: **val** (112 practice photos, gate ≥ 93) and **test** (48 held-out photos, report only). |
| **Working copy** | Temporary unlocked PDF written under `cache/tool_input/` for password-protected tools; deleted on result/close and never stores the password. |
| **Tool results (`ToolResultsStore`)** | User-made tool outputs kept under `files/tool_results/` until deleted by the user (never auto-swept like `cache/exports/`). |
| **S6 warning** | Known Edit PDF limit (`docs/security/THREAT_MODEL.md`): text inside nested form XObjects is covered by a white mask instead of removed from glyphs. |
