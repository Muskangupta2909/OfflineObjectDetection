# Dataset report: Electric Panel + Wall (2026-12-08)

## Status: NOT READY FOR TRAINING

The dataset currently contains **no `electric_panel` images**. All three panel sources are on
Roboflow Universe and the download is **blocked**: the Roboflow API key file was not found on
this computer (see "Missing data"). Training must not start until panel images are added and
this report is regenerated.

## Sources

| Source | URL | Licence | Commercial use | Modification | Downloaded | Accepted | Status |
|---|---|---|---|---|---|---|---|
| Electrical panel (Roboflow Universe) | https://universe.roboflow.com/eletrical-panel/electrical-panel-vwhe6 | unknown (not readable) | unknown | unknown | 0 | 0 | **BLOCKED** |
| Electrical (Roboflow Universe) | https://universe.roboflow.com/palcode/electrical-fbe76 | unknown | unknown | unknown | 0 | 0 | **BLOCKED** |
| Electrical devices (Roboflow Universe) | https://universe.roboflow.com/vit-atwcp/electrical-devices | unknown | unknown | unknown | 0 | 0 | **BLOCKED** |
| Google Open Images V7 | https://storage.googleapis.com/openimages/web/index.html | annotations CC BY 4.0, images CC BY 2.0 | yes | yes | class list only | 0 | **Not usable for walls**: `Wall` is not a box-annotated class (image-level tag only). Has boxed look-alikes (Suitcase, Filing cabinet, Cabinetry, Refrigerator) but their walls are unannotated, so they would add wrong "no wall" signal. Not used. |
| COCO 2017 panoptic | https://cocodataset.org | annotations CC BY 4.0; images per-image Flickr licence | yes (filtered) | yes (filtered) | 310 images (47 MB) + annotation JSON (35 MB via HTTP range reads) | **208** | Used for `wall` and look-alikes |

Roboflow Universe pages returned HTTP 403 (Cloudflare bot check) to automated access; data is only
available through the Roboflow API with a personal API key.

## COCO selection and rejection

Automatic filters (applied to every COCO 2017 train+val image containing a wall segment):

| Rejected before selection | Images |
|---|---|
| Licence is NonCommercial or NoDerivs (only CC BY, CC BY-SA, no known restrictions, US Gov kept) | 38,957 |
| Walls only as slivers (< 10% of image; policy: skip slivers) | 5,328 |
| Sizeable wall too sparse for one box (segment fills < 45% of its box, e.g. split by windows/doors) | 4,672 |
| Wall-only image with < 15% wall | 33 |

From the remaining candidates (437 look-alike scenes; 3,154 wall-only scenes) a seeded sample of
**90 look-alike + 220 wall-only** images was drawn, stratified by wall material, with full-frame
wall boxes kept to a minority. All 310 were downloaded (0 failures).

**Manual review:** every one of the 310 images was inspected on contact sheets with its boxes
drawn (`ml/electric_panel/review/coco_manual_review.csv` has each decision and reason).

| Manual review result | Images |
|---|---|
| Accepted: box mainly covers a real wall surface | **208** |
| Rejected: box covers mainly non-wall content (objects, floor, crowd, glass, several regions) | 36 |
| Rejected: too dark or blurry to verify | 17 |
| Rejected: fence, gate, railing or wooden post | 13 |
| Rejected: rock, zoo enclosure or natural rock face | 12 |
| Rejected: sports/stage/exhibition backdrop, banner, billboard | 10 |
| Rejected: collage, photo of a photo, 3D render, overexposed | 8 |
| Rejected: wall only a thin/ambiguous sliver | 6 |
| **Total rejected** | **102** (33%) |

## Accepted images per class

| | Images | Boxes |
|---|---|---|
| `electric_panel` | **0** | **0** |
| `wall` | 208 | 221 |
| both classes in one image | 0 | |
| wall-only scenes | 137 | |
| look-alike scenes (wall + cabinet 55 / suitcase 13 / refrigerator 9, never labelled as panel) | 71 | |
| background images (no boxes) | 0 | |

Wall materials (COCO category of each image's walls): other 83, brick 40, tile 40, stone 37, wood 21.
Full-frame wall boxes: 23 of 221 (10%; policy limit 30%).

## Annotation quality checks (all on the final `data/` folder)

| Check | Result |
|---|---|
| Label format: 5 values, class ∈ {0, 1}, coordinates in 0–1, box inside image, non-zero size | 221/221 valid |
| Image ↔ label file name matching | 0 mismatches |
| Corrupt images (Pillow verify) | 0 |
| Near-duplicates across scenes (perceptual hash) | none flagged |
| Scene leakage between splits (independent re-check) | none |
| Generated/invented labels | none: wall boxes are COCO's own segment boxes, manually reviewed |

**Known annotation limitation:** COCO marks wall *areas*, not wall *faces*. One COCO segment
covers all pixels of a wall type in an image, so a box can span two faces of a corner. The
sparsity filter and manual review removed the worst cases, but this differs from the README
policy ("one box per wall face"). Panel images added later must follow the README policy.

## Split (70/20/10, by scene, seed 42)

| Split | Images | Wall boxes | Panel boxes | Look-alike scenes |
|---|---|---|---|---|
| train | 146 | 152 | 0 | 56 |
| val | 42 | 47 | 0 | 11 |
| test | 20 | 22 | 0 | 4 |

Each COCO image is its own scene (no grouping information exists in COCO).

## Licences and attribution

- Images: CC BY 2.0 (135), CC BY-SA 2.0 (72), No known copyright restrictions (1). All allow
  commercial use and modification. **CC BY-SA** requires that adapted images be shared under the
  same licence; keep this in mind if the dataset itself is redistributed.
- COCO does not record author names; attribution is given by the original Flickr URL
  (`attribution.txt`, `dataset_sources.csv`).
- COCO annotations: CC BY 4.0, (c) COCO Consortium.

## Missing data

1. **All `electric_panel` images (blocking).** The Roboflow API key file was not found at
   `C:\Users\muska\.roboflow_api_key` or `C:\Users\muska\.roboflow_api_key.txt`, so the three
   Universe datasets could not be inspected, licence-checked or downloaded.
2. **Panel images will not have wall boxes.** Roboflow panel datasets only box the panel. Under the
   two-class policy, visible walls in those images must also be boxed, otherwise the model learns
   that walls around panels are background. Plan: add wall boxes to panel images in Roboflow
   (assisted, then manually verified) before training.
3. Background images (no panel, no wall) are 0; a few are useful (aim 5%).
4. Total is below the 450–500 target until panel images are added.

## Update 2026-12-08 17:12: additional panel sources

| Source | Web page | API without key | Status |
|---|---|---|---|
| https://universe.roboflow.com/objectdetectionseperatemodels/electric-panel | HTTP 403 (Cloudflare) | HTTP 401 (authentication required) | **BLOCKED**: versions, licence, image count and classes unknown |
| https://universe.roboflow.com/afifafatima/electrical-fbe76-7qbzn | HTTP 403 (Cloudflare) | HTTP 401 (authentication required) | **BLOCKED**: same |

The API key file still does not exist (`C:\Users\muska\.roboflow_api_key` and `.roboflow_api_key.txt`
both missing). Nothing was downloaded and the dataset is unchanged: still **208 wall images,
0 electric_panel images, NOT READY FOR TRAINING**.

Backup of the current dataset: `backups/data_walls208_20261208_171244.zip`
(208 images, 208 labels, integrity check OK).

## Reproduce

```
tools/prepare_coco_walls.py   # select + download COCO walls/look-alikes (licence-filtered)
tools/contact_sheets.py       # review sheets
review/coco_manual_review.csv # manual decisions
tools/build_dataset.py        # merge reviewed sources, split with split_by_panel.py, write sources/attribution
tools/roboflow_fetch.py       # Roboflow metadata/export (needs the API key file)
```
