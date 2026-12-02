# Page detector training kit (ML_DETECTION_PLAN.md, phases 0 and 1)

Tools to build ScanPro's own small document detector: is a page, book or ID card in view, where are its corners, and
where is a book's middle fold. Training needs a GPU (Google Colab, owner's decision 2026-12-02); everything else runs
on any computer. Not part of the app build; the app does not use the model yet (Phase 2).

| File | What it does |
|---|---|
| `generate.py` | Synthetic scenes with exact labels: pages, receipts, ID cards, open books (curved, gutter shadow) on desks, plus empty desks with clutter (laptop, keyboard, phone, tablet showing a page, mug, notebook cover). Shadows, uneven light, glare, colour cast, blur, noise, JPEG, fingers over an edge. `--preview` draws the true outline. |
| `import_labelstudio.py` | Real photos labelled in Label Studio (run locally) to `labels.jsonl`; `--split` makes train/val/test. The labelling setup is in the file's header. |
| `labels.py` | The label format (one JSON line per image) and the corner-order rule the app must also use. |
| `model.py` | The network: MobileNetV3-Small (minimalistic) with a small decoder, 256 x 256 input, outputs class, page mask and 6 heatmaps (4 corners, 2 spine ends); losses that do not depend on which corner is called first. About 0.58 M parameters. |
| `train.py` | Training with augmentation (quarter turns, flips, zoom, colour); BatchNorm statistics are recomputed before each validation so checkpoints work in inference mode. `--resume` continues after adding photos. |
| `export.py` | TFLite: `page_detector_int8.tflite` (uint8 input, about 0.8 MB) and an fp16 reference, plus `page_detector.json` describing input and outputs; prints the int8 drift. |
| `predict.py` | Runs a `.keras` or `.tflite` model over a folder, writes predictions; `--draw` saves pictures. |
| `score.py` | The plan's targets: found, false outlines, corner error (median, 95th percentile), IoU, class, spine, time. `--by-class` adds a line per class, `--min-area 0.12` leaves out documents smaller than the app's classical minimum, `--worst 20` lists the photos to look at first. Exit code 1 when a target is missed. |
| `combine.py` | Prototype of the Phase 2 rule: the model decides presence and rough place, the classical detector's corners are used where the two outlines agree (IoU 0.7 or more). |
| `train_colab.ipynb` | Steps 1 to 4 on Colab, reading and writing only `MyDrive/scanpro-ml`. |

The current classical detector's predictions in the same format come from the desktop benchmark:

```bash
cd scripts/scan-bench && gradle -q run --args="images=/path/to/test out=/path/to/classical.jsonl"
```

## Local run (CPU, for checking changes)

```bash
python3 -m venv venv && venv/bin/pip install -r requirements.txt
venv/bin/python generate.py --out data/synth --count 400
venv/bin/python train.py --data data/synth --epochs 1 --steps 5 --batch 8 --no-pretrained --out runs/smoke
venv/bin/python export.py --model runs/smoke/best.keras --calib data/synth --count 50 --out runs/smoke
venv/bin/python predict.py --model runs/smoke/page_detector_int8.tflite --images data/synth --out runs/smoke/pred.jsonl
venv/bin/python score.py --labels data/synth/labels.jsonl --pred runs/smoke/pred.jsonl
```

## Rules

- Offline-first: no upload service. Real photos stay on the owner's machine or the owner's own Drive and are never
  committed; only the trained model and a few small test images go into the repository.
- Licences: TensorFlow, Keras (including the MobileNetV3 ImageNet weights) and OpenCV are Apache 2.0; Label Studio
  Community is Apache 2.0. Public datasets (SmartDoc, MIDV, DocUNet) need a licence check before use.
- Synthetic scores are a sanity check only. Shipping is decided on the real test set (plan section 2 and Phase 4).

## Inference contract for the app (Phase 2)

Letterbox the frame (longer side to 256, image at top-left, pad right and bottom with 0), RGB uint8; the export pins the
input's quantisation to scale 1 and zero point 0 (recorded in `page_detector.json`), so the bytes go in unchanged. Read outputs from
the TFLite signature `serving_default`: `cls` (none, page, book, id_card), `heat` (64 x 64 x 6) and `mask` (64 x 64).
Decode each heat channel with a soft-argmax in a 5 x 5 window round its peak (`model.decode_heat`): soft-argmax over
the whole map is kept out of the int8 model because 8-bit softmax over 4,096 cells collapses to zero. Sort the four
corners with `labels.canonical_order`.
