#!/usr/bin/env python3
"""Generate the Yomiko launcher icon at build time.

The Android source tree ships Nyora's PNG mipmaps in both the main and debug
source sets. Rather than committing binary files, this script redraws every
density before Gradle runs on CI: a dark gradient background, a purple-to-cyan
"Y", and a cyan sparkle.
"""
import os

from PIL import Image, ImageDraw

BASE = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ROOTS = [
    os.path.join(BASE, "app", "src", "main", "res"),
    os.path.join(BASE, "app", "src", "debug", "res"),
]
SCALE = 4
BG_TOP = (30, 18, 56)
BG_BOTTOM = (11, 9, 16)
PURPLE = (139, 92, 246)
BLUE = (59, 130, 246)
CYAN = (34, 211, 238)
WHITE = (255, 255, 255)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def draw_background(size):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    for y in range(size):
        t = y / max(1, size - 1)
        d.line([(0, y), (size, y)], fill=lerp(BG_TOP, BG_BOTTOM, t) + (255,))

    glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    cx, cy = size * 0.5, size * 0.52
    max_r = size * 0.42
    step = max(1, size // 128)
    for r in range(int(max_r), 0, -step):
        t = r / max_r
        color = lerp((80, 40, 160), BG_TOP, t) + (int(90 * (1 - t)),)
        gd.ellipse([cx - r, cy - r, cx + r, cy + r], fill=color)
    return Image.alpha_composite(img, glow)


def draw_mark(size, monochrome=False):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy = size * 0.50, size * 0.54
    stroke = int(size * 0.105)
    top = size * 0.30
    mid = size * 0.54
    bottom = size * 0.80
    left = size * 0.30
    right = size * 0.70
    r = stroke // 2

    if monochrome:
        col_left = col_right = col_stem = WHITE + (255,)
    else:
        col_left, col_right, col_stem = PURPLE + (255,), BLUE + (255,), CYAN + (255,)

    d.line([(left, top), (cx, mid)], fill=col_left, width=stroke)
    d.line([(right, top), (cx, mid)], fill=col_right, width=stroke)
    d.line([(cx, mid), (cx, bottom)], fill=col_stem, width=stroke)
    for (x, y), color in (((left, top), col_left), ((right, top), col_right), ((cx, bottom), col_stem)):
        d.ellipse([x - r, y - r, x + r, y + r], fill=color)

    sx, sy, sr = size * 0.74, size * 0.28, size * 0.075
    star = WHITE + (255,) if monochrome else CYAN + (255,)
    d.polygon([
        (sx, sy - sr), (sx + sr * 0.28, sy - sr * 0.28), (sx + sr, sy),
        (sx + sr * 0.28, sy + sr * 0.28), (sx, sy + sr), (sx - sr * 0.28, sy + sr * 0.28),
        (sx - sr, sy), (sx - sr * 0.28, sy - sr * 0.28),
    ], fill=star)
    return img


def rounded_mask(size, radius_ratio=0.22):
    mask = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(mask)
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=int(size * radius_ratio), fill=255)
    return mask


def centered(mark, canvas):
    target = int(canvas * 0.72)
    scaled = mark.resize((target, target), Image.LANCZOS)
    out = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
    offset = (canvas - target) // 2
    out.paste(scaled, (offset, offset), scaled)
    return out


def write_density(root, dpi, factor):
    folder = os.path.join(root, f"mipmap-{dpi}")
    os.makedirs(folder, exist_ok=True)
    legacy = int(48 * factor)
    adaptive = int(108 * factor)

    bg = draw_background(legacy * SCALE).resize((legacy, legacy), Image.LANCZOS)
    mark = draw_mark(legacy * SCALE).resize((legacy, legacy), Image.LANCZOS)
    icon = Image.alpha_composite(bg, mark)
    icon.save(os.path.join(folder, "ic_launcher.png"), "PNG")

    rounded = Image.new("RGBA", (legacy, legacy), (0, 0, 0, 0))
    rounded.paste(icon, (0, 0), rounded_mask(legacy))
    rounded.save(os.path.join(folder, "ic_launcher_round.png"), "PNG")

    fg = centered(draw_mark(adaptive * SCALE), adaptive)
    fg.save(os.path.join(folder, "ic_launcher_foreground.png"), "PNG")

    bg_solid = Image.new("RGBA", (adaptive, adaptive), lerp(BG_TOP, BG_BOTTOM, 0.5) + (255,))
    bg_solid.save(os.path.join(folder, "ic_launcher_background.png"), "PNG")

    mono = centered(draw_mark(adaptive * SCALE, monochrome=True), adaptive)
    mono.save(os.path.join(folder, "ic_launcher_monochrome.png"), "PNG")


def main():
    densities = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}
    for root in ROOTS:
        if not os.path.isdir(root):
            continue
        for dpi, factor in densities.items():
            write_density(root, dpi, factor)
        print(f"{root}: {len(densities)} densities")


if __name__ == "__main__":
    main()
