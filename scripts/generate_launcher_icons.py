#!/usr/bin/env python3
"""Generate raster OAFLIX launcher-icon fallbacks from the existing red-ring mark.

The adaptive icon remains enabled on Android 8+. Raster mipmap PNGs ensure
APK scanners and older Android tooling can also read the exact app icon.
"""
from pathlib import Path
from PIL import Image, ImageDraw
import math

ROOT = Path(__file__).resolve().parents[1] / "android/app/src/main/res"
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def render(size: int) -> Image.Image:
    scale = 4
    n = size * scale
    cx = cy = n / 2
    outer = n * 0.425
    inner = n * 0.235
    image = Image.new("RGBA", (n, n), (8, 8, 8, 255))
    pixels = image.load()

    for y in range(n):
        for x in range(n):
            dx, dy = (x - cx) / outer, (y - cy) / outer
            radius = math.sqrt(dx * dx + dy * dy)
            if inner / outer <= radius <= 1.0:
                # Glossy red metal: illuminated upper-left, deeper lower-right.
                light = max(0.0, 1.0 - ((dx + 0.42) ** 2 + (dy + 0.55) ** 2) ** 0.5)
                shade = max(0.0, (dx + dy + 0.35) / 2.0)
                red = int(max(75, min(255, 224 + 34 * light - 112 * shade)))
                green = int(max(0, min(80, 8 + 30 * light - 20 * shade)))
                blue = int(max(4, min(55, 15 + 18 * light - 14 * shade)))
                pixels[x, y] = (red, green, blue, 255)

    draw = ImageDraw.Draw(image)
    # Specular sweep on the upper-left edge and a subtle lower-right rim.
    box = (cx - outer * 0.88, cy - outer * 0.88, cx + outer * 0.88, cy + outer * 0.88)
    draw.arc(box, start=198, end=268, fill=(255, 177, 177, 245), width=max(2, n // 90))
    draw.arc(box, start=18, end=104, fill=(104, 0, 12, 220), width=max(2, n // 80))
    image = image.resize((size, size), Image.Resampling.LANCZOS)
    return image.convert("RGB")


def main() -> None:
    for density, size in SIZES.items():
        folder = ROOT / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        # Remove density-specific vector XML so the PNG is the unambiguous
        # legacy launcher resource in the final APK.
        xml = folder / "ic_launcher.xml"
        if xml.exists():
            xml.unlink()
        render(size).save(folder / "ic_launcher.png", format="PNG", optimize=True)

    # Remove the generic any-density vector fallback; density PNGs above
    # serve pre-adaptive launchers and icon-extraction tools.
    fallback = ROOT / "mipmap-anydpi/ic_launcher.xml"
    if fallback.exists():
        fallback.unlink()


if __name__ == "__main__":
    main()
