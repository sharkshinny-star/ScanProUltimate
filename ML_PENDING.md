# ML page detector: pending work (paused 2026-12-02)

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
- (Done 2026-12-05, T117: the `ML_DETECTION_PLAN.md` wording on Colab and Drive.)
- The code review of the kit (workflow `review-ml-detector-kit`) was stopped before it finished; nothing from it was
  applied. Re-run a review of `scripts/ml-detector/` and fix confirmed findings.
- (Done 2026-12-05, T117.) `import_labelstudio.py`: add `--draw` preview pictures of the labels; make `--split` keep shots taken within a
  minute of each other in the same part (read EXIF capture time with Pillow during import); URL-decode file names.
- `ML_DETECTION_PLAN.md` still says photos never leave the owner's computer; with Colab they go to the owner's own
  Google Drive. Correct the wording.
- Known gaps: no label for pages cut by the frame edge; int8 corner drift median 0.57 % of the side on the CPU check
  model (fp16 scored the same; re-check on the trained model).
- Phase 2 (after a trained model): LiteRT dependency and `NeuralPageFinder` behind a setting, using the `combine.py`
  rule (model for presence, classical corners where both outlines agree); measure on a release build on two phones.
