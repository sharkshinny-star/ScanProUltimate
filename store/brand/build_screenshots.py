#!/usr/bin/env python3
"""The Play screenshots (1080 x 1920): the app's own screens, rendered from its code, on the brand gradient with one line each.

    ./gradlew :app:testDebugUnitTest --tests '*ScreenScreenshotTest*' -Pscanpro.screenshots=true
    python3 -I store/brand/build_screenshots.py [folder with the renders]     # needs Pillow and the Inter font (fonts-inter)

The renders (1080 x 2400, light theme, sample documents) are read from app/build/screenshots unless a folder is given. Run it
again after a redesign: Play wants screenshots of the app as it is.
"""
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[2]
SRC = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "app/build/screenshots"
OUT = ROOT / "docs/playstore-release/assets/screenshots"
FONT = "/usr/share/fonts/opentype/inter/Inter-Bold.otf"
W, H, SW, SH, TOP, RADIUS = 1080, 1920, 720, 1600, 270, 40
SHOTS = [
    ("01-review", "07f-scan-review-store-light", "Straighten and clean every page"),
    ("02-files", "03-files-light", "Keep every scan organised"),
    ("03-pdf-tools", "12-tools-light", "A full PDF toolkit on your phone"),
    ("04-document", "06-document-light", "Crop, sign and share a page"),
    ("05-search", "04b-search-text-light", "Find the words inside your scans"),
    ("06-app-lock", "11-lock-light", "Lock the app with your fingerprint"),
]


def background():
    a, b = (0x4B, 0x4D, 0xDB), (0x6E, 0x5A, 0xE6)
    small = Image.new("RGB", (W // 8, H // 8))
    px = small.load()
    for y in range(small.height):
        for x in range(small.width):
            t = x / small.width * 0.4 + y / small.height * 0.6
            px[x, y] = tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))
    return small.resize((W, H), Image.BICUBIC)


def lines(draw, text, font, width):
    out = [""]
    for word in text.split():
        longer = (out[-1] + " " + word).strip()
        if draw.textlength(longer, font=font) <= width:
            out[-1] = longer
        else:
            out.append(word)
    return out


mask = Image.new("L", (SW * 2, SH * 2), 0)
ImageDraw.Draw(mask).rounded_rectangle((0, 0, SW * 2 - 1, SH * 2 - 1), radius=RADIUS * 2, fill=255)
mask = mask.resize((SW, SH), Image.LANCZOS)
for name, source, caption in SHOTS:
    screen = Image.open(SRC / f"{source}.png").convert("RGB").resize((SW, SH), Image.LANCZOS)
    page = background().convert("RGBA")
    shade = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    shade.paste((10, 8, 60, 120), ((W - SW) // 2, TOP + 16), mask)
    page = Image.alpha_composite(page, shade.filter(ImageFilter.GaussianBlur(26)))
    page.paste(screen, ((W - SW) // 2, TOP), mask)
    draw = ImageDraw.Draw(page)
    font = ImageFont.truetype(FONT, 56)
    rows = lines(draw, caption, font, W - 160)
    y = TOP / 2 - len(rows) * 68 / 2
    for row in rows:
        draw.text((W / 2, y), row, font=font, fill="#FFFFFF", anchor="ma")
        y += 68
    page.convert("RGB").save(OUT / f"{name}.png", optimize=True)
    print(name, (OUT / f"{name}.png").stat().st_size // 1024, "KB")
