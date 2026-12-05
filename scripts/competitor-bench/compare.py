#!/usr/bin/env python3 -I
"""Competitor scoring kit (R171). Reads what the owner exported from each app; invents nothing.

    python3 -I scripts/competitor-bench/compare.py score --root ~/ScanProCompetitors
    python3 -I scripts/competitor-bench/compare.py selftest

Layout of --root (never committed):
    truth.json                   {"docs": {"a4": {"aspect": 1.414, "text_file": "truth/a4.txt",
                                                   "corners": [[x,y]x4], "ref_size": [w, h]}, ...}}
                                 aspect = long side / short side of the physical page (A4 1.414, ID-1 card 1.586).
                                 corners (optional) = hand-marked outline on the reference photo, ref_size its pixels.
    truth/<doc>.txt             the exact text printed on that page (for OCR CER)
    <app>/<doc>.jpg|png|webp     the app's exported page image, one per document id
    <app>/<doc>.pdf              alternative to an image (first page is used; its text layer is used for CER)
    <app>/multipage5.pdf         the 5-sheet export (size and page count)
    <app>/corners.json           optional {"<doc>": [[x,y]x4]} outline of that app, in the reference photo's pixels
    <app>/app.json               {"taps": n, "seconds": n, "offline": "yes|no", "account": "yes|no|optional",
                                  "ads": "yes|no", "watermark": "yes|no", "price": "...", "version": "..."}
Any file or key that is missing gives "—". Needs Pillow and numpy; pdftotext/pdfinfo (poppler) are optional.
"""
import json
import math
import os
import re
import shutil
import subprocess
import sys
import tempfile

DASH = "—"
IMG_EXT = (".jpg", ".jpeg", ".png", ".webp")
DOC_IDS = ["a4", "receipt", "handwritten", "book", "id_card", "low_light", "cluttered", "glare", "far", "multipage5"]


# ---------- metrics ----------
def canonical(corners):
    cx = sum(p[0] for p in corners) / 4.0
    cy = sum(p[1] for p in corners) / 4.0
    ring = sorted(corners, key=lambda p: math.atan2(p[1] - cy, p[0] - cx))
    s = min(range(4), key=lambda i: ring[i][0] + ring[i][1])
    return [ring[(s + i) % 4] for i in range(4)]


def corner_error_pct(truth, found, ref_size):
    """Largest of the four corner distances, percent of the reference photo's longer side."""
    a, b = canonical(truth), canonical(found)
    d = max(math.hypot(p[0] - q[0], p[1] - q[1]) for p, q in zip(a, b))
    return 100.0 * d / max(ref_size)


def cer(ref, hyp):
    """Character error rate: Levenshtein distance / reference length, whitespace collapsed."""
    ref = " ".join(ref.split())
    hyp = " ".join(hyp.split())
    if not ref:
        return None
    prev = list(range(len(hyp) + 1))
    for i, rc in enumerate(ref, 1):
        cur = [i]
        for j, hc in enumerate(hyp, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (rc != hc)))
        prev = cur
    return prev[-1] / len(ref)


def crop_metrics(img):
    """From an exported page image alone: aspect (long/short), desk visible % (border colour unlike the paper),
    ink at the edge % (content touching the border = possible cut-off text)."""
    import numpy as np
    g = np.asarray(img.convert("L"), dtype=np.float32)
    h, w = g.shape
    aspect = max(w, h) / max(1, min(w, h))
    cy0, cy1, cx0, cx1 = h // 4, 3 * h // 4, w // 4, 3 * w // 4
    paper = float(np.median(g[cy0:cy1, cx0:cx1]))
    t = max(2, int(round(0.03 * min(w, h))))
    border = np.concatenate([g[:t].ravel(), g[-t:].ravel(), g[:, :t].ravel(), g[:, -t:].ravel()])
    desk = 100.0 * float(np.mean(np.abs(border - paper) > 40))
    e = max(1, int(round(0.004 * min(w, h))))
    edge = np.concatenate([g[:e].ravel(), g[-e:].ravel(), g[:, :e].ravel(), g[:, -e:].ravel()])
    ink = 100.0 * float(np.mean(edge < paper - 60))
    return aspect, desk, ink


def first_page_image(path, tmp):
    from PIL import Image
    if path.lower().endswith(".pdf"):
        if not shutil.which("pdftoppm"):
            return None
        subprocess.run(["pdftoppm", "-r", "60", "-f", "1", "-l", "1", "-jpeg", path, os.path.join(tmp, "p")],
                       check=False, capture_output=True)
        outs = sorted(f for f in os.listdir(tmp) if f.startswith("p") and f.endswith(".jpg"))
        if not outs:
            return None
        p = os.path.join(tmp, outs[0])
        im = Image.open(p)
        im.load()
        os.remove(p)
        return im
    im = Image.open(path)
    im.load()
    return im


def pdf_text(path):
    if not shutil.which("pdftotext"):
        return None
    r = subprocess.run(["pdftotext", "-l", "1", path, "-"], capture_output=True, text=True, check=False)
    return r.stdout if r.returncode == 0 else None


def pdf_pages(path):
    if shutil.which("pdfinfo"):
        r = subprocess.run(["pdfinfo", path], capture_output=True, text=True, check=False)
        m = re.search(r"^Pages:\s+(\d+)", r.stdout, re.M)
        if m:
            return int(m.group(1))
    return None


def find_export(app_dir, doc):
    for ext in IMG_EXT + (".pdf",):
        p = os.path.join(app_dir, doc + ext)
        if os.path.isfile(p):
            return p
    return None


# ---------- scoring ----------
def median(xs):
    xs = sorted(xs)
    if not xs:
        return None
    m = len(xs) // 2
    return xs[m] if len(xs) % 2 else (xs[m - 1] + xs[m]) / 2


def score_app(root, app, truth):
    d = os.path.join(root, app)
    docs = truth.get("docs", {})
    out = {"app": app, "found": 0, "n": 0, "aspect_err": [], "desk": [], "ink": [], "corner": [], "cer": {}}
    with tempfile.TemporaryDirectory() as tmp:
        for doc in [x for x in docs if x != "multipage5"]:
            spec = docs[doc]
            out["n"] += 1
            exp = find_export(d, doc)
            if not exp:
                continue
            try:
                im = first_page_image(exp, tmp)
            except Exception:
                im = None
            if im is None:
                continue
            aspect, desk, ink = crop_metrics(im)
            want = spec.get("aspect")
            err = None
            if want:
                err = 100.0 * abs(aspect - want) / want
                out["aspect_err"].append(err)
            out["desk"].append(desk)
            out["ink"].append(ink)
            # found: an export exists and, when the true aspect is known, is within 15 % of it
            if err is None or err <= 15.0:
                out["found"] += 1
            tf = spec.get("text_file")
            if tf and os.path.isfile(os.path.join(root, tf)) and exp.lower().endswith(".pdf"):
                txt = pdf_text(exp)
                if txt is not None and txt.strip():
                    with open(os.path.join(root, tf), encoding="utf-8") as f:
                        c = cer(f.read(), txt)
                    if c is not None:
                        out["cer"][doc] = 100.0 * c
        cj = os.path.join(d, "corners.json")
        if os.path.isfile(cj):
            with open(cj) as f:
                found = json.load(f)
            for doc, spec in docs.items():
                if doc in found and spec.get("corners") and spec.get("ref_size"):
                    out["corner"].append(corner_error_pct(spec["corners"], found[doc], spec["ref_size"]))
    mp = os.path.join(d, "multipage5.pdf")
    out["pdf_kb"] = round(os.path.getsize(mp) / 1024.0, 1) if os.path.isfile(mp) else None
    out["pdf_pages"] = pdf_pages(mp) if os.path.isfile(mp) else None
    aj = os.path.join(d, "app.json")
    out["manual"] = json.load(open(aj)) if os.path.isfile(aj) else {}
    return out


def fmt(v, nd=1, suffix=""):
    return DASH if v is None else f"{v:.{nd}f}{suffix}"


def table(results, truth):
    n_docs = len([x for x in truth.get("docs", {}) if x != "multipage5"])
    head = ("| App | Page found | Aspect err % (median) | Desk visible % (median) | Ink at edge % (median) | "
            "Corner err % (median) | OCR CER % (mean) | Taps | Seconds | PDF 5 pages KB | Offline | Account | Ads | "
            "Watermark | Price |")
    lines = [head, "|" + "---|" * 15]
    for r in results:
        m = r["manual"]
        cers = list(r["cer"].values())
        cer_cell = DASH if not cers else f"{sum(cers) / len(cers):.1f} (n={len(cers)})"
        pdf_cell = DASH if r["pdf_kb"] is None else f"{r['pdf_kb']}" + (
            "" if r["pdf_pages"] in (None, 5) else f" ({r['pdf_pages']} pages, not 5!)")
        found = DASH if not r["n"] or not (r["found"] or r["aspect_err"] or r["desk"]) else f"{r['found']}/{r['n']}"
        lines.append("| " + " | ".join([
            r["app"], found, fmt(median(r["aspect_err"])), fmt(median(r["desk"])), fmt(median(r["ink"]), 2),
            fmt(median(r["corner"]), 2), cer_cell,
            str(m.get("taps", DASH)), str(m.get("seconds", DASH)), pdf_cell, str(m.get("offline", DASH)),
            str(m.get("account", DASH)), str(m.get("ads", DASH)), str(m.get("watermark", DASH)),
            str(m.get("price", DASH))]) + " |")
    return "\n".join(lines) + f"\n\n(n = {n_docs} single-page documents in truth.json)"


def bars(results, key, label, unit, lower_better=True):
    vals = [(r["app"], key(r)) for r in results]
    vals = [(a, v) for a, v in vals if v is not None]
    if not vals:
        return f"{label}: {DASH} (no measured data)"
    top = max(v for _, v in vals) or 1.0
    rows = [f"{label} ({'lower' if lower_better else 'higher'} is better)"]
    for a, v in sorted(vals, key=lambda t: t[1], reverse=not lower_better):
        rows.append(f"  {a:<14} {'#' * max(1, int(round(30 * v / top))):<30} {v:.1f}{unit}")
    return "\n".join(rows)


def summary(results):
    def num(r, k):
        v = r["manual"].get(k)
        return float(v) if isinstance(v, (int, float)) else None
    cer_mean = lambda r: (sum(r["cer"].values()) / len(r["cer"])) if r["cer"] else None
    return "\n\n".join([
        bars(results, lambda r: median(r["corner"]), "Corner error", " %"),
        bars(results, lambda r: median(r["aspect_err"]), "Aspect error", " %"),
        bars(results, cer_mean, "OCR CER", " %"),
        bars(results, lambda r: num(r, "taps"), "Taps to saved PDF", ""),
        bars(results, lambda r: num(r, "seconds"), "Seconds to saved PDF", " s"),
        bars(results, lambda r: r["pdf_kb"], "PDF size, 5 pages", " KB"),
    ])


def run_score(root):
    tp = os.path.join(root, "truth.json")
    if not os.path.isfile(tp):
        sys.exit(f"missing {tp}")
    truth = json.load(open(tp))
    apps = sorted(x for x in os.listdir(root) if os.path.isdir(os.path.join(root, x)) and x != "truth")
    results = [score_app(root, a, truth) for a in apps]
    print("## Measured results\n")
    print(table(results, truth))
    print("\n## Summary (measured data only; a missing value is left out, never filled in)\n")
    print("```\n" + summary(results) + "\n```")
    return results


# ---------- self-test ----------
def _page_image(path, size, pad, text_rows=True, edge_ink=False):
    from PIL import Image, ImageDraw
    w, h = size
    im = Image.new("RGB", (w, h), (90, 70, 50))  # desk
    dr = ImageDraw.Draw(im)
    dr.rectangle([pad, pad, w - pad - 1, h - pad - 1], fill=(240, 240, 235))
    if text_rows:
        for y in range(pad + 30, h - pad - 30, 24):
            dr.rectangle([pad + 30, y, w - pad - 30, y + 6], fill=(20, 20, 20))
    if edge_ink:
        dr.rectangle([pad, pad, pad + 1, h - pad - 1], fill=(0, 0, 0))
    im.save(path)


def _text_pdf(path, text, pages=1):
    objs = ["<< /Type /Catalog /Pages 2 0 R >>"]
    kids = " ".join(f"{4 + 2 * i} 0 R" for i in range(pages))
    objs.append(f"<< /Type /Pages /Kids [{kids}] /Count {pages} >>")
    objs.append("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
    for i in range(pages):
        objs.append("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents %d 0 R "
                    "/Resources << /Font << /F1 3 0 R >> >> >>" % (5 + 2 * i))
        stream = f"BT /F1 12 Tf 50 780 Td ({text}) Tj ET"
        objs.append(f"<< /Length {len(stream)} >>\nstream\n{stream}\nendstream")
    out = b"%PDF-1.4\n"
    offs = []
    for i, o in enumerate(objs, 1):
        offs.append(len(out))
        out += f"{i} 0 obj\n{o}\nendobj\n".encode()
    x = len(out)
    out += f"xref\n0 {len(objs) + 1}\n0000000000 65535 f \n".encode()
    for o in offs:
        out += f"{o:010d} 00000 n \n".encode()
    out += f"trailer\n<< /Size {len(objs) + 1} /Root 1 0 R >>\nstartxref\n{x}\n%%EOF\n".encode()
    open(path, "wb").write(out)


def selftest():
    ok = True

    def check(name, cond):
        nonlocal ok
        print(("PASS " if cond else "FAIL ") + name)
        ok = ok and cond

    check("cer identical = 0", cer("hello world", "hello  world") == 0)
    check("cer one substitution of 10 = 0.1", abs(cer("abcdefghij", "abcdefghiX") - 0.1) < 1e-9)
    ref = [[100, 100], [900, 110], [890, 700], [95, 690]]
    shifted = [[p[0] + 10, p[1]] for p in ref[2:] + ref[:2]]  # other start corner, 10 px off
    check("corner error 10 px of 1000 = 1 %", abs(corner_error_pct(ref, shifted, [1000, 800]) - 1.0) < 1e-6)

    with tempfile.TemporaryDirectory() as root:
        os.makedirs(os.path.join(root, "truth"))
        text = "The quick brown fox jumps over the lazy dog"
        open(os.path.join(root, "truth", "a4.txt"), "w").write(text)
        truth = {"docs": {"a4": {"aspect": 1.414, "text_file": "truth/a4.txt", "corners": ref, "ref_size": [1000, 800]},
                          "id_card": {"aspect": 1.586}, "multipage5": {}}}
        json.dump(truth, open(os.path.join(root, "truth.json"), "w"))
        good, loose = os.path.join(root, "good"), os.path.join(root, "loose")
        os.makedirs(good)
        os.makedirs(loose)
        _page_image(os.path.join(good, "a4.png"), (700, 990), 0)          # tight crop, aspect 1.414
        _page_image(os.path.join(good, "id_card.png"), (792, 500), 0)     # 1.584
        _page_image(os.path.join(loose, "a4.png"), (700, 990), 90)        # desk all round
        _page_image(os.path.join(loose, "id_card.png"), (500, 500), 0, edge_ink=True)  # wrong aspect
        _text_pdf(os.path.join(good, "multipage5.pdf"), text, 5)
        json.dump({"a4": [[p[0] + 5, p[1]] for p in ref]}, open(os.path.join(good, "corners.json"), "w"))
        json.dump({"taps": 4, "seconds": 18.5, "offline": "yes", "account": "no", "ads": "no",
                   "watermark": "no", "price": "free"}, open(os.path.join(good, "app.json"), "w"))
        _text_pdf(os.path.join(root, "good", "a4.pdf"), text)
        os.remove(os.path.join(good, "a4.png"))   # good's a4 is the text PDF (rendered, white page)
        res = {r["app"]: r for r in (score_app(root, a, truth) for a in ("good", "loose"))}
        g, lo = res["good"], res["loose"]
        check("loose: desk visible detected (> 50 %)", lo["desk"] and lo["desk"][0] > 50)
        check("loose: wrong aspect is not found", lo["found"] == 1)
        check("loose: ink at edge detected", len(lo["ink"]) == 2 and lo["ink"][1] > 1)
        if shutil.which("pdftotext"):
            check("good: CER from text layer is 0", g["cer"].get("a4") == 0.0)
            check("good: 5 pages counted", g["pdf_pages"] == 5 if shutil.which("pdfinfo") else True)
        check("good: corner error 0.5 % (5 px of 1000)", g["corner"] and abs(g["corner"][0] - 0.5) < 1e-6)
        check("good: PDF size measured", g["pdf_kb"] is not None and g["pdf_kb"] > 0)
        check("loose: nothing invented (no CER, no size, no manual)", not lo["cer"] and lo["pdf_kb"] is None
              and not lo["manual"])
        t = table([g, lo], truth)
        loose_row = [ln for ln in t.splitlines() if ln.startswith("| loose")][0]
        check("table: unmeasured cells are a dash",
              loose_row.split("|")[7:16].count(" — ") >= 7 and "None" not in t)
        check("summary: bars only for measured apps",
              "loose" not in bars([g, lo], lambda r: r["pdf_kb"], "x", "") and "good" in summary([g, lo]))
        check("summary: nothing measured gives a dash", DASH in bars([lo], lambda r: r["pdf_kb"], "x", ""))
    print("SELFTEST " + ("OK" if ok else "FAILED"))
    return ok


if __name__ == "__main__":
    a = sys.argv[1:]
    if a[:1] == ["selftest"]:
        sys.exit(0 if selftest() else 1)
    if a[:1] == ["score"] and "--root" in a:
        run_score(os.path.expanduser(a[a.index("--root") + 1]))
    else:
        sys.exit(__doc__)
