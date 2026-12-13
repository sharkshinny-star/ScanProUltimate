#!/usr/bin/env python3
"""T95: DocScanner training experiment (owner-approved experiment, 2026-12-05; not for shipping).

Builds the training folders for fine-tuning the page finder (`train_seg.py finetune`) on the DocScanner dev (`val`)
split, and pools the bench's per-photo results of a 5-fold cross-validation into one table.

The manifest (`scripts/scan-bench/datasets/manifest.csv`) keeps every DocScanner row at training_allowed=no and this
script does not change it. Reading those rows for training needs `--experiment-docscanner`; every run that uses it is
logged (`<out>/experiment_override.log`, and again by dataset_guard inside `train_seg.py finetune`). The `test` split is
never read here: its rows are skipped before any file is opened, and dataset_guard refuses a test image in any
training folder even with the override.

    python3 docscanner_experiment.py folds --experiment-docscanner --out /outside/git/t95/folds
    # per fold k: train_seg.py finetune --experiment-docscanner --photos <out>/fold<k>/train ...
    # then:      scan-bench docscanner split=val ids=<out>/fold<k>/eval_ids.txt model=<fold k tflite> out=<file k>
    python3 docscanner_experiment.py pool --out results.txt fold0.txt ... fold4.txt

Folds: the 28 dev sheets (a sheet's four photos S1-S4 always stay together), sorted by category then id and dealt
round-robin into 5 folds, so each fold holds every category. Images are copied outside the repository only.
"""
import argparse
import csv
import datetime
import os
import shutil
import statistics
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
BENCH = os.path.join(HERE, "..", "scan-bench")
MANIFEST = os.path.join(BENCH, "datasets", "manifest.csv")
DOCSCANNER = "huggingface:Prj2-DocScanner/DocScanner"
FOLDS = 5


def dev_rows():
    """DocScanner val rows only. Test rows are dropped here, before any image path is built."""
    with open(MANIFEST, newline="") as f:
        rows = [r for r in csv.DictReader(f) if r["source"].startswith(DOCSCANNER)]
    return [r for r in rows if r["split"] == "val"]


def fold_of_groups(rows):
    groups = sorted({(r["category"], r["group"]) for r in rows})
    return {g: i % FOLDS for i, (_, g) in enumerate(groups)}


def write_set(rows, folder):
    import json
    os.makedirs(folder, exist_ok=True)
    photos = []
    for r in rows:
        src = os.path.join(BENCH, "datasets", r["file"])
        name = r["id"] + os.path.splitext(r["file"])[1]
        shutil.copyfile(src, os.path.join(folder, name))
        corners = [[float(v) for v in pt.split()] for pt in r["ground_truth_polygon"].split(";")]
        photos.append({"file": name, "corners": corners, "scene": "document"})
    with open(os.path.join(folder, "labels.json"), "w") as f:
        json.dump({"photos": photos}, f)


def cmd_folds(a):
    if not a.experiment_docscanner:
        sys.exit("refused: DocScanner rows are training_allowed=no; only the T95 experiment may read them "
                 "(--experiment-docscanner)")
    out = os.path.abspath(a.out)
    repo = os.path.abspath(os.path.join(HERE, "..", ".."))
    if out == repo or out.startswith(repo + os.sep):
        sys.exit(f"refused: {out} is inside the repository; experiment data stays outside git")
    rows = dev_rows()
    fold = fold_of_groups(rows)
    os.makedirs(out, exist_ok=True)
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    with open(os.path.join(out, "experiment_override.log"), "a") as fh:
        fh.write(f"{stamp} EXPERIMENT OVERRIDE (--experiment-docscanner, T95): {len(rows)} DocScanner val photos copied "
                 f"to {out} for training; manifest unchanged (training_allowed=no); test split not read\n")
    for k in range(FOLDS):
        train = [r for r in rows if fold[r["group"]] != k]
        held = [r for r in rows if fold[r["group"]] == k]
        write_set(train, os.path.join(out, f"fold{k}", "train"))
        with open(os.path.join(out, f"fold{k}", "eval_ids.txt"), "w") as f:
            f.write("\n".join(r["id"] for r in held) + "\n")
        cats = sorted({r["category"] for r in held})
        print(f"fold{k}: train {len(train)} photos, evaluate {len(held)} photos "
              f"({len({r['group'] for r in held})} sheets; {', '.join(cats)})")
    write_set(rows, os.path.join(out, "all", "train"))
    print(f"all: train {len(rows)} photos (the final model, scored once on the test split)")


def cmd_pool(a):
    """Pools the per-photo lines of the fold runs (`id | found | err% | IoU | ms`) into the DocScanner table."""
    meta = {r["id"]: r for r in dev_rows()}
    res = {}
    for path in a.files:
        on = False
        for line in open(path):
            if line.startswith("per photo:"):
                on = True
                continue
            if on:
                parts = [p.strip() for p in line.split("|")]
                if len(parts) < 5 or parts[0] not in meta:
                    if not line.strip():
                        on = False
                    continue
                if parts[0] in res:
                    sys.exit(f"{parts[0]} appears in two fold results")
                res[parts[0]] = (parts[1] == "true", None if parts[2] == "-" else float(parts[2]), float(parts[3]))
    missing = sorted(set(meta) - set(res))
    if missing:
        sys.exit(f"{len(missing)} dev photos missing from the fold results, e.g. {missing[:3]}")
    lines = [a.title, "", "%-28s | %5s | %9s | %8s | %8s | %8s | %8s | %6s" % (
        "group", "n", "found", "err% med", "err% mean", "<2% err", "IoU all", "IoU>.9")]

    def line(name, ids):
        rs = [res[i] for i in ids]
        errs = [e for f, e, _ in rs if f]
        n = len(rs)
        lines.append("%-28s | %5d | %4d/%-4d | %8.2f | %8.2f | %4d/%-3d | %8.3f | %3d/%-3d" % (
            name, n, sum(f for f, _, _ in rs), n, statistics.median(errs) if errs else float("nan"),
            statistics.mean(errs) if errs else float("nan"), sum(e < 2.0 for e in errs), n,
            statistics.mean(o for _, _, o in rs), sum(o > 0.9 for _, _, o in rs), n))

    ids = sorted(res)
    line("all", ids)
    for c in sorted({meta[i]["category"] for i in ids}):
        line(f"category {c}", [i for i in ids if meta[i]["category"] == c])
    for lv in sorted({i.rsplit("-", 1)[1] for i in ids}):
        line(f"level {lv}", [i for i in ids if i.rsplit("-", 1)[1] == lv])
    text = "\n".join(lines) + "\n"
    print(text, end="")
    if a.out:
        with open(a.out, "w") as f:
            f.write(text)


def cmd_latency(a):
    """Desktop latency of one finder call in TensorFlow Lite (1 and 4 threads), plus the file's size and SHA-256."""
    import hashlib
    import time
    import numpy as np
    import tensorflow as tf
    data = open(a.model, "rb").read()
    print(f"{os.path.basename(a.model)}: {len(data):,} bytes, sha256 {hashlib.sha256(data).hexdigest()}")
    x = np.random.default_rng(0).uniform(-1, 1, (1, 96, 128, 4)).astype(np.float32)
    for threads in (1, 4):
        it = tf.lite.Interpreter(model_content=data, num_threads=threads)
        it.allocate_tensors()
        i = it.get_input_details()[0]["index"]
        for _ in range(20):
            it.set_tensor(i, x); it.invoke()
        ts = []
        for _ in range(a.runs):
            t = time.perf_counter(); it.set_tensor(i, x); it.invoke(); ts.append((time.perf_counter() - t) * 1e3)
        ts.sort()
        print(f"  TFLite {threads} thread(s): median {ts[len(ts) // 2]:.2f} ms, p95 {ts[int(len(ts) * 0.95)]:.2f} ms "
              f"({a.runs} runs; desktop CPU, not a phone)")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    p = sub.add_parser("folds"); p.add_argument("--out", required=True)
    p.add_argument("--experiment-docscanner", action="store_true")
    p = sub.add_parser("pool"); p.add_argument("files", nargs="+"); p.add_argument("--out")
    p.add_argument("--title", default="DocScanner val, 5-fold cross-validation (each photo scored by the model that did not see its sheet)")
    p = sub.add_parser("latency"); p.add_argument("--model", required=True); p.add_argument("--runs", type=int, default=300)
    a = ap.parse_args()
    {"folds": cmd_folds, "pool": cmd_pool, "latency": cmd_latency}[a.cmd](a)


if __name__ == "__main__":
    main()
