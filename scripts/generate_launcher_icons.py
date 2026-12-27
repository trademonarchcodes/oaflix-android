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
SVG = """<svg xmlns="http://www.w3.org/2000/svg" width="108" height="108" viewBox="0 0 512 512"><path fill="#B00008" fill-rule="evenodd" d="M53,38 51,49 53,54 51,121 52,473 77,472 97,467 176,456 176,312 174,309 175,298 176,308 176,295 180,300 178,302 182,303 182,309 187,314 189,322 193,326 194,332 202,344 201,346 203,346 205,355 209,358 216,374 214,375 220,381 220,388 223,388 223,393 226,394 229,404 232,406 257,460 291,461 305,464 327,464 367,469 410,470 409,472 458,473 458,40 328,41 252,182 239,157 238,151 236,151 230,139 231,137 227,133 225,124 223,124 211,97 209,97 210,93 209,95 195,64 192,62 192,58 189,56 182,38Z M342,257 345,259 345,361 343,362 343,367 316,316 317,312 314,311 316,303Z"/><path fill="#F50109" d="M53 38h129l70 144 76-141h130v432l-201-13-81-148v144l-124 17z"/><path fill="#790008" opacity=".72" d="M53 38 181 38 252 182 176 312 176 456 52 473Z"/><path fill="#A60008" opacity=".72" d="M328 41h130v432l-48-3-68-109 3-104-93-75z"/></svg>"""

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
