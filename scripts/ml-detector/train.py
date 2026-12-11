#!/usr/bin/env python3
"""Train the page detector (docs/ml/ML_DETECTION_PLAN.md, Phase 1). Runs on a GPU (Colab); works on a CPU for a smoke test.

    python3 train.py --data data/synth data/real_train --val data/real_val --epochs 40 --out runs/v1
    python3 train.py --data data/synth --epochs 1 --steps 5 --batch 8 --no-pretrained --out /tmp/smoke   # smoke test

Every data folder holds images and a ``labels.jsonl`` (format in labels.py). Without ``--val`` 5 % of the data is held
out. The best model (lowest validation loss) is saved as ``<out>/best.keras``; export it with export.py.
"""
import argparse
import math
import os

import cv2
import numpy as np
import tensorflow as tf

import model as M
from labels import CLASSES, assign_parts, read_jsonl

AUTOTUNE = tf.data.AUTOTUNE


def load_rows(folders):
    rows = []
    for folder in folders:
        for r in read_jsonl(os.path.join(folder, "labels.jsonl")):
            r = dict(r)
            r["path"] = os.path.join(folder, r["file"])
            rows.append(r)
    return rows


def _points(row):
    pts = np.zeros((M.POINTS, 2), np.float32)
    w = np.zeros(M.POINTS, np.float32)
    if row.get("corners"):
        pts[:4] = row["corners"]
        w[:4] = 1
    if row.get("spine"):
        pts[4:] = row["spine"]
        w[4:] = 1
    return pts, w


def augment(img, pts, w, rng):
    h, wd = img.shape[:2]
    # quarter turns (synthetic scenes already rotate freely; this mostly helps real, upright photos)
    k = int(rng.integers(4)) if rng.random() < 0.25 else 0
    for _ in range(k):  # 90 degrees clockwise: (x, y) -> (h - 1 - y, x)
        img = cv2.rotate(img, cv2.ROTATE_90_CLOCKWISE)
        pts = np.stack([h - 1 - pts[:, 1], pts[:, 0]], 1)
        h, wd = wd, h
    if rng.random() < 0.5:
        img = img[:, ::-1]
        pts = np.stack([wd - 1 - pts[:, 0], pts[:, 1]], 1)
    # zoom: crop a window that still holds every labelled point
    if rng.random() < 0.3:
        if w.any():
            lo = pts[w > 0].min(0)
            hi = pts[w > 0].max(0)
        else:
            lo = hi = np.array([wd / 2, h / 2], np.float32)
        x0 = rng.uniform(0, max(0, lo[0] - 2))
        y0 = rng.uniform(0, max(0, lo[1] - 2))
        x1 = rng.uniform(min(wd, hi[0] + 2), wd)
        y1 = rng.uniform(min(h, hi[1] + 2), h)
        if x1 - x0 > 32 and y1 - y0 > 32:
            img = img[int(y0):int(math.ceil(y1)), int(x0):int(math.ceil(x1))]
            pts = pts - np.float32([int(x0), int(y0)])
    img = np.ascontiguousarray(img).astype(np.float32)
    # colour: brightness, contrast, saturation, per-channel gain
    if rng.random() < 0.8:
        mean = img.mean()
        img = (img - mean) * rng.uniform(0.7, 1.3) + mean * rng.uniform(0.7, 1.25)
        grey = img.mean(axis=2, keepdims=True)
        img = grey + (img - grey) * rng.uniform(0.6, 1.4)
        img *= rng.uniform(0.9, 1.1, 3).astype(np.float32)
    return np.clip(img, 0, 255).astype(np.uint8), pts


def make_example(row, training, seed):
    rng = np.random.default_rng(seed)
    img = cv2.imread(row["path"], cv2.IMREAD_COLOR)
    if img is None:
        raise ValueError("cannot read " + row["path"])
    img = cv2.cvtColor(img, cv2.COLOR_BGR2RGB)
    pts, w = _points(row)
    if training:
        img, pts = augment(img, pts, w, rng)
    box, scale = M.letterbox(img)
    pts = pts * scale / M.INPUT
    target = np.concatenate([pts, w[:, None]], 1).astype(np.float32)
    mask = np.zeros((M.INPUT, M.INPUT), np.float32)
    if w[:4].any():
        cv2.fillPoly(mask, [np.int32(np.round(pts[:4] * M.INPUT * 8))], 1.0, cv2.LINE_AA, shift=3)
    mask = cv2.resize(mask, (M.GRID, M.GRID), interpolation=cv2.INTER_AREA)[..., None]
    return box.astype(np.float32), np.int32(CLASSES.index(row["cls"])), target, mask.astype(np.float32)


def dataset(rows, batch, training, seed=0):
    def load(i, epoch):
        x, c, t, m = make_example(rows[int(i)], training, (seed, int(i), int(epoch)))
        return x, c, t, m

    def tf_load(i, epoch):
        x, c, t, m = tf.numpy_function(load, [i, epoch], [tf.float32, tf.int32, tf.float32, tf.float32])
        x.set_shape((M.INPUT, M.INPUT, 3))
        c.set_shape(())
        t.set_shape((M.POINTS, 3))
        m.set_shape((M.GRID, M.GRID, 1))
        return x, {"cls": c, "corners": t, "heat": t, "mask": m}

    idx = tf.data.Dataset.range(len(rows))
    if training:
        epochs = tf.data.Dataset.range(1_000_000)
        ds = epochs.flat_map(lambda e: idx.shuffle(len(rows), seed=seed + 1, reshuffle_each_iteration=True)
                             .map(lambda i: (i, e)))
    else:
        ds = idx.map(lambda i: (i, tf.constant(0, tf.int64)))
    ds = ds.map(tf_load, num_parallel_calls=AUTOTUNE, deterministic=not training)
    return ds.batch(batch, drop_remainder=training).prefetch(AUTOTUNE)


def _all_layers(m):
    for layer in m.layers:
        yield layer
        if hasattr(layer, "layers"):
            yield from _all_layers(layer)


class RecalibrateBatchNorm(tf.keras.callbacks.Callback):
    """Before each validation, and so before each saved checkpoint, recompute every BatchNorm layer's stored mean and
    variance from fresh training batches with the current weights (an exact average over ``batches`` batches).

    Without it the stored statistics lag weights that change quickly, and the model in inference mode answers "none"
    for everything for several epochs although it already works with batch statistics (seen in the 2026-12-02 CPU
    run: class accuracy 0.14 stored vs 0.58 batch, corner loss 13.8 vs 4.6, same model).
    """

    def __init__(self, data, batches=24):
        super().__init__()
        self.data = iter(data)
        self.batches = batches

    def on_test_begin(self, logs=None):
        layers = [l for l in _all_layers(self.model) if isinstance(l, tf.keras.layers.BatchNormalization)]
        kept = [l.momentum for l in layers]
        for k in range(self.batches):
            for l in layers:
                l.momentum = k / (k + 1)  # running mean of the batch statistics
            x, _ = next(self.data)
            self.model(x, training=True)
        for l, m in zip(layers, kept):
            l.momentum = m


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--data", nargs="+", required=True)
    ap.add_argument("--val", nargs="*")
    ap.add_argument("--out", required=True)
    ap.add_argument("--epochs", type=int, default=40)
    ap.add_argument("--steps", type=int, help="steps per epoch (default: one pass over the data)")
    ap.add_argument("--batch", type=int, default=64)
    ap.add_argument("--lr", type=float, default=2e-3)
    ap.add_argument("--no-pretrained", action="store_true", help="random backbone (no ImageNet download)")
    ap.add_argument("--resume", help="a .keras model to continue from (e.g. after adding hard photos)")
    ap.add_argument("--seed", type=int, default=0)
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    tf.keras.utils.set_random_seed(args.seed)

    rows = load_rows(args.data)
    if args.val:
        val = load_rows(args.val)
    else:
        # 5 % held out, in whole groups of photos taken within a minute of each other (labels.assign_parts), so
        # near-identical shots are never on both sides; rows without a "time" (synthetic scenes) are single groups.
        parts = assign_parts(rows, 0.05, 0.0, args.seed, 60.0)
        held = parts["test"] or parts["train"][:1]  # at least one row, as before, for sets under 20 rows
        val = [rows[i] for i in held]
        rows = [rows[i] for i in parts["train"] + parts["val"] if i not in held]
    counts = {c: sum(r["cls"] == c for r in rows) for c in CLASSES}
    print(f"train {len(rows)} {counts}, validation {len(val)}")

    steps = args.steps or max(1, len(rows) // args.batch)
    total = steps * args.epochs
    warm = min(500, total // 10)
    lr = tf.keras.optimizers.schedules.CosineDecay(args.lr * 0.05, total - warm, alpha=0.02,
                                                   warmup_target=args.lr, warmup_steps=warm)
    if args.resume:
        net = tf.keras.models.load_model(args.resume, custom_objects=M.CUSTOM_OBJECTS, compile=False)
    else:
        net = M.build(pretrained=not args.no_pretrained)
    M.compile_model(net, lr)
    if not args.resume:
        net.summary(print_fn=lambda s: None)
        print(f"parameters: {net.count_params():,}")

    callbacks = [
        RecalibrateBatchNorm(dataset(rows, args.batch, True, args.seed + 7)),
        tf.keras.callbacks.ModelCheckpoint(os.path.join(args.out, "best.keras"), monitor="val_loss",
                                           save_best_only=True),
        tf.keras.callbacks.CSVLogger(os.path.join(args.out, "log.csv")),
        tf.keras.callbacks.TerminateOnNaN(),
    ]
    val_steps = None if args.steps is None else max(1, min(len(val) // args.batch, args.steps))
    net.fit(dataset(rows, args.batch, True, args.seed), validation_data=dataset(val, args.batch, False),
            epochs=args.epochs, steps_per_epoch=steps, validation_steps=val_steps, callbacks=callbacks, verbose=2)
    net.save(os.path.join(args.out, "last.keras"))
    print("saved", os.path.join(args.out, "best.keras"))


if __name__ == "__main__":
    main()
