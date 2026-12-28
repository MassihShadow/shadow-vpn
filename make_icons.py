#!/usr/bin/env python3
"""Build the full Android launcher icon set for the Shadow app.

Inputs:
  assets/logo_raw.png   1024x1024 full logo (hooded figure in rounded frame)
  assets/emblem_raw.png 1024x1024 neon S emblem on pure black

Outputs (patch/icons/):
  mipmap-<dpi>/ic_launcher.png            legacy square icon (full logo)
  mipmap-<dpi>/ic_launcher_round.png      legacy circular icon
  mipmap-<dpi>/ic_launcher_foreground.png adaptive foreground (hooded figure crop)
  mipmap-<dpi>/ic_launcher_background.png adaptive background (blurred zoom crop)
  mipmap-<dpi>/ic_launcher_monochrome.png themed-icon layer (neon S alpha)
  mipmap-anydpi-v26/ic_launcher.xml       patched adaptive xml
  mipmap-anydpi-v26/ic_launcher_round.xml patched adaptive xml
  preview.png                             contact sheet for visual check
"""
from PIL import Image, ImageFilter, ImageDraw
import os

ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(ROOT, "icons")

LAUNCHER = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
FG = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}

os.makedirs(OUT, exist_ok=True)
for d in LAUNCHER:
    os.makedirs(os.path.join(OUT, "mipmap-" + d), exist_ok=True)
os.makedirs(os.path.join(OUT, "mipmap-anydpi-v26"), exist_ok=True)

logo = Image.open(os.path.join(ROOT, "assets/logo_raw.png")).convert("RGB")
emb = Image.open(os.path.join(ROOT, "assets/emblem_raw.png")).convert("RGB")

# ---- inner crop of the logo (inside the neon rounded frame) ----
inner = logo.crop((205, 190, 825, 810))  # 620x620 hooded figure on dark bg

# ---- adaptive background: blurred, slightly darkened zoom of inner ----
bg_big = inner.resize((1024, 1024), Image.LANCZOS).filter(ImageFilter.GaussianBlur(70))
bg_big = Image.eval(bg_big, lambda v: int(v * 0.85))

# ---- foreground: inner content at 62% of canvas, transparent margins ----
def make_foreground(size):
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    fg = inner.resize((round(size * 0.62), round(size * 0.62)), Image.LANCZOS).convert("RGBA")
    off = (size - fg.width) // 2
    canvas.paste(fg, (off, off))
    return canvas

def make_background(size):
    return bg_big.resize((size, size), Image.LANCZOS).convert("RGBA")

# ---- legacy square: full logo; round: circular mask ----
def circle(img):
    s = img.size[0]
    mask = Image.new("L", (s, s), 0)
    d = ImageDraw.Draw(mask)
    d.ellipse((0, 0, s - 1, s - 1), fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out

# ---- monochrome: neon S -> alpha (bright pixels only) ----
gray = emb.convert("L")
alpha = gray.point(lambda v: min(255, max(0, int((v - 45) * 3))))
bbox = alpha.getbbox()
scrop = alpha.crop(bbox)
side = max(scrop.size)
sq = Image.new("L", (side, side), 0)
sq.paste(scrop, ((side - scrop.width) // 2, (side - scrop.height) // 2))

def make_monochrome(size):
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    s = round(size * 0.58)
    layer = sq.resize((s, s), Image.LANCZOS)
    mono = Image.new("RGBA", (s, s), (255, 255, 255, 0))
    mono.putalpha(layer)
    off = (size - s) // 2
    canvas.paste(mono, (off, off), mono)
    return canvas

# ---- write all densities ----
for d, s in LAUNCHER.items():
    folder = os.path.join(OUT, "mipmap-" + d)
    logo.resize((s, s), Image.LANCZOS).save(os.path.join(folder, "ic_launcher.png"))
    circle(logo.resize((s, s), Image.LANCZOS)).save(os.path.join(folder, "ic_launcher_round.png"))
for d, s in FG.items():
    folder = os.path.join(OUT, "mipmap-" + d)
    make_foreground(s).save(os.path.join(folder, "ic_launcher_foreground.png"))
    make_background(s).save(os.path.join(folder, "ic_launcher_background.png"))
    make_monochrome(s).save(os.path.join(folder, "ic_launcher_monochrome.png"))

# ---- patched adaptive xmls ----
def adaptive_xml():
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@mipmap/ic_launcher_background" />\n'
        '    <foreground android:drawable="@mipmap/ic_launcher_foreground" />\n'
        '    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />\n'
        '</adaptive-icon>\n'
    )

x = adaptive_xml()
with open(os.path.join(OUT, "mipmap-anydpi-v26", "ic_launcher.xml"), "w") as f:
    f.write(x)
with open(os.path.join(OUT, "mipmap-anydpi-v26", "ic_launcher_round.xml"), "w") as f:
    f.write(x)

# ---- contact sheet preview ----
tile = 200
sheet = Image.new("RGBA", (tile * 4 + 50, tile + 40), (24, 28, 40, 255))
items = [
    make_foreground(432).resize((tile, tile)),
    make_background(432).resize((tile, tile)),
    make_monochrome(432).resize((tile, tile)),
    circle(logo.resize((192, 192), Image.LANCZOS)).resize((tile, tile)),
]
for i, im in enumerate(items):
    sheet.paste(im, (10 + i * (tile + 10), 20), im if im.mode == "RGBA" else None)
sheet.save(os.path.join(OUT, "preview.png"))

print("icons written to", OUT)
for root, _, files in os.walk(OUT):
    for f in sorted(files):
        p = os.path.join(root, f)
        print(f"{os.path.relpath(p, OUT)}  {os.path.getsize(p)}B")
