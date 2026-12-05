"""Label format shared by the generator, the trainer, the scorer and real-photo imports.

One JSON object per line (JSONL) in ``labels.jsonl`` next to the images:

    {"file": "000123.jpg", "cls": "page", "corners": [[x, y], [x, y], [x, y], [x, y]],
     "spine": [[x, y], [x, y]] or null, "w": 1280, "h": 960, "time": 1796464800.0}

- ``cls`` is one of CLASSES. ``none`` has ``corners: null``.
- Corners are in pixels of the stored image, in canonical order (see ``canonical_order``), so a label does not depend
  on how the person marking it went round the page.
- ``spine`` is the book's split line (top end first), only for ``book``.
- ``time`` (optional) is the photo's EXIF capture time in seconds since 1970, or null; real photos get it from
  import_labelstudio.py and every split (``assign_parts``) keeps shots taken close together in the same part.

Predictions use the same format plus an optional ``"score"`` (presence confidence) and ``"ms"`` (time per frame).
"""
import json
import math

import numpy as np

CLASSES = ["none", "page", "book", "id_card"]


def canonical_order(corners):
    """Clockwise order (image coordinates, y down), starting from the corner nearest the image's top-left.

    The app must use the same rule when it reads the model's corners (Phase 2).
    """
    cx = sum(p[0] for p in corners) / 4.0
    cy = sum(p[1] for p in corners) / 4.0
    # atan2 with y down: increasing angle is clockwise on screen.
    ring = sorted(corners, key=lambda p: math.atan2(p[1] - cy, p[0] - cx))
    start = min(range(4), key=lambda i: ring[i][0] + ring[i][1])
    return [list(map(float, ring[(start + i) % 4])) for i in range(4)]


def spine_order(spine):
    """Top end first."""
    a, b = spine
    return [list(map(float, a)), list(map(float, b))] if a[1] <= b[1] else [list(map(float, b)), list(map(float, a))]


def read_jsonl(path):
    with open(path, encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]


def write_jsonl(path, rows):
    with open(path, "w", encoding="utf-8") as f:
        for row in rows:
            f.write(json.dumps(row, separators=(",", ":")) + "\n")


def time_groups(rows, gap):
    """Lists of row indexes: photos whose capture times chain with gaps of at most `gap` seconds share a group.
    A photo without a time is a group of one."""
    timed = sorted((i for i, r in enumerate(rows) if r.get("time") is not None), key=lambda i: rows[i]["time"])
    groups, cur = [], []
    for i in timed:
        if cur and rows[i]["time"] - rows[cur[-1]]["time"] > gap:
            groups.append(cur)
            cur = []
        cur.append(i)
    if cur:
        groups.append(cur)
    return groups + [[i] for i, r in enumerate(rows) if r.get("time") is None]


def assign_parts(rows, test, val, seed, gap):
    """Whole time groups go to one part. Returns {"test": [idx], "val": [...], "train": [...]}."""
    groups = time_groups(rows, gap)
    order = np.random.default_rng(seed).permutation(len(groups))
    want = {"test": int(len(rows) * test), "val": int(len(rows) * val)}
    parts = {"test": [], "val": [], "train": []}
    for g in order:
        for name in ("test", "val"):
            if len(parts[name]) < want[name]:
                parts[name] += groups[g]
                break
        else:
            parts["train"] += groups[g]
    return parts
