"""Validate a Roboflow YOLO export (classes: electric_panel, wall) and split it 70/20/10 by scene.

All photos of the same physical scene (`S0001_...` or `P0001_...`) land in the same split, so
validation/test scores are not inflated by near-identical photos. Groups are stratified by
content (panel scenes, wall-only scenes, background) so every split contains both classes.

Usage:
    python split_by_panel.py --src roboflow_export --dst electric_panel_dataset [--seed 42]

Exit code: 0 ok, 1 validation errors (nothing written), 2 bad arguments / no data.
"""
from __future__ import annotations

import argparse
import json
import random
import re
import shutil
import sys
from collections import Counter, defaultdict
from pathlib import Path

CLASS_NAMES = ("electric_panel", "wall")
PANEL, WALL = 0, 1
IMAGE_EXTENSIONS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}
SPLITS = (("train", 0.70), ("val", 0.20), ("test", 0.10))
# "S0001_02.jpg", "P0001_02.jpg" or Roboflow's "S0001_02_jpg.rf.<hash>.jpg"
SCENE_RE = re.compile(r"^([SP]\d{4})_")
BACKGROUND_RE = re.compile(r"^(BG_[A-Za-z0-9-]+_\d+)")
FULL_FRAME = 0.95  # wall box this wide AND tall counts as full-frame


def find_images(src: Path) -> list[Path]:
    return sorted(p for p in src.rglob("*") if p.suffix.lower() in IMAGE_EXTENSIONS and "images" in p.parts)


def label_for(image: Path) -> Path:
    parts = list(image.parts)
    idx = len(parts) - 1 - parts[::-1].index("images")
    parts[idx] = "labels"
    return Path(*parts).with_suffix(".txt")


def group_of(name: str) -> tuple[str | None, bool]:
    """(group id, is_background) or (None, False) if the name breaks the convention."""
    if m := BACKGROUND_RE.match(name):
        return m.group(1), True
    if m := SCENE_RE.match(name):
        return m.group(1), False
    return None, False


def read_boxes(path: Path) -> tuple[list[tuple[int, float, float, float, float]], list[str]]:
    if not path.exists():
        return [], []
    boxes, errors = [], []
    for n, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        fields = line.split()
        if len(fields) != 5:
            errors.append(f"line {n}: expected 5 values, got {len(fields)} (polygons not supported)")
            continue
        try:
            cls = int(fields[0])
            x, y, w, h = map(float, fields[1:])
        except ValueError:
            errors.append(f"line {n}: not numeric")
            continue
        if cls not in (PANEL, WALL):
            errors.append(f"line {n}: class {cls}; only 0 ({CLASS_NAMES[0]}) and 1 ({CLASS_NAMES[1]}) allowed")
            continue
        if not all(0.0 <= v <= 1.0 for v in (x, y, w, h)):
            errors.append(f"line {n}: values must be within 0..1")
        if w <= 0.002 or h <= 0.002:
            errors.append(f"line {n}: box is empty or tiny ({w:.4f}x{h:.4f})")
        boxes.append((cls, x, y, w, h))
    return boxes, errors


def average_hash(path: Path) -> int | None:
    try:
        from PIL import Image  # optional
    except ImportError:
        return None
    try:
        with Image.open(path) as im:
            pixels = list(im.convert("L").resize((16, 16)).tobytes())
    except Exception:
        return None
    mean = sum(pixels) / len(pixels)
    return sum(1 << i for i, p in enumerate(pixels) if p > mean)


def split_groups(groups: list[str], rng: random.Random) -> dict[str, list[str]]:
    groups = groups[:]
    rng.shuffle(groups)
    n = len(groups)
    n_train, n_val = round(n * SPLITS[0][1]), round(n * SPLITS[1][1])
    if n >= 3:  # every split non-empty when possible
        n_train = min(max(n_train, 1), n - 2)
        n_val = min(max(n_val, 1), n - n_train - 1)
    return {"train": groups[:n_train], "val": groups[n_train:n_train + n_val], "test": groups[n_train + n_val:]}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--src", required=True, type=Path, help="unzipped Roboflow YOLO export")
    parser.add_argument("--dst", required=True, type=Path, help="output dataset folder (must not exist)")
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()

    if args.dst.exists():
        print(f"ERROR: {args.dst} already exists; choose a new folder.")
        return 2
    images = find_images(args.src)
    if not images:
        print(f"ERROR: no images under {args.src} (expected .../images/*.jpg). Nothing to split.")
        return 2

    errors, warnings = [], []
    groups: dict[str, list[Path]] = defaultdict(list)
    boxes_of: dict[Path, list] = {}

    for image in images:
        group, is_background = group_of(image.name)
        if group is None:
            errors.append(f"{image.name}: name must start with S<4 digits>_, P<4 digits>_ or BG_<object>_<n>")
            continue
        boxes, label_errors = read_boxes(label_for(image))
        errors += [f"{image.name}: {e}" for e in label_errors]
        if is_background and boxes:
            errors.append(f"{image.name}: BG_ image must have no boxes, has {len(boxes)}")
        if not is_background and not boxes:
            errors.append(f"{image.name}: no boxes (annotate it, or rename to BG_ if it truly has no panel and no wall)")
        groups[group].append(image)
        boxes_of[image] = boxes

    # Content category of each scene group, used to stratify the split.
    def category(group: str) -> str:
        classes = {b[0] for img in groups[group] for b in boxes_of[img]}
        if PANEL in classes:
            return "panel_scene"
        if WALL in classes:
            return "wall_only_scene"
        return "background"

    categories: dict[str, list[str]] = defaultdict(list)
    for g in sorted(groups):
        categories[category(g)].append(g)

    # Class balance and wall-policy checks.
    box_counts = Counter(b[0] for bs in boxes_of.values() for b in bs)
    images_with = {c: sum(1 for bs in boxes_of.values() if any(b[0] == c for b in bs)) for c in (PANEL, WALL)}
    both = sum(1 for bs in boxes_of.values() if {b[0] for b in bs} == {PANEL, WALL})
    wall_boxes = [b for bs in boxes_of.values() for b in bs if b[0] == WALL]
    full_frame_walls = sum(1 for b in wall_boxes if b[3] >= FULL_FRAME and b[4] >= FULL_FRAME)

    n_images = len(boxes_of)
    if n_images < 300:
        warnings.append(f"only {n_images} images; initial target is about 450-500")
    for c in (PANEL, WALL):
        if images_with[c] < 150:
            warnings.append(f"only {images_with[c]} images contain '{CLASS_NAMES[c]}'; aim for 150+ per class")
    if both < 0.2 * n_images:
        warnings.append(f"only {both} images contain both classes; include more panels mounted on walls")
    if not categories["wall_only_scene"]:
        warnings.append("no wall-only scenes: the model can't learn a wall without a panel")
    if wall_boxes and full_frame_walls / len(wall_boxes) > 0.30:
        warnings.append(f"{full_frame_walls}/{len(wall_boxes)} wall boxes cover the whole image; check the wall policy")
    for g, members in groups.items():
        if len(members) > 10:
            warnings.append(f"{g} has {len(members)} photos; more than ~6 per scene adds little")

    hashes = {img: average_hash(img) for img in boxes_of}
    if all(h is None for h in hashes.values()):
        warnings.append("Pillow not installed: near-duplicate check skipped (pip install pillow)")
    else:
        seen: list[tuple[int, Path]] = []
        for img, h in hashes.items():
            if h is None:
                continue
            for other_hash, other in seen:
                if bin(h ^ other_hash).count("1") <= 6 and group_of(img.name)[0] != group_of(other.name)[0]:
                    warnings.append(f"possible duplicate across scenes: {img.name} ~ {other.name}")
                    break
            seen.append((h, img))

    for w in warnings:
        print("WARNING:", w)
    if errors:
        for e in errors[:200]:
            print("ERROR:", e)
        print(f"\n{len(errors)} error(s). Fix them and run again. No files were written.")
        return 1

    rng = random.Random(args.seed)
    assignment = {}
    for cat in sorted(categories):
        for split, members in split_groups(categories[cat], rng).items():
            for g in members:
                assignment[g] = split

    stats = {s: {"images": 0, "scenes": 0, "electric_panel_boxes": 0, "wall_boxes": 0,
                 "images_with_panel": 0, "images_with_wall": 0, "background_images": 0} for s, _ in SPLITS}
    for g, split in assignment.items():
        stats[split]["scenes"] += 1
        for image in groups[g]:
            for sub in ("images", "labels"):
                (args.dst / sub / split).mkdir(parents=True, exist_ok=True)
            shutil.copy2(image, args.dst / "images" / split / image.name)
            label, target = label_for(image), args.dst / "labels" / split / (image.stem + ".txt")
            if label.exists():
                shutil.copy2(label, target)
            else:
                target.write_text("", encoding="utf-8")
            bs = boxes_of[image]
            s = stats[split]
            s["images"] += 1
            s["electric_panel_boxes"] += sum(1 for b in bs if b[0] == PANEL)
            s["wall_boxes"] += sum(1 for b in bs if b[0] == WALL)
            s["images_with_panel"] += int(any(b[0] == PANEL for b in bs))
            s["images_with_wall"] += int(any(b[0] == WALL for b in bs))
            s["background_images"] += int(not bs)

    # Independent leakage check on the written files.
    seen_in: dict[str, set[str]] = defaultdict(set)
    for split, _ in SPLITS:
        for image in (args.dst / "images" / split).glob("*"):
            seen_in[group_of(image.name)[0]].add(split)
    leaks = sorted(g for g, s in seen_in.items() if len(s) > 1)
    if leaks:
        print("ERROR: scenes in more than one split:", leaks)
        return 1

    names = "".join(f"  {i}: {n}\n" for i, n in enumerate(CLASS_NAMES))
    (args.dst / "data.yaml").write_text(
        f"path: {args.dst.resolve().as_posix()}\ntrain: images/train\nval: images/val\ntest: images/test\n"
        f"names:\n{names}",
        encoding="utf-8",
    )
    report = {
        "seed": args.seed,
        "images": n_images,
        "scenes_by_category": {k: len(v) for k, v in sorted(categories.items())},
        "boxes": {CLASS_NAMES[c]: box_counts.get(c, 0) for c in (PANEL, WALL)},
        "images_with_both_classes": both,
        "full_frame_wall_boxes": full_frame_walls,
        "splits": stats,
        "warnings": warnings,
    }
    (args.dst / "split_report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report, indent=2))
    print(f"\nDataset written to {args.dst}. No scene appears in more than one split.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
