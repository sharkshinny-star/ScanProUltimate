#!/usr/bin/env python3
"""Play feature graphic (1024 x 500) from the 512 icon: charcoal gradient, the icon, the app name, the tagline and the headline.

    python3 store/brand/build_feature_graphic.py     # needs Pillow and the Inter font (fonts-inter)
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/playstore-release/assets/play-feature-graphic-1024x500.png"
ICON = ROOT / "store/brand/document-scanner-pdf-converter-icon-512.png"
FONT = "/usr/share/fonts/opentype/inter/Inter-{}.otf"
W, H = 1024, 500

# Charcoal gradient (brand palette #263B43 -> #14272F), a soft turquoise glow behind the icon.
bg = Image.new("RGB", (W, H))
px = bg.load()
a, b = (0x2B, 0x44, 0x4D), (0x10, 0x23, 0x2B)
for y in range(H):
    for x in range(W):
        t = (x / W * 0.6 + y / H * 0.4)
        px[x, y] = tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))
glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
g = ImageDraw.Draw(glow)
for r in range(260, 0, -4):
    g.ellipse((250 - r, 250 - r, 250 + r, 250 + r), fill=(25, 221, 176, int(34 * (1 - r / 260) ** 1.6)))
bg = Image.alpha_composite(bg.convert("RGBA"), glow)

# The icon on the left, rounded like a launcher tile, with a soft shadow.
size = 300
icon = Image.open(ICON).convert("RGBA").resize((size, size), Image.LANCZOS)
mask = Image.new("L", (size * 4, size * 4), 0)
ImageDraw.Draw(mask).rounded_rectangle((0, 0, size * 4 - 1, size * 4 - 1), radius=int(size * 4 * 0.22), fill=255)
mask = mask.resize((size, size), Image.LANCZOS)
shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
shadow.paste((0, 0, 0, 120), (100, 120 + 14), mask)
from PIL import ImageFilter
bg = Image.alpha_composite(bg, shadow.filter(ImageFilter.GaussianBlur(14)))
bg.paste(icon, (100, 110), mask)

d = ImageDraw.Draw(bg)
x0 = 440
d.text((x0, 150), "Document Scanner-", font=ImageFont.truetype(FONT.format("ExtraBold"), 50), fill="#FFFFFF")
d.text((x0, 212), "PDF Converter", font=ImageFont.truetype(FONT.format("ExtraBold"), 50), fill="#FFFFFF")
d.rounded_rectangle((x0, 296, x0 + 84, 301), radius=3, fill="#19E8BC")
d.text((x0, 320), "Scan Anything. Convert with Ease.", font=ImageFont.truetype(FONT.format("SemiBold"), 30), fill="#D7F4EC")
d.text((x0, 372), "One App. All Your PDF Needs.", font=ImageFont.truetype(FONT.format("Bold"), 26), fill="#19E8BC")
bg.convert("RGB").save(OUT, optimize=True)
print("ok", OUT.stat().st_size // 1024, "KB")
