#!/usr/bin/env python3
"""Export a trained detector to TensorFlow Lite for the app (docs/ml/ML_DETECTION_PLAN.md, Phase 1 "Export").

    python3 export.py --model runs/v1/best.keras --calib data/synth --out runs/v1

Writes, in ``--out``:
  page_detector_fp16.tflite  float16 weights, float input (reference)
  page_detector_int8.tflite  full int8, uint8 RGB input 0..255, float outputs (the one the app ships)
  page_detector.json         what the app needs to know: input size, padding, classes, outputs, corner order rule
and prints how far int8 drifts from float on calibration images (plan: within 0.5 %).
"""
import argparse
import json
import os
import shutil
import tempfile

import cv2
import numpy as np
import tensorflow as tf

import model as M
from labels import CLASSES, read_jsonl


def inference_model(path):
    net = tf.keras.models.load_model(path, custom_objects=M.CUSTOM_OBJECTS, compile=False)
    inp = tf.keras.Input((M.INPUT, M.INPUT, 3), name="image")
    out = net(inp, training=False)
    # names carry into the TFLite output tensors; predict.py and the app look them up by these names
    return tf.keras.Model(inp, {"cls": out["cls"], "heat": out["heat"], "mask": out["mask"]})


def calibration(folder, count):
    rows = read_jsonl(os.path.join(folder, "labels.jsonl"))
    rng = np.random.default_rng(0)
    rows = [rows[i] for i in rng.permutation(len(rows))[:count]]
    for r in rows:
        img = cv2.imread(os.path.join(folder, r["file"]), cv2.IMREAD_COLOR)
        if img is not None:
            yield M.letterbox(cv2.cvtColor(img, cv2.COLOR_BGR2RGB))[0]


def convert(net, calib_dir, count, int8):
    work = tempfile.mkdtemp()
    try:
        saved = os.path.join(work, "saved")
        net.export(saved, format="tf_saved_model", verbose=False)
        conv = tf.lite.TFLiteConverter.from_saved_model(saved)
        conv.optimizations = [tf.lite.Optimize.DEFAULT]
        if int8:
            def rep():
                # one full-range ramp first, so the uint8 input gets scale 1 and zero point 0 whatever the photos'
                # brightness: the app can then pass camera bytes unchanged
                ramp = np.tile(np.linspace(0, 255, M.INPUT, dtype=np.float32), (M.INPUT, 1))
                yield [np.repeat(ramp[None, ..., None], 3, axis=-1)]
                for box in calibration(calib_dir, count):
                    yield [box[None].astype(np.float32)]
            conv.representative_dataset = rep
            conv.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS_INT8]
            conv.inference_input_type = tf.uint8
        else:
            conv.target_spec.supported_types = [tf.float16]
        return conv.convert()
    finally:
        shutil.rmtree(work, ignore_errors=True)


def drift(float_path, int8_path, calib_dir, count):
    from predict import Detector
    a, b = Detector(float_path), Detector(int8_path)
    corner, agree, n = [], 0, 0
    for box in calibration(calib_dir, count):
        pa, ca, _ = a.raw(box)
        pb, cb, _ = b.raw(box)
        n += 1
        agree += int(np.argmax(pa) == np.argmax(pb))
        if np.argmax(pa) != 0:
            corner.append(np.abs(ca[:4] - cb[:4]).max() * 100)
    return agree / max(n, 1), float(np.median(corner)) if corner else 0.0, float(np.max(corner)) if corner else 0.0


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--model", required=True)
    ap.add_argument("--calib", required=True, help="a labelled folder; real photos are best")
    ap.add_argument("--count", type=int, default=300)
    ap.add_argument("--out", required=True)
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    net = inference_model(args.model)
    paths = {}
    for name, int8 in (("fp16", False), ("int8", True)):
        data = convert(net, args.calib, args.count, int8)
        paths[name] = os.path.join(args.out, f"page_detector_{name}.tflite")
        with open(paths[name], "wb") as f:
            f.write(data)
        print(f"{paths[name]}: {len(data) / 1024:.0f} KB")
    agree, med, worst = drift(paths["fp16"], paths["int8"], args.calib, min(args.count, 200))
    interp = tf.lite.Interpreter(model_path=paths["int8"])
    in_scale, in_zero = interp.get_input_details()[0]["quantization"]
    if (in_scale, in_zero) != (1.0, 0):
        print(f"WARNING: int8 input scale {in_scale}, zero point {in_zero}: the app must quantise its input")
    print(f"int8 vs fp16: class agrees on {agree * 100:.1f} % of images; corner drift median {med:.2f} %, "
          f"worst {worst:.2f} % of the input side")
    meta = {
        "version": 1,
        "input": {"size": M.INPUT, "format": "RGB uint8 0..255 (int8 model) or float32 0..255 (fp16 model)",
                  "letterbox": "longer side scaled to size, image at top-left, right/bottom padded with 0"},
        "input_quantization": {"scale": float(in_scale), "zero_point": int(in_zero),
                               "note": "q = round(x / scale) + zero_point; with 1 and 0 pass the RGB bytes unchanged"},
        "classes": CLASSES,
        "outputs": {
            "cls": "probabilities, order of classes",
            "heat": f"{M.GRID} x {M.GRID} x 6 heatmap logits: 4 corners in no fixed order, then the book spine's two "
                    "ends; decode each channel with a soft-argmax in a 5 x 5 window round its peak (model.decode_heat) "
                    "to get x, y in 0..1 of the letterboxed input, then divide by the letterbox scale",
            "mask": f"{M.GRID} x {M.GRID} page region 0..1 at stride 4",
        },
        "lookup": "TFLite signature 'serving_default', input 'image', outputs 'cls' (1x4), 'heat' (1x64x64x6), "
                  "'mask' (1x64x64x1); tensor names are not stable, use the signature or the shapes",
        "corner_order": "sort clockwise from the corner nearest the frame's top-left (labels.canonical_order)",
        "presence": "document present when argmax(cls) != none and 1 - cls[none] >= threshold (0.5 by default)",
        "int8_drift": {"class_agreement": agree, "corner_median_pct": med, "corner_worst_pct": worst},
    }
    with open(os.path.join(args.out, "page_detector.json"), "w") as f:
        json.dump(meta, f, indent=2)


if __name__ == "__main__":
    main()
