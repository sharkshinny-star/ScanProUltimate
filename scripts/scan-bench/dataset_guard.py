#!/usr/bin/env python3
"""R169 / F404 training-side leak guard (the bench side is `gradle -q run --args="dataset check train=<folder>"`).

Refuses a training folder that holds any image the manifest (scan-bench/datasets/manifest.csv) puts in `val`, `test` or
`owner-test` (the owner's own photos, held out even though training is allowed),
or whose licence does not allow training (every DocScanner photo, until written permission). Matched by SHA-256, so a
renamed copy is caught. Standard library only.

    python3 -I scripts/scan-bench/dataset_guard.py /path/to/training/photos

T95 experiment override (owner-approved training experiment, 2026-12-05): `experiment_docscanner=True` (the
`--experiment-docscanner` flag of train_seg.py finetune and docscanner_experiment.py) is the only way a DocScanner `val`
row, which the manifest keeps at training_allowed=no, can be read for training. Every image it lets through is printed
and appended to the log file the caller names. It never lets a `test` image through, nor any other source's row.
The manifest itself is not changed.
"""
import csv
import hashlib
import os
import sys

MANIFEST = os.path.join(os.path.dirname(os.path.abspath(__file__)), "datasets", "manifest.csv")
IMAGE_EXT = (".jpg", ".jpeg", ".png", ".webp", ".bmp", ".heic")


DOCSCANNER = "huggingface:Prj2-DocScanner/DocScanner"


def experiment_allows(r):
    """The T95 override: a DocScanner dev (`val`) photo only. Test rows and every other source stay refused."""
    return r["source"].startswith(DOCSCANNER) and r["split"] == "val"


def leaks(folder, manifest=MANIFEST, experiment_docscanner=False, allowed=None):
    """Images in `folder` that must not be trained on. With `experiment_docscanner`, DocScanner val photos are not
    counted as leaks but their ids are added to `allowed` (a list), so the caller can log them."""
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
            if experiment_docscanner and experiment_allows(r):
                if allowed is not None:
                    allowed.append(r["id"])
                continue
            if r["split"] in ("val", "test", "owner-test"):
                found.append(f"{name} is {r['split']} image {r['id']}")
            elif r["training_allowed"].lower() != "yes":
                found.append(f"{name} is {r['id']}, whose licence does not allow training")
    return found


def require_clean(folder, experiment_docscanner=False, log_file=None):
    allowed = []
    bad = leaks(folder, experiment_docscanner=experiment_docscanner, allowed=allowed)
    for b in bad:
        print("REFUSED:", b, file=sys.stderr)
    if bad:
        sys.exit(f"dataset guard: {len(bad)} image(s) in {folder} must not be trained on (see datasets/manifest.csv)")
    if allowed:
        import datetime
        stamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        msg = (f"{stamp} EXPERIMENT OVERRIDE (--experiment-docscanner, T95): {len(allowed)} DocScanner val photo(s) in "
               f"{folder} read for training although the manifest says training_allowed=no: {' '.join(sorted(allowed))}")
        print(msg, file=sys.stderr)
        if log_file:
            with open(log_file, "a") as fh:
                fh.write(msg + "\n")
    return allowed


def selftest():
    """The override lets DocScanner val rows through, and nothing else (test rows, other sources, other splits)."""
    base = {"source": DOCSCANNER + "@x", "split": "val", "training_allowed": "no"}
    assert experiment_allows(base)
    assert not experiment_allows({**base, "split": "test"})
    assert not experiment_allows({**base, "split": "train"})
    assert not experiment_allows({**base, "source": "owner:phone"})
    import tempfile
    with open(MANIFEST, newline="") as f:
        rows = list(csv.DictReader(f))
    test_row = next(r for r in rows if r["split"] == "test")
    val_row = next(r for r in rows if r["split"] == "val")
    root = os.path.join(os.path.dirname(MANIFEST))
    with tempfile.TemporaryDirectory() as d:
        for r in (test_row, val_row):
            src = os.path.join(root, r["file"])
            if not os.path.isfile(src):
                print("selftest: images not downloaded; checked the rule only")
                return
            with open(src, "rb") as a, open(os.path.join(d, r["id"] + ".jpg"), "wb") as b:
                b.write(a.read())
        assert len(leaks(d)) == 2, "without the override both are refused"
        got = []
        bad = leaks(d, experiment_docscanner=True, allowed=got)
        assert len(bad) == 1 and "test" in bad[0], "the override still refuses the test image"
        assert got == [val_row["id"]], "the override lets the val image through and reports it"
    print("dataset guard selftest: ok (override admits DocScanner val only; test always refused)")


if __name__ == "__main__":
    if sys.argv[1:] == ["selftest"]:
        selftest()
        sys.exit(0)
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    require_clean(sys.argv[1])
    print("dataset guard: no val, test or no-training images in", sys.argv[1])
