"""Paint how a GENE looks on a body (TODO 273; the 249th and the 251st, Marek 12-29: *"at least the look/feshion genes + the parts should change how character looks in game"*; of the first sheet: *"several of them could probably only affect part of the body"*, *"the \"hair\" has hair over the hat"*, glows *"as a particle or light"*). Our own work, painted by script; every look mine, EXAMPLE.

THE RULE (the 251st, 276): a gene paints the BODY of the figure made in our own system (`SkinPaint`), a cover (`COVERS`), under his clothes, his hair and his hat; thick skin (chitin, bark) stands up on the second layer and his clothes go over it. What has a thickness (a ruff, leaves, locks) is a PART. A glow is light and sparks (`GeneLooks`), no paint.
SKINS: worn layers (Minecraft's equipment asset, as `paint_armour.py`'s) the plugin shows the others in his EMPTY armour slots: pack/assets/falloutak/equipment/gene_<skin>.json + its textures.
PARTS: small item models of boxes (horns, ears, a tail, wings) the plugin hangs on his head or his back with item displays: pack/assets/falloutak/{items,models}/gene/<part>.json + textures/item/gene/<part>.png.
    python tools/paint_genes.py [--preview <path prefix>]
The coordinates are the preview man's: pixels, y up from his soles, +z his front, -x his right; a head part turns round the neck (0, 24, 0), a back part round the shoulders (0, 24, 0), a tail round the hips (0, 12, 0).
The client turns an item display's model half round (its renderer's own 180 degrees), so the model is written turned: x and z against their signs.
The pictures looked at first (chitin: *"does not look at all as chitin"*): D:/LollyWood-work/mc-bot/genes-ref/sheet.png (iNaturalist: a cockroach, a stag beetle, a woodlouse, an owl, a bear): big smooth plates, one broad gloss, a pale rim."""
import argparse, io, json, math, os, random, sys

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from paint_armour import ASSETS, SIDES, Layer, faces, hexc as H, model_quads, render, shade  # noqa: E402
import paint_skins as S  # noqa: E402

ROUND = ("right", "front", "left", "back")
EYES = {(1, 3), (2, 3), (5, 3), (6, 3)}


# -------------------------------------------------------------------------------- where a dressed man's body shows
def forearm(L, c, y0=6, ragged=2, seed=1):
    """The forearm and the hand; `c(side, x, y)` the colour (None = nothing there). The upper edge ragged, as a sleeve's end or a coat thinning out."""
    r = random.Random(seed)
    for side in ROUND:
        for x in range(4):
            top = y0 + (r.randrange(ragged + 1) if ragged else 0)
            for y in range(top, 12):
                k = c(side, x, y)
                if k: L.px("arm", side, x, y, k, 0.05)
    for y in range(4):
        for x in range(4):
            k = c("bottom", x, 11)
            if k: L.px("arm", "bottom", x, y, k, 0.05)


def leafy(c, tip, vein, y0=6):
    """Leaves lying one over another down the forearm, each its own light edge and vein."""
    def f(side, x, y):
        at, m = y % 3, (x + (y // 3) * 2) % 4
        return H(vein) if m == 1 and at < 2 else H(tip) if at == 2 or m == 3 else H(c)
    def paint(top, legs): forearm(top, f, y0, 1)
    return paint


def straw(top, legs):
    """Straws out of the cuffs, over the hands."""
    r = random.Random(4)
    for side in ROUND:
        for x in range(4):
            for y in range(7 + r.randrange(2), 10 + r.randrange(3)): top.px("arm", side, x, y, shade(H("D9BE6A"), (0.72, 1.12, 0.95)[(x + y // 4) % 3]), 0.06)


SKINS = {"leaves": leafy("5E8C3C", "A9CC78", "D3E4AE"), "straw": straw}      # the few that lie OVER his clothes: what is thicker than cloth


# ------------------------------------------------------------------------------- on his body: the covers of his skin (`SkinPaint`)
def cover(base, tuft=None, noise=0.04, seed=1):
    """A whole body in the skin's own layout: `base(part, side, x, y)` its colour (None = his own skin stays), `tuft` what stands up from it on the second layer."""
    im, r = Image.new("RGBA", (64, 64), (0, 0, 0, 0)), random.Random(seed)
    for over, f in ((False, base), (True, tuft)):
        if not f: continue
        for part in S.PARTS:
            for side, (x0, y0, w, h) in S.faces(part, over).items():
                for y in range(h):
                    for x in range(w):
                        k = f(part, side, x, y)
                        if k: im.putpixel((x0 + x, y0 + y), shade(k, 1 + r.uniform(-noise, noise)))
    return im


def coat(c, spots=None, paw=None, seed=3, pale=1.3, tufts=0.4):
    """A coat of hair over all of his skin: strand by strand, paler round the mouth; on the cheeks, the nape and the arms some of it stands up."""
    r = random.Random(seed)
    col = {(p, s, x): (r.uniform(0.86, 1.1), r.randrange(3)) for p in S.PARTS for s in SIDES for x in range(8)}
    def f(part, side, x, y):
        k, off = col[(part, side, x)]
        b = H(paw) if paw and part[1:] in ("arm", "leg") and (y >= 9 or side == "bottom") else H(c)
        if part == "head" and side == "front" and y >= 5 and 2 <= x <= 5: b = shade(b, pale)
        if spots and (x + 2 * (y // 2)) % 4 == 1 and y % 2 == 0: return H(spots)
        at = (y + off) % 3
        return shade(b, k * (1.16 if at == 0 else 1.0 if at == 1 else 0.8))
    q = random.Random(seed + 40)
    stand = {(p, s, x, y) for p in S.PARTS for s in ROUND for x in range(8) for y in range(12) if q.random() < tufts and (p != "head" or s != "front" or x in (0, 7) and y > 3)}
    return cover(f, lambda p, s, x, y: shade(f(p, s, x, y), 1.12) if (p, s, x, y) in stand else None)


def tint(c, crease=None, share=0.0, sheen=None, seed=11):
    """A smooth skin of another colour; the figure's shades stay (`SkinPaint` keeps them), so here only a crease or a gleam."""
    r = random.Random(seed)
    def f(part, side, x, y):
        if sheen and r.random() < 0.06: return H(sheen)
        return H(crease) if crease and r.random() < share else H(c)
    return cover(f, noise=0.02)


def down(part, side, x, y):
    """Feathers one over another, two wide and three long, each row half a feather on."""
    row, at = y // 3, y % 3
    m = (x + row) % 2
    return (H("D6C096") if m == 0 else H("4A3826")) if at == 2 else shade(H("8C7252"), 1.12 if m == 0 else 0.8)


def sores():
    """The ghoul's: grey-green, the raw flesh in a few whole sores."""
    r, raw = random.Random(21), set()
    for part in S.PARTS:
        for side in ROUND:
            w, h = S.faces(part)[side][2:]
            for _ in range(2 if part in ("head", "body") else 1):
                x, y = r.randrange(w), r.randrange(4 if part == "head" else 2, h)
                raw |= {(part, side, x + dx, y + dy) for dx, dy in ((0, 0), (1, 0), (0, 1), (1, 1), (-1, 0)) if r.random() < 0.85}
    return cover(lambda p, s, x, y: (H("4A2224") if (p, s, x + 1, y) in raw and (p, s, x - 1, y) in raw else H("6A3230")) if (p, s, x, y) in raw else H("8A8C6C"))


def runs():
    """The Ropák's: oil that never dries, in runs downward, a rainbow on it here and there; his own skin between them."""
    r = random.Random(9)
    long = {(p, s, x): (r.randrange(0, 5), r.randrange(3, 13)) for p in S.PARTS for s in SIDES for x in range(8)}
    def f(part, side, x, y):
        a, n = long[(part, side, x)]
        if part == "head" and side == "front" and 1 < x < 6 and y < 7: return None
        if side in ROUND and not a <= y <= a + n and not (part.endswith("arm") and y > 8): return None
        return H(r.choice(("5A5478", "7A6A3E", "3E5A62"))) if r.random() < 0.09 else shade(H("2A2420"), 1.3 if x % 3 == 0 else 1.0)
    return cover(f)


def plates():
    """Chitin: on the face a plate on each cheek and along the jaw, the nape, the rest of it stays; over the trunk and the limbs whole plates, one light along each, the joints between them deep. The plates stand up on the second layer, the joints
    do not (276; the 255th, Marek: *"for the clothing on skin layer in case of thick skin of chitin, it would be made to armor layer"*: his clothes go over it, `SkinPaint`)."""
    deep, mid, soft, light = H("1C0C0A"), H("3A1A12"), H("5C2A1A"), H("8E5238")
    joint = lambda part, side, x, y: side in ROUND and (y in (3, 6, 9) or side in ("front", "back") and y < 6 and x in (3, 4) if part == "body" else y in (4, 5, 9)) if part != "head" else True
    def f(part, side, x, y):
        if part != "head":
            if side not in ROUND: return mid
            if joint(part, side, x, y): return deep
            w = S.faces(part)[side][2]
            lit = {"front": 1 if part != "larm" else 2, "right": 1, "left": 2, "back": 2}[side] if part != "body" else (1 if x < w / 2 else w - 2)
            first = y == 0 or joint(part, side, x, y - 1)
            return light if x == lit and not first else soft if first or abs(x - lit) == 1 and x < w - 1 else mid if 0 < x < w - 1 else shade(mid, 0.75)
        if side == "front": return deep if y == 7 else mid if x in (0, 7) and y >= 4 or x in (1, 6) and y == 6 else None
        if side in ("right", "left"):
            fore = x if side == "right" else 7 - x
            return None if y < 4 else deep if fore == 3 else light if (fore, y) in ((5, 5), (1, 5)) else soft if y == 4 else mid
        return mid if side == "bottom" or y >= 5 else None
    return cover(f, lambda p, s, x, y: None if joint(p, s, x, y) else f(p, s, x, y))


def woody():
    ridge, plate, crack, r = H("8A6E4C"), H("6A5034"), H("2E2014"), random.Random(5)
    off = {(p, s, x): r.randrange(6) for p in S.PARTS for s in SIDES for x in range(8)}
    return cover(lambda p, s, x, y: crack if x % 3 == 2 and (y + off[(p, s, x)]) % 6 else crack if (y + off[(p, s, x // 3)]) % 6 == 5 else H("93A86A") if (x * 7 + y * 11) % 41 == 0 else ridge if x % 3 == 0 else plate, lambda p, s, x, y: shade(ridge, 1.08) if x % 3 == 0 and (y + off[(p, s, 0)]) % 6 != 5 and (p != "head" or s != "front") else None, noise=0.07)


def stripes():
    """The fashion: a tiger's stripes in blue on his own skin, from the ears to the cheeks and round the arms and the legs."""
    ink = H("27407A")
    def f(part, side, x, y):
        if part == "head":
            if side == "front": return ink if y in (4, 6) and x in ((0, 1, 6, 7) if y == 6 else (0, 7)) else None
            return ink if side in ("right", "left") and y in (4, 6) or side == "back" and y == 6 else None
        return ink if side in ROUND and (y + (x // 2 if side in ("front", "back") else 0)) % 3 == 1 else None
    return cover(f)


def raccoon(part, side, x, y):
    """The black mask round the eyes and back to the ears, white over and under it (the eyes stand in row 3)."""
    if part != "head" or side not in ("front", "right", "left"): return None
    if side == "front": return None if not 2 <= y <= 5 else H("8C8A86") if x in (3, 4) else H("E8E6DF") if y in (2, 5) else H("26241F")
    fore = 7 - x if side == "right" else x
    return H("26241F") if y in (3, 4) and fore <= y - 2 else H("E8E6DF") if y == 5 and fore < 2 else None


def blush(part, side, x, y):
    if part != "head" or side not in ("front", "right", "left"): return None
    return H("D8433A") if y in (5, 6) and (x in (0, 1, 6, 7) if side == "front" else x == (7 if side == "right" else 0)) and not (side == "front" and y == 6 and x in (1, 6)) else None


def ball():
    """An eye: its ball and its pupil."""
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0)); im.putpixel((0, 0), H("F0C020")); im.putpixel((1, 0), H("181206"))
    return im


COVERS = {
    "fur": coat("6E4A2C"), "short_fur": coat("B08A58", paw="6A4A2C", seed=5, tufts=0.18), "dappled": coat("A9713F", spots="F0E2C2", seed=6, tufts=0.15), "white_hide": coat("E4E2DA", seed=7, pale=1.05), "feathers": cover(down, lambda p, s, x, y: down(p, s, x, y) if s in ROUND and p != "head" and y % 3 == 2 and (x + y // 3) % 2 == 0 else None),
    "chitin": plates(), "slime": tint("8FA86A", sheen="E2F2C4"), "green": tint("7FA35A", "6C8E4A", share=0.06), "hide": tint("7C6C5C", "5A4C40", share=0.16), "greasy": runs(), "bark": woody(), "leaves": tint("6E9C46", "5E8C3C", share=0.2),
    "nettle": cover(lambda p, s, x, y: H("DCEBC4") if (x * 3 + y * 5) % 7 == 0 else H("55803E")), "pale": tint("D6D2D8"), "red": tint("B0392E", "8E2A22", share=0.05), "pink": tint("F0A8A0", "E48E88", share=0.08), "necrosis": sores(), "pattern": stripes(), "mask": cover(raccoon),
    "cheeks": cover(blush), "slit": ball(),
}
DYES = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src", "main", "resources", "data", "skins")


def layers(name):
    top, legs = Layer("gene/" + name), Layer("gene/" + name + "/legs")
    SKINS[name](top, legs)
    return top.im, legs.im


def covers(im, legs):
    """Which slots a skin needs: h the head, c the chest (the trunk and the arms), l the trousers, f the feet."""
    seen = lambda pic, part: any(pic.getpixel((x0 + x, y0 + y))[3] for x0, y0, w, h in faces(part).values() for y in range(h) for x in range(w))
    return ("h" if seen(im, "head") else "") + ("c" if seen(im, "arm") or seen(im, "body") else "") + ("l" if seen(legs, "leg") or seen(legs, "body") else "") + ("f" if seen(im, "leg") else "")

# ---------------------------------------------------------------------------------------------------- the parts
def pair(*boxes):
    """Each box and its mirror on the other side."""
    return [m for b in boxes for m in (b, (-b[3],) + b[1:3] + (-b[0],) + b[4:])]


# how a box's faces are painted (its eighth value; none = a plain stuff): f(face, w, h, x, y, colour, random) -> a colour, None = nothing there
def plain(f, w, h, x, y, c, r): return shade(H(c), r.uniform(0.88, 1.1))


def gloss(f, w, h, x, y, c, r):
    """A beetle's shell: smooth and dark, rounded (dark toward its sides), one broad light high on it, a thin paler edge below."""
    if f in ("up", "down"): return shade(H(c), 1.35 if x in (w // 3, w // 3 + 1) else 1.0)
    if y == h - 1 and h > 2: return H("6A3820")
    round_ = 1.25 - 0.75 * abs(x + 0.5 - w / 2) / (w / 2)
    spot = f in ("north", "south") and y == 0 and w > 3 and x in (w // 3, w // 3 + 1) or f in ("east", "west") and y == 1 and x == w // 2
    return H("CFA084") if spot else shade(H(c), round_ * (1.25 if y <= 1 else 1.0 if y <= 3 else 0.8))


def case(f, w, h, x, y, c, r):
    """A wing case: long and smooth, a light down its length, fine ridges along it."""
    if f in ("up", "down"): return shade(H(c), 1.1)
    if f in ("east", "west"): return shade(H(c), 0.85)
    if y == h - 1: return shade(H(c), 0.6)
    return H("CFA084") if x == w // 2 and y in (1, 2) else shade(H(c), (1.55 if x == w // 2 else 0.78 if x in (0, w - 1) else 1.1) * (1.12 - 0.35 * y / h))


def locks(f, w, h, x, y, c, r):
    """Hair hanging down: each strand its own shade and its own length."""
    q = random.Random(x * 7 + ord(f[0]))
    if f in ("up", "down"): return shade(H(c), q.uniform(0.95, 1.15))
    if h > 3 and y >= h - q.randrange(3): return None
    return shade(H(c), q.uniform(0.78, 1.18) * (1.08 - 0.2 * y / h))


def leaf(f, w, h, x, y, c, r):
    """One leaf: its corners cut, a pale vein, the edge lighter."""
    mid = (w - 1) / 2
    if (x in (0, w - 1)) and (y in (0, h - 1) or h > 4 and y == h - 2) and w > 2: return None
    return shade(H(c), 1.42 if abs(x - mid) < 0.6 else 1.16 if x in (0, w - 1) or y == h - 1 else 0.94 + 0.08 * ((x + y) % 2))


def barky(f, w, h, x, y, c, r): return H("2E2014") if x % 3 == 2 and (y + x) % 5 else shade(H(c), 1.25 if x % 3 == 0 else r.uniform(0.9, 1.05))


def plume(f, w, h, x, y, c, r):
    """Feathers standing up close together: dark down the middle, pale at the edge."""
    return shade(H(c), 0.95 if f in ("up", "east", "west") else 0.4 if x == w // 2 else 1.3 if x == 0 else 0.85)


def straws(f, w, h, x, y, c, r):
    q = random.Random(x * 13 + ord(f[0]))
    return None if q.random() < 0.22 or y >= h - q.randrange(4) or y < q.randrange(2) else shade(H(c), q.choice((0.72, 0.95, 1.15)))


BONE, DARK, FUR, PINK, STEEL, BLACK, WHITE, SKIN = "D8CDB4", "6A5A44", "7A5434", "D8A090", "9AA0A6", "262420", "F2F0EA", "B08A78"
PARTS = {   # name: (where: head, back, tail; its boxes x0 y0 z0 x1 y1 z1 colour [how it is painted])
    "horns": ("head", pair((3, 31, -1, 6, 33, 1, DARK), (6, 31.5, -.75, 7.5, 35, .75, BONE), (6.5, 35, -.5, 7.3, 37, .5, BONE))),
    "antlers": ("head", pair((2, 32, -1, 3.2, 35, 0, DARK), (3, 34, -1.2, 6, 35, -.2, DARK), (5.5, 35, -1.2, 6.5, 40, -.2, BONE), (3.4, 35, -1, 4.2, 38, -.2, BONE), (6.5, 37, -1, 9, 37.8, -.2, BONE), (8.4, 37.8, -1, 9.1, 40, -.2, BONE))),
    "buds": ("head", pair((1.6, 32, 2, 2.8, 33.4, 3.2, BONE))),
    "tusks": ("head", pair((2, 25, 4.4, 3.2, 26.2, 6.8, BONE), (2.6, 26.2, 5.8, 3.4, 29, 6.8, BONE))),
    "fangs": ("head", pair((.8, 24.6, 4, 1.4, 25.8, 4.5, WHITE))),
    "ears": ("head", pair((1.4, 32, -.8, 4.6, 35, .4, FUR), (2, 35, -.7, 4, 36.8, .3, FUR), (2.2, 33, .4, 3.8, 35.6, .7, PINK))),
    "ears_big": ("head", pair((4, 28.6, -.5, 8, 31.4, .5, FUR), (4.6, 29.2, .5, 7.4, 30.8, .7, PINK))),
    "ears_elf": ("head", pair((4, 27, -1.2, 5, 29.6, .6, SKIN), (4.2, 28.6, -2.4, 4.9, 30.8, -.8, SKIN))),
    "beak": ("head", [(-1.5, 26, 4, 1.5, 28.4, 6, STEEL), (-1, 25.8, 6, 1, 27.6, 7.6, STEEL), (-.6, 25.2, 7.2, .6, 26.6, 8.2, STEEL)]),
    "snout": ("head", [(-1.8, 25.4, 4, 1.8, 28.2, 6.2, PINK), (-1.1, 26.2, 6.2, -.4, 27.2, 6.4, BLACK), (.4, 26.2, 6.2, 1.1, 27.2, 6.4, BLACK)]),
    "teeth": ("head", [(-1, 24.4, 4, -.1, 26, 4.6, "F0DCA0"), (.1, 24.4, 4, 1, 26, 4.6, "F0DCA0")]),
    "eyes": ("head", pair((.5, 30, 4.6, 1.7, 31.2, 5.5, "8A1414"), (2.3, 29.8, 4.6, 3.4, 30.9, 5.5, "8A1414"), (3.4, 27, 4.6, 4.2, 27.8, 5.4, "8A1414"))),
    "flowers": ("back", [(-3.4, 11.5, -3.3, 3.4, 25.2, -2.1, "6F9238", locks), (-3.8, 23.4, -3.6, 3.8, 25.8, -2.2, "7FA545", leaf)]      # down the back, as the gene says
                + [(x, y, -4.3, x + 1.7, y + 1.7, -3.2, k) for x, y, k in ((-3.6, 23, "F2D22E"), (-1.2, 24.2, "F7E05A"), (1.7, 23.2, "F2D22E"), (-2.5, 20.6, "F7E05A"), (.4, 21, "F2D22E"), (2.1, 19.4, "F7E05A"), (-3.2, 17.8, "F2D22E"), (-.8, 18.4, "F2D22E"), (1, 16.4, "F7E05A"), (-2.2, 15, "F7E05A"), (.2, 13.6, "F2D22E"))]),
    "mane": ("head", pair((4.6, 22.4, -4, 7.2, 31.4, 1.6, "E6CF8E", locks), (4.6, 30.6, -4.4, 6.2, 33.2, -.4, "F6E9B8", locks))         # round the face and behind it: the top of the head is his own
             + [(-6.4, 20.6, -7.2, 6.4, 32.8, -4.6, "E6CF8E", locks), (-4.4, 31.6, -6.4, 4.4, 34.2, -4.6, "F6E9B8", locks), (-4.8, 20.4, 2.2, 4.8, 23.8, 4.4, "F6E9B8", locks)]),
    "wreath": ("head", [(x, y, 4.7, x + 3, y + 3, 5.1, k, leaf) for x, y, k in ((-4.8, 29.8, "6E9C46"), (-1.6, 30.4, "7FB052"), (1.8, 29.8, "5E8A3C"))] + [(x, y, -5.1, x + 3, y + 3, -4.7, k, leaf) for x, y, k in ((-4.8, 30, "5E8A3C"), (-1.4, 29.4, "7FB052"), (1.8, 30.2, "6E9C46"))]
               + pair((4.7, 29.8, -4.6, 5.1, 32.8, -1.6, "7FB052", leaf), (4.7, 30.4, -1.4, 5.1, 33.4, 1.6, "6E9C46", leaf), (4.7, 29.6, 1.6, 5.1, 32.6, 4.6, "5E8A3C", leaf))),
    "clover": ("head", [(-.3, 32, -.3, .3, 37, .3, "5E8A3C")] + [(x, 37, z, x + 3, 37.4, z + 3, "5FA04A", leaf) for x, z in ((-3.1, .1), (.1, .1), (-3.1, -3.1), (.1, -3.1))]),
    "carapace": ("back", [(-4.7, 20.2, -4.3, 4.7, 24.9, -2.1, "42190F", gloss), (-3.4, 24.6, -3.6, 3.4, 25.6, -2.1, "42190F", gloss)]                         # a beetle's: the neck's shield, two wing cases, the seam between them
                 + pair((.15, 11.6, -4, 4.4, 20.6, -2.1, "4A1E14", case), (.15, 8.6, -3.6, 3.2, 11.8, -2.1, "42190F", case), (3.9, 23.6, -3, 8.9, 25.8, 3, "42190F", gloss), (8, 20.4, -2.8, 9.7, 24.4, 2.8, "3A160E", gloss))),
    "ruff": ("back", [(-4.6, 20.6, 2.1, 4.6, 25, 3.6, "6E4A2C", locks), (-4.8, 19.6, -3.8, 4.8, 25.4, -2.1, "6E4A2C", locks)] + pair((3.8, 23.4, -3, 6.6, 25.6, 2.8, "7A5434", locks))),
    "leaf_collar": ("back", [(-5.2, 18.6, 2.2, .2, 24.4, 2.5, "5E8C3C", leaf), (-.2, 18, 2.5, 5.2, 24.4, 2.8, "6E9C46", leaf), (-2.8, 20, 2.9, 2.8, 25, 3.2, "93BC62", leaf), (-5.2, 17.6, -2.6, .4, 24.6, -2.3, "6E9C46", leaf), (-.4, 17, -2.9, 5.2, 24.6, -2.6, "5E8C3C", leaf), (-2.8, 19.6, -3.3, 2.8, 25.4, -3, "93BC62", leaf)]
                    + pair((3.6, 25.1, -3.2, 9.4, 25.4, 3.2, "5E8C3C", leaf), (3.4, 25.6, -2.4, 7.4, 25.9, 2.4, "93BC62", leaf), (9.1, 20.6, -2.8, 9.4, 25.2, 2.8, "6E9C46", leaf))),
    "boughs": ("back", pair((3.9, 24.2, -2.8, 9.2, 26.6, 2.8, "6A5034", barky), (6.4, 26, -.7, 7.8, 32, .7, "6A5034", barky), (7.6, 28.4, -.5, 10.6, 29.4, .5, "6A5034", barky), (9, 28.8, -1.6, 12.4, 32.2, -1.2, "6E9C46", leaf), (5, 31, .4, 8.6, 34.4, .8, "5E8A3C", leaf), (9.6, 29.4, .8, 12.8, 32.2, 1.2, "7FB052", leaf))),
    "hump": ("back", pair((3.8, 23.4, -3.2, 9.3, 26, 3.2, "6A5A4A")) + [(-1.4, 13, -3.6, 1.4, 25.8, -2.1, "6A5A4A"), (-.5, 13.6, -5, .5, 27.2, -3.4, "2A221C", locks)]),
    "tufts": ("head", pair((2, 31.6, -.6, 5, 34.4, .5, "9C7C54", plume), (3, 34.2, -.4, 5.2, 36.4, .3, "8A6A44", plume), (4.2, 36.2, -.3, 5.4, 37.6, .2, "5A4430"))),
    "straw_collar": ("back", [(-4.4, 19.4, 2.1, 4.4, 26, 2.8, "D9BE6A", straws), (-4.4, 19, -2.8, 4.4, 26.4, -2.1, "D9BE6A", straws)] + pair((4, 24.8, -2.4, 9.2, 25.4, 2.4, "D9BE6A", straws))),
    **{"locks_" + n: ("head", pair((4.6, 24.4, -3.6, 5.6, 29.6, 1.4, c, locks), (3.6, 24.2, 3.2, 4.9, 28.6, 4.7, c, locks))                # hair of a colour, from under the hat's edge
       + [(-4.8, 18.6, -5.8, 4.8, 29.6, -4.6, c, locks)]) for n, c in (("teal", "2FB3A8"), ("white", "ECEAE4"), ("blue", "5C78D8"), ("moss", "5E8440"))},
    "head2": ("head", [(6, 23, -2.4, 11, 28, 2.6, "A9713F"), (7, 23.4, 2.6, 10, 25.6, 5, "C89462"), (7.8, 24.6, 5, 9.2, 25.6, 5.3, BLACK), (6.6, 26, 2.6, 7.6, 27, 2.8, BLACK), (9.4, 26, 2.6, 10.4, 27, 2.8, BLACK), (4.8, 27, -1, 6.4, 28.2, .2, "8A5A32"), (10.6, 27, -1, 12.2, 28.2, .2, "8A5A32"),
                       (7, 28, -1, 7.6, 31, -.4, BONE), (9.4, 28, -1, 10, 31, -.4, BONE), (5, 20, -1.6, 8.6, 24, 1.4, "A9713F")]),
    "tail_slim": ("tail", [(-.8, 11, -4, .8, 12.6, -2, FUR), (-.8, 7, -5, .8, 11.6, -3.6, FUR), (-.7, 4, -6.4, .7, 7.6, -4.8, FUR), (-.6, 3.4, -9, .6, 4.8, -6.2, FUR)]),
    "tail_bushy": ("tail", [(-1, 10.6, -4, 1, 12.6, -2, "9A5A2C"), (-1.8, 6, -6.4, 1.8, 11.6, -3.4, "9A5A2C"), (-1.5, 2.6, -8, 1.5, 6.6, -5, "9A5A2C"), (-1, 1.4, -8.6, 1, 3.2, -6.4, WHITE)]),
    "tail_flat": ("tail", [(-1.2, 10, -4, 1.2, 12, -2, FUR), (-2.6, 2, -5, 2.6, 10.6, -3.8, "3A322A")]),
    "tail_lion": ("tail", [(-3, 11, -4, -1.6, 12.4, -2, WHITE), (-4.4, 6.4, -6, -2.8, 11.8, -4.4, WHITE), (-6, 5, -9, -4.2, 7, -5.6, WHITE), (1.6, 11, -4, 3, 12.4, -2, WHITE), (2.8, 6.4, -6, 4.4, 11.8, -4.4, WHITE), (4.2, 5, -9, 6, 7, -5.6, "F6EFC8")]),
    "wings_skin": ("back", pair((1, 20, -3.4, 7, 23, -2.4, "6A4A44"), (6, 12, -3.4, 7.6, 23.6, -2.6, "4E3632"), (2.4, 12.6, -3.2, 6, 20, -2.7, "7E5A52"))),
    "wings_dark": ("back", pair((1, 19.6, -4.4, 6, 24.4, -2.6, "2A2A30"), (4, 9, -4.6, 8.4, 25, -3, "1E1E24"), (2, 6.6, -4.2, 5, 19.6, -3, "34343C"))),
    "wings_white": ("back", pair((1, 19.6, -4.4, 6, 24.4, -2.6, "EDEAE0"), (4, 9, -4.6, 8.4, 25, -3, "F7F5EE"), (2, 6.6, -4.2, 5, 19.6, -3, "DAD6CA"))),
}
PIVOT = {"head": 24, "back": 24, "tail": 12}


def painted(name, boxes=None):
    """Every face of every box at its own size, a texel a pixel of the man: [(box, face, picture)]. A thin leaf or curtain shows its two broad faces alone."""
    out, r = [], random.Random(name)
    for b in boxes or PARTS[name][1]:
        x0, y0, z0, x1, y1, z1, c = b[:7]
        how = b[7] if len(b) > 7 else plain
        nx, ny, nz = (max(1, round(v)) for v in (x1 - x0, y1 - y0, z1 - z0))
        size = {"south": (nx, ny), "north": (nx, ny), "east": (nz, ny), "west": (nz, ny), "up": (nx, nz), "down": (nx, nz)}      # south = his front
        if how is leaf: size = {k: v for k, v in size.items() if k in min((("east", "west"), x1 - x0), (("up", "down"), y1 - y0), (("south", "north"), z1 - z0), key=lambda t: t[1])[0]}
        for f, (w, h) in size.items():
            im = Image.new("RGBA", (w, h), (0, 0, 0, 0))
            for y in range(h):
                for x in range(w):
                    k = how(f, w, h, x, y, c, r)
                    if k: im.putpixel((x, y), k)
            out.append((b[:6], f, im))
    return out


def model(name, boxes=None, pivot=None, folder="gene", tinted=None):
    """The item model and its texture: the faces packed on shelves in one square picture. `tinted(box)`: does the item's own colour lie on it (`paint_looks.py`: his hats, his hair)."""
    faces_, (py, pz) = painted(name, boxes), pivot or (PIVOT[PARTS[name][0]], 0)
    for side in (16, 32, 64, 128):
        at, x, y, shelf = {}, 0, 0, 0
        for i in sorted(range(len(faces_)), key=lambda i: -faces_[i][2].height):
            w, h = faces_[i][2].size
            if x + w > side: x, y, shelf = 0, y + shelf, 0
            at[i] = (x, y); x += w; shelf = max(shelf, h)
        if y + shelf <= side: break
    else: raise SystemExit(name + ": too big a picture")
    tex, els = Image.new("RGBA", (side, side), (0, 0, 0, 0)), {}
    turned = {"south": "north", "north": "south", "east": "west", "west": "east", "up": "up", "down": "down"}
    for i, (b, f, im) in enumerate(faces_):
        tex.paste(im, at[i])
        x0, y0, z0, x1, y1, z1 = b
        fr, to = [8 - x1, 8 + y0 - py, 8 - z1 + pz], [8 - x0, 8 + y1 - py, 8 - z0 + pz]
        assert all(-16 <= v <= 32 for v in fr + to), (name, fr, to)
        e = els.setdefault(b, {"from": [round(v, 3) for v in fr], "to": [round(v, 3) for v in to], "faces": {}})
        u, v = at[i]
        uv = (u + im.width, v + im.height, u, v) if f in ("up", "down") else (u, v, u + im.width, v + im.height)      # the model stands turned half round, so its top and its bottom do too
        e["faces"][turned[f]] = {"uv": [round(k * 16 / side, 4) for k in uv], "texture": "#0", **({"tintindex": 0} if tinted and tinted(b) else {})}
    at = "falloutak:item/%s/%s" % (folder, name)
    return {"textures": {"0": at, "particle": at}, "elements": list(els.values())}, tex


def quads(name):
    """The same faces for the preview."""
    out = []
    for (x0, y0, z0, x1, y1, z1), f, im in painted(name):
        w, h = im.size
        p0, U, V, n = {"south": ((x0, y1, z1), (x1 - x0, 0, 0), (0, y0 - y1, 0), (0, 0, 1)), "north": ((x1, y1, z0), (x0 - x1, 0, 0), (0, y0 - y1, 0), (0, 0, -1)), "west": ((x0, y1, z0), (0, 0, z1 - z0), (0, y0 - y1, 0), (-1, 0, 0)),
                       "east": ((x1, y1, z1), (0, 0, z0 - z1), (0, y0 - y1, 0), (1, 0, 0)), "up": ((x0, y1, z0), (x1 - x0, 0, 0), (0, 0, z1 - z0), (0, 1, 0)), "down": ((x0, y0, z1), (x1 - x0, 0, 0), (0, 0, z0 - z1), (0, -1, 0))}[f]
        P = lambda a, b: tuple(p0[k] + a / w * U[k] + b / h * V[k] for k in range(3))
        for y in range(h):
            for x in range(w):
                c = im.getpixel((x, y))
                if c[3]: out.append(((P(x, y), P(x + 1, y), P(x + 1, y + 1), P(x, y + 1)), c, n))
    return out


SPARK = {"teal": "7FFFE0", "gold": "FFF2B0"}      # a glow is no paint: `GeneLooks` lights the place he stands on and lets sparks off him; here they are only drawn
SHOW = [("bands_3", "fur", ["ears", "ruff", "tail_slim"]), ("pond_1", "short_fur", ["ears", "tail_bushy", "fangs"]), ("traders_1", "dappled", ["antlers", "ears_big"]), ("d1_1", "chitin", ["carapace", "eyes"]), ("airmen_1", "feathers", ["tufts", "wings_dark"]),
        ("traders_2", "white_hide", ["mane", "tail_lion"]), ("bands_1", "hide", ["hump", "tusks"]), ("pond_2", "bark", ["boughs"]), ("traders_3", "leaves", ["leaf_collar"]), ("airmen_2", "nettle", []),
        ("bands_2", "straw", ["straw_collar"]), ("airmen_1", "necrosis", []), ("d1_2", "green", ["clover"]), ("pond_3", "slime", ["wings_skin"]), ("bands_1", "greasy", []),
        ("traders_1", "red", ["buds"]), ("d1_3", "pink", ["snout"]), ("cellar_2", "pale", []), ("airmen_3", "pattern", ["ears_elf"]), ("bands_3", "mask", ["tail_bushy"]),
        ("pond_1", "", ["locks_teal"]), ("traders_3", "", ["locks_white"]), ("airmen_1", "", ["locks_blue", "teeth", "tail_flat"]), ("bands_1", "", ["locks_moss"]), ("airmen_2", "cheeks", ["ears"]),
        ("traders_1", "", ["wreath"]), ("pond_2", "", ["flowers", "snout"]), ("d1_2", "slit", ["wings_white"]), ("cellar_1", "", ["glow teal"]), ("airmen_3", "", ["glow gold"])]


THICK = {"chitin": "cloth", "bark": "none"}      # the plugin's `GeneLooks.THICK`: his clothes go over the plates; the bark's gene lets him wear none


def man_seed(name): return sum(ord(c) for c in name) % 1000


def painted_men(rows):
    """Figures of the plugin's own painter (`SkinPaint`, compiled) with the covers on: [(seed, cover or "")] -> [(picture, what is worn over it)]."""
    import subprocess, tempfile
    java = os.path.join("C:/Users/Marek/.jdks/jdk-21.0.13+9", "bin", "java")      # the plugin's own Java, whatever JAVA_HOME says
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    cloth = {}
    with tempfile.TemporaryDirectory() as d:
        args = [a for i, (seed, c) in enumerate(rows) for a in (os.path.join(d, "%d.png" % i), str(seed), (c or "-") + ("!" if c in THICK else ""))]
        out = subprocess.run([java, "-cp", os.pathsep.join(os.path.join(root, *p) for p in (("build", "classes", "java", "main"), ("src", "main", "resources"))), "cz.lollywood.falloutak.SkinPaint", "one"] + args, check=True, capture_output=True, text=True).stdout
        for l in out.split("\n"):
            w = l.split()
            if w: cloth[int(w[0])] = {w[k]: (w[k + 1], w[k + 2]) for k in (1, 4, 7)}
        men = [Image.open(os.path.join(d, "%d.png" % i)).convert("RGBA").copy() for i in range(len(rows))]
    def layer(slot, name, colour):
        im = Image.open(os.path.join(ASSETS, "textures", "entity", "equipment", "humanoid_leggings" if slot == "Legs" else "humanoid", name + ".png")).convert("RGBA")
        k = H(colour)
        im = Image.merge("RGBA", [c.point(lambda v, m=m: v * m // 255) for c, m in zip(im.split()[:3], k[:3])] + [im.split()[3]])
        return (None, im) if slot == "Legs" else (im, None)
    return [(im, {s: layer(s, *v) for s, v in cloth.get(seed, {}).items()} if THICK.get(c) == "cloth" else {}) for im, (seed, c) in zip(men, rows)]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--preview", default="")
    ap.add_argument("--show", default="", help="only these skins, larger")
    a = ap.parse_args()
    out = lambda *p: os.path.join(ASSETS, *p)
    done = {name: layers(name) for name in SKINS}
    for name in SKINS:
        eq = {"humanoid": [{"texture": "falloutak:gene_" + name}]}
        if "l" in covers(*done[name]): eq["humanoid_leggings"] = [{"texture": "falloutak:gene_" + name}]
        for k, im in zip(eq, done[name]):
            os.makedirs(out("textures", "entity", "equipment", k), exist_ok=True)
            im.save(out("textures", "entity", "equipment", k, "gene_" + name + ".png"))
        io.open(out("equipment", "gene_" + name + ".json"), "w", encoding="utf-8", newline="\n").write(json.dumps({"layers": eq}, indent=2) + "\n")
    os.makedirs(DYES, exist_ok=True)
    for name, im in COVERS.items(): im.save(os.path.join(DYES, name + ".png"))
    for f in os.listdir(DYES):
        if os.path.splitext(f)[0] not in COVERS: os.remove(os.path.join(DYES, f))
    for d in (("textures", "item", "gene"), ("models", "item", "gene"), ("items", "gene")): os.makedirs(out(*d), exist_ok=True)
    for name in PARTS:
        m, im = model(name)
        im.save(out("textures", "item", "gene", name + ".png"))
        io.open(out("models", "item", "gene", name + ".json"), "w", encoding="utf-8", newline="\n").write(json.dumps(m) + "\n")
        io.open(out("items", "gene", name + ".json"), "w", encoding="utf-8", newline="\n").write(json.dumps({"model": {"type": "minecraft:model", "model": "falloutak:item/gene/" + name}}) + "\n")
    for d, keep in ((("equipment",), {"gene_" + n for n in SKINS}), (("textures", "entity", "equipment", "humanoid"), {"gene_" + n for n in SKINS}), (("textures", "entity", "equipment", "humanoid_leggings"), {"gene_" + n for n in SKINS if "l" in covers(*done[n])}),
                    (("items", "gene"), set(PARTS)), (("models", "item", "gene"), set(PARTS)), (("textures", "item", "gene"), set(PARTS))):      # a look painted no more leaves the pack
        for f in os.listdir(out(*d)):
            if (d[-1] == "gene" or f.startswith("gene_")) and os.path.splitext(f)[0] not in keep: os.remove(out(*d, f))
    print(len(COVERS), "covers under the clothes,", len(SKINS), "worn over them,", len(PARTS), "parts")
    if a.preview:
        cells = []
        shown = [t for t in SHOW if not a.show or t[1] in a.show.split(",")]
        for (man, skin, parts), (body, cloth) in zip(shown, painted_men([(man_seed(t[0]), t[1] if t[1] in COVERS else "") for t in shown])):
            on = covers(*done[skin]) if skin in SKINS else ""
            q = model_quads(body, None, None, {**cloth, **{{"h": "Head", "c": "Chest", "l": "Legs", "f": "Feet"}[k]: done[skin] for k in on}})
            for p in parts:
                if p.startswith("glow"):
                    r, c = random.Random(p), H(SPARK[p.split()[1]])
                    for _ in range(26):
                        turn, d, y = r.uniform(0, 6.28), r.uniform(5, 11), r.uniform(1, 34)
                        x, z = math.cos(turn) * d, math.sin(turn) * d
                        q.append((((x, y + 1, z), (x + 1, y + 1, z), (x + 1, y, z), (x, y, z)), c, (-0.35, 0.75, 0.55)))
                    q = [(k, tuple(min(255, round(v * 0.8 + l * 0.2)) for v, l in zip(col[:3], c)) + (255,), n) for k, col, n in q]
                else: q += quads(p)
            cells.append((skin + (" + " + ", ".join(parts) if parts else ""), [render(q, y, size=(34, 46), scale=9 if a.show else 6) for y in (25, 205)]))
        w, h = cells[0][1][0].size
        per = 5
        sheet = Image.new("RGBA", (per * (2 * w + 10) + 10, math.ceil(len(cells) / per) * (h + 20) + 10), (60, 64, 70, 255))
        d = ImageDraw.Draw(sheet)
        for i, (t, ims) in enumerate(cells):
            x, y = 10 + i % per * (2 * w + 10), 10 + i // per * (h + 20)
            d.text((x, y), t, fill=(230, 230, 230, 255))
            for k, im in enumerate(ims): sheet.alpha_composite(im, (x + k * w, y + 14))
        sheet.save(a.preview + ".png")


if __name__ == "__main__": main()
