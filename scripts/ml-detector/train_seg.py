"""T82: the learned page finder v2 (`scanpro_doc_seg_v2.tflite`).

A small MobileNetV2-style encoder-decoder that keeps the app's contract of v1 (`MlPreprocess.kt`, `DocumentSegmenter.kt`):
input  float32 [1, 96, 128, 4]  (luma, Cb, Cr, Sobel edge strength, each in [-1, 1]; built by MlPreprocess)
output float32 [1, 96, 128, 2]  (page probability, page-boundary probability; sigmoid)

The exported graph only uses CONV_2D, DEPTHWISE_CONV_2D, ADD, RESIZE_BILINEAR and LOGISTIC (BatchNorm folded into the
convolutions), so LiteRT runs it on CPU or GPU and the bench's own interpreter (`scripts/scan-bench/src/TfliteFormat.kt`)
runs the same file bit for bit.

    python generate.py --v2 --out data/v2 --count 16000 --size 512
    python train_seg.py prep  --data data/v2 --out data/v2.npz
    python train_seg.py train --npz data/v2.npz --out runs/v2 --epochs 30
    python train_seg.py export --model runs/v2/best.keras --out models/scanpro_doc_seg_v2.tflite
    # real photos (scripts/scan-bench labeller format, labels.json), fine-tuning on top of v2:
    python train_seg.py finetune --photos /path/to/photos --model runs/v2/best.keras --out runs/v2ft

Licences: TensorFlow / Keras and OpenCV are Apache 2.0; the network is trained from scratch on our own synthetic scenes
(no pretrained weights, no third-party data), so the model is ours.
"""
import argparse
import json
import math
import os
import sys

import cv2
import numpy as np

from labels import checkpoint_score, exif_time, photo_split

W, H, C = 128, 96, 4

# ---------------------------------------------------------------------------------------------------------------
# Input: a replica of MlPreprocess.buildInput (same OpenCV calls, same scaling)
# ---------------------------------------------------------------------------------------------------------------


def colour_planes(bgr):
    """DocumentEdgeDetector.colourPlanes: [Cb, Cr] from YCrCb."""
    ycrcb = cv2.cvtColor(bgr, cv2.COLOR_BGR2YCrCb)
    return np.ascontiguousarray(ycrcb[..., [2, 1]])


def build_input(gray, planes=None):
    interp = cv2.INTER_AREA if gray.shape[1] > W * 2 else cv2.INTER_LINEAR
    luma = cv2.resize(gray, (W, H), interpolation=interp).astype(np.float32)
    einterp = cv2.INTER_AREA if gray.shape[1] > W * 4 else cv2.INTER_LINEAR
    eg = cv2.resize(gray, (W * 2, H * 2), interpolation=einterp)
    gx = cv2.convertScaleAbs(cv2.Sobel(eg, cv2.CV_16S, 1, 0, ksize=3))
    gy = cv2.convertScaleAbs(cv2.Sobel(eg, cv2.CV_16S, 0, 1, ksize=3))
    mag = cv2.addWeighted(gx, 0.5, gy, 0.5, 0.0).astype(np.float32)
    emax = mag.reshape(H, 2, W, 2).max(axis=(1, 3))
    out = np.zeros((H, W, C), np.float32)
    out[..., 0] = (luma - 127.5) / 127.5
    if planes is not None:
        pinterp = cv2.INTER_AREA if planes.shape[1] > W * 2 else cv2.INTER_LINEAR
        p = cv2.resize(planes, (W, H), interpolation=pinterp).astype(np.float32)
        out[..., 1] = np.clip((p[..., 0] - 128) / 64, -1, 1)
        out[..., 2] = np.clip((p[..., 1] - 128) / 64, -1, 1)
    out[..., 3] = np.clip(np.minimum(emax / 48 - 1, 1), -1, 1)
    return out


def targets(corners, w, h):
    """Soft page mask and boundary band at 128 x 96 from the page corners in a w x h image (drawn at 4x, area-averaged)."""
    s = 4
    page = np.zeros((H * s, W * s), np.float32)
    bnd = np.zeros_like(page)
    if corners:
        q = np.array(corners, np.float64) * [W * s / w, H * s / h]
        pts = np.int32(np.round(q * 16))
        cv2.fillPoly(page, [pts], 1.0, cv2.LINE_AA, shift=4)
        cv2.polylines(bnd, [pts], True, 1.0, 7, cv2.LINE_AA, shift=4)
    page = cv2.resize(page, (W, H), interpolation=cv2.INTER_AREA)
    bnd = np.clip(cv2.resize(bnd, (W, H), interpolation=cv2.INTER_AREA) * 1.6, 0, 1)
    return np.stack([page, bnd], -1)


def sample(bgr, corners, rng):
    """One training pair. Half the time without colour planes (the grey-only path), and the planes are made at a
    quarter of the frame size (the live camera, LiveChroma) or at the frame size (a captured photo)."""
    gray = cv2.cvtColor(bgr, cv2.COLOR_BGR2GRAY)
    planes = None
    r = rng.random()
    if r < 0.5:
        src = bgr if r < 0.2 else cv2.resize(bgr, (bgr.shape[1] // 4, bgr.shape[0] // 4), interpolation=cv2.INTER_AREA)
        planes = colour_planes(src)
    return build_input(gray, planes), targets(corners, bgr.shape[1], bgr.shape[0])


def _prep_one(job):
    path, corners, seed = job
    img = cv2.imread(path, cv2.IMREAD_COLOR)
    x, y = sample(img, corners, np.random.default_rng(seed))
    return x.astype(np.float16), (y * 255).round().astype(np.uint8)


def cmd_prep(a):
    from multiprocessing import Pool
    rows = [json.loads(l) for l in open(os.path.join(a.data, "labels.jsonl")) if l.strip()]
    jobs = [(os.path.join(a.data, r["file"]), r["corners"], i) for i, r in enumerate(rows)]
    with Pool(os.cpu_count()) as p:
        out = p.map(_prep_one, jobs, chunksize=64)
    xs = np.stack([o[0] for o in out])
    ys = np.stack([o[1] for o in out])
    cls = np.array([r["cls"] for r in rows])
    np.savez(a.out, x=xs, y=ys, cls=cls)
    print(f"{len(rows)} samples -> {a.out}: {dict(zip(*np.unique(cls, return_counts=True)))}")


# ---------------------------------------------------------------------------------------------------------------
# Network
# ---------------------------------------------------------------------------------------------------------------


def build_model(width=1.0):
    import tensorflow as tf
    L = tf.keras.layers

    def ch(n):
        return max(8, int(round(n * width / 4)) * 4)

    def cbr(x, n, k=1, s=1, act=True, name=None):
        x = L.Conv2D(n, k, strides=s, padding="same", use_bias=False, name=name)(x)
        x = L.BatchNormalization(momentum=0.97)(x)
        return L.ReLU(6.0)(x) if act else x

    def dw(x, s=1, act=True):
        x = L.DepthwiseConv2D(3, strides=s, padding="same", use_bias=False)(x)
        x = L.BatchNormalization(momentum=0.97)(x)
        return L.ReLU(6.0)(x) if act else x

    def ir(x, n, s=1, e=3):
        cin = x.shape[-1]
        y = cbr(x, cin * e) if e != 1 else x
        y = dw(y, s)
        y = cbr(y, n, act=False)
        return L.Add()([x, y]) if s == 1 and cin == n else y

    def up(x):
        return L.UpSampling2D(2, interpolation="bilinear")(x)

    inp = L.Input((H, W, C), name="input")
    s1 = cbr(inp, ch(16), 3, 2)                       # 48 x 64
    s1 = ir(s1, ch(16), 1, 1)
    s2 = ir(s1, ch(24), 2)                            # 24 x 32
    s2 = ir(s2, ch(24))
    s3 = ir(s2, ch(40), 2)                            # 12 x 16
    s3 = ir(s3, ch(40))
    s4 = ir(s3, ch(64), 2)                            # 6 x 8
    s4 = ir(s4, ch(64))
    s4 = ir(s4, ch(64))
    s5 = ir(s4, ch(96), 2)                            # 3 x 4: whole-frame context (page or screen?)
    s5 = ir(s5, ch(96))
    d = cbr(s5, ch(48))
    d = L.Add()([up(d), cbr(s4, ch(48))])             # 6 x 8
    d = ir(d, ch(48))
    d = cbr(d, ch(32))
    d = L.Add()([up(d), cbr(s3, ch(32))])             # 12 x 16
    d = ir(d, ch(32))
    d = cbr(d, ch(24))
    d = L.Add()([up(d), cbr(s2, ch(24))])             # 24 x 32
    d = ir(d, ch(24))
    d = cbr(d, ch(16))
    d = L.Add()([up(d), cbr(s1, ch(16))])             # 48 x 64
    d = ir(d, ch(16))
    d = up(d)                                         # 96 x 128
    d = dw(d)
    out = L.Conv2D(2, 1, activation="sigmoid", name="seg")(d)
    return tf.keras.Model(inp, out, name="scanpro_doc_seg_v2")


def flops(model):
    """Multiply-adds of the convolutions (what dominates on a phone)."""
    import tensorflow as tf
    total = 0
    for l in model.layers:
        if isinstance(l, (tf.keras.layers.Conv2D, tf.keras.layers.DepthwiseConv2D)):
            oh, ow, oc = l.output.shape[1:]
            kh, kw = l.kernel_size
            cin = l.input.shape[-1]
            total += oh * ow * kh * kw * (cin * oc if not isinstance(l, tf.keras.layers.DepthwiseConv2D) else cin)
    return total


def loss_fn(yt, yp):
    import tensorflow as tf
    eps = 1e-6
    yp = tf.clip_by_value(yp, eps, 1 - eps)
    bce = -(yt * tf.math.log(yp) + (1 - yt) * tf.math.log(1 - yp))
    page = tf.reduce_mean(bce[..., 0])
    bnd = tf.reduce_mean(bce[..., 1] * (1 + 4 * yt[..., 1]))
    inter = tf.reduce_sum(yt[..., 0] * yp[..., 0], [1, 2])
    union = tf.reduce_sum(yt[..., 0] + yp[..., 0], [1, 2]) - inter
    has = tf.cast(tf.reduce_sum(yt[..., 0], [1, 2]) > 1, tf.float32)
    soft_iou = tf.reduce_sum(has * (1 - inter / (union + 1))) / (tf.reduce_sum(has) + 1)
    # a frame with no page must stay dark everywhere: penalise its strongest response
    empty = tf.reduce_sum((1 - has) * tf.reduce_max(yp[..., 0], [1, 2])) / (tf.reduce_sum(1 - has) + 1)
    return page + 0.5 * bnd + 0.5 * soft_iou + 0.3 * empty


def augment(x, y, rng):
    if rng.random() < 0.5:
        x, y = x[:, ::-1], y[:, ::-1]
    if rng.random() < 0.5:
        x, y = x[::-1], y[::-1]
    x = x.astype(np.float32)
    if rng.random() < 0.3:  # brightness / contrast on the luma channel
        x[..., 0] = np.clip(x[..., 0] * rng.uniform(0.7, 1.2) + rng.uniform(-0.25, 0.25), -1, 1)
    return np.ascontiguousarray(x), np.ascontiguousarray(y.astype(np.float32) / 255)


def batches(xs, ys, bs, rng, aug=True):
    idx = rng.permutation(len(xs))
    for i in range(0, len(idx) - bs + 1, bs):
        b = idx[i:i + bs]
        pairs = [augment(xs[j], ys[j], rng) if aug else (xs[j].astype(np.float32), ys[j].astype(np.float32) / 255)
                 for j in b]
        yield np.stack([p[0] for p in pairs]), np.stack([p[1] for p in pairs])


def evaluate(model, xs, ys, cls):
    """Page IoU (threshold 0.5) on frames with a page and the share of empty frames left empty (max prob < 0.38)."""
    pred = model.predict(xs.astype(np.float32), batch_size=64, verbose=0)
    ious, clear = [], []
    for p, y, c in zip(pred, ys, cls):
        t = y[..., 0] >= 128
        m = p[..., 0] >= 0.5
        if c == "none":
            clear.append(float((p[..., 0] >= 0.38).mean() < 0.01))
        else:
            ious.append((t & m).sum() / max(1, (t | m).sum()))
    return float(np.mean(ious)), float(np.mean(clear))


def train_loop(model, xs, ys, cls, out, epochs, lr, bs=32, seed=0, val_share=0.06, val=None):
    """`val` = (x, y, cls) to pick the best checkpoint on; without it, the first `val_share` of the samples."""
    import tensorflow as tf
    rng = np.random.default_rng(seed)
    if val is None:
        n_val = max(64, int(len(xs) * val_share))
        vx, vy, vc = xs[:n_val], ys[:n_val], cls[:n_val]
        tx, ty = xs[n_val:], ys[n_val:]
    else:
        vx, vy, vc = val
        tx, ty = xs, ys
    steps = epochs * (len(tx) // bs)
    sched = tf.keras.optimizers.schedules.CosineDecay(lr, steps, alpha=0.02)
    opt = tf.keras.optimizers.Adam(sched)

    @tf.function
    def step(x, y):
        with tf.GradientTape() as tape:
            loss = loss_fn(y, model(x, training=True))
        g = tape.gradient(loss, model.trainable_variables)
        opt.apply_gradients(zip(g, model.trainable_variables))
        return loss

    best = -1
    os.makedirs(out, exist_ok=True)
    for ep in range(epochs):
        losses = [float(step(x, y)) for x, y in batches(tx, ty, bs, rng)]
        iou, clear = evaluate(model, vx, vy, vc)
        score = checkpoint_score(iou, clear)
        flag = ""
        if score > best:
            best = score
            model.save(os.path.join(out, "best.keras"))
            flag = " *"
        print(f"epoch {ep + 1}/{epochs} loss {np.mean(losses):.4f} val pageIoU {iou:.3f} empty-clear {clear:.3f}{flag}",
              flush=True)
    return best


def cmd_train(a):
    import tensorflow as tf
    tf.config.threading.set_intra_op_parallelism_threads(os.cpu_count())
    d = np.load(a.npz)
    xs, ys, cls = d["x"], d["y"], d["cls"]
    model = build_model(a.width)
    print(f"params {model.count_params():,}, MACs {flops(model) / 1e6:.1f} M")
    train_loop(model, xs, ys, cls, a.out, a.epochs, a.lr, a.batch)


# ---------------------------------------------------------------------------------------------------------------
# Export: fold BatchNorm, keep only the ops the app and the bench interpreter support
# ---------------------------------------------------------------------------------------------------------------


def fold_bn(model):
    """The same graph without BatchNormalization: each BN is folded into the convolution before it."""
    import tensorflow as tf
    L = tf.keras.layers
    cache = {}

    def build(t):
        key = id(t)
        if key in cache:
            return cache[key]
        hist = t._keras_history
        layer = hist.operation if hasattr(hist, "operation") else hist.layer
        if isinstance(layer, L.InputLayer):
            res = new_inp
        else:
            node = layer._inbound_nodes[hist.node_index]
            ins = node.input_tensors if hasattr(node, "input_tensors") else node.arguments.keras_tensors
            ins = [build(i) for i in ins]
            if isinstance(layer, L.BatchNormalization):
                res = ins[0]  # folded into the producer below
            elif isinstance(layer, (L.Conv2D, L.DepthwiseConv2D)):
                res = clone_conv(layer, ins[0], t)
            elif isinstance(layer, L.Add):
                res = L.Add()(ins)
            elif isinstance(layer, L.ReLU):
                res = L.ReLU(6.0)(ins[0])
            elif isinstance(layer, L.UpSampling2D):
                res = L.UpSampling2D(2, interpolation="bilinear")(ins[0])
            else:
                raise ValueError(f"unexpected layer {layer.name}")
        cache[key] = res
        return res

    # consumer map: which BN follows each conv
    bn_after = {}
    for l in model.layers:
        if isinstance(l, L.BatchNormalization):
            prev = l.input._keras_history
            prev = prev.operation if hasattr(prev, "operation") else prev.layer
            bn_after[prev.name] = l

    def clone_conv(layer, x, _t):
        k = layer.get_weights()[0]
        b = layer.get_weights()[1] if layer.use_bias else np.zeros(k.shape[-1] if isinstance(layer, L.Conv2D) and not isinstance(layer, L.DepthwiseConv2D) else k.shape[2], np.float32)
        bn = bn_after.get(layer.name)
        if bn is not None:
            g, beta, mean, var = bn.get_weights()
            scale = g / np.sqrt(var + bn.epsilon)
            if isinstance(layer, L.DepthwiseConv2D):
                k = k * scale[None, None, :, None]
            else:
                k = k * scale[None, None, None, :]
            b = (b - mean) * scale + beta
        if isinstance(layer, L.DepthwiseConv2D):
            nl = L.DepthwiseConv2D(layer.kernel_size, strides=layer.strides, padding=layer.padding, use_bias=True)
        else:
            nl = L.Conv2D(layer.filters, layer.kernel_size, strides=layer.strides, padding=layer.padding, use_bias=True,
                          activation=layer.activation)
        y = nl(x)
        nl.set_weights([k.astype(np.float32), b.astype(np.float32)])
        # a BN's output is what downstream layers reference
        if bn is not None:
            cache[id(bn.output)] = y
        return y

    new_inp = L.Input((H, W, C), name="input", batch_size=1)
    out = build(model.output)
    return tf.keras.Model(new_inp, out)


def cmd_export(a):
    import tensorflow as tf
    model = tf.keras.models.load_model(a.model, compile=False)
    folded = fold_bn(model)
    x = np.random.default_rng(0).uniform(-1, 1, (4, H, W, C)).astype(np.float32)
    drift = np.abs(model.predict(x, verbose=0) - folded.predict(x, batch_size=1, verbose=0)).max()
    conv = tf.lite.TFLiteConverter.from_keras_model(folded)
    data = conv.convert()
    with open(a.out, "wb") as f:
        f.write(data)
    interp = tf.lite.Interpreter(model_content=data)
    ops = sorted({d["op_name"] for d in interp._get_ops_details()})
    interp.allocate_tensors()
    i, o = interp.get_input_details()[0], interp.get_output_details()[0]
    interp.set_tensor(i["index"], x[:1])
    interp.invoke()
    tdrift = np.abs(interp.get_tensor(o["index"]) - model.predict(x[:1], verbose=0)).max()
    print(f"{a.out}: {len(data):,} bytes, ops {ops}, input {i['shape']}, output {o['shape']}, "
          f"BN-fold drift {drift:.2e}, tflite drift {tdrift:.2e}, MACs {flops(folded) / 1e6:.1f} M, params {folded.count_params():,}")
    allowed = {"CONV_2D", "DEPTHWISE_CONV_2D", "ADD", "RESIZE_BILINEAR", "LOGISTIC"}
    if not set(ops) <= allowed:
        sys.exit(f"ops outside the supported set: {set(ops) - allowed}")


# ---------------------------------------------------------------------------------------------------------------
# Fine-tuning on the owner's labelled photos (labeller.html format), never committed
# ---------------------------------------------------------------------------------------------------------------


def load_photos(folder, labels=None):
    """labels.json from scripts/scan-bench/labeller.html: corners are shares of the EXIF-rotated photo's size.
    Returns (picture, corners or None, scene, capture time or None) per photo."""
    from PIL import Image, ImageOps  # Pillow (HPND licence) only for the EXIF rotation, as the bench does
    data = json.load(open(labels or os.path.join(folder, "labels.json")))
    out = []
    for p in data["photos"]:
        path = os.path.join(folder, p["file"])
        img = ImageOps.exif_transpose(Image.open(path)).convert("RGB")
        bgr = cv2.cvtColor(np.asarray(img), cv2.COLOR_RGB2BGR)
        long = max(bgr.shape[:2])
        if long > 1280:
            s = 1280 / long
            bgr = cv2.resize(bgr, (round(bgr.shape[1] * s), round(bgr.shape[0] * s)), interpolation=cv2.INTER_AREA)
        corners = None if not p.get("corners") else [[x * bgr.shape[1], y * bgr.shape[0]] for x, y in p["corners"]]
        out.append((bgr, corners, "none" if corners is None else p.get("scene", "document"), exif_time(path)))
    return out


def photo_samples(photos, indexes, repeat, rng):
    """`repeat` augmented samples of each photo in `indexes`: lists of inputs, targets and scenes."""
    xs, ys, cls = [], [], []
    for k in indexes:
        bgr, corners, c, _ = photos[k]
        for _ in range(repeat):
            x, y = sample(bgr, corners, rng)
            xs.append(x.astype(np.float16)); ys.append((y * 255).round().astype(np.uint8)); cls.append(c)
    return xs, ys, cls


def cmd_finetune(a):
    """Fine-tunes v2 on real photos mixed 1:1 with synthetic scenes (so the synthetic hard cases are not forgotten).
    Each photo gives several samples (colour planes on or off, live or full size). A fifth of the photos is held out
    and reported, and the best epoch is picked on other photos kept out of training; photos taken within a minute of
    each other stay on one side (labels.photo_split). Ship only after the bench gate (scripts/scan-bench
    `real photos=` and `extra hard`) passes."""
    import tensorflow as tf
    # R169: refuse photos the dataset manifest keeps out of training (val/test images, DocScanner) before anything loads.
    import importlib.util
    spec = importlib.util.spec_from_file_location("dataset_guard", os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "scan-bench", "dataset_guard.py"))
    guard = importlib.util.module_from_spec(spec); spec.loader.exec_module(guard)
    # T95: --experiment-docscanner is the only way DocScanner val photos (training_allowed=no) get through; it is logged.
    os.makedirs(a.out, exist_ok=True)
    guard.require_clean(a.photos, experiment_docscanner=a.experiment_docscanner,
                        log_file=os.path.join(a.out, "experiment_override.log"))
    photos = load_photos(a.photos, a.labels)
    rng = np.random.default_rng(a.seed)
    rng.permutation(len(photos))  # unused draw: keeps the random sequence of earlier --holdout-share 0 runs
    if a.holdout_share > 0:
        times = [p[3] for p in photos]
        split = photo_split(times, a.holdout_share, 0.06, a.seed)
        if None in times:
            print(f"{times.count(None)} photos have no capture time: near-identical shots of them may be split")
        if not split["held"]:
            print("WARNING: all photos are from one burst, so none is held out and no held-out score is reported")
        if not split["val"]:
            print("WARNING: too few separate bursts for validation photos; the best epoch is picked on samples of the "
                  "training photos")
    else:
        split = {"held": [], "val": [], "train": range(len(photos))}
    held = split["held"]
    xs, ys, cls = photo_samples(photos, split["train"], a.repeat, rng)
    hx, hy, hc = photo_samples(photos, held, 1, rng)
    vx, vy, vc = photo_samples(photos, split["val"], a.repeat, rng)
    if a.npz:
        d = np.load(a.npz)
        dx, dy, dc = d["x"], d["y"], d["cls"]
        pick = rng.choice(len(dx), min(len(dx), len(xs)), replace=False)
        xs += list(dx[pick]); ys += list(dy[pick]); cls += list(dc[pick])
        if vx:  # as many synthetic scenes as photo samples here too, none of them trained on in this run
            spare = np.setdiff1d(np.arange(len(dx)), pick)
            pick = rng.choice(spare, min(len(spare), len(vx)), replace=False)
            vx += list(dx[pick]); vy += list(dy[pick]); vc += list(dc[pick])
    perm = rng.permutation(len(xs))
    xs, ys, cls = np.stack(xs)[perm], np.stack(ys)[perm], np.array(cls)[perm]
    model = tf.keras.models.load_model(a.model, compile=False)
    print(f"real photos: {len(photos)} ({len(held)} held out, {len(split['val'])} for validation), "
          f"training samples {len(xs)}")
    before = evaluate(model, np.stack(hx), np.stack(hy), np.array(hc)) if held else None
    train_loop(model, xs, ys, cls, a.out, a.epochs, a.lr, a.batch, seed=a.seed, val_share=0.06,
               val=(np.stack(vx), np.stack(vy), np.array(vc)) if vx else None)
    if not held:
        return
    best = tf.keras.models.load_model(os.path.join(a.out, "best.keras"), compile=False)
    after = evaluate(best, np.stack(hx), np.stack(hy), np.array(hc))
    print(f"held-out real photos: page IoU {before[0]:.3f} -> {after[0]:.3f}, empty frames clear {before[1]:.3f} -> {after[1]:.3f}")


def cmd_check(a):
    """Compares the bench's Kotlin side (`gradle run --args="modelcheck image=… out=<prefix> model=…"`) with this
    file: MlPreprocess against build_input, and the bench interpreter against TensorFlow Lite on the same input."""
    import tensorflow as tf
    img = cv2.imread(a.image, cv2.IMREAD_COLOR)
    small = cv2.resize(img, (img.shape[1] // 4, img.shape[0] // 4), interpolation=cv2.INTER_AREA)
    mine = build_input(cv2.cvtColor(img, cv2.COLOR_BGR2GRAY), colour_planes(small))
    kin = np.fromfile(a.prefix + ".in", "<f4").reshape(H, W, C)
    kout = np.fromfile(a.prefix + ".out", "<f4").reshape(H, W, 2)
    interp = tf.lite.Interpreter(model_path=a.model)
    interp.allocate_tensors()
    interp.set_tensor(interp.get_input_details()[0]["index"], kin[None])
    interp.invoke()
    tout = interp.get_tensor(interp.get_output_details()[0]["index"])[0]
    d_in = np.abs(mine - kin)
    print(f"input: max diff per channel {d_in.reshape(-1, C).max(0).round(4)}, mean {d_in.mean():.5f}")
    print(f"output (bench interpreter vs TFLite on the bench's input): max diff {np.abs(kout - tout).max():.2e}")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    p = sub.add_parser("prep"); p.add_argument("--data", required=True); p.add_argument("--out", required=True)
    p = sub.add_parser("train"); p.add_argument("--npz", required=True); p.add_argument("--out", required=True)
    p.add_argument("--epochs", type=int, default=30); p.add_argument("--lr", type=float, default=3e-3)
    p.add_argument("--batch", type=int, default=32); p.add_argument("--width", type=float, default=1.0)
    p = sub.add_parser("export"); p.add_argument("--model", required=True); p.add_argument("--out", required=True)
    p = sub.add_parser("finetune"); p.add_argument("--photos", required=True); p.add_argument("--labels")
    p.add_argument("--model", required=True); p.add_argument("--out", required=True); p.add_argument("--npz")
    p.add_argument("--epochs", type=int, default=12); p.add_argument("--lr", type=float, default=5e-4)
    p.add_argument("--batch", type=int, default=32); p.add_argument("--repeat", type=int, default=4)
    p.add_argument("--holdout-share", type=float, default=0.2, help="share of photos held out and reported (0: none)")
    p.add_argument("--seed", type=int, default=1)
    p.add_argument("--experiment-docscanner", action="store_true",
                   help="T95 only: let DocScanner val photos (manifest training_allowed=no) be trained on; logged")
    p = sub.add_parser("check"); p.add_argument("--image", required=True); p.add_argument("--prefix", required=True)
    p.add_argument("--model", required=True)
    a = ap.parse_args()
    {"check": cmd_check, "prep": cmd_prep, "train": cmd_train, "export": cmd_export, "finetune": cmd_finetune}[a.cmd](a)


if __name__ == "__main__":
    main()
