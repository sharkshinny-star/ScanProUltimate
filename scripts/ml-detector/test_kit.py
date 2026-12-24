"""Checks for the training kit: python3 -m unittest test_kit (from this folder, with requirements.txt installed)."""
import math
import unittest

import numpy as np

from labels import canonical_order, spine_order
from score import corner_error, iou, score
from import_labelstudio import convert
from labels import assign_parts, checkpoint_score, photo_split, time_groups


class LabelsTest(unittest.TestCase):
    def test_canonical_order_is_clockwise_from_top_left_whatever_the_input_order(self):
        square = [[0, 0], [10, 0], [10, 10], [0, 10]]
        for start in range(4):
            for ring in (square[start:] + square[:start], (square[start:] + square[:start])[::-1]):
                self.assertEqual(canonical_order(ring), [[0, 0], [10, 0], [10, 10], [0, 10]])

    def test_spine_top_end_first(self):
        self.assertEqual(spine_order([[5, 9], [5, 1]]), [[5, 1], [5, 9]])


class ScoreTest(unittest.TestCase):
    def test_iou(self):
        a = [[0, 0], [10, 0], [10, 10], [0, 10]]
        self.assertAlmostEqual(iou(a, [[5, 0], [15, 0], [15, 10], [5, 10]]), 1 / 3, places=6)
        self.assertAlmostEqual(iou(a, a[::-1]), 1.0, places=6)
        self.assertEqual(iou(a, [[20, 20], [30, 20], [30, 30], [20, 30]]), 0.0)

    def test_corner_error_ignores_start_corner_and_winding(self):
        a = [[0, 0], [10, 0], [10, 10], [0, 10]]
        self.assertEqual(corner_error(a, a[2:] + a[:2], 100), 0.0)
        self.assertEqual(corner_error(a, a[::-1], 100), 0.0)
        self.assertAlmostEqual(corner_error(a, [[1, 0]] + a[1:], 100), 1.0)

    def test_found_and_false_outline_rates(self):
        quad = [[0, 0], [10, 0], [10, 10], [0, 10]]
        labels = [{"file": "a", "cls": "page", "corners": quad, "w": 100, "h": 100},
                  {"file": "b", "cls": "page", "corners": quad, "w": 100, "h": 100},
                  {"file": "c", "cls": "none", "corners": None, "w": 100, "h": 100}]
        preds = [{"file": "a", "cls": "page", "corners": quad}, {"file": "b", "cls": "none", "corners": None},
                 {"file": "c", "cls": "page", "corners": quad}]
        s = score(labels, preds)
        self.assertEqual((s["found"], s["false"], s["corner_median"]), (0.5, 1.0, 0.0))


class CombineTest(unittest.TestCase):
    def test_classical_corners_only_where_the_outlines_agree(self):
        from combine import combine
        square = [[0, 0], [100, 0], [100, 100], [0, 100]]
        near = [[2, 1], [101, 0], [100, 99], [1, 100]]
        far = [[300, 300], [400, 300], [400, 400], [300, 400]]
        model = [{"file": "a", "cls": "page", "corners": square}, {"file": "b", "cls": "page", "corners": square},
                 {"file": "c", "cls": "none", "corners": None}]
        classical = [{"file": "a", "cls": "page", "corners": near}, {"file": "b", "cls": "page", "corners": far},
                     {"file": "c", "cls": "page", "corners": near}]
        rows, used = combine(model, classical, 0.7)
        self.assertEqual(used, 1)
        self.assertEqual([r["corners"] for r in rows], [near, square, None])


class GeneratorTest(unittest.TestCase):
    @staticmethod
    def _edge_distances(point, quad):
        p = np.asarray(point, float)
        out = []
        for i in range(4):
            a, b = np.asarray(quad[i], float), np.asarray(quad[(i + 1) % 4], float)
            t = np.clip(np.dot(p - a, b - a) / np.dot(b - a, b - a), 0, 1)
            out.append(np.linalg.norm(a + t * (b - a) - p))
        return out

    def test_book_spine_ends_lie_on_opposite_edges_of_the_outline(self):
        from generate import make_scene
        books = 0
        for index in range(200):
            img, row = make_scene(index, seed=11, size=512)
            if row["cls"] != "book":
                continue
            books += 1
            near = [int(np.argmin(self._edge_distances(p, row["corners"]))) for p in row["spine"]]
            for p in row["spine"]:
                self.assertLess(min(self._edge_distances(p, row["corners"])), 1.0, row)
            self.assertEqual((near[0] - near[1]) % 4, 2, row)
            if books == 6:
                break
        self.assertEqual(books, 6)

    def test_corners_inside_the_frame_and_labels_consistent(self):
        from generate import make_scene
        for index in range(60):
            img, row = make_scene(index, seed=12, size=512)
            self.assertEqual(img.shape[:2], (row["h"], row["w"]))
            if row["cls"] == "none":
                self.assertIsNone(row["corners"])
                continue
            for x, y in row["corners"]:
                self.assertTrue(0 <= x < row["w"] and 0 <= y < row["h"], row)
            self.assertEqual(row["spine"] is not None, row["cls"] == "book")


class ModelHelpersTest(unittest.TestCase):
    def test_decode_heat_finds_a_sub_cell_peak(self):
        import model as M
        g = M.GRID
        heat = np.zeros((g, g, M.POINTS), np.float32)
        ys, xs = np.mgrid[0:g, 0:g] + 0.5
        for p in range(M.POINTS):
            tx, ty = 10.3 + p * 7, 40.7 - p * 3
            heat[..., p] = -((xs - tx) ** 2 + (ys - ty) ** 2) / 2.0
        pts = M.decode_heat(heat)
        for p in range(M.POINTS):
            self.assertAlmostEqual(pts[p, 0] * g, 10.3 + p * 7, delta=0.15)
            self.assertAlmostEqual(pts[p, 1] * g, 40.7 - p * 3, delta=0.15)

    def test_augment_keeps_corners_on_the_page(self):
        import cv2
        import train as T
        rng = np.random.default_rng(3)
        for _ in range(40):
            img = np.zeros((300, 400, 3), np.uint8)
            quad = np.float32([[120, 60], [300, 80], [280, 240], [100, 220]])
            cv2.fillPoly(img, [np.int32(quad)], (255, 255, 255))
            w = np.zeros(6, np.float32)
            w[:4] = 1
            pts = np.zeros((6, 2), np.float32)
            pts[:4] = quad
            out, moved = T.augment(img, pts, w, rng)
            grey = out.mean(axis=2)
            for x, y in moved[:4]:
                # each corner sits on the white page's edge: some white within 3 px
                y0, x0 = max(0, int(round(y)) - 3), max(0, int(round(x)) - 3)
                self.assertGreater(grey[y0:int(round(y)) + 4, x0:int(round(x)) + 4].max(), 100, (x, y))


if __name__ == "__main__":
    unittest.main()


class ImportLabelStudioTest(unittest.TestCase):
    def test_file_name_is_url_decoded(self):
        import os
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            open(os.path.join(d, "my photo.jpg"), "wb").close()
            task = {"data": {"image": "/data/upload/1/ab12cd34-my%20photo.jpg"}, "annotations": [{"result": [
                {"type": "choices", "value": {"choices": ["none"]}, "original_width": 4, "original_height": 3}]}]}
            row, problem = convert(task, d)
            self.assertIsNone(problem)
            self.assertEqual(row["file"], "my photo.jpg")

    def test_shots_within_the_gap_share_a_group(self):
        rows = [{"time": t} for t in (0, 20, 50, 500, 520, 2000)] + [{"time": None}]
        groups = sorted(sorted(g) for g in time_groups(rows, 60))
        self.assertEqual(groups, [[0, 1, 2], [3, 4], [5], [6]])

    def test_split_never_separates_a_group(self):
        rows = [{"time": base + k * 10} for base in range(0, 100000, 1000) for k in range(5)]
        parts = assign_parts(rows, 0.3, 0.1, 0, 60)
        self.assertEqual(sum(len(v) for v in parts.values()), len(rows))
        where = {i: name for name, idx in parts.items() for i in idx}
        for g in time_groups(rows, 60):
            self.assertEqual(len({where[i] for i in g}), 1)
        self.assertGreaterEqual(len(parts["test"]), int(len(rows) * 0.3))


class PhotoSplitTest(unittest.TestCase):
    """R141 (a): fine-tuning must not pick its best epoch on copies of the photos it trains on."""

    def check(self, times, parts):
        self.assertEqual(sorted(parts["held"] + parts["val"] + parts["train"]), list(range(len(times))))
        self.assertTrue(parts["train"])
        where = {i: name for name, idx in parts.items() for i in idx}
        for g in time_groups([{"time": t} for t in times], 60):
            self.assertEqual(len({where[i] for i in g}), 1, parts)

    def test_bursts_stay_whole_and_every_part_has_photos(self):
        times = [base * 1000 + k * 25 for base in range(5) for k in range(4)]  # 20 photos in 5 bursts
        for seed in range(30):
            parts = photo_split(times, 0.2, 0.06, seed)
            self.check(times, parts)
            self.assertEqual((len(parts["held"]), len(parts["val"]), len(parts["train"])), (4, 4, 12))
            self.assertEqual(parts, photo_split(times, 0.2, 0.06, seed))

    def test_small_sets_never_leave_nothing_to_train_on(self):
        for n, held, val in ((1, 0, 0), (2, 1, 0), (3, 1, 1)):
            for times in ([None] * n, [k * 1000 for k in range(n)]):
                for seed in range(10):
                    parts = photo_split(times, 0.2, 0.06, seed)
                    self.check(times, parts)
                    self.assertEqual((len(parts["held"]), len(parts["val"])), (held, val))

    def test_one_long_burst_all_trains(self):
        parts = photo_split([k * 30 for k in range(40)], 0.2, 0.06, 0)
        self.assertEqual(parts, {"held": [], "val": [], "train": list(range(40))})

    def test_a_long_burst_is_not_held_out(self):
        times = [k * 30 for k in range(18)] + [90000, 95000]
        for seed in range(20):
            parts = photo_split(times, 0.2, 0.06, seed)
            self.check(times, parts)
            self.assertGreaterEqual(len(parts["train"]), 18)
            self.assertTrue(parts["held"])

    def test_no_holdout_share_holds_nothing_out(self):
        times = [k * 1000 for k in range(20)]
        parts = photo_split(times, 0, 0.06, 0)
        self.check(times, parts)
        self.assertEqual(parts["held"], [])


class CheckpointScoreTest(unittest.TestCase):
    def test_a_part_that_cannot_be_measured_does_not_make_the_score_nan(self):
        nan = float("nan")
        self.assertAlmostEqual(checkpoint_score(0.8, 0.5), 1.05)
        self.assertAlmostEqual(checkpoint_score(0.8, nan), 0.8)
        self.assertAlmostEqual(checkpoint_score(nan, 0.5), 0.25)
        self.assertGreater(checkpoint_score(nan, nan), -1)


class ScoreNoEmptyScenesTest(unittest.TestCase):
    def test_a_set_without_empty_scenes_does_not_miss_the_false_outline_target(self):
        import io
        from contextlib import redirect_stdout
        from score import report
        q = [[10, 10], [90, 10], [90, 90], [10, 90]]
        labels = [{"file": "a.jpg", "cls": "page", "corners": q, "spine": None, "w": 100, "h": 100}]
        preds = [{"file": "a.jpg", "cls": "page", "corners": q, "w": 100, "h": 100}]
        with redirect_stdout(io.StringIO()) as out:
            passed = report("x", score(labels, preds))
        self.assertTrue(passed)
        self.assertIn("n/a", out.getvalue())


class IouEdgeCasesTest(unittest.TestCase):
    def test_a_bent_outline_is_scored_by_area(self):
        square = [[0, 0], [100, 0], [100, 100], [0, 100]]
        bent = [[0, 0], [100, 0], [50, 50], [100, 100], [0, 100]]  # an arrow head, not convex
        self.assertAlmostEqual(iou(square, bent), 0.75, delta=0.03)

    def test_convex_overlap_is_unchanged(self):
        a = [[0, 0], [100, 0], [100, 100], [0, 100]]
        b = [[50, 0], [150, 0], [150, 100], [50, 100]]
        self.assertAlmostEqual(iou(a, b), 1 / 3, places=6)

    def test_a_miss_counts_as_zero_in_the_all_median(self):
        q = [[10, 10], [90, 10], [90, 90], [10, 90]]
        labels = [{"file": f"{k}.jpg", "cls": "page", "corners": q, "w": 100, "h": 100} for k in range(3)]
        preds = [{"file": "0.jpg", "corners": q}, {"file": "1.jpg", "corners": None}, {"file": "2.jpg", "corners": None}]
        s = score(labels, preds)
        self.assertAlmostEqual(s["iou_median"], 1.0)
        self.assertEqual(s["iou_median_all"], 0.0)
