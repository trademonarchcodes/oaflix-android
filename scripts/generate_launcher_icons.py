#!/usr/bin/env python3
"""Generate Android launcher assets from the exact OAFLIX artwork in drawable/oaflix_logo.png."""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1] / "android/app/src/main/res"
SOURCE = ROOT / "drawable/oaflix_logo.png"
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def load_logo() -> Image.Image:
    if not SOURCE.is_file():
        raise FileNotFoundError(f"Original OAFLIX logo not found: {SOURCE}")
    with Image.open(SOURCE) as original:
        return original.convert("RGBA")


def contain(image: Image.Image, size: int, fraction: float) -> Image.Image:
    """Scale without distortion or cropping, then centre on a square transparent canvas."""
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    logo = image.copy()
    max_side = int(size * fraction)
    logo.thumbnail((max_side, max_side), Image.Resampling.LANCZOS)
    canvas.alpha_composite(logo, ((size - logo.width) // 2, (size - logo.height) // 2))
    return canvas


def main() -> None:
    logo = load_logo()

    # Adaptive icons are masked by Android. Keep the supplied rounded-square artwork
    # inside the adaptive safe zone so the red outer corners and full O remain visible.
    foreground_dir = ROOT / "drawable-nodpi"
    foreground_dir.mkdir(parents=True, exist_ok=True)
    contain(logo, 1024, 0.70).save(
        foreground_dir / "oaflix_launcher_foreground.png", format="PNG", optimize=True
    )

    # Pre-26 launcher fallback: show the complete square artwork, without extra padding.
    for density, size in SIZES.items():
        folder = ROOT / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        contain(logo, size, 1.0).convert("RGB").save(
            folder / "ic_launcher.png", format="PNG", optimize=True
        )


if __name__ == "__main__":
    main()
