"""Paint the people's skins for their Mannequins (TODO 93; Marek 11-30: *"add more armors to make them look more like specific kind"*,
round Jihlava first): 64 x 64 Minecraft skins (the wide model) painted by script, our own work (no Mojang texture is copied), into
pack/assets/falloutak/textures/entity/people/<name>.png, which the plugin names as falloutak:entity/people/<name> (a Mannequin's
profile skin patch); and a preview sheet, each man from the front and the back, for the judging.

    python tools/paint_skins.py [--preview <png>] [--only cellar_1,d1_1]

The skin shows only where his armour does not cover him: the face and the hair, the hands, the trousers under a jacket, the boots.
"""
import argparse, os, random

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(os.path.dirname(HERE), "pack", "assets", "falloutak", "textures", "entity", "people")

# the box UV of the wide model: (u, v, w, h, d), and the overlay layer's origin
PARTS = {"head": ((0, 0, 8, 8, 8), (32, 0)), "body": ((16, 16, 8, 12, 4), (16, 32)),
         "rarm": ((40, 16, 4, 12, 4), (40, 32)), "larm": ((32, 48, 4, 12, 4), (48, 48)),
         "rleg": ((0, 16, 4, 12, 4), (0, 32)), "lleg": ((16, 48, 4, 12, 4), (0, 48))}


def faces(part, over=False):
    """{side: (x0, y0, w, h)} of a part's six faces (base layer, or the overlay)."""
    (u, v, w, h, d), o = PARTS[part]
    if over:
        u, v = o
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
            "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


def shade(c, k):
    return tuple(max(0, min(255, round(x * k))) for x in c[:3]) + (255,)


def hexc(s):
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


class Skin:
    def __init__(self, seed):
        self.im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
        self.r = random.Random(seed)

    def px(self, x, y, c, noise=0.06):
        k = 1 + self.r.uniform(-noise, noise)
        self.im.putpixel((x, y), shade(c, k))

    def fill(self, part, c, sides=None, over=False, rows=None, noise=0.06):
        """Paint the part's faces (all, or these sides), the side faces' rows from the top (rows = range) only."""
        for side, (x0, y0, w, h) in faces(part, over).items():
            if sides and side not in sides:
                continue
            for y in range(h):
                if rows is not None and side not in ("top", "bottom") and y not in rows:
                    continue
                for x in range(w):
                    self.px(x0 + x, y0 + y, c, noise)

    def at(self, part, side, x, y, c, over=False, noise=0.04):
        x0, y0, w, h = faces(part, over)[side]
        if 0 <= x < w and 0 <= y < h:
            self.px(x0 + x, y0 + y, c, noise)


# ------------------------------------------------------------------ the men (round Jihlava's kinds; every look mine, EXAMPLE)
TONES = {"pale": "E8C4A8", "fair": "D9A982", "tan": "B9825A", "brown": "8D5A3B", "grey": "B8A89A"}


def head(s, m):
    skin, hair = hexc(TONES[m["tone"]]), hexc(m["hair"])
    s.fill("head", skin)
    style = m.get("hair_style", "short")
    if style == "mohawk":   # the sides shaved to stubble, a strip down the middle from the brow to the nape
        for side in ("top", "back", "left", "right"):
            x0, y0, w, h = faces("head")[side]
            for y in range(h if side == "top" else 3):
                for x in range(w):
                    if s.r.random() < 0.3:
                        s.px(x0 + x, y0 + y, shade(hair, 1.25), 0.1)
        for y in range(8):
            s.at("head", "top", 3, y, hair); s.at("head", "top", 4, y, hair)
        for y in range(4):
            s.at("head", "back", 3, y, hair); s.at("head", "back", 4, y, hair)
        s.at("head", "front", 3, 0, hair); s.at("head", "front", 4, 0, hair)
    elif style != "shaved":
        s.fill("head", hair, sides=["top"])
        s.fill("head", hair, sides=["back"], rows=range(0, 7 if style == "long" else 5))
        s.fill("head", hair, sides=["left", "right"], rows=range(0, 4 if style == "long" else 2))
        for x in range(8):
            s.at("head", "front", x, 0, hair)
        s.at("head", "front", 0, 1, hair); s.at("head", "front", 7, 1, hair)
    else:
        for side in ("top", "back", "left", "right"):
            x0, y0, w, h = faces("head")[side]
            for y in range(h if side == "top" else 3):
                for x in range(w):
                    if s.r.random() < 0.35:
                        s.px(x0 + x, y0 + y, shade(hair, 1.2), 0.1)
    # the face: brows, eyes (looking a little inward), the nose's shadow, the mouth
    for x in (1, 2, 5, 6):
        s.at("head", "front", x, 2, shade(hair, 0.9))
    white, iris = (235, 235, 230, 255), hexc(m.get("eyes", "3B5A7A"))
    s.at("head", "front", 1, 3, white); s.at("head", "front", 2, 3, iris)
    s.at("head", "front", 5, 3, iris); s.at("head", "front", 6, 3, white)
    s.at("head", "front", 3, 4, shade(skin, 0.85)); s.at("head", "front", 4, 4, shade(skin, 0.85))
    for x in (2, 3, 4, 5):
        s.at("head", "front", x, 6, shade(skin, 0.6))
    for side in ("left", "right"):   # the ears
        s.at("head", side, 3, 3, shade(skin, 0.85)); s.at("head", side, 3, 4, shade(skin, 0.8))
    beard = m.get("beard")
    if beard:
        p = 0.45 if beard == "stubble" else 1.0
        for x in range(8):
            for y in (5, 7) if beard == "stubble" else (4, 5, 7):
                if (y >= 5 or x in (0, 1, 6, 7)) and s.r.random() < p:
                    s.at("head", "front", x, y, shade(hair, 1.0 if beard == "full" else 1.15))
            if beard == "full" and x in (0, 1, 6, 7):
                s.at("head", "front", x, 6, hair)
        for side in ("left", "right"):
            for x in range(8):
                for y in (6, 7):
                    if x >= 4 and s.r.random() < p:
                        s.at("head", side, x if side == "right" else 7 - x, y, hair)


def hat(s, m):
    if m.get("goggles"):   # welding goggles pushed up on the brow, their strap round the head
        strap, glass = (26, 24, 22, 255), (40, 52, 44, 255)
        for side in ("front", "back", "left", "right"):
            x0, y0, w, _ = faces("head", True)[side]
            for x in range(w):
                s.px(x0 + x, y0 + 1, strap, 0.05)
        for x in (1, 2, 5, 6):
            s.at("head", "front", x, 1, glass, over=True); s.at("head", "front", x, 2, strap, over=True)
        s.at("head", "front", 1, 1, (120, 140, 130, 255), over=True); s.at("head", "front", 5, 1, (120, 140, 130, 255), over=True)
    h = m.get("hat")
    if not h:
        return
    c = hexc(m.get("hat_colour", "8A1E1E"))
    if h == "rag_mouth":   # a rag over the mouth and nose, knotted behind
        s.fill("head", c, sides=["front"], over=True, rows=range(4, 8), noise=0.12)
        s.fill("head", c, sides=["left", "right"], over=True, rows=range(4, 7), noise=0.12)
        s.fill("head", c, sides=["back"], over=True, rows=range(4, 6), noise=0.12)
        s.at("head", "back", 3, 6, shade(c, 0.8), over=True); s.at("head", "back", 4, 6, shade(c, 0.8), over=True)
    elif h == "knit_cap":
        s.fill("head", c, sides=["top"], over=True, noise=0.1)
        s.fill("head", c, sides=["front", "back", "left", "right"], over=True, rows=range(0, 3), noise=0.1)
        for side in ("front", "back", "left", "right"):
            x0, y0, w, _ = faces("head", True)[side]
            for x in range(0, w, 2):
                s.px(x0 + x, y0 + 2, shade(c, 0.8), 0.05)
    elif h == "wide_hat":
        s.fill("head", c, sides=["top"], over=True, noise=0.08)
        s.fill("head", shade(c, 0.85), sides=["front", "back", "left", "right"], over=True, rows=range(0, 2), noise=0.08)
        for side in ("front", "back", "left", "right"):
            x0, y0, w, _ = faces("head", True)[side]
            for x in range(w):
                s.px(x0 + x, y0 + 1, hexc(m.get("band", "3A2A1A")), 0.05)


def torso(s, m):
    shirt = hexc(m["shirt"])
    s.fill("body", shirt)
    for a in ("rarm", "larm"):
        s.fill(a, shirt)
        s.fill(a, hexc(TONES[m["tone"]]), rows=range(10, 12))   # the hands
        s.fill(a, hexc(TONES[m["tone"]]), sides=["bottom"])
    pat = m.get("pattern")
    if pat == "camo":   # four-colour woodland blotches over the whole uniform [mine]
        cols = [hexc(c) for c in ("4A5A32", "2E3A22", "6E5A3A", "1E1E18")]
        for leg in ("rleg", "lleg"):
            s.fill(leg, hexc(m["trousers"]))   # the cloth under the blotches (the base layer is never see-through)
        for part in ("body", "rarm", "larm", "rleg", "lleg"):
            for side, (x0, y0, w, h) in faces(part).items():
                for y in range(h):
                    if part in ("rarm", "larm") and y >= 10 and side not in ("top", "bottom"):
                        continue
                    if part in ("rleg", "lleg") and y >= 9 and side not in ("top", "bottom"):
                        continue
                    for x in range(w):
                        if s.r.random() < 0.45:
                            s.px(x0 + x, y0 + y, s.r.choice(cols), 0.05)
    elif pat == "check":   # a checked flannel shirt
        dark = shade(shirt, 0.6)
        for part in ("body", "rarm", "larm"):
            for side, (x0, y0, w, h) in faces(part).items():
                for y in range(h):
                    if part != "body" and y >= 10 and side not in ("top", "bottom"):
                        continue
                    for x in range(w):
                        if (x // 2 + y // 2) % 2 == 0 or (y % 4 == 0):
                            s.px(x0 + x, y0 + y, dark, 0.05)
    elif pat == "hoodie":   # the hood on the shoulders, a front pocket
        s.fill("body", shade(shirt, 0.75), sides=["back"], rows=range(0, 3))
        for x in range(2, 6):
            for y in (7, 8, 9):
                s.at("body", "front", x, y, shade(shirt, 0.82))
        s.at("body", "front", 3, 1, (200, 200, 200, 255)); s.at("body", "front", 4, 2, (200, 200, 200, 255))   # its strings
    elif pat == "rags":   # mismatched patches
        for _ in range(9):
            part = s.r.choice(["body", "rarm", "larm", "rleg", "lleg"])
            side = s.r.choice(["front", "back", "left", "right"])
            x0, y0, w, h = faces(part)[side]
            c = hexc(s.r.choice(["2E3A5A", "7A2E22", "B8A070", "3A4A2A", "5A2E4A"]))
            px, py = s.r.randrange(w - 1), s.r.randrange(h - 4)
            for dy in range(3):
                for dx in range(2):
                    s.px(x0 + px + dx, y0 + py + dy, c, 0.08)
            s.px(x0 + px, y0 + py, (40, 34, 28, 255), 0.05)   # a stitch
    elif pat == "leather":   # a black leather jacket: the zip, the collar, studs on the shoulders
        for y in range(12):
            s.at("body", "front", 4, y, shade(shirt, 0.6))
        for x in (2, 3, 5, 6):
            s.at("body", "front", x, 0, shade(shirt, 1.6))
        for a in ("rarm", "larm"):
            x0, y0, w, h = faces(a)["top"]
            for x in range(w):
                for y in range(h):
                    if (x + y) % 2 == 0:
                        s.px(x0 + x, y0 + y, (168, 168, 160, 255), 0.05)
            for side in ("front", "back", "left", "right"):
                for x in (0, 2):
                    s.at(a, side, x, 0, (168, 168, 160, 255))
    if m.get("sash"):   # a torn strip of an old road vest worn across the chest, filthy: the motorway's sign
        c = hexc(m["sash"])
        for side, flip in (("front", False), ("back", True)):
            for y in range(12):
                x = round(y * 7 / 11)
                x = 7 - x if flip else x
                for dx in (0, 1):
                    xx = x + dx if not flip else x - dx
                    if 0 <= xx < 8 and s.r.random() < 0.9:
                        s.at("body", side, xx, y, shade(c, s.r.choice([1.0, 0.85, 0.6])), noise=0.1)
    if m.get("vest"):   # the motorway's hi-vis vest over the shirt: two silver stripes
        v = hexc(m["vest"])
        s.fill("body", v, sides=["front", "back", "left", "right"], rows=range(0, 12), noise=0.08)
        for side in ("front", "back", "left", "right"):
            x0, y0, w, _ = faces("body")[side]
            for y in (6, 9):
                for x in range(w):
                    s.px(x0 + x, y0 + y, (205, 210, 215, 255), 0.05)
        for y in range(4):   # open at the collar
            s.at("body", "front", 3, y, shirt); s.at("body", "front", 4, y, shirt)
    if m.get("coat"):   # a long coat over everything, its tails on the legs (the overlay)
        c = hexc(m["coat"])
        s.fill("body", c, noise=0.07)
        for a in ("rarm", "larm"):
            s.fill(a, c, rows=range(0, 10), noise=0.07)
        for leg in ("rleg", "lleg"):
            s.fill(leg, c, sides=["front", "back", "left", "right"], over=True, rows=range(0, 7), noise=0.07)
        for y in range(12):
            s.at("body", "front", 3, y, shade(c, 0.7)); s.at("body", "front", 4, y, shade(c, 0.85))
        for y in (3, 6, 9):
            s.at("body", "front", 4, y, hexc(m.get("buttons", "B87333")))
    if m.get("scarf"):
        sc = hexc(m["scarf"])
        s.fill("body", sc, sides=["front", "back", "left", "right"], over=True, rows=range(0, 2), noise=0.1)
        for y in (2, 3, 4):
            s.at("body", "front", 5, y, sc, over=True)
    belt = m.get("belt")
    if belt:
        s.fill("body", hexc(belt), sides=["front", "back", "left", "right"], rows=range(11, 12))
        s.at("body", "front", 3, 11, (150, 150, 140, 255)); s.at("body", "front", 4, 11, (150, 150, 140, 255))


def legs(s, m):
    tr, boots = hexc(m["trousers"]), hexc(m["boots"])
    for leg in ("rleg", "lleg"):
        if m.get("pattern") != "camo":
            s.fill(leg, tr)
        s.fill(leg, boots, rows=range(9, 12))
        s.fill(leg, shade(boots, 0.7), sides=["bottom"])
        s.fill(leg, tr, sides=["top"])
    if m.get("waders"):   # chest waders: rubber to the chest, two straps over the shoulders
        w = hexc(m["waders"])
        for leg in ("rleg", "lleg"):
            s.fill(leg, w, rows=range(0, 12), noise=0.05)
        s.fill("body", w, sides=["front", "back", "left", "right"], rows=range(5, 12), noise=0.05)
        for side in ("front", "back"):
            for y in range(5):
                s.at("body", side, 1, y, shade(w, 0.8)); s.at("body", side, 6, y, shade(w, 0.8))
    if m.get("torn"):   # the knees through the cloth
        for leg in ("rleg", "lleg"):
            s.at(leg, "front", 1, 5, hexc(TONES[m["tone"]])); s.at(leg, "front", 2, 5, hexc(TONES[m["tone"]]))


KINDS = {   # each kind's clothes (Marek 12-01 on the samples: *"Rest seems good."*)
    # the cellar gang (Jihlava's old town cellars): pale from below ground, dark hoodies, a red rag over the face (their red trim)
    "cellar": {"shirt": "33343A", "pattern": "hoodie", "trousers": "1E1E22", "boots": "2A2018", "hat": "rag_mouth",
               "hat_colour": "8E1C1C", "belt": "1A1A1A"},
    # the D1 tribe (the motorway's toll raiders; Marek 12-01 on the hi-vis vest: *"a bit comical for raiders"*): a black leather
    # jacket, a filthy torn strip of a road vest worn as a sash, welding goggles, a mohawk (their gold trim)
    "d1": {"shirt": "1E1E20", "pattern": "leather", "sash": "C89A1E", "goggles": True, "trousers": "3A3A36", "boots": "2A2018",
           "belt": "4A3A2A"},
    # the Pond raiders (Třešť's ponds): fishermen in chest waders and checked flannel, a blue knit cap (their blue trim)
    "pond": {"shirt": "3A5A8A", "pattern": "check", "trousers": "3E4A2E", "boots": "26301E", "waders": "3A4630", "hat": "knit_cap",
             "hat_colour": "2A3E7A"},
    # the Airmen (Jihlava's territorial battalion, Náměšť's helicopter base): the army's four-colour camouflage, short hair
    "airmen": {"eyes": "4A6A3A", "shirt": "56683E", "pattern": "camo", "trousers": "56683E", "boots": "1A1A1A", "belt": "2E3020"},
    # the traders (the salt road's caravans): a long duster, a scarf, a wide hat, copper buttons (their copper trim)
    "traders": {"shirt": "8A7A5A", "trousers": "4A3E30", "boots": "3A2818", "coat": "6E4E2E", "scarf": "A8502A", "hat": "wide_hat",
                "hat_colour": "5A442E", "belt": "2A1E14"},
    # a small band: whatever they found, patched and torn; no mark of their own
    "bands": {"shirt": "7A6A48", "pattern": "rags", "trousers": "3E3A44", "boots": "3A3026", "torn": True, "belt": "5A4A3A"},
}
FACES = {   # three men a kind: the face, the hair, the beard [mine]
    "cellar": [{"tone": "pale", "hair": "2A2420", "beard": "stubble"}, {"tone": "pale", "hair": "8A3A1E"},
               {"tone": "fair", "hair": "B89A5A", "beard": "stubble", "eyes": "5A4A2A"}],
    "d1": [{"tone": "tan", "hair": "1E1A16", "hair_style": "mohawk", "beard": "stubble"},
           {"tone": "fair", "hair": "5A3A1E", "hair_style": "mohawk", "beard": "full", "eyes": "4A6A3A"},
           {"tone": "brown", "hair": "1E1A16", "hair_style": "shaved", "eyes": "3A2A1E"}],
    "pond": [{"tone": "fair", "hair": "7A5A34", "beard": "stubble"}, {"tone": "tan", "hair": "8A8478", "beard": "full"},
             {"tone": "pale", "hair": "C8A868", "eyes": "4A7A9A"}],
    "airmen": [{"tone": "fair", "hair": "4A3A28"}, {"tone": "tan", "hair": "1E1A16", "beard": "stubble", "eyes": "3A2A1E"},
               {"tone": "pale", "hair": "B89A5A", "eyes": "4A7A9A"}],
    "traders": [{"tone": "brown", "hair": "1E1A16", "beard": "full", "eyes": "3A2A1E"}, {"tone": "fair", "hair": "8A8478", "beard": "full"},
                {"tone": "tan", "hair": "5A3A1E", "beard": "stubble"}],
    "bands": [{"tone": "fair", "hair": "4A3A2A", "hair_style": "long", "beard": "stubble"},
              {"tone": "tan", "hair": "1E1A16", "hair_style": "long", "beard": "full", "eyes": "3A2A1E"},
              {"tone": "pale", "hair": "8A3A1E", "eyes": "4A6A3A"}],
}
MEN = {f"{k}_{i + 1}": {**KINDS[k], **f} for k in KINDS for i, f in enumerate(FACES[k])}
# TODO 77, the Mývalové (round 8: an NPC people, the Pirates' uplift of raccoons; `09d` §1): three raccoon furs [mine]
RACCOONS = [{"fur": "8A8A84", "dark": "3A3836", "light": "DCD8CC", "mask": "1C1A18", "eye": "B8862E"},
            {"fur": "8E8474", "dark": "403830", "light": "D8CEB8", "mask": "201C18", "eye": "A87A2A"},
            {"fur": "6E6E6A", "dark": "2E2C2A", "light": "CCC8BC", "mask": "161514", "eye": "C0902E"}]
MEN.update({f"myvalove_{i + 1}": {"raccoon": True, **f} for i, f in enumerate(RACCOONS)})


def raccoon(s, m):
    """A Mýval (the Mývaloid's genes, `tables/genes.md`: the Masked face, the Clever paws, the Raccoon frame): grey fur, the black
    mask over the eyes wrapping round the sides, white brows over it and a white muzzle with the black nose, the eyes' night glint,
    the ears' tips on the crown's corners, black hands and feet, the ringed tail painted down the back and between the legs [mine]."""
    fur, dark, light, mask, eye = (hexc(m[k]) for k in ("fur", "dark", "light", "mask", "eye"))
    for part in ("head", "body", "rarm", "larm", "rleg", "lleg"):
        s.fill(part, fur, noise=0.08)
    for y in range(1, 12):   # the belly, paler
        for x in range(2, 6):
            s.at("body", "front", x, y, shade(light, 0.82), noise=0.06)
    for x in range(8):
        s.at("head", "front", x, 1, light)   # the white brows
        for y in (2, 3, 4):
            s.at("head", "front", x, y, mask)   # the mask
    for y in (2, 3, 4):   # the mask round the sides (the right face's x 7 and the left's x 0 meet the front)
        for x in (5, 6, 7):
            s.at("head", "right", x, y, mask)
        for x in (0, 1, 2):
            s.at("head", "left", x, y, mask)
    for x in (2, 5):
        s.at("head", "front", x, 3, eye)   # the night glint
    for y in (5, 6, 7):
        for x in range(2, 6):
            s.at("head", "front", x, y, light)   # the muzzle
    for x in (3, 4):
        s.at("head", "front", x, 5, mask)   # the nose
    for x in (0, 7):
        s.at("head", "front", x, 0, light)   # the ears' white tips at the crown's corners
    for x, y in ((0, 6), (1, 6), (0, 7), (1, 7), (6, 6), (7, 6), (6, 7), (7, 7)):
        s.at("head", "top", x, y, dark)   # the ears on the crown, toward the front
    for part in ("rarm", "larm", "rleg", "lleg"):   # the black hands (the clever paws) and feet
        s.fill(part, mask, rows=range(9, 12), noise=0.05)
        s.fill(part, mask, sides=("bottom",), noise=0.05)
    for y in range(5, 12):   # the ringed tail down the back
        for x in (3, 4):
            s.at("body", "back", x, y, mask if (y // 2) % 2 else light)
    for y in range(0, 8):   # and on between the legs (the right leg's inner edge at x 0 seen from behind, the left's at x 3)
        c = mask if (y // 2) % 2 == 0 else light
        s.at("rleg", "back", 0, y, c)
        s.at("lleg", "back", 3, y, c)


def paint(name, m):
    s = Skin(name)
    if m.get("raccoon"):
        raccoon(s, m)
        return s.im
    head(s, m)
    torso(s, m)
    legs(s, m)
    hat(s, m)
    return s.im


def preview(skins, path, scale=10):
    """Each man from the front and the back (the overlay over the base), side by side, his name under him."""
    def view(im, back):
        v = Image.new("RGBA", (16, 32), (0, 0, 0, 0))
        place = ({"head": (4, 0), "body": (4, 8), "larm": (0, 8), "rarm": (12, 8), "lleg": (4, 20), "rleg": (8, 20)} if back else
                 {"head": (4, 0), "body": (4, 8), "rarm": (0, 8), "larm": (12, 8), "rleg": (4, 20), "lleg": (8, 20)})
        for over in (False, True):
            for part, (px, py) in place.items():
                x0, y0, w, h = faces(part, over)["back" if back else "front"]
                face = im.crop((x0, y0, x0 + w, y0 + h))
                v.alpha_composite(face, (px, py))
        return v.resize((16 * scale, 32 * scale), Image.NEAREST)
    cell = 16 * scale * 2 + 3 * scale
    sheet = Image.new("RGBA", (cell * len(skins) + scale, 32 * scale + 4 * scale), (60, 64, 70, 255))
    d = ImageDraw.Draw(sheet)
    for i, (name, im) in enumerate(skins):
        x = scale + i * cell
        sheet.alpha_composite(view(im, False), (x, scale))
        sheet.alpha_composite(view(im, True), (x + 16 * scale + scale, scale))
        d.text((x, 32 * scale + 1.5 * scale), name, fill=(230, 230, 230, 255))
    sheet.save(path)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--preview", default="")
    ap.add_argument("--only", default="")
    a = ap.parse_args()
    os.makedirs(OUT, exist_ok=True)
    names = [n for n in MEN if not a.only or n in a.only.split(",")]
    done = []
    for n in names:
        im = paint(n, MEN[n])
        im.save(os.path.join(OUT, n + ".png"))
        done.append((n, im))
    if a.preview:
        preview(done, a.preview)
    print("painted:", ", ".join(names))


if __name__ == "__main__":
    main()
