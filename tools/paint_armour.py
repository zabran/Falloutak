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
    a, b, c = rows
    for x in range(4):
        L.px(part, "front", x, a, MX_WHITE, 0.05)
        L.px(part, "front", x, b, colour if 0 < x < 3 else MX_WHITE, 0.05)
        L.px(part, "front", x, c, MX_WHITE, 0.05)
    L.px(part, "right", 3, b, STEEL, 0.03)
    for side in ("left", "back"):
        L.ring(part, b, hexc("1E1A16"), sides=(side,))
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
    mx_knee(L, "leg", (5, 6, 7))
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
    # Marek 12-01: *"it is so big that it covers the eyes - they could not see with it"*: the dome ends above the brows (the
    # skins' brows on the face's row 2, the eyes on row 3; the outer box's rows are 1.25 px), the brim one row higher
    L.fill("head", ochre, sides=("right", "front", "left", "back"), rows=range(0, 2), noise=0.03)
    L.ring("head", 0, shade(ochre, 1.04), noise=0.03)
    L.ring("head", 1, shade(ochre, 0.9), noise=0.03)
    for y in range(8):   # the rib from the brow to the nape
        L.px("head", "top", 3, y, rib, 0.02)
        L.px("head", "top", 4, y, rib, 0.02)
    for side in ("front", "back"):
        L.px("head", side, 3, 0, rib, 0.02)
        L.px("head", side, 4, 0, rib, 0.02)
    L.speckle("head", grime, 0.07)
    L.speckle("head", scratch, 0.04, rows=range(0, 2))
    L.px("head", "front", 1, 0, shade(ochre, 0.72))   # a dent and a scrape
    L.px("head", "front", 6, 0, scratch)
    L.px("head", "right", 2, 0, shade(ochre, 0.75))
    # the brim, on the outer box: one row round (its row 1 = the dome's lower edge, above the brows), a shade darker
    L.ring("hat", 1, shade(ochre, 0.8), noise=0.04)
    L.speckle("hat", grime, 0.12, sides=("right", "front", "left", "back"), rows=range(1, 2))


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
        for y in range(5, 8):
            for x in range(4):
                L.px("arm", side, x, y, stitch if y in (5, 7) or x in (0, 3) else worn, 0.05)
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
    for y in range(5, 8):   # the knee pads
        for x in range(4):
            L.px("leg", "front", x, y, pad if 0 < x < 3 or y == 6 else hexc("3A3A3E"), 0.05)
    for side in ("right", "left", "back"):
        L.ring("leg", 6, belt, sides=(side,))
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
        for y in (5, 6):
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
    for y in range(5, 8):   # suede knee patches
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
    """Gambeson (ours; Tier I; `05b` §6: the improvised full armours): a thick jacket of old linen and blankets sewn in channels,
    laced up the front, a stand-up collar; quilted padded trousers."""
    linen, seam, lace, dirt = hexc("C8B48A"), hexc("8E7A56"), hexc("4A3A2A"), hexc("7A6A4A")
    L = top
    L.fill("body", linen, noise=0.06)
    for side in ("front", "back", "right", "left"):   # the channels
        w = faces("body")[side][2]
        for x in range(1, w, 2):
            for y in range(1, 11):
                L.px("body", side, x, y, seam, 0.05)
    for y in range(1, 11):   # laced up the front
        L.px("body", "front", 3 + y % 2, y, lace)
    L.ring("body", 0, shade(linen, 0.85))   # the collar
    L.ring("body", 11, seam)
    L.speckle("body", dirt, 0.08)
    for x in range(3, 5):
        for y in range(1, 3):
            L.px("body", "top", x, y, CLEAR)
    L.fill("arm", linen, sides=("right", "front", "left", "back", "top"), rows=range(0, 11), noise=0.06)
    for y in (1, 3, 5, 7, 9):
        L.ring("arm", y, seam)
    L.ring("arm", 10, shade(seam, 0.85))
    L.speckle("arm", dirt, 0.06, rows=range(0, 11))
    L = legs
    L.ring("body", 8, lace)
    for y in range(9, 12):
        L.ring("body", y, linen, noise=0.06)
    L.fill("leg", linen, sides=("right", "front", "left", "back", "top"), noise=0.06)
    for y in (2, 5, 8):
        L.ring("leg", y, seam)
    for y in range(12):
        L.px("leg", "right", 0, y, seam, 0.04)
    L.ring("leg", 11, shade(seam, 0.85))
    L.speckle("leg", dirt, 0.08)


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
    mx_knee(L, "leg", (4, 5, 6), colour=SIGN_RED)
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


def car_plate(L, part, side, x0, y0, w, h, paint, rivets=True):
    """A plate cut from an old car (`05b` §6: metal armour = riveted car-body plate): its paint faded and chipped to the steel,
    rusting at the chips, rivets along its top and bottom edges."""
    for y in range(h):
        for x in range(w):
            r, edge = L.r.random(), x in (0, w - 1) or y in (0, h - 1)
            c = STEEL if r < (0.14 if edge else 0.05) else (RUST if r < (0.2 if edge else 0.07) else paint)
            L.px(part, side, x0 + x, y0 + y, c, 0.05)
    if rivets and w >= 6:   # a big plate riveted along its edges, a small one by a single rivet
        for x in range(1, w, 3):
            L.px(part, side, x0 + x, y0, RIVET, 0.03)
            L.px(part, side, x0 + x, y0 + h - 1, RIVET, 0.03)
    elif rivets:
        L.px(part, side, x0 + 1, y0 + 1, RIVET, 0.03)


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
        car_plate(L, "leg", side, 0, 0, 4, 5, blue)
        car_plate(L, "leg", side, 0, 7, 4, 5, red)
    for x in range(4):   # the knee cops
        L.px("leg", "front", x, 5, STEEL, 0.05)
        L.px("leg", "front", x, 6, shade(STEEL, 0.8), 0.05)
    L.px("leg", "front", 1, 5, RIVET, 0.02)
    for side in ("left", "back"):
        for y in (2, 9):
            L.ring("leg", y, strap, sides=(side,))


SETS = {   # the set's name in armour.json -> (painter, its pieces' pictures' colours: main, second)
    "Raider Armor": (raider_armor, ("7A2A1E", "D2D0C6")),
    "Hard hat": (hard_hat, ("C8982E", "7A5E26")),
    "Leather Jacket": (leather_jacket, ("4A2E1E", "6E4A32")),
    "Work trousers with knee pads": (work_trousers, ("2E3A5A", "1A1A1C")),
    "Leather Armor": (leather_armor, ("7A5230", "8E6A48")),
    "Robes": (robes, ("6B3A2A", "A8946A")),
    "Gambeson": (gambeson, ("C8B48A", "8E7A56")),
    "Motorbike helmet": (motorbike_helmet, ("2A2A2A", "3A3A46")),
    "Vandal Armor": (vandal_armor, ("5E2418", "8E3A2E")),
    "Forged helmet": (forged_helmet, ("86867E", "6E6E68")),
    "Metal Armor": (metal_armor, ("86867E", "5A6C84")),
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
        ("Raider Armor", "Legs"): [(x, 8, MX_WHITE) for x in (4, 5, 10, 11)] + [(x, 9, MX_ORANGE) for x in (4, 5, 10, 11)],
        ("Hard hat", "Head"): [(7, y, H("E2C266")) for y in range(5, 10)] + [(5, 8, second), (10, 7, second)],
        ("Leather Jacket", "Chest"): [(9, 3, H("B4B4AC")), (9, 4, H("B4B4AC")), (8, 5, H("B4B4AC"))]
        + [(8, y, H("B4B4AC")) for y in range(6, 12)] + [(7, y, shade(main, 0.6)) for y in range(6, 12)]
        + [(x, 3, second) for x in (1, 2, 13, 14)] + [(x, 12, H("2E1C12")) for x in range(4, 12)],
        ("Work trousers with knee pads", "Legs"): [(x, y, second) for x in (4, 5, 10, 11) for y in (8, 9)]
        + [(x, 2, H("1E1A16")) for x in range(4, 12)] + [(7, 2, H("A8A8A0")), (8, 2, H("A8A8A0"))],
        ("Leather Armor", "Chest"): [(x, y, second) for x in (4, 5, 6) for y in (3, 4)]
        + [(x, 5, H("B08A3A") if x % 2 else H("4A301C")) for x in range(8, 11)]
        + [(x, y, second) for x in (5, 6, 9, 10) for y in (9, 10)] + [(x, 9, H("4A301C")) for x in (5, 6, 9, 10)],
        ("Leather Armor", "Legs"): [(x, y, second) for x in (4, 5, 10, 11) for y in (7, 8)] + [(x, 2, H("2A1C10")) for x in range(4, 12)],
        ("Robes", "Chest"): [(x, 10, second) for x in range(4, 12)] + [(x, 3, shade(main, 0.6)) for x in range(4, 12)] + [(7, 11, second), (7, 12, second)],
        ("Robes", "Legs"): [(x, 13, shade(main, 0.6)) for x in range(2, 14)],
        ("Gambeson", "Chest"): [(x, y, second) for x in (5, 7, 9) for y in range(4, 13)] + [(x, y, second) for x in (1, 2, 13, 14) for y in (5, 7)],
        ("Gambeson", "Legs"): [(x, y, second) for x in range(2, 14) for y in (5, 8, 11)],
        ("Motorbike helmet", "Head"): [(x, y, second) for x in range(4, 12) for y in (7, 8, 9)] + [(5, 7, H("6A6A74"))]
        + [(x, y, H("B8B4AA")) for x in (7, 8) for y in range(2, 6)] + [(7, 11, H("6A6A6A")), (8, 11, H("6A6A6A"))],
        ("Vandal Armor", "Chest"): torso(range(3, 8), H("8E3A2E")) + torso(range(9, 11), SIGN_BLUE) + [(x, 10, SIGN_WHITE) for x in range(5, 11)]
        + [(x, y, SIGN_RED if (x + y) % 2 else SIGN_WHITE) for x in (1, 2, 13, 14) for y in (3, 4, 5)],
        ("Vandal Armor", "Legs"): [(x, 8, MX_WHITE) for x in (4, 5, 10, 11)] + [(x, 9, SIGN_RED) for x in (4, 5, 10, 11)]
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


SHEETS = {   # the raider's, the archer's, the brawler's and the guard's outfits (arena-foes.json), on men of Jihlava's raider kinds
    "redrawn": [("d1_2", ["Raider Armor", "Hard hat"]), ("pond_1", ["Leather Jacket", "Work trousers with knee pads"]),
                ("bands_3", ["Leather Armor"])],
    "new": [("cellar_2", ["Robes"]), ("pond_2", ["Gambeson", "Forged helmet"]), ("d1_1", ["Raider Armor", "Motorbike helmet"]),
            ("cellar_3", ["Vandal Armor"]), ("bands_1", ["Metal Armor"])],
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
