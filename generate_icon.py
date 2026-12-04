"""Paints the mod's icon: a mannequin's head with a speech bubble, 16x16 scaled to 128."""
from PIL import Image

P = {
    '.': (0, 0, 0, 0), 'h': (92, 64, 40, 255), 's': (214, 168, 128, 255), 'd': (178, 132, 96, 255),
    'e': (255, 255, 255, 255), 'p': (60, 80, 160, 255), 'm': (140, 80, 60, 255),
    'b': (240, 240, 240, 255), 'o': (40, 40, 40, 255), 't': (90, 90, 90, 255),
}
ROWS = [
    "..........oooooo",
    ".........obbbbbo",
    ".........obtttbo",
    "..hhhhhh.obbbbbo",
    ".hhhhhhhh.oobooo",
    ".hhhhhhhh...o...",
    ".hssssssh.......",
    ".sssssssss......",
    ".sepsspess......",
    ".sssssssss......",
    ".ssssdssss......",
    ".sssmmmsss......",
    ".dssssssd.......",
    "..dddddd........",
    "................",
    "................",
]
img = Image.new("RGBA", (16, 16))
for y, row in enumerate(ROWS):
    for x, c in enumerate(row):
        img.putpixel((x, y), P[c])
img.resize((128, 128), Image.NEAREST).save("src/main/resources/assets/npcd-justfatlard/icon.png")
