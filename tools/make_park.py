"""Makes the park blocks: textures, models, block states, item models, loot tables and names.

Run: python3 tools/make_park.py
"""
import json
from pathlib import Path
from PIL import Image, ImageDraw

RES = Path(__file__).resolve().parent.parent / "src/main/resources"
A, D = RES / "assets/giantfriend", RES / "data/giantfriend"
PINK, WHITE, DARK, GOLD, SILVER = (255, 105, 180), (255, 255, 255), (60, 30, 70), (255, 210, 40), (200, 205, 215)
RED, BLUE, GREEN, PURPLE, ORANGE = (230, 50, 60), (60, 150, 255), (80, 200, 100), (170, 90, 220), (255, 150, 40)


def tex(name, base, draw):
    img = Image.new("RGBA", (16, 16), base + (255,))
    draw(ImageDraw.Draw(img))
    (A / "textures/block").mkdir(parents=True, exist_ok=True)
    img.save(A / f"textures/block/{name}.png")


def border(d, c):
    d.rectangle([0, 0, 15, 15], outline=c)


def track(d):
    d.rectangle([2, 2, 13, 13], outline=SILVER, width=2)
    for i in (0, 14):
        d.rectangle([i, 0, i + 1, 15], fill=DARK)


def coaster_station(d):  # a little train
    border(d, GOLD)
    d.rectangle([3, 6, 12, 10], fill=RED)
    d.rectangle([9, 3, 12, 6], fill=RED)
    for x in (4, 10):
        d.ellipse([x - 1, 10, x + 2, 13], fill=DARK)


def ferris(d):
    border(d, GOLD)
    d.ellipse([2, 2, 13, 13], outline=WHITE)
    d.line([8, 2, 8, 13], fill=WHITE)
    d.line([2, 8, 13, 8], fill=WHITE)
    for p, c in zip([(8, 2), (13, 8), (8, 13), (2, 8)], [RED, GREEN, GOLD, PINK]):
        d.rectangle([p[0] - 1, p[1] - 1, p[0] + 1, p[1] + 1], fill=c)


def carousel(d):
    border(d, GOLD)
    d.polygon([(8, 1), (14, 6), (2, 6)], fill=RED)
    for x in (4, 8, 12):
        d.line([x, 7, x, 13], fill=GOLD)
    d.rectangle([3, 9, 6, 11], fill=WHITE)
    d.rectangle([2, 13, 14, 14], fill=PURPLE)


def arcade(d):
    border(d, GOLD)
    d.rectangle([3, 2, 12, 8], fill=DARK)
    d.rectangle([6, 4, 9, 6], fill=GREEN)
    d.ellipse([3, 10, 6, 13], fill=RED)
    d.ellipse([9, 10, 12, 13], fill=GOLD)


def target(d):
    for i, c in enumerate([RED, WHITE, RED, WHITE]):
        d.ellipse([i * 2, i * 2, 15 - i * 2, 15 - i * 2], fill=c)


def prize(d):
    cols = [RED, ORANGE, GOLD, GREEN, BLUE, PURPLE, PINK, WHITE]
    for i, c in enumerate(cols):
        d.pieslice([1, 1, 14, 14], i * 45, i * 45 + 45, fill=c)
    d.ellipse([6, 6, 9, 9], fill=DARK)


def trampoline(d):
    border(d, DARK)
    d.rectangle([2, 2, 13, 13], outline=PINK, width=2)
    d.line([5, 10, 8, 5], fill=WHITE)
    d.line([8, 5, 11, 10], fill=WHITE)


def turbo(d):
    for y in (2, 8):
        d.line([3, y + 5, 8, y], fill=GOLD, width=2)
        d.line([8, y, 13, y + 5], fill=GOLD, width=2)


def cart(d):
    d.rectangle([0, 6, 15, 9], fill=GOLD)
    for x in (1, 6, 11):
        d.rectangle([x, 12, x + 3, 15], fill=DARK)


def box(f, t, faces="#t"):
    return {"from": f, "to": t, "faces": {s: {"texture": faces} for s in ("north", "south", "east", "west", "up", "down")}}


BLOCKS = {  # name: (base color, painter, shape, hebrew, english)
    "coaster_track": ((255, 140, 200), track, "slab", "מסילת רכבת הרים", "Coaster Track"),
    "coaster_station": (BLUE, coaster_station, "cube", "תחנת רכבת הרים", "Coaster Station"),
    "ferris_station": (PURPLE, ferris, "cube", "תחנת גלגל ענק", "Ferris Wheel Station"),
    "carousel_station": ((255, 170, 210), carousel, "cube", "תחנת קרוסלה", "Carousel Station"),
    "arcade": (PURPLE, arcade, "cube", "מכונת משחק המטרות", "Target Game Machine"),
    "target": (RED, target, "cube", "מטרה", "Target"),
    "prize_wheel": (DARK, prize, "cube", "גלגל המזל", "Prize Wheel"),
    "trampoline": ((40, 40, 60), trampoline, "cube", "טרמפולינה", "Trampoline"),
    "turbo": (BLUE, turbo, "cube", "משטח טורבו", "Turbo Pad"),
    "coaster_cart": (RED, cart, "cart", "קרון", "Coaster Cart"),
}


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")


names_he, names_en = {}, {}
for name, (base, paint, shape, he, en) in BLOCKS.items():
    tex(name, base, paint)
    t = f"giantfriend:block/{name}"
    if shape == "cube":
        model = {"parent": "minecraft:block/cube_all", "textures": {"all": t}}
    else:
        elements = [box([0, 0, 0], [16, 4, 16])] if shape == "slab" else [
            box([1, 0, 0], [15, 3, 16]), box([1, 3, 0], [3, 9, 16]), box([13, 3, 0], [15, 9, 16]),
            box([3, 3, 0], [13, 9, 2]), box([3, 3, 14], [13, 9, 16])]
        model = {"parent": "minecraft:block/block", "textures": {"t": t, "particle": t}, "elements": elements}
    write(A / f"models/block/{name}.json", model)
    write(A / f"blockstates/{name}.json", {"variants": {"": {"model": t}}})
    write(A / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": t}})
    write(D / f"loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"giantfriend:{name}"}],
         "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    names_he[f"block.giantfriend.{name}"] = he
    names_en[f"block.giantfriend.{name}"] = en

names_he["itemGroup.giantfriend.park"] = "הפארק של הענקית"
names_en["itemGroup.giantfriend.park"] = "Giant Friend Park"
for lang, names in (("he_il", names_he), ("en_us", names_en)):
    p = A / f"lang/{lang}.json"
    d = json.loads(p.read_text())
    d.update(names)
    write(p, d)
print("wrote", len(BLOCKS), "blocks")
