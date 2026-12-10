#!/usr/bin/env python3 -I
"""Fetch SmartDoc 2015 Challenge 1 (ICDAR 2015, CC BY 4.0) for the scan-bench and cut frames from its videos.

Usage: python3 -I fetch-smartdoc.py [stride=25]

Downloads https://zenodo.org/records/1230218 (testDataset.tar.gz, about 1.5 GB), checks it against the MD5 Zenodo
publishes, unpacks it, and writes every `stride`-th frame of each hand-held video of a printed A4 document as a JPEG with
its four labelled corners in datasets/smartdoc2015/truth.csv (pixels of the 1920x1080 frame, top left first, clockwise).
Frames the authors marked "rejected" are skipped. Needs ffmpeg on the PATH.

The data is BENCH ONLY here and is never committed (datasets/*/ is git-ignored). The licence (CC BY 4.0) would also allow
training a shipped model if the credit is kept: Burie et al., "ICDAR 2015 Competition on Smartphone Document Capture and
OCR (SmartDoc)", ICDAR 2015. See docs/TRAINING_DATA_SOURCES.md.
"""
import csv, hashlib, json, os, re, subprocess, sys, tarfile, urllib.request
import xml.etree.ElementTree as ET

RECORD = "https://zenodo.org/api/records/1230218"
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "datasets", "smartdoc2015")
stride = 25
for a in sys.argv[1:]:
    if a.startswith("stride="):
        stride = int(a.split("=", 1)[1])


def md5(path):
    h = hashlib.md5()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


os.makedirs(ROOT, exist_ok=True)
meta = json.load(urllib.request.urlopen(RECORD, timeout=60))
if meta["metadata"]["license"]["id"] != "cc-by-4.0":
    sys.exit("licence is no longer CC BY 4.0 on Zenodo: stop and re-read it before using this set")
entry = next(f for f in meta["files"] if f["key"] == "testDataset.tar.gz")
archive = os.path.join(ROOT, "full.tar.gz")
if not os.path.isfile(archive) or md5(archive) != entry["checksum"].split(":", 1)[1]:
    print("downloading", entry["key"], entry["size"] // 10**6, "MB")
    urllib.request.urlretrieve(entry["links"]["self"], archive)
    if md5(archive) != entry["checksum"].split(":", 1)[1]:
        sys.exit("MD5 differs from Zenodo's: refusing to use the download")
print("archive OK (MD5 matches Zenodo)")

unpacked = os.path.join(ROOT, "full")
if not os.path.isdir(unpacked):
    with tarfile.open(archive) as t:
        t.extractall(unpacked, filter="data")

videos = {}
truths = {}
for dirpath, _, names in os.walk(unpacked):
    for n in names:
        p = os.path.join(dirpath, n)
        base = n.split(".")[0]
        bg = re.search(r"(background\d+)", p)
        if not bg:
            continue
        if n.endswith(".avi") or n.endswith(".mp4"):
            videos[(bg.group(1), base)] = p
        elif n.endswith(".gt.xml"):
            truths[(bg.group(1), base)] = p
print(len(videos), "videos,", len(truths), "ground-truth files")

frames_dir = os.path.join(ROOT, "frames")
os.makedirs(frames_dir, exist_ok=True)
rows = []
for key in sorted(videos):
    if key not in truths:
        continue
    bg, doc = key
    quads = {}
    for fr in ET.parse(truths[key]).getroot().iter("frame"):
        if fr.get("rejected") == "true":
            continue
        pts = {p.get("name"): (float(p.get("x")), float(p.get("y"))) for p in fr.iter("point")}
        if len(pts) == 4:
            quads[int(fr.get("index"))] = pts
    stem = os.path.join(frames_dir, f"{bg}_{doc}_%04d.jpg")
    # ffmpeg's frame counter n is 0-based; the ground truth's index is 1-based.
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", videos[key], "-vf", f"select='not(mod(n\\,{stride}))'",
                    "-vsync", "vfr", "-q:v", "3", stem], check=True)
    k = 1
    while os.path.isfile(stem % k):
        n = (k - 1) * stride
        q = quads.get(n + 1)
        if q:
            rows.append([os.path.basename(stem % k), bg, doc, n + 1] + [round(v, 2) for name in ("tl", "tr", "br", "bl") for v in q[name]])
        else:
            os.remove(stem % k)
        k += 1

with open(os.path.join(ROOT, "truth.csv"), "w", newline="") as f:
    w = csv.writer(f)
    w.writerow(["file", "background", "document", "frame", "tlx", "tly", "trx", "try", "brx", "bry", "blx", "bly"])
    w.writerows(rows)
print(len(rows), "frames with corner labels written to", os.path.join(ROOT, "truth.csv"))
