#!/usr/bin/env python3
"""Generate NPCs' mod menu icon: a character talking, scripted by a command
block. Kai, one of vanilla's default skins, front-on from the waist up the way
the player model wears a skin (outer layer over inner), with a speech bubble
in the dress of vanilla's tooltip, three dots in it, and a command block
standing beside, under a daylight sky.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite. Deterministic:
re-running produces identical bytes. Source pixels are read straight out of the
vanilla Minecraft jar and scaled nearest neighbour, never smoothed.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""


import glob
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/npcd-justfatlard/icon.png")

CLEAR = (0, 0, 0, 0)
_JAR = None


def minecraft_version():
    """The version this mod targets, so the icon is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))


def scale(pixels, n):
    """Nearest neighbour only: these are pixel textures, never smooth them."""
    return [[px for px in row for _ in range(n)] for row in pixels for _ in range(n)]


def paste(canvas, sprite, left, top):
    """Lay a sprite on the canvas, its transparent pixels left out."""
    for y, row in enumerate(sprite):
        for x, px in enumerate(row):
            if px[3] > 0 and 0 <= top + y < len(canvas) and 0 <= left + x < len(canvas[0]):
                canvas[top + y][left + x] = px


def crop(pixels, left, top, width, height):
    return [row[left:left + width] for row in pixels[top:top + height]]


def solid(width, height, colour):
    return [[colour] * width for _ in range(height)]


def outline(canvas, colour):
    """A one pixel rim round everything opaque, so a shape holds its edge when
    the mod menu draws the icon at 32px."""
    h, w = len(canvas), len(canvas[0])
    out = [row[:] for row in canvas]
    for y in range(h):
        for x in range(w):
            if canvas[y][x][3]:
                continue
            if any(0 <= y + dy < h and 0 <= x + dx < w and canvas[y + dy][x + dx][3]
                   for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1))):
                out[y][x] = colour
    return out





SKY = (0x78, 0xA7, 0xFF, 0xFF)
RIM = (0x14, 0x0E, 0x06, 0xFF)
# Vanilla's tooltip: a near-black purple ground (16,0,16 at 240 alpha) with a
# violet rim one pixel in from its edge (80,0,255 at 80 alpha), here each laid
# over that ground once so the panel is opaque.
PANEL = (0x16, 0x0A, 0x1F, 0xFF)
FRAME = (0x2A, 0x07, 0x5E, 0xFF)
DOT = (0xFF, 0xFF, 0xFF, 0xFF)

# Box UV of the player model's front faces, wide arms, one pixel to a unit:
# (skin x, y, width, height), its outer layer's (x, y), where it sits.
FRONT = (
    ((8, 8, 8, 8), (40, 8), (4, 0)),       # head, hat
    ((20, 20, 8, 12), (20, 36), (4, 8)),   # body, jacket
    ((44, 20, 4, 12), (44, 36), (0, 8)),   # right arm, sleeve
    ((36, 52, 4, 12), (52, 52), (12, 8)),  # left arm, sleeve
    ((4, 20, 4, 12), (4, 36), (4, 20)),    # right leg, trouser
    ((20, 52, 4, 12), (4, 52), (8, 20)),   # left leg, trouser
)


def player_front(skin_name, rows=32):
    """A default skin seen straight from the front, 16x32, outer layer over
    the inner, cut to its top `rows` rows."""
    skin = vanilla("entity/player/wide/%s.png" % skin_name)
    figure = solid(16, 32, CLEAR)
    for (x, y, w, h), (ox, oy), (px, py) in FRONT:
        paste(figure, crop(skin, x, y, w, h), px, py)
        paste(figure, crop(skin, ox, oy, w, h), px, py)
    return figure[:rows]


def command_block(face="side"):
    """The command block's first animation frame."""
    return vanilla("block/command_block_%s.png" % face)[:16]


def bubble(w, h, k):
    """A speech bubble in vanilla's tooltip dress, w by h texels at k pixels a
    texel: corners clipped, the violet rim a texel in, three dots across its
    middle and a stepped tail off its bottom toward the speaker."""
    th = 3
    b = solid(w, h + th, CLEAR)
    for y in range(h):
        for x in range(w):
            corner = (x in (0, w - 1)) and (y in (0, h - 1))
            if not corner:
                b[y][x] = PANEL
    for x in range(1, w - 1):
        b[1][x] = b[h - 2][x] = FRAME
    for y in range(1, h - 1):
        b[y][1] = b[y][w - 2] = FRAME
    # Dots: 2x2 texels, 2 apart, centred.
    span = 3 * 2 + 2 * 2
    x0 = (w - span) // 2
    y0 = (h - 2) // 2
    for i in range(3):
        for dy in range(2):
            for dx in range(2):
                b[y0 + dy][x0 + i * 4 + dx] = DOT
    # Tail: steps down and out toward the speaker, the rim opened where it
    # leaves the panel.
    tail = [(2, 3, 4, 5), (1, 2, 3), (0, 1)]
    for i, xs in enumerate(tail):
        for x in xs:
            b[h + i][x] = PANEL
    for y in range(h - 2, h):
        for x in (3, 4, 5):
            b[y][x] = PANEL
    b[h - 2][2] = FRAME
    return scale(b, k)


def build_icon():
    canvas = solid(128, 128, SKY)
    layer = solid(128, 128, CLEAR)
    # Kai from the waist up, four pixels to a skin pixel, the bottom edge
    # cutting it at the belt.
    paste(layer, scale(player_front("kai", 21), 4), 4, 44)
    # The command block that scripts it, stood beside it at 3x.
    paste(layer, scale(command_block(), 3), 77, 80)
    # What it says, the tail landing just off its head.
    paste(layer, bubble(21, 13, 3), 60, 2)
    paste(canvas, outline(layer, RIM), 0, 0)
    return canvas


if __name__ == "__main__":
    icon = build_icon()
    assert len(icon) == 128 and len(icon[0]) == 128, "mod menu icons are 128x128"
    write_png(OUT, icon)
