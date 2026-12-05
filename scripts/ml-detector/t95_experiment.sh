#!/usr/bin/env bash
# T95: DocScanner training experiment, end to end (owner-approved experiment; the result is not shipped).
# Usage: scripts/ml-detector/t95_experiment.sh <work dir OUTSIDE the repository> [cv|test|synthetic|all]
# Needs: python3 with tensorflow-cpu, opencv-python-headless, pillow; gradle; the DocScanner photos
# (python3 -I scripts/scan-bench/fetch-docscanner.py); a base model <work>/runs/base/best.keras trained with
#   python3 generate.py --v2 --out <work>/v2 --count 16000 --size 512
#   python3 train_seg.py prep --data <work>/v2 --out <work>/v2.npz
#   python3 train_seg.py train --npz <work>/v2.npz --out <work>/runs/base --epochs 30
# Weights stay in <work>; nothing is written to app/src/main/assets or committed. Fine-tune settings are train_seg.py's
# defaults (12 epochs, lr 5e-4, repeat 4, 1:1 synthetic mix), fixed before any fold was scored; nothing is tuned.
set -euo pipefail
W=$(realpath "$1"); STEP=${2:-all}
HERE=$(cd "$(dirname "$0")" && pwd); BENCH="$HERE/../scan-bench"; RES="$W/res"; mkdir -p "$RES"
case "$W/" in "$(realpath "$HERE/../..")"/*) echo "refused: work dir is inside the repository" >&2; exit 1;; esac

finetune() { # $1 photos folder, $2 out dir
  python3 "$HERE/train_seg.py" finetune --experiment-docscanner --photos "$1" --model "$W/runs/base/best.keras" \
    --npz "$W/v2.npz" --out "$2" --holdout-share 0 --seed 1 2>&1 | grep -E "^(real photos|epoch|EXPERIMENT|.*OVERRIDE)" || true
  python3 "$HERE/train_seg.py" export --model "$2/best.keras" --out "$2/finder.tflite" 2>&1 | grep tflite || true
}
bench() { (cd "$BENCH" && gradle -q run -PexperimentFinder=pageonly --args="$*" >/dev/null 2>&1); }

if [[ $STEP == cv || $STEP == all ]]; then
  python3 "$HERE/train_seg.py" export --model "$W/runs/base/best.keras" --out "$W/runs/base/finder.tflite" 2>&1 | grep tflite || true
  python3 "$HERE/docscanner_experiment.py" folds --experiment-docscanner --out "$W/folds"
  for k in 0 1 2 3 4; do
    finetune "$W/folds/fold$k/train" "$W/runs/fold$k"
    bench docscanner split=val ids="$W/folds/fold$k/eval_ids.txt" model="$W/runs/fold$k/finder.tflite" out="$RES/cv-fold$k.txt"
  done
  python3 "$HERE/docscanner_experiment.py" pool --out "$RES/cv-pooled.txt" "$RES"/cv-fold{0,1,2,3,4}.txt
  bench docscanner split=val model="$W/runs/base/finder.tflite" out="$RES/base-val.txt"
fi
if [[ $STEP == test || $STEP == all ]]; then
  finetune "$W/folds/all/train" "$W/runs/all"
  (cd "$BENCH" && gradle -q run --args="docscanner split=test heldout out=$RES/classical-test.txt" >/dev/null 2>&1)
  bench docscanner split=test heldout model="$W/runs/base/finder.tflite" out="$RES/base-test.txt"
  bench docscanner split=test heldout model="$W/runs/all/finder.tflite" out="$RES/all-test.txt"
fi
if [[ $STEP == synthetic || $STEP == all ]]; then
  (cd "$BENCH" && gradle -q run --args="extra noml hard out=$RES/classical-extra-hard.txt" >/dev/null 2>&1)
  bench extra hard model="$W/runs/base/finder.tflite" out="$RES/base-extra-hard.txt"
  bench extra hard model="$W/runs/all/finder.tflite" out="$RES/all-extra-hard.txt"
  for m in base all; do python3 "$HERE/docscanner_experiment.py" latency --model "$W/runs/$m/finder.tflite"; done
fi
