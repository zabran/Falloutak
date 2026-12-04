"""The Pirates' eagle-owl (TODO 77; Marek 12-02: *"eagle-owl - could be."*, 12-04: *"Looks - just as always, please create the
model."*): a Blockbench model for BetterModel, written by script, with its animations and preview pictures.

    python -I tools/models/eagleowl.py    -> models/eagleowl.bbmodel, models/eagleowl.png, build/models/eagleowl-*.gif + eagleowl-sheet.png

Size: the statblock's 1.2 m from beak to tail (the largest wild female's 75 cm, x 1.6), the wings ~3 blocks across, perched ~1.3
blocks to the tips of its ear tufts [the proportions mine, after a real eagle-owl: the orange eyes, the tufts, the tawny streaked
breast, the barred wings, the feathered legs]. It faces north (-Z). Bones: `body` (the base entity's spot) with the head (its two
tufts), the wings of two parts (the hand folded back over the arm at rest, as a perched owl's), the tail and two legs with
talons. It is met in the air (the battle's flyers hover), so its idle is a hover and its walk a flight; idle_fly and walk_fly the
same (BetterModel's own names for a flyer). Animations: idle (the hover, slow deep beats), walk (the flight), stoop (the attack:
the wings swept back, the dive, the talons thrown forward at the head, the wings flared), spawn (perched, it spreads its wings
and takes off), death (the wings go limp, it tumbles down).
"""
import math, os, random, sys
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from bbmodel import Bone, Cube, Model, render

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

# ------------------------------------------------------------------ the texture: 64 x 64, regions of 16 x 16 (the face 7 x 6)
MANTLE, TAWNY, BLACK = (92, 64, 38), (156, 112, 62), (34, 24, 18)
BREAST, STREAK = (198, 152, 94), (70, 46, 28)
WING, BAR = (116, 82, 48), (190, 150, 96)
UNDER, UNDERBAR = (216, 190, 146), (150, 118, 80)
HEADC, DISC, RIM, EYE, PALE = (124, 88, 52), (200, 140, 74), (66, 44, 28), (255, 132, 10), (226, 206, 168)
TUFT, HORN, LEGC, PRIM = (52, 38, 28), (44, 42, 40), (212, 174, 116), (88, 60, 36)


def texture():
    rnd = random.Random(23)
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = im.load()

    def fill(x0, y0, f, w=16, h=16):
        for y in range(h):
            for x in range(w):
                px[x0 + x, y0 + y] = tuple(max(0, min(255, int(v))) for v in f(x, y)) + (255,)

    def noise(c, k=0.07):
        n = rnd.uniform(1 - k, 1 + k)
        return tuple(v * n for v in c)

    def mantle(x, y):      # A: the back, dark brown, mottled tawny, black streaks down the feathers' shafts
        if (x * 3 + y * 5) % 11 == 0:
            return noise(TAWNY)
        if x % 4 == 1 and rnd.random() < 0.6:
            return noise(BLACK)
        return noise(MANTLE)

    def breast(x, y):      # B: tawny buff, dark streaks down it, bold at the top, fine below
        bold = y < 7
        if x % 4 == 2 and (bold or y % 2 == 0):
            return noise(STREAK)
        if bold and x % 4 == 3 and rnd.random() < 0.4:
            return noise(STREAK)
        return noise(BREAST)

    def wing(x, y):        # C: the wing's upper side, brown with buff bars across it
        if y % 4 == 1:
            return noise(BAR)
        if x % 5 == 0:
            return noise(BLACK, 0.1)
        return noise(WING)

    def under(x, y):       # D: the wing's underside, pale, faintly barred
        return noise(UNDERBAR if y % 4 == 2 else UNDER, 0.05)

    def face(x, y):        # E (7 x 6): the facial disc, the dark rim, two orange eyes with black pupils, the pale V over the beak
        if x in (0, 6):
            return RIM
        if y == 1 and x in (1, 2, 4, 5):
            return RIM                                  # the brows
        if 2 <= y <= 3 and x in (1, 2, 4, 5):
            return BLACK if (x, y) in ((2, 2), (4, 2)) else EYE
        if x == 3 and y <= 3:
            return PALE                                 # the pale V between the eyes
        return noise(DISC, 0.05)

    def head(x, y):        # F: the crown and the nape, brown, streaked
        return noise(BLACK if x % 3 == 1 and y % 2 == 0 else HEADC)

    def tuft(x, y):        # G: the ear tufts, blackish, a tawny edge
        return noise(TAWNY if x in (0, 15) else TUFT)

    def horn(x, y):        # H: the beak and the talons
        return noise(HORN, 0.04)

    def leg(x, y):         # I: the feathered legs, buff, finely barred
        return noise(STREAK if y % 5 == 4 else LEGC, 0.05)

    def tail(x, y):        # J: the tail, brown with dark bars
        return noise(BLACK if y % 4 == 3 else WING)

    def primaries(x, y):   # K: the hand's flight feathers, darker, buff bars, dark tips
        if y >= 13:
            return noise(BLACK)
        if y % 4 == 1:
            return noise(BAR, 0.05)
        return noise(PRIM)

    for i, f in enumerate((mantle, breast, wing, under)):
        fill(16 * i, 0, f)
    fill(16, 16, head)
    fill(32, 16, tuft)
    fill(48, 16, horn)
    fill(0, 32, leg)
    fill(16, 32, tail)
    fill(32, 32, primaries)
    fill(0, 16, face, 7, 6)                             # after the others: its own small region
    return im


A, B, C, D = (0, 0, 16, 16), (16, 0, 32, 16), (32, 0, 48, 16), (48, 0, 64, 16)
E, F, G, H = (0, 16, 7, 22), (16, 16, 32, 32), (32, 16, 48, 32), (48, 16, 64, 32)
I, J, K = (0, 32, 16, 48), (16, 32, 32, 48), (32, 32, 48, 48)


def all_faces(r):
    return {f: list(r) for f in ("north", "south", "east", "west", "up", "down")}


def faces(north, south, east, west, up, down):
    return {"north": list(north), "south": list(south), "east": list(east), "west": list(west), "up": list(up), "down": list(down)}


def wing_bone(side):
    """side -1 = its left (west, -X), +1 = its right. The arm hangs from the shoulder along the body's side, its upper side out; the
    hand hangs from the wrist as modelled and is folded back up over the arm at rest (rotation 180 about X), a pixel outside it."""
    s = side
    x_in, x_out = s * 4, s * 5                          # the arm's plate, one pixel thick, flush on the body's side
    lo, hi = min(x_in, x_out), max(x_in, x_out)
    out_face, in_face = ("east", "west") if s > 0 else ("west", "east")
    arm_uv = {out_face: list(C), in_face: list(D), "north": list(C), "south": list(C), "up": list(C), "down": list(C)}
    hx_lo, hx_hi = (lo + s * 1, hi + s * 1)              # the hand's plate one pixel further out
    hlo, hhi = min(hx_lo, hx_hi), max(hx_lo, hx_hi)
    hand_uv = {out_face: list(K), in_face: list(D), "north": list(K), "south": list(K), "up": list(K), "down": list(K)}
    hand = Bone("hand_" + ("r" if s > 0 else "l"), (s * 5, 1.5, 0.75), rotation=(180, 0, 0), cubes=[
        Cube("hand_" + ("r" if s > 0 else "l"), (hlo, -8.5, -2), (hhi, 1.5, 3.5), hand_uv)])
    return Bone("wing_" + ("r" if s > 0 else "l"), (s * 4, 11.5, 0), cubes=[
        Cube("arm_" + ("r" if s > 0 else "l"), (lo, 1.5, -2.5), (hi, 11.5, 4), arm_uv)], children=[hand])


def model():
    tuft_l = Bone("tuft_l", (-3, 18, -1), rotation=(0, 0, 18), cubes=[Cube("tuft_l", (-3.5, 18, -1.5), (-2, 21.5, -0.5), all_faces(G))])
    tuft_r = Bone("tuft_r", (3, 18, -1), rotation=(0, 0, -18), cubes=[Cube("tuft_r", (2, 18, -1.5), (3.5, 21.5, -0.5), all_faces(G))])
    head = Bone("head", (0, 12, -0.5), cubes=[
        Cube("skull", (-3.5, 12, -3.5), (3.5, 18, 2.5), faces(E, F, F, F, F, B)),
        Cube("beak", (-0.5, 12.5, -4.5), (0.5, 14, -3.5), all_faces(H)),   # under the eyes (the face's rows 2-3 = y 14-16)
    ], children=[tuft_l, tuft_r])
    legs = []
    for s, name in ((-1, "leg_l"), (1, "leg_r")):
        x0, x1 = (-3, -1) if s < 0 else (1, 3)
        legs.append(Bone(name, (s * 2, 3, 0), cubes=[
            Cube(name, (x0, 1, -1.5), (x1, 3.5, 0.5), all_faces(I)),
            Cube(name + "_talons", (x0 - 0.5, 0, -2.5), (x1 + 0.5, 1, 0.5), all_faces(H))]))
    tail = Bone("tail", (0, 4, 3), cubes=[Cube("tail", (-2.5, 0.5, 3), (2.5, 5, 4), all_faces(J))])
    body = Bone("body", (0, 3, 0), cubes=[
        Cube("torso", (-4, 3, -3), (4, 12.5, 3.5), faces(B, A, A, A, A, B)),
    ], children=[head, wing_bone(-1), wing_bone(1), tail] + legs)
    return [body]


def kf(x, y, z):
    """A keyframe's rotation from the turn I mean (x raises the front, y turns left seen from above, z rolls): Blockbench's
    animator applies (-x, -y, +z)."""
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


def wings(spread, hand=0.0):
    """Both wings out by {@code spread} degrees from hanging (90 = level), the hands unfolded (0 = straight out from the arm; the
    rest pose's fold undone by -180 on X)."""
    return {"wing_r": (0, 0, spread), "wing_l": (0, 0, -spread), "hand_r": (-180 + hand, 0, 0), "hand_l": (-180 + hand, 0, 0)}


def flight(pitch, t, T, amp, lift):
    """The body pitched forward, the head raised back to look ahead, the wings beating about level, the legs tucked back, the tail
    out behind; the body rising a little on each downstroke."""
    beat = math.sin(2 * math.pi * t / T)
    p = wings(90 + amp * beat)
    p.update({"body": (-pitch, 0, 0), "head": (pitch * 0.8, 0, 0), "leg_l": (-60, 0, 0), "leg_r": (-60, 0, 0),
              "tail": (-pitch * 0.4 + 6 * beat, 0, 0), "tuft_l": (-10, 0, 0), "tuft_r": (-10, 0, 0)})
    return p, {"body": {"position": (0, lift * -beat, 0)}}


def animations():
    anim = {}
    # idle = the hover (it is met in the air): slow deep beats, the body tilted, its eyes on the party (1.2 s, loop)
    keys = {}
    for i in range(9):
        t = 1.2 * i / 8
        p, ex = flight(45, t, 1.2, 38, 1.2)
        keys = merge(keys, pose(p, t, ex))
    anim["idle"] = {"length": 1.2, "loop": "loop", "interp": "catmullrom", "bones": keys}
    # walk = the flight: the body level with the way, quicker beats (0.6 s, loop)
    keys = {}
    for i in range(9):
        t = 0.6 * i / 8
        p, ex = flight(75, t, 0.6, 45, 1.0)
        keys = merge(keys, pose(p, t, ex))
    anim["walk"] = {"length": 0.6, "loop": "loop", "interp": "catmullrom", "bones": keys}
    anim["idle_fly"], anim["walk_fly"] = dict(anim["idle"]), dict(anim["walk"])
    # stoop (the attack, Raiders.stoop): from the hover the wings sweep back and up, the body dives head first, then the talons
    # are thrown forward at the head and the wings flare wide to brake, and it rises back to the hover (1.0 s)
    hover, _ = flight(45, 0, 1.2, 0, 0)
    dive = wings(150, -40)
    dive.update({"body": (-85, 0, 0), "head": (60, 0, 0), "leg_l": (-70, 0, 0), "leg_r": (-70, 0, 0), "tail": (-20, 0, 0)})
    strike = wings(100, 10)
    strike.update({"body": (-15, 0, 0), "head": (5, 0, 0), "leg_l": (75, 0, 0), "leg_r": (75, 0, 0), "tail": (20, 0, 0)})
    anim["stoop"] = {"length": 1.0, "loop": "once", "interp": "catmullrom", "bones": merge(
        pose(hover, 0.0, {"body": {"position": (0, 0, 0)}}), pose(dive, 0.3, {"body": {"position": (0, -3, -4)}}),
        pose(strike, 0.5, {"body": {"position": (0, -5, -8)}}), pose(strike, 0.62, {"body": {"position": (0, -5, -8)}}),
        pose(hover, 1.0, {"body": {"position": (0, 0, 0)}}))}
    # spawn: perched (as modelled), the wings spread, it leans forward and takes off into the hover (1.4 s)
    rest = {b: (0, 0, 0) for b in ("body", "head", "leg_l", "leg_r", "tail", "tuft_l", "tuft_r")}
    rest.update({"wing_r": (0, 0, 0), "wing_l": (0, 0, 0), "hand_r": (0, 0, 0), "hand_l": (0, 0, 0)})
    spread = dict(rest)
    spread.update(wings(100, 0))
    lean = dict(spread)
    lean.update({"body": (-30, 0, 0), "head": (24, 0, 0)})
    lean.update(wings(70, 0))
    anim["spawn"] = {"length": 1.4, "loop": "once", "interp": "catmullrom", "bones": merge(
        pose(rest, 0.0), pose(rest, 0.25), pose(spread, 0.6), pose(lean, 0.9), pose(hover, 1.4))}
    # death: the beat stops, the wings go limp and droop, it tips over head first and drops (1.5 s, hold)
    limp = wings(40, -60)
    limp.update({"body": (-120, 0, 40), "head": (-20, 30, 0), "leg_l": (20, 0, 0), "leg_r": (35, 0, 0), "tail": (0, 0, 0)})
    anim["death"] = {"length": 1.5, "loop": "hold", "interp": "catmullrom", "bones": merge(
        pose(hover, 0.0, {"body": {"position": (0, 0, 0)}}),
        pose(wings(70, -30), 0.4, {"body": {"position": (0, -2, 0)}}),
        pose(limp, 1.5, {"body": {"position": (0, -10, 0)}}))}
    return anim


VIEW = dict(yaw=150, pitch=18, scale=9.0, center=(0, 10, 0), size=(480, 380))
FRONT = dict(yaw=180, pitch=8, scale=9.0, center=(0, 10, 0), size=(480, 380))
SIDE = dict(yaw=90, pitch=6, scale=9.0, center=(0, 10, 0), size=(480, 380))
ABOVE = dict(yaw=160, pitch=55, scale=7.0, center=(0, 10, 0), size=(480, 380))


def main():
    m = Model("eagleowl", texture(), model(), animations())
    os.makedirs(os.path.join(ROOT, "models"), exist_ok=True)
    m.save(os.path.join(ROOT, "models", "eagleowl.bbmodel"))
    m.texture.save(os.path.join(ROOT, "models", "eagleowl.png"))
    out = os.path.join(ROOT, "build", "models")
    os.makedirs(out, exist_ok=True)
    stills = [("perched (as modelled)", render(m, None, 0, **VIEW)), ("perched, its face", render(m, None, 0, **FRONT)),
              ("perched from the side", render(m, None, 0, **SIDE)), ("the hover (idle), from above", render(m, "idle", 0.3, **ABOVE))]
    for an, a in m.animations.items():
        if an.endswith("_fly"):
            continue
        n = max(2, int(a["length"] * 12))
        view = SIDE if an in ("walk", "stoop") else VIEW
        frames = [render(m, an, a["length"] * i / n, **view) for i in range(n + 1)]
        frames[0].save(os.path.join(out, "eagleowl-%s.gif" % an), save_all=True, append_images=frames[1:], duration=1000 // 12, loop=0)
        pick = {"idle": [n // 4, 3 * n // 4], "walk": [n // 4, 3 * n // 4], "stoop": [n * 3 // 10, n // 2], "spawn": [n * 6 // 14, n],
                "death": [n]}[an]
        stills += [(an + " %.2fs" % (a["length"] * i / n) + (" (side)" if view is SIDE else ""), frames[i]) for i in pick]
    cols = 3
    w, h = stills[0][1].size
    sheet = Image.new("RGB", (cols * w, ((len(stills) + cols - 1) // cols) * (h + 18)), (20, 22, 28))
    d = ImageDraw.Draw(sheet)
    for i, (label, im) in enumerate(stills):
        x, y = (i % cols) * w, (i // cols) * (h + 18)
        sheet.paste(im, (x, y + 18))
        d.text((x + 6, y + 3), label, fill=(220, 220, 220))
    sheet.save(os.path.join(out, "eagleowl-sheet.png"))
    print("models/eagleowl.bbmodel,", len(list(m.bones())), "bones,", len(m.animations), "animations; previews in build/models/")


if __name__ == "__main__":
    main()
