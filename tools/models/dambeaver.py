"""The dam beaver (TODO 77, the 231st): as heavy as a big man, 1.7 blocks long with a flat scaly tail of another block, 0.9 high; dark wet fur, a blunt head,
two orange teeth as long as a finger, webbed hind feet. It faces north (-Z).
    python -I tools/models/dambeaver.py    -> models/dambeaver.bbmodel, .png, build/models/dambeaver-*.gif + dambeaver-sheet.png"""
import math, os, random, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import Bone, Cube, Model, box, faces, loop, once, paint, write

R = random.Random(12)
FUR, DARK, BELLY, SCALE, TOOTH, FEET = (104, 70, 42), (66, 44, 28), (134, 98, 64), (58, 52, 50), (222, 128, 36), (50, 42, 40)


def n(c, a=0.86, b=1.1):
    k = R.uniform(a, b)
    return tuple(v * k for v in c)


def fur(x, y): return n(DARK) if (x * 5 + (y // 3) * 4) % 9 == 0 else n(FUR)
def back(x, y): return n(FUR) if (x * 5 + (y // 2) * 3) % 8 == 0 else n(DARK)
def belly(x, y): return n(BELLY)
def scale(x, y): return (36, 32, 30) if y % 4 == 0 or (x + (y // 4) * 2) % 4 == 0 else n(SCALE)
def tooth(x, y): return (90, 50, 20) if x in (7, 8) else n(TOOTH, 0.94, 1.06)
def feet(x, y): return n(FEET) if x % 5 else (28, 24, 22)
def face(x, y):
    if y in (4, 5) and x in (2, 3, 12, 13): return (12, 10, 8)
    if y == 4 and x in (1, 14): return (200, 190, 170)
    return n(BELLY) if y > 10 else n(FUR)
def nose(x, y): return (28, 22, 20) if 2 <= y <= 6 and 4 <= x <= 11 else (60, 40, 30) if y == 12 else n(BELLY)


T = {k: box(*v) for k, v in dict(fur=(0, 0), back=(1, 0), belly=(2, 0), scale=(3, 0), tooth=(0, 1), feet=(1, 1), face=(2, 1), nose=(3, 1)).items()}
TEX = paint(64, {(0, 0): fur, (1, 0): back, (2, 0): belly, (3, 0): scale, (0, 1): tooth, (1, 1): feet, (2, 1): face, (3, 1): nose})
LEGS = {"fl": (-5, -7), "fr": (5, -7), "bl": (-6, 8), "br": (6, 8)}


def model():
    legs = []
    for k, (x, z) in LEGS.items():
        hind = k[0] == "b"
        w, f = (2.6, 6) if hind else (1.8, 3.4)
        legs.append(Bone(k, (x, 5.5, z), cubes=[Cube(k + "_leg", (x - w, 1, z - w), (x + w, 6.5, z + w), faces(T["fur"])), Cube(k + "_foot", (x - w - 0.4, 0, z - f), (x + w + 0.4, 1.4, z + 1.6), faces(T["feet"]))]))
    jaw = Bone("jaw", (0, 5.5, -13), cubes=[Cube("jaw", (-2.8, 4, -18.5), (2.8, 5.6, -12), faces(T["belly"])), Cube("teeth_low", (-1.3, 5.6, -19), (1.3, 7, -18.2), faces(T["tooth"]))])
    head = Bone("head", (0, 9, -11), cubes=[
        Cube("skull", (-4.8, 5.6, -18), (4.8, 13, -10), faces(T["fur"], up=T["back"], north=T["face"])),
        Cube("snout", (-3.2, 5.6, -20.5), (3.2, 10, -18), faces(T["belly"], up=T["fur"], north=T["nose"])),
        Cube("teeth", (-1.7, 2.8, -20.6), (1.7, 5.8, -19.6), faces(T["tooth"])),
        Cube("ear_l", (-5.4, 11.5, -12.5), (-3.8, 13.8, -11.3), faces(T["back"])), Cube("ear_r", (3.8, 11.5, -12.5), (5.4, 13.8, -11.3), faces(T["back"]))], children=[jaw])
    tail2 = Bone("tail2", (0, 3, 22), rotation=(6, 0, 0), cubes=[Cube("tail2", (-5.5, 2, 22), (5.5, 3.6, 31), faces(T["scale"]))])
    tail = Bone("tail", (0, 4, 14), rotation=(4, 0, 0), cubes=[Cube("tail1", (-3.6, 2.6, 13), (3.6, 5, 22.6), faces(T["scale"]))], children=[tail2])
    return [Bone("body", (0, 6, 0), cubes=[
        Cube("chest", (-6, 3, -11), (6, 13, 0), faces(T["fur"], up=T["back"], down=T["belly"])),
        Cube("rump", (-7.5, 2.4, 0), (7.5, 14.6, 13), faces(T["fur"], up=T["back"], down=T["belly"])),
        Cube("hump", (-5.5, 14.6, 1), (5.5, 16, 10), faces(T["back"])), Cube("root", (-5, 3, 12), (5, 9, 15.5), faces(T["back"]))], children=[head, tail] + legs)]


def gait(t, T_, a):
    return {k: (-a * math.sin(2 * math.pi * t / T_ + (0 if k in ("fl", "br") else math.pi)), 0, 0) for k in LEGS}


def lift(t, T_, a): return {k: {"position": (0, a * max(0, -math.cos(2 * math.pi * t / T_ + (0 if k in ("fl", "br") else math.pi))), 0)} for k in LEGS}   # up while it comes forward


REST = {k: (0, 0, 0) for k in ("body", "head", "jaw", "tail", "tail2", "fl", "fr", "bl", "br")}
ANIM = {
    "idle": loop(8, 3.0, lambda t: ({"head": (3 * math.sin(2 * math.pi * t / 3), 10 * math.sin(2 * math.pi * t / 3), 0), "tail": (0, 6 * math.sin(2 * math.pi * t / 3), 0), "jaw": (3 + 3 * math.sin(4 * math.pi * t / 3), 0, 0)}, None)),
    "walk": loop(8, 0.7, lambda t: ({**gait(t, 0.7, 30), "body": (0, 3 * math.sin(2 * math.pi * t / 0.7), 4 * math.sin(2 * math.pi * t / 0.7)), "tail": (0, -10 * math.sin(2 * math.pi * t / 0.7), 0), "head": (0, -3 * math.sin(2 * math.pi * t / 0.7), 0)},
                                    {**lift(t, 0.7, 1.8), "body": {"position": (0, 0.5 * abs(math.sin(2 * math.pi * t / 0.7)), 0)}})),
    "gnaw": once(0.9, (0, REST, None), (0.2, {**REST, "head": (16, 0, 0), "jaw": (-30, 0, 0)}, None), (0.35, {**REST, "head": (-14, 0, 0), "jaw": (0, 0, 0)}, None), (0.5, {**REST, "head": (6, 0, 10), "jaw": (-22, 0, 0)}, None),
                 (0.65, {**REST, "head": (-12, 0, -6), "jaw": (0, 0, 0)}, None), (0.9, REST, None)),
    "slap": once(0.8, (0, REST, None), (0.35, {**REST, "tail": (-46, 0, 0), "tail2": (-24, 0, 0)}, None), (0.45, {**REST, "tail": (6, 0, 0), "tail2": (6, 0, 0)}, None), (0.8, REST, None)),
    "spawn": once(0.8, (0, REST, {"body": {"position": (0, -12, 0)}}), (0.8, REST, {"body": {"position": (0, 0, 0)}})),
    "death": once(1.2, (0, REST, {"body": {"position": (0, 0, 0)}}), (1.2, {**REST, "body": (0, 0, 92), "head": (-14, 0, 0), "jaw": (-14, 0, 0), "fl": (16, 0, 0), "br": (-18, 0, 0)}, {"body": {"position": (0, 1, 0)}}), hold=True),
}

if __name__ == "__main__":
    write(Model("dambeaver", TEX, model(), ANIM), "none: no picture of ours (presentation, notes, wiki); after the real beaver, a big man in weight", sides=("walk", "slap"), view=dict(yaw=150, pitch=20, scale=7, center=(0, 7, 2), size=(480, 300)))
