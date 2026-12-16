#!/usr/bin/env python3
"""Create raster scan/install fallbacks matching OAFLIX's original launcher artwork."""
from pathlib import Path
import cairosvg

ROOT = Path(__file__).resolve().parents[1] / "android/app/src/main/res"
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

# This is a direct raster equivalent of the original mipmap-anydpi/ic_launcher.xml.
# Do not substitute the newer adaptive foreground artwork here.
SVG = """<svg xmlns="http://www.w3.org/2000/svg" width="108" height="108" viewBox="0 0 108 108">
<rect width="108" height="108" fill="#080808"/>
<path fill="#F20A18" fill-rule="evenodd" d="M54,9 C78,9 99,29 99,53 C99,78 79,99 54,99 C29,99 9,79 9,54 C9,29 29,9 54,9 Z M54,25 C38,25 25,38 25,54 C25,70 38,83 54,83 C70,83 83,70 83,54 C83,38 70,25 54,25 Z"/>
<path fill="#A9000B" d="M25,68 C37,63 52,54 65,42 C73,35 78,29 82,25 C91,33 96,43 97,54 C97,75 79,94 57,98 C40,98 25,88 17,74 Z"/>
</svg>"""


def main() -> None:
    for density, size in SIZES.items():
        folder = ROOT / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        # Android resources cannot contain XML and PNG of the same name in one folder.
        vector = folder / "ic_launcher.xml"
        if vector.exists():
            vector.unlink()
        cairosvg.svg2png(
            bytestring=SVG.encode("utf-8"),
            write_to=str(folder / "ic_launcher.png"),
            output_width=size,
            output_height=size,
        )
    # Intentionally preserve both original anydpi fallback vector and v26 adaptive icon.
    # The adaptive launcher remains untouched; raster densities help APK scanners/installers
    # that cannot decode adaptive-icon XML.


if __name__ == "__main__":
    main()
