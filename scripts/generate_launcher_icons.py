#!/usr/bin/env python3
"""Create Android launcher and notification icons from the user's exact OAFLIX artwork."""
from pathlib import Path
from PIL import Image

REPO = Path(__file__).resolve().parents[1]
RES = REPO / "android/app/src/main/res"
SOURCE = REPO / "branding/original-logo/oaflix-original.png"
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def load_source() -> Image.Image:
    if not SOURCE.is_file():
        raise FileNotFoundError(f"Uploaded original OAFLIX artwork missing: {SOURCE}")
    with Image.open(SOURCE) as source:
        image = source.convert("RGBA")
    if image.width != image.height:
        raise ValueError(f"OAFLIX launcher artwork must be square; got {image.size}")
    return image


def contain(image: Image.Image, size: int, fraction: float) -> Image.Image:
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    logo = image.copy()
    max_side = int(size * fraction)
    logo.thumbnail((max_side, max_side), Image.Resampling.LANCZOS)
    canvas.alpha_composite(logo, ((size - logo.width) // 2, (size - logo.height) // 2))
    return canvas


def make_notification_icon(image: Image.Image) -> Image.Image:
    """Convert the original red logo pixels into Android's required white/transparent glyph."""
    import colorsys

    rgb = image.convert("RGB")
    out = Image.new("RGBA", image.size, (255, 255, 255, 0))
    src = rgb.load()
    dst = out.load()
    for y in range(image.height):
        for x in range(image.width):
            r, g, b = src[x, y]
            h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            # Keep the red portions of the actual OAFLIX artwork; discard black background.
            if (h < 0.055 or h > 0.945) and s > 0.42 and v > 0.16:
                alpha = int(255 * min(1.0, max(0.0, (s - 0.30) / 0.55)))
                dst[x, y] = (255, 255, 255, alpha)
    return out


def main() -> None:
    logo = load_source()

    # Adaptive icon: inset the complete supplied artwork slightly so Android's
    # launcher mask does not cut the glossy red rounded-square edge.
    adaptive = contain(logo, 1024, 0.90)
    (RES / "drawable-nodpi").mkdir(parents=True, exist_ok=True)
    adaptive.save(RES / "drawable-nodpi/oaflix_launcher_foreground.png", optimize=True)

    # Legacy launcher densities use the full original artwork, with no crop/stretch.
    for density, size in SIZES.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        contain(logo, size, 1.0).convert("RGB").save(
            folder / "ic_launcher.png", format="PNG", optimize=True
        )

    # Android notification small icons must be monochrome with transparent background.
    stat = make_notification_icon(logo)
    stat.thumbnail((96, 96), Image.Resampling.LANCZOS)
    stat_canvas = Image.new("RGBA", (96, 96), (0, 0, 0, 0))
    stat_canvas.alpha_composite(stat, ((96 - stat.width) // 2, (96 - stat.height) // 2))
    stat_canvas.save(RES / "drawable-nodpi/ic_stat_oaflix.png", optimize=True)


if __name__ == "__main__":
    main()
