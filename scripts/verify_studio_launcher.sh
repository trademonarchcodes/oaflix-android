#!/usr/bin/env bash
# This pin records the approved Manifest M launcher assets; preserve their bytes.
set -euo pipefail
cd "$(dirname "$0")/.."
RES="android/app/src/main/res"
check_asset() {
  local expected="$1" path="$2"
  local actual
  actual="$(git hash-object "$path")"
  test "$actual" = "$expected" || {
    echo "Manifest launcher asset mismatch: $path" >&2
    exit 1
  }
}
check_asset 626db9af98c126688318d1584c974cffea44ed9c "$RES/drawable/ic_launcher_foreground.xml"
check_asset 3a63c3a12f23751351dec120422926c3a6692c49 "$RES/mipmap-anydpi-v26/ic_launcher.xml"
check_asset 626db9af98c126688318d1584c974cffea44ed9c "$RES/mipmap-anydpi/ic_launcher.xml"
check_asset 0bdaeca9e11e7b3d23e0e615a7f3475040197d27 "$RES/values/colors.xml"
python3 - <<'PY'
from pathlib import Path
from xml.etree import ElementTree as ET
manifest = ET.parse("android/app/src/main/AndroidManifest.xml").getroot()
app = manifest.find("application")
ns = "{http://schemas.android.com/apk/res/android}"
assert app.attrib[ns + "label"] == "@string/app_name"
strings = ET.parse("android/app/src/main/res/values/strings.xml").getroot()
assert strings.find("string[@name='app_name']").text == "Manifest Cinema"
for attr in ("icon", "roundIcon"):
    assert app.attrib[ns + attr] == "@mipmap/ic_launcher", attr
res = Path("android/app/src/main/res")
assert not list(res.glob("mipmap-*/ic_launcher_package.*")), "Distinct package icon must not return"
assert not list(res.glob("mipmap-*/ic_launcher.png")), "Renderer must not overwrite Studio launcher selection"
PY
check_asset 24328bcd76fbb1bb471e86c8c6d99317a0a4e13a "$RES/drawable/oaflix_logo.png"
test -s "$RES/drawable-nodpi/ic_stat_oaflix.png"
echo "Viewer manifest and four launcher assets match the approved Manifest M launcher icon."
