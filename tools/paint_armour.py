"""Paint our own drawings of the armour pieces (TODO 93; Marek 11-30: *"add more armors to make them look more like specific kind"*, round
Jihlava first, then the shelter's Tier I-II): each set's two worn layers (Minecraft's equipment asset: `humanoid` = the helmet, the
chest and the boots, `humanoid_leggings` = the trousers; 64 x 32, the armour model's box UV), its equipment definition, and a 16 x 16
inventory picture of each piece, all painted by script, our own work (no Mojang texture is copied):

    pack/assets/falloutak/equipment/<set>.json
    pack/assets/falloutak/textures/entity/equipment/humanoid[_leggings]/<set>.png
    pack/assets/falloutak/textures/item/<set>_<slot>.png      (+ its row in pack/icons.json)

    python tools/paint_armour.py [--preview <png>] [--only raider_armor,hard_hat]

The preview draws a man (one of the people's skins, tools/paint_skins.py) in each outfit from four sides, the armour boxes blown up
as the game blows them up (the outer layer 1 px, the trousers 0.5 px, the hat 1.5 px), with no backface culling, as the game draws
armour; trims are not drawn. A model of the client, not the client: the game is the real check. Every look is mine, EXAMPLE.
"""
import argparse, io, json, math, os, random

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
ASSETS = os.path.join(ROOT, "pack", "assets", "falloutak")

# the armour model's box UV (64 x 32): (u, v, w, h, d); the left arm and leg take the right one's, mirrored
PARTS = {"head": (0, 0, 8, 8, 8), "hat": (32, 0, 8, 8, 8), "body": (16, 16, 8, 12, 4), "arm": (40, 16, 4, 12, 4), "leg": (0, 16, 4, 12, 4)}
SIDES = ("top", "bottom", "right", "front", "left", "back")   # right = the wearer's right (an arm's or leg's OUTER side), left = inner


def faces(part):
    u, v, w, h, d = PARTS[part]
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
            "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


def hexc(s):
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def shade(c, k):
    return tuple(max(0, min(255, round(x * k))) for x in c[:3]) + (255,)


CLEAR = (0, 0, 0, 0)


class Layer:
    """One 64 x 32 layer; paint by part, side and the face's own (x, y) from its top left as the wearer is seen."""

    def __init__(self, seed):
        self.im = Image.new("RGBA", (64, 32), CLEAR)
        self.r = random.Random(seed)

    def px(self, part, side, x, y, c, noise=0.05):
        x0, y0, w, h = faces(part)[side]
        if 0 <= x < w and 0 <= y < h:
            self.im.putpixel((x0 + x, y0 + y), c if c[3] == 0 else shade(c, 1 + self.r.uniform(-noise, noise)))

    def fill(self, part, c, sides=SIDES, rows=None, cols=None, noise=0.05):
        for side in sides:
            x0, y0, w, h = faces(part)[side]
            for y in range(h):
                if rows is not None and side not in ("top", "bottom") and y not in rows:
                    continue
                for x in range(w):
                    if cols is None or x in cols:
                        self.px(part, side, x, y, c, noise)

    def ring(self, part, y, c, sides=("right", "front", "left", "back"), noise=0.05):
        """One row round the part (a band, a belt, a strap)."""
        for side in sides:
            for x in range(faces(part)[side][2]):
                self.px(part, side, x, y, c, noise)

    def get(self, part, side, x, y):
        x0, y0, w, h = faces(part)[side]
        return self.im.getpixel((x0 + x, y0 + y))

    def speckle(self, part, c, share, sides=SIDES, rows=None):
        """Wear and dirt: a share of the painted pixels turned to c."""
        for side in sides:
            x0, y0, w, h = faces(part)[side]
            for y in range(h):
                if rows is not None and side not in ("top", "bottom") and y not in rows:
                    continue
                for x in range(w):
                    if self.get(part, side, x, y)[3] and self.r.random() < share:
                        self.px(part, side, x, y, c, 0.08)


# ------------------------------------------------------------------ the sets (round Jihlava's raiders first; every look mine, EXAMPLE)
RUST, STEEL, RIVET, RUBBER, TREAD = hexc("8A4A22"), hexc("7E7E78"), hexc("C8C8BE"), hexc("262626"), hexc("3C3C3C")


def scrap_plate(L, part, side, x0, y0, w, h):
    """A riveted plate of scrap steel, rusted at its edges."""
    for y in range(h):
        for x in range(w):
            edge = x in (0, w - 1) or y in (0, h - 1)
            c = RUST if (edge and L.r.random() < 0.5) or L.r.random() < 0.15 else STEEL
            L.px(part, side, x0 + x, y0 + y, c, 0.08)
    for x, y in ((0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)):
        L.px(part, side, x0 + x, y0 + y, RIVET, 0.03)


def tyre(L, part, sides, rows):
    """A pad cut from a tyre: black rubber, the tread across it."""
    for side in sides:
        w = faces(part)[side][2]
        for y in rows:
            for x in range(w):
                L.px(part, side, x, y, TREAD if (x + y) % 3 == 0 else RUBBER, 0.06)


def raider_armor(top, legs):
    """Raider Armor (Fallout Tactics; Tier I): a vest of old dark-red leather, a plate of scrap steel riveted on the chest, a strap
    across it, pads cut from a tyre on the shoulders, strips wound round the forearms; leather chaps with a scrap knee plate."""
    red, dark, strap = hexc("7A2A1E"), hexc("4E1A12"), hexc("2A1A12")
    # the vest
    L = top
    L.fill("body", red, noise=0.09)
    L.speckle("body", dark, 0.12)
    scrap_plate(L, "body", "front", 3, 2, 4, 4)
    for y in range(12):   # the strap from the right shoulder to the left hip, front; the other way round on the back
        x = round(y * 7 / 11)
        L.px("body", "front", x, y, strap, 0.05)
        L.px("body", "back", 7 - x, y, strap, 0.05)
    L.px("body", "front", 2, 4, hexc("B08A3A"), 0.03)   # a brass buckle on the strap
    for x in range(8):   # the hem: torn
        if L.r.random() < 0.4:
            L.px("body", "front", x, 11, CLEAR)
            L.px("body", "back", x, 11, CLEAR)
    for side in ("right", "left"):   # laced at the sides
        for y in range(1, 11, 2):
            L.px("body", side, 1, y, strap)
            L.px("body", side, 2, y + 1, strap)
    tyre(L, "body", ("top",), range(4))
    for x in range(2, 6):   # the neck stays open
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    # the arms: a tyre pad on the shoulder, the upper arm bare, strips round the forearm, the hand bare
    tyre(L, "arm", ("right", "front", "back", "left", "top"), range(4))
    L.px("arm", "right", 1, 1, RIVET, 0.02)
    L.px("arm", "right", 2, 2, RIVET, 0.02)
    cloth = hexc("6A645A")
    for y, c in zip(range(7, 11), (dark, cloth, red, dark)):   # strips of leather and old cloth wound round the forearm, unevenly
        L.ring("arm", y, c, noise=0.08)
    for side, x, y in (("front", 1, 8), ("right", 3, 9), ("back", 0, 9), ("left", 2, 10), ("front", 3, 10)):
        L.px("arm", side, x, y, cloth if y != 8 else red, 0.08)
    L.px("arm", "right", 2, 8, RIVET, 0.02)
    L.speckle("body", hexc("3A2418"), 0.08)
    # the chaps: front and outer side, the seat and the inner side left open; a belt at the hips
    L = legs
    for y in range(8, 12):
        L.ring("body", y, strap if y == 8 else dark)
    L.px("body", "front", 3, 8, STEEL, 0.03)
    L.px("body", "front", 4, 8, STEEL, 0.03)
    L.fill("leg", dark, sides=("front", "right"), rows=range(0, 11), noise=0.09)
    L.fill("leg", dark, sides=("back", "left"), rows=range(0, 2), noise=0.09)
    L.fill("leg", dark, sides=("top",))
    L.speckle("leg", red, 0.15, sides=("front", "right"))
    scrap_plate(L, "leg", "front", 0, 5, 4, 3)
    for side in ("right", "left", "back"):   # the knee plate's strap
        L.ring("leg", 6, strap, sides=(side,))
    for y in range(2, 10, 3):   # laced down the outer side
        L.px("leg", "right", 3, y, strap)


def hard_hat(top, legs):
    """Hard hat (Tier I): a builder's helmet, its yellow faded to ochre, scratched, dented and dirty, the rib along the top, a brim
    round it."""
    ochre, grime, scratch, rib = hexc("CC9A2C"), hexc("8A6A2C"), hexc("E6C870"), hexc("E0B448")
    L = top
    for y in range(8):   # the dome: the crown lit, its edges falling away
        for x in range(8):
            edge = min(x, 7 - x, y, 7 - y)
            L.px("head", "top", x, y, shade(ochre, (0.84, 0.94, 1.0, 1.04)[edge]), 0.03)
    L.fill("head", ochre, sides=("right", "front", "left", "back"), rows=range(0, 3), noise=0.03)
    L.ring("head", 0, shade(ochre, 1.04), noise=0.03)
    L.ring("head", 2, shade(ochre, 0.88), noise=0.03)
    for y in range(8):   # the rib from the brow to the nape
        L.px("head", "top", 3, y, rib, 0.02)
        L.px("head", "top", 4, y, rib, 0.02)
    for side in ("front", "back"):
        L.px("head", side, 3, 0, rib, 0.02)
        L.px("head", side, 4, 0, rib, 0.02)
    L.speckle("head", grime, 0.07)
    L.speckle("head", scratch, 0.04, rows=range(0, 3))
    L.px("head", "front", 1, 1, shade(ochre, 0.72))   # a dent and a scrape
    L.px("head", "front", 6, 1, scratch)
    L.px("head", "right", 2, 1, shade(ochre, 0.75))
    # the brim, on the outer box: one row round, a shade darker
    L.ring("hat", 3, shade(ochre, 0.8), noise=0.04)
    L.speckle("hat", grime, 0.12, sides=("right", "front", "left", "back"), rows=range(3, 4))


def leather_jacket(top, legs):
    """Leather Jacket (Fallout 1-2; Tier I): an old brown leather jacket worn open over the shirt, a collar, pockets, the elbows
    rubbed pale, darker cuffs."""
    brown, dark, worn, edge = hexc("4A2E1E"), hexc("2E1C12"), hexc("6E4A32"), hexc("5E3E2A")
    L = top
    L.fill("body", brown, noise=0.08)
    L.speckle("body", worn, 0.08)
    for y in range(1, 12):   # open down the front: the shirt shows
        for x in (3, 4):
            L.px("body", "front", x, y, CLEAR)
    for y in range(0, 12):   # the lapels' edges
        L.px("body", "front", 2, y, edge, 0.04)
        L.px("body", "front", 5, y, edge, 0.04)
    for x in (0, 1, 6, 7):   # the collar
        L.px("body", "front", x, 0, dark, 0.04)
    L.px("body", "front", 0, 7, dark)   # pockets
    L.px("body", "front", 1, 7, dark)
    L.px("body", "front", 6, 7, dark)
    L.px("body", "front", 7, 7, dark)
    L.ring("body", 11, dark)
    for x in range(8):   # the back's yoke seam
        L.px("body", "back", x, 3, dark, 0.04)
    for x in range(2, 6):   # the collar round the neck, from above
        L.px("body", "top", x, 0, dark)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", brown, sides=("right", "front", "left", "back", "top"), rows=range(0, 11), noise=0.08)
    L.speckle("arm", worn, 0.06, rows=range(0, 11))
    for side in ("right", "back"):   # the elbows rubbed pale
        for y in (5, 6):
            for x in (1, 2):
                L.px("arm", side, x, y, worn, 0.06)
    L.ring("arm", 10, dark)
    for x in range(4):   # the shoulder seam
        L.px("arm", "right", x, 2, dark, 0.04)


def work_trousers(top, legs):
    """Work trousers with knee pads (Tier I): navy work trousers, a black belt with a steel buckle, a pocket on the thigh, black
    knee pads strapped on."""
    navy, dark, belt, pad = hexc("2E3A5A"), hexc("1E2840"), hexc("1E1A16"), hexc("1A1A1C")
    L = legs
    L.ring("body", 8, belt)
    for y in range(9, 12):
        L.ring("body", y, navy, noise=0.07)
    L.px("body", "front", 3, 8, hexc("A8A8A0"), 0.02)
    L.px("body", "front", 4, 8, hexc("A8A8A0"), 0.02)
    for y in range(9, 12):
        L.px("body", "front", 4, y, dark)   # the fly
    L.fill("leg", navy, sides=("right", "front", "left", "back", "top"), noise=0.07)
    L.speckle("leg", dark, 0.1)
    for y in range(12):   # the outer seam
        L.px("leg", "right", 0, y, dark, 0.04)
    for y in range(2, 5):   # the thigh pocket with its flap
        for x in (1, 2):
            L.px("leg", "right", x, y, dark if y == 2 else shade(navy, 0.9), 0.05)
    for y in range(5, 8):   # the knee pads
        for x in range(4):
            L.px("leg", "front", x, y, pad if 0 < x < 3 or y == 6 else hexc("3A3A3E"), 0.05)
    for side in ("right", "left", "back"):
        L.ring("leg", 6, belt, sides=(side,))
    L.ring("leg", 11, dark)


def leather_armor(top, legs):
    """Leather Armor (Fallout 1-2; Tier I R2): a cuirass of hardened leather, the chest moulded, bands over the belly, a pauldron of
    leather lames on each shoulder, laced bracers; leather trousers with hard thigh plates and knee cops."""
    hide, hard, dark, lace = hexc("7A5230"), hexc("9A6C40"), hexc("4A301C"), hexc("2A1C10")
    L = top
    L.fill("body", hide, noise=0.07)
    for y in range(1, 6):   # the moulded chest: two plates
        for x in range(8):
            if x not in (3, 4) or y > 4:
                L.px("body", "front", x, y, hard, 0.05)
    for x in range(8):
        L.px("body", "front", x, 6, dark, 0.03)
    for y in (8, 10):   # the bands over the belly
        L.ring("body", y, dark, sides=("front", "back"))
    for y in range(1, 11, 2):   # buckled at the sides
        L.px("body", "right", 2, y, lace)
        L.px("body", "left", 1, y, lace)
    for y in range(12):   # the back: two straps crossed
        x = round(y * 7 / 11)
        L.px("body", "back", x, y, lace, 0.04)
        L.px("body", "back", 7 - x, y, lace, 0.04)
    L.fill("body", hard, sides=("top",))
    for x in range(2, 6):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    for y in range(4):   # the pauldrons: lames
        L.ring("arm", y, hard if y % 2 == 0 else dark, noise=0.05)
    L.fill("arm", hard, sides=("top",))
    L.px("arm", "right", 1, 0, RIVET, 0.02)
    L.px("arm", "right", 2, 2, RIVET, 0.02)
    for y in range(7, 11):   # laced bracers
        L.ring("arm", y, hide, noise=0.06)
    for y in (7, 9):
        L.px("arm", "left", 1, y, lace)
        L.px("arm", "left", 2, y + 1, lace)
    L = legs
    L.ring("body", 8, lace)
    for y in range(9, 12):
        L.ring("body", y, dark, noise=0.07)
    L.px("body", "front", 1, 9, hide)   # a pouch on the belt
    L.px("body", "front", 1, 10, hide)
    L.px("body", "front", 4, 8, hexc("B08A3A"), 0.03)
    L.fill("leg", shade(dark, 1.15), sides=("right", "front", "left", "back", "top"), noise=0.07)
    for y in range(1, 5):   # the thigh plates
        for x in range(4):
            L.px("leg", "front", x, y, hard, 0.05)
        L.px("leg", "right", 2, y, hard, 0.05)
        L.px("leg", "right", 3, y, hard, 0.05)
    for y in range(5, 8):   # the knee cops
        for x in range(4):
            L.px("leg", "front", x, y, dark if y == 7 or x in (0, 3) else hide, 0.05)
    L.px("leg", "front", 1, 4, RIVET, 0.02)
    L.ring("leg", 11, dark)


SETS = {   # the set's name in armour.json -> (painter, its pieces' pictures' colours: main, second)
    "Raider Armor": (raider_armor, ("7A2A1E", "7E7E78")),
    "Hard hat": (hard_hat, ("C8982E", "7A5E26")),
    "Leather Jacket": (leather_jacket, ("4A2E1E", "6E4A32")),
    "Work trousers with knee pads": (work_trousers, ("2E3A5A", "1A1A1C")),
    "Leather Armor": (leather_armor, ("7A5230", "9A6C40")),
}


def slug(name):
    """The plugin's Icons.slug: lower case, every run of other characters one underscore."""
    import re
    return re.sub(r"^_|_$", "", re.sub(r"[^a-z0-9]+", "_", name.lower()))


# ------------------------------------------------------------------ the inventory pictures (16 x 16, a dark outline, the vanilla way)
MASKS = {
    "Chest": ["................", "...###....###...", "..#####..#####..", ".##############.", ".##############.", ".##.########.##.",
              ".##.########.##.", ".##.########.##.", ".##.########.##.", "....########....", "....########....", "....########....",
              "....########....", "....########....", "................", "................"],
    "Legs": ["................", "................", "...##########...", "...##########...", "...####..####...", "...####..####...",
             "...###....###...", "...###....###...", "...###....###...", "...###....###...", "..####....####..", "..####....####..",
             "..####....####..", "..####....####..", "................", "................"],
    "Head": ["................", "................", "................", "................", "......####......", "....########....",
             "...##########...", "..############..", "..############..", "..############..", ".##############.", "################",
             "................", "................", "................", "................"],
    "Feet": ["................", "................", "................", "................", "................", "...###....###...",
             "...###....###...", "...###....###...", "...###....###...", "...###....###...", "..####....####..", ".#####....#####.",
             ".#####....#####.", "................", "................", "................"],
}


def icon(set_name, slot, seed):
    """The piece's picture: the slot's shape in the set's colours, lit from the upper left, a dark outline; the set's mark on it."""
    main, second = (hexc(c) for c in SETS[set_name][1])
    r = random.Random(seed)
    m = MASKS[slot]
    im = Image.new("RGBA", (16, 16), CLEAR)
    inside = lambda x, y: 0 <= x < 16 and 0 <= y < 16 and m[y][x] == "#"
    for y in range(16):
        for x in range(16):
            if not inside(x, y):
                continue
            if not (inside(x - 1, y) and inside(x + 1, y) and inside(x, y - 1) and inside(x, y + 1)):
                im.putpixel((x, y), shade(main, 0.35))
                continue
            k = 1.15 if not inside(x - 1, y - 1) else (0.8 if not inside(x + 1, y + 1) else 1.0)
            im.putpixel((x, y), shade(main, k * (1 + r.uniform(-0.06, 0.06))))
    mark = {   # what tells the piece apart (mine)
        ("Raider Armor", "Chest"): [(x, y, second) for x in range(7, 10) for y in range(5, 8)] + [(4 + i, 4 + i, shade(main, 0.4)) for i in range(8)]
        + [(1, 3, hexc("262626")), (2, 3, hexc("3C3C3C")), (13, 3, hexc("3C3C3C")), (14, 3, hexc("262626"))],
        ("Raider Armor", "Legs"): [(x, 8, second) for x in (4, 5, 10, 11)] + [(x, 9, hexc("8A4A22")) for x in (4, 5, 10, 11)],
        ("Hard hat", "Head"): [(7, y, hexc("E2C266")) for y in range(5, 10)] + [(5, 8, second), (10, 7, second)],
        ("Leather Jacket", "Chest"): [(x, y, hexc("6A6A60")) for x in (7, 8) for y in range(3, 7)]
        + [(6, y, second) for y in range(3, 14)] + [(9, y, second) for y in range(3, 14)]
        + [(x, y, shade(main, 0.6)) for x in (7, 8) for y in range(7, 14)],
        ("Work trousers with knee pads", "Legs"): [(x, y, second) for x in (4, 5, 10, 11) for y in (8, 9)]
        + [(x, 2, hexc("1E1A16")) for x in range(4, 12)] + [(7, 2, hexc("A8A8A0")), (8, 2, hexc("A8A8A0"))],
        ("Leather Armor", "Chest"): [(x, y, second) for x in range(5, 11) for y in range(4, 8) if x not in (7, 8) or y > 6]
        + [(x, 9, shade(main, 0.5)) for x in range(5, 11)] + [(x, 11, shade(main, 0.5)) for x in range(5, 11)],
        ("Leather Armor", "Legs"): [(x, y, second) for x in (4, 5, 10, 11) for y in (7, 8)] + [(x, 2, hexc("2A1C10")) for x in range(4, 12)],
    }.get((set_name, slot), [])
    for x, y, c in mark:
        if inside(x, y) or c[3] == 0:
            im.putpixel((x, y), c)
    for y in range(16):   # a cleared mark leaves an inner edge: outline it
        for x in range(16):
            if im.getpixel((x, y))[3] and any(0 <= x + dx < 16 and 0 <= y + dy < 16 and inside(x + dx, y + dy)
                                              and im.getpixel((x + dx, y + dy))[3] == 0 for dx, dy in ((1, 0), (-1, 0))):
                im.putpixel((x, y), shade(main, 0.35))
    return im


# ------------------------------------------------------------------ the preview: a little software renderer of the player model
SKIN = {"head": ((0, 0, 8, 8, 8), (32, 0)), "body": ((16, 16, 8, 12, 4), (16, 32)), "rarm": ((40, 16, 4, 12, 4), (40, 32)),
        "larm": ((32, 48, 4, 12, 4), (48, 48)), "rleg": ((0, 16, 4, 12, 4), (0, 32)), "lleg": ((16, 48, 4, 12, 4), (0, 48))}
BOX = {"head": (-4, 24, -4, 8, 8, 8), "body": (-4, 12, -2, 8, 12, 4), "rarm": (-8, 12, -2, 4, 12, 4), "larm": (4, 12, -2, 4, 12, 4),
       "rleg": (-4, 0, -2, 4, 12, 4), "lleg": (0, 0, -2, 4, 12, 4)}


def box_quads(tex, uvbox, box, grow, mirror=False):
    """Every textured pixel of a box as (corners, colour, normal): the box (x, y, z, W, H, D) grown by `grow`, its faces from the
    texture's (u, v, w, h, d). The front faces +z, the wearer's right is -x."""
    u, v, w, h, d = uvbox
    bx, by, bz, W, H, D = box
    x0, y0, z0, x1, y1, z1 = bx - grow, by - grow, bz - grow, bx + W + grow, by + H + grow, bz + D + grow
    sx, sy, sz = (x1 - x0) / w, (y1 - y0) / h, (z1 - z0) / d
    reg = {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
           "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}
    geo = {"front": ((x0, y1, z1), (sx, 0, 0), (0, -sy, 0), (0, 0, 1)), "back": ((x1, y1, z0), (-sx, 0, 0), (0, -sy, 0), (0, 0, -1)),
           "right": ((x0, y1, z0), (0, 0, sz), (0, -sy, 0), (-1, 0, 0)), "left": ((x1, y1, z1), (0, 0, -sz), (0, -sy, 0), (1, 0, 0)),
           "top": ((x0, y1, z0), (sx, 0, 0), (0, 0, sz), (0, 1, 0)), "bottom": ((x0, y0, z1), (sx, 0, 0), (0, 0, -sz), (0, -1, 0))}
    out = []
    for side, (p0, U, V, n) in geo.items():
        src = {"right": "left", "left": "right"}.get(side, side) if mirror else side
        rx, ry, rw, rh = reg[src]
        for j in range(rh):
            for i in range(rw):
                c = tex.getpixel((rx + (rw - 1 - i if mirror else i), ry + j))
                if c[3] < 128:
                    continue
                P = lambda a, b: tuple(p0[k] + a * U[k] + b * V[k] for k in range(3))
                out.append(((P(i, j), P(i + 1, j), P(i + 1, j + 1), P(i, j + 1)), c, n))
    return out


def model_quads(skin, top, legs, worn):
    q = []
    for part, (base, over) in SKIN.items():
        q += box_quads(skin, base, BOX[part], 0)
        q += box_quads(skin, (over[0], over[1]) + base[2:], BOX[part], 0.5 if part == "head" else 0.25)
    if "Head" in worn:
        q += box_quads(worn["Head"][0], PARTS["head"], BOX["head"], 1.0) + box_quads(worn["Head"][0], PARTS["hat"], BOX["head"], 1.5)
    if "Chest" in worn:
        t = worn["Chest"][0]
        q += box_quads(t, PARTS["body"], BOX["body"], 1.0) + box_quads(t, PARTS["arm"], BOX["rarm"], 1.0)
        q += box_quads(t, PARTS["arm"], BOX["larm"], 1.0, mirror=True)
    if "Legs" in worn:
        t = worn["Legs"][1]
        q += box_quads(t, PARTS["body"], BOX["body"], 0.5) + box_quads(t, PARTS["leg"], BOX["rleg"], 0.5)
        q += box_quads(t, PARTS["leg"], BOX["lleg"], 0.5, mirror=True)
    if "Feet" in worn:
        t = worn["Feet"][0]
        q += box_quads(t, PARTS["leg"], BOX["rleg"], 1.0) + box_quads(t, PARTS["leg"], BOX["lleg"], 1.0, mirror=True)
    return q


def render(quads, yaw, pitch=12, scale=8, size=(30, 40)):
    ya, pa = math.radians(yaw), math.radians(pitch)
    light = (-0.35, 0.75, 0.55)
    ln = math.sqrt(sum(c * c for c in light))
    light = tuple(c / ln for c in light)

    def rot(p):
        x, y, z = p
        x, z = x * math.cos(ya) + z * math.sin(ya), -x * math.sin(ya) + z * math.cos(ya)
        y, z = y * math.cos(pa) - z * math.sin(pa), z * math.cos(pa) + y * math.sin(pa)
        return x, y, z

    im = Image.new("RGBA", (size[0] * scale, size[1] * scale), (0, 0, 0, 0))
    dr = ImageDraw.Draw(im)
    items = []
    for corners, c, n in quads:
        rc = [rot(p) for p in corners]
        rn = rot(n)
        depth = sum(p[2] for p in rc) / 4
        k = 0.55 + 0.45 * max(0.0, rn[0] * light[0] + rn[1] * light[1] + rn[2] * light[2])
        pts = [((p[0] + size[0] / 2) * scale, (size[1] - 3 - p[1]) * scale) for p in rc]
        items.append((depth, pts, shade(c, k)))
    for depth, pts, c in sorted(items, key=lambda t: t[0]):
        dr.polygon(pts, fill=c, outline=c)
    return im


OUTFITS = [   # the raider's four outfits (arena-foes.json), each on a man of one of Jihlava's raider kinds
    ("cellar_1", ["Raider Armor"]),
    ("d1_2", ["Raider Armor", "Hard hat"]),
    ("pond_1", ["Leather Jacket", "Work trousers with knee pads"]),
    ("bands_3", ["Leather Armor"]),
]


def preview(layers, pieces, path, outfits=OUTFITS):
    """Each outfit from four sides (the front, the front and his right, the back and his left, the back); the pieces' pictures
    under them, x6."""
    views = (0, 35, 215, 180)
    rows = []
    for man, sets in outfits:
        skin = Image.open(os.path.join(ASSETS, "textures", "entity", "people", man + ".png")).convert("RGBA")
        worn = {}
        for s in sets:
            for slot in pieces[s]:
                worn[slot] = layers[s]
        q = model_quads(skin, None, None, worn)
        rows.append((man + ": " + " + ".join(sets), [render(q, y) for y in views]))
    w = max(len(r[1]) for r in rows) * rows[0][1][0].width
    icons = [(s, slot, im) for s in pieces for slot, im in pieces[s].items()]
    ih = 16 * 6 + 30
    sheet = Image.new("RGBA", (max(w, len(icons) * 110) + 20, sum(r[1][0].height + 24 for r in rows) + ih + 20), (60, 64, 70, 255))
    d = ImageDraw.Draw(sheet)
    y = 10
    for title, ims in rows:
        d.text((10, y), title, fill=(230, 230, 230, 255))
        for i, im in enumerate(ims):
            sheet.alpha_composite(im, (10 + i * im.width, y + 16))
        y += ims[0].height + 24
    for i, (s, slot, im) in enumerate(icons):
        sheet.alpha_composite(im.resize((96, 96), Image.NEAREST), (10 + i * 110, y))
        d.text((10 + i * 110, y + 100), (s[:14] + " " + slot.lower()), fill=(230, 230, 230, 255))
    sheet.save(path)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--preview", default="")
    ap.add_argument("--only", default="")
    a = ap.parse_args()
    armour = {r["name"]: r for r in json.load(io.open(os.path.join(ROOT, "src", "main", "resources", "data", "armour.json"),
                                                         encoding="utf-8"))["rows"]}
    icons_path = os.path.join(ROOT, "pack", "icons.json")
    icons = json.load(io.open(icons_path, encoding="utf-8"))
    vanilla = {"Head": "{m}_helmet", "Chest": "{m}_chestplate", "Legs": "{m}_leggings", "Feet": "{m}_boots"}
    layers, pieces = {}, {}
    for name, (painter, _) in SETS.items():
        s = slug(name)
        if a.only and s not in a.only.split(","):
            continue
        assert name in armour, name
        top, legs = Layer(s + "/top"), Layer(s + "/legs")
        painter(top, legs)
        layers[name] = (top.im, legs.im)
        has = armour[name]["pieces"]
        eq = {}
        if any(p in has for p in ("Head", "Chest", "Feet")):
            eq["humanoid"] = [{"texture": "falloutak:" + s}]
            p = os.path.join(ASSETS, "textures", "entity", "equipment", "humanoid", s + ".png")
            os.makedirs(os.path.dirname(p), exist_ok=True)
            top.im.save(p)
        if "Legs" in has:
            eq["humanoid_leggings"] = [{"texture": "falloutak:" + s}]
            p = os.path.join(ASSETS, "textures", "entity", "equipment", "humanoid_leggings", s + ".png")
            os.makedirs(os.path.dirname(p), exist_ok=True)
            legs.im.save(p)
        os.makedirs(os.path.join(ASSETS, "equipment"), exist_ok=True)
        io.open(os.path.join(ASSETS, "equipment", s + ".json"), "w", encoding="utf-8", newline="\n").write(
            json.dumps({"layers": eq}, indent=2) + "\n")
        pieces[name] = {}
        m = {"leather": "leather", "golden": "golden", "iron": "iron", "chainmail": "chainmail", "diamond": "diamond",
             "netherite": "netherite"}[armour[name]["material"]]
        for slot in has:
            im = icon(name, slot, s + "/" + slot)
            pieces[name][slot] = im
            ps = s + "_" + slug(slot)
            im.save(os.path.join(ASSETS, "textures", "item", ps + ".png"))
            row = {"slug": ps, "items": [vanilla[slot].format(m=m)], "thing": name + " (" + slot.lower() + "), painted by tools/paint_armour.py"}
            icons["icons"] = [r for r in icons["icons"] if r["slug"] != ps] + [row]
    head = {k: v for k, v in icons.items() if k != "icons"}   # the file's own layout: one row a line
    text = "{\n" + "".join(" %s: %s,\n" % (json.dumps(k), json.dumps(v, ensure_ascii=False)) for k, v in head.items())
    text += ' "icons": [\n' + ",\n".join("  " + json.dumps(r, ensure_ascii=False) for r in icons["icons"]) + "\n ]\n}\n"
    io.open(icons_path, "w", encoding="utf-8", newline="\n").write(text)
    if a.preview:
        preview(layers, pieces, a.preview, [o for o in OUTFITS if all(s in layers for s in o[1])])
    print("painted:", ", ".join(layers))


if __name__ == "__main__":
    main()
