#!/usr/bin/env python3
"""Create raster scan/install fallbacks from the original OAFLIX legacy launcher icon."""
from pathlib import Path
import cairosvg

ROOT = Path(__file__).resolve().parents[1] / "android/app/src/main/res"
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

# Exact raster equivalent of the original legacy mipmap-anydpi/ic_launcher.xml.
# Keep this separate from the adaptive foreground: the two original resources differ.
SVG = """<svg xmlns="http://www.w3.org/2000/svg" width="108" height="108" viewBox="0 0 108 108">
<rect width="108" height="108" fill="#080808"/>
<path fill="#E50914" fill-rule="evenodd" d="M54,17 A37,37 0,1 0,54 91 A37,37 0,1 0,54 17 M54,30 A24,24 0,1 1,54 78 A24,24 0,1 1,54 30"/>
<path fill="#FF3B45" d="M47,37 L47,71 L76,54 Z"/>
<path fill="#FFFFFFFF" d="M31,17 L36,17 L39,24 L34,24 Z"/>
</svg>"""


def main() -> None:
    for density, size in SIZES.items():
        folder = ROOT / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        # One resource name per density folder: replace only the temporary XML fallback.
        vector = folder / "ic_launcher.xml"
        if vector.exists():
            vector.unlink()
        cairosvg.svg2png(
            bytestring=SVG.encode("utf-8"),
            write_to=str(folder / "ic_launcher.png"),
            output_width=size,
            output_height=size,
        )
    # Never modify mipmap-anydpi/ic_launcher.xml or mipmap-anydpi-v26/ic_launcher.xml.


if __name__ == "__main__":
    main()
