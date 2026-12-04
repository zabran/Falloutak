"""The raven (TODO 77; Marek 12-04 (9): *"If you want proper bird models" - yes, I would base them on MC bats, they can be similar.*):
a Blockbench model for BetterModel, written by script, with its animations and preview pictures. Its stand-in without BetterModel is
a bat, which it is built like.

    python -I tools/models/raven.py    -> models/raven.bbmodel, models/raven.png, build/models/raven-*.gif + raven-sheet.png

Size: a common raven's ~60 cm from beak to tail and ~1.2 m across the wings (Wikipedia, Common raven) at 16 pixels a block: 10
pixels long, 20 across [the proportions mine, after a real raven: the heavy arched beak, the shaggy throat, the long fingered
primaries, the wedge tail, the glossy black with a blue-purple sheen]. It faces north (-Z). Built as Minecraft's bat is: a body with
the head in front, the wings of two parts modelled SPREAD (26 pixels across, 16 long: a raven's span is twice its length) (the arm, the hand of four fingered primaries), the feet below; a wedge tail.
It is met in the air (the flocks circle), so its idle is a glide and its walk the flapping flight; idle_fly and walk_fly the same
(BetterModel's own names for a flyer). Animations: idle (the glide, a slow sway), walk (the flapping flight), land (it flares and
lands, the wings folded), peck (on the ground, jabbing at what lies there), spawn (it takes off from the ground), death (it tumbles).
"""
import math, os, random, sys
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from bbmodel import Bone, Cube, Model, render

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

# ------------------------------------------------------------------ the texture: 64 x 64, regions of 16 x 16 (the head's side 3 x 3)
BLACK, SHEEN, GLOSS = (20, 20, 27), (44, 46, 72), (58, 52, 84)
BELLY, HACKLE = (24, 24, 30), (40, 40, 50)
UNDER, SHAFT = (46, 46, 54), (30, 30, 36)
BEAK, BRISTLE, FOOT, GLINT = (12, 12, 14), (30, 30, 36), (18, 18, 20), (88, 84, 96)


def texture():
    rnd = random.Random(31)
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = im.load()

    def fill(x0, y0, f, w=16, h=16):
        for y in range(h):
            for x in range(w):
                px[x0 + x, y0 + y] = tuple(max(0, min(255, int(v))) for v in f(x, y)) + (255,)

    def noise(c, k=0.08):
        n = rnd.uniform(1 - k, 1 + k)
        return tuple(v * n for v in c)

    def back(x, y):        # A: the back, glossy black, the feathers' edges catching a blue-purple sheen
        if (x + 2 * y) % 7 == 0:
            return noise(SHEEN)
        if (x * 5 + y) % 13 == 0:
            return noise(GLOSS)
        return noise(BLACK)

    def belly(x, y):       # B: the belly and the throat, duller black, the shaggy hackles at the top
        if y < 6 and x % 3 == 1 and rnd.random() < 0.7:
            return noise(HACKLE)
        return noise(BELLY)

    def wing(x, y):        # C: the wing's upper side, black, the sheen along the feathers
        if x % 3 == 0:
            return noise(SHEEN, 0.06)
        if y % 5 == 4:
            return noise(GLOSS, 0.05)
        return noise(BLACK)

    def under(x, y):       # D: the wing's underside, the flight feathers dark grey, their shafts darker
        return noise(SHAFT if x % 4 == 1 else UNDER, 0.05)

    def side(x, y):        # E (3 x 3): the head's side, black, the eye's glint in the middle of the top row
        return GLINT if (x, y) == (1, 0) else noise(BLACK, 0.04)

    def head(x, y):        # F: the crown, the nape, black with a little sheen
        return noise(SHEEN if (x + y) % 6 == 0 else BLACK)

    def beak(x, y):        # G: the heavy black beak, the bristles at its base
        return noise(BRISTLE if y < 3 else BEAK, 0.04)

    def feet(x, y):        # H: the black legs and toes
        return noise(FOOT, 0.04)

    for i, f in enumerate((back, belly, wing, under)):
        fill(16 * i, 0, f)
    fill(16, 16, head)
    fill(32, 16, beak)
    fill(48, 16, feet)
    fill(0, 16, side, 3, 3)                             # after the others: its own small region
    return im


A, B, C, D = (0, 0, 16, 16), (16, 0, 32, 16), (32, 0, 48, 16), (48, 0, 64, 16)
E, F, G, H = (0, 16, 3, 19), (16, 16, 32, 32), (32, 16, 48, 32), (48, 16, 64, 32)


def all_faces(r):
    return {f: list(r) for f in ("north", "south", "east", "west", "up", "down")}


def faces(north, south, east, west, up, down):
    return {"north": list(north), "south": list(south), "east": list(east), "west": list(west), "up": list(up), "down": list(down)}


def flat(up, down, edge):
    """A feather's plate: its upper side, its underside, its edges."""
    return {"up": list(up), "down": list(down), "north": list(edge), "south": list(edge), "east": list(edge), "west": list(edge)}


def wing_bone(s):
    """s -1 = its left (west, -X), +1 = its right. Spread level as Minecraft's bat's: the arm from the shoulder, then the hand, a base
    plate and four primaries fanned out behind each other with slots between their tips (the raven's fingers)."""
    side = "r" if s > 0 else "l"

    def box(x0, y0, z0, x1, y1, z1):
        return (min(s * x0, s * x1), y0, z0), (max(s * x0, s * x1), y1, z1)

    feathers = [Cube("hand_" + side + "_base", *box(6.5, 4.8, -1.6, 8.5, 5.2, 2.6), flat(C, D, C))]
    for k, (z0, z1, x1) in enumerate(((-1.6, -0.7, 12.6), (-0.5, 0.4, 13.3), (0.6, 1.5, 12.9), (1.7, 2.6, 11.7))):
        feathers.append(Cube("primary_%s%d" % (side, k + 1), *box(8.5, 4.8, z0, x1, 5.2, z1), flat(C, D, C)))
    hand = Bone("hand_" + side, (s * 6.5, 5, 0), cubes=feathers)
    return Bone("wing_" + side, (s * 1.5, 5, 0), cubes=[Cube("arm_" + side, *box(1.5, 4.75, -1.8, 6.5, 5.25, 2.6), flat(C, D, C))],
                children=[hand])


def model():
    head = Bone("head", (0, 5, -3), cubes=[
        Cube("skull", (-1.5, 4, -6), (1.5, 7, -2.5), faces(F, F, E, E, F, B)),
        Cube("beak", (-0.75, 4.25, -8.5), (0.75, 5.75, -6), all_faces(G)),        # heavy, as long as the skull
        Cube("hook", (-0.5, 3.9, -8.75), (0.5, 4.35, -7.9), all_faces(G)),         # its arched tip
        Cube("hackles", (-1.25, 3.4, -5.6), (1.25, 4.3, -3), all_faces(B)),        # the shaggy throat
    ])
    tail = Bone("tail", (0, 4, 3.5), cubes=[                                         # the wedge: the middle feathers longest
        Cube("tail_mid", (-0.75, 3.7, 3.5), (0.75, 4.3, 7.4), flat(A, D, A)),
        Cube("tail_l", (-1.9, 3.7, 3.5), (-0.75, 4.3, 6.6), flat(A, D, A)),
        Cube("tail_r", (0.75, 3.7, 3.5), (1.9, 4.3, 6.6), flat(A, D, A)),
    ])
    legs = []
    for s, name in ((-1, "leg_l"), (1, "leg_r")):
        x0, x1 = (-1.25, -0.25) if s < 0 else (0.25, 1.25)
        legs.append(Bone(name, (s * 0.75, 2.5, 1.5), cubes=[
            Cube(name, (x0, 0.3, 1), (x1, 2.6, 2), all_faces(H)),
            Cube(name + "_toes", (x0 - 0.25, 0, -0.2), (x1 + 0.25, 0.4, 2.3), all_faces(H))]))
    body = Bone("body", (0, 4, 0), cubes=[
        Cube("torso", (-1.5, 2.5, -3), (1.5, 5.5, 3.5), faces(B, A, A, A, A, B)),
    ], children=[head, wing_bone(-1), wing_bone(1), tail] + legs)
    return [body]


def kf(x, y, z):
    """A keyframe's rotation from the turn I mean (x raises the front, y turns left seen from above, z rolls; on a wing +z on the
    right one and -z on the left one raise the tips): Blockbench's animator applies (-x, -y, +z)."""
    return (-x, -y, z)


def pose(p, t, extra=None):
    out = {}
    for b, r in p.items():
        out.setdefault(b, {}).setdefault("rotation", []).append((t, kf(*r)))
    for b, d in (extra or {}).items():
        for ch, v in d.items():
            out.setdefault(b, {}).setdefault(ch, []).append((t, v))
    return out


def merge(*poses):
    out = {}
    for p in poses:
        for b, chans in p.items():
            for ch, keys in chans.items():
                out.setdefault(b, {}).setdefault(ch, []).extend(keys)
    return out


BONES = ("body", "head", "tail", "leg_l", "leg_r", "wing_l", "wing_r", "hand_l", "hand_r")


def spread(up=0.0, hand=0.0):
    """Both wings raised by {@code up} degrees from level (down if negative), the hands by {@code hand} more."""
    return {"wing_r": (0, 0, up), "wing_l": (0, 0, -up), "hand_r": (0, 0, hand), "hand_l": (0, 0, -hand)}


def folded():
    """On the ground: the arms hanging along the body's sides, the hands folded back up over them, the body a little raised in
    front, the legs straight down (as modelled)."""
    p = {b: (0, 0, 0) for b in BONES}
    p.update(spread(-85, 165))
    p.update({"body": (10, 0, 0), "head": (-8, 0, 0)})
    return p


def flight(t, T, amp, dihedral, lag=0.8):
    """The flapping flight: the wings beating about a little above level, the hands following a moment later, the feet tucked
    back under the tail, the body rising a little on each downstroke."""
    w = 2 * math.pi * t / T
    beat = math.sin(w)
    p = {b: (0, 0, 0) for b in BONES}
    p.update(spread(dihedral + amp * beat, 0.5 * amp * math.sin(w - lag)))
    p.update({"leg_l": (-80, 0, 0), "leg_r": (-80, 0, 0), "tail": (4 * beat, 0, 0)})
    return p, {"body": {"position": (0, -0.6 * beat, 0)}}


def animations():
    anim = {}
    # idle = the glide (the flock circles): the wings held a little up, a slow sway, a beat now and then (2.4 s, loop)
    keys = {}
    for i in range(13):
        t = 2.4 * i / 12
        w = 2 * math.pi * t / 2.4
        p = {b: (0, 0, 0) for b in BONES}
        p.update(spread(8 + 4 * math.sin(w), 3 * math.sin(w - 0.6)))
        p.update({"body": (0, 0, 6 * math.sin(w)), "tail": (0, 6 * math.sin(w + 1.0), 0), "head": (0, -5 * math.sin(w), 0),
                  "leg_l": (-80, 0, 0), "leg_r": (-80, 0, 0)})
        keys = merge(keys, pose(p, t, {"body": {"position": (0, 0.3 * math.sin(w), 0)}}))
    anim["idle"] = {"length": 2.4, "loop": "loop", "interp": "catmullrom", "bones": keys}
    # walk = the flapping flight (0.5 s, loop)
    keys = {}
    for i in range(9):
        t = 0.5 * i / 8
        p, ex = flight(t, 0.5, 38, 6)
        keys = merge(keys, pose(p, t, ex))
    anim["walk"] = {"length": 0.5, "loop": "loop", "interp": "catmullrom", "bones": keys}
    anim["idle_fly"], anim["walk_fly"] = dict(anim["idle"]), dict(anim["walk"])
    # land: out of the glide it flares (the wings up, the body raised in front, the feet thrown forward), drops onto its feet and
    # folds its wings (0.9 s, hold)
    glide, _ = flight(0, 1, 0, 8)
    flare = {b: (0, 0, 0) for b in BONES}
    flare.update(spread(55, 25))
    flare.update({"body": (35, 0, 0), "head": (-25, 0, 0), "leg_l": (40, 0, 0), "leg_r": (40, 0, 0), "tail": (-25, 0, 0)})
    anim["land"] = {"length": 0.9, "loop": "hold", "interp": "catmullrom", "bones": merge(
        pose(glide, 0.0, {"body": {"position": (0, 3, 0)}}), pose(flare, 0.35, {"body": {"position": (0, 1.5, 0)}}),
        pose(folded(), 0.9, {"body": {"position": (0, 0, 0)}}))}
    # peck: on the ground by what lies there, the body leaning, the head jabbing down twice, a hop (1.2 s, loop)
    lean = folded()
    lean.update({"body": (-20, 0, 0), "head": (0, 0, 0)})
    jab = dict(lean)
    jab.update({"head": (-50, 0, 0), "body": (-30, 0, 0)})
    look = dict(lean)
    look.update({"head": (10, 25, 0)})
    anim["peck"] = {"length": 1.2, "loop": "loop", "interp": "catmullrom", "bones": merge(
        pose(lean, 0.0, {"body": {"position": (0, 0, 0)}}), pose(jab, 0.2), pose(lean, 0.4), pose(jab, 0.55),
        pose(look, 0.8, {"body": {"position": (0, 0.8, -0.5)}}), pose(lean, 1.2, {"body": {"position": (0, 0, 0)}}))}
    # spawn = the take-off: folded on the ground, it crouches, spreads its wings and beats up into the air (1.0 s)
    crouch = folded()
    crouch.update({"body": (-15, 0, 0), "leg_l": (25, 0, 0), "leg_r": (25, 0, 0)})
    up = {b: (0, 0, 0) for b in BONES}
    up.update(spread(60, 20))
    up.update({"body": (25, 0, 0), "leg_l": (-40, 0, 0), "leg_r": (-40, 0, 0)})
    down = dict(up)
    down.update(spread(-30, -15))
    anim["spawn"] = {"length": 1.0, "loop": "once", "interp": "catmullrom", "bones": merge(
        pose(folded(), 0.0, {"body": {"position": (0, 0, 0)}}), pose(crouch, 0.25, {"body": {"position": (0, -0.5, 0)}}),
        pose(up, 0.45, {"body": {"position": (0, 1, 0)}}), pose(down, 0.65, {"body": {"position": (0, 3, 0)}}),
        pose(glide, 1.0, {"body": {"position": (0, 5, 0)}}))}
    # death: the beat stops, the wings fold half and flutter, it tips over and tumbles down (1.2 s, hold)
    limp = {b: (0, 0, 0) for b in BONES}
    limp.update(spread(-45, 60))
    limp.update({"body": (-100, 0, 70), "head": (-30, 20, 0), "leg_l": (20, 0, 0), "leg_r": (35, 0, 0)})
    anim["death"] = {"length": 1.2, "loop": "hold", "interp": "catmullrom", "bones": merge(
        pose(glide, 0.0, {"body": {"position": (0, 0, 0)}}), pose(spread(30, -30), 0.3, {"body": {"position": (0, -1, 0)}}),
        pose(limp, 1.2, {"body": {"position": (0, -8, 0)}}))}
    return anim


VIEW = dict(yaw=150, pitch=20, scale=16.0, center=(0, 4, 0), size=(480, 360), bg=(150, 170, 196))
BELOW = dict(yaw=170, pitch=-60, scale=16.0, center=(0, 4, 0), size=(480, 360), bg=(150, 170, 196), ground=False)
SIDE = dict(yaw=90, pitch=6, scale=16.0, center=(0, 4, 0), size=(480, 360), bg=(150, 170, 196))
FRONT = dict(yaw=180, pitch=10, scale=16.0, center=(0, 4, 0), size=(480, 360), bg=(150, 170, 196))
ABOVE = dict(yaw=160, pitch=65, scale=14.0, center=(0, 4, 0), size=(480, 360), bg=(150, 170, 196))


def main():
    m = Model("raven", texture(), model(), animations())
    os.makedirs(os.path.join(ROOT, "models"), exist_ok=True)
    m.save(os.path.join(ROOT, "models", "raven.bbmodel"))
    m.texture.save(os.path.join(ROOT, "models", "raven.png"))
    out = os.path.join(ROOT, "build", "models")
    os.makedirs(out, exist_ok=True)
    stills = [("as modelled (the wings spread, as the bat's)", render(m, None, 0, **VIEW)), ("seen from below, as in the sky",
              render(m, "idle", 0.3, **BELOW)), ("its head", render(m, None, 0, **FRONT)), ("from above", render(m, "idle", 0.3, **ABOVE))]
    for an, a in m.animations.items():
        if an.endswith("_fly"):
            continue
        n = max(2, int(a["length"] * 12))
        view = SIDE if an in ("land", "peck", "spawn") else VIEW
        frames = [render(m, an, a["length"] * i / n, **view) for i in range(n + 1)]
        frames[0].save(os.path.join(out, "raven-%s.gif" % an), save_all=True, append_images=frames[1:], duration=1000 // 12, loop=0)
        pick = {"idle": [n // 4], "walk": [n // 4, 3 * n // 4], "land": [n * 4 // 10, n], "peck": [n // 6, n * 2 // 3],
                "spawn": [n // 2], "death": [n]}[an]
        stills += [(an + " %.2fs" % (a["length"] * i / n) + (" (side)" if view is SIDE else ""), frames[i]) for i in pick]
    cols = 3
    w, h = stills[0][1].size
    sheet = Image.new("RGB", (cols * w, ((len(stills) + cols - 1) // cols) * (h + 18)), (150, 170, 196))   # a grey sky
    d = ImageDraw.Draw(sheet)
    for i, (label, im) in enumerate(stills):
        x, y = (i % cols) * w, (i // cols) * (h + 18)
        sheet.paste(im, (x, y + 18), im if im.mode == "RGBA" else None)
        d.text((x + 6, y + 3), label, fill=(20, 20, 30))
    sheet.save(os.path.join(out, "raven-sheet.png"))
    print("models/raven.bbmodel,", len(list(m.bones())), "bones,", len(m.animations), "animations; previews in build/models/")


if __name__ == "__main__":
    main()
