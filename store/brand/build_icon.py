#!/usr/bin/env python3
"""Builds the Android icon layers (and the Compose art constants) from the editable SVG source.

    python3 store/brand/build_icon.py          # needs: pip install fonttools

Source of truth: store/brand/document-scanner-pdf-converter-icon.svg (512 x 512, the owner's icon).
Writes: app/src/main/res/drawable/ic_launcher_{background,foreground,monochrome}.xml, mipmap-anydpi/ic_launcher{,_round}.xml (Android 7.0/7.1) and
        app/src/main/java/com/example/scanpro/core/designsystem/BrandIconArt.kt
The launch animation (LaunchIntro.kt) keeps its own colours (owner's request) but draws this icon through BrandIcon.kt; the system splash uses @mipmap/ic_launcher.
The 512 px Play icon is rendered from the same SVG (see store/brand/README.md).

Launcher geometry: the 512 art is mapped onto the 108 dp adaptive canvas at SCALE, centred, so the frame stays
inside the 66 dp safe zone. The bottom strip is extended to the canvas edges (full bleed). The "SCANNER" label in
the strip is part of the launcher icon too (owner, 2026-12-13): it is drawn at LABEL_SCALE of its size in the SVG,
about its own centre, so a circular launcher mask does not cut its first and last letters.
"""
import re
import xml.etree.ElementTree as ET
from pathlib import Path

from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.svgLib.path import parse_path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "store/brand/document-scanner-pdf-converter-icon.svg"
RES = ROOT / "app/src/main/res/drawable"
KT = ROOT / "app/src/main/java/com/example/scanpro/core/designsystem/BrandIconArt.kt"
NS = "{http://www.w3.org/2000/svg}"

SCALE = 0.1336  # 72/512 * 0.95
OFFSET = 54.0 - 256 * SCALE


def mul(a, b):  # apply b first, then a
    return (a[0] * b[0] + a[2] * b[1], a[1] * b[0] + a[3] * b[1],
            a[0] * b[2] + a[2] * b[3], a[1] * b[2] + a[3] * b[3],
            a[0] * b[4] + a[2] * b[5] + a[4], a[1] * b[4] + a[3] * b[5] + a[5])


def parse_transform(s):
    m = (1, 0, 0, 1, 0, 0)
    if not s:
        return m
    for name, args in re.findall(r"(\w+)\(([^)]*)\)", s):
        v = [float(x) for x in re.split(r"[ ,]+", args.strip())]
        if name == "translate":
            t = (1, 0, 0, 1, v[0], v[1] if len(v) > 1 else 0)
        elif name == "scale":
            t = (v[0], 0, 0, v[1] if len(v) > 1 else v[0], 0, 0)
        else:
            raise ValueError(name)
        m = mul(m, t)
    return m


A = (SCALE, 0, 0, SCALE, OFFSET, OFFSET)  # art (512) -> android (108)


def fmt(n):
    s = f"{n:.2f}".rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def transformed(d, m):
    pen = SVGPathPen(None, ntos=fmt)
    parse_path(d, TransformPen(pen, m))
    return pen.getCommands()


def bounds(d, m):
    bp = BoundsPen(None)
    parse_path(d, TransformPen(bp, m))
    return bp.bounds


root = ET.parse(SRC).getroot()
grads = {}
for g in root.find(NS + "defs"):
    kind = g.tag.split("}")[1]
    stops = [(float(s.get("offset", 0)), s.get("stop-color"), float(s.get("stop-opacity", 1))) for s in g]
    grads[g.get("id")] = dict(kind=kind, stops=stops, a={k: g.get(k) for k in ("x1", "y1", "x2", "y2", "cx", "cy", "r")})


def argb(c, op):
    c = c.lstrip("#")
    return f"#{round(op * 255):02X}{c}" if op < 1 else f"#{c}"


def pct(v):
    return float(v[:-1]) / 100 if v.endswith("%") else float(v)


def gradient_xml(gid, bb, ind):
    """bb = (x0, y0, x1, y1) of the painted element in android units (objectBoundingBox -> user space)."""
    g = grads[gid]
    x0, y0, x1, y1 = bb
    w, h = x1 - x0, y1 - y0
    a = g["a"]
    out = []
    if g["kind"] == "linearGradient":
        sx, sy = x0 + pct(a["x1"]) * w, y0 + pct(a["y1"]) * h
        ex, ey = x0 + pct(a["x2"]) * w, y0 + pct(a["y2"]) * h
        out.append(f'{ind}<gradient android:type="linear" android:startX="{fmt(sx)}" android:startY="{fmt(sy)}" '
                   f'android:endX="{fmt(ex)}" android:endY="{fmt(ey)}">')
    else:
        cx, cy = x0 + pct(a["cx"]) * w, y0 + pct(a["cy"]) * h
        r = pct(a["r"]) * (w + h) / 2
        out.append(f'{ind}<gradient android:type="radial" android:centerX="{fmt(cx)}" android:centerY="{fmt(cy)}" '
                   f'android:gradientRadius="{fmt(r)}">')
    for off, col, op in g["stops"]:
        out.append(f'{ind}    <item android:offset="{fmt(off)}" android:color="{argb(col, op)}" />')
    out.append(f"{ind}</gradient>")
    return "\n".join(out)


def paint(attr, value, bb, ind):
    """A fill or stroke colour: a plain colour attribute, or an inline gradient."""
    if value.startswith("url("):
        gid = value[5:-1]
        return (f'{ind}<aapt:attr name="android:{attr}">\n{gradient_xml(gid, bb, ind + "    ")}\n{ind}</aapt:attr>', None)
    return (None, f'android:{attr}="{value}"')


def path_xml(d, fill=None, stroke=None, stroke_w=None, opacity=1.0, cap=None, join=None, bb=None, even_odd=False, ind="    "):
    attrs = [f'android:pathData="{d}"']
    inner = []
    if even_odd:
        attrs.append('android:fillType="evenOdd"')
    if fill:
        a, b = paint("fillColor", fill, bb, ind + "    ")
        inner.append(a) if a else attrs.append(b)
        if opacity < 1:
            attrs.append(f'android:fillAlpha="{fmt(opacity)}"')
    if stroke:
        a, b = paint("strokeColor", stroke, bb, ind + "    ")
        inner.append(a) if a else attrs.append(b)
        attrs.append(f'android:strokeWidth="{fmt(stroke_w * SCALE)}"')
        if opacity < 1:
            attrs.append(f'android:strokeAlpha="{fmt(opacity)}"')
        if cap:
            attrs.append(f'android:strokeLineCap="{cap}"')
        if join:
            attrs.append(f'android:strokeLineJoin="{join}"')
    head = f"{ind}<path\n" + "\n".join(f"{ind}    {x}" for x in attrs)
    return head + (">\n" + "\n".join(inner) + f"\n{ind}</path>" if inner else " />")


# --- read the SVG into elements (512 space), with the owner's draw order ---------------------------------------
els = []
for e in list(root)[2:]:
    t = e.tag.split("}")[1]
    m = parse_transform(e.get("transform"))
    if t == "path":
        els.append(dict(d=e.get("d"), m=m, e=e))
    elif t == "g":
        for c in e:
            els.append(dict(d=c.get("d"), m=mul(m, parse_transform(c.get("transform"))), e=e, group=True))
by = lambda i: els[i]
# Indices: 0 bg, 1 halo, 2 frame, 3 shadow, 4 paper, 5 fold, 6-8 "PDF" glyphs, 9 lines, 10 strip, 11 strip line, 12+ "SCANNER".
bg, halo, frame, shadow, paper, fold = (by(i) for i in range(6))
pdf = [by(i) for i in (6, 7, 8)]
lines, strip, strip_line = by(9), by(10), by(11)
assert pdf[0]["e"].get("fill") == "#13333D" and len(els) > 12


def A_of(el):
    return mul(A, el["m"])


def d_of(el):
    return transformed(el["d"], A_of(el))


def bb_of(el):
    return bounds(el["d"], A_of(el))


# The "SCANNER" label: its glyphs, shrunk about the label's own centre so a circular mask leaves a margin.
LABEL_SCALE = 0.86
label = els[12:]
_bp = BoundsPen(None)
for g in label:
    parse_path(g["d"], TransformPen(_bp, g["m"]))
_lx0, _ly0, _lx1, _ly1 = _bp.bounds
_lcx, _lcy = (_lx0 + _lx1) / 2, (_ly0 + _ly1) / 2
_shrink = mul((1, 0, 0, 1, _lcx, _lcy), mul((LABEL_SCALE, 0, 0, LABEL_SCALE, 0, 0), (1, 0, 0, 1, -_lcx, -_lcy)))


def label_path():
    return "".join(transformed(g["d"], mul(A, mul(_shrink, g["m"]))) for g in label)


def label_bounds():
    bp = BoundsPen(None)
    for g in label:
        parse_path(g["d"], TransformPen(bp, mul(A, mul(_shrink, g["m"]))))
    return bp.bounds


LABEL_INK = label[0]["e"].get("fill")
STRIP_Y = round(OFFSET + 402 * SCALE, 2)
FULL = "M0,0h108v108h-108z"
strip_d = f"M0,{fmt(STRIP_Y)}H108V108H0z"
head = '<?xml version="1.0" encoding="utf-8"?>\n'
ns = 'xmlns:android="http://schemas.android.com/apk/res/android"\n    xmlns:aapt="http://schemas.android.com/aapt"'
vec = f'<vector {ns}\n    android:width="108dp"\n    android:height="108dp"\n    android:viewportWidth="108"\n    android:viewportHeight="108">'

# --- background: full-bleed charcoal gradient, soft halo, turquoise strip ---------------------------------------
halo_bb = (0.0, 0.0, 108.0, STRIP_Y)
bg_layer = [
    path_xml(FULL, fill=bg["e"].get("fill"), bb=(0, 0, 108, 108)),
    path_xml(f"M0,0H108V{fmt(STRIP_Y)}H0z", fill=halo["e"].get("fill"), bb=halo_bb),
    path_xml(strip_d, fill=strip["e"].get("fill"), bb=(0, STRIP_Y, 108, 108)),
    path_xml(f"M0,{fmt(STRIP_Y)}H108", stroke=strip_line["e"].get("stroke"), stroke_w=2, opacity=0.7),
    path_xml(label_path(), fill=LABEL_INK),
]
BG = (head + "<!-- Adaptive icon background (generated by store/brand/build_icon.py from the owner's SVG): charcoal gradient,\n"
      "     soft halo and the turquoise bottom strip with its SCANNER label, full bleed. -->\n" + vec + "\n" + "\n".join(bg_layer) + "\n</vector>\n")

# --- foreground: scan frame, document with PDF, text lines -------------------------------------------------------
def pdf_path():
    return "".join(d_of(p) for p in pdf)


fg_layer = [
    path_xml(d_of(frame), stroke=frame["e"].get("stroke"), stroke_w=17, cap="round", join="round", bb=bb_of(frame)),
    path_xml(d_of(shadow), fill=shadow["e"].get("fill"), opacity=0.46),
    path_xml(d_of(paper), fill=paper["e"].get("fill"), bb=bb_of(paper)),
    path_xml(d_of(fold), fill=fold["e"].get("fill"), bb=bb_of(fold)),
    path_xml(pdf_path(), fill="#13333D"),
    path_xml(d_of(lines), stroke=lines["e"].get("stroke"), stroke_w=8, cap="round"),
]
FG = (head + "<!-- Adaptive icon foreground (generated by store/brand/build_icon.py from the owner's SVG). The scan frame is inside\n"
      "     the 66 dp safe zone. The \"SCANNER\" label is in the background layer, with the strip it sits on. -->\n"
      + vec + "\n" + "\n".join(fg_layer) + "\n</vector>\n")

# --- monochrome: frame, document with PDF knocked out, strip as a bar --------------------------------------------
mono = [
    path_xml(d_of(frame), stroke="#FFFFFF", stroke_w=17, cap="round", join="round"),
    path_xml(d_of(paper) + pdf_path(), fill="#FFFFFF", even_odd=True),
    path_xml(f"M0,{fmt(STRIP_Y)}H108V108H0z", fill="#FFFFFF"),
]
MONO = (head + "<!-- Themed-icon layer (Android 13+), generated by store/brand/build_icon.py: one silhouette, tinted by the launcher.\n"
        "     The PDF letters are cut out of the document (even-odd fill). -->\n" + vec + "\n" + "\n".join(mono) + "\n</vector>\n")

# --- Android 12 launch icon: the same art, the mark fades and settles in ---------------------------------------
def indent(s, n):
    return "\n".join((" " * n + l) if l else l for l in s.split("\n"))


SPLASH = (head + "<!-- Launch-screen icon (Android 12+), generated by store/brand/build_icon.py: the launcher art; the strip slides\n"
          "     in and the mark fades up in under a second. -->\n"
          '<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"\n    xmlns:aapt="http://schemas.android.com/aapt">\n'
          '    <aapt:attr name="android:drawable">\n'
          '        <vector android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
          + indent("\n".join(bg_layer[:2]), 8) + "\n"
          '            <group android:name="strip">\n' + indent("\n".join(bg_layer[2:]), 8) + "\n            </group>\n"
          '            <group android:name="mark">\n' + indent("\n".join(fg_layer), 8) + "\n            </group>\n"
          "        </vector>\n    </aapt:attr>\n"
          '    <target android:name="strip">\n        <aapt:attr name="android:animation">\n'
          '            <objectAnimator android:propertyName="translateY" android:duration="320" android:valueFrom="40" android:valueTo="0"\n'
          '                android:valueType="floatType" android:interpolator="@android:interpolator/decelerate_cubic" />\n'
          "        </aapt:attr>\n    </target>\n"
          '    <target android:name="mark">\n        <aapt:attr name="android:animation">\n'
          '            <set>\n'
          '                <objectAnimator android:propertyName="scaleX" android:duration="380" android:startOffset="120" android:valueFrom="0.9" android:valueTo="1"\n'
          '                    android:pivotX="54" android:pivotY="54" android:valueType="floatType" android:interpolator="@android:interpolator/decelerate_cubic" />\n'
          '                <objectAnimator android:propertyName="scaleY" android:duration="380" android:startOffset="120" android:valueFrom="0.9" android:valueTo="1"\n'
          '                    android:valueType="floatType" android:interpolator="@android:interpolator/decelerate_cubic" />\n'
          "            </set>\n        </aapt:attr>\n    </target>\n</animated-vector>\n")
# pivot lives on the group, not the animator
SPLASH = SPLASH.replace('android:pivotX="54" android:pivotY="54" ', "").replace(
    '<group android:name="mark">', '<group android:name="mark" android:pivotX="54" android:pivotY="54">')

for name, text in (("ic_launcher_background", BG), ("ic_launcher_foreground", FG), ("ic_launcher_monochrome", MONO)):
    (RES / f"{name}.xml").write_text(text)

# --- legacy icons (Android 7.0 and 7.1 have no adaptive icons): the visible 72 x 72 square, flat and circular ----
MIPMAP = ROOT / "app/src/main/res/mipmap-anydpi"


def legacy(round_icon):
    clip = '        <clip-path android:pathData="M54,18a36,36 0 1,0 0.001,0z" />\n' if round_icon else ""
    body = "\n".join(bg_layer + fg_layer)
    return (head + "<!-- Icon for Android 7.0 and 7.1 (no adaptive icons), generated by store/brand/build_icon.py: the visible\n"
            "     72 x 72 part of the adaptive icon" + (", cut to a circle" if round_icon else "") + ". -->\n"
            f'<vector {ns}\n    android:width="48dp"\n    android:height="48dp"\n    android:viewportWidth="72"\n    android:viewportHeight="72">\n'
            '    <group android:translateX="-18" android:translateY="-18">\n' + clip.replace("        ", "        ") +
            indent(body, 4) + "\n    </group>\n</vector>\n")


(MIPMAP / "ic_launcher.xml").write_text(legacy(False))
(MIPMAP / "ic_launcher_round.xml").write_text(legacy(True))

# --- Compose constants (108 grid), for the in-app mark and the launch tile --------------------------------------
kt = f'''package com.example.scanpro.core.designsystem

/**
 * The app icon's artwork in the launcher's 108-unit grid, generated by store/brand/build_icon.py from
 * store/brand/document-scanner-pdf-converter-icon.svg. Do not edit by hand: change the SVG and run the script.
 * The visible part of the icon is the square from [VISIBLE_MIN] to [VISIBLE_MAX].
 */
internal object BrandIconArt {{
    const val VISIBLE_MIN = 18f
    const val VISIBLE_MAX = 90f
    const val STRIP_TOP = {fmt(STRIP_Y)}f
    const val FRAME_WIDTH = {fmt(17 * SCALE)}f
    const val LINES_WIDTH = {fmt(8 * SCALE)}f
    const val FRAME = "{d_of(frame)}"
    const val SHADOW = "{d_of(shadow)}"
    const val PAPER = "{d_of(paper)}"
    const val FOLD = "{d_of(fold)}"
    const val PDF = "{pdf_path()}"
    const val LINES = "{d_of(lines)}"
    /** The "SCANNER" label in the strip. */
    const val LABEL = "{label_path()}"
    /** Paper edges and the sweep range of the scan line, in grid units. */
    const val PAPER_TOP = {fmt(bb_of(paper)[1])}f
    const val PAPER_BOTTOM = {fmt(bb_of(paper)[3])}f
}}
'''
KT.write_text(kt)
print("label bounds", [round(v, 1) for v in label_bounds()])
print("ok strip_y", STRIP_Y, "frame bounds", [round(v, 1) for v in bb_of(frame)])
