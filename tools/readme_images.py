"""Builds the README pictures in docs/img/ from captures of the real widgets.

    python tools/readme_images.py CAPTURES_DIR        (needs Pillow and fonttools)

CAPTURES_DIR holds PNGs taken from a debug build on an emulator (420 dpi):
  home.png             a screenshot of a home screen page with all seven widgets pinned
  <widget>-2x2.png     one widget at 164 x 164 dp; also -4x2 (340 x 164), and
                       -1x1 (76 x 76) and -2x1 (164 x 76) for the battery
  face-<STYLE>.png     the clock at 164 x 164 dp in each ClockStyle; facew- is 340 x 164
The emulator has no step sensor, so the capture build skipped the check for one and
showed a sample count. This script only crops, places and labels: it draws no widget itself.

The wordmark is set in the app's own dot-matrix font, and the face names are read from
ClockStyle.kt and strings.xml.
"""
import re
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
OUT = ROOT / "docs/img"
BLACK, INK = (0, 0, 0, 255), (232, 232, 232, 255)
LABEL_FONT = "/System/Library/Fonts/Menlo.ttc"
EDGES = {"light": None, "dark": (58, 64, 72, 255)}   # the dark page needs a visible rim
HOME_CROP = (20, 150, 1060, 1855)                    # the widget grid, no status bar or dock


def tile(width, height, radius=44, edge=None, line=3):
    """A black rounded tile with smooth corners on a transparent ground."""
    k = 4
    big = Image.new("RGBA", (width * k, height * k))
    ImageDraw.Draw(big).rounded_rectangle(
        (0, 0, width * k - 1, height * k - 1), radius * k, BLACK, edge, line * k if edge else 0)
    return big.resize((width, height), Image.LANCZOS)


def paste(canvas, image, x, y, width=None):
    if width and width != image.width:
        image = image.resize((width, round(image.height * width / image.width)), Image.LANCZOS)
    canvas.alpha_composite(image, (round(x), round(y)))


def label(canvas, text, cx, y, size=44):
    ImageDraw.Draw(canvas).text((cx, y), text, INK, ImageFont.truetype(LABEL_FONT, size), "mt")


def save(image, name):
    image.quantize(256, Image.Quantize.FASTOCTREE).save(OUT / name, optimize=True)


def capture(folder, name):
    return Image.open(folder / f"{name}.png").convert("RGBA")


def faces():
    """Every clock face as (style, name), with System and Split-flap first."""
    text = (ROOT / "app/src/main/java/com/yaksh/nothingwidgets/data/ClockStyle.kt").read_text()
    names = dict(re.findall(r'name="(clock_style_\w+)">([^<]+)<', (RES / "values/strings.xml").read_text()))
    found = re.findall(r"^    ([A-Z]+)\(\s*R\.string\.(clock_style_\w+)", text, re.M)
    listed = [(style, names[key]) for style, key in found]
    return sorted(listed, key=lambda face: ("SYSTEM", "FLAP").index(face[0]) if face[0] in ("SYSTEM", "FLAP") else 2)


def wordmark():
    from fontTools.pens.svgPathPen import SVGPathPen
    from fontTools.ttLib import TTFont

    font = TTFont(RES / "font/clock_dot.ttf")
    glyphs, cmap, x, paths = font.getGlyphSet(), font.getBestCmap(), 0, []
    for char in "NOTHING WIDGETS":
        pen = SVGPathPen(glyphs, ntos=lambda v: f"{v:g}")
        glyph = glyphs[cmap[ord(char)]]
        glyph.draw(pen)
        paths.append(f'<path transform="translate({x})" d="{pen.getCommands()}"/>')
        x += glyph.width
    scale = 640 / x
    cap = font["OS/2"].sCapHeight or 700
    height = round(cap * scale) + 16
    for theme, colour in (("light", "#111111"), ("dark", "#ffffff")):
        (OUT / f"wordmark-{theme}.svg").write_text(
            f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 640 {height}" width="640" height="{height}">'
            f'<g fill="{colour}" transform="translate(0 {height - 8}) scale({scale:.5f} {-scale:.5f})">'
            + "".join(paths) + "</g></svg>\n")


def main():
    folder = Path(sys.argv[1])
    OUT.mkdir(parents=True, exist_ok=True)
    wordmark()

    for name in ("battery", "torch", "steps", "ringer", "speed", "timer"):
        canvas = tile(500, 500)
        paste(canvas, capture(folder, f"{name}-2x2"), 35, 35)
        save(canvas, f"widget-{name}.png")
    canvas = tile(1040, 500)
    paste(canvas, capture(folder, "facew-SYSTEM"), 74, 35)
    save(canvas, "widget-clock.png")

    home = capture(folder, "home").crop(HOME_CROP)
    for theme, edge in EDGES.items():
        canvas = tile(home.width + 40, home.height + 40, 64, edge)
        paste(canvas, home, 20, 20)
        save(canvas, f"home-{theme}.png")

        # Twelve square faces, then the last two in the wide slot.
        canvas, listed = tile(1280, 1580, 44, edge), faces()
        cell, art, row = 304, 272, 376
        for i, (style, name) in enumerate(listed[:-2]):
            x, y = 32 + (i % 4) * cell, 40 + (i // 4) * row
            paste(canvas, capture(folder, f"face-{style}"), x + 16, y, art)
            label(canvas, name, x + cell / 2, y + art + 18, 42)
        for i, (style, name) in enumerate(listed[-2:]):
            x, y = 32 + i * 2 * cell, 40 + 3 * row
            paste(canvas, capture(folder, f"facew-{style}"), x + 16, y, 2 * cell - 32)
            label(canvas, name, x + cell, y + 296, 42)
        save(canvas, f"faces-{theme}.png")

        # One widget in four slots, all at one scale.
        canvas = tile(1280, 1370, 44, edge)
        for size, x, y in (("1x1", 105, 50), ("2x1", 105, 390), ("2x2", 659, 114), ("4x2", 105, 740)):
            image = capture(folder, f"battery-{size}")
            width = round(image.width * 1.2)
            paste(canvas, image, x, y, width)
            height = round(image.height * width / image.width)
            label(canvas, size.replace("x", " × "), x + width / 2, y + height + 16)
        save(canvas, f"sizes-{theme}.png")


if __name__ == "__main__":
    main()
