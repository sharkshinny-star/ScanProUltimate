#!/usr/bin/env python3
"""Check relative Markdown links and document file references. Standard library only, offline.

  python3 -I scripts/ci/check-doc-links.py --baseline scripts/ci/doc-links-baseline.txt   # the normal run: fails only on new problems
  python3 -I scripts/ci/check-doc-links.py                  # no baseline: every problem counts
  python3 -I scripts/ci/check-doc-links.py --baseline FILE  # only fail on problems not listed in FILE (lines "source -> target")
  python3 -I scripts/ci/check-doc-links.py --list           # print every problem as "source -> target" (to make a baseline)
  python3 -I scripts/ci/check-doc-links.py --include-archive  # also check docs/archive (historical, skipped by default)

Skipped: docs/archive (historical), .agents/ (vendored third-party skills), and research_notes/ and reports/ (deep-research output,
whose titles have spaces and whose notes cite bench files relative to scripts/scan-bench).
Checked sources: tracked *.md and *.txt, plus scripts and config that name documents (*.sh, *.py, *.kts, *.yml, *.toml).
Two kinds of reference are checked:
  1. Markdown links `[text](relative/path.md#anchor)`: the target must exist (relative to the file; http(s), mailto and
     pure #anchors are ignored).
  2. File references to documents: a token ending in .md or .txt (for example `docs/agents/AGENT_COORDINATION.md`, or a
     bare `AUDIT_FINDINGS.md`) must resolve relative to the file's own folder or to the repository root. Tokens that contain
     wildcards, placeholders (<, >, {, $, *), a URL, or an absolute path are skipped. A .txt name is checked only if a tracked file has that name
     (other .txt names are generated outputs). Sources under results/ are data and skipped (so are this script and its baseline). Kotlin sources are not scanned.
Exit 0 = no new problems, 1 = problems, 2 = usage error.
"""
import os, re, subprocess, sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SOURCE_EXT = (".md", ".txt", ".sh", ".py", ".kts", ".yml", ".yaml", ".toml")
LINK = re.compile(r"\[[^\]\n]*\]\(([^)\s]+)(?:\s+\"[^\"]*\")?\)")
LINK_TEXT = re.compile(r"\[[^\]\n]*\](\()")
REF = re.compile(r"(?<![\w./@-])((?:[\w.-]+/)*[\w.-]+\.(?:md|txt))(?![\w/-])")
SELF = {"scripts/ci/check-doc-links.py", "scripts/ci/doc-links-baseline.txt"}
SKIP_CHARS = set("<>{}$*|\\")


def tracked():
    out = subprocess.run(["git", "ls-files", "-z"], cwd=ROOT, capture_output=True, check=True).stdout
    return [p for p in out.decode().split("\0") if p]


def exists(src, target, files, dirs):
    target = target.split("#", 1)[0].split("?", 1)[0]
    if not target:
        return True
    cands = [os.path.normpath(os.path.join(os.path.dirname(src), target)), os.path.normpath(target)]
    return any(c in files or c in dirs or c.rstrip("/") in dirs for c in cands)


def main(argv):
    baseline, show_list, archive = None, False, False
    i = 0
    while i < len(argv):
        a = argv[i]
        if a == "--baseline" and i + 1 < len(argv):
            baseline = argv[i + 1]; i += 1
        elif a == "--list":
            show_list = True
        elif a == "--include-archive":
            archive = True
        else:
            print(__doc__); return 2
        i += 1
    paths = tracked()
    files = set(paths)
    dirs = set()
    for p in paths:
        d = os.path.dirname(p)
        while d:
            dirs.add(d); d = os.path.dirname(d)
    names = {os.path.basename(p) for p in paths}
    problems = set()
    for p in paths:
        if not p.endswith(SOURCE_EXT) or (not archive and p.startswith("docs/archive/")) or p.startswith(".agents/") or p.startswith(("research_notes/", "reports/")) or p in SELF or "/results/" in p:
            continue
        try:
            text = open(os.path.join(ROOT, p), encoding="utf-8", errors="replace").read()
        except OSError:
            continue
        is_md = p.endswith(".md")
        if is_md:
            for m in LINK.finditer(text):
                t = m.group(1)
                if re.match(r"^(?:[a-z][a-z0-9+.-]*:|#|/)", t, re.I) or SKIP_CHARS & set(t):
                    continue
                if not exists(p, t, files, dirs):
                    problems.add(f"{p} -> {t}")
        scan = LINK_TEXT.sub(r"\1", text) if is_md else text  # link text is a label, not a reference
        for m in REF.finditer(scan):
            t = m.group(1)
            if SKIP_CHARS & set(t) or t.startswith("/") or "://" in t or t.endswith((".d.md", ".d.txt")):
                continue
            if t.endswith(".txt") and os.path.basename(t) not in names:
                continue  # generated output or a data file, not a tracked document
            if not exists(p, t, files, dirs):
                problems.add(f"{p} -> {t}")
    known = set()
    if baseline:
        with open(baseline, encoding="utf-8") as f:
            known = {l.strip() for l in f if l.strip() and not l.startswith("#")}
    new = sorted(problems - known)
    if show_list:
        print("\n".join(sorted(problems)))
        return 0
    for line in new:
        print("BROKEN", line)
    print(f"check-doc-links: {len(problems)} problem(s), {len(new)} not in baseline, {len(paths)} tracked files scanned")
    return 1 if new else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
