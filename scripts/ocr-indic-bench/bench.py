#!/usr/bin/env python3 -I
"""Offline Indic OCR feasibility bench (T81): renders A4 text pages in several fonts, sizes and noise levels, runs the
Tesseract CLI with the packaged fast models and reports the character error rate and the time per page.
Run:  python3 scripts/ocr-indic-bench/bench.py [--out results.txt]      (needs tesseract, the tesseract-ocr-<lang> packages,
the fonts named in texts.py, Pillow with raqm, numpy, rapidfuzz and regex). Nothing is downloaded or uploaded."""
import argparse, concurrent.futures as cf, io, os, random, statistics, subprocess, sys, tempfile, time, unicodedata
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np, regex
from PIL import Image, ImageDraw, ImageFilter, ImageFont, features
from rapidfuzz.distance import Levenshtein
from texts import FONTS, TEXTS

assert features.check("raqm"), "Pillow without raqm cannot shape Indic scripts"
A4 = (1654, 2339)          # 200 dpi
MARGIN = 150
TESS = {"kan": "kan", "mal": "mal", "tam": "tam", "tel": "tel", "hin": "hin", "eng": "eng"}

def render(script, font_path, size, seed):
    rnd = random.Random(seed)
    font = ImageFont.truetype(font_path, size, layout_engine=ImageFont.Layout.RAQM)
    img = Image.new("L", A4, 255); d = ImageDraw.Draw(img)
    sentences = TEXTS[script][:]; rnd.shuffle(sentences)
    lines, y, i = [], MARGIN, 0
    gt_lines = []
    while y < A4[1] - MARGIN - size * 2:
        words = []
        # paragraph of 2-3 sentences wrapped to the page width
        para = " ".join(sentences[(i + k) % len(sentences)] for k in range(rnd.choice([2, 3]))); i += 3
        cur = ""
        for w in para.split():
            trial = (cur + " " + w).strip()
            if d.textlength(trial, font=font) > A4[0] - 2 * MARGIN:
                gt_lines.append(cur); d.text((MARGIN, y), cur, font=font, fill=0); y += int(size * 1.6); cur = w
                if y > A4[1] - MARGIN - size * 2: cur = ""; break
            else: cur = trial
        if cur and y <= A4[1] - MARGIN - size * 2:
            gt_lines.append(cur); d.text((MARGIN, y), cur, font=font, fill=0); y += int(size * 1.6)
        y += int(size * 0.9)
    return img, " ".join(gt_lines)

def flatten(img):
    """Divides out the slowly varying light (a large blur of the page) and stretches the contrast: the kind of step the scan filters
    (Auto, Black and white) already do, applied before OCR."""
    arr = np.asarray(img, dtype=np.float32)
    bg = np.asarray(img.filter(ImageFilter.GaussianBlur(40)), dtype=np.float32) + 1
    flat = np.clip(arr / bg * 235, 0, 255)
    lo, hi = np.percentile(flat, 1), np.percentile(flat, 60)
    return Image.fromarray(np.clip((flat - lo) / max(1.0, hi - lo) * 255, 0, 255).astype(np.uint8))

def degrade(img, level, seed):
    if level == "poor+flat": return flatten(degrade(img, "poor", seed))
    rnd = np.random.default_rng(seed)
    if level == "clean": return img
    a = img
    if level in ("phone", "poor", "jpeg"):
        a = a.filter(ImageFilter.GaussianBlur({"phone": 1.0, "poor": 1.4, "jpeg": 0.8}[level]))
    arr = np.asarray(a, dtype=np.float32)
    if level in ("poor",):
        h, w = arr.shape; yy, xx = np.mgrid[0:h, 0:w]
        arr = arr * (0.85 + 0.15 * (xx / w)) * (0.8 + 0.2 * (1 - yy / h)) + 10           # uneven light, a little less contrast
    sd = {"phone": 9, "poor": 16, "jpeg": 6}[level]
    arr = np.clip(arr + rnd.normal(0, sd, arr.shape), 0, 255).astype(np.uint8)
    out = Image.fromarray(arr)
    if level == "poor": out = out.rotate(1.2, resample=Image.BICUBIC, fillcolor=235)
    if level == "jpeg":
        b = io.BytesIO(); out.save(b, "JPEG", quality=30); out = Image.open(io.BytesIO(b.getvalue())).convert("L")
    return out

# Malayalam chillus: the old encoding is consonant + virama + ZWJ, the current one an atomic letter. Models and fonts may use either,
# so both sides are mapped to the atomic letter; remaining ZWJ and ZWNJ are dropped, as is usual when scoring Indic OCR.
CHILLU = {"\u0D23\u0D4D\u200D": "\u0D7A", "\u0D28\u0D4D\u200D": "\u0D7B", "\u0D30\u0D4D\u200D": "\u0D7C",
          "\u0D32\u0D4D\u200D": "\u0D7D", "\u0D33\u0D4D\u200D": "\u0D7E", "\u0D15\u0D4D\u200D": "\u0D7F"}
def norm(s):
    s = unicodedata.normalize("NFC", s)
    for old, new in CHILLU.items(): s = s.replace(old, new)
    s = s.replace("\u200d", "").replace("\u200c", "")
    return " ".join(s.split())
def cer(truth, got):
    t, g = norm(truth), norm(got)
    cp = Levenshtein.distance(t, g) / max(1, len(t))
    tg, gg = regex.findall(r"\X", t), regex.findall(r"\X", g)
    return cp * 100, Levenshtein.distance(tg, gg) / max(1, len(tg)) * 100

def tess(path, lang, psm=6):
    env = dict(os.environ, OMP_THREAD_LIMIT="1")
    t0 = time.perf_counter()
    out = subprocess.run(["tesseract", path, "stdout", "-l", lang, "--psm", str(psm)], capture_output=True, text=True, env=env).stdout
    return out, (time.perf_counter() - t0) * 1000

def job(args):
    script, font, size, level, seed, tmp = args
    img, truth = render(script, font, size, seed)
    img = degrade(img, level, seed)
    p = os.path.join(tmp, f"{script}_{os.path.basename(font)}_{size}_{level}.png"); img.save(p)
    open(p[:-4] + ".txt", "w", encoding="utf-8").write(truth)          # the string that was drawn, for scoring any other engine
    out, ms = tess(p, TESS[script])
    c, g = cer(truth, out)
    return script, os.path.basename(font), size, level, c, g, ms, len(norm(truth))

def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--out"); ap.add_argument("--quick", action="store_true"); ap.add_argument("--keep", help="copy the rendered pages and their truth text here (to score another engine, e.g. ML Kit on a phone)"); a = ap.parse_args()
    log = (lambda s: (print(s), open(a.out, "a", encoding="utf-8").write(s + "\n"))) if a.out else print
    if a.out: open(a.out, "w").close()
    tmp = a.keep or tempfile.mkdtemp(prefix="indicocr"); os.makedirs(tmp, exist_ok=True)
    jobs = []
    for script, fonts in FONTS.items():
        for fi, font in enumerate(fonts):
            for size in (28,):                       # 28 px at 200 dpi is 10 pt body text
                for level in ("clean", "phone", "poor", "poor+flat", "jpeg"): jobs.append((script, font, size, level, 1000 * fi + size, tmp))
            for size in (22, 36):                    # 8 pt small print and 13 pt large print
                for level in ("clean", "phone"): jobs.append((script, font, size, level, 1000 * fi + size, tmp))
    if a.quick: jobs = jobs[::6]
    with cf.ThreadPoolExecutor(max_workers=4) as ex: res = list(ex.map(job, jobs))
    log(f"pages: {len(res)}  engine: {subprocess.run(['tesseract','--version'],capture_output=True,text=True).stdout.splitlines()[0]}  (CER in percent: code points / grapheme clusters)")
    log("\n== CER by script and condition (mean over fonts; 28 px = 10 pt, 22 px = 8 pt, 36 px = 13 pt, A4 at 200 dpi)")
    log("%-4s | %-12s | %6s | %6s | %5s" % ("lang", "condition", "CERcp", "CERgr", "pages"))
    for script in FONTS:
        for size, level in [(28, "clean"), (28, "phone"), (28, "poor"), (28, "poor+flat"), (28, "jpeg"), (22, "clean"), (22, "phone"), (36, "clean"), (36, "phone")]:
            rows = [r for r in res if r[0] == script and r[2] == size and r[3] == level]
            if rows: log("%-4s | %-12s | %6.1f | %6.1f | %5d" % (script, f"{size}px {level}", statistics.mean(r[4] for r in rows), statistics.mean(r[5] for r in rows), len(rows)))
    log("\n== CER by script and font (28 px, clean and phone)")
    for script in FONTS:
        for font in sorted({r[1] for r in res if r[0] == script}):
            rows = [r for r in res if r[0] == script and r[1] == font and r[2] == 28 and r[3] in ("clean", "phone")]
            if rows: log("%-4s | %-34s | CERgr %5.1f" % (script, font, statistics.mean(r[5] for r in rows)))
    # Timing: sequential, one thread, a dense clean page and a phone-quality page, median of 3 runs.
    log("\n== Time per A4 page, one thread (this machine), median of 3; dense page of about 2,000 characters")
    cpu = next((l.split(":")[1].strip() for l in open("/proc/cpuinfo") if l.startswith("model name")), "?")
    log(f"cpu: {cpu}, {os.cpu_count()} cores available (OMP_THREAD_LIMIT=1)")
    for script in FONTS:
        font = FONTS[script][0]
        img, truth = render(script, font, 28, 7); img = degrade(img, "phone", 7)
        p = os.path.join(tmp, f"time_{script}.png"); img.save(p)
        times = sorted(tess(p, TESS[script])[1] for _ in range(3))
        log("%-4s | %6.0f ms | %d characters" % (script, times[1], len(norm(truth))))
main()
