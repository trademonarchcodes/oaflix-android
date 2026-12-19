#!/usr/bin/env python3
"""Generate existing in-app and notification artwork without touching the shared Studio launcher."""
from pathlib import Path
from io import BytesIO
from hashlib import sha256
from PIL import Image
import cairosvg

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "android/app/src/main/res"

# This is the same legacy launcher vector used by OAFLIX Studio.
SVG = """<svg xmlns="http://www.w3.org/2000/svg" width="108" height="108" viewBox="0 0 108 108">
<path fill="#080808" d="M0,0h108v108h-108z"/>
<path fill="#F20A18" fill-rule="evenodd" d="M54,9 C78,9 99,29 99,53 C99,78 79,99 54,99 C29,99 9,79 9,54 C9,29 29,9 54,9 Z M54,25 C38,25 25,38 25,54 C25,70 38,83 54,83 C70,83 83,70 83,54 C83,38 70,25 54,25 Z"/>
<path fill="#A9000B" d="M25,68 C37,63 52,54 65,42 C73,35 78,29 82,25 C91,33 96,43 97,54 C97,75 79,94 57,98 C40,98 25,88 17,74 Z"/>
</svg>"""

def render(size: int) -> Image.Image:
    png = cairosvg.svg2png(bytestring=SVG.encode(), output_width=size, output_height=size)
    return Image.open(BytesIO(png)).convert("RGBA")

def main() -> None:
    # The approved glossy in-app logo is not launcher artwork. Never redraw or overwrite it.
    brand = RES / "drawable/oaflix_logo.png"
    if sha256(brand.read_bytes()).hexdigest() != "9eddaf8e1e2a20a2be3c2252a52756083b2cdc6280e2e5134bd652089069fb50":
        raise RuntimeError("OAFLIX approved in-app logo mismatch")

    # Status-bar notification icons must be monochrome; derive the glyph from
    # the same Studio mark while keeping the Android-required transparent field.
    icon = render(96)
    out = Image.new("RGBA", icon.size, (0, 0, 0, 0))
    src, dst = icon.load(), out.load()
    for y in range(icon.height):
        for x in range(icon.width):
            r, g, b, a = src[x, y]
            if a and r > g * 1.35 and r > b * 1.35:
                dst[x, y] = (255, 255, 255, a)
    (RES / "drawable-nodpi").mkdir(parents=True, exist_ok=True)
    out.save(RES / "drawable-nodpi/ic_stat_oaflix.png", optimize=True)

if __name__ == "__main__":
    main()
