"""The acid slug (TODO 77, the 231st): a slug the size of a horse, four blocks long, a man's chest high; its body in eight overlapping parts that ripple as it creeps,
four horns, the mantle's saddle, an amber foot of slime. It faces north (-Z).
    python -I tools/models/acidslug.py     -> models/acidslug.bbmodel, .png, build/models/acidslug-*.gif + acidslug-sheet.png"""
import math, os, random, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import Bone, Cube, Model, box, faces, loop, once, paint, write

R = random.Random(4)
SKIN, DARK, FOOT, HORN, MANTLE = (112, 126, 58), (64, 74, 34), (206, 146, 48), (148, 158, 92), (86, 96, 44)


def n(c, a=0.88, b=1.1):
    k = R.uniform(a, b)
    return tuple(v * k for v in c)


def back(x, y): return n(DARK) if (x * 3 + y * 5) % 11 < 3 or x in (7, 8) else n(SKIN)
def side(x, y): return n(FOOT, 0.9, 1.15) if y > 12 else n(DARK) if (x + y * 2) % 7 == 0 else n(tuple(SKIN[i] + (FOOT[i] - SKIN[i]) * max(0, y - 6) / 14 for i in range(3)))
def foot(x, y): return n(FOOT, 0.8, 1.2)
def mantle(x, y): return n(DARK) if (x - 8) ** 2 + (y - 8) ** 2 in range(20, 40) else n(MANTLE, 0.8, 1.15)
def horn(x, y): return (24, 22, 16) if y < 4 else n(HORN)
def skin(x, y): return n(DARK) if (x * 5 + y * 3) % 13 < 3 else n(SKIN)
def mouth(x, y): return (58, 40, 30) if 5 <= x <= 10 and 9 <= y <= 12 else n(SKIN)


A, S, F, M, H, O, K = box(0, 0), box(1, 0), box(2, 0), box(3, 0), box(0, 1), box(1, 1), box(2, 1)
TEX = paint(64, {(0, 0): back, (1, 0): side, (2, 0): foot, (3, 0): mantle, (0, 1): horn, (1, 1): mouth, (2, 1): skin})
# the parts from the head back: name, z from, z to, half width, height; each reaches LAP into the next, so nothing gapes as they ripple
PARTS = [("neck", -26, -17, 7, 12), ("p1", -17, -9, 9, 15), ("p2", -9, 0, 10.5, 18), ("p3", 0, 9, 11, 19), ("p4", 9, 18, 10, 17), ("p5", 18, 26, 8, 13), ("p6", 26, 33, 5.5, 9), ("tail", 33, 40, 3, 5)]
LAP = 3


def model():
    bones = []
    for name, a, b, w, h in PARTS:
        b2 = b if name == "tail" else b + LAP
        low, mid = h * 0.55, h * 0.84
        cubes = [Cube(name + "_foot", (-w - 1.5, 0, a), (w + 1.5, 1.6, b2), faces(F)),
                 Cube(name + "_low", (-w, 1, a), (w, low, b2), faces(S, up=K, down=F)),
                 Cube(name + "_mid", (-w * 0.86, low, a), (w * 0.86, mid, b2), faces(K, up=A)),
                 Cube(name + "_top", (-w * 0.58, mid, a), (w * 0.58, h, b2), faces(K, up=A))]
        kids = []
        if name in ("p1", "p2"):   # the mantle, a saddle over the shoulders
            cubes.append(Cube(name + "_mantle", (-w * 0.95, low * 0.8, a + (2 if name == "p1" else 0)), (w * 0.95, h + 1.2, b2), faces(M)))
        if name == "neck":
            horns = [Bone("horn" + s, (x, 10, -31), rotation=(-22, 0, z), cubes=[Cube("horn" + s, (x - 1, 10, -32), (x + 1, 21, -30), faces(H))]) for s, x, z in (("_l", -3.5, 14), ("_r", 3.5, -14))]
            horns += [Bone("feel" + s, (x, 4, -35), rotation=(-75, 0, z), cubes=[Cube("feel" + s, (x - 0.7, 4, -36), (x + 0.7, 8, -34), faces(H))]) for s, x, z in (("_l", -3, 16), ("_r", 3, -16))]
            kids = [Bone("head", (0, 5, -26), cubes=[Cube("head", (-5.5, 1, -34), (5.5, 9, -23), faces(S, up=A, down=F, north=O)), Cube("head_top", (-4, 9, -33), (4, 11, -23), faces(K, up=A)),
                                                      Cube("head_foot", (-6.5, 0, -34), (6.5, 1.6, -23), faces(F))], children=horns)]
        bones.append(Bone(name, (0, 0, (a + b) / 2), cubes=cubes, children=kids))
    return [Bone("body", (0, 0, 0), children=bones)]


def wave(t, T, amp):
    """A wave running forward along the foot, as a land snail's does: each part lifts a little after the one behind it, comes FORWARD (-Z) while it is up and stands while the body
    passes over it (the other way round it creeps backwards: `common.creep`)."""
    e = {}
    for i, (name, *_x) in enumerate(PARTS):
        ph = 2 * math.pi * (t / T + i * 0.17)
        e[name] = {"position": (0, amp * max(0, math.sin(ph)), amp * 0.8 * math.cos(ph))}
    return e


def horns(t, T, a): return {"horn_l": (a * math.sin(2 * math.pi * t / T), 0, a * 0.6 * math.cos(2 * math.pi * t / T)), "horn_r": (a * math.cos(2 * math.pi * t / T + 0.7), 0, -a * 0.6 * math.sin(2 * math.pi * t / T))}


ANIM = {
    "idle": loop(8, 4.0, lambda t: ({"head": (3 * math.sin(math.pi * t / 2), 8 * math.sin(math.pi * t / 2), 0), **horns(t, 4.0, 10)}, wave(t, 4.0, 0.5))),
    "walk": loop(12, 1.6, lambda t: ({"head": (2, 4 * math.sin(2 * math.pi * t / 1.6), 0), **horns(t, 1.6, 6)}, wave(t, 1.6, 1.8))),
    "rasp": once(0.9, (0, {"neck": (0, 0, 0), "head": (0, 0, 0)}, None), (0.35, {"neck": (24, 0, 0), "head": (18, 0, 0)}, None), (0.5, {"neck": (-10, 0, 0), "head": (-22, 0, 0)}, None), (0.9, {"neck": (0, 0, 0), "head": (0, 0, 0)}, None)),
    "spawn": once(1.0, (0, {}, {"body": {"position": (0, -14, 0)}}), (1.0, {}, {"body": {"position": (0, 0, 0)}})),
    "death": once(1.4, (0, {"body": (0, 0, 0), "head": (0, 0, 0), "horn_l": (0, 0, 0), "horn_r": (0, 0, 0)}, {"body": {"position": (0, 0, 0)}}),
                  (1.4, {"body": (0, 0, 74), "head": (-28, 10, 0), "horn_l": (-60, 0, 0), "horn_r": (-60, 0, 0)}, {"body": {"position": (0, 6, 0)}}), hold=True),
}

if __name__ == "__main__":
    write(Model("acidslug", TEX, model(), ANIM), "none: no picture of ours (presentation, notes, wiki); after a real grey slug, a horse in size", view=dict(yaw=150, pitch=22, scale=5, center=(0, 8, 2), size=(480, 300)))
