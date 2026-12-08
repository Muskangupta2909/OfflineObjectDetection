# Wall and Electric Panel detection: diagnosis (2026-12-08)

Device: moto g35 5G (Android 16). Test: `app/src/androidTest/.../WallPanelDiagnosticTest.kt`
(instrumentation, run on the phone, result `OK (1 test)`). Raw output: one row per detection.

Inputs (test-only, attribution in `app/src/androidTest/assets/diag/ATTRIBUTION.txt`):
- **20 wall images**: the test split of `ml/electric_panel/data` (COCO, manually reviewed walls).
- **16 electrical panel images**: Wikimedia Commons, residential/European MCB boards, load centres,
  industrial cabinets; closed and open; close, mid and one far-away panel.

Both existing models were run exactly as the app runs them (EfficientDet: app's detector, same
320x320 stretch as the live analyzer; ML Kit: same bundled model). Thresholds lowered to 0.10 for
diagnosis only; "shown" = the app would display it (>= 0.50).

## 1. Which model does what

| App path | Model | Output | Classes |
|---|---|---|---|
| Live camera (Scanner) | EfficientDet-Lite0, LiteRT 1.4.2 | boxes + label + % | 80 COCO objects |
| Use photo (camera capture and gallery) | ML Kit Image Labeling (bundled) | labels for the **whole image**, no boxes | 446 general labels |

## 2. Do the models have these classes?

| Class | EfficientDet-Lite0 | ML Kit |
|---|---|---|
| wall | **no** | **yes**: "Wall" (whole-image label only, no box) |
| electric panel / distribution board | **no** (nearest: refrigerator, suitcase, tv, oven, microwave) | **no** (nearest: Cabinetry, Metal, Whiteboard) |

## 3. Results

### Wall images (20)

| Model | Result |
|---|---|
| EfficientDet (live) | **0/20 wall** (class does not exist). Shows the objects in front: person 18, toilet 6, bed 3, sink 3, clock 2, ... |
| ML Kit (Use photo) | **"Wall" in 3/20** (0.88, 0.91, 0.91). Absent (< 0.10) in 17/20; no scores between 0.10 and 0.50. Dominant labels: Room 10, Building 7, Chair 7, Tableware 6, Tile 5. |

### Electric panel images (16)

| Model | Result |
|---|---|
| EfficientDet (live) | **0/16 electric panel** (class does not exist). **False detections shown in the app: "refrigerator" on 6/16 (0.50–0.80) and "suitcase" on 1/16 (4 boxes, 0.50–0.67).** 9/16 show nothing; near-misses below 0.50: refrigerator, book, suitcase, cat, tv, train, traffic light. |
| ML Kit (Use photo) | **0/16 electric panel** (no such label). Shown labels: Metal 6, Building 6, Room 5, **Wall 3** (correct for the wall around the panel), Musical instrument 2, Tire 2, Mobile phone 1. 3/16 get no label >= 0.50. |

## 4. Pipeline checks (is anything broken in the code?)

| Check | Result | Evidence |
|---|---|---|
| Labels / class mapping | correct | EfficientDet label map extracted from the model file (90 slots, 80 classes; index 0 = person); ML Kit returns its own label text |
| Confidence thresholds | as designed | EfficientDet 0.50 (app), ML Kit DEFAULT_OPTIONS 0.50. Lowering them does **not** help: ML Kit "Wall" scores are either >= 0.88 or < 0.10; panels never get a panel class at any threshold |
| Preprocessing | correct | uint8 RGB 320x320, tensor layout validated at load (earlier QA run) |
| Rotation | correct | camera frames rotated 0/90/180/270 give the same boxes (IoU >= 0.96), earlier QA run |
| EXIF orientation | correct | rotated JPEGs decode upright, earlier QA run |
| Box decoding / mapping | correct | boxes land on the right objects (desk scene, chairs, live laptop box on the phone) |

## 5. Root cause

**Not a code bug. Neither existing model was trained to recognise an electric panel, and the
live detector has no wall class.** The live camera can never output "wall" or "electric panel";
it can only pick the closest of its 80 classes, which produces false "refrigerator" and
"suitcase" boxes on panels. ML Kit can only say "Wall" for the whole image, and rarely does.

## 6. What is needed to fix it

A custom detector with the classes `electric_panel` and `wall` (planned: YOLO11n, exported to
TFLite, added as a separate pipeline next to EfficientDet). Status:

| Requirement | Status |
|---|---|
| Wall training data | 208 reviewed images (COCO) |
| **Electric panel training data** | **0 images: BLOCKED** (Roboflow API key file missing; or collect/annotate own photos) |
| Wall boxes on panel images | needed when panel images are added |
| Training (Colab notebook ready) | must not start until panels are in the dataset |
| Android integration (detector interface, YOLO decoding + NMS, Panel/Wall mode) | designed, not implemented; needs the exported model's real tensor layout |

No model was trained, no labels were invented and the Android app code was not changed.
