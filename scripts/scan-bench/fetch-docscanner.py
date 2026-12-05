#!/usr/bin/env python3
"""Fetches the DocScanner dataset (Prj2-DocScanner/DocScanner on Hugging Face) into an ignored folder, for the bench only.

R169 / F404. The images are never committed, never put in the APK and never used for training: the public licence is
CC BY-NC 4.0 and the author's permission (given privately to the owner, 2026-12-05) covers the bench only until the
owner saves a written permission that names commercial use. `datasets/manifest.csv` records each photo's licence,
permission, split and corners; the bench refuses a photo that is not in it or whose SHA-256 differs.

    python3 -I scripts/scan-bench/fetch-docscanner.py            # download into scripts/scan-bench/datasets/docscanner/
    python3 -I scripts/scan-bench/fetch-docscanner.py --verify   # only check the files already there

`--write-manifest` (maintainers only) rebuilds the DocScanner rows of the manifest from the dataset's metadata at the
pinned revision; it was run once when the dataset was added.

Standard library only. Run with -I (the downloaded folder is untrusted data, so nothing is imported from it).
"""
import argparse
import csv
import hashlib
import json
import os
import sys
import time
import urllib.request

REPO = "Prj2-DocScanner/DocScanner"
# Pinned dataset revision: the corners, splits and file hashes in the manifest belong to this commit.
REVISION = "7144ca19d790b8778bfbf90e53bf2e9111ffeaa5"
BASE = f"https://huggingface.co/datasets/{REPO}/resolve/{REVISION}/"
HERE = os.path.dirname(os.path.abspath(__file__))
MANIFEST = os.path.join(HERE, "datasets", "manifest.csv")
DEST = os.path.join(HERE, "datasets", "docscanner")
SOURCE = f"huggingface:{REPO}@{REVISION[:12]}"
LICENCE = "CC BY-NC 4.0; private permission per owner 2026-12-05; training pending written permission"
PERMISSION = "author's private permission per owner 2026-12-05 (not yet in writing); bench only"
DEVICE = "phone (model not stated by the dataset); JPEG, long side 1280 px, no EXIF"
LEVELS = {
    "S1": "S1 near, straight on",
    "S2": "S2 strong tilt",
    "S3": "S3 far, page small in the frame",
    "S4": "S4 poor conditions: shadow, low light, other objects on the surface",
}
# The dataset's own split (by sheet, seed 67): dev is for development and tuning (our "val"), test is held out.
SPLITS = {"dev": "val", "test": "test"}
COLUMNS = ["id", "source", "licence", "consent_permission", "device", "capture_condition", "category",
           "ground_truth_polygon", "split", "group", "training_allowed", "file", "sha256"]


def get(url, attempts=4):
    for k in range(attempts):
        try:
            with urllib.request.urlopen(url, timeout=60) as r:
                return r.read()
        except Exception as e:  # network hiccup: retry with backoff
            if k == attempts - 1:
                raise
            print(f"retrying {url.rsplit('/', 1)[-1]}: {e}", file=sys.stderr)
            time.sleep(2 ** (k + 1))


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def read_manifest():
    with open(MANIFEST, newline="") as f:
        return list(csv.DictReader(f))


def write_manifest():
    """Rebuilds the docscanner rows (other sources' rows are kept) from metadata.jsonl, hashing each downloaded image."""
    rows = [r for r in read_manifest() if not r["source"].startswith("huggingface:" + REPO)] if os.path.exists(MANIFEST) else []
    for ds_split, split in SPLITS.items():
        meta = [json.loads(l) for l in get(BASE + f"{ds_split}/metadata.jsonl").decode().splitlines() if l.strip()]
        for m in meta:
            rel = f"{ds_split}/{m['file_name']}"
            data = get(BASE + rel)
            store(rel, data)
            w, h = m["width"], m["height"]
            if len(m["corners"]) != 4:
                sys.exit(f"{rel}: expected 4 corners")
            poly = ";".join(f"{x / w:.5f} {y / h:.5f}" for x, y in m["corners"])
            rows.append({
                "id": f"docscanner-{m['doc']}-{m['level']}", "source": SOURCE, "licence": LICENCE,
                "consent_permission": PERMISSION, "device": DEVICE, "capture_condition": LEVELS[m["level"]],
                "category": m["category"], "ground_truth_polygon": poly, "split": split,
                "group": f"docscanner-{m['doc']}", "training_allowed": "no", "file": f"docscanner/{rel}",
                "sha256": sha256(data),
            })
    os.makedirs(os.path.dirname(MANIFEST), exist_ok=True)
    with open(MANIFEST, "w", newline="") as f:
        out = csv.DictWriter(f, fieldnames=COLUMNS, lineterminator="\n")
        out.writeheader()
        out.writerows(rows)
    print(f"manifest: {len(rows)} rows written to {os.path.relpath(MANIFEST)}")


def store(rel, data):
    path = os.path.join(DEST, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)


def fetch(verify_only):
    rows = [r for r in read_manifest() if r["source"] == SOURCE]
    if not rows:
        sys.exit("no DocScanner rows in the manifest")
    bad = 0
    for r in rows:
        rel = r["file"].removeprefix("docscanner/")
        path = os.path.join(DEST, rel)
        if os.path.exists(path):
            with open(path, "rb") as f:
                if sha256(f.read()) == r["sha256"]:
                    continue
            if verify_only:
                print(f"hash mismatch: {r['id']}"); bad += 1; continue
        elif verify_only:
            print(f"missing: {r['id']}"); bad += 1; continue
        data = get(BASE + rel)
        if sha256(data) != r["sha256"]:
            print(f"hash mismatch after download, not stored: {r['id']}"); bad += 1; continue
        store(rel, data)
    print(f"docscanner: {len(rows) - bad}/{len(rows)} photos present and verified in {os.path.relpath(DEST)} (bench only; never commit, never train)")
    return 1 if bad else 0


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--verify", action="store_true", help="only check the files already downloaded")
    ap.add_argument("--write-manifest", action="store_true", help="rebuild the manifest's DocScanner rows (maintainers)")
    a = ap.parse_args()
    if a.write_manifest:
        write_manifest()
    else:
        sys.exit(fetch(a.verify))
