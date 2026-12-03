#!/usr/bin/env python3
"""Draws the Play Store icon and feature graphic from the launcher icon's own drawables.

    tools/play-graphics.py ~/Downloads/narrator-android

Reads the pixel rectangles tools/icon.py wrote into ic_launcher_foreground.xml, so the store
graphics are the same pixels as the app's icon, scaled by whole numbers to stay sharp.
"""
import argparse
import os
import re

from PIL import Image, ImageDraw, ImageFont

BLUE = (0x00, 0x55, 0xAA)
WHITE = (0xFF, 0xFF, 0xFF)
BLACK = (0x00, 0x00, 0x22)
ORANGE = (0xFF, 0x88, 0x00)
PALE = (0xD6, 0xE4, 0xF2)
# One icon pixel is 2 by 3 dp, as tools/icon.py draws it.
PX_W, PX_H = 2.0, 3.0

MONO = "/usr/share/fonts/truetype/noto/NotoSansMono-Regular.ttf"
SANS = "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf"


def rects(path):
    """The foreground's rectangles as (colour, x, y, w, h) in dp."""
    text = open(path).read()
    out = []
    for colour, data in re.findall(r'fillColor="#FF(\w{6})"\s+android:pathData="([^"]+)"', text):
        rgb = tuple(int(colour[i:i + 2], 16) for i in (0, 2, 4))
        for x, y, w, h in re.findall(r"M([\d.]+),([\d.]+)h([\d.]+)v([\d.]+)h-[\d.]+z", data):
            out.append((rgb, float(x), float(y), float(w), float(h)))
    return out


def bounds(shapes):
    return (min(s[1] for s in shapes), min(s[2] for s in shapes),
            max(s[1] + s[3] for s in shapes), max(s[2] + s[4] for s in shapes))


def bubble(shapes, scale):
    """The bubble alone on a transparent image, each dp [scale] pixels: a whole number per icon pixel."""
    left, top, right, bottom = bounds(shapes)
    image = Image.new("RGBA", (round((right - left) * scale), round((bottom - top) * scale)))
    draw = ImageDraw.Draw(image)
    for rgb, x, y, w, h in shapes:
        x0, y0 = round((x - left) * scale), round((y - top) * scale)
        draw.rectangle([x0, y0, x0 + round(w * scale) - 1, y0 + round(h * scale) - 1], fill=rgb)
    return image


def icon(shapes, size=512):
    """The launcher icon's visible part, as Play shows it: Play rounds the corners itself."""
    # 7 pixels a dp makes each icon pixel 14 by 21. The bubble is placed as on the launcher,
    # centred on the 108 dp canvas, which leaves its top (it sits a pixel high) as drawn.
    scale = 7
    image = Image.new("RGB", (size, size), BLUE)
    left, top, _, _ = bounds(shapes)
    origin = 54 - size / scale / 2
    art = bubble(shapes, scale)
    x = round((left - origin) * scale)
    y = round((top - origin) * scale)
    image.paste(art, (x, y), art)
    return image


def feature(shapes):
    image = Image.new("RGB", (1024, 500), BLUE)
    draw = ImageDraw.Draw(image)
    art = bubble(shapes, 5)
    image.paste(art, (1024 - art.width - 64, (500 - art.height) // 2 + 6), art)

    title = ImageFont.truetype(MONO, 62)
    tagline = ImageFont.truetype(SANS, 34)
    x = 64
    draw.text((x, 150), "narrator.device", font=title, fill=WHITE)
    lines = ["The Amiga's voice from 1985,", "speaking for every app."]
    for n, line in enumerate(lines):
        draw.text((x, 270 + n * 48), line, font=tagline, fill=PALE)
    # An orange rule under the title, as Workbench's highlight.
    draw.rectangle([x + 4, 250, x + 4 + 120, 255], fill=ORANGE)
    return image


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("out", help="directory to write icon-512.png and feature-graphic-1024x500.png")
    parser.add_argument("--res", default="app/src/main/res")
    args = parser.parse_args()
    shapes = rects(os.path.join(args.res, "drawable/ic_launcher_foreground.xml"))
    os.makedirs(args.out, exist_ok=True)
    for name, image in (("icon-512.png", icon(shapes)), ("feature-graphic-1024x500.png", feature(shapes))):
        path = os.path.join(args.out, name)
        image.save(path)
        print(path)


if __name__ == "__main__":
    main()
