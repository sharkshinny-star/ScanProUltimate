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


def exif_time(path):
    """Capture time of a photo as seconds since 1970 (EXIF DateTimeOriginal, else DateTime), or None."""
    try:
        import datetime
        from PIL import Image
        ex = Image.open(path).getexif()
        raw = ex.get_ifd(0x8769).get(0x9003) or ex.get(0x0132)  # Exif IFD DateTimeOriginal, then DateTime
        if not raw:
            return None
        return datetime.datetime.strptime(str(raw).strip(), "%Y:%m:%d %H:%M:%S").replace(
            tzinfo=datetime.timezone.utc).timestamp()
    except Exception:
        return None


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


def photo_split(times, holdout, val, seed, gap=60.0):
    """Splits photos (their capture times, or None) for fine-tuning: {"held": [idx], "val": [...], "train": [...]}.

    Whole bursts go to one part. The largest burst always trains, so "train" is never empty and one long burst cannot
    swallow another part. A share above 0 gets at least one burst while there are bursts left ("held" first); with
    too few, "val" and then "held" come back empty and the caller has to say so.
    """
    rows = [{"time": t} for t in times]
    keep = max(time_groups(rows, gap), key=len, default=[])
    kept = set(keep)
    rest = [i for i in range(len(rows)) if i not in kept]

    def share(s):  # as a share of `rest`; the half keeps assign_parts' int() from cutting a whole photo off
        return (max(1, round(len(rows) * s)) + 0.5) / len(rest) if s > 0 and rest else 0.0

    parts = assign_parts([rows[i] for i in rest], share(holdout), share(val), seed, gap)
    return {"held": sorted(rest[i] for i in parts["test"]), "val": sorted(rest[i] for i in parts["val"]),
            "train": sorted(keep + [rest[i] for i in parts["train"]])}


def checkpoint_score(iou, clear):
    """Score that picks the best checkpoint: page IoU + half the share of empty frames left empty. A part the
    validation set cannot measure (NaN: no page, or no empty frame) counts as 0 instead of making the score NaN,
    which would never beat the best so far and leave no checkpoint saved."""
    return (0.0 if math.isnan(iou) else iou) + 0.5 * (0.0 if math.isnan(clear) else clear)
