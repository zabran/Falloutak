"""The parts of a FIGURE that stand out from him (277; the 258th, Marek 12-30: *"3D models - yes, make it 3D. Players play in first person, so this is not issue, they only need to see it right in the character creation menu."*): the brims and crowns of his hats,
the bun, the ponytails, the twintails (*"hair - please add twintails"*). A brim cannot be painted on a skin's layer: it reads as a cap with stripes. Small item models as the genes' horns (`paint_genes.py`), in the colour he chose: the boxes painted in greys, the
item's own colour (`minecraft:dye`) laid on them; a box whose colour begins with "=" keeps its own (a ribbon, a tie).
    python tools/paint_looks.py
writes pack/assets/falloutak/{items,models/item,textures/item}/look/<name> and src/main/resources/data/lookparts.json (whose kind each is, where it hangs: `LookParts`); the plugin draws the same models in its menus (`FigureView`), which is also the preview:
    java ... cz.lollywood.falloutak.FigureView kinds <out.png>
Coordinates as there: pixels, y up from his soles, +z his front, -x his right; the head is x and z -4..4, y 24..32, his hair and a painted hat half a pixel further out; the eyes stand at y 28..29, the brows to 30: a brim goes over them.
WHERE: "head" turns with it round the neck; "hang" hangs down from its knot (its pivot), so it never goes into his back when he looks up.
The pictures looked at first: D:/LollyWood-work/mc-bot/looks-ref/sheet.png and looks-ref2/sheet.png (Wikipedia: a fedora, a bowler, a cowboy hat, a slouch hat, a cloche, a baseball cap, a sun hat, a bun, a ponytail, pigtails)."""
import io, json, math, os, random, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import paint_genes as G
from paint_genes import H, shade, pair

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
C = "DADADA"      # his colour: a grey a little under white, so that a light can lie on it (`LookParts` makes up for it)


# ---------------------------------------------------------------------------------------------- how the stuffs are painted: f(face, w, h, x, y, colour, random)
def felt(f, w, h, x, y, c, r):
    """A crown: smooth, its corners darker so that it reads round, a light along the upper edge."""
    if f in ("up", "down"):
        d = math.hypot((x + .5 - w / 2) / (w / 2), (y + .5 - h / 2) / (h / 2))
        return shade(H(c), (0.80 if d > 1.15 else 0.97 if d > .85 else 1.05) * r.uniform(.97, 1.03))
    e = abs(x + .5 - w / 2) / (w / 2)
    return shade(H(c), (0.80 if e > .85 else 0.95 if e > .6 else 1.02) * (1.08 if y == 0 and h > 1 else 1) * r.uniform(.97, 1.03))


def oval(cut=2, edge=1.12):
    """A brim: a thin plate, its corners cut off in steps (`cut` pixels), its rim lighter."""
    def f(face, w, h, x, y, c, r):
        at = min(x, w - 1 - x) + (min(y, h - 1 - y) if face in ("up", "down") else 0)
        if at < cut: return None
        if face not in ("up", "down"): return shade(H(c), edge * .95)
        rim = min(x, w - 1 - x, y, h - 1 - y) == 0 or at == cut
        return shade(H(c), (edge if rim else 0.94) * (0.7 if face == "down" else 1) * r.uniform(.97, 1.03))
    return f


def woven(cut):
    """Straw: a brim or a crown plaited, light and dark in turn."""
    ov = oval(cut) if cut is not None else felt
    def f(face, w, h, x, y, c, r):
        k = ov(face, w, h, x, y, c, r)
        return k and shade(k, 1.05 if (x + y) % 2 == 0 else 0.86)
    return f


def flat(f, w, h, x, y, c, r): return shade(H(c), r.uniform(.96, 1.03) * (0.9 if f in ("east", "west") else 1))


def strands(ragged=2, dark=0.0):
    """Hair falling: each strand its own shade, the ends uneven."""
    def f(face, w, h, x, y, c, r):
        q = random.Random(x * 7 + ord(face[0]))
        if face in ("up", "down"): return shade(H(c), q.uniform(.9, 1.08) * (0.7 if face == "down" else 1))
        if ragged and h > 3 and y >= h - q.randrange(ragged + 1): return None
        return shade(H(c), q.uniform(.80, 1.12) * (1.05 - dark * y / h))
    return f


def coil(f, w, h, x, y, c, r):
    """A bun: the hair wound round and round, from behind a spiral, a strand's shadow between the turns."""
    dx, dy = x + .5 - w / 2, y + .5 - h / 2
    d = max(abs(dx), abs(dy))
    turn = (math.atan2(dy, dx) / 6.283 + d) % 1
    return shade(H(c), (0.74 if turn < .28 else 1.1 if turn > .7 else .96) * r.uniform(.96, 1.04))


CREAM, TIE = "=E6E0D0", "=2A2622"
D = "555555"      # a ribbon: his hat's own colour, dark
# name: (part, kind, where, pivot (y, z), how much lower it hangs under a hat, its boxes x0 y0 z0 x1 y1 z1 colour how)
LOOKS = {
    "fedora": ("HEAD", "fedora", "head", (24, 0), 0, [
        (-7.5, 30, -7, 7.5, 30.5, 7, C, oval(3)), (-4.5, 29.6, 6.5, 4.5, 30.1, 8.5, C, oval(1)), (-4.5, 30.4, -8.5, 4.5, 30.9, -6.5, C, oval(1)),                                       # the brim, down in front and up behind
        (-5, 30.4, -5, 5, 31.6, 5, D, flat), (5, 30.5, -1.4, 5.4, 31.9, 1, D, flat),                                                                                            # the ribbon, its bow on the left
        (-4.8, 31.6, -4.8, 4.8, 33.8, 4.8, C, felt), (-4.3, 33.8, -4.6, -.6, 35.6, 3.9, C, felt), (.6, 33.8, -4.6, 4.3, 35.6, 3.9, C, felt), (-.6, 33.8, -4.6, .6, 35, 3, "A0A0A0", flat)]),   # the crown, pinched down the middle
    "bowler_hat": ("HEAD", "bowler hat", "head", (24, 0), 0, [
        (-6.5, 29.9, -6.5, 6.5, 30.4, 6.5, C, oval(3, 1.17)), *pair((5.8, 30.4, -3.6, 6.7, 31, 3.6, C, flat)),                                                               # a small brim rolled up at the sides
        (-5, 30.3, -5, 5, 31.3, 5, D, flat), (-4.8, 31.3, -4.8, 4.8, 33.2, 4.8, C, felt), (-4.2, 33.2, -4.2, 4.2, 34.4, 4.2, C, felt), (-3, 34.4, -3, 3, 35, 3, C, felt)]),
    "wide_hat": ("HEAD", "wide hat", "head", (24, 0), 0, [
        (-6.5, 30, -8, 6.5, 30.5, 8, C, oval(3)), *pair((6.3, 30.3, -5.5, 8, 30.8, 5.5, C, oval(1)), (7.7, 30.8, -4.5, 8.5, 31.9, 4.5, C, flat)),                        # a wanderer's: the wide brim turned up at the sides
        (-5, 30.4, -5, 5, 31.3, 5, D, flat), (-4.8, 31.3, -4.8, 4.8, 34, 4.8, C, felt), (-4.3, 34, -4.5, -.8, 35.5, 4.2, C, felt), (.8, 34, -4.5, 4.3, 35.5, 4.2, C, felt), (-.8, 34, -4.5, .8, 34.9, 3.4, "A0A0A0", flat)]),
    "sun_hat": ("HEAD", "sun hat", "head", (24, 0), 0, [
        (-8, 30, -8, 8, 30.5, 8, C, woven(4)), (-4.5, 29.6, 7.5, 4.5, 30.1, 9.5, C, woven(1)), (-4.5, 29.6, -9.5, 4.5, 30.1, -7.5, C, woven(1)), *pair((7.5, 29.6, -4.5, 9.5, 30.1, 4.5, C, woven(1))),  # wide and soft: its edge hangs
        (-5, 30.4, -5, 5, 31.6, 5, CREAM, flat), (-4.8, 31.6, -4.8, 4.8, 33.4, 4.8, C, woven(None)), (-3.9, 33.4, -3.9, 3.9, 34.1, 3.9, C, woven(None)),
        (-1.6, 30.5, -5.5, 1.6, 31.9, -5, CREAM, flat), (-1.3, 30.5, -8.2, -.2, 30.7, -5.4, CREAM, flat), (.3, 30.5, -7.4, 1.4, 30.7, -5.4, CREAM, flat)]),                    # the ribbon tied behind, its ends on the brim
    "cloche": ("HEAD", "cloche", "head", (24, 0), 0, [                                                                                                                         # the bell is painted; its edge turned out, low behind, and the round top
        (-5.5, 29.5, 4.4, 5.5, 30, 6.4, C, oval(1)), *pair((4.4, 28.5, .6, 6, 29, 5.2, C, flat), (4.4, 27.4, -4.8, 6, 27.9, .6, C, flat)), (-5.5, 26.7, -6.2, 5.5, 27.2, -4.4, C, oval(1)),
        (-4.1, 32.4, -4.1, 4.1, 33.3, 4.1, C, felt)]),
    "peaked_cap": ("HEAD", "peaked cap", "head", (24, 0), 0, [                                                                                                                 # the cap is painted; its peak and its round top
        (-4, 29.9, 4.4, 4, 30.4, 6.4, "B4B4B4", flat), (-4, 29.5, 6.2, 4, 30, 8.2, "B4B4B4", oval(1)), (-4.1, 32.4, -4.2, 4.1, 33.2, 3.8, C, felt), (-.5, 33.2, -.7, .5, 33.5, .3, C, flat)]),
    "bun": ("HAIR", "bun", "head", (24, 0), -5, [
        (-2.3, 30.6, -7.6, 2.3, 34, -4.2, C, coil), (-1.7, 30, -7.2, 1.7, 34.6, -4.3, C, coil), (-1.6, 31.2, -8.2, 1.6, 33.4, -7.6, C, coil), *pair((2.3, 31.2, -7, 2.8, 33.4, -4.6, C, coil))]),
    "high_ponytail": ("HAIR", "high ponytail", "hang", (31.6, -5), -5, [
        (-1.1, 30.7, -6, 1.1, 32.6, -4.4, TIE, flat), (-1.5, 30.9, -8, 1.5, 33.1, -5.9, C, strands(0)), (-1.8, 22.6, -8.3, 1.8, 31.4, -6.1, C, strands(1, .15)), (-1.2, 18.6, -7.8, 1.2, 23.6, -6.3, C, strands(2, .3))]),
    "tied_back": ("HAIR", "tied back", "hang", (26.6, -4.8), 0, [
        (-1.1, 25.9, -5.6, 1.1, 27.3, -4.4, TIE, flat), (-1.5, 20, -6.2, 1.5, 26.3, -4.1, C, strands(1, .15)), (-1, 16.4, -5.8, 1, 20.8, -4.3, C, strands(2, .3))]),
    "twintails": ("HAIR", "twintails", "hang", (30.8, -2.6), -4, pair(
        (4.3, 30, -3.4, 5.4, 31.6, -1.8, TIE, flat), (5.2, 28.6, -4.4, 7.6, 31.9, -1.4, C, strands(0)), (5, 19.4, -5.9, 7.4, 29.4, -3.2, C, strands(1, .15)), (5.3, 15.4, -5.4, 7, 20.4, -3.7, C, strands(2, .3)))),   # high on both sides, falling behind the shoulders
}


def main():
    out = lambda *p: os.path.join(G.ASSETS, *p)
    for d in (("items", "look"), ("models", "item", "look"), ("textures", "item", "look")):
        os.makedirs(out(*d), exist_ok=True)
        for f in os.listdir(out(*d)):
            if os.path.splitext(f)[0] not in LOOKS: os.remove(out(*d, f))      # one painted no more leaves the pack
    write = lambda path, o: io.open(path, "w", encoding="utf-8", newline="\n").write(json.dumps(o) + "\n")
    rows = []
    for name, (part, kind, where, pivot, low, boxes) in LOOKS.items():
        own = {b[:6] for b in boxes if b[6].startswith("=")}
        assert len({b[:6] for b in boxes}) == len(boxes), name
        m, im = G.model(name, [b[:6] + (b[6].lstrip("="),) + b[7:] for b in boxes], pivot, "look", lambda b: b not in own)
        im.save(out("textures", "item", "look", name + ".png"))
        write(out("models", "item", "look", name + ".json"), m)
        write(out("items", "look", name + ".json"), {"model": {"type": "minecraft:model", "model": "falloutak:item/look/" + name, "tints": [{"type": "minecraft:dye", "default": -7638187}]}})
        rows.append({"model": name, "part": part, "kind": kind, "where": where, "y": pivot[0], "z": pivot[1], "low": low})
    io.open(os.path.join(ROOT, "src", "main", "resources", "data", "lookparts.json"), "w", encoding="utf-8", newline="\n").write("[\n " + ",\n ".join(json.dumps(r) for r in rows) + "\n]\n")
    print(len(LOOKS), "parts of the look")


if __name__ == "__main__": main()
