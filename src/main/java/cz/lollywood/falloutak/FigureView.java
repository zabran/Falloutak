package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cz.lollywood.falloutak.Figure.Part;
import cz.lollywood.falloutak.SkinPaint.Limb;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A FIGURE AS THE GAME SHOWS IT, DRAWN FOR A MENU (277; the 258th, Marek 12-30: *"they only need to see it right in the character creation menu"*): the player's model with his skin, the clothes worn over thick skin, and every small model that hangs on him
 * (a gene's horns, a hat's brim, a ponytail: the pack's own files, copied into the jar's {@code pack/}), turned a little, from the front and from behind. Each face is a flat piece of a picture; the nearest one is seen. Pure Java without the server;
 * {@link #main} writes the sheets to look at.
 */
final class FigureView {
    private FigureView() {}

    /** The two sides he is seen from: his front with his right, his back with his left. */
    static final double[] SIDES = {28, 206};
    private static final double PITCH = Math.toRadians(13);
    private static final double[] SUN = {-0.35 / 0.9937, 0.75 / 0.9937, 0.55 / 0.9937};

    /** A flat piece of a picture in the room: a corner, the way along its columns and its rows, which way it looks; {@code tint} −1 = none; {@code both}: seen from inside too. */
    private record Face(double[] at, double[] u, double[] v, double[] n, BufferedImage im, int x, int y, int w, int h, boolean flip, int tint, boolean both) {}

    // ------------------------------------------------------------------ the man
    /** A limb's box: its low corner. */
    private static double[] corner(Limb p, boolean slim) {
        return switch (p) {
            case HEAD -> new double[]{-4, 24, -4};
            case BODY -> new double[]{-4, 12, -2};
            case RARM -> new double[]{slim ? -7 : -8, 12, -2};
            case LARM -> new double[]{4, 12, -2};
            case RLEG -> new double[]{-4, 0, -2};
            case LLEG -> new double[]{0, 0, -2};
        };
    }

    /** A box's six faces, blown up by {@code grow}; {@code of(side)} = where in the picture each lies; {@code mirror}: an armour's right limb for the left one. */
    private static void box(List<Face> l, BufferedImage im, Limb p, double grow, boolean slim, java.util.function.IntFunction<int[]> of, boolean mirror, int tint, boolean both) {
        double[] c = corner(p, slim);
        int w = p.arm() && slim ? 3 : p.w;
        double x0 = c[0] - grow, y0 = c[1] - grow, z0 = c[2] - grow, x1 = c[0] + w + grow, y1 = c[1] + p.h + grow, z1 = c[2] + p.d + grow, X = x1 - x0, Y = y1 - y0, Z = z1 - z0;
        double[][][] g = {{{x0, y1, z0}, {X, 0, 0}, {0, 0, Z}, {0, 1, 0}}, {{x0, y0, z1}, {X, 0, 0}, {0, 0, -Z}, {0, -1, 0}}, {{x0, y1, z0}, {0, 0, Z}, {0, -Y, 0}, {-1, 0, 0}}, {{x0, y1, z1}, {X, 0, 0}, {0, -Y, 0}, {0, 0, 1}}, {{x1, y1, z1}, {0, 0, -Z}, {0, -Y, 0}, {1, 0, 0}}, {{x1, y1, z0}, {-X, 0, 0}, {0, -Y, 0}, {0, 0, -1}}};
        for (int side = 0; side < 6; side++) {
            int[] f = of.apply(mirror && side == SkinPaint.RIGHT ? SkinPaint.LEFT : mirror && side == SkinPaint.LEFT ? SkinPaint.RIGHT : side);
            l.add(new Face(g[side][0], g[side][1], g[side][2], g[side][3], im, f[0], f[1], f[2], f[3], mirror, tint, both));
        }
    }

    /** A piece worn as armour: its picture is the old 64 x 32 one, a right arm and a right leg for both. */
    private static void worn(List<Face> l, BufferedImage im, double grow, int tint, Limb... on) {
        for (Limb p : on) { Limb as = p == Limb.LARM ? Limb.RARM : p == Limb.LLEG ? Limb.RLEG : p; box(l, im, p, grow, false, side -> SkinPaint.face(as, side, false, false), as != p, tint, true); }
    }

    // ------------------------------------------------------------------ the models of the pack
    private static final Map<String, List<Face>> MODELS = new ConcurrentHashMap<>();
    private static BufferedImage picture(String path) throws Exception { try (InputStream in = FigureView.class.getResourceAsStream("/pack/" + path)) { return ImageIO.read(java.util.Objects.requireNonNull(in, path)); } }

    /** An item model's faces, its pivot at nothing: laid as the client lays them, then turned half round, as an item's display is. */
    private static List<Face> model(String name) {
        return MODELS.computeIfAbsent(name, k -> {
            List<Face> l = new ArrayList<>();
            try (var in = new InputStreamReader(java.util.Objects.requireNonNull(FigureView.class.getResourceAsStream("/pack/models/item/" + k + ".json"), k), StandardCharsets.UTF_8)) {
                BufferedImage im = picture("textures/item/" + k + ".png");
                for (JsonElement e : JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("elements")) {
                    JsonObject o = e.getAsJsonObject();
                    double[] a = three(o.getAsJsonArray("from")), b = three(o.getAsJsonArray("to"));
                    double x0 = 8 - b[0], x1 = 8 - a[0], y0 = a[1] - 8, y1 = b[1] - 8, z0 = 8 - b[2], z1 = 8 - a[2], X = x1 - x0, Y = y1 - y0, Z = z1 - z0;
                    for (Map.Entry<String, JsonElement> f : o.getAsJsonObject("faces").entrySet()) {
                        double[][] g = switch (f.getKey()) {      // the model's north is his front
                            case "north" -> new double[][]{{x0, y1, z1}, {X, 0, 0}, {0, -Y, 0}, {0, 0, 1}};
                            case "south" -> new double[][]{{x1, y1, z0}, {-X, 0, 0}, {0, -Y, 0}, {0, 0, -1}};
                            case "west" -> new double[][]{{x1, y1, z1}, {0, 0, -Z}, {0, -Y, 0}, {1, 0, 0}};
                            case "east" -> new double[][]{{x0, y1, z0}, {0, 0, Z}, {0, -Y, 0}, {-1, 0, 0}};
                            case "up" -> new double[][]{{x1, y1, z1}, {-X, 0, 0}, {0, 0, -Z}, {0, 1, 0}};
                            default -> new double[][]{{x1, y0, z0}, {-X, 0, 0}, {0, 0, Z}, {0, -1, 0}};
                        };
                        JsonArray uv = f.getValue().getAsJsonObject().getAsJsonArray("uv");
                        int[] t = new int[4];
                        for (int i = 0; i < 4; i++) t[i] = (int) Math.round(uv.get(i).getAsDouble() * im.getWidth() / 16);
                        boolean half = t[0] > t[2];      // both turned: the picture stands on its head
                        double[] at = g[0], u = g[1], v = g[2];
                        if (half) { at = new double[]{at[0] + u[0] + v[0], at[1] + u[1] + v[1], at[2] + u[2] + v[2]}; u = times(u, -1); v = times(v, -1); }
                        l.add(new Face(at, u, v, g[3], im, Math.min(t[0], t[2]), Math.min(t[1], t[3]), Math.abs(t[2] - t[0]), Math.abs(t[3] - t[1]), false, f.getValue().getAsJsonObject().has("tintindex") ? 0 : -1, false));
                    }
                }
            } catch (Exception e) { throw new IllegalStateException("pack/models/item/" + k + ".json: " + e.getMessage(), e); }
            return l;
        });
    }
    private static double[] three(JsonArray a) { return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()}; }
    private static double[] times(double[] a, double k) { return new double[]{a[0] * k, a[1] * k, a[2] * k}; }

    /** All of him as the others see him, standing, with no armour on. */
    private static List<Face> faces(Figure f, GeneLooks.Shown s) {
        List<Face> l = new ArrayList<>();
        BufferedImage skin = GeneSkins.picture(f, s);
        for (Limb p : Limb.values()) {
            box(l, skin, p, 0, f.narrow, side -> SkinPaint.face(p, side, false, f.narrow), false, -1, false);
            box(l, skin, p, p == Limb.HEAD ? 0.5 : 0.25, f.narrow, side -> SkinPaint.face(p, side, true, f.narrow), false, -1, true);
        }
        for (Map.Entry<org.bukkit.inventory.EquipmentSlot, Part> e : GeneLooks.clothes(s, f, x -> true).entrySet()) {
            BufferedImage im = SkinPaint.worn(f, e.getValue());
            int c = SkinPaint.assetColour(f, e.getValue()) & 0xFFFFFF;
            switch (e.getValue()) { case TOP -> worn(l, im, 1, c, Limb.BODY, Limb.RARM, Limb.LARM); case LEGS -> worn(l, im, 0.5, c, Limb.BODY, Limb.RLEG, Limb.LLEG); default -> worn(l, im, 1, c, Limb.RLEG, Limb.LLEG); }
        }
        if (!s.over().isEmpty()) try { worn(l, picture("textures/entity/equipment/humanoid/gene_" + s.over() + ".png"), 1, -1, Limb.BODY, Limb.RARM, Limb.LARM); } catch (Exception e) { throw new IllegalStateException(e); }
        for (LookParts.Hung h : LookParts.all(f, s, false)) for (Face m : model(h.model()))
            l.add(new Face(new double[]{m.at[0], m.at[1] + h.y() + h.low(), m.at[2] + h.z()}, m.u, m.v, m.n, m.im, m.x, m.y, m.w, m.h, false, m.tint < 0 || h.colour() == null ? -1 : h.colour(), false));
        return l;
    }

    // ------------------------------------------------------------------ the picture
    /** Turned by {@code yaw} (his right to the left of the picture, as one faces him), seen from a little above. */
    private static double[] turned(double[] p, double sin, double cos) {
        double x = p[0] * cos + p[2] * sin, z = -p[0] * sin + p[2] * cos;
        return new double[]{x, p[1] * Math.cos(PITCH) - z * Math.sin(PITCH), z * Math.cos(PITCH) + p[1] * Math.sin(PITCH)};
    }

    /** Draws him into {@code out}, {@code scale} pixels to one of his own, his middle at the column {@code cx}, the height {@code top} (of his own pixels) at the row 0; what is lower than the picture is cut off. */
    private static void draw(BufferedImage out, List<Face> faces, double yaw, double scale, double cx, double top, int from, int to) {
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
        double[] deep = new double[out.getWidth() * out.getHeight()];
        java.util.Arrays.fill(deep, -1e9);
        for (Face f : faces) {
            double[] n = turned(f.n, sin, cos);
            if (n[2] <= 0 && !f.both) continue;
            double[] a = turned(f.at, sin, cos), u = turned(f.u, sin, cos), v = turned(f.v, sin, cos);
            double ax = a[0] * scale + cx, ay = (top - a[1]) * scale, ux = u[0] * scale, uy = -u[1] * scale, vx = v[0] * scale, vy = -v[1] * scale, det = ux * vy - uy * vx;
            if (Math.abs(det) < 1e-6) continue;
            double light = 0.62 + 0.42 * Math.max(0, n[0] * SUN[0] + n[1] * SUN[1] + n[2] * SUN[2]);
            int x0 = (int) Math.max(from, Math.floor(Math.min(ax, Math.min(ax + ux, Math.min(ax + vx, ax + ux + vx))))), x1 = (int) Math.min(to - 1, Math.ceil(Math.max(ax, Math.max(ax + ux, Math.max(ax + vx, ax + ux + vx)))));
            int y0 = (int) Math.max(0, Math.floor(Math.min(ay, Math.min(ay + uy, Math.min(ay + vy, ay + uy + vy))))), y1 = (int) Math.min(out.getHeight() - 1, Math.ceil(Math.max(ay, Math.max(ay + uy, Math.max(ay + vy, ay + uy + vy)))));
            for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
                double px = x + 0.5 - ax, py = y + 0.5 - ay, s = (px * vy - py * vx) / det, t = (ux * py - uy * px) / det;
                if (s < 0 || t < 0 || s >= 1 || t >= 1) continue;
                double z = a[2] + s * u[2] + t * v[2];
                if (z <= deep[y * out.getWidth() + x]) continue;
                int col = (int) (s * f.w), c = f.im.getRGB(f.x + (f.flip ? f.w - 1 - col : col), f.y + (int) (t * f.h));
                if (!SkinPaint.seen(c)) continue;
                deep[y * out.getWidth() + x] = z;
                out.setRGB(x, y, soft(c, f.tint, light));
            }
        }
    }

    /** The colour with its tint and its light, in steps of eight: neighbours then often share one, and the menu's text stays short. */
    private static int soft(int c, int tint, double light) {
        int o = 0xFF << 24;
        for (int s = 16; s >= 0; s -= 8) { double v = (c >> s & 255) * (tint < 0 ? 1 : (tint >> s & 255) / 255.0) * light; o |= Math.min(255, (int) Math.round(v / 8) * 8) << s; }
        return o;
    }

    /** The menus' picture: its size in the client's pixels, so many of them to one of his; whole, or his head and shoulders alone. */
    static final int W = 156, H = 108;
    static BufferedImage view(Figure f, GeneLooks.Shown s, boolean bust) {
        BufferedImage o = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        List<Face> l = faces(f, s);
        double top = 37.5;      // antlers and tall ears make him smaller, never cut off
        for (Face x : l) for (double yaw : SIDES) for (int k = 0; k < 4; k++) top = Math.max(top, turned(new double[]{x.at[0] + (k & 1) * x.u[0] + (k >> 1) * x.v[0], x.at[1] + (k & 1) * x.u[1] + (k >> 1) * x.v[1], x.at[2] + (k & 1) * x.u[2] + (k >> 1) * x.v[2]}, Math.sin(Math.toRadians(yaw)), Math.cos(Math.toRadians(yaw)))[1] + 0.5);
        for (int i = 0; i < 2; i++) draw(o, l, SIDES[i], (bust ? 4 : 2.75) * 39.5 / (top + 2), W * (2 * i + 1) / 4.0, top, i * W / 2, (i + 1) * W / 2);
        return o;
    }

    // ------------------------------------------------------------------ the sheets
    /** One plain man in this kind of this part. */
    private static Figure model(Part p, String kind) {
        Figure f = Figure.plain("x").set(Part.HAIR, "short", "5A3A1E").set(Part.TOP, "shirt", "3A5A8A").set(Part.LEGS, "trousers", "56683E").set(Part.FEET, "boots", "3A2818").set(Part.HEAD, null, "8E1C1C").set(Part.MASK, null, "B4B4B4").set(Part.OVER, null, "7A5230").set(Part.HANDS, null, "1E1E22");
        f.tone = "D9A982"; f.eyes = "3A5A8A"; f.narrow = false;
        if (p == Part.OVER) f.set(Part.TOP, null, "B4B4B4");
        if (p == Part.HEAD) f.set(p, null, Map.of("fedora", "5A5A60", "bowler hat", "2A2A30", "wide hat", "8A6A44", "sun hat", "D2B878", "cloche", "5A3E78", "peaked cap", "3A5A8A").getOrDefault(kind, "8E1C1C"));
        return f.set(p, kind, null);
    }

    /** {@code kinds <out.png> [HAIR,HEAD...]}: every kind of every part, from the front and behind, the head's parts nearer; {@code hats <out.png> KIND,KIND...}: each hat on every hair that stands out; {@code page <out.png> <seed> [gene,gene]}: the menus' own picture, whole and near. */
    public static void main(String[] a) throws Exception {
        List<Object[]> cells = new ArrayList<>();      // {its words, the figure, near, its genes' covers}
        if (a[0].equals("page")) {
            Figure f = Figure.random(new Random(Long.parseLong(a[2])));
            BufferedImage o = new BufferedImage(2 * W * 3, H * 3, BufferedImage.TYPE_INT_RGB);
            var g = o.createGraphics();
            GeneLooks.Shown s = a.length > 3 ? new GeneLooks.Shown(List.of(a[3].split(",")), "", new java.util.LinkedHashSet<>(a.length > 4 ? List.of(a[4].split(",")) : List.of()), "") : GeneLooks.Shown.NONE;
            for (int i = 0; i < 2; i++) g.drawImage(view(f, s, i == 1), i * W * 3, 0, W * 3, H * 3, null);
            ImageIO.write(o, "png", new File(a[1]));
            System.out.println(f.text() + "\n" + FigureMenus.picture(view(f, s, false)).children().size() + " and " + FigureMenus.picture(view(f, s, true)).children().size() + " strokes");
            return;
        }
        if (a[0].equals("hats")) {
            for (String h : a[2].split(",")) for (LookParts.Row r : LookParts.ROWS) if (r.part() == Part.HAIR) cells.add(new Object[]{h + ", " + r.kind(), model(Part.HEAD, h).set(Part.HAIR, r.kind(), null), true});
        } else for (Part p : Part.values()) if (a.length < 3 || List.of(a[2].split(",")).contains(p.name())) {
            cells.add(new Object[]{p.title, null, false});
            for (String k : p.kinds) cells.add(new Object[]{k, model(p, k), p == Part.HAIR || p == Part.BEARD || p == Part.HEAD || p == Part.MASK});
        }
        int s = 6, w = 46 * s, h = 27 * s, cols = 7, x = 0, y = 0, left = 0;
        List<int[]> at = new ArrayList<>();
        for (Object[] c : cells) {
            if (c[1] == null) { if (x > 0) y += h; x = 0; at.add(new int[]{0, y}); left = 110; y += 0; continue; }
            if (x == cols) { x = 0; y += h; }
            at.add(new int[]{left + x++ * w, y});
        }
        BufferedImage sheet = new BufferedImage(left + cols * w, y + h, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new java.awt.Color(0x3C4046)); g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setColor(java.awt.Color.WHITE);
        for (int i = 0; i < cells.size(); i++) {
            Object[] c = cells.get(i);
            g.setFont(new java.awt.Font("SansSerif", c[1] == null ? java.awt.Font.BOLD : java.awt.Font.PLAIN, 13));
            g.drawString((String) c[0], at.get(i)[0] + 6, at.get(i)[1] + (c[1] == null ? 60 : 14));
            if (c[1] == null) continue;
            boolean near = (boolean) c[2];
            BufferedImage v = new BufferedImage(w, h - 18, BufferedImage.TYPE_INT_ARGB);
            for (int k = 0; k < 2; k++) draw(v, faces((Figure) c[1], GeneLooks.Shown.NONE), SIDES[k], near ? s : 3.8, w * (2 * k + 1) / 4.0, near ? 37 : 34, k * w / 2, (k + 1) * w / 2);
            g.drawImage(v, at.get(i)[0], at.get(i)[1] + 18, null);
        }
        ImageIO.write(sheet, "png", new File(a[1]));
    }
}
