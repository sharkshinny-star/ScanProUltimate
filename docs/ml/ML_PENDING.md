# ML page detector: pending work (paused 2026-12-02)

**2027-01-02 (F1082):** a page finder trained on public photos with a licence that allows it is in the app, switched off
(`scripts/ml-detector/pagenet/README.md`, R106). The plan below, with the owner's own photos, is still the way to make it
better where it fails on this app's users' pages.

> **Note (T56 sweep, 2026-12-04):** folded into R97 and R141 on 2026-12-04 (T56); keep this file for the detail, but track the work in those rows.

Status: the training kit is in `scripts/ml-detector/` (F307, commits `f5f3b22`, `86f9c58`). No usable model yet (R97).
How to collect and label photos: see `scripts/ml-detector/README.md` and the header of `import_labelstudio.py`.

## Owner
1. Photograph about 2,000 scenes on two phones: pages 700, receipts 150, open books 300, cards 200, no document 450.
   One document per photo, all four corners in the frame, vary desk, light, distance and angle.
2. Label them in Label Studio on your own computer, export JSON, run `import_labelstudio.py` (import, then `--split`).
3. Copy `real_train`, `real_val`, `real_test` to `MyDrive/scanpro-ml/` and run `train_colab.ipynb` on a T4 GPU.
4. Bring back `page_detector_int8.tflite`, `page_detector.json` and the score table.

## Next agent session
- (Done 2026-12-05, T117: the `docs/ml/ML_DETECTION_PLAN.md` wording on Colab and Drive.)
- (Done 2026-12-05, T117, see `AUDIT_FINDINGS.md` R141.) The code review of the kit was redone and its confirmed
  findings fixed, except one: `train_seg.py finetune` takes its validation samples from augmented copies of the
  training photos, so the best-checkpoint choice is leaky (still open in R141).
- (Done 2026-12-05, T117.) `import_labelstudio.py`: add `--draw` preview pictures of the labels; make `--split` keep shots taken within a
  minute of each other in the same part (read EXIF capture time with Pillow during import); URL-decode file names.
- (Done 2026-12-05, T117, same item as the first line.) `docs/ml/ML_DETECTION_PLAN.md` now says that with Colab the photos
  are copied to the owner's own Google Drive.
- Known gaps: no label for pages cut by the frame edge; int8 corner drift median 0.57 % of the side on the CPU check
  model (fp16 scored the same; re-check on the trained model).
- Phase 2 (after a trained model): `NeuralPageFinder` behind a setting (the LiteRT runtime is already in the app since
  F292), using the `combine.py`
  rule (model for presence, classical corners where both outlines agree); measure on a release build on two phones.
