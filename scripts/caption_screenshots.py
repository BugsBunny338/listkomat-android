#!/usr/bin/env python3
"""Captioned Play store screenshots for Lístkomat: a headline band over the real app capture.

    python3 scripts/caption_screenshots.py            # play/screenshots/masters → play/screenshots/<lang>/
    python3 scripts/caption_screenshots.py <masters> <out>

Masters are raw 1080×2400 captures from the `listkomat` AVD (recipe: docs/play-launch.md → Store
screenshots). Output: 1080×1920 (9:16, Play's recommended phone shape) in store order, uploaded with
`play_release.py screenshots <lang>`. en-GB reuses the en-US set. Layout and captions follow the iOS
set (listkomat-ios/scripts/caption_screenshots.py, hub docs/listkomat/2026-12-12-app-store-listing-design.md);
shot 4 is the ongoing-ticket notification instead of the iOS Lock Screen. Needs Pillow.

Captions never mention price or "free"/"zdarma".
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H = 1080, 1920
BG = (86, 196, 207)          # brand teal #56C4CF
INK = (28, 28, 30)           # #1C1C1E
SHADOW = (24, 92, 99)
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT = os.path.join(ROOT, "app", "src", "main", "res", "font", "alte_haas_grotesk_bold.ttf")

# Lifted, enlarged copy of a master region (x0, y0, x1, y1 in master pixels), per language where the
# layout differs, so the shot's point reads at store-thumbnail size.
ZOOM = 1.16
CALLOUTS = {
    "02-praha-countdown.png": {"cs-CZ": (36, 334, 1044, 624), "en-US": (36, 271, 1044, 564)},
    "04-notification.png": {"cs-CZ": (36, 697, 1044, 1119), "en-US": (36, 697, 1044, 1119)},
}

# Master rows cut off the top before scaling, so a tall view fits: the city sheet shows all ten cities.
CROP_TOP = {"03-cities.png": 470}

# master file → (cs headline, en headline); "\n" splits the two lines.
CAPTIONS = [
    ("01-praha-list.png", "Jízdenka na MHD\njednou SMSkou", "Transit ticket\nin one text"),
    ("02-praha-countdown.png", "Bez registrace,\nkreditu i internetu", "No account, no top-up,\nno data"),
    ("03-cities.png", "10 měst\nv jedné appce", "10 Czech cities,\none app"),
    ("04-notification.png", "Platnost lístku\nv oznámení", "Ticket countdown\nin your notifications"),
    ("05-map.png", "Živá mapa MHD\nv Praze a Brně", "Live transit map\nin Prague and Brno"),
    ("06-theme.png", "Vyberte si\nvzhled", "Pick your\nlook"),
]
LOCALES = (("cs-CZ", 1), ("en-US", 2))


def headline(draw, text, top):
    size = 86
    while True:
        f = ImageFont.truetype(FONT, size)
        widths = [draw.textlength(line, font=f) for line in text.split("\n")]
        if max(widths) <= W - 110 or size <= 56:
            break
        size -= 2
    y = top
    for line, w in zip(text.split("\n"), widths):
        draw.text(((W - w) / 2, y), line, font=f, fill=INK)
        y += int(size * 1.16)
    return y


def lift(canvas, master, region, scale, origin):
    x0, y0, x1, y1 = region
    cw, ch = round((x1 - x0) * scale * ZOOM), round((y1 - y0) * scale * ZOOM)
    card = master.crop((x0, y0, x1, y1)).resize((cw, ch), Image.LANCZOS)
    cx = origin[0] + (x0 + x1) / 2 * scale
    cy = origin[1] + (y0 + y1) / 2 * scale
    px, py = round(cx - cw / 2), round(cy - ch / 2)
    radius = 34
    mask = Image.new("L", (cw, ch), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, cw - 1, ch - 1), radius, fill=255)
    shadow = Image.new("L", (cw + 90, ch + 90), 0)
    ImageDraw.Draw(shadow).rounded_rectangle((45, 45, cw + 44, ch + 44), radius, fill=150)
    shadow = shadow.filter(ImageFilter.GaussianBlur(22))
    canvas.paste((0, 0, 0), (px - 45, py - 30), shadow)
    canvas.paste(card, (px, py), mask)


def compose(shot_path, text, region=None):
    canvas = Image.new("RGB", (W, H), BG)
    draw = ImageDraw.Draw(canvas)
    bottom = headline(draw, text, 120)

    master = Image.open(shot_path).convert("RGB")
    top = CROP_TOP.get(os.path.basename(shot_path), 0)
    if top:
        master = master.crop((0, top, master.width, master.height))
        if region:
            region = (region[0], region[1] - top, region[2], region[3] - top)
    sw = 860
    sh = round(master.height * sw / master.width)
    shot = master.resize((sw, sh), Image.LANCZOS)
    radius = 58
    mask = Image.new("L", (sw, sh), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, sw - 1, sh - 1), radius, fill=255)
    x, y = (W - sw) // 2, max(bottom + 60, 400)       # bleeds off the bottom on purpose
    shadow = Image.new("L", (sw + 100, sh + 100), 0)
    ImageDraw.Draw(shadow).rounded_rectangle((50, 50, sw + 49, sh + 49), radius, fill=120)
    shadow = shadow.filter(ImageFilter.GaussianBlur(24))
    canvas.paste(SHADOW, (x - 50, y - 34), shadow)
    canvas.paste(shot, (x, y), mask)
    if region:
        lift(canvas, master, region, sw / master.width, (x, y))
    return canvas


def main():
    shots = os.path.join(ROOT, "play", "screenshots")
    masters, out = (sys.argv[1], sys.argv[2]) if len(sys.argv) == 3 else (os.path.join(shots, "masters"), shots)
    missing = 0
    for loc, idx in LOCALES:
        os.makedirs(os.path.join(out, loc), exist_ok=True)
        for row in CAPTIONS:
            src = os.path.join(masters, loc, row[0])
            if not os.path.exists(src):
                print(f"{loc} {row[0]}: MISSING master, skipped")
                missing += 1
                continue
            region = CALLOUTS.get(row[0], {}).get(loc)
            compose(src, row[idx], region).save(os.path.join(out, loc, row[0]), optimize=True)
            print(loc, row[0])
    sys.exit(1 if missing else 0)


if __name__ == "__main__":
    main()
