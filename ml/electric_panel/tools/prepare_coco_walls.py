"""Select wall-only and look-alike scenes from COCO panoptic annotations and stage them in YOLO format.

Source: COCO 2017 panoptic annotations (CC BY 4.0) and COCO images (Flickr; per-image licence).
Only images whose licence allows commercial use AND modification are kept:
CC BY (4), CC BY-SA (5), No known copyright restrictions (7), US Government Work (8).

Wall boxes come from COCO's own wall segments (no generated labels). The YOLO class is 1 (wall).
A wall segment becomes a box only if it is >= 10% of the image and fills >= 45% of its box
(so boxes are not stretched across doors/windows). Images with a sizeable wall that fails
these rules are rejected, because leaving it unlabelled would be wrong under the wall policy.

Usage:
  python prepare_coco_walls.py --ann-dir <dir with panoptic_*2017.json> --out <staging dir> \
      [--wall-only 220] [--lookalike 90] [--seed 42]
"""
from __future__ import annotations

import argparse
import csv
import json
import random
import time
import urllib.request
from collections import Counter, defaultdict
from pathlib import Path

WALL_CATEGORIES = {171: "wall-brick", 175: "wall-stone", 176: "wall-tile", 177: "wall-wood", 199: "wall-other-merged"}
LOOKALIKE_CATEGORIES = {33: "suitcase", 82: "refrigerator", 188: "cabinet-merged"}
ALLOWED_LICENSES = {4, 5, 7, 8}
MIN_WALL_FRACTION = 0.10      # of image area (policy: skip slivers)
MIN_FILL = 0.45               # segment area / box area
MIN_TOTAL_WALL = 0.15         # total accepted wall area for a wall-only image
MIN_LOOKALIKE_FRACTION = 0.03
FULL_FRAME = 0.95
UA = "dataset-prep/1.0 (COCO image download)"


def analyse(image, segments, cats_by_id):
    w, h = image["width"], image["height"]
    area = w * h
    boxes, problems = [], []
    lookalikes = []
    for s in segments:
        cat = s["category_id"]
        x, y, bw, bh = s["bbox"]
        if cat in WALL_CATEGORIES:
            frac, fill = s["area"] / area, s["area"] / max(1.0, bw * bh)
            if s.get("iscrowd"):
                problems.append("crowd wall segment")
            elif frac >= MIN_WALL_FRACTION and fill >= MIN_FILL:
                boxes.append((x, y, bw, bh, WALL_CATEGORIES[cat]))
            elif frac >= MIN_WALL_FRACTION:
                problems.append(f"{WALL_CATEGORIES[cat]} too sparse for one box (fill {fill:.2f})")
        elif cat in LOOKALIKE_CATEGORIES and s["area"] / area >= MIN_LOOKALIKE_FRACTION:
            lookalikes.append(LOOKALIKE_CATEGORIES[cat])
    total = sum(b[2] * b[3] for b in boxes) / area
    return boxes, problems, lookalikes, total


def yolo_line(box, w, h):
    x, y, bw, bh, _ = box
    cx, cy = (x + bw / 2) / w, (y + bh / 2) / h
    return f"1 {cx:.6f} {cy:.6f} {bw / w:.6f} {bh / h:.6f}"


def download(url, path):
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=60) as r:
                path.write_bytes(r.read())
            return True
        except Exception:
            time.sleep(2 * (attempt + 1))
    return False


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--ann-dir", type=Path, required=True)
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--wall-only", type=int, default=220)
    p.add_argument("--lookalike", type=int, default=90)
    p.add_argument("--seed", type=int, default=42)
    a = p.parse_args()

    rejected = Counter()
    candidates = {"wall_only": defaultdict(list), "lookalike": []}
    licenses = {}
    for split in ("val2017", "train2017"):
        d = json.load(open(a.ann_dir / f"panoptic_{split}.json", encoding="utf-8"))
        licenses.update({l["id"]: l for l in d["licenses"]})
        cats = {c["id"]: c["name"] for c in d["categories"]}
        images = {im["id"]: im for im in d["images"]}
        for ann in d["annotations"]:
            im = images[ann["image_id"]]
            has_wall = any(s["category_id"] in WALL_CATEGORIES for s in ann["segments_info"])
            if not has_wall:
                continue
            if im["license"] not in ALLOWED_LICENSES:
                rejected["licence not commercial+modification (NC/ND)"] += 1
                continue
            boxes, problems, lookalikes, total = analyse(im, ann["segments_info"], cats)
            if problems:
                rejected["sizeable wall unusable as box: " + problems[0].split(" (")[0]] += 1
                continue
            if not boxes:
                rejected["walls only as small slivers (<10% of image)"] += 1
                continue
            item = {"split": split, "image": im, "boxes": boxes, "lookalikes": sorted(set(lookalikes))}
            if lookalikes:
                candidates["lookalike"].append(item)
            elif total >= MIN_TOTAL_WALL:
                material = max(boxes, key=lambda b: b[2] * b[3])[4]
                candidates["wall_only"][material].append(item)
            else:
                rejected["wall-only image with too little wall (<15%)"] += 1

    rng = random.Random(a.seed)
    chosen = []
    # Look-alikes first, then wall-only stratified by wall material (round-robin for diversity).
    rng.shuffle(candidates["lookalike"])
    chosen += [("lookalike", it) for it in candidates["lookalike"][: a.lookalike]]
    pools = {m: rng.sample(v, len(v)) for m, v in candidates["wall_only"].items()}
    picked = 0
    while picked < a.wall_only and any(pools.values()):
        for m in sorted(pools):
            if pools[m] and picked < a.wall_only:
                it = pools[m].pop()
                if any(b[2] >= FULL_FRAME * it["image"]["width"] and b[3] >= FULL_FRAME * it["image"]["height"] for b in it["boxes"]) \
                        and rng.random() < 0.7:
                    continue  # keep full-frame walls a minority
                chosen.append(("wall_only", it)); picked += 1

    img_dir, lab_dir = a.out / "images", a.out / "labels"
    img_dir.mkdir(parents=True, exist_ok=True)
    lab_dir.mkdir(parents=True, exist_ok=True)
    rows, failed = [], 0
    for kind, it in chosen:
        im = it["image"]
        name = f"coco_{im['id']:012d}"
        url = f"http://images.cocodataset.org/{it['split']}/{im['file_name']}"
        if not download(url, img_dir / f"{name}.jpg"):
            failed += 1
            continue
        (lab_dir / f"{name}.txt").write_text(
            "\n".join(yolo_line(b, im["width"], im["height"]) for b in it["boxes"]) + "\n", encoding="utf-8")
        lic = licenses[im["license"]]
        rows.append({
            "file": f"{name}.jpg", "source": "COCO 2017 panoptic", "kind": kind, "coco_split": it["split"],
            "coco_id": im["id"], "image_url": url, "original_url": im.get("flickr_url", ""),
            "license": lic["name"], "license_url": lic["url"],
            "wall_boxes": len(it["boxes"]), "wall_materials": "|".join(sorted({b[4] for b in it["boxes"]})),
            "lookalikes": "|".join(it["lookalikes"]),
        })
    with open(a.out / "metadata.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        w.writerows(rows)
    summary = {
        "candidates": {"lookalike": len(candidates["lookalike"]),
                       "wall_only_by_material": {m: len(v) for m, v in candidates["wall_only"].items()}},
        "selected": Counter(k for k, _ in chosen), "downloaded": len(rows), "download_failed": failed,
        "rejected_before_selection": dict(rejected),
    }
    (a.out / "selection_summary.json").write_text(json.dumps(summary, indent=2, default=dict), encoding="utf-8")
    print(json.dumps(summary, indent=2, default=dict))


if __name__ == "__main__":
    main()
