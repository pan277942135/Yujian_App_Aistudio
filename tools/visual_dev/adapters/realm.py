"""Stage a Debug-only overlay of the real archive home. No checkout edits."""
from pathlib import Path
import argparse
import hashlib
import json
import re

TOOLS = Path(__file__).resolve().parents[1]
ROOT = TOOLS.parents[1]
BASE = ROOT / "app/src/main/java/com/yujian/ai/ui/home/aquaglass"
KNOBS = ("LAYOUT", "GLASS", "SKY", "LIGHT", "TEXT")


def replace(source, before, after):
    if source.count(before) != 1:
        raise ValueError("Review changed R3 anchor " + before)
    return source.replace(before, after)


def stage(out):
    out = out.resolve()
    if out.is_relative_to(ROOT) or any((p / ".git").exists() for p in out.parents):
        raise ValueError("Use a new private directory outside Git")
    out.mkdir(mode=0o700, parents=True)
    sources = {name: (BASE / (name + ".kt")).read_text()
               for name in ("HomeRealmScene", "RealmCanvas", "RealmWater")}
    hashes = {name: hashlib.sha256(text.encode()).hexdigest() for name, text in sources.items()}
    probe = (TOOLS / "HomeProbe.kt.in").read_text()
    probe = replace(probe, '"LEAN")) return null', '"LEAN",' +
                    ','.join(json.dumps(k) for k in KNOBS) + ')) return null')
    probe += """
internal fun PilotValue?.gain(name: String) = if (this?.group == name) knob else 1f
"""
    scene = replace(sources["HomeRealmScene"], "val engine=remember(session,h){ RealmCanvas(h) }",
                    """val engine=remember(session,h){ RealmCanvas(h) }
        val tune = glassPilot(true)
        val receipt = remember(tune) { java.util.concurrent.atomic.AtomicBoolean() }""")
    scene = replace(scene, "val c=drawContext.canvas.nativeCanvas", """val c=drawContext.canvas.nativeCanvas
            engine.applyPilot(tune)
            if (tune != null && receipt.compareAndSet(false, true)) {
                Log.i("VisualRealm", "run=${tune.run} group=${tune.group} gain=${tune.knob} " +
                    "scene=${page.lake} size=${size.width}x${size.height}")
            }""")
    scene = replace(scene, "top=screenHeight*.265f", 'top=screenHeight*.265f*tune.gain("LAYOUT")')
    scene = replace(scene, 'RealmHeading(unit,', 'RealmHeading(unit*tune.gain("TEXT"),')
    for color in ("0x800a3437", "0xad052c32"):
        old = "Color(" + color + ")"
        scene = replace(scene, old, old + '.copy(alpha=(' + old + '.alpha*tune.gain("GLASS")).coerceIn(0f,1f))')
    sources["HomeRealmScene"] = scene
    sources["RealmCanvas"] = replace(sources["RealmCanvas"], "val water=RealmWater(h)", """val water=RealmWater(h)
    fun applyPilot(p: PilotValue?) {
        water.skyGain = p.gain("SKY")
        water.lightGain = p.gain("LIGHT")
    }""")
    water = replace(sources["RealmWater"], "private val skyShade =", """var skyGain = 1f
    var lightGain = 1f
    private val skyShade =""")
    water = replace(water, "c.drawRect(0f, 0f, 393f, depth, ink)", """ink.alpha=(255*skyGain).toInt().coerceIn(0,255)
            c.drawRect(0f, 0f, 393f, depth, ink)
            ink.alpha=255""")
    water = replace(water, "ink.alpha=(alpha*255).toInt().coerceIn(0,255)",
                    "ink.alpha=(alpha*255*lightGain).toInt().coerceIn(0,255)")
    sources["RealmWater"] = water
    inputs = out / "src"
    inputs.mkdir()
    for name, text in {**sources, "HomeProbe": probe}.items():
        (inputs / (name + ".kt")).write_text(text)
    (out / "sources.json").write_text(json.dumps(hashes, indent=2))
    path = str(inputs)
    if not re.fullmatch(r"[a-zA-Z0-9._/ -]+", path):
        raise ValueError("Unsafe Gradle source path")
    (out / "debug.gradle").write_text("""
gradle.beforeProject { project ->
    if (project.path == ':app') {
        project.afterEvaluate {
            project.tasks.configureEach { task ->
                if (task.name != 'compileDebugKotlin') return
                def originals = ['HomeRealmScene.kt', 'RealmCanvas.kt', 'RealmWater.kt'].collect {
                    project.file("src/main/java/com/yujian/ai/ui/home/aquaglass/" + it).canonicalFile
                }
                task.exclude { entry -> originals.contains(entry.file.canonicalFile) }
                task.source(project.fileTree('""" + path + """'))
            }
        }
    }
}
""")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path)
    stage(parser.parse_args().out)
