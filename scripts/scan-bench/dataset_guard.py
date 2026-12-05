#!/usr/bin/env python3
"""R169 / F404 training-side leak guard (the bench side is `gradle -q run --args="dataset check train=<folder>"`).

Refuses a training folder that holds any image the manifest (scan-bench/datasets/manifest.csv) puts in `val` or `test`,
or whose licence does not allow training (every DocScanner photo, until written permission). Matched by SHA-256, so a
renamed copy is caught. Standard library only.

    python3 -I scripts/scan-bench/dataset_guard.py /path/to/training/photos
"""
import csv
import hashlib
import os
import sys

MANIFEST = os.path.join(os.path.dirname(os.path.abspath(__file__)), "datasets", "manifest.csv")
IMAGE_EXT = (".jpg", ".jpeg", ".png", ".webp", ".bmp", ".heic")


def leaks(folder, manifest=MANIFEST):
    with open(manifest, newline="") as f:
        rows = {r["sha256"].lower(): r for r in csv.DictReader(f)}
    found = []
    for root, _, files in os.walk(folder):
        for name in sorted(files):
            if not name.lower().endswith(IMAGE_EXT):
                continue
            with open(os.path.join(root, name), "rb") as fh:
                r = rows.get(hashlib.sha256(fh.read()).hexdigest())
            if r is None:
                continue
            if r["split"] in ("val", "test"):
                found.append(f"{name} is {r['split']} image {r['id']}")
            elif r["training_allowed"].lower() != "yes":
                found.append(f"{name} is {r['id']}, whose licence does not allow training")
    return found


def require_clean(folder):
    bad = leaks(folder)
    for b in bad:
        print("REFUSED:", b, file=sys.stderr)
    if bad:
        sys.exit(f"dataset guard: {len(bad)} image(s) in {folder} must not be trained on (see datasets/manifest.csv)")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    require_clean(sys.argv[1])
    print("dataset guard: no val, test or no-training images in", sys.argv[1])
