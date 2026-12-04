#!/usr/bin/env python3
"""Blind A/B kit (T88). ScanPro's default look against one other app, same photos, owner picks left or right per pair.

  ab_kit.py prepare --photos DIR --other DIR --out DIR [--look-dir DIR] [--seed N]
  ab_kit.py score   --out DIR --choices FILE
  ab_kit.py selftest

prepare  runs `scripts/scan-bench` (`look`) on the labelled real-photo folder (T76 format: photos + labels.json), reads the
         other app's exports from --other (same file names, any extension, e.g. IMG_1.jpg -> IMG_1.png), and writes
         OUT/sheet.html (+ OUT/images/, anonymous names) and OUT/key.json (which side is ScanPro; keep it away from the judge).
sheet    open OUT/sheet.html in a browser (double-click; it loads nothing from the network). Pick Left, Right or Can't tell
         per pair (keys: left arrow, right arrow, down arrow; Backspace goes back), then "Save choices.json".
score    reads the choices and the key and writes OUT/scores/score_<scene>.json (+ score_all.json): per scene type, how often
         ScanPro was picked, the other app, and ties.
Photos and exports are never committed: OUT, --photos and --other must stay outside git (see .gitignore).
Standard library only."""
import argparse, json, os, random, shutil, subprocess, sys, tempfile, zlib, struct, html

HERE = os.path.dirname(os.path.abspath(__file__))
BENCH = os.path.normpath(os.path.join(HERE, "..", "scan-bench"))
EXTS = (".jpg", ".jpeg", ".png", ".webp")


def find_other(other_dir, stem):
    for ext in EXTS:
        for e in (ext, ext.upper()):
            p = os.path.join(other_dir, stem + e)
            if os.path.isfile(p):
                return p
    return None


def run_bench(photos, look_dir):
    cmd = ["gradle", "-q", "run", "--args=look photos=%s dir=%s" % (os.path.abspath(photos), os.path.abspath(look_dir))]
    r = subprocess.run(cmd, cwd=BENCH)
    if r.returncode:
        sys.exit("scan-bench look failed (needs JDK 17+ and Gradle 8; see scripts/scan-bench/README.md)")


def prepare(photos, other, out, look_dir=None, seed=None):
    if look_dir is None:
        look_dir = os.path.join(out, "scanpro_look")
        os.makedirs(look_dir, exist_ok=True)
        run_bench(photos, look_dir)
    with open(os.path.join(look_dir, "look.json")) as f:
        entries = json.load(f)["photos"]
    seed = seed if seed is not None else random.SystemRandom().randrange(1 << 30)
    rng = random.Random(seed)
    img_dir = os.path.join(out, "images")
    os.makedirs(img_dir, exist_ok=True)
    pairs, missing = [], []
    for e in entries:
        mine = os.path.join(look_dir, e["stem"] + ".jpg")
        theirs = find_other(other, e["stem"])
        if theirs is None or not os.path.isfile(mine):
            missing.append(e["file"])
            continue
        pairs.append((e, mine, theirs))
    rng.shuffle(pairs)
    key, sheet = [], []
    for i, (e, mine, theirs) in enumerate(pairs, 1):
        scan_left = rng.random() < 0.5
        a, b = (mine, theirs) if scan_left else (theirs, mine)
        names = []
        for side, src in (("l", a), ("r", b)):
            name = "p%03d_%s%s" % (i, side, os.path.splitext(src)[1].lower())
            shutil.copyfile(src, os.path.join(img_dir, name))
            names.append(name)
        key.append({"id": i, "scene": e["scene"], "scanproSide": "L" if scan_left else "R", "file": e["file"],
                    "pageFound": e.get("pageFound")})
        sheet.append({"id": i, "left": "images/" + names[0], "right": "images/" + names[1]})
    with open(os.path.join(out, "sheet.html"), "w") as f:
        f.write(SHEET.replace("__PAIRS__", json.dumps(sheet)))
    with open(os.path.join(out, "key.json"), "w") as f:
        json.dump({"seed": seed, "pairs": key}, f, indent=1)
    print("%d pairs in %s/sheet.html; key (private): %s/key.json" % (len(pairs), out, out))
    if missing:
        print("no export from the other app for %d photo(s): %s" % (len(missing), ", ".join(missing)))
    return len(pairs), missing


def score(out, choices_file):
    with open(os.path.join(out, "key.json")) as f:
        key = {p["id"]: p for p in json.load(f)["pairs"]}
    with open(choices_file) as f:
        choices = json.load(f)["choices"]
    per = {}
    for pid, side in choices.items():
        p = key[int(pid)]
        r = per.setdefault(p["scene"], {"scanpro": 0, "other": 0, "tie": 0})
        if side == "T":
            r["tie"] += 1
        elif side == p["scanproSide"]:
            r["scanpro"] += 1
        else:
            r["other"] += 1
    total = {"scanpro": 0, "other": 0, "tie": 0}
    sdir = os.path.join(out, "scores")
    os.makedirs(sdir, exist_ok=True)
    for scene, r in per.items():
        n = sum(r.values())
        r.update(pairs=n, scanproShare=round(r["scanpro"] / n, 3), scanproOrTieShare=round((r["scanpro"] + r["tie"]) / n, 3),
                 unjudged=sum(1 for p in key.values() if p["scene"] == scene) - n)
        for k in total:
            total[k] += r[k]
        with open(os.path.join(sdir, "score_%s.json" % scene), "w") as f:
            json.dump({"scene": scene, **r}, f, indent=1)
    n = sum(total.values())
    with open(os.path.join(sdir, "score_all.json"), "w") as f:
        json.dump({"pairs": n, **total, "scanproShare": round(total["scanpro"] / n, 3) if n else None, "byScene": per}, f, indent=1)
    for scene, r in sorted(per.items()):
        print("%-12s ScanPro %d, other %d, tie %d (of %d)" % (scene, r["scanpro"], r["other"], r["tie"], r["pairs"]))
    return per, total


def _png(path, w, h, rgb):
    raw = b"".join(b"\x00" + bytes(rgb) * w for _ in range(h))
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


def selftest():
    """Synthetic images, no bench run: prepare -> simulated judge -> score, with the checks that matter for a blind test."""
    tmp = tempfile.mkdtemp(prefix="abkit")
    try:
        look, other, out = (os.path.join(tmp, d) for d in ("look", "other", "out"))
        os.makedirs(look); os.makedirs(other)
        scenes = {"document": 6, "receipt": 4, "book": 3}
        entries, truth_scanpro_wins = [], {}
        n = 0
        for scene, count in scenes.items():
            for k in range(count):
                n += 1
                stem = "%s_%02d" % (scene, k)
                _png(os.path.join(look, stem + ".jpg"), 8, 8, (200, 10 + n, 10))   # not a real JPEG: only copied
                _png(os.path.join(other, stem + ".png"), 8, 8, (10, 200, 10 + n))
                entries.append({"file": stem + ".jpg", "stem": stem, "scene": scene, "pageFound": True})
        # one photo the other app has no export for
        entries.append({"file": "missing.jpg", "stem": "missing", "scene": "book", "pageFound": False})
        with open(os.path.join(look, "look.json"), "w") as f:
            json.dump({"photos": entries}, f)
        count, missing = prepare(None, other, out, look_dir=look, seed=7)
        assert count == 13 and missing == ["missing.jpg"], "pairs and missing exports"
        sheet = open(os.path.join(out, "sheet.html")).read()
        assert "http://" not in sheet and "https://" not in sheet and "fetch(" not in sheet and "XMLHttpRequest" not in sheet, "sheet has no network access"
        assert "scanpro" not in sheet.lower().replace("scanpro_", "") and "key.json" not in sheet, "sheet does not reveal which side is ScanPro"
        assert not any("scanpro" in x.lower() or "other" in x.lower() for x in os.listdir(os.path.join(out, "images"))), "image names are anonymous"
        key = json.load(open(os.path.join(out, "key.json")))["pairs"]
        assert {p["scanproSide"] for p in key} == {"L", "R"}, "both sides are used"
        # same seed, same sheet; another seed, another order
        out2 = os.path.join(tmp, "out2"); prepare(None, other, out2, look_dir=look, seed=7)
        assert json.load(open(os.path.join(out2, "key.json"))) == json.load(open(os.path.join(out, "key.json"))), "seed is reproducible"
        # simulated judge: always prefers the ScanPro image in documents, the other in receipts, ties in books
        choices = {}
        for p in key:
            other_side = "R" if p["scanproSide"] == "L" else "L"
            choices[str(p["id"])] = {"document": p["scanproSide"], "receipt": other_side, "book": "T"}[p["scene"]]
        cf = os.path.join(tmp, "choices.json"); json.dump({"choices": choices}, open(cf, "w"))
        per, total = score(out, cf)
        assert per["document"]["scanpro"] == 6 and per["document"]["other"] == 0, "document scores"
        assert per["receipt"]["other"] == 4 and per["receipt"]["scanpro"] == 0, "receipt scores"
        assert per["book"]["tie"] == 3 and per["book"]["scanproShare"] == 0.0, "book ties"
        assert total == {"scanpro": 6, "other": 4, "tie": 3}, "totals"
        for scene in scenes:
            assert os.path.isfile(os.path.join(out, "scores", "score_%s.json" % scene)), "score file per scene"
        print("selftest ok: 13 pairs, sheet offline and blind, seed reproducible, score file per scene type")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


SHEET = """<!doctype html><html lang="en-GB"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Which scan looks better?</title><style>
body{margin:0;font:16px system-ui,sans-serif;background:#111;color:#eee}header{padding:10px 16px;display:flex;gap:12px;align-items:center;flex-wrap:wrap}
.pair{display:flex;gap:8px;padding:0 8px;height:calc(100vh - 130px)}.side{flex:1;display:flex;align-items:center;justify-content:center;background:#222;border:3px solid transparent;border-radius:8px;min-width:0}
.side.on{border-color:#4cd964}.side img{max-width:100%;max-height:100%;object-fit:contain}
button{font:inherit;padding:10px 18px;border-radius:8px;border:0;background:#333;color:#eee;cursor:pointer}button:hover{background:#444}
</style></head><body><header><b id="n"></b><button id="L">Left (&larr;)</button><button id="T">Can't tell (&darr;)</button><button id="R">Right (&rarr;)</button>
<button id="B">Back</button><button id="S">Save choices.json</button><span id="m"></span></header><div class="pair"><div class="side" id="a"><img id="ai"></div><div class="side" id="b"><img id="bi"></div></div>
<script>
var P=__PAIRS__,C={},i=0;function show(){if(i>=P.length){document.getElementById('n').textContent='All '+P.length+' judged: save the file';return}
document.getElementById('n').textContent='Pair '+(i+1)+' of '+P.length;document.getElementById('ai').src=P[i].left;document.getElementById('bi').src=P[i].right;
document.getElementById('a').className='side'+(C[P[i].id]=='L'?' on':'');document.getElementById('b').className='side'+(C[P[i].id]=='R'?' on':'')}
function pick(s){if(i>=P.length)return;C[P[i].id]=s;i++;show()}
document.getElementById('L').onclick=function(){pick('L')};document.getElementById('R').onclick=function(){pick('R')};document.getElementById('T').onclick=function(){pick('T')};
document.getElementById('B').onclick=function(){if(i>0){i--;show()}};
document.getElementById('S').onclick=function(){var b=new Blob([JSON.stringify({choices:C},null,1)],{type:'application/json'});var a=document.createElement('a');a.href=URL.createObjectURL(b);a.download='choices.json';a.click();document.getElementById('m').textContent=Object.keys(C).length+' of '+P.length+' judged'};
document.onkeydown=function(e){if(e.key=='ArrowLeft')pick('L');else if(e.key=='ArrowRight')pick('R');else if(e.key=='ArrowDown')pick('T');else if(e.key=='Backspace'){if(i>0){i--;show()}}};
show();
</script></body></html>
"""

if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    p = sub.add_parser("prepare"); p.add_argument("--photos", required=True); p.add_argument("--other", required=True)
    p.add_argument("--out", required=True); p.add_argument("--look-dir"); p.add_argument("--seed", type=int)
    s = sub.add_parser("score"); s.add_argument("--out", required=True); s.add_argument("--choices", required=True)
    sub.add_parser("selftest")
    a = ap.parse_args()
    if a.cmd == "selftest":
        selftest()
    elif a.cmd == "prepare":
        prepare(a.photos, a.other, a.out, a.look_dir, a.seed)
    else:
        score(a.out, a.choices)
