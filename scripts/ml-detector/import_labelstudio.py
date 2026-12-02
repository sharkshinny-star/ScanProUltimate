#!/usr/bin/env python3
"""Turn a Label Studio JSON export of real photos into labels.jsonl (ML_DETECTION_PLAN.md, Phase 0 step 2).

Label Studio runs on your own computer (``pip install label-studio && label-studio``); nothing leaves it. Use this
labelling setup (Settings > Labeling Interface > Code):

    <View>
      <Image name="img" value="$image" zoom="true" zoomControl="true"/>
      <PolygonLabels name="doc" toName="img" strokeWidth="2" pointSize="small">
        <Label value="page"/><Label value="book"/><Label value="id_card"/>
      </PolygonLabels>
      <KeyPointLabels name="spine" toName="img"><Label value="spine"/></KeyPointLabels>
      <Choices name="empty" toName="img"><Choice value="none"/></Choices>
    </View>

Per photo: one 4-point polygon round the document (a receipt is a "page"), two "spine" points at the ends of a book's
middle fold, or tick "none" when no document is in view. Then Export > JSON and run:

    python3 import_labelstudio.py --export export.json --images /path/to/photos --out data/real_all
    python3 import_labelstudio.py --split data/real_all --test 0.3 --val 0.1   # writes real_train/real_val/real_test

Photos are copied (not moved) and stored upright as JPEG. They stay private: never commit them; only the trained model goes into the app.
"""
import argparse
import json
import os
import shutil

import cv2
import numpy as np

from labels import CLASSES, canonical_order, read_jsonl, spine_order, write_jsonl


def convert(task, images):
    src = task.get("data", {}).get("image", "")
    name = os.path.basename(src.split("?d=")[-1])
    # Label Studio prefixes uploaded files with a random id: "1a2b3c4d-photo.jpg"
    path = os.path.join(images, name)
    if not os.path.exists(path) and "-" in name:
        path = os.path.join(images, name.split("-", 1)[1])
    anns = [a for a in task.get("annotations", []) if not a.get("was_cancelled")]
    if not anns:
        return None, f"{name}: not labelled"
    polys, spine, empty, w, h = [], [], False, None, None
    for r in anns[-1].get("result", []):
        w, h = r.get("original_width", w), r.get("original_height", h)
        v = r.get("value", {})
        if r.get("type") == "polygonlabels":
            polys.append((v["polygonlabels"][0], v["points"]))
        elif r.get("type") == "keypointlabels":
            spine.append((v["x"], v["y"]))
        elif r.get("type") == "choices" and "none" in v.get("choices", []):
            empty = True
    if not os.path.exists(path):
        return None, f"{name}: photo not found in {images}"
    if empty and not polys:
        return {"file": os.path.basename(path), "cls": "none", "corners": None, "spine": None, "w": w, "h": h,
                "src": path}, None
    if len(polys) != 1:
        return None, f"{name}: {len(polys)} outlines (need exactly one, or tick none)"
    label, pts = polys[0]
    if label not in CLASSES or len(pts) != 4:
        return None, f"{name}: outline '{label}' has {len(pts)} points (need 4)"
    corners = canonical_order([[x * w / 100, y * h / 100] for x, y in pts])
    sp = None
    if label == "book":
        if len(spine) != 2:
            return None, f"{name}: book needs two spine points, has {len(spine)}"
        sp = spine_order([[x * w / 100, y * h / 100] for x, y in spine])
    return {"file": os.path.basename(path), "cls": label, "corners": [[round(a, 2), round(b, 2)] for a, b in corners],
            "spine": sp, "w": w, "h": h, "src": path}, None


def split(folder, test, val, seed):
    rows = read_jsonl(os.path.join(folder, "labels.jsonl"))
    order = np.random.default_rng(seed).permutation(len(rows))
    n_test, n_val = int(len(rows) * test), int(len(rows) * val)
    parts = {"test": order[:n_test], "val": order[n_test:n_test + n_val], "train": order[n_test + n_val:]}
    base = folder.rstrip("/").rsplit("_", 1)[0] if folder.endswith("_all") else folder.rstrip("/")
    for part, idx in parts.items():
        out = f"{base}_{part}"
        os.makedirs(out, exist_ok=True)
        sel = [rows[i] for i in idx]
        for r in sel:
            shutil.copy2(os.path.join(folder, r["file"]), os.path.join(out, r["file"]))
        write_jsonl(os.path.join(out, "labels.jsonl"), sel)
        print(f"{out}: {len(sel)} photos")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--export", help="Label Studio JSON export")
    ap.add_argument("--images", help="folder holding the original photos")
    ap.add_argument("--out", help="output folder (photos + labels.jsonl)")
    ap.add_argument("--split", help="a folder made by this script to split into _train, _val and _test")
    ap.add_argument("--test", type=float, default=0.3)
    ap.add_argument("--val", type=float, default=0.1)
    ap.add_argument("--seed", type=int, default=0)
    args = ap.parse_args()
    if args.split:
        split(args.split, args.test, args.val, args.seed)
        return
    if not (args.export and args.images and args.out):
        ap.error("--export, --images and --out are needed (or --split)")
    with open(args.export, encoding="utf-8") as f:
        tasks = json.load(f)
    os.makedirs(args.out, exist_ok=True)
    rows, problems = [], []
    for task in tasks:
        row, problem = convert(task, args.images)
        if problem:
            problems.append(problem)
            continue
        # Bake the EXIF turn into the pixels (OpenCV applies it on reading) so training and the app see the photo
        # the way it was labelled; a size that does not match Label Studio's means it showed the photo turned.
        img = cv2.imread(row.pop("src"), cv2.IMREAD_COLOR)
        if img is None or (row["w"], row["h"]) != (img.shape[1], img.shape[0]):
            problems.append(f"{row['file']}: size differs from Label Studio's ({row['w']} x {row['h']}); EXIF turn?")
            continue
        row["file"] = os.path.splitext(row["file"])[0] + ".jpg"
        cv2.imwrite(os.path.join(args.out, row["file"]), img, [cv2.IMWRITE_JPEG_QUALITY, 95])
        rows.append(row)
    write_jsonl(os.path.join(args.out, "labels.jsonl"), rows)
    counts = {c: sum(r["cls"] == c for r in rows) for c in CLASSES}
    print(f"{len(rows)} photos labelled {counts}; {len(problems)} skipped")
    for p in problems[:50]:
        print("  skipped:", p)


if __name__ == "__main__":
    main()
