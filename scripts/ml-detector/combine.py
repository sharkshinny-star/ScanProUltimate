#!/usr/bin/env python3
"""Prototype of the Phase 2 rule (docs/ml/ML_DETECTION_PLAN.md): the model decides whether a document is in view and roughly
where; when the classical detector's outline agrees with it, the classical (sharper) corners are used.

    python3 combine.py --model pred_int8.jsonl --classical classical.jsonl --out combined.jsonl
    python3 score.py --labels test/labels.jsonl --pred combined.jsonl --pred2 pred_int8.jsonl

The classical outlines here come from a search of the whole frame; in the app the classical search would run inside the
model's page region, so this is a lower bound of what the combination gives.
"""
import argparse

from labels import read_jsonl, write_jsonl
from score import iou


def combine(model_rows, classical_rows, min_iou):
    classical = {r["file"]: r for r in classical_rows}
    out, used = [], 0
    for m in model_rows:
        row = dict(m)
        c = classical.get(m["file"])
        if m.get("corners") and c and c.get("corners") and iou(m["corners"], c["corners"]) >= min_iou:
            row["corners"] = c["corners"]
            row["source"] = "classical"
            used += 1
        else:
            row["source"] = "model"
        out.append(row)
    return out, used


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--model", required=True, help="predictions of the trained model (predict.py)")
    ap.add_argument("--classical", required=True, help="predictions of the classical detector (scan-bench images=)")
    ap.add_argument("--out", required=True)
    ap.add_argument("--iou", type=float, default=0.7, help="minimum overlap for the two outlines to count as agreeing")
    args = ap.parse_args()
    rows, used = combine(read_jsonl(args.model), read_jsonl(args.classical), args.iou)
    write_jsonl(args.out, rows)
    print(f"{len(rows)} images; classical corners used on {used} -> {args.out}")


if __name__ == "__main__":
    main()
