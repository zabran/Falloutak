"""What the creatures' model scripts share: poses in the turns one means, the previews (GIFs, a sheet of stills, a walk strip)."""
import math, os, random
from PIL import Image, ImageDraw
from bbmodel import Bone, Cube, Model, render

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def kf(x, y, z):
    """A keyframe's rotation from the turn I mean (x raises the front, y turns left seen from above, z rolls): Blockbench's animator applies (-x, -y, +z)."""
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


def loop(n, T, f):
    """n steps of a loop of T seconds: f(t) -> (pose, extra)."""
    keys = {}
    for i in range(n + 1):
        t = T * i / n
        p, e = f(t)
        keys = merge(keys, pose(p, t, e))
    return {"length": T, "loop": "loop", "interp": "catmullrom", "bones": keys}


def once(T, *keys, hold=False):
    """(t, pose, extra) keys of a movement played once."""
    return {"length": T, "loop": "hold" if hold else "once", "interp": "catmullrom", "bones": merge(*[pose(p, t, e) for t, p, e in keys])}


def paint(size, regions):
    """A texture of 16 x 16 regions: {(column, row): f(x, y) -> (r, g, b)}; the regions' uv boxes by the same keys."""
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px = im.load()
    for (c, r), f in regions.items():
        for y in range(16):
            for x in range(16):
                px[c * 16 + x, r * 16 + y] = tuple(max(0, min(255, int(v))) for v in f(x, y)) + (255,)
    return im


def box(c, r): return (c * 16, r * 16, c * 16 + 16, r * 16 + 16)


def faces(side, up=None, down=None, north=None, south=None):
    s = list(side)
    return {"east": s, "west": s, "north": list(north or s), "south": list(south or s), "up": list(up or s), "down": list(down or s)}


def write(m, sides=("walk",), view=None, side=None):
    os.makedirs(os.path.join(ROOT, "models"), exist_ok=True)
    m.save(os.path.join(ROOT, "models", m.name + ".bbmodel"))
    m.texture.save(os.path.join(ROOT, "models", m.name + ".png"))
    out = os.path.join(ROOT, "build", "models")
    os.makedirs(out, exist_ok=True)
    view = view or dict(yaw=150, pitch=22, scale=5, center=(0, 12, 0), size=(480, 340))
    side = side or dict(view, yaw=90, pitch=4)
    stills = [("as modelled", render(m, None, 0, **view)), ("from the side", render(m, None, 0, **side)), ("from behind", render(m, None, 0, **dict(view, yaw=-30, pitch=14)))]
    for an, a in m.animations.items():
        n = max(2, int(a["length"] * 12))
        v = side if an in sides else view
        frames = [render(m, an, a["length"] * i / n, **v) for i in range(n + 1)]
        frames[0].save(os.path.join(out, "%s-%s.gif" % (m.name, an)), save_all=True, append_images=frames[1:], duration=1000 // 12, loop=0)
        for i in ([n] if a["loop"] == "hold" else [n // 4, 3 * n // 4] if an in sides else [n // 2]):
            stills.append(("%s %.2f s" % (an, a["length"] * i / n), frames[i]))
    cols = 3
    w, h = stills[0][1].size
    sheet = Image.new("RGB", (cols * w, ((len(stills) + cols - 1) // cols) * (h + 18)), (20, 22, 28))
    d = ImageDraw.Draw(sheet)
    for i, (label, im) in enumerate(stills):
        x, y = (i % cols) * w, (i // cols) * (h + 18)
        sheet.paste(im, (x, y + 18))
        d.text((x + 6, y + 3), label, fill=(220, 220, 220))
    sheet.save(os.path.join(out, m.name + "-sheet.png"))
    print("models/%s.bbmodel, %d bones, %d animations" % (m.name, len(list(m.bones())), len(m.animations)))
