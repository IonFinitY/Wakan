#!/usr/bin/env python3
# Wakan — fork of Metrolist. Copyright (C) 2026 NickDem. Licensed under GPL-3.0.
"""Draws Wakan's logo everywhere it appears, from one shape.

The logo is a W drawn as a sound wave (a flat line that rises into a W and settles again), gold on
midnight blue. Run from the repository root: python3 scripts/wakan_logo.py
"""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "androidApp/src/main/res"

# The wave-W in the 108×108 adaptive icon grid (its safe zone is the central 66 units).
POINTS = [(23, 56), (29, 56), (34, 38), (43.5, 72), (54, 45), (64.5, 72), (74, 38), (79, 56), (85, 56)]
STROKE = 6.0
GOLD_LIGHT = "#FFF1CF7A"
GOLD_DARK = "#FFB98428"
NAVY_CENTER = "#FF13285A"
NAVY_EDGE = "#FF060D24"

HEADER = "<!-- Wakan logo: a W drawn as a sound wave, gold on midnight blue. Made by scripts/wakan_logo.py. -->"


def path_data(points, scale=1.0, offset=(0.0, 0.0)):
    def fmt(v):
        return f"{v:.2f}".rstrip("0").rstrip(".")

    ox, oy = offset
    parts = [f"M{fmt(points[0][0] * scale + ox)},{fmt(points[0][1] * scale + oy)}"]
    parts += [f"L{fmt(x * scale + ox)},{fmt(y * scale + oy)}" for x, y in points[1:]]
    return " ".join(parts)


def vector(size_dp, body, aapt=False):
    ns = ' xmlns:aapt="http://schemas.android.com/aapt"' if aapt else ""
    return f"""<?xml version="1.0" encoding="utf-8"?>
{HEADER}
<vector xmlns:android="http://schemas.android.com/apk/res/android"{ns}
    android:width="{size_dp}dp"
    android:height="{size_dp}dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
{body}</vector>
"""


def wave_path(color_attr):
    return f"""    <path
        android:pathData="{path_data(POINTS)}"
{color_attr}        android:strokeLineCap="round"
        android:strokeLineJoin="round"
        android:strokeWidth="{STROKE}" />
"""


def write_vectors():
    gold = f"""        android:fillColor="#00000000">
        <aapt:attr name="android:strokeColor">
            <gradient
                android:type="linear"
                android:startX="54"
                android:startY="36"
                android:endX="54"
                android:endY="74">
                <item android:offset="0" android:color="{GOLD_LIGHT}" />
                <item android:offset="1" android:color="{GOLD_DARK}" />
            </gradient>
        </aapt:attr>
    </path>
"""
    foreground = f"""    <path
        android:pathData="{path_data(POINTS)}"
        android:strokeLineCap="round"
        android:strokeLineJoin="round"
        android:strokeWidth="{STROKE}"
{gold}"""
    (RES / "drawable/ic_launcher_foreground.xml").write_text(vector(108, foreground, aapt=True))

    white = '        android:strokeColor="#FFFFFFFF"\n'
    (RES / "drawable/ic_launcher_monochrome.xml").write_text(vector(108, wave_path(white)))

    # The notification icon fills its 24 dp box: the wave is scaled up around the centre.
    notification = f"""    <group
        android:pivotX="54"
        android:pivotY="54"
        android:scaleX="1.5"
        android:scaleY="1.5">
{wave_path(white).replace(chr(10) + "    ", chr(10) + "        ").replace("    <path", "        <path", 1)}    </group>
"""
    (RES / "drawable/ic_notification.xml").write_text(vector(24, notification))

    background = f"""    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="radial"
                android:centerX="54"
                android:centerY="46"
                android:gradientRadius="76">
                <item android:offset="0" android:color="{NAVY_CENTER}" />
                <item android:offset="1" android:color="{NAVY_EDGE}" />
            </gradient>
        </aapt:attr>
    </path>
"""
    (RES / "drawable/app_icon_original_background.xml").write_text(
        vector(108, background, aapt=True).replace(HEADER, "<!-- Wakan icon background: midnight blue, lighter at the centre. -->")
    )


def hex_rgb(value):
    return tuple(int(value[i : i + 2], 16) for i in (3, 5, 7))


def draw_wave(img, scale, offset, color):
    draw = ImageDraw.Draw(img)
    pts = [(x * scale + offset[0], y * scale + offset[1]) for x, y in POINTS]
    width = round(STROKE * scale)
    draw.line(pts, fill=color, width=width, joint="curve")
    r = width / 2
    for x, y in (pts[0], pts[-1]):
        draw.ellipse((x - r, y - r, x + r, y + r), fill=color)


def gold_fill(size, top, bottom):
    """A vertical gold gradient, light at [top] to dark at [bottom]."""
    light, dark = hex_rgb(GOLD_LIGHT), hex_rgb(GOLD_DARK)
    grad = Image.new("RGB", size)
    px = grad.load()
    for y in range(size[1]):
        t = min(1.0, max(0.0, (y - top) / (bottom - top)))
        c = tuple(round(a + (b - a) * t) for a, b in zip(light, dark))
        for x in range(size[0]):
            px[x, y] = c
    return grad


def navy(size, center):
    inner, outer = hex_rgb(NAVY_CENTER), hex_rgb(NAVY_EDGE)
    img = Image.new("RGB", size)
    px = img.load()
    radius = max(size) * 0.75
    for y in range(size[1]):
        for x in range(size[0]):
            d = min(1.0, ((x - center[0]) ** 2 + (y - center[1]) ** 2) ** 0.5 / radius)
            px[x, y] = tuple(round(a + (b - a) * d) for a, b in zip(inner, outer))
    return img


def write_pngs():
    ss = 4  # Drawn larger, then scaled down for smooth edges.

    # In-app logo: white on transparent (the app tints it), the wave filling the image.
    size = 512 * ss
    mask = Image.new("L", (size, size), 0)
    scale = size / 70
    draw_wave(mask, scale, (-19 * scale, -20 * scale), 255)
    logo = Image.new("RGBA", (size, size), (255, 255, 255, 0))
    logo.putalpha(mask)
    logo.resize((512, 512), Image.LANCZOS).save(ROOT / "shared/src/commonMain/composeResources/drawable/logo.png")

    # TV banner: the wave and the name, gold on midnight blue.
    w, h = 320 * ss, 180 * ss
    banner = navy((w, h), (w / 2, h * 0.45))
    mask = Image.new("L", (w, h), 0)
    scale = 1.3 * ss
    draw_wave(mask, scale, (w / 2 - 54 * scale, h * 0.36 - 55 * scale), 255)
    font = None
    for candidate in ("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", "/usr/share/fonts/TTF/DejaVuSans-Bold.ttf"):
        if Path(candidate).exists():
            font = ImageFont.truetype(candidate, 30 * ss)
            break
    text = ImageDraw.Draw(mask)
    if font:
        tw = text.textlength("WAKAN", font=font)
        text.text(((w - tw) / 2, h * 0.68), "WAKAN", font=font, fill=255)
    banner.paste(gold_fill((w, h), h * 0.15, h * 0.9), (0, 0), mask)
    banner.resize((320, 180), Image.LANCZOS).save(RES / "mipmap-xhdpi/tv_banner.png")

    # A preview of the launcher icon, for review only (not shipped).
    size = 432 * ss
    scale = size / 108
    icon = navy((size, size), (size / 2, size * 46 / 108))
    mask = Image.new("L", (size, size), 0)
    draw_wave(mask, scale, (0, 0), 255)
    icon.paste(gold_fill((size, size), 36 * scale, 74 * scale), (0, 0), mask)
    round_mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(round_mask).ellipse((0, 0, size, size), fill=255)
    preview = Image.new("RGBA", (size, size), (255, 255, 255, 0))
    preview.paste(icon, (0, 0), round_mask)
    return preview.resize((432, 432), Image.LANCZOS)


def round_icon(px):
    """The launcher icon, round: the gold wave on midnight blue, [px] pixels wide."""
    ss = 4
    size = px * ss
    scale = size / 108
    icon = navy((size, size), (size / 2, size * 46 / 108))
    mask = Image.new("L", (size, size), 0)
    draw_wave(mask, scale, (0, 0), 255)
    icon.paste(gold_fill((size, size), 36 * scale, 74 * scale), (0, 0), mask)
    round_mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(round_mask).ellipse((0, 0, size, size), fill=255)
    out = Image.new("RGBA", (size, size), (255, 255, 255, 0))
    out.paste(icon, (0, 0), round_mask)
    return out.resize((px, px), Image.LANCZOS)


def write_desktop_icons():
    """Wakan PC's icons: window, taskbar, tray, Linux launcher and the Windows executable."""
    desktop = ROOT / "desktopApp/src/desktopMain/resources"
    icon = round_icon(512)
    icon.save(desktop / "logo.png")
    icon.save(desktop / "logo_dark.png")
    icon.save(desktop / "logo.ico", sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
    light, dark = GOLD_LIGHT[3:], GOLD_DARK[3:]
    (desktop / "logo.svg").write_text(
        f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="1000" height="1000">
    <!-- Wakan logo: a W drawn as a sound wave, gold on midnight blue. Made by scripts/wakan_logo.py. -->
    <defs>
        <radialGradient id="navy" cx="54" cy="46" r="81" gradientUnits="userSpaceOnUse">
            <stop offset="0" stop-color="#{NAVY_CENTER[3:]}"/>
            <stop offset="1" stop-color="#{NAVY_EDGE[3:]}"/>
        </radialGradient>
        <linearGradient id="gold" x1="0" y1="36" x2="0" y2="74" gradientUnits="userSpaceOnUse">
            <stop offset="0" stop-color="#{light}"/>
            <stop offset="1" stop-color="#{dark}"/>
        </linearGradient>
    </defs>
    <circle cx="54" cy="54" r="54" fill="url(#navy)"/>
    <path d="{path_data(POINTS)}" fill="none" stroke="url(#gold)" stroke-width="{STROKE}" stroke-linecap="round" stroke-linejoin="round"/>
</svg>
"""
    )


if __name__ == "__main__":
    import sys

    write_vectors()
    write_desktop_icons()
    preview = write_pngs()
    if len(sys.argv) > 1:
        preview.save(sys.argv[1])
