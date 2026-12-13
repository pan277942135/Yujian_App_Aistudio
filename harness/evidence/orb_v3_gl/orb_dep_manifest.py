# -*- coding: utf-8 -*-
"""Build an exact Tab3-Orb dependency ledger: demo source -> migrated target.

Reads both trees, matches by relative path under `orb/`, and emits a markdown
table plus a machine-readable JSON so the migration claim is auditable rather
than asserted.
"""
import json
import os

DEMO = r"D:\DB\AI-Orb-Demo\app\src\main\java\com\example\orb"
TARGET = r"D:\DB\Yujian_App_Aistudio\waterlight-renderer\src\main\java\com\yujian\ai\waterlight\orbv3"

# Files intentionally not migrated, with the reason. Anything absent from this map and from
# the target tree is reported as MISSING so an omission cannot slip through silently.
EXCLUDED = {
    "task/Tab2WaterWorldSceneRenderer.kt": "Tab2-only scene host; Tab3 does not use it",
    "task/Tab2UnderwaterBackgroundRenderer.kt": "Tab2-only underwater background",
    "task/Tab2LayoutGeometry.kt": "Tab2-only layout math",
    "task/Tab2SphereCompositeMath.kt": "Tab2-only sphere composite",
    "task/Tab2IndependentPerimeterController.kt": "Tab2-only perimeter driver",
    "task/Tab2DebugOptions.kt": "Tab2-only debug panel state",
    "task/PhotoSourceDecoder.kt": "photo EXIF/bitmap decode owned by the app layer, not the kernel",
    "ui/AIOrbCanvas.kt": "demo Compose canvas wrapper; production screen supplies its own SurfaceView host",
    "ui/AIOrbControls.kt": "demo tuning panel (880 lines of sliders); not part of the render kernel",
    "ui/AIOrbViewModel.kt": "demo-only parameter state holder",
    "ui/DemoTab.kt": "demo tab enum",
    "ui/OrbMaterialIcons.kt": "demo icon assets",
    "ui/Tab2WaterWorldCanvas.kt": "Tab2-only canvas",
    "ui/TaskRecognitionDemoScreen.kt": "demo recognition mock screen; production uses the real recognition flow",
}


def walk(root):
    out = {}
    for dp, _, fn in os.walk(root):
        for f in fn:
            if f.endswith(".kt"):
                p = os.path.join(dp, f)
                rel = os.path.relpath(p, root).replace("\\", "/")
                text = open(p, encoding="utf-8", errors="ignore").read()
                out[rel] = {"path": p, "lines": len(text.splitlines()), "bytes": os.path.getsize(p)}
    return out


demo = walk(DEMO)
target = walk(TARGET)

rows = []
for rel in sorted(demo):
    d = demo[rel]
    t = target.get(rel)
    if t:
        status = "MIGRATED"
        tlines = t["lines"]
    elif rel in EXCLUDED:
        status = "EXCLUDED"
        tlines = 0
    else:
        status = "MISSING"
        tlines = 0
    rows.append({
        "source": rel,
        "demoLines": d["lines"],
        "status": status,
        "targetLines": tlines,
        "reason": EXCLUDED.get(rel, ""),
    })

extra = sorted(set(target) - set(demo))

summary = {
    "demoFileCount": len(demo),
    "demoLines": sum(v["lines"] for v in demo.values()),
    "migrated": sum(1 for r in rows if r["status"] == "MIGRATED"),
    "excluded": sum(1 for r in rows if r["status"] == "EXCLUDED"),
    "missing": sum(1 for r in rows if r["status"] == "MISSING"),
    "targetExtraFiles": extra,
    "targetFileCount": len(target),
    "targetLines": sum(v["lines"] for v in target.values()),
}

os.makedirs(r"D:\DB\harness\evidence\orb_v3_gl", exist_ok=True)
with open(r"D:\DB\harness\evidence\orb_v3_gl\orb_dependency_ledger.json", "w", encoding="utf-8") as f:
    json.dump({"summary": summary, "files": rows}, f, ensure_ascii=False, indent=2)

md = ["| # | source (com/example/orb) | demo lines | status | target lines | note |",
      "|---|---|---|---|---|---|"]
for i, r in enumerate(rows, 1):
    md.append("| {i} | `{s}` | {dl} | {st} | {tl} | {n} |".format(
        i=i, s=r["source"], dl=r["demoLines"], st=r["status"], tl=r["targetLines"] or "-", n=r["reason"]))
with open(r"D:\DB\harness\evidence\orb_v3_gl\orb_dependency_ledger.md", "w", encoding="utf-8") as f:
    f.write("\n".join(md) + "\n")

print(json.dumps(summary, ensure_ascii=False, indent=2))
for r in rows:
    if r["status"] == "MISSING":
        print("MISSING:", r["source"])