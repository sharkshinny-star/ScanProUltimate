#!/usr/bin/env python3
"""Synthetic training scenes for the page detector (docs/ml/ML_DETECTION_PLAN.md, Phase 0 step 4).

Pages, receipts, ID cards and open books are drawn flat, warped onto a desk with a known homography and then degraded
(shadows, uneven light, colour cast, glare, blur, noise, JPEG), so every image comes with exact corners. About a fifth
of the images have no document at all, only desk clutter (laptop, keyboard, phone, tablet, mug, notebook cover): the
owner's main complaint is outlines drawn when no page is in view.

    python3 generate.py --out data/synth --count 50000 --workers 8
    python3 generate.py --out data/preview --count 48 --preview      # images with the true outline drawn

Optional ``--backgrounds DIR`` mixes in real desk photos (any JPEG/PNG, no documents in them). Everything runs offline.
"""
import argparse
import math
import os
from multiprocessing import Pool

import cv2
import numpy as np

from labels import canonical_order, spine_order, write_jsonl

WORDS = ("invoice total amount payment reference tax subtotal date customer balance account number name address "
         "signature page chapter section summary report receipt order quantity price item description notes the of "
         "and to in for is on that by this with from").split()
FONTS = [cv2.FONT_HERSHEY_SIMPLEX, cv2.FONT_HERSHEY_DUPLEX, cv2.FONT_HERSHEY_COMPLEX, cv2.FONT_HERSHEY_TRIPLEX,
         cv2.FONT_HERSHEY_PLAIN]
CLASS_WEIGHTS = {"none": 0.22, "page": 0.50, "book": 0.14, "id_card": 0.14}

_BACKGROUNDS = []
# T82: "--v2" broadens the scenes towards the hard cases of scripts/scan-bench (busy desks, white on white, hard
# shadow edges, glare, a page cut off by the frame, a finger on a corner, printed dark frames, thin-bezel tablets,
# low light with sensor noise) and uses camera aspect ratios. Set per worker by _init_worker.
_V2 = [False]


# ---------------------------------------------------------------------------------------------------------------
# Desks
# ---------------------------------------------------------------------------------------------------------------

def _noise(rng, h, w, scale, octaves=3):
    out = np.zeros((h, w), np.float32)
    amp, total = 1.0, 0.0
    for o in range(octaves):
        s = max(2, int(scale / (2 ** o)))
        small = rng.standard_normal((h // s + 2, w // s + 2)).astype(np.float32)
        out += amp * cv2.resize(small, (w, h), interpolation=cv2.INTER_CUBIC)
        total += amp
        amp *= 0.5
    return out / total


def _desk_colour(rng):
    kinds = [
        (rng.uniform(110, 170), rng.uniform(70, 110), rng.uniform(40, 70)),      # wood (RGB)
        (rng.uniform(20, 50),) * 3,                                              # dark
        (rng.uniform(180, 215),) * 3,                                            # grey
        (rng.uniform(225, 245),) * 3,                                            # white: low contrast with paper
        (rng.uniform(225, 240), rng.uniform(215, 232), rng.uniform(195, 215)),   # cream: low contrast
        tuple(rng.uniform(40, 220, 3)),                                          # anything
    ]
    r, g, b = kinds[rng.integers(len(kinds))]
    return np.array([b, g, r], np.float32)


def draw_desk(rng, h, w):
    if _BACKGROUNDS and rng.random() < 0.5:
        src = cv2.imread(_BACKGROUNDS[rng.integers(len(_BACKGROUNDS))], cv2.IMREAD_COLOR)
        if src is not None:
            sh, sw = src.shape[:2]
            scale = max(h / sh, w / sw) * rng.uniform(1.0, 1.6)
            src = cv2.resize(src, (int(sw * scale) + 1, int(sh * scale) + 1), interpolation=cv2.INTER_AREA)
            y = rng.integers(0, src.shape[0] - h + 1)
            x = rng.integers(0, src.shape[1] - w + 1)
            return src[y:y + h, x:x + w].astype(np.float32)
    base = _desk_colour(rng)
    img = np.empty((h, w, 3), np.float32)
    img[:] = base
    kind = rng.integers(8) if _V2[0] else rng.integers(6)
    if kind == 6:  # newsprint / printed matter under the page: text everywhere, edges in every direction
        img = np.clip(img * 0 + rng.uniform(200, 240), 0, 255).astype(np.uint8)
        _fill_text(img, rng, 0, 0, w, h, rng.uniform(0.3, 0.5))
        if rng.random() < 0.5:
            for _ in range(int(rng.integers(2, 6))):
                x0, y0 = int(rng.uniform(0, w)), int(rng.uniform(0, h))
                cv2.rectangle(img, (x0, y0), (x0 + int(rng.uniform(30, w / 2)), y0 + int(rng.uniform(20, h / 3))),
                              tuple(float(c) for c in rng.uniform(20, 230, 3)), -1)
        return img.astype(np.float32)
    if kind == 7:  # coloured blocks, stripes or a checked tablecloth
        step = int(rng.uniform(12, 90))
        col = np.clip(base + rng.uniform(-120, 120, 3), 0, 255)
        yy, xx = np.mgrid[0:h, 0:w]
        if rng.random() < 0.5:
            sel = ((xx // step + yy // step) % 2) == 0
        else:
            t = math.radians(rng.uniform(0, 180))
            sel = ((xx * math.cos(t) + yy * math.sin(t)) // step % 2) == 0
        img[sel] = col
        return img
    if kind == 0:  # wood grain
        n = _noise(rng, h, w, 64)
        yy = np.arange(h, dtype=np.float32)[:, None] * rng.uniform(0.05, 0.25)
        grain = np.sin(yy + n * rng.uniform(4, 12))
        img *= (1 + 0.12 * grain)[..., None]
        if rng.random() < 0.5:
            img = np.ascontiguousarray(np.rot90(cv2.resize(img, (h, w)))) if h != w else np.rot90(img).copy()
            img = cv2.resize(img, (w, h))
    elif kind == 1:  # fabric / carpet
        img *= (1 + 0.10 * _noise(rng, h, w, 3, 2))[..., None]
    elif kind == 2:  # tiles or a cutting mat grid
        step = int(rng.uniform(30, 140))
        col = tuple(float(c) for c in np.clip(base + rng.uniform(-70, 70, 3), 0, 255))
        thick = int(rng.integers(1, 6))
        for x in range(int(rng.integers(step)), w, step):
            cv2.line(img, (x, 0), (x, h), col, thick)
        for y in range(int(rng.integers(step)), h, step):
            cv2.line(img, (0, y), (w, y), col, thick)
    elif kind == 3:  # marble / stone
        img *= (1 + 0.08 * _noise(rng, h, w, 40) + 0.05 * _noise(rng, h, w, 6))[..., None]
    elif kind == 4:  # bedsheet folds
        img *= (1 + 0.15 * _noise(rng, h, w, 120, 2))[..., None]
    # kind 5: plain
    return np.clip(img, 0, 255)


# ---------------------------------------------------------------------------------------------------------------
# Documents (drawn flat; returns BGR float image and a 0..1 alpha mask)
# ---------------------------------------------------------------------------------------------------------------

def _ink(rng):
    if rng.random() < 0.85:
        v = rng.uniform(10, 60)
        return (v, v, v)
    return tuple(float(c) for c in rng.uniform(0, 160, 3))


def _text_line(img, rng, x0, x1, y, size, font, colour, thick=1):
    words, x = [], x0
    target = x0 + (x1 - x0) * rng.uniform(0.5, 1.0)
    while x < target:
        word = WORDS[rng.integers(len(WORDS))]
        if rng.random() < 0.15:
            word = word.capitalize()
        (tw, _), _ = cv2.getTextSize(word + " ", font, size, thick)
        if x + tw > x1:
            break
        words.append(word)
        x += tw
    cv2.putText(img, " ".join(words), (int(x0), int(y)), font, size, colour, thick, cv2.LINE_AA)


def _fill_text(img, rng, x0, y0, x1, y1, size):
    font = FONTS[rng.integers(len(FONTS))]
    ink = _ink(rng)
    (_, th), _ = cv2.getTextSize("Ag", font, size, 1)
    y = y0 + th
    while y < y1:
        r = rng.random()
        if r < 0.06:  # table
            rows, cols = int(rng.integers(2, 6)), int(rng.integers(2, 5))
            rh = th * 2.2
            if y + rows * rh > y1:
                break
            for i in range(rows + 1):
                cv2.line(img, (int(x0), int(y + i * rh)), (int(x1), int(y + i * rh)), ink, 1, cv2.LINE_AA)
            for j in range(cols + 1):
                xx = int(x0 + j * (x1 - x0) / cols)
                cv2.line(img, (xx, int(y)), (xx, int(y + rows * rh)), ink, 1, cv2.LINE_AA)
            y += rows * rh + th * 1.5
        elif r < 0.10:  # picture
            ph = (y1 - y0) * rng.uniform(0.12, 0.3)
            if y + ph > y1:
                break
            pw = (x1 - x0) * rng.uniform(0.3, 1.0)
            c0, c1 = rng.uniform(0, 255, 3), rng.uniform(0, 255, 3)
            t = np.linspace(0, 1, int(pw), dtype=np.float32)[None, :, None]
            patch = np.ascontiguousarray(np.broadcast_to(c0 * (1 - t) + c1 * t, (int(ph), int(pw), 3)).astype(np.uint8))
            for _ in range(int(rng.integers(1, 5))):
                cv2.circle(patch, (int(rng.integers(max(1, int(pw)))), int(rng.integers(max(1, int(ph))))),
                           int(rng.uniform(5, ph / 2 + 6)), tuple(float(c) for c in rng.uniform(0, 255, 3)), -1)
            img[int(y):int(y) + patch.shape[0], int(x0):int(x0) + patch.shape[1]] = patch
            y += ph + th
        elif r < 0.13:  # handwriting scribble
            pts = []
            xx = x0
            while xx < x0 + (x1 - x0) * rng.uniform(0.3, 0.9):
                pts.append((xx, y + rng.uniform(-th, 0)))
                xx += rng.uniform(2, 8)
            cv2.polylines(img, [np.int32(pts)], False, (120, 40, 20) if rng.random() < 0.5 else ink, 2, cv2.LINE_AA)
            y += th * 2
        else:
            heading = r > 0.95
            _text_line(img, rng, x0, x1, y, size * (1.6 if heading else 1.0), font, ink, 2 if heading else 1)
            y += th * rng.uniform(1.6, 2.4) * (1.6 if heading else 1.0)


def _paper_colour(rng):
    r = rng.random()
    if r < 0.6:
        v = rng.uniform(225, 252)
        return np.array([v - rng.uniform(0, 8), v - rng.uniform(0, 4), v], np.float32)
    if r < 0.8:  # recycled / grey / yellowed
        return np.array([rng.uniform(170, 215), rng.uniform(190, 225), rng.uniform(200, 235)], np.float32)
    return rng.uniform(120, 250, 3).astype(np.float32)  # coloured paper


def draw_page(rng, receipt=False):
    if receipt:
        pw = int(rng.uniform(200, 280))
        ph = int(pw * rng.uniform(2.0, 4.0))
    else:
        ph = int(rng.uniform(560, 760))
        pw = int(ph / rng.uniform(1.25, 1.5))
        if rng.random() < 0.15:
            pw, ph = ph, pw  # landscape page
    img = np.empty((ph, pw, 3), np.float32)
    img[:] = _paper_colour(rng) if not receipt else np.float32(rng.uniform(228, 250))
    if rng.random() < 0.1 and not receipt:  # full-bleed magazine page: strong content right up to the edge
        img[:] = rng.uniform(0, 255, 3)
        img *= (1 + 0.3 * _noise(rng, ph, pw, 60))[..., None]
    img = np.clip(img, 0, 255).astype(np.uint8)  # OpenCV 5 draws text on 8-bit images only
    m = pw * rng.uniform(0.05, 0.12)
    _fill_text(img, rng, m, m, pw - m, ph - m, rng.uniform(0.35, 0.6) if not receipt else rng.uniform(0.35, 0.45))
    if rng.random() < (0.2 if _V2[0] else 0.08):  # printed dark frame inside the page
        inset = int(rng.uniform(4, m))
        cv2.rectangle(img, (inset, inset), (pw - inset, ph - inset), _ink(rng), int(rng.integers(2, 10)))
    img = img.astype(np.float32)
    if rng.random() < 0.15:  # fold or crease
        x = int(rng.uniform(0.2, 0.8) * pw)
        img[:, max(0, x - 3):x] *= 0.9
        img[:, x:x + 3] *= 1.03
    alpha = np.ones((ph, pw), np.float32)
    return np.clip(img, 0, 255), alpha, None


def draw_card(rng):
    w = int(rng.uniform(420, 560))
    h = int(w / 1.586)
    base = rng.uniform(80, 245, 3).astype(np.float32)
    t = np.linspace(0, 1, w, dtype=np.float32)[None, :, None]
    img = np.empty((h, w, 3), np.float32)
    img[:] = base * (1 - 0.25 * t)
    band = int(h * rng.uniform(0.12, 0.2))
    img[:band] = np.clip(base * rng.uniform(0.3, 0.7), 0, 255)
    img = np.clip(img, 0, 255).astype(np.uint8)
    cv2.putText(img, "IDENTITY CARD", (int(w * 0.05), int(band * 0.7)), cv2.FONT_HERSHEY_DUPLEX, w / 900, (245, 245, 242),
                1, cv2.LINE_AA)
    px, py, pw_, ph_ = int(w * .06), int(h * .27), int(w * .25), int(h * .55)
    cv2.rectangle(img, (px, py), (px + pw_, py + ph_), tuple(float(c) for c in rng.uniform(140, 230, 3)), -1)
    cv2.ellipse(img, (px + pw_ // 2, py + ph_ // 3), (pw_ // 4, ph_ // 5), 0, 0, 360, (70, 90, 120), -1)
    cv2.ellipse(img, (px + pw_ // 2, py + ph_), (pw_ // 2 - 4, ph_ // 3), 0, 180, 360, (70, 90, 120), -1)
    if rng.random() < 0.6:
        cv2.rectangle(img, (int(w * .75), int(h * .3)), (int(w * .88), int(h * .48)), (90, 178, 214), -1)
    for i in range(5):
        _text_line(img, rng, w * 0.36, w * 0.95, h * 0.33 + i * h * 0.1, w / 1600, cv2.FONT_HERSHEY_SIMPLEX, (36, 30, 30))
    alpha = np.zeros((h, w), np.float32)
    r = int(w * 0.04)
    cv2.rectangle(alpha, (r, 0), (w - r, h), 1.0, -1)
    cv2.rectangle(alpha, (0, r), (w, h - r), 1.0, -1)
    for cx, cy in ((r, r), (w - r - 1, r), (r, h - r - 1), (w - r - 1, h - r - 1)):
        cv2.circle(alpha, (cx, cy), r, 1.0, -1, cv2.LINE_AA)
    return img.astype(np.float32), alpha, None


def draw_book(rng):
    ph = int(rng.uniform(520, 700))
    pw = int(ph / rng.uniform(1.3, 1.6))
    w = pw * 2
    img = np.empty((ph, w, 3), np.float32)
    img[:] = _paper_colour(rng) if rng.random() < 0.7 else np.float32(rng.uniform(220, 245))
    img = img.astype(np.uint8)
    m = pw * 0.09
    size = rng.uniform(0.35, 0.55)
    _fill_text(img, rng, m, m, pw - m * 0.6, ph - m, size)
    _fill_text(img, rng, pw + m * 0.6, m, w - m, ph - m, size)
    img = img.astype(np.float32)
    # gutter shading
    x = np.arange(w, dtype=np.float32)
    d = np.abs(x - pw) / (pw * rng.uniform(0.08, 0.25))
    shade = 1 - rng.uniform(0.25, 0.6) * np.exp(-d * d)
    img *= shade[None, :, None]
    # page-stack edges at the outer sides
    for side in (0, w - 6):
        img[:, side:side + 6] *= 0.85
    # curvature: pages bulge up near the gutter, so the top and bottom edges bow
    alpha = np.ones((ph, w), np.float32)
    bow = rng.uniform(0, 0.05) * ph
    if bow > 1:
        xs = np.arange(w, dtype=np.float32)
        prof = bow * np.sin(np.pi * np.clip(np.abs(xs - pw) / pw, 0, 1))
        map_x = np.tile(xs, (ph, 1))
        ys = np.arange(ph, dtype=np.float32)[:, None]
        centre = ph / 2
        map_y = centre + (ys - centre) * (1 + prof[None, :] / ph * 2)
        img = cv2.remap(img, map_x, map_y.astype(np.float32), cv2.INTER_LINEAR, borderMode=cv2.BORDER_CONSTANT,
                        borderValue=0)
        alpha = cv2.remap(alpha, map_x, map_y.astype(np.float32), cv2.INTER_LINEAR, borderMode=cv2.BORDER_CONSTANT,
                          borderValue=0)
    spine = [[pw, 0], [pw, ph - 1]]
    return np.clip(img, 0, 255), alpha, spine


# ---------------------------------------------------------------------------------------------------------------
# Clutter (things that must not be taken for a page)
# ---------------------------------------------------------------------------------------------------------------

def _rr(img, x, y, w, h, r, col):
    r = max(1, min(r, w // 2, h // 2))
    cv2.rectangle(img, (x + r, y), (x + w - r, y + h), col, -1)
    cv2.rectangle(img, (x, y + r), (x + w, y + h - r), col, -1)
    for cx, cy in ((x + r, y + r), (x + w - r, y + r), (x + r, y + h - r), (x + w - r, y + h - r)):
        cv2.circle(img, (cx, cy), r, col, -1, cv2.LINE_AA)


def draw_clutter(img, rng, count):
    h, w = img.shape[:2]
    for _ in range(count):
        kind = rng.integers(8)
        s = rng.uniform(0.25, 0.7) * min(h, w)
        x, y = int(rng.uniform(-0.2, 0.9) * w), int(rng.uniform(-0.2, 0.9) * h)
        layer = img.copy()
        if kind == 0:  # laptop (dark or silver) with a screen
            body = (58, 58, 62) if rng.random() < 0.5 else (182, 178, 176)
            _rr(layer, x, y, int(s * 1.5), int(s), int(s * 0.04), body)
            cv2.rectangle(layer, (x + int(s * .06), y + int(s * .06)), (x + int(s * 1.44), y + int(s * .9)),
                          tuple(float(c) for c in rng.uniform(20, 120, 3)), -1)
        elif kind == 1:  # keyboard
            _rr(layer, x, y, int(s * 1.6), int(s * 0.5), 10, (40, 40, 44))
            k = max(4, int(s * 0.08))
            for yy in range(y + 6, y + int(s * 0.5) - k, k + 3):
                for xx in range(x + 6, x + int(s * 1.6) - k, k + 3):
                    cv2.rectangle(layer, (xx, yy), (xx + k, yy + k), (225, 225, 228), -1)
        elif kind == 2:  # phone
            _rr(layer, x, y, int(s * 0.5), int(s), int(s * 0.08), (18, 15, 15))
            _rr(layer, x + 6, y + 14, int(s * 0.5) - 12, int(s) - 28, int(s * 0.05),
                tuple(float(c) for c in rng.uniform(60, 240, 3)))
        elif kind == 3:  # mug and pen
            cv2.circle(layer, (x, y), int(s * 0.3), (232, 235, 235), -1, cv2.LINE_AA)
            cv2.circle(layer, (x, y), int(s * 0.22), (40, 60, 150), -1, cv2.LINE_AA)
            cv2.line(layer, (x + int(s * .4), y), (x + int(s * 1.2), y + int(s * .3)), (150, 40, 30), 6, cv2.LINE_AA)
        elif kind == 4:  # notebook cover with spiral binding
            col = tuple(float(c) for c in rng.uniform(20, 200, 3))
            cv2.rectangle(layer, (x, y), (x + int(s * 0.75), y + int(s)), col, -1)
            for yy in range(y + 8, y + int(s), 14):
                cv2.circle(layer, (x + 6, yy), 5, (170, 170, 170), 2, cv2.LINE_AA)
        elif kind == 5:  # tablet showing a page (screen, not paper)
            bez = rng.uniform(0.015, 0.05) if _V2[0] else 0.05
            body = (14, 14, 16) if (not _V2[0] or rng.random() < 0.7) else (190, 190, 194)
            _rr(layer, x, y, int(s * 0.75), int(s), int(s * 0.06), body)
            cv2.rectangle(layer, (x + int(s * bez), y + int(s * bez)), (x + int(s * (.75 - bez)), y + int(s * (1 - bez))),
                          tuple(float(c) for c in rng.uniform(225, 250, 3)), -1)
            for yy in range(y + int(s * .12), y + int(s * .9), 12):
                cv2.line(layer, (x + int(s * .1), yy), (x + int(s * .6), yy), (60, 60, 60), 2)
        elif kind == 6:  # wallet / card holder (dark leather rectangle)
            _rr(layer, x, y, int(s * 0.7), int(s * 0.45), 8, tuple(float(c) for c in rng.uniform(15, 90, 3)))
        else:  # cable
            pts = np.int32([[x + i * 12, y + 20 * math.sin(i * 0.4)] for i in range(int(s / 6))])
            cv2.polylines(layer, [pts], False, (30, 30, 30), 5, cv2.LINE_AA)
        # soft drop shadow under the object
        diff = (np.abs(layer - img).sum(axis=2) > 0).astype(np.float32)
        shadow = cv2.GaussianBlur(np.roll(diff, (6, 6), (0, 1)), (0, 0), 6)
        img *= (1 - 0.35 * shadow * (1 - diff))[..., None]
        img[diff > 0] = layer[diff > 0]


def draw_hand(img, rng, quad):
    """A finger or thumb over one edge of the document: corners stay visible, edges are interrupted."""
    i = int(rng.integers(4))
    a, b = np.array(quad[i]), np.array(quad[(i + 1) % 4])
    p = a + (b - a) * (rng.uniform(0.25, 0.75) if not _V2[0] or rng.random() < 0.5 else rng.uniform(-0.03, 0.06))
    centre = np.array(quad).mean(axis=0)
    out = p - centre
    out /= np.linalg.norm(out) + 1e-6
    length = rng.uniform(60, 140)
    width = rng.uniform(22, 36)
    end = p + out * length
    tip = p - out * width * 0.6
    skin = np.array([rng.uniform(60, 160), rng.uniform(100, 180), rng.uniform(150, 230)], np.float32)
    layer = img.copy()
    cv2.line(layer, tuple(np.int32(tip)), tuple(np.int32(end)), tuple(float(c) for c in skin), int(width), cv2.LINE_AA)
    cv2.circle(layer, tuple(np.int32(tip)), int(width / 2), tuple(float(c) for c in skin * 1.05), -1, cv2.LINE_AA)
    mask = (np.abs(layer - img).sum(axis=2) > 0)
    img[mask] = layer[mask]


# ---------------------------------------------------------------------------------------------------------------
# Placement and degradation
# ---------------------------------------------------------------------------------------------------------------

def _convex(q):
    s = None
    for i in range(4):
        a, b, c = q[i], q[(i + 1) % 4], q[(i + 2) % 4]
        cross = (b[0] - a[0]) * (c[1] - b[1]) - (b[1] - a[1]) * (c[0] - b[0])
        if abs(cross) < 1e-6:
            return False
        if s is None:
            s = cross > 0
        elif (cross > 0) != s:
            return False
    return True


def _area_share(rng):
    """Share of the frame the document covers: mostly held close, as when scanning, some further away."""
    r = rng.random()
    if r < 0.6:
        return rng.uniform(0.25, 0.9)
    if r < 0.85:
        return math.exp(rng.uniform(math.log(0.08), math.log(0.25)))
    return math.exp(rng.uniform(math.log(0.03), math.log(0.08)))


def place_quad(rng, h, w, aspect):
    """Target corners (TL, TR, BR, BL of the flat document) inside an h x w frame.

    The outline is built round the origin (turned, tilted, in perspective), shrunk only as far as needed to fit the
    frame, then moved to a random place where it fits, so the drawn size share is kept rather than biased towards
    small pages by rejected tries.
    """
    margin = 2
    for _ in range(20):
        area = _area_share(rng) * h * w
        dh = math.sqrt(area * aspect)
        dw = area / dh
        angle = rng.normal(0, 12) if rng.random() < 0.7 else rng.uniform(0, 360)
        t = math.radians(angle)
        c, s = math.cos(t), math.sin(t)
        tilt = rng.uniform(0, 0.18) * math.sqrt(area)
        # perspective: one side shorter than the other (camera not square above the page)
        k = rng.uniform(-1, 1) * tilt
        persp = [(k, 0), (-k, 0), (0, 0), (0, 0)] if rng.random() < 0.5 else [(0, k), (0, 0), (0, 0), (0, -k)]
        base = [(-dw / 2, -dh / 2), (dw / 2, -dh / 2), (dw / 2, dh / 2), (-dw / 2, dh / 2)]
        q = []
        for (bx, by), (px, py) in zip(base, persp):
            bx += px + rng.normal(0, tilt * 0.15)
            by += py + rng.normal(0, tilt * 0.15)
            q.append((bx * c - by * s, bx * s + by * c))
        q = np.array(q)
        span = q.max(0) - q.min(0)
        room = np.array([w - 1 - 2 * margin, h - 1 - 2 * margin], float)
        fit = min(1.0, 0.999 * float(np.min(room / np.maximum(span, 1e-6))))
        q *= fit
        lo, hi = q.min(0), q.max(0)
        low = np.array([margin, margin], float) - lo
        high = np.maximum(low, np.array([w - 1 - margin, h - 1 - margin], float) - hi)
        shift = np.array([rng.uniform(low[0], high[0]), rng.uniform(low[1], high[1])])
        if _V2[0] and rng.random() < 0.12:  # the page cut off by the frame (held too close)
            shift += rng.uniform(0.08, 0.3) * span * rng.choice([-1, 1], 2) * (rng.random(2) < 0.6)
        q = [tuple(map(float, p)) for p in q + shift]
        if _convex(q):
            return q
    return None


def paste(scene, doc, alpha, quad, rng):
    # Warps only interpolate between neighbours, so a page shrunk a lot would get aliased, broken text that no camera
    # lens produces; shrink it first with area averaging to about the size it will have in the scene.
    q = np.float32(quad)
    h0, w0 = doc.shape[:2]
    # returned for labels (the book spine) drawn in the original page's coordinates
    original = cv2.getPerspectiveTransform(np.float32([[0, 0], [w0 - 1, 0], [w0 - 1, h0 - 1], [0, h0 - 1]]), q)
    target = 0.5 * abs(np.dot(q[:, 0], np.roll(q[:, 1], -1)) - np.dot(q[:, 1], np.roll(q[:, 0], -1)))
    shrink = math.sqrt(target / (doc.shape[0] * doc.shape[1])) * 1.25
    if shrink < 1:
        size = (max(8, round(doc.shape[1] * shrink)), max(8, round(doc.shape[0] * shrink)))
        doc = cv2.resize(doc, size, interpolation=cv2.INTER_AREA)
        alpha = cv2.resize(alpha, size, interpolation=cv2.INTER_AREA)
    dh, dw = doc.shape[:2]
    src = np.float32([[0, 0], [dw - 1, 0], [dw - 1, dh - 1], [0, dh - 1]])
    hmat = cv2.getPerspectiveTransform(src, q)
    h, w = scene.shape[:2]
    warped = cv2.warpPerspective(doc, hmat, (w, h), flags=cv2.INTER_LINEAR)
    a = cv2.warpPerspective(alpha, hmat, (w, h), flags=cv2.INTER_LINEAR)
    # thickness shadow under the paper
    off = rng.uniform(1, 6)
    sh = cv2.GaussianBlur(np.roll(a, (int(off), int(off)), (0, 1)), (0, 0), rng.uniform(1.5, 6))
    scene *= (1 - rng.uniform(0.1, 0.45) * sh * (1 - a))[..., None]
    scene[:] = scene * (1 - a[..., None]) + warped * a[..., None]
    return original


def degrade(img, rng, quad):
    h, w = img.shape[:2]
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    # uneven light: a linear ramp or a lamp
    if rng.random() < 0.6:
        t = math.radians(rng.uniform(0, 360))
        ramp = ((xx - w / 2) * math.cos(t) + (yy - h / 2) * math.sin(t)) / max(h, w)
        img *= (1 + rng.uniform(0.1, 0.6) * ramp)[..., None]
    if rng.random() < 0.3:
        lx, ly = rng.uniform(0, w), rng.uniform(0, h)
        d = ((xx - lx) ** 2 + (yy - ly) ** 2) / (max(h, w) ** 2)
        img *= (0.55 + 0.6 * np.exp(-d * rng.uniform(1, 5)))[..., None]
    # cast shadow (phone or hand above the page)
    if rng.random() < 0.4:
        m = np.zeros((h, w), np.float32)
        n = int(rng.integers(3, 7))
        cx, cy = rng.uniform(0, w), rng.uniform(0, h)
        r = rng.uniform(0.2, 0.8) * max(h, w)
        pts = [(cx + r * math.cos(a) * rng.uniform(0.5, 1.2), cy + r * math.sin(a) * rng.uniform(0.5, 1.2))
               for a in sorted(rng.uniform(0, 2 * math.pi, n))]
        cv2.fillPoly(m, [np.int32(pts)], 1.0, cv2.LINE_AA)
        m = cv2.GaussianBlur(m, (0, 0), rng.uniform(1, 25))
        img *= (1 - rng.uniform(0.25, 0.6) * m)[..., None]
    # v2: a hard, straight-edged shadow (a phone, a lamp arm or the photographer's arm)
    if _V2[0] and rng.random() < 0.3:
        t = math.radians(rng.uniform(0, 360))
        d = (xx - rng.uniform(0, w)) * math.cos(t) + (yy - rng.uniform(0, h)) * math.sin(t)
        m = np.clip(d / rng.uniform(0.5, 4) + 0.5, 0, 1)
        if rng.random() < 0.4:  # a band rather than a half-plane
            m = m * np.clip((rng.uniform(40, 300) - d) / rng.uniform(0.5, 4) + 0.5, 0, 1)
        img *= (1 - rng.uniform(0.3, 0.65) * m)[..., None]
    # glare on the page
    if quad is not None and rng.random() < (0.25 if _V2[0] else 0.15):
        q = np.array(quad)
        gx, gy = q[:, 0].mean() + rng.normal(0, 30), q[:, 1].mean() + rng.normal(0, 30)
        d = ((xx - gx) ** 2 / rng.uniform(200, 4000) + (yy - gy) ** 2 / rng.uniform(200, 4000))
        img += (rng.uniform(40, 140) * np.exp(-d))[..., None]
    # colour cast and exposure
    if rng.random() < 0.5:
        img *= rng.uniform(0.75, 1.15, 3).astype(np.float32)
    if rng.random() < 0.15:  # low light
        img *= rng.uniform(0.3, 0.6)
        img += rng.normal(0, rng.uniform(4, 12), img.shape).astype(np.float32)
    # blur
    r = rng.random()
    if r < 0.25:
        img = cv2.GaussianBlur(img, (0, 0), rng.uniform(0.6, 2.2))
    elif r < 0.35:
        k = int(rng.integers(5, 15))
        ker = np.zeros((k, k), np.float32)
        ker[k // 2] = 1.0 / k
        rot = cv2.getRotationMatrix2D((k / 2 - 0.5, k / 2 - 0.5), rng.uniform(0, 180), 1)
        ker = cv2.warpAffine(ker, rot, (k, k))
        img = cv2.filter2D(img, -1, ker / max(ker.sum(), 1e-6))
    img += rng.normal(0, rng.uniform(0, 6), img.shape).astype(np.float32)
    if _V2[0] and rng.random() < 0.5:  # sensor noise: shot noise grows with brightness, chroma noise in the dark
        img = np.clip(img, 0, 255)
        img += rng.normal(0, 1, img.shape).astype(np.float32) * np.sqrt(img) * rng.uniform(0.2, 0.9)
        img += cv2.GaussianBlur(rng.normal(0, rng.uniform(1, 6), img.shape).astype(np.float32), (0, 0), 1.2)
    return np.clip(img, 0, 255).astype(np.uint8)


# ---------------------------------------------------------------------------------------------------------------

def make_scene(index, seed, size):
    rng = np.random.default_rng([seed, index])
    if _V2[0]:  # camera frames: 4:3 landscape (the analysis frame) most of the time
        aspect = [4 / 3] * 6 + [3 / 4] * 3 + [16 / 9][:1]
        aspect = aspect[rng.integers(len(aspect))]
    else:
        aspect = [4 / 3, 16 / 9, 3 / 4, 9 / 16, 1.0][rng.integers(5)]
    w, h = (size, int(size / aspect)) if aspect >= 1 else (int(size * aspect), size)
    scene = draw_desk(rng, h, w)
    classes, weights = zip(*CLASS_WEIGHTS.items())
    cls = rng.choice(classes, p=np.array(weights) / sum(weights))
    if cls == "none" or rng.random() < 0.35:
        draw_clutter(scene, rng, int(rng.integers(1, 4)) if cls == "none" else int(rng.integers(1, 3)))
    row = {"cls": str(cls), "corners": None, "spine": None, "w": w, "h": h}
    quad = None
    if cls != "none":
        if cls == "page":
            doc, alpha, spine = draw_page(rng, receipt=rng.random() < 0.15)
        elif cls == "book":
            doc, alpha, spine = draw_book(rng)
        else:
            doc, alpha, spine = draw_card(rng)
        quad = place_quad(rng, h, w, doc.shape[0] / doc.shape[1])
        if quad is None:
            row["cls"] = "none"
        else:
            hmat = paste(scene, doc, alpha, quad, rng)
            if rng.random() < (0.2 if _V2[0] else 0.12):
                draw_hand(scene, rng, quad)
            if _V2[0]:
                row["cut"] = bool(min(min(x, y) for x, y in quad) < 0 or max(x for x, _ in quad) > w - 1
                                  or max(y for _, y in quad) > h - 1)
            row["corners"] = canonical_order([[round(x, 2), round(y, 2)] for x, y in quad])
            if spine is not None:
                pts = cv2.perspectiveTransform(np.float32([spine]), hmat)[0]
                row["spine"] = spine_order([[round(float(x), 2), round(float(y), 2)] for x, y in pts])
    img = degrade(scene, rng, quad)
    return img, row


def _init_worker(backgrounds, v2=False):
    # passed explicitly: workers started by "spawn" or "forkserver" do not inherit the parent's module state
    _BACKGROUNDS[:] = backgrounds
    _V2[0] = v2


def _work(job):
    index, seed, size, out, quality_range, preview = job
    img, row = make_scene(index, seed, size)
    rng = np.random.default_rng([seed, index, 7])
    name = f"{index:06d}.jpg"
    row["file"] = name
    if preview and row["corners"]:
        cv2.polylines(img, [np.int32(row["corners"])], True, (0, 220, 0), 2, cv2.LINE_AA)
        cv2.circle(img, tuple(np.int32(row["corners"][0])), 6, (0, 0, 255), -1)
        if row["spine"]:
            cv2.line(img, tuple(np.int32(row["spine"][0])), tuple(np.int32(row["spine"][1])), (255, 0, 0), 2)
    if preview:
        cv2.putText(img, row["cls"], (8, 24), cv2.FONT_HERSHEY_SIMPLEX, 0.7, (0, 0, 255), 2)
    q = int(rng.integers(*quality_range))
    cv2.imwrite(os.path.join(out, name), img, [cv2.IMWRITE_JPEG_QUALITY, q])
    return row


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--out", required=True)
    ap.add_argument("--count", type=int, default=1000)
    ap.add_argument("--seed", type=int, default=1)
    ap.add_argument("--start", type=int, default=0, help="first index (to add more images to an existing set)")
    ap.add_argument("--size", type=int, default=512, help="longer side in pixels")
    ap.add_argument("--workers", type=int, default=os.cpu_count())
    ap.add_argument("--backgrounds", help="folder of desk photos without documents")
    ap.add_argument("--preview", action="store_true", help="draw the true outline on each image (not for training)")
    ap.add_argument("--v2", action="store_true", help="T82 hard scenes and camera aspects (for train_seg.py)")
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    backgrounds = []
    if args.backgrounds:
        exts = (".jpg", ".jpeg", ".png")
        backgrounds = [os.path.join(args.backgrounds, f) for f in sorted(os.listdir(args.backgrounds))
                       if f.lower().endswith(exts)]
        print(f"{len(backgrounds)} desk photos from {args.backgrounds}")
    jobs = [(i, args.seed, args.size, args.out, (35, 96), args.preview)
            for i in range(args.start, args.start + args.count)]
    with Pool(args.workers, initializer=_init_worker, initargs=(backgrounds, args.v2)) as pool:
        rows = pool.map(_work, jobs, chunksize=16)
    path = os.path.join(args.out, "labels.jsonl")
    if args.start and os.path.exists(path):
        from labels import read_jsonl
        new = {x["file"] for x in rows}
        rows = [r for r in read_jsonl(path) if r["file"] not in new] + rows
    write_jsonl(path, rows)
    counts = {c: sum(r["cls"] == c for r in rows) for c in CLASS_WEIGHTS}
    print(f"{len(rows)} images in {args.out}: {counts}")


if __name__ == "__main__":
    main()
