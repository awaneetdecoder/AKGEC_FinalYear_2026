#!/usr/bin/env python3
"""
Held-out evaluation of the garbage detector - closes paper limitation 5.4-(i): the numbers in
Table 3 were measured on the same 200 images used to pick the best checkpoint.

How to do it properly
  1. Collect 150+ NEW street photos that were never in train/valid (different streets / days / phones).
     Label them in Roboflow with the same 20 classes and export as "YOLOv11" -> you get a `test/` split.
  2. Put best.pt (your epoch-99 weights) and the exported dataset on this machine.
  3. pip install ultralytics
  4. python ml/evaluate_detector.py --weights best.pt --data path/to/data.yaml

Writes ml/eval_report.json and prints a table you can paste into the paper.
"""
import argparse, json
from ultralytics import YOLO

ap = argparse.ArgumentParser()
ap.add_argument("--weights", required=True)
ap.add_argument("--data", required=True, help="data.yaml that has a `test:` entry")
ap.add_argument("--conf", type=float, default=0.495, help="operating threshold used by the backend")
ap.add_argument("--imgsz", type=int, default=640)
args = ap.parse_args()

model = YOLO(args.weights)
# split='test' is the held-out set; the paper's numbers used split='val'.
m = model.val(data=args.data, split="test", imgsz=args.imgsz, conf=args.conf, plots=True)

report = {
    "split": "test",
    "conf_threshold": args.conf,
    "precision": float(m.box.mp),
    "recall": float(m.box.mr),
    "mAP50": float(m.box.map50),
    "mAP50_95": float(m.box.map),
    "per_class_AP50": {model.names[i]: float(v) for i, v in zip(m.box.ap_class_index, m.box.ap50)},
}
json.dump(report, open("ml/eval_report.json", "w"), indent=2)

print(f"\nHELD-OUT TEST  P={report['precision']:.4f}  R={report['recall']:.4f}  mAP@0.5={report['mAP50']:.4f}  mAP@0.5:0.95={report['mAP50_95']:.4f}")
weak = sorted(report["per_class_AP50"].items(), key=lambda kv: kv[1])[:5]
print("Weakest classes (candidates for more data):", ", ".join(f"{k}={v:.2f}" for k, v in weak))
print("Report saved to ml/eval_report.json. Compare with Table 3: a drop of a few points is expected and honest.")
