from pathlib import Path
from zipfile import ZipFile
import hashlib,re,sys
builds=[p for p in Path("recognition-ui/build/generated").rglob("BuildConfig.java") if "/debug/" in str(p)]
assert len(builds)==1,builds
cfg=builds[0].read_text()
for flag in "DEBUG R14_REALM R161_REVEAL R22 R22_OBSERVE R22_TEXTURE R22_RIM R22_GLINT R262 R262_SCENES".split():
    assert re.search(r'\b'+flag+r'\s*=\s*(?:true|Boolean\.parseBoolean\("true"\))\s*;',cfg),flag
    print(flag,"ON")
pairs=Path("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/realm/RealmPairs.kt").read_text()
checks=re.findall(r'"(v10/[^"]+\.png)",\s*"([0-9a-f]{64})"',pairs)
assert len(dict(checks))==10
with ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None
    files=z.namelist()
    assert {p.split('/')[1] for p in files if p.startswith('lib/') and p.endswith('.so')}=={'arm64-v8a'}
    assert not any(p.endswith(('.keystore','.jks','.pem','.p12')) for p in files)
    assert any(b'Lcom/yujian/ai/ui/recognition/v3/PreQa;' in z.read(p) for p in files if p.endswith('.dex'))
    for name, sha in checks:
        assert hashlib.sha256(z.read("assets/fish_realm/"+name)).hexdigest()==sha,name
        print(name,sha)
    print("Models / native code", [p for p in files if p.endswith(('.task','.onnx','.tflite','.so'))])
