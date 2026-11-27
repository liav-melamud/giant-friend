"""Makes her extra outfits by recoloring her clothes in giant.png (hair, face and skin stay the same).

Run: python3 tools/make_outfits.py   (after tools/make_skin.py)
"""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
TEX = ROOT / "src/main/resources/assets/giantfriend/textures/entity"
base = Image.open(TEX / "giant.png").convert("RGBA")

SHIRT, SHIRT_SH = (250, 250, 255, 255), (220, 222, 238, 255)
COLLAR, BOW = (40, 50, 110, 255), (230, 40, 60, 255)
SKIRT_LT = (64, 76, 150, 255)
SOCK, SHOE = (30, 30, 40, 255), (90, 40, 30, 255)

OUTFITS = {
    # name: {old color: new color}
    "pajama": {SHIRT: (170, 210, 255, 255), SHIRT_SH: (140, 185, 240, 255), COLLAR: (255, 255, 255, 255), BOW: (255, 230, 90, 255),
               SKIRT_LT: (200, 225, 255, 255), SOCK: (170, 210, 255, 255), SHOE: (255, 160, 200, 255)},
    "dress": {SHIRT: (170, 90, 220, 255), SHIRT_SH: (140, 70, 190, 255), COLLAR: (230, 200, 255, 255), BOW: (255, 215, 0, 255),
              SKIRT_LT: (200, 130, 240, 255), SOCK: (255, 255, 255, 255), SHOE: (120, 60, 160, 255)},
    "netherite": {SHIRT: (66, 60, 64, 255), SHIRT_SH: (48, 43, 46, 255), COLLAR: (110, 60, 140, 255), BOW: (200, 120, 255, 255),
                  SKIRT_LT: (90, 82, 86, 255), SOCK: (40, 36, 38, 255), SHOE: (30, 26, 28, 255)},
    "princess": {SHIRT: (255, 190, 225, 255), SHIRT_SH: (240, 160, 205, 255), COLLAR: (255, 215, 0, 255), BOW: (255, 255, 255, 255),
                 SKIRT_LT: (255, 210, 235, 255), SOCK: (255, 255, 255, 255), SHOE: (255, 215, 0, 255)},
    "cat": {SHIRT: (255, 160, 60, 255), SHIRT_SH: (225, 130, 40, 255), COLLAR: (255, 230, 200, 255), BOW: (255, 90, 120, 255),
            SKIRT_LT: (255, 185, 100, 255), SOCK: (255, 245, 230, 255), SHOE: (200, 110, 30, 255)},
    "fairy": {SHIRT: (150, 230, 160, 255), SHIRT_SH: (110, 200, 130, 255), COLLAR: (255, 240, 150, 255), BOW: (255, 255, 255, 255),
              SKIRT_LT: (180, 245, 190, 255), SOCK: (220, 255, 225, 255), SHOE: (90, 180, 110, 255)},
    "hero": {SHIRT: (40, 90, 220, 255), SHIRT_SH: (30, 70, 180, 255), COLLAR: (220, 30, 40, 255), BOW: (255, 215, 0, 255),
             SKIRT_LT: (230, 40, 50, 255), SOCK: (40, 90, 220, 255), SHOE: (220, 30, 40, 255)},
    "ninja": {SHIRT: (30, 30, 36, 255), SHIRT_SH: (18, 18, 22, 255), COLLAR: (50, 50, 60, 255), BOW: (200, 30, 40, 255),
              SKIRT_LT: (45, 45, 55, 255), SOCK: (25, 25, 30, 255), SHOE: (15, 15, 18, 255)},
}
# skirt navy also used by COLLAR color (same rgb) - the map above changes both together, which is what we want

for name, remap in OUTFITS.items():
    img = base.copy()
    px = img.load()
    for x in range(64):
        for y in range(64):
            c = px[x, y]
            if c in remap:
                px[x, y] = remap[c]
    if name == "pajama":  # little white stars on the shirt
        for (x, y) in [(21, 22), (25, 24), (22, 27), (34, 22), (37, 26)]:
            px[x, y] = (255, 255, 255, 255)
    if name == "princess":  # a golden crown on the hat layer
        G, R = (255, 215, 0, 255), (230, 40, 90, 255)
        for x in range(40, 48):
            px[x, 8] = G
        for x in (40, 43, 44, 47):
            px[x, 7 if x < 48 else 8] = G  # crown points on the top face edge
        for x in range(32, 40):
            px[x, 8] = G
        for x in range(48, 56):
            px[x, 8] = G
        for x in range(56, 64):
            px[x, 8] = G
        px[43, 8], px[44, 8] = R, R  # jewel
    # extras on the "hat" layer: front of the head is x 40..47, y 8..15
    if name == "cat":  # ears and whiskers
        E, I = (255, 140, 40, 255), (255, 170, 190, 255)
        for x in (40, 41, 46, 47):
            px[x, 8] = E
            for y in (0, 1):
                px[x, 6 + y] = E
        px[41, 8], px[46, 8] = I, I
        for x in (40, 41, 46, 47):
            px[x, 13] = (60, 40, 40, 255)
    if name == "fairy":  # a crown of flowers
        for i, x in enumerate(range(32, 64)):
            px[x, 8] = [(255, 100, 160, 255), (80, 190, 90, 255), (255, 230, 80, 255), (80, 190, 90, 255)][i % 4]
    if name == "hero":  # red mask with eye holes
        M = (220, 30, 40, 255)
        for y in (11, 12):
            for x in range(40, 48):
                if y == 11 or x not in (41, 42, 45, 46):
                    px[x, y] = M
    if name == "ninja":  # head band and covered mouth
        N, R = (30, 30, 36, 255), (200, 30, 40, 255)
        for x in range(32, 64):
            px[x, 9] = R
        for y in (13, 14, 15):
            for x in range(40, 48):
                px[x, y] = N
    img.save(TEX / f"giant_{name}.png")
    print("wrote", name)
