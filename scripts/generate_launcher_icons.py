#!/usr/bin/env python3
"""Generate Android launcher fallbacks from the repository's original OAFLIX logo."""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1] / "android/app/src/main/res"
SOURCE = ROOT / "drawable/oaflix_logo.png"
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def make_icon(size: int) -> Image.Image:
    with Image.open(SOURCE) as original:
        logo = original.convert("RGBA")

    # Preserve the supplied logo artwork and aspect ratio; never redraw or recolor it.
    canvas = Image.new("RGBA", (size, size), (8, 8, 8, 255))
    max_logo = int(size * 0.82)
    logo.thumbnail((max_logo, max_logo), Image.Resampling.LANCZOS)
    x = (size - logo.width) // 2
    y = (size - logo.height) // 2
    canvas.alpha_composite(logo, (x, y))
    return canvas.convert("RGB")


def main() -> None:
    if not SOURCE.is_file():
        raise FileNotFoundError(f"Original OAFLIX logo not found: {SOURCE}")
    for density, size in SIZES.items():
        folder = ROOT / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        make_icon(size).save(folder / "ic_launcher.png", format="PNG", optimize=True)


if __name__ == "__main__":
    main()
