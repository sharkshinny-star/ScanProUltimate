# The learned page finder (PageNet, F1082)

A small network that marks the page in a 256 x 256 picture of the camera's view. The app turns its answer into four corners
(`app/src/main/java/com/example/scanpro/scanner/PageNet.kt`) and slides them onto the edges beside them. It is in the app
as `app/src/main/assets/scanpro_page_net_v3.tflite` and is **switched off** (`PageNet.IS_ON`, R106) until the owner says yes
and it was checked on a phone.

- Body: MobileNetV2 at width 0.35, its ImageNet weights from Keras (Apache 2.0). Head: three steps back up to 64 x 64, three
  maps (surface, edge, corners). About 340,000 numbers, 0.7 MB in half precision.
- Trained in PyTorch on a computer without a graphics card, written out through Keras (`export.py` checks that all three
  give the same answer).

## What it was trained on

Only pictures whose licence allows use in a commercial app. None of them is in this repository or in the app.

| Source | Photos | Licence |
|---|---:|---|
| `document_segmentation_v2`, `document_segmentation_v2_gt86h` (Lung, Roboflow Universe) | 2,464 | CC BY 4.0 |
| `doc_scanner` (doc-scan, Roboflow Universe) | 979 | CC BY 4.0 |
| `book_page_segmentation_tecgp` (Pagethought, Roboflow Universe) | 715 | CC BY 4.0 |
| `receipt_detection_9exb2` (Ali, Roboflow Universe) | 292 | CC BY 4.0 |
| `receipt_segmentation_z4vqo`, `receipt_occam` (Occam) | 254 | MIT |
| `document_segmentation_j6olp` (Maulvi ZM, Roboflow Universe) | 37 | CC BY 4.0 |
| SmartDoc 2015, challenge 1 (Burie and others, Zenodo) | 129 | CC BY 4.0 |
| Open Images V7, photos without a document (authors in `open_images_credits.csv.gz`) | 3,800 | CC BY 2.0 |
| Poly Haven backgrounds | 681 | CC0 |

The labelled photos and their corners came through the DocCorner collection on Hugging Face; the names of those picked are in
`training_photos.txt.gz` (some were left out by `pack.py` as too like a test photo). Kept out of training: DocScanner (the
project's own rule), and 535 photos looked through by eye that every number in `AUDIT_FINDINGS.md` F1082 is measured on.
SmartDoc's films are also one of the bench's sets, so its numbers there flatter the network.

## Steps

`PAGENET_DATA` is the folder with the photos (`tr/`, `oi/`, `cc0/`) and their lists (`tr_*.csv`, `oi_used.csv`, `rev.csv`).

1. `python pack.py`: every photo at 320 px in one file (`x.npy`, `meta.npz`).
2. `python port.py`: the starting weights (`init.pt`) from Keras.
3. `python ttrain.py runs/b 25 300 2e-3 init.pt 2`, stopped after 6 rounds, then from its weights
   `python ttrain.py runs/c 18 300 1.5e-3 runs/b/ema.pt 2` (about two and a half hours together on four cores).
4. `python ev.py runs/c/ema.pt`: on the 535 photos it never saw.
5. `python export.py runs/c/ema.pt page_net.tflite`: the app uses the `_f16` file.
6. `scripts/scan-bench`: any mode with `net=<file>` shows the photos to the network too;
   `folder csv=<corners> dir=<photos> out=<csv> [live]` is the app's own path on a folder of photos.
