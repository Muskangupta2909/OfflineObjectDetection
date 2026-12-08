"""Draw YOLO boxes on images and tile them into numbered contact sheets for manual review.

Usage: python contact_sheets.py --images <dir> --labels <dir> --out <dir> [--per-sheet 20]
Green = electric_panel (class 0), blue = wall (class 1). Each tile shows its index and file stem.
"""
import argparse
from pathlib import Path

from PIL import Image, ImageDraw

COLORS = {0: (0, 220, 0), 1: (40, 120, 255)}
TILE = 320


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--images", type=Path, required=True)
    p.add_argument("--labels", type=Path, required=True)
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--per-sheet", type=int, default=20)
    a = p.parse_args()
    a.out.mkdir(parents=True, exist_ok=True)
    files = sorted(a.images.glob("*.jpg")) + sorted(a.images.glob("*.png"))
    cols = 5
    index_lines = []
    for s in range(0, len(files), a.per_sheet):
        batch = files[s:s + a.per_sheet]
        rows = (len(batch) + cols - 1) // cols
        sheet = Image.new("RGB", (cols * TILE, rows * (TILE + 18)), (20, 20, 20))
        for i, f in enumerate(batch):
            im = Image.open(f).convert("RGB")
            w, h = im.size
            d = ImageDraw.Draw(im)
            lab = a.labels / f"{f.stem}.txt"
            if lab.exists():
                for line in lab.read_text().splitlines():
                    if line.strip():
                        c, x, y, bw, bh = line.split()
                        c, x, y, bw, bh = int(c), float(x), float(y), float(bw), float(bh)
                        d.rectangle(((x - bw / 2) * w, (y - bh / 2) * h, (x + bw / 2) * w, (y + bh / 2) * h),
                                    outline=COLORS.get(c, (255, 0, 0)), width=max(3, w // 120))
            im.thumbnail((TILE, TILE))
            ox, oy = (i % cols) * TILE, (i // cols) * (TILE + 18)
            sheet.paste(im, (ox + (TILE - im.width) // 2, oy + 18))
            ImageDraw.Draw(sheet).text((ox + 4, oy + 2), f"{s + i}: {f.stem[-12:]}", fill=(255, 255, 0))
            index_lines.append(f"{s + i}\t{f.name}")
        sheet.save(a.out / f"sheet_{s // a.per_sheet:02d}.jpg", quality=85)
    (a.out / "index.tsv").write_text("\n".join(index_lines) + "\n", encoding="utf-8")
    print(f"{len(files)} images -> {(len(files) + a.per_sheet - 1) // a.per_sheet} sheets in {a.out}")


if __name__ == "__main__":
    main()
