#!/usr/bin/env python3
"""Optional artwork maintenance. Normal NDash builds use the committed PNGs."""
from io import BytesIO
from pathlib import Path

import cairosvg
from PIL import Image


def main():
    root = Path(__file__).resolve().parents[1]
    svg = root / "docs/branding/ndash-icon.svg"
    # Rasterize once at a finer grid, then antialias the edge at each target size.
    pixels = cairosvg.svg2png(bytestring=svg.read_bytes(), output_width=1536, output_height=1536)
    with Image.open(BytesIO(pixels)) as art:
        art = art.convert("RGBA")
    res = root / "ndash/src/main/res"
    assets = {res / f"drawable-{name}/ndash.png": side for name, side in (
        ("ldpi", 36), ("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192),
    )}
    assets[root / "ndash/packaging/icon.png"] = 256
    for path, side in assets.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        art.resize((side, side), Image.Resampling.LANCZOS).save(path, optimize=True)
        print(f"{side}x{side}  {path.relative_to(root)}")


if __name__ == "__main__":
    main()
