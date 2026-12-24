# Page detector training kit (docs/ml/ML_DETECTION_PLAN.md, phases 0 and 1)

Tools to build ScanPro's own small document detector: is a page, book or ID card in view, where are its corners, and
where is a book's middle fold. Training needs a GPU (Google Colab, owner's decision 2026-12-02); everything else runs
on any computer. Not part of the app build; the app does not use the model yet (Phase 2).

| File | What it does |
|---|---|
| `generate.py` | Synthetic scenes with exact labels: pages, receipts, ID cards, open books (curved, gutter shadow) on desks, plus empty desks with clutter (laptop, keyboard, phone, tablet showing a page, mug, notebook cover). Shadows, uneven light, glare, colour cast, blur, noise, JPEG, fingers over an edge. `--preview` draws the true outline. |
| `import_labelstudio.py` | Real photos labelled in Label Studio (run locally) to `labels.jsonl`; `--draw` saves label previews; `--split` makes train/val/test and keeps shots taken within 60 s together (EXIF time). The labelling setup is in the file's header. |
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

## Learned page finder v2 (T82): the model the app runs

`train_seg.py` trains the segmentation model for the app's learned finder (`models/scanpro_doc_seg_v2.tflite`, kept here and not
in the APK until it passes the gate on real photos, R106; the app still bundles v1 with the finder off): same contract as v1, input `[1, 96, 128, 4]` from
`MlPreprocess.kt` (luma, Cb, Cr, edge strength), output `[1, 96, 128, 2]` (page and page-boundary probability). It is a
MobileNetV2-style encoder-decoder (inverted residual blocks, bilinear upsampling with additive skips, about 0.22 M
parameters, 35 M multiply-adds per frame), trained from scratch on CPU. The export folds BatchNorm and keeps only
CONV_2D, DEPTHWISE_CONV_2D, ADD, RESIZE_BILINEAR and LOGISTIC, so the bench's interpreter (`TfliteFormat.kt`) runs the
same file; `train_seg.py check` proves the Python preprocessing and the bench's Kotlin one agree.

```bash
python generate.py --v2 --out data/v2 --count 16000 --size 512      # hard scenes, camera aspects
python train_seg.py prep   --data data/v2 --out data/v2.npz
python train_seg.py train  --npz data/v2.npz --out runs/v2 --epochs 24
python train_seg.py export --model runs/v2/best.keras --out models/scanpro_doc_seg_v2.tflite
cd ../scan-bench && gradle -q run --args="train-scorer enable=true rankbyfit=false"   # retrain DocumentMlScorer
gradle -q run --args="extra hard"            # ML on; compare with: gradle -q run --args="extra noml hard"
```

`--v2` adds to the generator: busy desks (newsprint, coloured blocks, checks and stripes), more white-on-white and
printed dark frames (the hard positive against tablets), a page cut off by the frame (`cut` in the label), a finger on
a corner, hard straight-edged shadows, more glare, shot and chroma noise, 4:3 and 3:4 frames, thin-bezel and silver
tablets.

**Fine-tuning on the owner's real photos (one command, when they arrive).** The photos and their `labels.json` come from
`scripts/scan-bench/labeller.html` (T76) and stay outside git:

```bash
python train_seg.py finetune --photos ~/ScanProRealPhotos --model runs/v2/best.keras --npz data/v2.npz --out runs/v2ft
```

It holds out a fifth of the photos, keeps a few more to pick the best epoch on (photos taken within a minute of each
other always stay on one side, by their EXIF capture time), mixes the rest 1:1 with synthetic scenes (so the hard
synthetic cases are not forgotten), prints the held-out page IoU and empty-frame score before and after, and leaves `runs/v2ft/best.keras`.
Ship it only through the same gate: export, retrain the scorer, then the bench with ML on must match `noml` on every
set and on `real photos=`. Needs Pillow for the EXIF rotation (`pip install pillow`).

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
