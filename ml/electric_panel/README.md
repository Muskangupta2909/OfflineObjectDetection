# Electric Panel + Wall detector: dataset and training

Trains one object detection model with **two classes**:

| id | class | meaning |
|---|---|---|
| 0 | `electric_panel` | the complete outer enclosure of an electrical distribution board / panel |
| 1 | `wall` | a visible wall face (see the wall policy below) |

This folder is **not** part of the app build. Nothing is shipped until a trained and validated
`.tflite` model is copied into `app/src/main/assets/`.

| Step | File | Who |
|---|---|---|
| 1. Collect and annotate images | this guide | you |
| 2. Validate and split 70/20/10 by scene | `split_by_panel.py` | you (Colab or locally) |
| 3. Train, evaluate, export, validate TFLite | `train_electric_panel.ipynb` | you, in Google Colab (GPU) |

Model: Ultralytics **YOLO11n**, licensed **AGPL-3.0**. A closed-source or commercial app
must be open-sourced or use an Ultralytics Enterprise licence.

---

## 1. Safety and permissions

- Photograph **closed** panels only. Never open covers or touch live equipment.
- Only photograph places you are allowed to. Avoid people, faces and personal data.
- Record the source and licence of any image you did not take yourself.

## 2. What to collect

Initial target: **450–500 images**, then evaluate whether more are needed (step 7).
Suggested mix:

| Image type | Share | Contains |
|---|---|---|
| Panel mounted on a wall | ~45% | `electric_panel` + `wall` |
| Panel where the wall is not usable (tight close-up, cabinet, outdoor pillar) | ~10% | `electric_panel` only |
| Wall without a panel (plain, concrete, brick, tiled, exterior, with doors/windows/furniture) | ~30% | `wall` only |
| Look-alikes and background: suitcases, metal cabinets, lockers, server racks, fridges, meters, switch plates, junction boxes | ~15% | `wall` if a wall is visible, **never** `electric_panel` |

Vary: panel type (residential, MCB board, industrial, wall-mounted), colour, size, angle
(straight to 60°), distance (close-up to far, panel 5–15% of the frame), lighting (daylight,
dim, flash, shadow), and wall material, colour and texture. Include images with **2+ panels**.
Prefer real phone photos; product images ≤ 10%. Take **2–6 photos per scene**, not 30.

## 3. File naming (required for a leak-free split)

Name every image after the **physical scene** (one location / one wall) before uploading:

```
S0001_01.jpg  S0001_02.jpg  S0001_03.jpg   <- three photos of the same scene
S0002_01.jpg ...
BG_suitcase_001.jpg                         <- background image with NO boxes at all (rare)
```

All photos of one scene stay in one split. Roboflow's renamed files
(`S0001_01_jpg.rf.<hash>.jpg`) are handled by the script. `P0001_...` names are accepted too.

## 4. Annotation policy

Create a Roboflow **Object Detection** project with exactly two classes, in this order:
`electric_panel`, `wall`. Upload everything into *train* (the script does the real split).

### electric_panel
- One tight box around the **complete visible outer enclosure** (frame or door edge),
  not the internal MCB rows. Open transparent door: box the whole enclosure.
- Partly visible (cut by the frame or occluded): box the visible part if ≥ ~30% is visible.
- Several panels: one box each, including small distant ones.
- Never box individual MCBs, RCCBs, switches or meters. Never box suitcases or cabinets.

### wall (be consistent; this decides wall accuracy)
- **One box per continuous wall face.** A corner shows two faces: two boxes.
- Box the **visible extent of that face**: from where it meets the ceiling/floor/other wall/
  image edge. Floor and ceiling are **not** wall.
- **Objects mounted on or standing in front of the wall** (panels, switches, pictures, pipes,
  furniture) **stay inside the wall box**. Boxes overlap; that is expected. The panel still gets
  its own `electric_panel` box.
- **Doors and windows:** a box can't exclude them. If a door/window takes up **more than ~40%**
  of the face, box the wall sections on either side **separately** instead of one box over the
  opening. Never draw a box around a door or window alone.
- Skip slivers: don't annotate a wall region smaller than ~10% of the image.
- **Do not lazily box the whole image.** Only when the wall genuinely fills the frame edge to
  edge (e.g. close-up of a panel on a plain wall) is a full-frame wall box correct. Keep these a
  minority; the script warns if more than 30% of wall boxes are near full-frame.
- Ambiguous scenes (glass walls, partitions, wall hidden by shelving): leave the wall
  unannotated and prefer not to include the image.

### Review
Open every image once more: no missed panels, no loose boxes, policy applied the same way.

### Export
Generate a version **without augmentations**, preprocessing **Auto-Orient on**, resize off
(or "fit within 1280"), then **Export → YOLOv8/YOLO11 format** and download the zip.

## 5. Folder structure

Input (unzipped Roboflow export; any of train/valid/test may exist):

```
roboflow_export/
  train/images/*.jpg  train/labels/*.txt   (valid/, test/ optional)
```

Output of `split_by_panel.py`:

```
electric_panel_dataset/
  images/{train,val,test}/   labels/{train,val,test}/
  data.yaml                  <- names: 0 electric_panel, 1 wall
  split_report.json          <- counts per split and class, warnings
```

Label lines: `<class> <x_center> <y_center> <width> <height>`, normalised 0–1.

## 6. Validate and split

```bash
python split_by_panel.py --src roboflow_export --dst electric_panel_dataset --seed 42
```

Checks every label (class 0/1, 5 values, inside 0–1, non-empty box), groups by scene,
splits **scene groups** 70/20/10, stratified so every split has panel scenes, wall-only scenes
and look-alikes, verifies no scene is in two splits, flags near-duplicates (needs Pillow) and
reports class balance. Fix every ERROR; review the WARNINGs.

## 7. Train and judge

Run `train_electric_panel.ipynb` in Colab (GPU runtime) and send back `results.zip`.
Decide whether more data is needed from the **per-class** test metrics and the error review,
especially: panels missed on walls, walls detected as panels, suitcases/cabinets detected as
panels. Expect `wall` to score lower than `electric_panel`; its box boundaries are inherently
ambiguous.
