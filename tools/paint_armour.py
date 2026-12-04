"""Paint our own drawings of the armour pieces (TODO 93; Marek 11-30: *"add more armors to make them look more like specific kind"*, round
Jihlava first, then the shelter's Tier I-II): each set's two worn layers (Minecraft's equipment asset: `humanoid` = the helmet, the
chest and the boots, `humanoid_leggings` = the trousers; 64 x 32, the armour model's box UV), its equipment definition, and a 16 x 16
inventory picture of each piece, all painted by script, our own work (no Mojang texture is copied):

    pack/assets/falloutak/equipment/<set>.json
    pack/assets/falloutak/textures/entity/equipment/humanoid[_leggings]/<set>.png
    pack/assets/falloutak/textures/item/<set>_<slot>.png      (+ its row in pack/icons.json)

    python tools/paint_armour.py [--preview <path prefix>] [--only raider_armor,hard_hat]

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

# THE JOINTS (Marek 12-01: *"kneepads - please check if the kneepad is on the knee joint"*, then *"In MC, the knee exists as a
# joint, so it is important for it to be at the actual MC joint."*): Minecraft's, not the human body's (the anatomy put the knee half
# a pixel high). The joint is the middle of each 12 px limb: the knee y 6, the elbow y 18, the boundary between rows 5 and 6 on
# every layer (each box is blown up evenly). A piece over a joint takes the four rows round it, 4-7, centred on it exactly; a pad's
# straps go round above and below it (rows 4 and 7).
KNEE = (4, 5, 6, 7)    # the trousers' layer's leg rows round the knee
ELBOW = (4, 5, 6, 7)   # the outer layer's arm rows round the elbow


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


SIGN_RED, SIGN_WHITE, SIGN_BLUE, INK = hexc("A82222"), hexc("D2D0C6"), hexc("2A4A8A"), hexc("1E1E1E")


def road_sign(L, part, side, x0, y0, w, h, kind="warning"):
    """A piece cut from a road sign (`05b` §6: the raider, vandal, reaver and banding sets are made from road signs, tyres and
    motocross gear), riveted at its corners: a warning sign's red rim and white field, or a blue sign with a white stripe; dirty,
    scratched to the metal."""
    for y in range(h):
        for x in range(w):
            if kind == "warning":
                c = SIGN_RED if x == 0 or y == 0 else SIGN_WHITE
                if (x, y) == (w // 2, h // 2):
                    c = INK
            else:
                c = SIGN_WHITE if y == h // 2 else SIGN_BLUE
            if L.r.random() < 0.12:
                c = STEEL
            L.px(part, side, x0 + x, y0 + y, c, 0.06)
    for x, y in ((0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)):
        L.px(part, side, x0 + x, y0 + y, RIVET, 0.03)


MX_WHITE, MX_ORANGE = hexc("CFCBC0"), hexc("D2641E")


def mx_knee(L, part, rows, colour=MX_ORANGE):
    """A motocross knee guard: a cup of scuffed plastic, its maker's colour in a band, a hinge on the outer side, a strap round."""
    a, c = rows[0], rows[-1]
    for y in rows:
        for x in range(4):
            L.px(part, "front", x, y, colour if y not in (a, c) and 0 < x < 3 else MX_WHITE, 0.05)
    for y in rows[1:-1]:
        L.px(part, "right", 3, y, STEEL, 0.03)
    for side in ("left", "back"):   # the straps above and below the knee
        L.ring(part, a, hexc("1E1A16"), sides=(side,))
        L.ring(part, c, hexc("1E1A16"), sides=(side,))
    L.speckle(part, hexc("8A8478"), 0.15, sides=("front",), rows=range(a, c + 1))


def raider_armor(top, legs):
    """Raider Armor (Fallout Tactics; Tier I; `05b` §6: wasteland-made from road signs, tyres and motocross gear): a vest of old
    dark-red leather, a piece of a warning sign riveted on the chest, a strap across it, pads cut from a tyre on the shoulders, strips
    wound round the forearms; leather chaps with a motocross knee guard."""
    red, dark, strap = hexc("7A2A1E"), hexc("4E1A12"), hexc("2A1A12")
    # the vest
    L = top
    L.fill("body", red, noise=0.09)
    L.speckle("body", dark, 0.12)
    road_sign(L, "body", "front", 3, 2, 4, 4)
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
    mx_knee(L, "leg", KNEE)
    for y in range(2, 10, 3):   # laced down the outer side
        L.px("leg", "right", 3, y, strap)


def hard_hat(top, legs):
    """Hard hat (Tier I): a builder's helmet, its yellow faded to ochre, scratched, dented and dirty, the rib along the top, a brim
    round its foot. Marek 12-01: it covered the eyes, then *"this is far too flat. Please, add one more pixel bellow (so that it is
    in line with the pond worker blue hat) and increase hight up a bit so that it seems round"*: the dome on the helmet's box down to
    its row 2 (y 29.25, the Pond men's knit cap ends at 29.1; the eyes are row 3), lit bright at the crown and darker down and round
    its corners, the brim on the hat's box row 2 sticking out at its foot. (A narrower crown cannot be built: every armour box is the
    head's box blown up.)"""
    ochre, grime, scratch, rib = hexc("CC9A2C"), hexc("8A6A2C"), hexc("E6C870"), hexc("E0B448")
    L = top
    for y in range(8):   # the crown: lit in the middle, its edges falling away
        for x in range(8):
            edge = min(x, 7 - x, y, 7 - y)
            L.px("head", "top", x, y, shade(ochre, (0.84, 0.94, 1.0, 1.06)[edge]), 0.03)
    for side in ("right", "front", "left", "back"):   # the dome's sides: brighter high, darker low, darker round the corners
        for y in range(3):
            for x in range(8):
                L.px("head", side, x, y, shade(ochre, (1.06, 0.97, 0.88)[y] * (0.9 if x in (0, 7) else 1.0)), 0.03)
    for y in range(8):   # the rib from the brow to the nape
        L.px("head", "top", 3, y, rib, 0.02)
        L.px("head", "top", 4, y, rib, 0.02)
    for side in ("front", "back"):
        for y in (0, 1):
            L.px("head", side, 3, y, rib, 0.02)
            L.px("head", side, 4, y, rib, 0.02)
    L.speckle("head", grime, 0.06)
    L.speckle("head", scratch, 0.04, rows=range(0, 3))
    L.px("head", "front", 1, 1, shade(ochre, 0.72))   # a dent and a scrape
    L.px("head", "front", 6, 0, scratch)
    L.px("head", "right", 2, 1, shade(ochre, 0.75))
    L.ring("hat", 2, shade(ochre, 0.78), noise=0.04)   # the brim
    L.speckle("hat", grime, 0.12, sides=("right", "front", "left", "back"), rows=range(2, 3))


def leather_jacket(top, legs):
    """Leather Jacket (Fallout 1-2; Tier I; `05b` §6: the jackets are motorbike jackets with CE pads): an old brown leather motorbike
    jacket zipped up askew, a snapped collar, a belt at the waist; the CE pads' pockets at the shoulders, the elbows and down the
    back, their stitching showing; the elbows rubbed pale."""
    brown, dark, worn, zipc = hexc("4A2E1E"), hexc("2E1C12"), hexc("6E4A32"), hexc("B4B4AC")
    pad, stitch = hexc("5A3A26"), hexc("261810")
    L = top
    L.fill("body", brown, noise=0.08)
    L.speckle("body", worn, 0.06)
    zip_path = [(6, 0), (6, 1), (5, 2), (5, 3), (4, 4)] + [(4, y) for y in range(5, 11)]   # askew from his left collar, then down
    for x, y in zip_path:
        L.px("body", "front", x, y, zipc, 0.04)
        L.px("body", "front", x - 1, y, dark, 0.04)   # the flap's shadow
    for x in (0, 1, 7):   # the collar, a snap on each tip
        L.px("body", "front", x, 0, worn, 0.04)
    L.px("body", "front", 1, 1, zipc, 0.02)
    L.px("body", "front", 7, 1, zipc, 0.02)
    L.px("body", "front", 1, 3, zipc, 0.02)   # a zipped chest pocket
    L.px("body", "front", 2, 3, dark)
    L.ring("body", 10, dark)   # the belt, its buckle
    L.px("body", "front", 1, 10, zipc, 0.02)
    L.ring("body", 11, brown)
    for y in range(1, 10):   # the back protector's pocket: a stitched panel
        for x in range(2, 6):
            L.px("body", "back", x, y, stitch if y in (1, 9) or x in (2, 5) else pad, 0.04)
    for x in range(2, 6):
        L.px("body", "top", x, 0, dark)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", brown, sides=("right", "front", "left", "back", "top"), rows=range(0, 11), noise=0.08)
    L.speckle("arm", worn, 0.05, rows=range(0, 11))
    for y in range(0, 4):   # the shoulder pads' pockets
        for x in range(4):
            L.px("arm", "right", x, y, stitch if y in (0, 3) or x in (0, 3) else pad, 0.04)
    for side in ("right", "back"):   # the elbow pads', rubbed pale
        for y in ELBOW:
            for x in range(4):
                L.px("arm", side, x, y, stitch if y in (ELBOW[0], ELBOW[-1]) or x in (0, 3) else worn, 0.05)
    L.ring("arm", 10, dark)
    L.px("arm", "left", 1, 9, zipc, 0.02)   # the cuff's zip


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
    for y in KNEE:   # the knee pads
        for x in range(4):
            L.px("leg", "front", x, y, hexc("3A3A3E") if y in (KNEE[0], KNEE[-1]) else pad, 0.05)
    for side in ("right", "left", "back"):
        L.ring("leg", KNEE[0], belt, sides=(side,))
        L.ring("leg", KNEE[-1], belt, sides=(side,))
    L.ring("leg", 11, dark)


def leather_armor(top, legs):
    """Leather Armor (Fallout 1-2; Tier I R2; `05b` §6: leather armour = hunting and work gear): a heavy leather hunting jacket, a
    suede patch on the shooting shoulder, a band of cartridge loops across the chest, bellows pockets, a game pouch on the back,
    suede elbows; leather work trousers with suede knee patches and a knife's sheath on the belt."""
    hide, suede, dark, brass, lace = hexc("7A5230"), hexc("8E6A48"), hexc("4A301C"), hexc("B08A3A"), hexc("2A1C10")
    L = top
    L.fill("body", hide, noise=0.07)
    for y in range(12):   # the placket and its buttons
        L.px("body", "front", 4, y, shade(hide, 0.85), 0.04)
    for y in (2, 5, 8):
        L.px("body", "front", 4, y, lace)
    for y in range(0, 4):   # the shooting patch on his right shoulder
        for x in range(0, 3):
            L.px("body", "front", x, y, suede, 0.05)
    for x in range(5, 8):   # the cartridge loops
        L.px("body", "front", x, 3, brass if x % 2 else dark, 0.04)
        L.px("body", "front", x, 4, dark, 0.04)
    for x0 in (0, 5):   # the bellows pockets
        for x in range(x0, x0 + 3):
            L.px("body", "front", x, 7, dark, 0.04)
            for y in (8, 9):
                L.px("body", "front", x, y, suede, 0.05)
        L.px("body", "front", x0 + 1, 7, brass, 0.03)
    L.ring("body", 11, dark)
    for y in range(6, 11):   # the game pouch on the back, its flap
        for x in range(8):
            L.px("body", "back", x, y, dark if y == 6 else suede, 0.05)
    for y in (1, 2):   # the yoke
        for x in range(8):
            L.px("body", "back", x, y, shade(hide, 0.9), 0.04)
    for x in range(2, 6):
        L.px("body", "top", x, 0, dark)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", hide, sides=("right", "front", "left", "back", "top"), rows=range(0, 11), noise=0.07)
    for side in ("right", "back"):   # suede elbows
        for y in ELBOW[1:3]:
            for x in (1, 2):
                L.px("arm", side, x, y, suede, 0.05)
    L.ring("arm", 10, dark)
    L = legs
    trousers = hexc("5E3E24")
    L.ring("body", 8, lace)
    L.px("body", "front", 3, 8, brass, 0.03)
    for y in range(9, 12):
        L.ring("body", y, trousers, noise=0.07)
    for y in range(8, 12):   # the knife's sheath on his right hip, its handle
        L.px("body", "right", 2, y, dark if y > 8 else hexc("2A2622"), 0.04)
    L.fill("leg", trousers, sides=("right", "front", "left", "back", "top"), noise=0.07)
    for y in KNEE:   # suede knee patches
        for x in range(4):
            L.px("leg", "front", x, y, suede, 0.05)
    for y in range(2, 5):   # the thigh pocket
        L.px("leg", "right", 1, y, dark, 0.04)
        L.px("leg", "right", 2, y, dark, 0.04)
    L.ring("leg", 11, dark)


def weave(L, part, c, rows=None, sides=SIDES):
    """Coarse wool: the threads' columns a shade apart."""
    for side in sides:
        w, h = faces(part)[side][2:]
        for y in range(h):
            if rows is not None and side not in ("top", "bottom") and y not in rows:
                continue
            for x in range(w):
                L.px(part, side, x, y, shade(c, 0.92 if x % 2 else 1.0), 0.08)


def robes(top, legs):
    """Robes (Fallout 1-2; Tier I): a long robe of coarse brown wool, the hood down on the back, a hemp cord for a belt, wide
    sleeves to the wrist; its skirt to the ankles."""
    wool, dark, cord = hexc("6B3A2A"), hexc("4A2618"), hexc("A8946A")
    L = top
    weave(L, "body", wool)
    for x in range(8):   # the hood, down on the back: its folds and its dark inside
        L.px("body", "back", x, 0, dark, 0.04)
        L.px("body", "back", x, 3, dark, 0.04)
        for y in (1, 2):
            L.px("body", "back", x, y, shade(dark, 0.8) if 1 < x < 6 else wool, 0.05)
    for x in range(8):
        L.px("body", "top", x, 3, dark, 0.04)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.ring("body", 8, cord, noise=0.06)   # the cord, its knot and ends
    L.px("body", "front", 3, 8, shade(cord, 0.75))
    L.px("body", "front", 3, 9, cord, 0.06)
    L.px("body", "front", 3, 10, cord, 0.06)
    weave(L, "arm", wool, rows=range(0, 11), sides=("right", "front", "left", "back", "top"))
    for y in (9, 10):   # the wide cuffs
        L.ring("arm", y, dark, noise=0.06)
    L = legs
    for y in range(8, 12):
        L.ring("body", y, wool, noise=0.08)
    weave(L, "leg", wool, sides=("right", "front", "back", "top"))
    weave(L, "leg", shade(wool, 0.82), sides=("left",))   # the inner side in the robe's shadow
    L.ring("leg", 11, dark)


def gambeson(top, legs):
    """Gambeson (ours; Tier I; `05b` §6: the improvised full armours): a thick jacket of old linen and blankets, quilted in wide
    vertical channels, a stand-up collar, closed with toggles, a patch of grey army blanket on one shoulder, a cord round the waist;
    padded trousers to match. Redrawn 12-01: the first, quilted every second pixel both ways, *"looks wierd, like a bee nest made
    clothes"* (Marek): wide channels, soft seams, one direction."""
    linen, seam, toggle, dirt, blanket = hexc("C2AE86"), hexc("A8946E"), hexc("5A4632"), hexc("8A7A58"), hexc("7E7A70")
    L = top
    L.fill("body", linen, noise=0.05)
    for side in ("front", "back"):   # the channels, every third pixel, soft
        for x in (2, 5):
            for y in range(1, 11):
                L.px("body", side, x, y, seam, 0.03)
    for y in (2, 5, 8):   # the toggles
        L.px("body", "front", 3, y, toggle)
        L.px("body", "front", 4, y, toggle)
    for x in range(8):
        L.px("body", "front", x, 0, shade(linen, 0.9), 0.03)   # the collar
    L.ring("body", 0, shade(linen, 0.9))
    L.ring("body", 9, shade(toggle, 1.2))   # the cord
    L.speckle("body", dirt, 0.06)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", linen, sides=("right", "front", "left", "back", "top"), rows=range(0, 11), noise=0.05)
    for y in range(0, 11):
        L.px("arm", "right", 2, y, seam, 0.03)
        L.px("arm", "back", 2, y, seam, 0.03)
    for y in range(0, 3):   # the blanket's patch on his right shoulder
        for x in range(4):
            L.px("arm", "right", x, y, blanket, 0.06)
    L.px("arm", "right", 0, 1, shade(blanket, 0.7))
    L.ring("arm", 10, seam)
    L.speckle("arm", dirt, 0.05, rows=range(0, 11))
    L = legs
    L.ring("body", 8, shade(toggle, 1.2))
    for y in range(9, 12):
        L.ring("body", y, linen, noise=0.05)
    L.fill("leg", linen, sides=("right", "front", "left", "back", "top"), noise=0.05)
    for y in range(12):
        L.px("leg", "front", 2, y, seam, 0.03)
        L.px("leg", "right", 0, y, seam, 0.03)
    for y in KNEE:   # the knees padded twice
        for x in range(4):
            L.px("leg", "front", x, y, shade(linen, 0.94), 0.04)
    L.ring("leg", 11, seam)
    L.speckle("leg", dirt, 0.07)


def motorbike_helmet(top, legs):
    """Motorbike helmet (ours; Tier II): a black full-face helmet, scuffed, a faded stripe over the top, the visor raised so the
    eyes are free (Marek 12-01, on the hard hat: *"it covers the eyes - they could not see with it"*), the chin bar with its vent."""
    shell, gloss, visor, vent, stripe = hexc("202020"), hexc("4A4A4E"), hexc("3A3A46"), hexc("6A6A6A"), hexc("B8B4AA")
    L = top
    L.fill("head", shell, sides=("top", "right", "left", "back"), noise=0.05)
    for y in range(8):   # the stripe, front to back
        L.px("head", "top", 3, y, stripe, 0.05)
        L.px("head", "top", 4, y, stripe, 0.05)
    for y in range(0, 5):
        L.px("head", "back", 3, y, stripe, 0.05)
        L.px("head", "back", 4, y, stripe, 0.05)
    L.px("head", "top", 1, 2, gloss)
    L.px("head", "top", 2, 1, gloss)
    L.px("head", "back", 1, 6, hexc("C83A2A"))   # a sticker
    L.px("head", "right", 5, 1, vent)   # the visor's pivots
    L.px("head", "left", 2, 1, vent)
    L.speckle("head", hexc("5A5A5A"), 0.05, sides=("top", "right", "left", "back"))
    for x in range(8):
        L.px("head", "front", x, 0, shell, 0.05)
        L.px("head", "front", x, 1, visor, 0.04)   # the visor, raised
        for y in (5, 6, 7):   # the chin bar
            L.px("head", "front", x, y, shell, 0.05)
    L.px("head", "front", 2, 1, gloss)
    for y in (2, 3, 4):   # the eye port's edges
        L.px("head", "front", 0, y, shell)
        L.px("head", "front", 7, y, shell)
    L.px("head", "front", 3, 6, vent)
    L.px("head", "front", 4, 6, vent)


def vandal_armor(top, legs):
    """Vandal Armor (Fallout Tactics; Tier II; `05b` §6: road signs, tyres and motocross gear): a motocross chest protector of faded
    red plastic strapped over a dark leather jacket, its shoulder cups painted in a road barrier's red and white stripes, a piece of
    a blue road sign riveted over the belly, tyre strips round the forearms; leather trousers with motocross knee braces and tyre
    shin guards."""
    leather, dark, plastic, strap = hexc("5E2418"), hexc("3A160E"), hexc("8E3A2E"), hexc("1E1A16")
    L = top
    L.fill("body", leather, noise=0.08)
    for side in ("front", "back"):   # the chest and back plates: two moulded halves, a ridge between them
        for y in range(1, 7 if side == "front" else 8):
            for x in range(1, 7):
                c = shade(plastic, 1.12) if y == 1 else (shade(plastic, 0.78) if x in (3, 4) and y > 1 else plastic)
                L.px("body", side, x, y, c, 0.06)
    L.speckle("body", hexc("B8B0A4"), 0.07, sides=("front", "back"), rows=range(1, 8))   # scratched to the white
    L.speckle("body", hexc("3A2A22"), 0.08, sides=("front", "back"), rows=range(1, 8))   # dirt
    road_sign(L, "body", "front", 1, 7, 6, 3, kind="info")
    tyre(L, "body", ("back",), range(9, 11))
    for side in ("right", "left"):   # the plates' straps
        for y in (3, 7):
            L.ring("body", y, strap, sides=(side,))
    L.fill("body", plastic, sides=("top",), noise=0.06)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    for side in ("front", "left", "back", "top"):   # the shoulder cups
        L.fill("arm", plastic, sides=(side,), rows=range(0, 4), noise=0.06)
    for y in range(4):   # a road barrier's stripes on the cups' outer side
        for x in range(4):
            L.px("arm", "right", x, y, SIGN_RED if (x + y) % 4 < 2 else SIGN_WHITE, 0.05)
    L.fill("arm", leather, sides=("right", "front", "left", "back"), rows=range(4, 7), noise=0.08)
    tyre(L, "arm", ("right", "front", "left", "back"), range(7, 11))
    L = legs
    L.ring("body", 8, strap)
    L.px("body", "front", 3, 8, STEEL, 0.03)
    for y in range(9, 12):
        L.ring("body", y, dark, noise=0.08)
    L.fill("leg", dark, sides=("right", "front", "left", "back", "top"), noise=0.08)
    mx_knee(L, "leg", KNEE, colour=SIGN_RED)
    tyre(L, "leg", ("front", "right"), range(8, 11))


def forged_helmet(top, legs):
    """Forged helmet (ours; Tier II; `05b` §6: the improvised full armours): a steel cap hammered out at a forge, a comb along the
    top, a riveted brow band, cheek plates and a nasal bar, a leather guard over the neck; the eyes and the mouth free."""
    steel, light, darkst, band, leather = hexc("86867E"), hexc("A8A8A0"), hexc("5A5A54"), hexc("6E6E68"), hexc("4A3420")
    L = top
    L.fill("head", steel, sides=("top",), noise=0.05)
    for y in range(8):   # the comb
        L.px("head", "top", 3, y, light, 0.03)
        L.px("head", "top", 4, y, shade(light, 0.9), 0.03)
    for side in ("front", "right", "left", "back"):
        L.fill("head", steel, sides=(side,), rows=range(0, 1), noise=0.05)
        L.ring("head", 1, band, sides=(side,))
    for side in ("front", "back", "right", "left"):   # the band's rivets
        for x in (1, 4, 6):
            L.px("head", side, x, 1, RIVET, 0.03)
    for y in range(2, 5):   # the nasal
        L.px("head", "front", 3, y, light, 0.03)
        L.px("head", "front", 4, y, steel, 0.03)
    for y in range(2, 6):   # the cheek plates (front half of each side), the neck guard behind them and at the back
        for x in range(8):
            L.px("head", "right", x, y, steel if x >= 4 else leather, 0.05)
            L.px("head", "left", x, y, steel if x < 4 else leather, 0.05)
            L.px("head", "back", x, y, leather if y != 4 else shade(leather, 0.8), 0.05)
    L.px("head", "right", 5, 2, RIVET, 0.02)
    L.px("head", "left", 2, 2, RIVET, 0.02)
    L.speckle("head", light, 0.08, sides=("top", "front", "right", "left", "back"), rows=range(0, 2))   # the hammer's marks
    L.speckle("head", darkst, 0.08, sides=("top", "front", "right", "left", "back"), rows=range(0, 2))


def car_plate(L, part, side, x0, y0, w, h, paint, rivets=True, rivet=None, wear=1.0):
    """A plate cut from an old car (`05b` §6: metal armour = riveted car-body plate): its paint faded and chipped to the steel,
    rusting at the chips (less where it was painted over: `wear`), rivets along its top and bottom edges."""
    rivet = rivet or RIVET
    for y in range(h):
        for x in range(w):
            r, edge = L.r.random(), x in (0, w - 1) or y in (0, h - 1)
            c = STEEL if r < (0.14 if edge else 0.05) * wear else (RUST if r < (0.2 if edge else 0.07) * wear else paint)
            L.px(part, side, x0 + x, y0 + y, c, 0.05)
    if rivets and w >= 6:   # a big plate riveted along its edges, a small one by a single rivet
        for x in range(1, w, 3):
            L.px(part, side, x0 + x, y0, rivet, 0.03)
            L.px(part, side, x0 + x, y0 + h - 1, rivet, 0.03)
    elif rivets:
        L.px(part, side, x0 + 1, y0 + 1, rivet, 0.03)


def metal_armor(top, legs):
    """Metal Armor (Fallout 1-2; Tier II; `05b` §6: metal armour = riveted car-body plate): plates cut from old cars, their paint
    faded and chipped, riveted over a padded jacket: a car door's panel on the back (its handle still on), a piece of a number
    plate on the belly; plate shoulders and forearms; a helmet riveted from a car's roof, the eyes free; plate thighs, knee cops and
    shins."""
    pad, strap = hexc("3A3A34"), hexc("1E1A16")
    blue, red, white, green = hexc("5A6C84"), hexc("7A4A40"), hexc("B4B2A8"), hexc("5A6848")   # faded by the sun
    L = top
    L.fill("body", pad, noise=0.06)
    car_plate(L, "body", "front", 0, 0, 8, 6, blue)
    car_plate(L, "body", "front", 0, 6, 8, 5, red)
    L.px("body", "front", 1, 8, SIGN_BLUE, 0.02)   # the number plate's strip and its letters
    for x in range(2, 6):   # one letter: two read as a pair of eyes
        L.px("body", "front", x, 8, INK if x == 4 else white, 0.03)
    car_plate(L, "body", "back", 0, 0, 8, 11, red)
    L.px("body", "back", 5, 3, hexc("B8B8B0"), 0.02)   # the door's handle
    L.px("body", "back", 6, 3, hexc("B8B8B0"), 0.02)
    L.px("body", "back", 5, 4, INK)
    L.px("body", "back", 6, 4, INK)
    for side in ("right", "left"):
        for y in (3, 8):
            L.ring("body", y, strap, sides=(side,))
    car_plate(L, "body", "top", 0, 0, 8, 4, blue, rivets=False)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    for side in ("right", "front", "left", "back"):
        car_plate(L, "arm", side, 0, 0, 4, 4, green)
        car_plate(L, "arm", side, 0, 7, 4, 4, blue)
    car_plate(L, "arm", "top", 0, 0, 4, 4, green, rivets=False)
    L.fill("arm", pad, sides=("right", "front", "left", "back"), rows=range(4, 7))
    # the helmet: a car's roof, white, riveted; it ends above the brows, the ears and the neck guarded
    car_plate(L, "head", "top", 0, 0, 8, 8, white, rivets=False)
    for side in ("front", "right", "left", "back"):
        car_plate(L, "head", side, 0, 0, 8, 2, white)
    for y in range(2, 5):
        for x in range(4):
            L.px("head", "right", x, y, STEEL, 0.06)
            L.px("head", "left", 7 - x, y, STEEL, 0.06)
        for x in range(8):
            L.px("head", "back", x, y, STEEL, 0.06)
    L = legs
    for y in range(8, 12):
        L.ring("body", y, pad, noise=0.06)
    car_plate(L, "body", "front", 0, 9, 8, 3, STEEL)
    L.fill("leg", pad, sides=("right", "front", "left", "back", "top"), noise=0.06)
    for side in ("front", "right"):
        car_plate(L, "leg", side, 0, 0, 4, KNEE[0], blue)
        car_plate(L, "leg", side, 0, KNEE[-1] + 1, 4, 11 - KNEE[-1], red)
    for y in KNEE:   # the knee cops
        for x in range(4):
            L.px("leg", "front", x, y, STEEL if y < KNEE[-1] else shade(STEEL, 0.8), 0.05)
    L.px("leg", "front", 1, KNEE[1], RIVET, 0.02)
    for side in ("left", "back"):
        for y in (2, 9):
            L.ring("leg", y, strap, sides=(side,))


def hide_armour(top, legs):
    """Hide armour (Fallout Tactics' Brahmin Armor, renamed by Marek 12-01: *"no brahmins in Czechia"*; Tier I R2): an armour of
    cattle hide made after the war, hardened and moulded: a cuirass, bands
    over the belly, layered shoulders, laced bracers; hide trousers with hard thigh plates and knee cops. The first drawing of the
    Leather Armor, before `05b` §6 made that one hunting gear (Marek 12-01: *"the previous armors were not too bad - since there will
    be improvised armors created after the war, they could be used as well"*), in the hide's own colour."""
    hide, hard, dark, lace = hexc("8C6A4A"), hexc("A8845E"), hexc("5A4028"), hexc("3A2A18")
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
    for y in range(1, 11, 2):   # laced at the sides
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
    for y in range(4):   # the shoulders: lames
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
    for y in range(1, KNEE[0]):   # the thigh plates
        for x in range(4):
            L.px("leg", "front", x, y, hard, 0.05)
        L.px("leg", "right", 2, y, hard, 0.05)
        L.px("leg", "right", 3, y, hard, 0.05)
    for y in KNEE:   # the knee cops
        for x in range(4):
            L.px("leg", "front", x, y, dark if y == KNEE[-1] or x in (0, 3) else hide, 0.05)
    L.px("leg", "front", 1, KNEE[0] - 1, RIVET, 0.02)
    L.ring("leg", 11, dark)


CAMO = (hexc("6E7A4E"), hexc("4A5A32"), hexc("6A5236"), hexc("2A2A22"))   # a woodland pattern: light green, dark green, brown, black


def camo(L, part, sides=SIDES, rows=None):
    """A woodland camouflage: blotches of two to three pixels over the light green."""
    base, *spots = CAMO
    for side in sides:
        w, h = faces(part)[side][2:]
        cells = {}
        for y in range(h):
            for x in range(w):
                if (x, y) in cells:
                    continue
                c = base if L.r.random() < 0.45 else L.r.choice(spots)
                for dx, dy in ((0, 0), (1, 0), (0, 1)) if L.r.random() < 0.6 else ((0, 0),):
                    cells[(x + dx, y + dy)] = c
        for (x, y), c in cells.items():
            if x < w and y < h and (rows is None or side in ("top", "bottom") or y in rows):
                L.px(part, side, x, y, c, 0.05)


def helmet_strap(L, strap):
    """A chin strap: down both cheeks, under the chin (the face's eyes and mouth free)."""
    for y in range(3, 8):
        L.px("head", "right", 6, y, strap)
        L.px("head", "left", 1, y, strap)
    for x in range(2, 6):
        L.px("head", "front", x, 7, strap)


def army_helmet(L, cover):
    """Today's army helmet: the dome down to above the brows, side rails, a mount for night sights at the front, a chin strap."""
    rail, mount, strap = hexc("2E3024"), hexc("1E1E1C"), hexc("3A3A2E")
    if cover:
        camo(L, "head", sides=("top", "right", "front", "left", "back"), rows=range(0, 3))
        for y in range(8):
            for x in range(8):
                if x in (0, 7) or y in (0, 7):
                    L.px("head", "top", x, y, shade(L.get("head", "top", x, y), 0.88), 0.02)
    else:
        olive = hexc("4E5A3A")
        L.fill("head", olive, sides=("top",), noise=0.06)
        L.fill("head", olive, sides=("right", "front", "left", "back"), rows=range(0, 3), noise=0.06)
        L.speckle("head", hexc("7A7E66"), 0.06, rows=range(0, 3))   # the paint scuffed
    for x in range(2, 7):   # the rails
        L.px("head", "right", x, 1, rail)
        L.px("head", "left", 7 - x, 1, rail)
    L.px("head", "front", 3, 0, mount)
    L.px("head", "front", 4, 0, mount)
    L.px("head", "front", 3, 1, mount)
    L.px("head", "front", 4, 1, mount)
    helmet_strap(L, strap)


def combat_armor(top, legs):
    """Combat Armor (Fallout 1-2; Tier III; `05b` §6: today's army plate carrier and helmet): an olive plate carrier over the
    camouflage shirt, its webbing in rows, three magazine pouches in front, a hydration pack behind, the cummerbund round the sides,
    a Czech flag on each sleeve; the helmet under a camouflage cover; camouflage trousers with knee pads, a groin protector and a
    battle belt."""
    olive, web, pouch = hexc("575C3C"), hexc("3E422A"), hexc("626844")
    flag_w, flag_r = hexc("D8D8D0"), hexc("B02828")
    L = top
    camo(L, "body")   # the combat shirt under the carrier (the piece covers the torso)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    for side in ("front", "back"):   # the carrier's plates
        for y in range(1, 10):
            for x in range(1, 7):
                L.px("body", side, x, y, olive, 0.05)
        for y in (3, 5):   # the webbing
            for x in range(1, 7):
                L.px("body", side, x, y, web if x % 2 else olive, 0.04)
    for x0 in (1, 3, 5):   # the magazine pouches
        for y in range(6, 10):
            for x in (x0, x0 + 1):
                L.px("body", "front", x, y, web if y == 6 else pouch, 0.05)
    for y in range(2, 8):   # the hydration pack
        for x in range(2, 6):
            L.px("body", "back", x, y, web if y in (2, 7) else pouch, 0.05)
    for y in range(0, 2):   # the shoulder straps
        for x in (1, 6):
            L.px("body", "front", x, y, web)
            L.px("body", "back", x, y, web)
    for x in (1, 6):
        for y in range(4):
            L.px("body", "top", x, y, web)
    for side in ("right", "left"):   # the cummerbund
        for y in range(5, 10):
            for x in range(4):
                L.px("body", side, x, y, web if y == 5 else olive, 0.05)
    camo(L, "arm", sides=("right", "front", "left", "back", "top"), rows=range(0, 5))   # the shoulder protectors
    L.ring("arm", 4, web)
    for x in range(1, 4):   # the flag on their outer side: the blue wedge, white over red
        L.px("arm", "right", x, 1, flag_w if x > 1 else SIGN_BLUE, 0.02)
        L.px("arm", "right", x, 2, flag_r if x > 1 else SIGN_BLUE, 0.02)
    army_helmet(L, cover=True)
    L = legs
    for y in range(8, 12):   # the battle belt, the groin protector
        L.ring("body", y, web if y == 8 else CAMO[0], noise=0.05)
    for y in range(9, 12):
        for x in range(2, 6):
            L.px("body", "front", x, y, olive, 0.05)
    L.px("body", "right", 1, 9, pouch)
    L.px("body", "right", 2, 9, pouch)
    camo(L, "leg", sides=("right", "front", "left", "back", "top"))
    for y in KNEE:   # the knee pads
        for x in range(4):
            L.px("leg", "front", x, y, hexc("3A3C2C") if y in (KNEE[0], KNEE[-1]) else hexc("26281E"), 0.04)
    for side in ("right", "left", "back"):
        L.ring("leg", KNEE[0], web, sides=(side,))
        L.ring("leg", KNEE[-1], web, sides=(side,))


def army_boots(top, legs):
    """Army boots (ours; Tier III): today's combat boots, black leather below, dark olive cloth above, laced up the front, a thick
    sole."""
    leather, cloth, lace, sole = hexc("1E1E1A"), hexc("3E4230"), hexc("5A5A4A"), hexc("121210")
    L = top
    for side in ("right", "front", "left", "back"):
        for y in range(7, 12):
            for x in range(4):
                L.px("leg", side, x, y, cloth if y < 9 else (sole if y == 11 else leather), 0.05)
    for y in range(7, 11):   # the laces
        L.px("leg", "front", 1 + y % 2, y, lace)
    L.fill("leg", sole, sides=("bottom",))
    L.speckle("leg", hexc("4A4030"), 0.08, sides=("right", "front", "left", "back"), rows=range(9, 12))   # mud


def ballistic_helmet(top, legs):
    """Ballistic helmet (ours; Tier III): today's army helmet in its own olive paint, scuffed, no cover; rails, a mount, a strap."""
    army_helmet(top, cover=False)


def combat_leather_jacket(top, legs):
    """Combat Leather Jacket (Fallout 2; Tier III; `05b` §6: the jackets are motorbike jackets with CE pads): today's riding jacket of
    black leather, hard grey shells over the shoulders and the elbows, a hard back protector, a high collar, zipped straight."""
    black, dark, shell, edge, zipc = hexc("2E2A26"), hexc("1A1816"), hexc("5A5C60"), hexc("7A7C80"), hexc("B4B4AC")
    L = top
    L.fill("body", black, noise=0.07)
    for y in range(0, 11):
        L.px("body", "front", 4, y, zipc, 0.03)
        L.px("body", "front", 3, y, dark, 0.03)
    for x in (0, 1, 6, 7):
        L.px("body", "front", x, 0, dark)
    L.ring("body", 0, dark)
    for y in range(1, 10):   # the back protector: a hard shell in ribs
        for x in range(2, 6):
            L.px("body", "back", x, y, edge if y % 3 == 1 else shell, 0.04)
    L.ring("body", 11, dark)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", black, sides=("right", "front", "left", "back", "top"), rows=range(0, 11), noise=0.07)
    for y in range(0, 3):   # the shoulder shells
        for x in range(4):
            L.px("arm", "right", x, y, edge if y == 0 else shell, 0.04)
    L.fill("arm", shell, sides=("top",))
    for side in ("right", "back"):   # the elbow shells
        for y in ELBOW:
            for x in range(4):
                L.px("arm", side, x, y, edge if y == ELBOW[0] else shell, 0.04)
    L.ring("arm", 10, dark)


def boots(L, upper, top_row, sole, lace=None, toe=None, trim=None, shine=None):
    """Boots on the outer layer's legs: the upper from `top_row` down, the sole on the last row and under, laces up the front, a
    toecap, a trim round the top, a shine down the front."""
    for side in ("right", "front", "left", "back"):
        for y in range(top_row, 12):
            for x in range(4):
                L.px("leg", side, x, y, sole if y == 11 else upper, 0.05)
    if trim:
        L.ring("leg", top_row, trim, noise=0.08)
    if lace:
        for y in range(top_row + (1 if trim else 0), 10):
            L.px("leg", "front", 1 + y % 2, y, lace)
    if toe:
        for x in range(4):
            L.px("leg", "front", x, 10, toe, 0.06)
    if shine:
        for y in range(top_row + 1, 10):
            L.px("leg", "front", 1, y, shine, 0.04)
    L.fill("leg", sole, sides=("bottom",))


def work_boots(top, legs):
    """Work boots (ours; Tier I): brown leather boots to the ankle, laced, the toes scuffed pale, mud on them."""
    boots(top, hexc("5A3A1E"), 8, hexc("1E1610"), lace=hexc("2A1C10"))
    for x in (0, 3):
        top.px("leg", "front", x, 10, hexc("7A5A3A"), 0.05)
    top.speckle("leg", hexc("4A4030"), 0.1, sides=("right", "front", "left", "back"), rows=range(9, 12))


def rubber_boots(top, legs):
    """Rubber boots (ours; Tier I, found only): green wellingtons to the knee, a shine down the front, a darker sole."""
    boots(top, hexc("3A5A2A"), 5, hexc("1E2A16"), shine=hexc("5E7E4A"))
    top.ring("leg", 5, hexc("2E4A22"))
    top.speckle("leg", hexc("4A4030"), 0.08, sides=("right", "front", "left", "back"), rows=range(9, 12))


def hiking_boots(top, legs):
    """Hiking boots (ours; Tier II): trekking boots of grey-brown suede and cloth over the ankle, ochre laces (red read as blood), a padded collar, a thick
    lugged sole."""
    boots(top, hexc("6A5A48"), 7, hexc("2A2622"), lace=hexc("B08A3A"), trim=hexc("3E3630"))
    for side in ("right", "left"):
        for y in (9, 10):
            top.px("leg", side, 1, y, hexc("4E4A44"))
            top.px("leg", side, 2, y, hexc("4E4A44"))


def safety_boots(top, legs):
    """Safety boots (ours; Tier II): black leather boots, the steel toecap worn through to the metal, laced, an oil-proof sole."""
    boots(top, hexc("2A2A2A"), 8, hexc("161614"), lace=hexc("4A4A44"), toe=hexc("7E7E78"))
    top.px("leg", "front", 1, 10, hexc("A8A8A0"))


def winter_clothes(top, legs):
    """Winter clothes (ours; Tier I; `04-SURVIVAL`: they hold -20 °C sitting): a padded parka in wide baffles, its hood down on the
    back with a fur edge, a red knitted scarf, knitted gloves; a bobble hat down to the brows (the eyes free, Marek 12-01); thick
    lined trousers; winter boots with a fur top."""
    parka, baffle, hood, fur = hexc("6E6656"), hexc("5A5446"), hexc("4E4638"), hexc("D8D0C0")
    scarf, glove, hat, stripe = hexc("8A2A2A"), hexc("3A3A3E"), hexc("4A5E78"), hexc("D8D8D0")
    L = top
    L.fill("body", parka, noise=0.05)
    for side in ("front", "back", "right", "left"):   # the baffles, every third row
        for y in (3, 6, 9):
            L.ring("body", y, baffle, sides=(side,))
    for y in range(1, 12):
        L.px("body", "front", 4, y, shade(parka, 0.8))   # the zip under its flap
    for x0 in (0, 5):   # the pockets
        L.px("body", "front", x0 + 1, 7, baffle)
        L.px("body", "front", x0 + 2, 7, baffle)
    for x in range(8):   # the hood down on the back, its fur edge
        L.px("body", "back", x, 0, fur, 0.06)
        for y in (1, 2):
            L.px("body", "back", x, y, hood, 0.05)
    for x in range(1, 7):   # the scarf
        L.px("body", "front", x, 0, scarf, 0.06)
        L.px("body", "front", x, 1, scarf if x in (2, 3) else parka, 0.06)
    L.px("body", "front", 2, 2, scarf, 0.06)
    L.fill("body", scarf, sides=("top",), noise=0.06)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", parka, sides=("right", "front", "left", "back", "top"), rows=range(0, 10), noise=0.05)
    for y in (3, 6):
        L.ring("arm", y, baffle)
    for y in (10, 11):   # the knitted gloves
        L.ring("arm", y, glove, noise=0.08)
    L.fill("arm", glove, sides=("bottom",))
    # the bobble hat: the crown and down to the brows, a stripe, the bobble on top
    L.fill("head", hat, sides=("top",), noise=0.08)
    L.fill("head", hat, sides=("right", "front", "left", "back"), rows=range(0, 3), noise=0.08)
    L.ring("head", 1, stripe, noise=0.04)
    for x in (3, 4):
        for y in (3, 4):
            L.px("head", "top", x, y, stripe, 0.04)
    # the boots: dark leather, the fur round their tops
    boots(L, hexc("3E2C20"), 7, hexc("161210"), trim=fur)
    L = legs
    trousers = hexc("44444A")
    for y in range(8, 12):
        L.ring("body", y, trousers, noise=0.05)
    L.fill("leg", trousers, sides=("right", "front", "left", "back", "top"), noise=0.05)
    for y in range(12):
        L.px("leg", "right", 0, y, shade(trousers, 0.8))
    L.ring("leg", 11, shade(trousers, 0.8))


def welding_leathers(top, legs):
    """Welding leathers (ours; Tier I): a welder's jacket of tan split leather, closed with snaps to a stand collar, burnt with
    spatter, the sleeves to the gauntlets."""
    tan, dark, snap, gauntlet = hexc("8A6640"), hexc("5A4028"), hexc("A8A8A0"), hexc("B0A080")
    L = top
    L.fill("body", tan, noise=0.07)
    L.ring("body", 0, dark)
    for y in (1, 4, 7, 10):   # the snaps
        L.px("body", "front", 4, y, snap)
    for y in range(12):
        L.px("body", "front", 3, y, shade(tan, 0.85))
    L.ring("body", 11, dark)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", tan, sides=("right", "front", "left", "back", "top"), rows=range(0, 9), noise=0.07)
    for y in range(9, 12):   # the gauntlets
        L.ring("arm", y, gauntlet if y > 9 else shade(gauntlet, 0.85), noise=0.06)
    L.fill("arm", gauntlet, sides=("bottom",))
    # the spatter's burns: a few small ones where the sparks fly, on the front and the sleeves' fronts (a dark spot a pixel wide on
    # every face read as a giraffe's coat)
    L.speckle("body", hexc("4A3018"), 0.05, sides=("front",), rows=range(2, 11))
    L.speckle("arm", hexc("4A3018"), 0.06, sides=("front",), rows=range(3, 9))
    L.speckle("body", hexc("7A5030"), 0.05, sides=("front",))


def rings(L, part, sides, rows, base):
    """Mail of wire rings: a low-contrast weave a pixel a ring, rust in it."""
    for side in sides:
        w = faces(part)[side][2]
        for y in rows:
            for x in range(w):
                c = shade(base, 1.08 if (x + y) % 2 else 0.9)
                L.px(part, side, x, y, RUST if L.r.random() < 0.05 else c, 0.04)


def forged(L, part, side, x0, y0, w, h, steel=None):
    """Steel beaten out at a forge: its hammer's marks lighter and darker, a rolled edge along the top."""
    steel = steel or hexc("9A9A92")
    for y in range(h):
        for x in range(w):
            r = L.r.random()
            c = shade(steel, 1.15) if y == 0 else (shade(steel, 1.12) if r < 0.1 else (shade(steel, 0.85) if r < 0.2 else steel))
            L.px(part, side, x0 + x, y0 + y, c, 0.03)


def see_through(L, part, sides, rows, base, solid=()):
    """Mail the way Minecraft draws its chainmail (Marek 12-01: *"as a part steel and transparent pixels"*): rings with holes between
    them, what is worn under it showing through; the edges in `solid` rows closed."""
    for side in sides:
        w = faces(part)[side][2]
        for y in rows:
            for x in range(w):
                if y in solid:
                    c = shade(base, 0.95)
                elif (x + y) % 2 == 0:
                    c = shade(base, 1.12 if y % 2 else 0.95)
                else:
                    c = CLEAR
                if c[3] and L.r.random() < 0.05:
                    c = RUST
                L.px(part, side, x, y, c, 0.04)


def mail(top, legs):
    """Mail (ours; Tier II; `05b` §6: the improvised full armours): a shirt of rings bent from fence wire, see-through between its
    rings as Minecraft's chainmail, to the elbows and over the hips, closed at the collar, the hem and the sleeves' ends, a leather
    belt; its skirt of rings to below the knees over the trousers."""
    steel, belt = hexc("80807A"), hexc("3A2A1C")
    L = top
    see_through(L, "body", ("front", "back", "right", "left"), range(12), steel, solid=(0, 11))
    see_through(L, "body", ("top",), range(4), steel)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.ring("body", 9, belt)
    L.px("body", "front", 3, 9, hexc("A8A8A0"))
    see_through(L, "arm", ("right", "front", "left", "back"), range(0, ELBOW[-1] + 1), steel, solid=(0, ELBOW[-1]))
    see_through(L, "arm", ("top",), range(4), steel)
    L = legs
    see_through(L, "body", ("front", "back", "right", "left"), range(8, 12), steel, solid=(8,))
    see_through(L, "leg", ("right", "front", "left", "back"), range(0, KNEE[-1] + 3), steel, solid=(KNEE[-1] + 2,))


def brigandine(top, legs):
    """Brigandine (ours; Tier II; `05b` §6: the improvised full armours): a jacket of dark red canvas lined with small steel plates,
    their rivets showing in rows, the sleeves' tops plated too."""
    canvas, dark, rivet = hexc("5A1A1A"), hexc("3E1010"), hexc("76706A")
    L = top
    L.fill("body", canvas, noise=0.06)
    for side in ("front", "back", "right", "left"):   # the plates' rows: a seam under each, two rivets a plate (white ones on
        w = faces("body")[side][2]                     # red read as polka dots, 12-01)
        for y in (3, 6, 9):
            for x in range(w):
                L.px("body", side, x, y, dark, 0.04)
        for y in (1, 4, 7, 10):
            for x in range(1 + (y % 2), w, 3):
                L.px("body", side, x, y, rivet, 0.04)
    for y in range(12):
        L.px("body", "front", 4, y, dark)   # buckled down the front
    for y in (2, 6, 10):
        L.px("body", "front", 3, y, hexc("8A8478"))
    L.ring("body", 11, dark)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", canvas, sides=("right", "front", "left", "back", "top"), rows=range(0, 4), noise=0.06)
    for side in ("right", "front", "back"):
        L.px("arm", side, 1, 1, rivet)
        L.ring("arm", 2, dark, sides=(side,))


def workshop_steel_plates(top, legs):
    """Workshop steel plates (ours; Tier II R2; `05b` §6: the improvised armours; the first drawing's scrap plate, Marek 12-01: *"the
    previous armors were not too bad"*): sheets of workshop steel cut to a breast and a back plate and shoulder plates, welded,
    bolted to leather straps; the back cut from a machine's guard, its warning stripes still on a corner."""
    strap, weld, bolt = hexc("3A2A1C"), hexc("5A5A54"), hexc("C8C8BE")
    L = top
    L.fill("body", strap, sides=("right", "left", "top"), noise=0.06)
    for side in ("front", "back"):
        forged(L, "body", side, 0, 0, 8, 11, steel=hexc("7E7E78"))
        for x in range(8):   # a weld across, the plates' cut edges dark
            L.px("body", side, x, 5, weld, 0.04)
            L.px("body", side, x, 10, shade(weld, 0.8), 0.04)
        for y in range(11):
            L.px("body", side, 0, y, shade(weld, 0.85), 0.04)
            L.px("body", side, 7, y, shade(weld, 0.85), 0.04)
        for x, y in ((1, 1), (6, 1), (1, 9), (6, 9)):
            L.px("body", side, x, y, bolt, 0.02)
    for y in range(7, 11):   # the guard's warning stripes on a corner of the back
        for x in range(5, 8):
            L.px("body", "back", x, y, hexc("C8A030") if (x + y) % 3 else hexc("1E1E1E"), 0.05)
    for side in ("right", "left"):
        for y in (3, 8):
            L.ring("body", y, hexc("1E1A16"), sides=(side,))
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    for side in ("right", "front", "back", "left", "top"):
        forged(L, "arm", side, 0, 0, 4, 4 if side != "top" else 4, steel=hexc("8A8A84"))
    L.px("arm", "right", 1, 1, bolt)
    L.ring("arm", 4, strap)


def forged_plate_harness(top, legs):
    """Forged plate harness (ours; Tier II R2; `05b` §6: the improvised full armours): a whole harness beaten out at a forge: a
    breastplate and a backplate, pauldrons, vambraces, tassets over the hips, cuisses, knee cops on the knees, greaves and sabatons;
    a sallet with a tail over the neck, open from the brows to the chin (the eyes free); leather straps between."""
    strap = hexc("3A2A1C")
    L = top
    L.fill("body", strap, noise=0.06)
    forged(L, "body", "front", 0, 0, 8, 7)
    forged(L, "body", "back", 0, 0, 8, 8)
    for y in range(7, 11):   # the faulds
        forged(L, "body", "front", 0, y, 8, 1)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    forged(L, "body", "top", 0, 0, 8, 1)
    for side in ("right", "front", "left", "back", "top"):
        forged(L, "arm", side, 0, 0, 4, 4)   # the pauldrons
        if side != "top":
            forged(L, "arm", side, 0, ELBOW[0], 4, len(ELBOW))   # the couters
            forged(L, "arm", side, 0, ELBOW[-1] + 1, 4, 11 - ELBOW[-1])   # the vambraces
    L.ring("arm", 4 if ELBOW[0] > 4 else 3, strap)
    # the sallet: the dome down to the brows, the tail over the neck, the cheeks open
    for side in ("top",):
        forged(L, "head", side, 0, 0, 8, 8)
    for side in ("front", "right", "left"):
        forged(L, "head", side, 0, 0, 8, 2)
    forged(L, "head", "back", 0, 0, 8, 5)
    for y in range(2, 5):
        for x in range(3):
            L.px("head", "right", x, y, shade(hexc("9A9A92"), 0.9), 0.04)
            L.px("head", "left", 7 - x, y, shade(hexc("9A9A92"), 0.9), 0.04)
    # the sabatons on the outer layer's feet
    for side in ("right", "front", "left", "back"):
        forged(L, "leg", side, 0, 9, 4, 3)
    L.fill("leg", hexc("2A2622"), sides=("bottom",))
    L = legs
    for y in range(8, 12):
        L.ring("body", y, strap, noise=0.06)
    for side in ("front", "back"):   # the tassets
        forged(L, "body", side, 0, 9, 8, 3)
    L.fill("leg", strap, sides=("right", "front", "left", "back", "top"), noise=0.06)
    for side in ("front", "right"):
        forged(L, "leg", side, 0, 0, 4, KNEE[0])   # the cuisses
    for side in ("front", "right", "left", "back"):
        forged(L, "leg", side, 0, KNEE[-1] + 1, 4, 11 - KNEE[-1])   # the greaves, round the calf
    for y in KNEE:   # the knee cops, a wing on the outer side
        forged(L, "leg", "front", 0, y, 4, 1)
    L.px("leg", "right", 2, KNEE[1], hexc("B4B4AC"))
    L.px("leg", "right", 3, KNEE[1], hexc("B4B4AC"))


def leather_armor_mk2(top, legs):
    """Leather Armor Mk II (Fallout 2; Tier I R3; `05b` §6: leather armour = hunting and work gear): the hunting jacket in heavy dark
    leather, reinforced with hardened leather: caps on the shoulders, a plate strapped over the chest, suede elbows; the trousers
    with hard knee cops and shin guards."""
    leather, hard, dark, suede, brass = hexc("5C3D22"), hexc("8A6440"), hexc("3A2614"), hexc("74563A"), hexc("B08A3A")
    L = top
    L.fill("body", leather, noise=0.07)
    for y in range(1, 6):   # the chest plate, two halves
        for x in range(1, 7):
            if x not in (3, 4) or y > 4:
                L.px("body", "front", x, y, hard, 0.05)
    for x in (1, 6):
        L.px("body", "front", x, 1, RIVET, 0.02)
    L.ring("body", 6, dark)   # its strap round the body
    for x0 in (0, 5):   # the bellows pockets
        for x in range(x0, x0 + 3):
            L.px("body", "front", x, 8, dark, 0.04)
            L.px("body", "front", x, 9, suede, 0.05)
        L.px("body", "front", x0 + 1, 8, brass, 0.03)
    L.ring("body", 11, dark)
    for y in range(6, 11):   # the game pouch on the back
        for x in range(1, 7):
            L.px("body", "back", x, y, dark if y == 6 else suede, 0.05)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", leather, sides=("right", "front", "left", "back", "top"), rows=range(0, 11), noise=0.07)
    for y in range(0, 3):   # the shoulder caps
        L.ring("arm", y, hard if y < 2 else dark, noise=0.05)
    L.fill("arm", hard, sides=("top",))
    L.px("arm", "right", 1, 1, RIVET, 0.02)
    for side in ("right", "back"):
        for y in ELBOW[1:3]:
            for x in (1, 2):
                L.px("arm", side, x, y, suede, 0.05)
    L.ring("arm", 10, dark)
    L = legs
    trousers = hexc("4E3420")
    L.ring("body", 8, dark)
    L.px("body", "front", 3, 8, brass, 0.03)
    for y in range(9, 12):
        L.ring("body", y, trousers, noise=0.07)
    L.fill("leg", trousers, sides=("right", "front", "left", "back", "top"), noise=0.07)
    for y in KNEE:   # the knee cops
        for x in range(4):
            L.px("leg", "front", x, y, dark if y == KNEE[-1] or x in (0, 3) else hard, 0.05)
    for y in range(KNEE[-1] + 2, 11):   # the shin guards
        for x in range(4):
            L.px("leg", "front", x, y, hard if 0 < x < 3 else dark, 0.05)
    L.ring("leg", 11, dark)


def metal_armor_mk2(top, legs):
    """Metal Armor Mk II (Fallout 2; Tier II R2; `05b` §6: metal armour = riveted car-body plate): the car-body plates cut to fit and
    painted over in one dark olive, the rivets in neat lines, a gorget at the neck, plate down the arms and the legs; the helmet of a
    car's roof with a brow plate and a neck guard, the eyes free."""
    paint, pad, strap = hexc("4E5646"), hexc("2E302A"), hexc("1E1A16")
    RIV2 = shade(paint, 1.45)   # the rivets painted over with the plates (bright ones read as rows of teeth, 12-01)
    L = top
    L.fill("body", pad, noise=0.06)
    car_plate(L, "body", "front", 0, 1, 8, 5, paint, rivet=RIV2, wear=0.35)
    car_plate(L, "body", "front", 0, 6, 8, 5, paint, rivet=RIV2, wear=0.35)
    car_plate(L, "body", "back", 0, 1, 8, 10, paint, rivet=RIV2, wear=0.35)
    for side in ("front", "back"):   # the gorget
        for x in range(8):
            L.px("body", side, x, 0, shade(paint, 1.15), 0.04)
    car_plate(L, "body", "top", 0, 0, 8, 4, shade(paint, 1.1), rivets=False, wear=0.35)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    for side in ("right", "left"):
        for y in (3, 8):
            L.ring("body", y, strap, sides=(side,))
    for side in ("right", "front", "left", "back"):
        car_plate(L, "arm", side, 0, 0, 4, ELBOW[0], paint, rivet=RIV2, wear=0.35)
        car_plate(L, "arm", side, 0, ELBOW[0], 4, len(ELBOW), shade(paint, 0.9), rivets=False, wear=0.35)
        car_plate(L, "arm", side, 0, ELBOW[-1] + 1, 4, 11 - ELBOW[-1], paint, rivet=RIV2, wear=0.35)
    car_plate(L, "arm", "top", 0, 0, 4, 4, paint, rivets=False, wear=0.35)
    car_plate(L, "head", "top", 0, 0, 8, 8, paint, rivets=False, wear=0.35)
    for side in ("front", "right", "left", "back"):
        car_plate(L, "head", side, 0, 0, 8, 2, paint, rivet=RIV2, wear=0.35)
    for y in range(2, 5):
        for x in range(8):
            L.px("head", "back", x, y, shade(paint, 0.9), 0.05)
        for x in range(3):
            L.px("head", "right", x, y, shade(paint, 0.9), 0.05)
            L.px("head", "left", 7 - x, y, shade(paint, 0.9), 0.05)
    L = legs
    for y in range(8, 12):
        L.ring("body", y, pad, noise=0.06)
    car_plate(L, "body", "front", 0, 9, 8, 3, paint, rivet=RIV2, wear=0.35)
    car_plate(L, "body", "back", 0, 9, 8, 3, paint, rivet=RIV2, wear=0.35)
    L.fill("leg", pad, sides=("right", "front", "left", "back", "top"), noise=0.06)
    for side in ("front", "right"):
        car_plate(L, "leg", side, 0, 0, 4, KNEE[0], paint, rivet=RIV2, wear=0.35)
        car_plate(L, "leg", side, 0, KNEE[-1] + 1, 4, 11 - KNEE[-1], paint, rivet=RIV2, wear=0.35)
    for y in KNEE:
        for x in range(4):
            L.px("leg", "front", x, y, STEEL if y < KNEE[-1] else shade(STEEL, 0.8), 0.05)
    L.px("leg", "front", 1, KNEE[1], RIVET, 0.02)


def desert_robe(top, legs):
    """Desert robe (ours; Tier I; part 4's clothes against the heat): a loose robe of light sand cloth in folds, a sash at the waist,
    wide sleeves; a cloth wound round the head and over the neck, a veil over the mouth (the eyes free); its skirt to the ankles."""
    sand, fold, sash, wrap = hexc("D9C49A"), hexc("BCA67E"), hexc("8A6A4A"), hexc("E6D8B8")
    L = top
    L.fill("body", sand, noise=0.04)
    for side in ("front", "back"):
        for x in (1, 4, 6):
            for y in range(1, 12):
                L.px("body", side, x, y, fold, 0.03)
    L.ring("body", 8, sash)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", sand, sides=("right", "front", "left", "back", "top"), rows=range(0, 11), noise=0.04)
    for y in range(0, 11):
        L.px("arm", "right", 2, y, fold, 0.03)
    L.ring("arm", 10, fold)
    L.fill("head", wrap, sides=("top",), noise=0.04)
    for y in range(8):   # the wrap's turns
        L.px("head", "top", (y + 2) % 8, y, shade(wrap, 0.88))
    for side in ("front", "right", "left"):
        L.fill("head", wrap, sides=(side,), rows=range(0, 2), noise=0.04)
    L.fill("head", wrap, sides=("back",), rows=range(0, 6), noise=0.04)   # over the neck
    for y in range(2, 6):
        for x in range(4):
            L.px("head", "right", x, y, wrap, 0.04)
            L.px("head", "left", 7 - x, y, wrap, 0.04)
    for y in range(5, 8):   # the veil
        for x in range(8):
            L.px("head", "front", x, y, shade(wrap, 0.94), 0.04)
    L.ring("head", 1, shade(wrap, 0.85), sides=("front", "right", "left", "back"))
    L = legs
    for y in range(8, 12):
        L.ring("body", y, sand, noise=0.04)
    L.fill("leg", sand, sides=("right", "front", "left", "back", "top"), noise=0.04)
    for y in range(12):
        L.px("leg", "front", 1, y, fold, 0.03)
    L.ring("leg", 11, fold)


def ice_hockey_gear(top, legs):
    """Ice-hockey gear (ours; Tier I R2, found only): a red jersey trimmed white and blue, a number on the back, padded gloves; a white
    helmet with a cage before the face (the eyes clear between its bars); black padded pants, red socks over the shin guards."""
    red, white, blue, black, cage = hexc("B02020"), hexc("E8E8E0"), hexc("1E3A8A"), hexc("1A1A1C"), hexc("A8A8A0")
    L = top
    L.fill("body", red, noise=0.04)
    L.ring("body", 0, blue)
    L.ring("body", 9, white)
    L.ring("body", 10, blue)
    for x, y in ((2, 2), (3, 2), (4, 2), (5, 2), (5, 3), (4, 4), (4, 5), (3, 6), (3, 7)):   # a seven on the back
        L.px("body", "back", x, y, white, 0.02)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", red, sides=("right", "front", "left", "back", "top"), rows=range(0, 9), noise=0.04)
    L.ring("arm", ELBOW[1], white)
    L.ring("arm", ELBOW[2], blue)
    for y in range(9, 12):   # the gloves
        L.ring("arm", y, black if y > 9 else blue, noise=0.05)
    L.fill("arm", black, sides=("bottom",))
    L.fill("head", white, sides=("top",), noise=0.04)
    for side in ("right", "left", "back"):
        L.fill("head", white, sides=(side,), rows=range(0, 3), noise=0.04)
    L.fill("head", white, sides=("front",), rows=range(0, 2), noise=0.04)
    for y in range(3, 6):   # the ear guards
        for x in range(2, 6):
            L.px("head", "right", x, y, white, 0.04)
            L.px("head", "left", x, y, white, 0.04)
    for y in range(2, 8):   # the cage: bars down at the edges and between the eyes, across under the nose and at the chin
        for x in range(8):
            if x in (0, 3, 4, 7) or y in (5, 7):
                L.px("head", "front", x, y, cage, 0.03)
        L.px("head", "right", 7, y, cage, 0.03)
        L.px("head", "left", 0, y, cage, 0.03)
    L = legs
    for y in range(8, 12):
        L.ring("body", y, black, noise=0.04)
    for side in ("right", "front", "left", "back", "top"):
        L.fill("leg", black, sides=(side,), rows=range(0, 5), noise=0.04)
        L.fill("leg", red, sides=(side,), rows=range(5, 12), noise=0.04)
    for y in range(0, 5):
        L.px("leg", "right", 1, y, blue)
    L.ring("leg", 8, white)
    L.ring("leg", 9, white)


def arctic_gear(top, legs):
    """Arctic gear (ours; Tier II; `04-SURVIVAL`: it holds -40 °C): a white down parka in baffles, its fur-edged hood on the back,
    mittens; a trapper's hat of fur with the flaps down, snow goggles pushed up on its brim (the eyes free); white insulated
    trousers; white mukluks with fur tops."""
    white, shadow, fur, lens, mitt = hexc("E4E4E2"), hexc("C4C8CC"), hexc("C8B89A"), hexc("2A3A4A"), hexc("A8ACB0")
    L = top
    L.fill("body", white, noise=0.03)
    for y in (3, 6, 9):
        L.ring("body", y, shadow)
    for y in range(1, 12):
        L.px("body", "front", 4, y, shadow)
    for x in range(8):
        L.px("body", "back", x, 0, fur, 0.06)
        L.px("body", "back", x, 1, shadow, 0.03)
        L.px("body", "back", x, 2, shadow, 0.03)
    L.fill("body", fur, sides=("top",), noise=0.06)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", white, sides=("right", "front", "left", "back", "top"), rows=range(0, 10), noise=0.03)
    for y in (3, 7):
        L.ring("arm", y, shadow)
    for y in (10, 11):
        L.ring("arm", y, mitt, noise=0.04)
    L.fill("arm", mitt, sides=("bottom",))
    L.fill("head", white, sides=("top",), noise=0.03)
    L.fill("head", fur, sides=("front",), rows=range(0, 2), noise=0.06)
    for x in (1, 2, 5, 6):   # the goggles pushed up on the brim
        L.px("head", "front", x, 1, lens, 0.03)
    L.px("head", "front", 1, 1, hexc("6A8AA0"))
    for side in ("right", "left"):   # the flaps down over the ears
        L.fill("head", fur, sides=(side,), rows=range(0, 6), noise=0.06)
    L.fill("head", fur, sides=("back",), rows=range(0, 5), noise=0.06)
    boots(L, hexc("D4D4D0"), 6, hexc("6A6A6A"), trim=fur)
    L = legs
    for y in range(8, 12):
        L.ring("body", y, white, noise=0.03)
    L.fill("leg", white, sides=("right", "front", "left", "back", "top"), noise=0.03)
    for y in (3, 9):
        L.ring("leg", y, shadow)


def silk_vest(top, legs):
    """Silk vest (ours; Tier I R2, RULED 12-04 (4): the silk spider's silk): a vest of the spider's silk, white (Marek 12-04:
    "make it whiter, it looks too yellow") with a faint sheen, woven in fine diagonal bands (the cloth laid crosswise, as the old silk vests were), a low stand collar,
    laced shut down each side with sinew, short sleeves to the elbow (the chest slot covers the arms, 05 §6b)."""
    silk, sheen, band, lace = hexc("EDEDEA"), hexc("F9F9F7"), hexc("D5D6D2"), hexc("6E5A3E")
    L = top
    L.fill("body", silk, noise=0.03)
    for side in ("front", "back"):   # the crosswise bands, a soft diagonal every fourth pixel
        for y in range(1, 12):
            for x in range(8):
                if (x + y) % 4 == 0:
                    L.px("body", side, x, y, band, 0.02)
                elif (x + y) % 4 == 2:
                    L.px("body", side, x, y, sheen, 0.02)
    for side in ("right", "left"):   # the side lacing
        for y in range(1, 11, 2):
            L.px("body", side, 1, y, lace)
            L.px("body", side, 2, y + 1, lace)
    for x in range(8):   # the stand collar
        L.px("body", "front", x, 0, band, 0.02)
    L.ring("body", 0, band)
    L.ring("body", 11, band)
    L.fill("arm", silk, sides=("right", "front", "left", "back", "top"), rows=range(0, 5), noise=0.03)   # the short sleeves
    for side in ("right", "front", "left", "back"):
        for y in range(0, 5):
            for x in range(4):
                if (x + y) % 4 == 0:
                    L.px("arm", side, x, y, band, 0.02)
    L.ring("arm", 4, band)   # the sleeve's hem
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)


def down_jacket(top, legs):
    """Down jacket (ours; Tier II R2, RULED 12-04 (4): the guard geese's down in a shell of woven cloth): undyed walnut-brown (Marek
    12-04: "the blue color seems unexpected"), quilted in puffed baffles (each a light top row and a seam under it), zipped to a high
    knitted collar, a knitted waistband; plain side panels unquilted and darker, the sleeves' inner edge plain too and their baffles
    at other rows than the body's, so the arms read apart from the chest (Marek 12-04: "the horizontal strips make it look like
    hands are inside chest"); knitted cuffs; no hood (the arctic gear's parka has one)."""
    cloth, puff, seam, knit, zipc = hexc("7A6A4E"), hexc("907F60"), hexc("564A34"), hexc("3E3628"), hexc("A8A294")
    side = shade(cloth, 0.78)
    L = top
    L.fill("body", cloth, noise=0.04)
    for y in (1, 5, 9):   # the baffles: a puffed top row under each seam (4, 8)
        L.ring("body", y, puff, noise=0.03)
    for y in (4, 8):
        L.ring("body", y, seam, noise=0.03)
    L.fill("body", side, sides=("right", "left"), rows=range(1, 11), noise=0.03)   # the side panels, plain: no baffles
    for face in ("front", "back"):   # and the body's outer columns with them
        for y in range(1, 11):
            for x in (0, 7):
                L.px("body", face, x, y, side, 0.03)
    for y in range(0, 11):   # the zip
        L.px("body", "front", 4, y, zipc, 0.03)
    L.ring("body", 0, knit, noise=0.03)   # the high collar
    L.ring("body", 11, knit, noise=0.03)   # the waistband
    L.fill("arm", shade(cloth, 0.9), sides=("right", "front", "left", "back", "top"), rows=range(0, 10), noise=0.04)
    for seam_row in (2, 6):   # the sleeves a shade darker, their seams (2, 6) halfway between the body's (4, 8)
        L.ring("arm", seam_row, seam, noise=0.03)
        L.ring("arm", seam_row + 1, shade(puff, 0.9), noise=0.03)
    for y in range(0, 10):   # the inner edge of the sleeve (the left arm takes it mirrored) and its inner side, plain in shadow
        L.px("arm", "front", 3, y, side, 0.03)
        L.px("arm", "back", 0, y, side, 0.03)
        for x in range(4):
            L.px("arm", "left", x, y, side, 0.03)
    for y in (10, 11):   # the knitted cuffs
        L.ring("arm", y, knit, noise=0.03)
    L.fill("arm", knit, sides=("bottom",))
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)


GHILLIE = [hexc(c) for c in ("4E5B2E", "6A7238", "5A4A2E", "8A7E52", "3A4426")]


def shag(L, part, sides, rows, fray=()):
    """A ghillie's strips of burlap and dyed cloth, frayed to nothing at the ends."""
    for side in sides:
        w = faces(part)[side][2]
        for y in rows:
            for x in range(w):
                if y in fray and L.r.random() < 0.45:
                    L.px(part, side, x, y, CLEAR)
                    continue
                L.px(part, side, x, y, L.r.choice(GHILLIE), 0.08)


def ghillie_suit(top, legs):
    """Ghillie suit (ours; Tier II): a suit hung with strips of burlap and cloth in the forest's greens and browns, shaggy, frayed at
    the hem and over the hands."""
    L = top
    shag(L, "body", ("front", "back", "right", "left"), range(12), fray=(11,))
    shag(L, "body", ("top",), range(4))
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    shag(L, "arm", ("right", "front", "left", "back", "top"), range(12), fray=(10, 11))
    L = legs
    shag(L, "body", ("front", "back", "right", "left"), range(8, 12))
    shag(L, "leg", ("right", "front", "left", "back", "top"), range(12), fray=(11,))


def chainsaw_trousers(top, legs):
    """Chainsaw trousers (ours; Tier II): a forester's trousers, dark grey, the cut-protection panels down the front of the legs in
    orange, black knee patches, a rule pocket, a belt."""
    grey, orange, black = hexc("3E4440"), hexc("C8601A"), hexc("1E1E1E")
    L = legs
    L.ring("body", 8, black)
    L.px("body", "front", 3, 8, hexc("A8A8A0"))
    for y in range(9, 12):
        L.ring("body", y, grey, noise=0.05)
    L.fill("leg", grey, sides=("right", "front", "left", "back", "top"), noise=0.05)
    for y in range(1, 11):
        for x in range(4):
            L.px("leg", "front", x, y, orange, 0.05)
    for y in KNEE[1:3]:
        for x in range(4):
            L.px("leg", "front", x, y, black, 0.04)
    for y in range(2, 5):
        L.px("leg", "right", 2, y, black)
    L.ring("leg", 11, shade(grey, 0.8))


def motocross_pants(top, legs):
    """Motocross pants (ours; Tier II R2): a rider's trousers in blue with white panels and a red stripe, black leather on the knees'
    insides, a ratchet at the waist."""
    blue, white, red, black = hexc("1E4AA0"), hexc("E8E8E0"), hexc("C82828"), hexc("1A1A1C")
    L = legs
    L.ring("body", 8, black)
    L.px("body", "front", 3, 8, hexc("B4B4AC"))
    for y in range(9, 12):
        L.ring("body", y, blue, noise=0.04)
    for x in range(2, 6):
        L.px("body", "front", x, 10, white)
    L.fill("leg", blue, sides=("right", "front", "left", "back", "top"), noise=0.04)
    for y in range(0, KNEE[0]):   # the thighs' white panels, a red stripe
        for x in range(4):
            L.px("leg", "front", x, y, red if y == 2 else white, 0.03)
    for y in KNEE:   # the knees: black leather inside and over
        for x in range(4):
            L.px("leg", "front", x, y, black, 0.04)
        for x in range(4):
            L.px("leg", "left", x, y, black, 0.04)
    for y in range(12):   # the outer side's stripe
        L.px("leg", "right", 1, y, white, 0.03)
    L.ring("leg", 11, black)


def reaver_banding(top, legs):
    """Reaver Banding (Fallout Tactics; Tier II R2; `05b` §6: road signs, tyres and motocross gear): bands cut from road signs, blue,
    white, red and the motorway's green, riveted in rows on a leather coat; tyre strips round the forearms; leather trousers with
    banded thighs, a motocross knee guard, tyre shins."""
    leather, dark, green = hexc("3A2418"), hexc("24160E"), hexc("2E6A3E")
    signs = [SIGN_BLUE, SIGN_WHITE, SIGN_RED, green]
    L = top
    L.fill("body", leather, noise=0.06)
    for side in ("front", "back"):
        for i, y0 in enumerate((1, 4, 7, 10)):
            for y in (y0, y0 + 1) if y0 < 10 else (y0,):
                for x in range(8):
                    c = STEEL if L.r.random() < 0.08 else signs[(i + (side == "back")) % 4]
                    L.px("body", side, x, y, c, 0.05)
            L.px("body", side, 0, y0, RIVET, 0.02)
            L.px("body", side, 7, y0, RIVET, 0.02)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    for y, c in ((0, SIGN_BLUE), (1, SIGN_BLUE), (2, SIGN_WHITE), (3, SIGN_WHITE)):
        L.ring("arm", y, c, noise=0.05)
    L.fill("arm", SIGN_BLUE, sides=("top",))
    L.fill("arm", leather, sides=("right", "front", "left", "back"), rows=range(4, 8), noise=0.06)
    tyre(L, "arm", ("right", "front", "left", "back"), range(8, 11))
    L = legs
    for y in range(8, 12):
        L.ring("body", y, dark, noise=0.06)
    for x in range(8):
        L.px("body", "front", x, 10, SIGN_RED, 0.05)
    L.fill("leg", dark, sides=("right", "front", "left", "back", "top"), noise=0.06)
    for side in ("front", "right"):
        for y, c in ((0, green), (1, green), (2, SIGN_WHITE), (3, SIGN_WHITE)):
            for x in range(4):
                L.px("leg", side, x, y, c, 0.05)
    mx_knee(L, "leg", KNEE, colour=SIGN_RED)
    tyre(L, "leg", ("front", "right"), range(KNEE[-1] + 1, 11))


def greater_banding(top, legs):
    """Greater Banding (Fallout Tactics; Tier II R3; `05b` §6: the banding sets are wasteland-made from the road): lames cut from a
    motorway's crash barrier, galvanised steel, its W profile light and dark in each band, overlapping on leather, an amber reflector
    still on one; the shoulders, the elbows and the forearms in lames; banded tassets and cuisses, knee cops, greaves round the
    calf."""
    galv, galv_d, leather = hexc("A0A4A4"), hexc("767A7C"), hexc("3A2A1C")
    lame = lambda y: (shade(galv, 1.14), galv, hexc("5E6264"))[y % 3]   # a band: its edge lit, the steel, the overlap's shadow
    L = top
    L.fill("body", leather, noise=0.06)
    for side in ("front", "back"):
        for y in range(12):
            for x in range(8):
                L.px("body", side, x, y, lame(y), 0.04)
        for y in range(1, 12, 3):
            L.px("body", side, 0, y, RIVET, 0.02)
            L.px("body", side, 7, y, RIVET, 0.02)
    L.px("body", "front", 5, 4, hexc("E0901E"))   # the barrier's reflector
    L.fill("body", galv, sides=("top",), noise=0.04)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    for y in range(0, 4):
        L.ring("arm", y, lame(y), noise=0.04)
    L.fill("arm", galv, sides=("top",))
    for y in ELBOW:
        L.ring("arm", y, galv if y in ELBOW[1:3] else galv_d, noise=0.04)
    for y in range(ELBOW[-1] + 1, 11):
        L.ring("arm", y, lame(y), noise=0.04)
    L = legs
    for y in range(8, 12):
        L.ring("body", y, lame(y), noise=0.04)
    L.fill("leg", leather, sides=("right", "front", "left", "back", "top"), noise=0.06)
    for side in ("front", "right"):
        for y in range(0, KNEE[0]):
            for x in range(4):
                L.px("leg", side, x, y, lame(y), 0.04)
    for y in KNEE:
        for x in range(4):
            L.px("leg", "front", x, y, galv if y in KNEE[1:3] else galv_d, 0.04)
    for side in ("front", "right", "left", "back"):
        for y in range(KNEE[-1] + 1, 12):
            for x in range(4):
                L.px("leg", side, x, y, lame(y), 0.04)


SETS = {   # the set's name in armour.json -> (painter, its pieces' pictures' colours: main, second)
    "Raider Armor": (raider_armor, ("7A2A1E", "D2D0C6")),
    "Hard hat": (hard_hat, ("C8982E", "7A5E26")),
    "Leather Jacket": (leather_jacket, ("4A2E1E", "6E4A32")),
    "Work trousers with knee pads": (work_trousers, ("2E3A5A", "1A1A1C")),
    "Leather Armor": (leather_armor, ("7A5230", "8E6A48")),
    "Robes": (robes, ("6B3A2A", "A8946A")),
    "Gambeson": (gambeson, ("C2AE86", "A8946E")),
    "Motorbike helmet": (motorbike_helmet, ("2A2A2A", "3A3A46")),
    "Vandal Armor": (vandal_armor, ("5E2418", "8E3A2E")),
    "Forged helmet": (forged_helmet, ("86867E", "6E6E68")),
    "Metal Armor": (metal_armor, ("86867E", "5A6C84")),
    "Hide armour": (hide_armour, ("8C6A4A", "A8845E")),
    "Combat Armor": (combat_armor, ("575C3C", "6E7A4E")),
    "Army boots": (army_boots, ("1E1E1A", "3E4230")),
    "Ballistic helmet": (ballistic_helmet, ("4E5A3A", "2E3024")),
    "Combat Leather Jacket": (combat_leather_jacket, ("2E2A26", "5A5C60")),
    "Winter clothes": (winter_clothes, ("6E6656", "8A2A2A")),
    "Welding leathers": (welding_leathers, ("8A6640", "B0A080")),
    "Work boots": (work_boots, ("5A3A1E", "2A1C10")),
    "Rubber boots": (rubber_boots, ("3A5A2A", "5E7E4A")),
    "Hiking boots": (hiking_boots, ("6A5A48", "B08A3A")),
    "Safety boots": (safety_boots, ("2A2A2A", "7E7E78")),
    "Mail": (mail, ("80807A", "3A2A1C")),
    "Brigandine": (brigandine, ("6A1E1E", "B4B0A0")),
    "Workshop steel plates": (workshop_steel_plates, ("8A8A84", "C8A030")),
    "Forged plate harness": (forged_plate_harness, ("9A9A92", "3A2A1C")),
    "Leather Armor Mk II": (leather_armor_mk2, ("5C3D22", "8A6440")),
    "Metal Armor Mk II": (metal_armor_mk2, ("4E5646", "86867E")),
    "Desert robe": (desert_robe, ("D9C49A", "8A6A4A")),
    "Ice-hockey gear": (ice_hockey_gear, ("B02020", "E8E8E0")),
    "Arctic gear": (arctic_gear, ("E4E4E2", "C8B89A")),
    "Silk vest": (silk_vest, ("EDEDEA", "6E5A3E")),
    "Down jacket": (down_jacket, ("7A6A4E", "3E3628")),
    "Ghillie suit": (ghillie_suit, ("4E5B2E", "8A7E52")),
    "Chainsaw trousers": (chainsaw_trousers, ("3E4440", "C8601A")),
    "Motocross pants": (motocross_pants, ("1E4AA0", "E8E8E0")),
    "Reaver Banding": (reaver_banding, ("3A2418", "2A4A8A")),
    "Greater Banding": (greater_banding, ("A0A4A4", "767A7C")),
}
PIECE_COLOURS = {   # a piece whose picture is not in its set's main colour
    ("Winter clothes", "Head"): "4A5E78", ("Winter clothes", "Legs"): "44444A", ("Winter clothes", "Feet"): "3E2C20",
    ("Ice-hockey gear", "Head"): "E8E8E0", ("Ice-hockey gear", "Legs"): "1A1A1C", ("Desert robe", "Head"): "E6D8B8",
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


SHAPES = {   # a set's own shape where the slot's does not fit it
    ("Motorbike helmet", "Head"): ["................", "................", "......####......", "....########....", "...##########...",
                                   "..############..", "..############..", "..############..", "..############..", "..############..",
                                   "..############..", "..############..", "...##########...", "....########....", "................",
                                   "................"],
    ("Forged helmet", "Head"): ["................", "................", "................", "......####......", "....########....",
                                "...##########...", "..############..", "..############..", "..############..", "..###..##..###..",
                                "..###..##..###..", "..###..##..###..", "..###......###..", "................", "................",
                                "................"],
}


def icon(set_name, slot, seed):
    """The piece's picture: the slot's shape in the set's colours, lit from the upper left, a dark outline; the set's mark on it."""
    main, second = (hexc(c) for c in SETS[set_name][1])
    main = hexc(PIECE_COLOURS[(set_name, slot)]) if (set_name, slot) in PIECE_COLOURS else main
    r = random.Random(seed)
    m = SHAPES.get((set_name, slot), MASKS[slot])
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
    H = hexc
    torso = lambda rows, c: [(x, y, c) for x in range(4, 12) for y in rows]
    mark = {   # what tells the piece apart (mine)
        ("Raider Armor", "Chest"): [(x, y, second) for x in range(7, 10) for y in range(5, 8)] + [(7, 5, SIGN_RED), (8, 5, SIGN_RED),
                                   (9, 5, SIGN_RED), (7, 6, SIGN_RED), (7, 7, SIGN_RED), (8, 6, INK)]
        + [(4 + i, 4 + i, shade(main, 0.4)) for i in range(8) if 4 + i not in (7, 8, 9)]
        + [(1, 3, H("262626")), (2, 3, H("3C3C3C")), (13, 3, H("3C3C3C")), (14, 3, H("262626"))],
        ("Raider Armor", "Legs"): [(x, 7, MX_WHITE) for x in (4, 5, 10, 11)] + [(x, 8, MX_ORANGE) for x in (4, 5, 10, 11)],
        ("Hard hat", "Head"): [(7, y, H("E2C266")) for y in range(5, 10)] + [(5, 8, second), (10, 7, second)],
        ("Leather Jacket", "Chest"): [(9, 3, H("B4B4AC")), (9, 4, H("B4B4AC")), (8, 5, H("B4B4AC"))]
        + [(8, y, H("B4B4AC")) for y in range(6, 12)] + [(7, y, shade(main, 0.6)) for y in range(6, 12)]
        + [(x, 3, second) for x in (1, 2, 13, 14)] + [(x, 12, H("2E1C12")) for x in range(4, 12)],
        ("Work trousers with knee pads", "Legs"): [(x, y, second) for x in (4, 5, 10, 11) for y in (7, 8)]
        + [(x, 2, H("1E1A16")) for x in range(4, 12)] + [(7, 2, H("A8A8A0")), (8, 2, H("A8A8A0"))],
        ("Leather Armor", "Chest"): [(x, y, second) for x in (4, 5, 6) for y in (3, 4)]
        + [(x, 5, H("B08A3A") if x % 2 else H("4A301C")) for x in range(8, 11)]
        + [(x, y, second) for x in (5, 6, 9, 10) for y in (9, 10)] + [(x, 9, H("4A301C")) for x in (5, 6, 9, 10)],
        ("Leather Armor", "Legs"): [(x, y, second) for x in (4, 5, 10, 11) for y in (7, 8)] + [(x, 2, H("2A1C10")) for x in range(4, 12)],
        ("Robes", "Chest"): [(x, 10, second) for x in range(4, 12)] + [(x, 3, shade(main, 0.6)) for x in range(4, 12)] + [(7, 11, second), (7, 12, second)],
        ("Robes", "Legs"): [(x, 13, shade(main, 0.6)) for x in range(2, 14)],
        ("Gambeson", "Chest"): [(x, y, second) for x in (6, 9) for y in range(4, 13)] + [(x, 11, H("6E5A42")) for x in range(4, 12)]
        + [(x, y, H("7E7A70")) for x in (1, 2) for y in (3, 4)],
        ("Gambeson", "Legs"): [(x, y, second) for x in (5, 10) for y in range(4, 14)],
        ("Hide armour", "Chest"): [(x, y, second) for x in range(5, 11) for y in range(4, 8) if x not in (7, 8) or y > 6]
        + [(x, 9, shade(main, 0.5)) for x in range(5, 11)] + [(x, 11, shade(main, 0.5)) for x in range(5, 11)],
        ("Hide armour", "Legs"): [(x, y, second) for x in (4, 5, 10, 11) for y in (7, 8)] + [(x, 2, H("3A2A18")) for x in range(4, 12)],
        ("Combat Armor", "Head"): [(x, y, H("4A5A32") if (x * 3 + y) % 4 == 0 else H("6E7A4E")) for x in range(3, 13) for y in range(5, 10)]
        + [(7, 5, H("1E1E1C")), (8, 5, H("1E1E1C")), (7, 6, H("1E1E1C")), (8, 6, H("1E1E1C"))],
        ("Combat Armor", "Chest"): torso(range(4, 13), H("575C3C")) + [(x, 7, H("3E422A")) for x in range(4, 12)]
        + [(x, y, H("626844")) for x in (4, 5, 7, 8, 10, 11) for y in (9, 10, 11)] + [(x, y, H("6E7A4E")) for x in (1, 2, 13, 14) for y in range(3, 9)]
        + [(1, 4, SIGN_BLUE), (2, 4, H("D8D8D0")), (2, 5, H("B02828"))],
        ("Combat Armor", "Legs"): [(x, y, H("4A5A32") if (x + 2 * y) % 5 == 0 else (H("6A5236") if (x + y) % 7 == 0 else H("6E7A4E")))
                                   for x in range(2, 14) for y in range(2, 14)] + [(x, y, H("26281E")) for x in (4, 5, 10, 11) for y in (7, 8)],
        ("Army boots", "Feet"): [(x, 12, H("121210")) for x in range(1, 16)] + [(x, y, second) for x in (3, 4, 5, 10, 11, 12) for y in (5, 6, 7)]
        + [(4, 8, H("5A5A4A")), (11, 8, H("5A5A4A")), (4, 9, H("5A5A4A")), (11, 9, H("5A5A4A"))],
        ("Ballistic helmet", "Head"): [(x, 9, second) for x in range(3, 13)] + [(7, 5, H("1E1E1C")), (8, 5, H("1E1E1C"))],
        ("Mail", "Chest"): [(x, y, shade(main, 0.55)) for x in range(1, 15) for y in range(4, 13) if (x + y) % 2]
        + [(x, 10, second) for x in range(4, 12)],
        ("Mail", "Legs"): [(x, y, shade(main, 0.55)) for x in range(2, 14) for y in range(3, 13) if (x + y) % 2],
        ("Desert robe", "Head"): [(x, y, shade(main, 0.9)) for x in range(3, 13) for y in (9, 10)] + [(x, 7, second) for x in range(3, 13)],
        ("Desert robe", "Chest"): [(x, 9, second) for x in range(4, 12)] + [(x, y, shade(main, 0.85)) for x in (6, 9) for y in range(3, 14)],
        ("Desert robe", "Legs"): [(x, y, shade(main, 0.85)) for x in (4, 11) for y in range(2, 14)],
        ("Ice-hockey gear", "Head"): [(x, y, H("A8A8A0")) for x in (3, 6, 9, 12) for y in (9, 10, 11)] + [(x, 10, H("A8A8A0")) for x in range(3, 13)],
        ("Ice-hockey gear", "Chest"): [(x, 11, H("E8E8E0")) for x in range(4, 12)] + [(x, 12, H("1E3A8A")) for x in range(4, 12)]
        + [(x, y, H("E8E8E0")) for x in (1, 2, 13, 14) for y in (6,)] + [(x, 3, H("1E3A8A")) for x in range(4, 12)],
        ("Ice-hockey gear", "Legs"): [(x, y, H("B02020")) for x in (2, 3, 4, 5, 10, 11, 12, 13) for y in range(8, 14)]
        + [(x, 10, H("E8E8E0")) for x in (2, 3, 4, 5, 10, 11, 12, 13)],
        ("Arctic gear", "Head"): [(x, y, second) for x in (2, 3, 12, 13) for y in (9, 10, 11)] + [(x, 9, H("2A3A4A")) for x in (5, 6, 9, 10)],
        ("Arctic gear", "Chest"): [(x, 3, second) for x in range(4, 12)] + [(x, y, H("C4C8CC")) for x in range(4, 12) for y in (7, 10)],
        ("Silk vest", "Chest"): [(x, y, H("D5D6D2")) for x in range(4, 12) for y in range(4, 14) if (x + y) % 4 == 0]
        + [(x, y, H("6E5A3E")) for x in (4, 11) for y in (6, 8, 10, 12)],
        ("Down jacket", "Chest"): [(x, 3, second) for x in range(4, 12)] + [(x, y, H("564A34")) for x in range(4, 12) for y in (6, 9, 12)]
        + [(8, y, H("A8A294")) for y in range(4, 13)] + [(x, 13, second) for x in range(4, 12)],
        ("Arctic gear", "Legs"): [(x, y, H("C4C8CC")) for x in (3, 4, 5, 6, 9, 10, 11, 12) for y in (5, 10)],
        ("Arctic gear", "Feet"): [(x, 5, second) for x in (3, 4, 5, 10, 11, 12)] + [(x, 12, H("6A6A6A")) for x in range(1, 16)],
        ("Ghillie suit", "Chest"): [(x, y, GHILLIE[(x * 7 + y * 3) % 5]) for x in range(1, 15) for y in range(3, 14)],
        ("Ghillie suit", "Legs"): [(x, y, GHILLIE[(x * 5 + y * 3) % 5]) for x in range(2, 14) for y in range(2, 14)],
        ("Chainsaw trousers", "Legs"): [(x, y, second) for x in (4, 5, 10, 11) for y in range(3, 13)] + [(x, y, H("1E1E1E")) for x in (4, 5, 10, 11) for y in (7, 8)],
        ("Motocross pants", "Legs"): [(x, y, second) for x in (3, 4, 5, 6, 9, 10, 11, 12) for y in (2, 3, 4)] + [(x, 3, H("C82828")) for x in (3, 4, 5, 6, 9, 10, 11, 12)]
        + [(x, y, H("1A1A1C")) for x in (4, 5, 10, 11) for y in (7, 8)],
        ("Reaver Banding", "Chest"): [(x, y, c) for y, c in ((4, SIGN_BLUE), (5, SIGN_BLUE), (7, SIGN_WHITE), (8, SIGN_WHITE), (10, SIGN_RED), (11, SIGN_RED))
                                      for x in range(4, 12)] + [(x, y, H("2E6A3E")) for x in (1, 2, 13, 14) for y in (3, 4)],
        ("Reaver Banding", "Legs"): [(x, y, H("2E6A3E")) for x in (3, 4, 5, 6, 9, 10, 11, 12) for y in (2, 3)] + [(x, 7, MX_WHITE) for x in (4, 5, 10, 11)]
        + [(x, 8, SIGN_RED) for x in (4, 5, 10, 11)],
        ("Greater Banding", "Chest"): [(x, y, H("5E6264")) for x in range(1, 15) for y in range(3, 14) if y % 3 == 2] + [(9, 6, H("E0901E"))],
        ("Greater Banding", "Legs"): [(x, y, H("5E6264")) for x in range(2, 14) for y in range(2, 14) if y % 3 == 2],
        ("Brigandine", "Chest"): [(x, y, shade(main, 0.65)) for x in range(4, 12) for y in (6, 9, 12)]
        + [(x, y, H("76706A")) for x in (5, 8, 10) for y in (5, 8, 11)] + [(8, y, shade(main, 0.6)) for y in range(3, 14)],
        ("Workshop steel plates", "Chest"): [(x, 8, H("5A5A54")) for x in range(4, 12)] + [(5, 4, H("C8C8BE")), (10, 4, H("C8C8BE"))]
        + [(x, y, second if (x + y) % 3 else H("1E1E1E")) for x in (9, 10, 11) for y in (11, 12, 13)],
        ("Forged plate harness", "Head"): [(x, 9, shade(main, 1.15)) for x in range(2, 14)],
        ("Forged plate harness", "Chest"): [(x, 9, second) for x in range(4, 12)] + [(x, 5, shade(main, 1.15)) for x in range(5, 11)]
        + [(x, y, second) for x in (1, 2, 13, 14) for y in (5, 6)],
        ("Forged plate harness", "Legs"): [(x, y, shade(main, 1.15)) for x in (3, 4, 5, 6, 9, 10, 11, 12) for y in (7, 8)]
        + [(x, y, second) for x in (3, 4, 5, 6, 9, 10, 11, 12) for y in (5, 6)],
        ("Forged plate harness", "Feet"): [(x, 12, H("2A2622")) for x in range(1, 16)] + [(x, 8, shade(main, 1.15)) for x in (3, 4, 5, 10, 11, 12)],
        ("Leather Armor Mk II", "Chest"): [(x, y, second) for x in range(5, 11) for y in range(4, 8) if x not in (7, 8) or y > 6]
        + [(x, 9, H("3A2614")) for x in range(4, 12)] + [(x, y, second) for x in (1, 2, 13, 14) for y in (3, 4)],
        ("Leather Armor Mk II", "Legs"): [(x, y, second) for x in (4, 5, 10, 11) for y in (7, 8, 11, 12)],
        ("Metal Armor Mk II", "Head"): [(x, 10, H("C8C8BE")) for x in (2, 5, 8, 11, 14)],
        ("Metal Armor Mk II", "Chest"): [(x, 3, shade(main, 1.2)) for x in range(4, 12)] + [(x, 8, H("C8C8BE")) for x in (5, 8, 10)]
        + [(x, y, shade(main, 0.85)) for x in (1, 2, 13, 14) for y in (6, 7)],
        ("Metal Armor Mk II", "Legs"): [(x, y, second) for x in (3, 4, 5, 6, 9, 10, 11, 12) for y in (7, 8)] + [(4, 7, H("C8C8BE")), (11, 7, H("C8C8BE"))],
        ("Winter clothes", "Head"): [(x, 8, H("D8D8D0")) for x in range(2, 14)] + [(7, 3, H("D8D8D0")), (8, 3, H("D8D8D0"))],
        ("Winter clothes", "Chest"): [(x, 3, second) for x in range(4, 12)] + [(x, 4, second) for x in (5, 6)] + [(5, y, second) for y in (5, 6)]
        + [(x, y, H("5A5446")) for x in range(4, 12) for y in (7, 10)] + [(x, 8, H("3A3A3E")) for x in (1, 2, 13, 14)],
        ("Winter clothes", "Legs"): [(x, 13, shade(main, 0.7)) for x in (2, 3, 4, 5, 10, 11, 12, 13)],
        ("Winter clothes", "Feet"): [(x, 5, H("D8D0C0")) for x in (3, 4, 5, 10, 11, 12)] + [(x, 12, H("161210")) for x in range(1, 16)],
        ("Welding leathers", "Chest"): [(8, y, H("A8A8A0")) for y in (4, 7, 10, 13)] + [(x, 3, H("5A4028")) for x in range(4, 12)]
        + [(x, y, second) for x in (1, 2, 13, 14) for y in (7, 8)] + [(6, 6, H("4A3018")), (10, 9, H("4A3018"))],
        ("Work boots", "Feet"): [(x, 12, H("1E1610")) for x in range(1, 16)] + [(4, 7, second), (4, 9, second), (11, 7, second), (11, 9, second)],
        ("Rubber boots", "Feet"): [(4, y, second) for y in range(5, 10)] + [(11, y, second) for y in range(5, 10)] + [(x, 12, H("1E2A16")) for x in range(1, 16)],
        ("Hiking boots", "Feet"): [(x, 12, H("2A2622")) for x in range(1, 16)] + [(4, 7, second), (4, 9, second), (11, 7, second), (11, 9, second)],
        ("Safety boots", "Feet"): [(x, 12, H("161614")) for x in range(1, 16)] + [(x, 11, second) for x in (1, 2, 3, 12, 13, 14)],
        ("Combat Leather Jacket", "Chest"): [(8, y, H("B4B4AC")) for y in range(3, 13)] + [(x, y, second) for x in (1, 2, 13, 14) for y in (3, 4)]
        + [(x, y, second) for x in (1, 2, 13, 14) for y in (7, 8)] + [(x, 13, H("1A1816")) for x in range(4, 12)],
        ("Motorbike helmet", "Head"): [(x, y, second) for x in range(4, 12) for y in (7, 8, 9)] + [(5, 7, H("6A6A74"))]
        + [(x, y, H("B8B4AA")) for x in (7, 8) for y in range(2, 6)] + [(7, 11, H("6A6A6A")), (8, 11, H("6A6A6A"))],
        ("Vandal Armor", "Chest"): torso(range(3, 8), H("8E3A2E")) + torso(range(9, 11), SIGN_BLUE) + [(x, 10, SIGN_WHITE) for x in range(5, 11)]
        + [(x, y, SIGN_RED if (x + y) % 2 else SIGN_WHITE) for x in (1, 2, 13, 14) for y in (3, 4, 5)],
        ("Vandal Armor", "Legs"): [(x, 7, MX_WHITE) for x in (4, 5, 10, 11)] + [(x, 8, SIGN_RED) for x in (4, 5, 10, 11)]
        + [(x, y, H("262626")) for x in (3, 4, 5, 10, 11, 12) for y in (11, 12)],
        ("Forged helmet", "Head"): [(x, 8, second) for x in range(2, 14)] + [(x, 8, H("C8C8BE")) for x in (3, 6, 9, 12)]
        + [(7, y, H("A8A8A0")) for y in range(3, 8)],
        ("Metal Armor", "Chest"): torso(range(3, 8), H("5A6C84")) + torso(range(8, 14), H("7A4A40")) + [(x, 8, H("C8C8BE")) for x in (5, 7, 9)]
        + [(x, y, H("5A6848")) for x in (1, 2, 13, 14) for y in (3, 4)],
        ("Metal Armor", "Head"): [(x, y, H("C8C8BC")) for x in range(3, 13) for y in (6, 7, 8)] + [(x, 10, H("C8C8BE")) for x in (2, 5, 8, 11, 14)],
        ("Metal Armor", "Legs"): [(x, y, H("5A6C84")) for x in (3, 4, 5, 6, 9, 10, 11, 12) for y in (3, 4, 5)]
        + [(x, y, H("7A4A40")) for x in (2, 3, 4, 5, 10, 11, 12, 13) for y in (10, 11, 12)] + [(4, 7, H("C8C8BE")), (11, 7, H("C8C8BE"))],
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


SHEETS = {   # the outfits (arena-foes.json, the Airmen's own: worldmap LOOKS), on men of Jihlava's kinds
    "r2_parts": [("pond_1", ["Silk vest"]), ("traders_2", ["Down jacket"])],   # RULED 12-04 (4): the creature parts' R2 pieces
    "myvalove": [("myvalove_1", ["Leather Jacket"]), ("myvalove_2", ["Gambeson"]),   # TODO 77: the Mývalové in their scraps
                 ("myvalove_3", ["Work trousers with knee pads"])],
    "redrawn": [("d1_2", ["Raider Armor", "Hard hat"]), ("pond_1", ["Leather Jacket", "Work trousers with knee pads"]),
                ("pond_2", ["Gambeson", "Forged helmet"]), ("bands_3", ["Hide armour"])],
    "airmen": [("airmen_1", ["Combat Armor", "Army boots"]), ("airmen_2", ["Combat Armor"]),
               ("airmen_3", ["Ballistic helmet", "Combat Leather Jacket", "Army boots"])],
    "shelter": [("traders_2", ["Winter clothes"]), ("pond_2", ["Welding leathers", "Work trousers with knee pads", "Safety boots"]),
                ("cellar_1", ["Leather Jacket", "Work trousers with knee pads", "Work boots"]),
                ("bands_2", ["Leather Armor", "Hiking boots"]), ("pond_1", ["Work trousers with knee pads", "Rubber boots"])],
    "improvised": [("pond_2", ["Mail", "Forged helmet", "Work boots"]), ("traders_1", ["Brigandine", "Work trousers with knee pads"]),
                   ("cellar_2", ["Workshop steel plates", "Work trousers with knee pads", "Safety boots"]),
                   ("bands_1", ["Forged plate harness"]), ("traders_3", ["Leather Armor Mk II", "Hiking boots"]),
                   ("d1_3", ["Metal Armor Mk II", "Army boots"])],
    "last": [("pond_2", ["Mail", "Forged helmet", "Work boots"]), ("traders_1", ["Desert robe", "Work boots"]),
             ("pond_1", ["Ice-hockey gear", "Work boots"]), ("traders_2", ["Arctic gear"]), ("airmen_2", ["Ghillie suit", "Army boots"]),
             ("bands_2", ["Gambeson", "Chainsaw trousers", "Safety boots"]), ("d1_1", ["Raider Armor", "Motocross pants"]),
             ("cellar_1", ["Reaver Banding", "Motorbike helmet"]), ("d1_2", ["Greater Banding", "Forged helmet"])],
}


def preview(layers, pieces, path, outfits):
    """Each outfit from four sides (the front, the front and his right, the back and his left, the back); the pictures of the
    pieces it shows under them, x6."""
    views = (0, 35, 215, 180)
    rows, shown = [], []
    for man, sets in outfits:
        skin = Image.open(os.path.join(ASSETS, "textures", "entity", "people", man + ".png")).convert("RGBA")
        worn = {}
        for s in sets:
            shown += [s] if s not in shown else []
            for slot in pieces[s]:
                worn[slot] = layers[s]
        q = model_quads(skin, None, None, worn)
        rows.append((man + ": " + " + ".join(sets), [render(q, y) for y in views]))
    w = max(len(r[1]) for r in rows) * rows[0][1][0].width
    icons = [(s, slot, pieces[s][slot]) for s in shown for slot in pieces[s]]
    per = max(1, (w + 10) // 110)
    ih = ((len(icons) + per - 1) // per) * 126
    sheet = Image.new("RGBA", (w + 20, sum(r[1][0].height + 24 for r in rows) + ih + 20), (60, 64, 70, 255))
    d = ImageDraw.Draw(sheet)
    y = 10
    for title, ims in rows:
        d.text((10, y), title, fill=(230, 230, 230, 255))
        for i, im in enumerate(ims):
            sheet.alpha_composite(im, (10 + i * im.width, y + 16))
        y += ims[0].height + 24
    for i, (s, slot, im) in enumerate(icons):
        x, yy = 10 + (i % per) * 110, y + (i // per) * 126
        sheet.alpha_composite(im.resize((96, 96), Image.NEAREST), (x, yy))
        d.text((x, yy + 100), (s[:14] + " " + slot.lower()), fill=(230, 230, 230, 255))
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
    ours = " painted by tools/paint_armour.py"
    icons["icons"] = [r for r in icons["icons"] if not r.get("thing", "").endswith(ours) or r["thing"].split(" (")[0] in SETS]
    head = {k: v for k, v in icons.items() if k != "icons"}   # the file's own layout: one row a line
    text = "{\n" + "".join(" %s: %s,\n" % (json.dumps(k), json.dumps(v, ensure_ascii=False)) for k, v in head.items())
    text += ' "icons": [\n' + ",\n".join("  " + json.dumps(r, ensure_ascii=False) for r in icons["icons"]) + "\n ]\n}\n"
    io.open(icons_path, "w", encoding="utf-8", newline="\n").write(text)
    if a.preview:
        for name, outfits in SHEETS.items():   # <prefix>-<sheet>.png
            todo = [o for o in outfits if all(x in layers for x in o[1])]
            if todo:
                preview(layers, pieces, a.preview + "-" + name + ".png", todo)
    print("painted:", ", ".join(layers))


if __name__ == "__main__":
    main()
