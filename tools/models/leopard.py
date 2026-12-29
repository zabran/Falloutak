"""The snow leopard of the zoo (TODO 77, the 231st): 0.8 blocks at the shoulder, 1.5 long and a tail as long as its body, as thick as an arm; smoky grey fur
with dark rosettes, a pale belly, small round ears, pale green eyes. It faces north (-Z).
    python -I tools/models/leopard.py      -> models/leopard.bbmodel, .png, build/models/leopard-*.gif + leopard-sheet.png"""
import math, os, random, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import Bone, Cube, Model, box, faces, loop, once, paint, write

R = random.Random(9)
FUR, PALE, SPOT, NOSE, EYE = (176, 172, 162), (222, 220, 212), (62, 58, 56), (150, 104, 100), (196, 232, 120)


def n(c, a=0.93, b=1.06):
    k = R.uniform(a, b)
    return tuple(v * k for v in c)


def ring(x, y, cx, cy, r): d = math.hypot(x - cx, y - cy); return r - 1.0 <= d <= r + 0.2 and (x + y * 2) % 5 != 0
def rosette(x, y): return any(ring(x, y, cx, cy, 2.4) for cx, cy in ((3, 3), (11, 2), (7, 8), (14, 8), (2, 12), (11, 13)))
def flank(x, y): return n(SPOT) if rosette(x, y) else n(tuple(FUR[i] + (PALE[i] - FUR[i]) * max(0, y - 9) / 7 for i in range(3)))
def back(x, y): return n(SPOT) if rosette(x, y) else n(FUR, 0.86, 0.98)
def belly(x, y): return n(PALE)
def limb(x, y): return n(SPOT) if (x % 6 in (2, 3) and y % 5 in (1, 2)) else n(FUR)
def paw(x, y): return n(SPOT) if y > 13 and x % 4 == 0 else n(PALE)
def tail(x, y): return n(SPOT) if y % 6 < 2 else n(FUR)
def head(x, y): return n(SPOT) if (x * 7 + y * 5) % 17 < 3 else n(FUR)
def face(x, y):
    if 4 <= y <= 6 and x in (1, 2, 3, 4, 11, 12, 13, 14): return (16, 18, 14) if y == 4 or x in (1, 14) or (x in (3, 12) and y == 5) else EYE
    if y in (9, 10) and 6 <= x <= 9: return NOSE
    if y == 12 and 5 <= x <= 10: return (70, 58, 56)
    return n(PALE) if y > 8 else head(x, y)


T = {k: box(*v) for k, v in dict(flank=(0, 0), back=(1, 0), belly=(2, 0), limb=(3, 0), paw=(0, 1), tail=(1, 1), head=(2, 1), face=(3, 1)).items()}
TEX = paint(64, {(0, 0): flank, (1, 0): back, (2, 0): belly, (3, 0): limb, (0, 1): paw, (1, 1): tail, (2, 1): head, (3, 1): face})
LEGS = {"fl": (-3, -8), "fr": (3, -8), "bl": (-3, 8), "br": (3, 8)}


def model():
    legs = []
    for k, (x, z) in LEGS.items():
        low = Bone(k + "_low", (x, 4.5, z), cubes=[Cube(k + "_shin", (x - 1.4, 1, z - 1.4), (x + 1.4, 5, z + 1.4), faces(T["limb"])),
                                                 Cube(k + "_paw", (x - 1.9, 0, z - 2.8), (x + 1.9, 1.6, z + 1.4), faces(T["paw"]))])
        legs.append(Bone(k, (x, 9, z), cubes=[Cube(k + "_thigh", (x - 1.8, 4, z - 2), (x + 1.8, 10, z + 2.2), faces(T["limb"]))], children=[low]))
    head = Bone("head", (0, 12, -11), cubes=[
        Cube("skull", (-3.4, 10, -17), (3.4, 16, -11), faces(T["head"], north=T["face"])),
        Cube("muzzle", (-1.9, 10, -19), (1.9, 12.8, -17), faces(T["belly"])), Cube("nose", (-0.9, 12, -19.3), (0.9, 13, -18.6), faces((56 + 0, 16, 58, 18))),
        Cube("ear_l", (-3.6, 15.5, -13.5), (-1.6, 17.3, -12.3), faces(T["head"])), Cube("ear_r", (1.6, 15.5, -13.5), (3.6, 17.3, -12.3), faces(T["head"]))])
    t2 = Bone("tail2", (0, 8, 18), rotation=(-22, 0, 0), cubes=[Cube("tail2", (-1.5, 6.5, 18), (1.5, 9.5, 26), faces(T["tail"]))], children=[Bone("tail3", (0, 8, 26), rotation=(-34, 0, 0), cubes=[Cube("tail3", (-1.7, 6.3, 26), (1.7, 9.7, 35), faces(T["tail"]))])])
    t1 = Bone("tail", (0, 11, 11), rotation=(30, 0, 0), cubes=[Cube("tail1", (-1.4, 9.6, 11), (1.4, 12.4, 19), faces(T["tail"]))], children=[t2])
    t2.origin = [0, 11, 19]
    for c in t2.cubes: c.frm[1] += 3; c.to[1] += 3; c.frm[2] += 1; c.to[2] += 1
    k3 = t2.children[0]
    k3.origin = [0, 11, 27]
    for c in k3.cubes: c.frm[1] += 3; c.to[1] += 3; c.frm[2] += 1; c.to[2] += 1
    return [Bone("body", (0, 9, 0), cubes=[
        Cube("chest", (-4, 6.5, -12), (4, 14, 0), faces(T["flank"], up=T["back"], down=T["belly"])),
        Cube("loins", (-3.6, 7.5, 0), (3.6, 13.6, 11), faces(T["flank"], up=T["back"], down=T["belly"])),
        Cube("ruff", (-3.4, 9, -13), (3.4, 14.4, -9), faces(T["belly"], up=T["back"]))], children=[head, t1] + legs)]


def gait(t, T_, swing, knee, bound=False):
    p = {}
    for k in LEGS:
        ph = (0 if k[0] == "f" else math.pi) if bound else (0 if k in ("fl", "br") else math.pi)
        p[k] = (-swing * math.sin(2 * math.pi * t / T_ + ph), 0, 0)
        p[k + "_low"] = (knee * max(0, -math.cos(2 * math.pi * t / T_ + ph)), 0, 0)   # the paw lifts while it comes forward
    return p


def tails(t, T_, a): return {"tail": (4, a * math.sin(2 * math.pi * t / T_), 0), "tail2": (0, a * math.sin(2 * math.pi * t / T_ - 0.8), 0), "tail3": (6, a * 1.3 * math.sin(2 * math.pi * t / T_ - 1.6), 0)}


REST = {k: (0, 0, 0) for k in ("body", "head", "fl", "fr", "bl", "br", "fl_low", "fr_low", "bl_low", "br_low")}
ANIM = {
    "idle": loop(8, 4.0, lambda t: ({"head": (2 * math.sin(math.pi * t / 2), 14 * math.sin(math.pi * t / 2), 0), **tails(t, 4.0, 14)}, {"body": {"position": (0, 0.2 * math.sin(math.pi * t), 0)}})),
    "walk": loop(8, 0.9, lambda t: ({**gait(t, 0.9, 26, 46), "head": (-4 + 2 * math.sin(4 * math.pi * t / 0.9), 0, 0), **tails(t, 0.9, 8)}, {"body": {"position": (0, 0.4 * abs(math.sin(2 * math.pi * t / 0.9)), 0)}})),
    "pounce": once(0.9, (0, REST, {"body": {"position": (0, 0, 0)}}),
                   (0.25, {**REST, "body": (-10, 0, 0), "fl": (-30, 0, 0), "fr": (-30, 0, 0), "bl": (34, 0, 0), "br": (34, 0, 0), "bl_low": (-40, 0, 0), "br_low": (-40, 0, 0)}, {"body": {"position": (0, -3, 1)}}),
                   (0.45, {**REST, "body": (16, 0, 0), "head": (-10, 0, 0), "fl": (70, 0, 0), "fr": (62, 0, 0), "bl": (-44, 0, 0), "br": (-44, 0, 0)}, {"body": {"position": (0, 7, -9)}}),
                   (0.9, REST, {"body": {"position": (0, 0, 0)}})),
    "spawn": once(0.8, (0, {**REST, "fl": (-70, 0, 0), "fr": (-70, 0, 0), "bl": (70, 0, 0), "br": (70, 0, 0)}, {"body": {"position": (0, -6, 0)}}), (0.8, REST, {"body": {"position": (0, 0, 0)}})),
    "death": once(1.2, (0, REST, {"body": {"position": (0, 0, 0)}}), (1.2, {**REST, "body": (0, 0, 88), "head": (-12, 0, 0), "fl": (-20, 0, 0), "fr": (18, 0, 0), "bl": (16, 0, 0), "br": (-18, 0, 0)}, {"body": {"position": (0, -5, 0)}}), hold=True),
}

if __name__ == "__main__":
    write(Model("leopard", TEX, model(), ANIM), "none: no picture of ours (presentation, notes, wiki); after the real snow leopard", sides=("walk", "pounce"), view=dict(yaw=150, pitch=20, scale=7, center=(0, 9, 4), size=(480, 300)))
