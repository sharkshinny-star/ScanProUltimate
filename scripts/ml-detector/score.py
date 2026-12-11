#!/usr/bin/env python3
"""Score predictions against hand-marked (or generated) labels with the targets of docs/ml/ML_DETECTION_PLAN.md section 2.

    python3 score.py --labels data/real_test/labels.jsonl --pred preds.jsonl [--pred2 classical.jsonl]

Measures (all per image):
  found        a document is labelled and an outline was reported
  false        no document is labelled but an outline was reported
  corner err   the largest of the four corner distances, in percent of the image's longer side, after matching the
               corners in the best rotation of the ring (so a different start corner is not an error)
  IoU          overlap of the labelled and the reported outline
  class        labelled class equals reported class (documents only)
  spine err    books only: the larger end distance of the split line, percent of the longer side
Exit code 1 when a target is missed, so the scorer can gate a release.
"""
import argparse
import sys

import numpy as np

from labels import CLASSES, read_jsonl

TARGETS = {"found": 0.98, "false": 0.02, "corner_median": 0.5, "corner_p95": 2.0, "iou_median": 0.98}


def _area(poly):
    return abs(_signed_area(poly))


def _signed_area(poly):
    x, y = poly[:, 0], poly[:, 1]
    return 0.5 * (np.dot(x, np.roll(y, -1)) - np.dot(y, np.roll(x, -1)))


def _clip(subject, clipper):
    """Sutherland-Hodgman: subject polygon clipped by a convex clipper (both counter- or clockwise)."""
    out = [tuple(p) for p in subject]
    sign = np.sign(_signed_area(clipper))
    for i in range(len(clipper)):
        a, b = clipper[i], clipper[(i + 1) % len(clipper)]
        inp, out = out, []
        if not inp:
            break

        def inside(p):
            return sign * ((b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0])) >= 0

        def cross(p, q):
            dx1, dy1 = q[0] - p[0], q[1] - p[1]
            dx2, dy2 = b[0] - a[0], b[1] - a[1]
            den = dx1 * dy2 - dy1 * dx2
            t = ((a[0] - p[0]) * dy2 - (a[1] - p[1]) * dx2) / den if den else 0
            return p[0] + t * dx1, p[1] + t * dy1

        s = inp[-1]
        for e in inp:
            if inside(e):
                if not inside(s):
                    out.append(cross(s, e))
                out.append(e)
            elif inside(s):
                out.append(cross(s, e))
            s = e
    return np.array(out) if len(out) >= 3 else None


def _convex(poly):
    n = len(poly)
    cross = [(poly[(i + 1) % n][0] - poly[i][0]) * (poly[(i + 2) % n][1] - poly[(i + 1) % n][1])
             - (poly[(i + 1) % n][1] - poly[i][1]) * (poly[(i + 2) % n][0] - poly[(i + 1) % n][0]) for i in range(n)]
    return all(c >= 0 for c in cross) or all(c <= 0 for c in cross)


def _iou_raster(a, b, scale=4.0):
    """IoU by filling both outlines on a grid (for outlines the clipper cannot handle: bent or self-crossing)."""
    import cv2
    allp = np.vstack([a, b])
    lo = allp.min(0)
    size = np.ceil((allp.max(0) - lo) * scale).astype(int) + 2
    ma, mb = (np.zeros(size[::-1], np.uint8) for _ in range(2))
    cv2.fillPoly(ma, [np.round((a - lo) * scale).astype(np.int32)], 1)
    cv2.fillPoly(mb, [np.round((b - lo) * scale).astype(np.int32)], 1)
    union = np.logical_or(ma, mb).sum()
    return float(np.logical_and(ma, mb).sum() / union) if union else 0.0


def iou(a, b):
    a, b = np.asarray(a, float), np.asarray(b, float)
    if not (_convex(a) and _convex(b)):
        return _iou_raster(a, b)
    inter = _clip(a, b)
    ia = _area(inter) if inter is not None else 0.0
    union = _area(a) + _area(b) - ia
    return ia / union if union > 0 else 0.0


def corner_error(truth, pred, side):
    t, p = np.asarray(truth, float), np.asarray(pred, float)
    best = min(np.linalg.norm(np.roll(p, s, axis=0)[::d] - t, axis=1).max()
               for s in range(4) for d in (1, -1))
    return 100.0 * best / side


def score(labels, preds, min_area=0.0):
    by = {p["file"]: p for p in preds}
    found = docs = false = empties = cls_ok = small = 0
    corner, ious, ious_all, spine, ms, missing = [], [], [], [], [], 0
    for lab in labels:
        p = by.get(lab["file"])
        if p is None:
            missing += 1
            continue
        if "ms" in p:
            ms.append(p["ms"])
        side = max(lab.get("w") or p.get("w") or 1, lab.get("h") or p.get("h") or 1)
        if lab["cls"] == "none":
            empties += 1
            false += bool(p.get("corners"))
            continue
        if min_area and _area(np.asarray(lab["corners"], float)) < min_area * (lab.get("w") or p.get("w") or 1) * (lab.get("h") or p.get("h") or 1):
            small += 1
            continue
        docs += 1
        if not p.get("corners"):
            ious_all.append(0.0)
            continue
        found += 1
        cls_ok += p.get("cls") == lab["cls"]
        corner.append(corner_error(lab["corners"], p["corners"], side))
        ious.append(iou(lab["corners"], p["corners"]))
        ious_all.append(ious[-1])
        if lab.get("spine") and p.get("spine"):
            t, q = np.asarray(lab["spine"]), np.asarray(p["spine"])
            spine.append(100 * min(np.linalg.norm(q - t, axis=1).max(), np.linalg.norm(q[::-1] - t, axis=1).max()) / side)
    pct = lambda v, q: float(np.percentile(v, q)) if v else float("nan")
    return {
        "images": len(labels) - missing, "missing": missing, "documents": docs, "empty": empties, "small": small,
        "found": found / docs if docs else float("nan"),
        "false": false / empties if empties else float("nan"),
        "corner_median": pct(corner, 50), "corner_p95": pct(corner, 95),
        "iou_median": pct(ious, 50), "iou_p05": pct(ious, 5), "iou_median_all": pct(ious_all, 50),
        "class": cls_ok / found if found else float("nan"),
        "spine_median": pct(spine, 50),
        "ms_median": pct(ms, 50),
    }


def worst(labels, preds, n):
    """The n photos to look at first: misses, outlines on empty desks, then the largest corner errors."""
    by = {p["file"]: p for p in preds}
    rows = []
    for lab in labels:
        p = by.get(lab["file"])
        if p is None:
            continue
        side = max(lab.get("w") or 1, lab.get("h") or 1)
        if lab["cls"] == "none":
            if p.get("corners"):
                rows.append((1000.0, lab["file"], f"outline on an empty scene ({p.get('cls')})"))
        elif not p.get("corners"):
            rows.append((900.0, lab["file"], f"{lab['cls']} missed"))
        else:
            e = corner_error(lab["corners"], p["corners"], side)
            note = f"{lab['cls']}: corner error {e:.1f} %" + ("" if p.get("cls") == lab["cls"] else f", called {p.get('cls')}")
            rows.append((e, lab["file"], note))
    rows.sort(key=lambda r: -r[0])
    for _, f, note in rows[:n]:
        print(f"  {f}: {note}")


def report(name, s):
    def ok(key, higher):
        v, t = s[key], TARGETS[key]
        if v != v:  # nan: nothing to measure (e.g. no empty scenes in this set), not a miss
            return "n/a"
        return "pass" if (v >= t if higher else v <= t) else "MISS"

    lines = [
        f"== {name}: {s['images']} images ({s['documents']} with a document, {s['empty']} without)"
        + (f", {s['missing']} not predicted" if s["missing"] else "")
        + (f"; {s['small']} documents under the minimum area left out" if s["small"] else ""),
        f"  found            {s['found'] * 100:6.1f} %   target >= 98 %   {ok('found', True)}",
        f"  false outlines   {s['false'] * 100:6.1f} %   target <= 2 %    {ok('false', False)}",
        f"  corner err med   {s['corner_median']:6.2f} %   target < 0.5 %   {ok('corner_median', False)}",
        f"  corner err p95   {s['corner_p95']:6.2f} %   target < 2 %     {ok('corner_p95', False)}",
        f"  IoU median       {s['iou_median']:6.3f}     target >= 0.98   {ok('iou_median', True)}",
        f"  IoU 5th pct      {s['iou_p05']:6.3f}",
        f"  IoU median, a miss counts 0 {s['iou_median_all']:6.3f}",
        f"  class correct    {s['class'] * 100:6.1f} %",
        f"  spine err med    {s['spine_median']:6.2f} %",
        f"  time median      {s['ms_median']:6.1f} ms (this computer, not a phone)",
    ]
    print("\n".join(lines))
    return all(w in ("pass", "n/a") for w in (ok("found", True), ok("false", False), ok("corner_median", False),
                                     ok("corner_p95", False), ok("iou_median", True)))


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--labels", required=True)
    ap.add_argument("--pred", required=True)
    ap.add_argument("--pred2", help="a second prediction file to compare (e.g. the classical detector)")
    ap.add_argument("--min-area", type=float, default=0.0,
                    help="leave out documents smaller than this share of the frame (the app's classical path "
                         "rejects outlines under 0.12 by design)")
    ap.add_argument("--by-class", action="store_true", help="also one line per document class")
    ap.add_argument("--worst", type=int, default=0, help="list the N photos to look at first")
    args = ap.parse_args()
    labels = read_jsonl(args.labels)
    runs = [(args.pred, read_jsonl(args.pred))] + ([(args.pred2, read_jsonl(args.pred2))] if args.pred2 else [])
    passed = None
    for name, preds in runs:
        ok = report(name, score(labels, preds, args.min_area))
        passed = ok if passed is None else passed
        if args.by_class:
            for c in CLASSES[1:]:
                s = score([l for l in labels if l["cls"] == c], preds, args.min_area)
                if s["documents"]:
                    print(f"  {c:8s} {s['documents']:4d}: found {s['found'] * 100:5.1f} %, corner err median "
                          f"{s['corner_median']:5.2f} % p95 {s['corner_p95']:6.2f} %, IoU median {s['iou_median']:.3f}")
        if args.worst:
            print(f"  worst {args.worst}:")
            worst(labels, preds, args.worst)
    sys.exit(0 if passed else 1)


if __name__ == "__main__":
    main()
