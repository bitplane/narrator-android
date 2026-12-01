#!/usr/bin/env python3
"""Draws the app icon: a pixel speech bubble with the narrator saying "Narrator" in it.

    printf Narrator | tools/oracle/build/oracle say app/src/main/assets/speech.iff \\
        150 110 0 0 22200 0 > scratchpad/narrator.raw
    tools/icon.py scratchpad/narrator.raw

In the manner of Workbench 1.3's Say icon, but drawn here, not copied: tall hi-res pixels,
Workbench blue, a black-edged white bubble. Writes the adaptive icon's layers to
app/src/main/res, and with --svg a preview.
"""
import argparse
import math
import os

BLUE = "#FF0055AA"
WHITE = "#FFFFFFFF"
BLACK = "#FF000022"
# One icon pixel, in dp: hi-res Amiga pixels are taller than wide.
PX_W, PX_H = 2.0, 3.0
COLS, BODY_ROWS = 26, 12
CENTRE = 54.0

# The bubble's rows as (first, last) white columns; the outline goes round them.
# Corners step in, as a hand-drawn 1.3 icon's do.
BODY = [(3, 22), (1, 24)] + [(0, 25)] * (BODY_ROWS - 4) + [(1, 24), (3, 22)]
# The tail, under the bubble's left third, leaning left.
TAIL = [(7, 10), (5, 8), (4, 5)]


def envelope(path, bars):
    samples = [b - 256 if b > 127 else b for b in open(path, "rb").read()]
    loud = [i for i, s in enumerate(samples) if abs(s) > 6]
    samples = samples[loud[0]:loud[-1] + 1]
    size = len(samples) / bars
    levels = []
    for n in range(bars):
        part = samples[int(n * size):int((n + 1) * size)]
        levels.append(math.sqrt(sum(s * s for s in part) / len(part)))
    top = max(levels)
    return [math.sqrt(level / top) for level in levels]


def grid(levels):
    """The icon as rows of characters: W white, K black, . background."""
    rows = BODY + TAIL
    width = COLS + 2
    cells = [["."] * width for _ in range(len(rows) + 2)]
    for y, (a, b) in enumerate(rows, start=1):
        for x in range(a + 1, b + 2):
            cells[y][x] = "W"
    # Outline: two pixels wide at the sides, as hi-res icons draw verticals, one at top and bottom.
    for y in range(len(cells)):
        for x in range(width):
            if cells[y][x] != ".":
                continue
            near = [(y + dy, x + dx) for dy in (-1, 0, 1) for dx in (-2, -1, 0, 1, 2)
                    if not (dy and abs(dx) == 2)]
            if any(0 <= ny < len(cells) and 0 <= nx < width and cells[ny][nx] == "W" for ny, nx in near):
                cells[y][x] = "K"
    # The waveform: one-pixel bars, a gap between, centred in the bubble.
    inner_top, inner_rows = 3, BODY_ROWS - 4
    first = 5
    for n, level in enumerate(levels):
        x = first + 2 * n
        half = max(1, round(level * inner_rows / 2))
        mid = inner_top + inner_rows // 2
        for y in range(mid - half, mid + half):
            cells[y][x] = "K"
    return ["".join(r) for r in cells]


def paths(rows, colour):
    """Merges each row's runs of one colour into rectangles, as path data."""
    ox = CENTRE - len(rows[0]) * PX_W / 2
    oy = CENTRE - len(rows) * PX_H / 2 + PX_H  # the tail hangs low; nudge the bubble up
    out = []
    for y, row in enumerate(rows):
        x = 0
        while x < len(row):
            if row[x] != colour:
                x += 1
                continue
            end = x
            while end < len(row) and row[end] == colour:
                end += 1
            out.append(f"M{ox + x * PX_W:g},{oy + y * PX_H - PX_H:g}h{(end - x) * PX_W:g}v{PX_H:g}h{-(end - x) * PX_W:g}z")
            x = end
    return "".join(out)


def vector(comment, body):
    return f"""<?xml version="1.0" encoding="utf-8"?>
<!-- {comment} Made by tools/icon.py. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
{body}
</vector>
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("pcm", help="raw 8-bit signed PCM of the narrator saying the name")
    parser.add_argument("--res", default="app/src/main/res")
    parser.add_argument("--svg", help="also write a preview SVG here")
    args = parser.parse_args()
    rows = grid(envelope(args.pcm, 10))
    white, black = paths(rows, "W"), paths(rows, "K")
    files = {
        "drawable/ic_launcher_background.xml": vector(
            "The icon's background: Workbench blue.",
            f'    <path android:fillColor="{BLUE}" android:pathData="M0,0h108v108h-108z" />'),
        "drawable/ic_launcher_foreground.xml": vector(
            'A pixel speech bubble with the narrator saying "Narrator" in it.',
            f'    <path android:fillColor="{BLACK}" android:pathData="{black}" />\n'
            f'    <path android:fillColor="{WHITE}" android:pathData="{white}" />'),
        "drawable/ic_launcher_monochrome.xml": vector(
            "The speech bubble, for themed icons: the bubble filled, the waveform cut out.",
            f'    <path android:fillColor="{WHITE}" android:pathData="{white}" />'),
        "mipmap-anydpi/ic_launcher.xml": """<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/icon.py: a pixel speech bubble with the narrator saying "Narrator" in it. -->
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
""",
    }
    for name, text in files.items():
        path = os.path.join(args.res, name)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w") as f:
            f.write(text)
        print(path)
    if args.svg:
        with open(args.svg, "w") as f:
            f.write('<svg xmlns="http://www.w3.org/2000/svg" width="432" height="432" viewBox="0 0 108 108">'
                    '<rect width="108" height="108" fill="#0055AA"/>'
                    f'<path fill="#000022" d="{black}"/><path fill="#fff" d="{white}"/>'
                    '<circle cx="54" cy="54" r="33" fill="none" stroke="#ff8800" stroke-width="0.4"/></svg>')
    print("\n".join(rows))


if __name__ == "__main__":
    main()
