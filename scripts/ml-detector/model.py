"""Page detector network (docs/ml/ML_DETECTION_PLAN.md, Phase 1).

Input: one RGB frame letterboxed to INPUT x INPUT (aspect kept, padded at the right/bottom with 0), values 0..255.
Outputs (at stride 4, a GRID x GRID map):
  cls      (4,)        probabilities for labels.CLASSES: none, page, book, id_card
  heat     (G, G, 6)   corner heatmap logits: 4 page corners, then the book spine's two ends; decode_heat turns them
                       into x, y in 0..1 of the letterboxed input. Corners come out in no fixed order; the app sorts
                       them with labels.canonical_order.
  mask     (G, G, 1)   page region, 0..1 (the region of interest the classical detector refines, plan Phase 2)
  corners  (6, 2)      global soft-argmax of heat, for the training loss only (not exported)

Backbone: MobileNetV3-Small, minimalistic variant (no hard-swish or squeeze-excite: quantises to int8 cleanly and runs
fast on old phones). Licence: Keras applications code and ImageNet weights are Apache 2.0.
"""
import numpy as np
import tensorflow as tf

keras = tf.keras

INPUT = 256
GRID = INPUT // 4
POINTS = 6


def letterbox(image, size=INPUT):
    """Resize an HxWx3 uint8 image so its longer side is ``size``; pad right/bottom with 0. Returns (img, scale)."""
    import cv2
    h, w = image.shape[:2]
    scale = size / max(h, w)
    nw, nh = max(1, round(w * scale)), max(1, round(h * scale))
    out = np.zeros((size, size, 3), np.uint8)
    out[:nh, :nw] = cv2.resize(image, (nw, nh), interpolation=cv2.INTER_AREA)
    return out, scale


def _features(backbone):
    """Last activation at stride 8, 16 and 32 (found by shape, so it does not depend on Keras layer names)."""
    found = {}
    for layer in backbone.layers:
        shape = layer.output.shape
        if len(shape) == 4 and shape[1] is not None:
            found[INPUT // shape[1]] = layer.output
    return found[8], found[16], found[32]


def _conv(x, filters, k=3, name=None):
    x = keras.layers.Conv2D(filters, k, padding="same", use_bias=False, name=name)(x)
    x = keras.layers.BatchNormalization(name=None if name is None else name + "_bn")(x)
    return keras.layers.ReLU(6.0)(x)


class SoftArgmax(keras.layers.Layer):
    """Expected (x, y) of each heatmap channel under its spatial softmax, in 0..1 of the input."""

    def call(self, heat):
        g = tf.shape(heat)[1]
        flat = tf.reshape(heat, [-1, g * g, POINTS])
        prob = tf.nn.softmax(flat, axis=1)
        coords = (tf.range(g, dtype=heat.dtype) + 0.5) / tf.cast(g, heat.dtype)
        xs = tf.tile(coords, [g])
        ys = tf.repeat(coords, g)
        x = tf.einsum("bnp,n->bp", prob, xs)
        y = tf.einsum("bnp,n->bp", prob, ys)
        return tf.stack([x, y], axis=-1)


def build(pretrained=True, width=48):
    inp = keras.Input((INPUT, INPUT, 3), name="image")
    backbone = keras.applications.MobileNetV3Small(
        input_shape=(INPUT, INPUT, 3), include_top=False, minimalistic=True,
        weights="imagenet" if pretrained else None, include_preprocessing=True)
    # Keras' MobileNetV3 keeps BatchNorm statistics with momentum 0.999 (thousands of steps to follow new data);
    # 0.99 lets them catch up with document scenes, otherwise validation lags training for many epochs.
    for layer in backbone.layers:
        if isinstance(layer, keras.layers.BatchNormalization):
            layer.momentum = 0.99
    c3, c4, c5 = _features(backbone)
    features = keras.Model(backbone.input, [c3, c4, c5], name="backbone")
    f3, f4, f5 = features(inp)
    # small top-down decoder (FPN style) to stride 4
    p5 = _conv(f5, width, 1)
    p4 = _conv(f4, width, 1) + keras.layers.UpSampling2D(2, interpolation="bilinear")(p5)
    p4 = _conv(p4, width)
    p3 = _conv(f3, width, 1) + keras.layers.UpSampling2D(2, interpolation="bilinear")(p4)
    p3 = _conv(p3, width)
    p2 = keras.layers.UpSampling2D(2, interpolation="bilinear")(p3)
    p2 = _conv(p2, width)
    heat = keras.layers.Conv2D(POINTS, 1, name="heat")(_conv(p2, width))
    mask = keras.layers.Conv2D(1, 1, activation="sigmoid", name="mask")(_conv(p2, width // 2))
    corners = SoftArgmax(name="corners")(heat)
    g = keras.layers.GlobalAveragePooling2D()(f5)
    g = keras.layers.Dropout(0.2)(g)
    cls = keras.layers.Dense(4, activation="softmax", name="cls")(g)
    return keras.Model(inp, {"cls": cls, "corners": corners, "mask": mask, "heat": heat}, name="page_detector")


def decode_heat(heat, window=2):
    """Heatmap logits (G, G, P) -> (P, 2) points in 0..1. Used at inference (Python and, ported, in the app).

    Soft-argmax in a small window around each channel's peak: as precise as the trained global soft-argmax when the
    map has one peak, and not pulled towards the middle when it has two. Kept out of the int8 model on purpose: a
    softmax over 4,096 cells collapses to zero in 8 bits.
    """
    g = heat.shape[0]
    out = np.zeros((heat.shape[2], 2), np.float32)
    for p in range(heat.shape[2]):
        h = heat[..., p].astype(np.float32)
        cy, cx = np.unravel_index(int(np.argmax(h)), h.shape)
        y0, y1 = max(0, cy - window), min(g, cy + window + 1)
        x0, x1 = max(0, cx - window), min(g, cx + window + 1)
        patch = h[y0:y1, x0:x1]
        e = np.exp(patch - patch.max())
        e /= e.sum()
        ys, xs = np.mgrid[y0:y1, x0:x1]
        out[p] = [((xs + 0.5) * e).sum() / g, ((ys + 0.5) * e).sum() / g]
    return out


# ---------------------------------------------------------------------------------------------------------------
# Losses. y_true for "corners" and "heat" is (B, 6, 3): x, y (0..1) and a weight (1 = labelled, 0 = ignore).
# Both are invariant to where the 4-corner ring starts (and to the spine's direction), so a page turned 45 degrees,
# where "top-left" is ambiguous, does not punish a correct answer.
# ---------------------------------------------------------------------------------------------------------------

_SHIFTS = [[(i + s) % 4 for i in range(4)] for s in range(4)]
_SHIFTS += [list(reversed(p)) for p in _SHIFTS]  # also the other winding, in case a label went anticlockwise


def _best_shift(per_shift):
    """per_shift: (B, S) loss of each corner order; take the best per sample."""
    return tf.reduce_min(per_shift, axis=1)


def corner_l1(y_true, y_pred):
    xy, w = y_true[..., :2], y_true[..., 2]
    ring_t, ring_w = xy[:, :4], w[:, :4]
    per = []
    for p in _SHIFTS:
        pred = tf.gather(y_pred[:, :4], p, axis=1)
        per.append(tf.reduce_sum(tf.reduce_sum(tf.abs(pred - ring_t), -1) * ring_w, -1))
    ring = _best_shift(tf.stack(per, 1))
    sp_t, sp_w = xy[:, 4:], w[:, 4:]
    a = tf.reduce_sum(tf.reduce_sum(tf.abs(y_pred[:, 4:] - sp_t), -1) * sp_w, -1)
    b = tf.reduce_sum(tf.reduce_sum(tf.abs(tf.reverse(y_pred[:, 4:], [1]) - sp_t), -1) * sp_w, -1)
    spine = tf.minimum(a, b)
    return (ring + spine) * 10.0


def _gauss_target(xy, g, sigma=1.5):
    """(B, P, 2) in 0..1 -> (B, g*g, P) normalised Gaussian targets."""
    gf = tf.cast(g, tf.float32)
    coords = (tf.range(g, dtype=tf.float32) + 0.5)
    xs = tf.tile(coords, [g])[None, :, None]
    ys = tf.repeat(coords, g)[None, :, None]
    tx = xy[:, None, :, 0] * gf
    ty = xy[:, None, :, 1] * gf
    t = tf.exp(-((xs - tx) ** 2 + (ys - ty) ** 2) / (2 * sigma * sigma))
    return t / (tf.reduce_sum(t, axis=1, keepdims=True) + 1e-8)


def heat_ce(y_true, y_pred):
    g = tf.shape(y_pred)[1]
    logp = tf.nn.log_softmax(tf.reshape(y_pred, [-1, g * g, POINTS]), axis=1)  # (B, N, 6)
    xy, w = y_true[..., :2], y_true[..., 2]
    target = _gauss_target(xy, g)  # (B, N, 6)

    def ce(t, lp, ww):  # (B, N, P) -> (B,)
        return tf.reduce_sum(-tf.reduce_sum(t * lp, axis=1) * ww, -1)

    per = [ce(target[..., :4], tf.gather(logp[..., :4], p, axis=2), w[:, :4]) for p in _SHIFTS]
    ring = _best_shift(tf.stack(per, 1))
    sp = tf.minimum(ce(target[..., 4:], logp[..., 4:], w[:, 4:]),
                    ce(target[..., 4:], tf.reverse(logp[..., 4:], [2]), w[:, 4:]))
    return (ring + sp) * 0.1


def mask_loss(y_true, y_pred):
    bce = keras.losses.binary_crossentropy(y_true, y_pred)
    bce = tf.reduce_mean(bce, axis=[1, 2])
    inter = tf.reduce_sum(y_true * y_pred, axis=[1, 2, 3])
    union = tf.reduce_sum(y_true + y_pred, axis=[1, 2, 3])
    has = tf.cast(tf.reduce_sum(y_true, axis=[1, 2, 3]) > 0, tf.float32)
    dice = 1 - (2 * inter + 1) / (union + 1)
    return bce + has * dice


NONE_WEIGHT = 2.0  # hard-negative weighting: an outline on an empty desk is the owner's main complaint


def cls_loss(y_true, y_pred):
    y = tf.cast(tf.reshape(y_true, [-1]), tf.int32)
    ce = keras.losses.sparse_categorical_crossentropy(y, y_pred)
    return ce * tf.where(tf.equal(y, 0), NONE_WEIGHT, 1.0)


def compile_model(model, lr):
    model.compile(
        optimizer=keras.optimizers.AdamW(lr, weight_decay=1e-4),
        loss={"cls": cls_loss, "corners": corner_l1, "heat": heat_ce, "mask": mask_loss},
        loss_weights={"cls": 1.0, "corners": 1.0, "heat": 1.0, "mask": 1.0},
        metrics={"cls": ["sparse_categorical_accuracy"]},
    )


CUSTOM_OBJECTS = {"SoftArgmax": SoftArgmax, "cls_loss": cls_loss, "corner_l1": corner_l1, "heat_ce": heat_ce, "mask_loss": mask_loss}
