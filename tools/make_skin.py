"""Draws the giant's original anime-style skin (64x64, slim-arm player layout).

Run:  python3 tools/make_skin.py
Writes src/main/resources/assets/giantfriend/textures/entity/giant.png and tools/preview.png.
Change the colors below to restyle her.
"""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "src/main/resources/assets/giantfriend/textures/entity/giant.png"
PREVIEW = ROOT / "tools/preview.png"

# ---------- palette ----------
T = (0, 0, 0, 0)
SKIN = (255, 224, 206, 255)
SKIN_SH = (240, 196, 178, 255)
BLUSH = (255, 160, 170, 255)
HAIR = (255, 128, 190, 255)
HAIR_LT = (255, 176, 216, 255)
HAIR_DK = (214, 84, 150, 255)
EYE_OUT = (60, 30, 70, 255)
EYE = (110, 70, 230, 255)
EYE_LT = (170, 150, 255, 255)
WHITE = (255, 255, 255, 255)
MOUTH = (200, 90, 110, 255)
SHIRT = (250, 250, 255, 255)
SHIRT_SH = (220, 222, 238, 255)
COLLAR = (40, 50, 110, 255)
BOW = (230, 40, 60, 255)
SKIRT = (40, 50, 110, 255)
SKIRT_LT = (64, 76, 150, 255)
SOCK = (30, 30, 40, 255)
SHOE = (90, 40, 30, 255)

img = Image.new("RGBA", (64, 64), T)
px = img.load()


def rect(x, y, w, h, c):
    for i in range(x, x + w):
        for j in range(y, y + h):
            px[i, j] = c


def rows(x, y, lines, pal):
    """Paint a small pixel picture. Each char maps to a color in pal ('.' = skip)."""
    for j, line in enumerate(lines):
        for i, ch in enumerate(line):
            if ch != ".":
                px[x + i, y + j] = pal[ch]


P = {"h": HAIR, "l": HAIR_LT, "d": HAIR_DK, "s": SKIN, "S": SKIN_SH, "o": EYE_OUT,
     "e": EYE, "E": EYE_LT, "w": WHITE, "b": BLUSH, "m": MOUTH, "t": T}

# ================= HEAD (base layer) =================
rect(8, 0, 8, 8, HAIR)        # top
rect(16, 0, 8, 8, SKIN_SH)    # bottom (chin)
rows(8, 8, [                  # front - face
    "hlhhhhlh",
    "hhdhhdhh",
    "hssdhssh",
    "hoossooh",
    "heEsseEh",
    "hewsswsh",
    "hbssssbh",
    "hssmmssh",
], P)
# fix: right eye mirror (eye whites/highlight on outer side)
rows(8, 8 + 4, ["heEsseEh", "hwessewh"], P)
rows(0, 8, [                  # right side
    "hhhhhhhh",
    "hlhhhhhh",
    "hhhhhhss",
    "hhhhhsss",
    "hhhhhsss",
    "hhhhhsss",
    "hdhhhhss",
    "hhdhhhss",
], P)
rows(16, 8, [                 # left side (mirror)
    "hhhhhhhh",
    "hhhhhhlh",
    "sshhhhhh",
    "ssshhhhh",
    "ssshhhhh",
    "ssshhhhh",
    "sshhhhdh",
    "sshhhdhh",
], P)
rect(24, 8, 8, 8, HAIR)       # back
for j in range(8):
    px[24 + (j % 3) * 3, 8 + j] = HAIR_LT
    px[25 + (j % 4) * 2, 8 + j] = HAIR_DK

# ================= HAT layer: hair volume + ahoge =================
rows(40, 0, [                 # hat top
    "...dh...",
    "..hlh...",
    "........",
    "........",
    "........",
    "........",
    "........",
    "........",
], P)
rows(40, 8, [                 # hat front: thick bangs edge
    "hhlhhlhh",
    "h.h..h.h",
    "........",
    "........",
    "........",
    "........",
    "........",
    "........",
], P)
rows(32, 8, [                 # hat right side: long side lock
    "hhhhhhhh",
    "hhhhhhhh",
    "hhhhhh.h",
    "hhhhh..h",
    "hhhhh..h",
    "hhhh...h",
    "hhhh...h",
    "hhhh...h",
], P)
rows(48, 8, [                 # hat left side
    "hhhhhhhh",
    "hhhhhhhh",
    "h.hhhhhh",
    "h..hhhhh",
    "h..hhhhh",
    "h...hhhh",
    "h...hhhh",
    "h...hhhh",
], P)
rect(56, 8, 8, 8, HAIR)       # hat back
for j in range(8):
    px[57 + (j * 3) % 6, 8 + j] = HAIR_LT

# ================= BODY =================
rect(20, 16, 8, 4, SHIRT)     # top
rect(28, 16, 8, 4, SKIRT)     # bottom
rect(16, 20, 4, 12, SHIRT)    # right
rect(28, 20, 4, 12, SHIRT)    # left
rect(20, 20, 8, 12, SHIRT)    # front
rows(20, 20, [                # sailor collar + bow + skirt
    "cc....cc",
    ".cc..cc.",
    "..crrc..",
    "...rr...",
    "..r..r..",
    "........",
    "........",
    "kkkkkkkk",
    "KkKkKkKk",
    "kkkkkkkk",
    "kKkKkKkK",
    "kkkkkkkk",
], {"c": COLLAR, "r": BOW, "k": SKIRT, "K": SKIRT_LT})
for x in (16, 28):            # skirt on the sides
    rect(x, 27, 4, 5, SKIRT)
rect(32, 20, 8, 12, SHIRT)    # back
rect(32, 20, 8, 3, COLLAR)
rect(32, 27, 8, 5, SKIRT)
# long hair falling down the back (jacket layer, back face)
rect(32, 36, 8, 9, HAIR)
for j in range(9):
    px[33 + (j * 2) % 6, 36 + j] = HAIR_LT
    px[34 + (j * 5) % 6, 36 + j] = HAIR_DK
rows(32, 45, ["h.hh.hh."], {"h": HAIR})

# ================= ARMS (slim, 3px) =================
def arm(x0, y0):
    rect(x0 + 4, y0, 3, 4, SHIRT)          # top
    rect(x0 + 7, y0, 3, 4, SKIN)           # bottom (hand)
    rect(x0, y0 + 4, 14, 12, SKIN)         # all sides: skin
    rect(x0, y0 + 4, 14, 4, SHIRT)         # short sleeves
    rect(x0, y0 + 7, 14, 1, COLLAR)        # sleeve stripe
    rect(x0, y0 + 15, 14, 1, SKIN_SH)


arm(40, 16)   # right arm
arm(32, 48)   # left arm

# ================= LEGS =================
def leg(x0, y0):
    rect(x0 + 4, y0, 4, 4, SKIRT)          # top
    rect(x0 + 8, y0, 4, 4, SHOE)           # bottom (sole)
    rect(x0, y0 + 4, 16, 12, SKIN)         # all sides
    rect(x0, y0 + 4, 16, 2, SKIRT)         # skirt hem
    rect(x0, y0 + 9, 16, 5, SOCK)          # thigh-high socks
    rect(x0, y0 + 14, 16, 2, SHOE)         # shoes


leg(0, 16)    # right leg
leg(16, 48)   # left leg

OUT.parent.mkdir(parents=True, exist_ok=True)
img.save(OUT)

# ---------- flat front preview (scaled up) ----------
pv = Image.new("RGBA", (16, 32), (0, 0, 0, 0))
def blit(sx, sy, w, h, dx, dy):
    pv.alpha_composite(img.crop((sx, sy, sx + w, sy + h)), (dx, dy))
blit(8, 8, 8, 8, 4, 0)      # face
blit(40, 8, 8, 8, 4, 0)     # hat front
blit(20, 20, 8, 12, 4, 8)   # body front
blit(44, 20, 3, 12, 1, 8)   # right arm front
blit(36, 52, 3, 12, 12, 8)  # left arm front
blit(4, 20, 4, 12, 4, 20)   # right leg front
blit(20, 52, 4, 12, 8, 20)  # left leg front
# back view next to it
pb = Image.new("RGBA", (16, 32), (0, 0, 0, 0))
def blitb(sx, sy, w, h, dx, dy):
    pb.alpha_composite(img.crop((sx, sy, sx + w, sy + h)), (dx, dy))
blitb(24, 8, 8, 8, 4, 0)
blitb(56, 8, 8, 8, 4, 0)
blitb(32, 20, 8, 12, 4, 8)
blitb(32, 36, 8, 12, 4, 8)
blitb(51, 20, 3, 12, 12, 8)
blitb(43, 52, 3, 12, 1, 8)
blitb(12, 20, 4, 12, 8, 20)
blitb(28, 52, 4, 12, 4, 20)
sheet = Image.new("RGBA", (40, 34), (235, 240, 250, 255))
sheet.alpha_composite(pv, (2, 1))
sheet.alpha_composite(pb, (22, 1))
sheet = sheet.resize((40 * 12, 34 * 12), Image.NEAREST)
sheet.save(PREVIEW)
print("wrote", OUT, "and", PREVIEW)


# =====================================================================
#  ROUND MODEL: every block of her body gets its 12 edges cut off
#  (each part = 3 overlapping boxes in a "+" shape), plus a flared skirt.
#  Writes giant_round.png (128x128) and RoundModel.java with matching boxes.
# =====================================================================
ROUND_PNG = ROOT / "src/main/resources/assets/giantfriend/textures/entity/giant_round.png"
ROUND_JAVA = ROOT / "src/client/java/com/liav/giant/client/RoundModel.java"
SKIRT_DK = (28, 36, 84, 255)


def faces_from_skin(u, v, w, h, d):
    c = lambda x, y, ww, hh: img.crop((x, y, x + ww, y + hh))
    return {"top": c(u + d, v, w, d), "bottom": c(u + d + w, v, w, d),
            "right": c(u, v + d, d, h), "front": c(u + d, v + d, w, h),
            "left": c(u + d + w, v + d, d, h), "back": c(u + 2 * d + w, v + d, w, h)}


def skirt_faces(w, h, d):
    def side(ww):
        f = Image.new("RGBA", (ww, h), SKIRT)
        for i in range(ww):
            for j in range(h):
                if i % 2 == 1:
                    f.putpixel((i, j), SKIRT_LT)
                if j == h - 1:
                    f.putpixel((i, j), SKIRT_DK)
        return f
    return {"top": Image.new("RGBA", (w, d), SKIRT), "bottom": Image.new("RGBA", (w, d), SKIRT_DK),
            "right": side(d), "front": side(w), "left": side(d), "back": side(w)}


atlas = Image.new("RGBA", (128, 128), T)
cursor = [0, 0, 0]  # x, y, row height


def place(W, H, D):
    bw, bh = 2 * (D + W), D + H
    if cursor[0] + bw > 128:
        cursor[0], cursor[1], cursor[2] = 0, cursor[1] + cursor[2], 0
    u, v = cursor[0], cursor[1]
    cursor[0] += bw
    cursor[2] = max(cursor[2], bh)
    assert v + bh <= 128, "atlas full"
    return u, v


def paste_box(faces, w, h, d, ix, iy, iz):
    W, H, D = w - 2 * ix, h - 2 * iy, d - 2 * iz
    u, v = place(W, H, D)
    crop = lambda im, x0, y0, ww, hh: im.crop((x0, y0, x0 + ww, y0 + hh))
    atlas.alpha_composite(crop(faces["top"], ix, iz, W, D), (u + D, v))
    atlas.alpha_composite(crop(faces["bottom"], ix, iz, W, D), (u + D + W, v))
    atlas.alpha_composite(crop(faces["right"], iz, iy, D, H), (u, v + D))
    atlas.alpha_composite(crop(faces["front"], ix, iy, W, H), (u + D, v + D))
    atlas.alpha_composite(crop(faces["left"], iz, iy, D, H), (u + D + W, v + D))
    atlas.alpha_composite(crop(faces["back"], ix, iy, W, H), (u + 2 * D + W, v + D))
    return u, v, W, H, D


def rounded(faces, x, y, z, w, h, d, inflate=0.0):
    """Java builder calls for 3 boxes in a + shape (edges cut by 1 pixel)."""
    calls = []
    for ix, iy, iz in ((0, 1, 1), (1, 0, 1), (1, 1, 0)):
        if (ix and w < 3) or (iy and h < 3) or (iz and d < 3):
            continue
        u, v, W, H, D = paste_box(faces, w, h, d, ix, iy, iz)
        deform = f", new CubeDeformation({inflate}f)" if inflate else ""
        calls.append(f".texOffs({u}, {v}).addBox({x + ix}f, {y + iy}f, {z + iz}f, {W}f, {H}f, {D}f{deform})")
    return "CubeListBuilder.create()" + "".join(calls)


parts = {
    # name: (skin u, v, box x, y, z, w, h, d, inflate)
    "head": rounded(faces_from_skin(0, 0, 8, 8, 8), -4, -8, -4, 8, 8, 8),
    "hat": rounded(faces_from_skin(32, 0, 8, 8, 8), -4, -8, -4, 8, 8, 8, 0.5),
    "body": rounded(faces_from_skin(16, 16, 8, 12, 4), -4, 0, -2, 8, 12, 4),
    "jacket": rounded(faces_from_skin(16, 32, 8, 12, 4), -4, 0, -2, 8, 12, 4, 0.25),
    "skirt": rounded(skirt_faces(10, 4, 6), -5, 8, -3, 10, 4, 6),
    "right_arm": rounded(faces_from_skin(40, 16, 3, 12, 4), -2, -2, -2, 3, 12, 4),
    "left_arm": rounded(faces_from_skin(32, 48, 3, 12, 4), -1, -2, -2, 3, 12, 4),
    "right_leg": rounded(faces_from_skin(0, 16, 4, 12, 4), -2, 0, -2, 4, 12, 4),
    "left_leg": rounded(faces_from_skin(16, 48, 4, 12, 4), -2, 0, -2, 4, 12, 4),
}
atlas.save(ROUND_PNG)

java = f'''package com.liav.giant.client;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * GENERATED by tools/make_skin.py - do not edit by hand.
 * Her rounder body: every part is 3 boxes in a + shape, so all edges are cut off, plus a flared skirt.
 */
public final class RoundModel {{
	private RoundModel() {{}}

	public static LayerDefinition create() {{
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", {parts["head"]}, PartPose.offset(0f, 0f, 0f));
		head.addOrReplaceChild("hat", {parts["hat"]}, PartPose.offset(0f, 0f, 0f));
		PartDefinition body = root.addOrReplaceChild("body", {parts["body"]}, PartPose.offset(0f, 0f, 0f));
		body.addOrReplaceChild("jacket", {parts["jacket"]}, PartPose.offset(0f, 0f, 0f));
		body.addOrReplaceChild("skirt", {parts["skirt"]}, PartPose.offset(0f, 0f, 0f));
		root.addOrReplaceChild("right_arm", {parts["right_arm"]}, PartPose.offset(-5f, 2f, 0f));
		root.addOrReplaceChild("left_arm", {parts["left_arm"]}, PartPose.offset(5f, 2f, 0f));
		root.addOrReplaceChild("right_leg", {parts["right_leg"]}, PartPose.offset(-1.9f, 12f, 0f));
		root.addOrReplaceChild("left_leg", {parts["left_leg"]}, PartPose.offset(1.9f, 12f, 0f));
		return LayerDefinition.create(mesh, 128, 128);
	}}
}}
'''
ROUND_JAVA.write_text(java)
print("wrote", ROUND_PNG, "and", ROUND_JAVA)
