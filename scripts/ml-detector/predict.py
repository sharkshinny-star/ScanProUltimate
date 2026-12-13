#!/usr/bin/env python3
"""Run a trained detector (.keras or .tflite) over a folder of photos and write predictions in the labels.py format.

    python3 predict.py --model runs/v1/page_detector_int8.tflite --images data/real_test --out preds.jsonl
    python3 score.py --labels data/real_test/labels.jsonl --pred preds.jsonl

Images are listed from ``labels.jsonl`` in the folder when it exists, otherwise every JPEG/PNG. ``ms`` is the time on
this computer, not on a phone.
"""
import argparse
import os
import time

import cv2
import numpy as np

import model as M
from labels import CLASSES, canonical_order, read_jsonl, spine_order, write_jsonl


class Detector:
    def __init__(self, path):
        self.path = path
        if path.endswith(".tflite"):
            try:
                from ai_edge_litert.interpreter import Interpreter
            except ImportError:
                import tensorflow as tf
                Interpreter = tf.lite.Interpreter
            self.interp = Interpreter(model_path=path, num_threads=4)
            self.runner = self.interp.get_signature_runner("serving_default")  # outputs by name: cls, corners, mask
            detail = self.runner.get_input_details()["image"]
            self.dtype = detail["dtype"]
            self.quant = detail.get("quantization") or (0.0, 0)
            self.keras = None
        else:
            import tensorflow as tf
            self.keras = tf.keras.models.load_model(path, custom_objects=M.CUSTOM_OBJECTS, compile=False)

    def raw(self, rgb_box):
        """rgb_box: INPUT x INPUT x 3 uint8. Returns (cls probs (4,), points (6, 2) in 0..1, mask (G, G))."""
        if self.keras is not None:
            out = {k: v.numpy() for k, v in self.keras(rgb_box[None].astype(np.float32), training=False).items()}
        else:
            x = rgb_box[None].astype(np.float32)
            scale, zero = self.quant
            if np.issubdtype(self.dtype, np.integer) and scale:
                info = np.iinfo(self.dtype)
                x = np.clip(np.round(x / scale) + zero, info.min, info.max)
            out = self.runner(image=x.astype(self.dtype))
        return out["cls"][0], M.decode_heat(out["heat"][0]), out["mask"][0, ..., 0]

    def detect(self, bgr, threshold=0.5):
        rgb = cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB)
        box, scale = M.letterbox(rgb)
        t0 = time.perf_counter()
        probs, pts, _ = self.raw(box)
        ms = (time.perf_counter() - t0) * 1000
        h, w = bgr.shape[:2]
        pts = np.clip(pts * M.INPUT / scale, 0, [w - 1, h - 1])
        k = int(np.argmax(probs))
        score = float(1 - probs[0])
        found = k != 0 and score >= threshold
        row = {"cls": CLASSES[k] if found else "none", "score": round(score, 4), "ms": round(ms, 2), "w": w, "h": h,
               "corners": canonical_order(pts[:4].round(2).tolist()) if found else None,
               "spine": spine_order(pts[4:].round(2).tolist()) if found and CLASSES[k] == "book" else None}
        return row


def list_images(folder):
    lab = os.path.join(folder, "labels.jsonl")
    if os.path.exists(lab):
        return [r["file"] for r in read_jsonl(lab)]
    return sorted(f for f in os.listdir(folder) if f.lower().endswith((".jpg", ".jpeg", ".png")))


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--model", required=True)
    ap.add_argument("--images", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--threshold", type=float, default=0.5, help="minimum 1 - P(none) to report an outline")
    ap.add_argument("--draw", help="folder to write each image with the predicted outline")
    args = ap.parse_args()
    det = Detector(args.model)
    rows = []
    if args.draw:
        os.makedirs(args.draw, exist_ok=True)
    for name in list_images(args.images):
        img = cv2.imread(os.path.join(args.images, name), cv2.IMREAD_COLOR)
        if img is None:
            print("skipped (unreadable):", name)
            continue
        row = det.detect(img, args.threshold)
        row["file"] = name
        rows.append(row)
        if args.draw:
            if row["corners"]:
                cv2.polylines(img, [np.int32(row["corners"])], True, (0, 0, 255), 2, cv2.LINE_AA)
            cv2.putText(img, f'{row["cls"]} {row["score"]:.2f}', (8, 24), cv2.FONT_HERSHEY_SIMPLEX, 0.7, (0, 0, 255), 2)
            cv2.imwrite(os.path.join(args.draw, name), img)
    write_jsonl(args.out, rows)
    ms = sorted(r["ms"] for r in rows)
    print(f"{len(rows)} images, median {ms[len(ms) // 2] if ms else 0:.1f} ms per image on this computer -> {args.out}")


if __name__ == "__main__":
    main()
