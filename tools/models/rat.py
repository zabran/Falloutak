"""The brown rat of the old drift (the 283rd): the biggest wild ones weigh half a kilo and are 27 cm long without the tail; drawn half as big again, so that one sees what bites him. A pointed head
with round ears, a hunched back, a naked ringed tail as long as the rest. It faces north (-Z).
    python -I tools/models/rat.py    -> models/rat.bbmodel, .png, build/models/rat-*.gif + rat-sheet.png"""
import math, os, random, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import Bone, Cube, Model, box, faces, loop, once, paint, write

R = random.Random(7)
FUR, DARK, BELLY, SKIN = (98, 82, 64), (62, 52, 42), (150, 140, 126), (176, 132, 122)


def n(c, a=0.86, b=1.1):
    k = R.uniform(a, b)
    return tuple(v * k for v in c)


def fur(x, y): return n(DARK) if (x * 3 + y * 5) % 7 == 0 else n(FUR)
def back(x, y): return n(FUR) if (x * 5 + y * 3) % 6 == 0 else n(DARK)
def belly(x, y): return n(BELLY)
def skin(x, y): return n(SKIN, 0.78, 0.88) if y % 3 == 0 else n(SKIN)
def ear(x, y): return n(DARK) if x in (0, 15) or y in (0, 15) else n(SKIN)
def face(x, y): return (186, 120, 112) if 6 <= x <= 9 and 7 <= y <= 11 else n(BELLY) if y > 11 else n(FUR)
def side(x, y): return (12, 10, 10) if 5 <= x <= 8 and 4 <= y <= 7 else (210, 205, 195) if (x, y) == (6, 5) else n(BELLY) if y > 11 else n(FUR)
def tooth(x, y): return n((214, 176, 96), 0.94, 1.06)


T = {k: box(*v) for k, v in dict(fur=(0, 0), back=(1, 0), belly=(2, 0), skin=(3, 0), ear=(0, 1), face=(1, 1), side=(2, 1), tooth=(3, 1)).items()}
TEX = paint(64, {(0, 0): fur, (1, 0): back, (2, 0): belly, (3, 0): skin, (0, 1): ear, (1, 1): face, (2, 1): side, (3, 1): tooth})
LEGS = {"fl": (-1.5, -2.6), "fr": (1.5, -2.6), "bl": (-1.9, 2.8), "br": (1.9, 2.8)}


def model():
    legs = []
    for k, (x, z) in LEGS.items():
        hind = k[0] == "b"
        w, f = (0.8, 1.9) if hind else (0.5, 1.2)
        legs.append(Bone(k, (x, 2, z), cubes=[Cube(k + "_leg", (x - w, 0.4, z - w), (x + w, 2.6, z + w), faces(T["fur"])), Cube(k + "_foot", (x - w, 0, z - f), (x + w, 0.5, z + 0.6), faces(T["skin"]))]))
    jaw = Bone("jaw", (0, 2.4, -5), cubes=[Cube("jaw", (-0.7, 1.9, -7.6), (0.7, 2.4, -4.8), faces(T["belly"]))])
    head = Bone("head", (0, 3.2, -4), cubes=[
        Cube("skull", (-1.5, 2.2, -6.4), (1.5, 4.7, -3.6), faces(T["side"], up=T["back"], down=T["belly"], north=T["fur"], south=T["fur"])),
        Cube("snout", (-0.9, 2.3, -8.2), (0.9, 3.8, -6.4), faces(T["fur"], up=T["back"], down=T["belly"], north=T["face"])),
        Cube("teeth", (-0.35, 1.5, -8.0), (0.35, 2.4, -7.7), faces(T["tooth"])),
        Cube("ear_l", (-2.3, 4.1, -4.9), (-0.9, 5.7, -4.5), faces(T["ear"])), Cube("ear_r", (0.9, 4.1, -4.9), (2.3, 5.7, -4.5), faces(T["ear"]))], children=[jaw])
    tail2 = Bone("tail2", (0, 1.95, 10), rotation=(4, 0, 0), cubes=[Cube("tail2", (-0.3, 1.65, 9.8), (0.3, 2.25, 15.5), faces(T["skin"]))])
    tail = Bone("tail", (0, 2, 4.8), rotation=(8, 0, 0), cubes=[Cube("tail1", (-0.5, 1.5, 4.6), (0.5, 2.4, 10.2), faces(T["skin"]))], children=[tail2])
    return [Bone("body", (0, 2.5, 0), cubes=[
        Cube("chest", (-1.9, 1.3, -4.2), (1.9, 4.7, 0), faces(T["fur"], up=T["back"], down=T["belly"])),
        Cube("rump", (-2.4, 1.2, 0), (2.4, 5.5, 4.6), faces(T["fur"], up=T["back"], down=T["belly"])),
        Cube("hump", (-1.6, 5.5, 0.4), (1.6, 6, 3.6), faces(T["back"]))], children=[head, tail] + legs)]


def gait(t, T_, a): return {k: (-a * math.sin(2 * math.pi * t / T_ + (0 if k in ("fl", "br") else math.pi)), 0, 0) for k in LEGS}

def lift(t, T_, a): return {k: {"position": (0, a * max(0, -math.cos(2 * math.pi * t / T_ + (0 if k in ("fl", "br") else math.pi))), 0)} for k in LEGS}   # up while it comes forward


REST = {k: (0, 0, 0) for k in ("body", "head", "jaw", "tail", "tail2", "fl", "fr", "bl", "br")}
S = lambda t, T_, a: a * math.sin(2 * math.pi * t / T_)
ANIM = {
    "idle": loop(8, 2.0, lambda t: ({"head": (S(t, 1, 5), S(t, 2, 12), 0), "tail": (0, S(t, 2, 9), 0), "tail2": (0, S(t, 2, 12), 0), "jaw": (S(t, 0.5, 3), 0, 0)}, {})),
    "walk": loop(8, 0.4, lambda t: ({**gait(t, 0.4, 42), "body": (0, S(t, 0.4, 5), 0), "tail": (0, S(t, 0.4, -14), 0), "tail2": (0, S(t, 0.4, -18), 0)},
                                    {**lift(t, 0.4, 1.0), "body": {"position": (0, 0.25 * abs(math.sin(2 * math.pi * t / 0.4)), 0)}})),
    "lunge": once(0.5, (0, REST, {"body": {"position": (0, 0, 0)}}), (0.12, {**REST, "body": (-10, 0, 0), "jaw": (-32, 0, 0)}, {"body": {"position": (0, 0, 1.5)}}),
                  (0.25, {**REST, "body": (-24, 0, 0), "head": (16, 0, 0), "jaw": (-8, 0, 0), "fl": (-50, 0, 0), "fr": (-50, 0, 0)}, {"body": {"position": (0, 3, -4)}}), (0.5, REST, {"body": {"position": (0, 0, 0)}})),
    "spawn": once(0.4, (0, REST, {"body": {"position": (0, -5, 0)}}), (0.4, REST, {"body": {"position": (0, 0, 0)}})),
    "death": once(0.8, (0, REST, {"body": {"position": (0, 0, 0)}}), (0.8, {**REST, "body": (0, 0, 172), "head": (-18, 0, 0), "jaw": (-16, 0, 0), "fl": (24, 0, 0), "br": (-24, 0, 0), "tail": (-10, 20, 0)}, {"body": {"position": (0, 2.4, 0)}})),
}

if __name__ == "__main__":
    write(Model("rat", TEX, model(), ANIM), "none: no picture of ours (presentation, notes, wiki); after the brown rat, Rattus norvegicus", sides=("walk", "lunge"), view=dict(yaw=150, pitch=24, scale=18, center=(0, 3, 2), size=(480, 300)))
