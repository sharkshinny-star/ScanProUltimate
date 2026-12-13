#!/usr/bin/env python3
"""Local hygiene check for the clean-room release check (R173). Standard library only.

  python3 -I scripts/ci/hygiene-check.py            # secret scan of git-tracked files (offline)
  python3 -I scripts/ci/hygiene-check.py --osv      # also ask osv.dev about the dependencies in gradle/libs.versions.toml
  python3 -I scripts/ci/hygiene-check.py selftest   # check the secret patterns on built-in samples

Exit 0 = nothing found, 1 = findings, 2 = the OSV lookup failed (network). Prints a short Markdown report.
Secret scan: private key blocks, AWS and Google API keys, GitHub and Slack tokens, `password = "..."` style
assignments in tracked source files. Test fixtures can be allowed with the text `hygiene-allow` on the same line.
The OSV check sends only Maven group:artifact and version (no user data) and is optional; BOM-managed libraries
without their own version are skipped and listed. This is not detekt: Kotlin static analysis is still open in R173.
"""
import json, re, subprocess, sys, urllib.request

PATTERNS = {
    "private key block": re.compile(r"-----BEGIN (?:RSA |EC |DSA |OPENSSH |PGP )?PRIVATE KEY-----"),
    "AWS access key": re.compile(r"\bAKIA[0-9A-Z]{16}\b"),
    "Google API key": re.compile(r"\bAIza[0-9A-Za-z_\-]{35}\b"),
    "GitHub token": re.compile(r"\b(?:ghp|gho|ghu|ghs|ghr)_[0-9A-Za-z]{36,}\b|\bgithub_pat_[0-9A-Za-z_]{40,}\b"),
    "Slack token": re.compile(r"\bxox[abprs]-[0-9A-Za-z-]{10,}\b"),
    "password assignment": re.compile(r"(?i)\b(?:storePassword|keyPassword|password|passwd|secret|api[_-]?key)\b\s*[=:]\s*[\"'][^\"'\s$]{8,}[\"']"),
}
SKIP_SUFFIX = (".png", ".jpg", ".jpeg", ".webp", ".pdf", ".jks", ".so", ".tflite", ".scanpro", ".ttf", ".otf", ".zip", ".jar", ".aar", ".bin", ".ncnn")

def scan_text(name, text):
    out = []
    for n, line in enumerate(text.splitlines(), 1):
        if "hygiene-allow" in line:
            continue
        for label, rx in PATTERNS.items():
            if rx.search(line):
                out.append((name, n, label))
    return out

def secret_scan():
    files = subprocess.run(["git", "ls-files"], capture_output=True, text=True, check=True).stdout.splitlines()
    found = []
    for f in files:
        if f.lower().endswith(SKIP_SUFFIX) or f.startswith("docs/archive/"):
            continue
        try:
            data = open(f, "rb").read(2_000_000)
        except OSError:
            continue
        if b"\0" in data:
            continue
        found += scan_text(f, data.decode("utf-8", "replace"))
    return len(files), found

def catalogue():
    t = open("gradle/libs.versions.toml", encoding="utf-8").read()
    versions = dict(re.findall(r'^([A-Za-z0-9_.\-]+)\s*=\s*"([^"]+)"', t.split("[libraries]")[0], re.M))
    libs, skipped = [], []
    for line in t.split("[libraries]")[1].split("[plugins]")[0].splitlines():
        m = re.search(r'group\s*=\s*"([^"]+)".*?name\s*=\s*"([^"]+)"', line) or re.search(r'module\s*=\s*"([^":]+):([^"]+)"', line)
        if not m:
            continue
        v = re.search(r'version\.ref\s*=\s*"([^"]+)"', line)
        lit = re.search(r'version\s*=\s*"([^"]+)"', line)
        ver = versions.get(v.group(1)) if v else (lit.group(1) if lit else None)
        (libs if ver else skipped).append((m.group(1), m.group(2), ver) if ver else f"{m.group(1)}:{m.group(2)}")
    return libs, skipped

def osv(libs):
    queries = [{"package": {"ecosystem": "Maven", "name": f"{g}:{a}"}, "version": v} for g, a, v in libs]
    req = urllib.request.Request("https://api.osv.dev/v1/querybatch", json.dumps({"queries": queries}).encode(), {"Content-Type": "application/json"})
    res = json.load(urllib.request.urlopen(req, timeout=60))["results"]
    return [(f"{g}:{a}", v, [x["id"] for x in r.get("vulns", [])]) for (g, a, v), r in zip(libs, res) if r.get("vulns")]

def selftest():
    fake = "AKIA" + "A" * 16
    assert scan_text("x", f'k = "{fake}"'), "aws"
    assert scan_text("x", 'storePassword = "hunter2hunter2"'), "password"
    assert not scan_text("x", 'storePassword = "hunter2hunter2" // hygiene-allow'), "allow"
    assert not scan_text("x", 'val password = props["pw"]'), "no literal"
    assert scan_text("x", "-----BEGIN " + "PRIVATE KEY-----"), "key"
    print("SELFTEST OK")

def main():
    if "selftest" in sys.argv:
        return selftest()
    n, found = secret_scan()
    print(f"## Hygiene check\n\n### Secret scan ({n} tracked files)\n")
    print("\n".join(f"- {f}:{l}: {w}" for f, l, w in found) if found else "No findings.")
    code = 1 if found else 0
    if "--osv" in sys.argv:
        libs, skipped = catalogue()
        print(f"\n### OSV ({len(libs)} libraries with a version; {len(skipped)} without one skipped, e.g. BOM-managed)\n")
        try:
            hits = osv(libs)
        except Exception as e:
            print(f"OSV lookup failed: {e}")
            return 2
        print("\n".join(f"- {n} {v}: {', '.join(ids)}" for n, v, ids in hits) if hits else "No known vulnerabilities reported.")
        code = code or (1 if hits else 0)
    return code

sys.exit(main())
