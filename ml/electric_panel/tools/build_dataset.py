"""Merge reviewed sources into one scene-named pool, then split it with split_by_panel.py.

Each accepted image is copied as S<nnnn>_<source>_<id>.<ext> (one scene per source image unless the
source provides scene grouping), with its YOLO label. Source metadata is written to
dataset_sources.csv and attribution.txt in the output folder.

Usage:
  python build_dataset.py --coco-staging <dir> --coco-review <csv> --out <data dir> [--seed 42]
The output folder must not exist (never overwrites a dataset).
"""
from __future__ import annotations

import argparse
import csv
import shutil
import subprocess
import sys
from pathlib import Path


def main() -> int:
    p = argparse.ArgumentParser()
    p.add_argument("--coco-staging", type=Path, required=True)
    p.add_argument("--coco-review", type=Path, required=True)
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--seed", type=int, default=42)
    a = p.parse_args()
    if a.out.exists():
        print(f"ERROR: {a.out} exists; back it up or choose another folder. Nothing written.")
        return 2

    accepted = {r["file"] for r in csv.DictReader(open(a.coco_review, encoding="utf-8")) if r["decision"] == "accept"}
    meta = {r["file"]: r for r in csv.DictReader(open(a.coco_staging / "metadata.csv", encoding="utf-8"))}
    pool = a.out.parent / (a.out.name + "_pool")
    if pool.exists():
        shutil.rmtree(pool)
    (pool / "images").mkdir(parents=True)
    (pool / "labels").mkdir(parents=True)

    rows = []
    scene = 0
    for name in sorted(accepted):
        scene += 1
        m = meta[name]
        new = f"S{scene:04d}_{Path(name).stem}"
        shutil.copy2(a.coco_staging / "images" / name, pool / "images" / f"{new}.jpg")
        shutil.copy2(a.coco_staging / "labels" / f"{Path(name).stem}.txt", pool / "labels" / f"{new}.txt")
        rows.append({
            "dataset_file": f"{new}.jpg", "scene": f"S{scene:04d}", "source": m["source"], "source_id": m["coco_id"],
            "kind": m["kind"], "classes": "wall", "image_url": m["image_url"], "original_url": m["original_url"],
            "license": m["license"], "license_url": m["license_url"], "commercial_use": "yes", "modification": "yes",
            "notes": f"wall materials: {m['wall_materials']}" + (f"; look-alikes: {m['lookalikes']}" if m["lookalikes"] else ""),
        })

    split_script = Path(__file__).resolve().parent.parent / "split_by_panel.py"
    r = subprocess.run([sys.executable, str(split_script), "--src", str(pool), "--dst", str(a.out), "--seed", str(a.seed)],
                       capture_output=True, text=True)
    print(r.stdout[-4000:], r.stderr[-2000:])
    if r.returncode != 0:
        print("Split failed; see errors above.")
        return r.returncode
    shutil.rmtree(pool)

    split_of = {}
    for split in ("train", "val", "test"):
        for f in (a.out / "images" / split).glob("*"):
            split_of[f.name] = split
    with open(a.out / "dataset_sources.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=["dataset_file", "split", *[k for k in rows[0] if k != "dataset_file"]])
        w.writeheader()
        for row in rows:
            w.writerow({"split": split_of.get(row["dataset_file"], ""), **row})

    lines = [
        "Attribution for the Electric Panel + Wall training dataset",
        "",
        "COCO 2017 panoptic annotations: (c) COCO Consortium, licensed CC BY 4.0",
        "  https://cocodataset.org/#termsofuse",
        "  Lin et al., 'Microsoft COCO: Common Objects in Context', ECCV 2014;",
        "  Kirillov et al., 'Panoptic Segmentation', CVPR 2019.",
        "  Wall boxes were derived from the COCO wall segments (bounding boxes as provided) and manually reviewed.",
        "",
        "COCO images: Flickr photographs, each under the licence listed below. Only CC BY, CC BY-SA,",
        "'No known copyright restrictions' and US Government Work images are included. COCO does not",
        "record author names; attribution is given by original Flickr URL.",
        "",
    ]
    for row in rows:
        lines.append(f"{row['dataset_file']}: {row['license']} ({row['license_url']}) - {row['original_url'] or row['image_url']}")
    (a.out / "attribution.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"wrote {len(rows)} images with sources and attribution to {a.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
