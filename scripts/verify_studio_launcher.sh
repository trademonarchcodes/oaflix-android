#!/usr/bin/env bash
# Validate that the generated launcher points to the canonical Manifest M image.
set -euo pipefail
cd "$(dirname "$0")/.."
RES="android/app/src/main/res"
test -s "$RES/drawable-nodpi/manifest_launcher_foreground.png"
python3 - <<'PY'
from pathlib import Path
from xml.etree import ElementTree as ET
ns = "{http://schemas.android.com/apk/res/android}"
manifest = ET.parse("android/app/src/main/AndroidManifest.xml").getroot()
app = manifest.find("application")
assert app.attrib[ns + "label"] == "@string/app_name"
for attr in ("icon", "roundIcon"):
    assert app.attrib[ns + attr] == "@mipmap/ic_launcher", attr
adaptive = ET.parse("android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml").getroot()
background = adaptive.find("background")
assert background is not None and background.attrib[ns + "drawable"] == "@color/oaflix_icon_background"
foreground = adaptive.find("foreground")
assert foreground is not None and foreground.attrib[ns + "drawable"] == "@drawable/manifest_launcher_foreground"
legacy = ET.parse("android/app/src/main/res/mipmap-anydpi/ic_launcher.xml").getroot()
assert legacy.attrib[ns + "src"] == "@drawable/manifest_launcher_foreground"
assert Path("android/app/src/main/res/drawable-nodpi/manifest_launcher_foreground.png").stat().st_size > 10000
print("Manifest M launcher image and Android icon references verified.")
PY
