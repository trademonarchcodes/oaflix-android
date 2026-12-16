#!/usr/bin/env python3
"""Rasterize the exact OAFLIX adaptive launcher foreground for APK icon readers."""
from pathlib import Path
import cairosvg

ROOT = Path(__file__).resolve().parents[1] / "android/app/src/main/res"
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

# These paths and colors intentionally mirror drawable/ic_launcher_foreground.xml.
SVG = """<svg xmlns="http://www.w3.org/2000/svg" width="108" height="108" viewBox="0 0 108 108">
<rect width="108" height="108" fill="#080808"/>
<path fill="#A90012" fill-rule="evenodd" d="M54,7 C79.96,7 101,28.04 101,54 C101,79.96 79.96,101 54,101 C28.04,101 7,79.96 7,54 C7,28.04 28.04,7 54,7 Z M54,29 C40.19,29 29,40.19 29,54 C29,67.81 40.19,79 54,79 C67.81,79 79,67.81 79,54 C79,40.19 67.81,29 54,29 Z"/>
<path fill="#F20A18" fill-rule="evenodd" d="M54,9 C78.85,9 99,29.15 99,54 C99,78.85 78.85,99 54,99 C29.15,99 9,78.85 9,54 C9,29.15 29.15,9 54,9 Z M54,27 C39.09,27 27,39.09 27,54 C27,68.91 39.09,81 54,81 C68.91,81 81,68.91 81,54 C81,39.09 68.91,27 54,27 Z"/>
<path fill="none" stroke="#FFFFA0A8" stroke-opacity=".88" stroke-width="3.2" stroke-linecap="round" d="M22,39 C27,24 40,16 54,16"/>
<path fill="none" stroke="#FFFF5B68" stroke-opacity=".72" stroke-width="2" stroke-linecap="round" d="M18,51 C18,45 19,41 21,37"/>
<path fill="none" stroke="#78000D" stroke-opacity=".82" stroke-width="4" stroke-linecap="round" d="M87,68 C82,83 69,92 54,92"/>
</svg>"""


def main() -> None:
    for density, size in SIZES.items():
        folder = ROOT / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        vector = folder / "ic_launcher.xml"
        if vector.exists():
            vector.unlink()
        cairosvg.svg2png(bytestring=SVG.encode("utf-8"), write_to=str(folder / "ic_launcher.png"),
                         output_width=size, output_height=size)
    # Make the raster launcher icon the actual manifest-resolved icon.
    # Some APK scanners cannot decode adaptive-icon XML and substitute a robot.
    for fallback in (ROOT / "mipmap-anydpi/ic_launcher.xml",
                     ROOT / "mipmap-anydpi-v26/ic_launcher.xml"):
        if fallback.exists():
            fallback.unlink()


if __name__ == "__main__":
    main()
