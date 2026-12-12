# Training data sources for the page-corner finder (T119, 2026-12-05)

Research only. Nothing was downloaded or committed. Question: which public real-photo document sets may a **paid
commercial app** legally use to **train a shipped model**, to lift "real photos under 2% corner error" (83% DocScanner
val / 67% held-out / 5 of 14 owner photos; see `scripts/scan-bench/results/t95-`, `t103-`, `t106-summary.txt`) to 90%?

Not legal advice. "Checked" = licence read on the source page or API this session; "reported" = seen only in a search
snippet or third-party page and must be re-read before any download.

## Result in one paragraph

Only **two** sets are usable today: **SmartDoc 2015 Challenge 1** (CC BY 4.0, about 24,000 video frames with 4-corner
labels) and **CORD v2** (CC BY 4.0, 1,000 receipt images with a receipt `roi` quad). Both are narrow: SmartDoc is 30
A4 sheets on a handful of desks filmed with one tablet, so its 24,000 frames are worth far fewer independent photos;
CORD is receipts only and its `roi` is blank on some images. They will help flat pages on desks and receipts, but they
do not cover the owner-photo failures (books, ID cards, glossy, shadows, cluttered tables). **Public data alone is
unlikely to reach 90%**; the owner's own photos remain the main lever, and the permission requests below are the only
route to large varied real sets.

## Usable (licence yes, real photos, corner labels) — ranked

| # | Set | URL | Size | Content | Labels | Backgrounds | Licence | Commercial training | Download |
|---|-----|-----|------|---------|--------|-------------|---------|---------------------|----------|
| 1 | SmartDoc 2015 Ch. 1 | https://zenodo.org/records/1230218 (site: sites.google.com/site/icdar15smartdoc/challenge-1/dataset) | 120-150 clips, about 24,000 Full HD frames | Real hand-held video (Google Nexus 7) of 30 printed A4 documents, 6 types | 4 corners per frame (XML) | Shot by the authors on real desks (4-5 scenes, one cluttered); no third-party texture set | **CC BY 4.0** (checked: Zenodo API `cc-by-4.0`, and the challenge site). Cite the ICDAR 2015 SmartDoc paper; authors ask for a courtesy e-mail | **yes** | 1.5 GB (+21 MB sample) |
| 2 | CORD v2 | https://github.com/clovaai/cord, https://huggingface.co/datasets/naver-clova-ix/cord-v2 | 1,000 images (800/100/100) | Indonesian shop and restaurant receipts; phone photos (not confirmed on the page this session: inspect before use) | `roi` = 4 corners of the receipt; blank `roi` means the whole image, so filter those out | Real shop/hand/table backgrounds, taken by the collectors | **CC BY 4.0** (checked on both pages) | **yes** | 2.3 GB |

Total usable: 2 sets, about 25,000 labelled images (24,000 highly correlated frames + up to 1,000 receipts).
Attribution for both must go into `tools/licences/` and the in-app licences screen if a model trained on them ships.
Use SmartDoc by sampling (e.g. every 10th frame, about 2,400) and split by document/background, not by frame.

## Unclear — unusable until written permission

| Set | URL | Content / labels | Why unclear |
|-----|-----|------------------|-------------|
| MIDV-500 / MIDV-2019 | ftp://smartengines.com/midv-500/, arXiv 1807.05786 | 500 (+200) real phone clips of 50 ID documents, quad per frame | No dataset licence found. Paper says only that the source ID images (Wikimedia Commons) are public domain or attribution licences, listed per document. The photos themselves carry no stated licence |
| MIDV-2020 | https://l3i-share.univ-lr.fr/MIDV2020/midv2020.html | 1,000 clips + 1,000 photos + 1,000 scans of mock IDs, quads; 124 GB | Licence must be accepted through a form (text not public). Reported as CC BY-SA 2.5 (La Rochelle catalogue, SIDTD paper); a Roboflow mirror says CC BY 4.0. Share-alike plus generated faces from Generated Photos: effect on a shipped model is unsettled |
| DIW (PaperEdge) | https://github.com/cvlab-stonybrook/PaperEdge | About 5,000 real photos of warped documents with page masks; 2.13 GB | Repo is MIT, but nothing says MIT covers the photos |
| WarpDoc | https://sg-vilab.github.io/event/warpdoc/ | 1,020 real camera photos of warped documents | No licence on the page |
| DocUNet benchmark | www3.cs.stonybrook.edu/~cvl/docunet.html | 130 real photos of 65 documents | No licence stated; evaluation set |
| DocReal | WACV 2024 paper | Real photos with scanned pairs | No licence found |
| Doc3D | https://github.com/cvlab-stonybrook/doc3D-dataset | 100k **renders** (not photos); backgrounds/textures from mixed sources | Repo MIT, data terms not stated; renders anyway |
| Roboflow "document boundary detection" | universe.roboflow.com/document-qagls/document-boundary-detection-8yt6t | 129 images, instance masks | Reported CC BY 4.0, but the uploader's right to the photos cannot be verified (page blocked to this session). Same caution for every Roboflow/Kaggle upload: the licence tag is the uploader's claim |
| Open Images V7 (Book, Poster, Envelope and similar classes) | https://storage.googleapis.com/openimages/web/index.html | Flickr photos, **boxes only** (no corners) | Annotations CC BY 4.0; images "listed as" CC BY 2.0 and Google gives no warranty per image. Would need our own corner labels |
| Kaggle receipt/document sets (e.g. `kartikdullet/receipt-dataset-yolo`, `humansintheloop/arabic-documents-ocr-dataset` reported CC0) | kaggle.com | Boxes or OCR labels, no page corners | Licence or provenance not verified; no corner labels |

## Not usable

| Set | Reason |
|-----|--------|
| DocScanner, UVDoc, DocQuadNet | Already blocked (CC BY-NC; DTD research-only backgrounds) |
| Inv3D | CC BY-NC-SA 4.0 (checked via KIT record); renders |
| Karya document-warping (226,864 real photos of books and newspapers) | BY-NC-SA-FS 1.0, non-commercial; no corner labels. A commercial licence is offered by e-mail |
| FUNSD | Non-commercial research and education only (checked); scans, no page boundary |
| SROIE, DocLayNet, RVL-CDIP family | Flat scans, no page boundary to learn |
| Kaggle `trainingdatapro/ocr-receipts-text-detection` | CC BY-NC-ND 4.0 |
| Appen Japanese document OCR | CC BY-SA 4.0 (reported), no corner labels |

Not checked this session (no result found): WildReceipt, BID (Brazilian IDs), Brno Mobile OCR, COCO-Text / scene-text
sets (these label text, not page corners).

## Recommendation

1. Add SmartDoc Ch. 1 (sub-sampled) and the CORD images with a non-blank `roi` to the T106 licence-clean training mix;
   keep DocScanner val and owner-test as held-out measures only. Expect a gain on flat pages and receipts, not on
   books, cards or glossy pages.
2. Keep collecting owner photos (ROADMAP_2_0 step 1 asks for about 30 more); a few hundred varied labelled owner
   photos are worth more than SmartDoc's 24,000 near-duplicate frames.
3. Ask for written permission (e-mail, kept in `tools/licences/`), in this order:
   - **Smart Engines** (MIDV-500/2019/2020): commercial training of a shipped corner model; this is the only large
     real ID-card set.
   - **CVLab Stony Brook** (DIW, DocUNet benchmark, Doc3D): confirm whether the MIT licence covers the DIW photos.
   - **WarpDoc authors** (SG-VILAB) and **DocScanner authors** (commercial exception to CC BY-NC).
   - **Karya** (`givework@karya.in`): price of a commercial licence; photos would still need corner labels.
4. Before any download: re-read the licence on the source page, save a copy with the date, and record the URL and
   licence per set as `t106-backgrounds.txt` does for backgrounds.

## Update 2026-12-10 (F549): SmartDoc 2015 used as a bench set

SmartDoc 2015 Challenge 1 (CC BY 4.0, rechecked on the Zenodo API) is now a **bench** set in `scripts/scan-bench` (`smartdoc`
mode, `fetch-smartdoc.py`), not a training set. A learned finder trained on SmartDoc and CORD (T121) scored 81/112 on DocScanner
dev against 97/112 for the classical detector, would add model size, and SmartDoc's 24,000 frames are near-duplicates of 30
sheets on 5 desks, so it was used to find where the classical detector fails (far, tilted and blurred pages; a desk outline
that hid a faint white page). Measured effect: `AUDIT_FINDINGS.md` F549. Credit if ever shipped or published: Burie et al.,
"ICDAR 2015 Competition on Smartphone Document Capture and OCR (SmartDoc)".
