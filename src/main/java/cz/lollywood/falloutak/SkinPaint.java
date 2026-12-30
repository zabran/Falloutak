package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Figure.Part;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A {@link Figure} PAINTED (276; the 255th, Marek 12-30: *"genes and other effects changing skin would be set the the places that we know the bare skin should be in. And for the clothing on skin layer in case of thick skin of chitin, it would be made
 * to armor layer"*). A Minecraft skin has two layers:
 * <ul>
 * <li><b>the lower is his body</b>: skin all over (and plain underwear, for a client may switch the upper layer off), the face, the hair's roots; a gene's cover ({@code data/skins/<name>.png}, painted by {@code tools/paint_genes.py}) goes on his skin
 *   and on nothing else, also under the clothes;</li>
 * <li><b>the upper is what he wears</b>: the clothes, the hair, the hat; where nothing lies over his skin, a cover's own second layer (tufts, plates) stands up;</li>
 * <li><b>thick skin</b> ({@link #THICK}): its plates fill the whole upper layer of the trunk and the limbs, and his clothes go one layer further out, as armour of our pack in his colour ({@link #asset}, {@link GeneLooks});</li>
 * </ul>
 * The head is painted by {@link HeadPaint}, the clothes by {@link ClothPaint}; the shapes began as those of our own drawn people ({@code tools/paint_skins.py}, *"Rest seems good."*). Pure Java without the server; {@link #main} writes the pack's clothes and
 * the sheets of figures to look at.
 */
final class SkinPaint {
    private SkinPaint() {}

    /** Another picture for the same figure (the painter changed): it is signed anew. */
    static final String VERSION = "2";

    /** A limb of the player's model in the picture: its faces' origin (base), the second layer's, its size. */
    enum Limb {
        HEAD(0, 0, 32, 0, 8, 8, 8), BODY(16, 16, 16, 32, 8, 12, 4), RARM(40, 16, 40, 32, 4, 12, 4), LARM(32, 48, 48, 48, 4, 12, 4), RLEG(0, 16, 0, 32, 4, 12, 4), LLEG(16, 48, 0, 48, 4, 12, 4);
        final int u, v, ou, ov, w, h, d;
        Limb(int u, int v, int ou, int ov, int w, int h, int d) { this.u = u; this.v = v; this.ou = ou; this.ov = ov; this.w = w; this.h = h; this.d = d; }
        boolean arm() { return this == RARM || this == LARM; }
    }

    static final Limb[] ARMS = {Limb.RARM, Limb.LARM}, LEGS = {Limb.RLEG, Limb.LLEG}, DRESSED = {Limb.BODY, Limb.RARM, Limb.LARM, Limb.RLEG, Limb.LLEG};
    static final int TOP = 0, BOTTOM = 1, RIGHT = 2, FRONT = 3, LEFT = 4, BACK = 5;

    /** A face of a limb: 0 top, 1 bottom, 2 right (outer on the right limb), 3 front, 4 left, 5 back. Its rectangle, {@code slim}: arms three wide. */
    static int[] face(Limb p, int side, boolean over, boolean slim) {
        int u = over ? p.ou : p.u, v = over ? p.ov : p.v, w = p.arm() && slim ? 3 : p.w, h = p.h, d = p.d;
        return switch (side) {
            case TOP -> new int[]{u + d, v, w, d};
            case BOTTOM -> new int[]{u + d + w, v, w, d};
            case RIGHT -> new int[]{u, v + d, d, h};
            case FRONT -> new int[]{u + d, v + d, w, h};
            case LEFT -> new int[]{u + d + w, v + d, d, h};
            default -> new int[]{u + 2 * d + w, v + d, w, h};
        };
    }

    // ------------------------------------------------------------------ colours
    static double[] lab(int argb) {
        double[] c = new double[3];
        for (int i = 0; i < 3; i++) { double x = (argb >> (16 - 8 * i) & 255) / 255.0; c[i] = x <= 0.04045 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4); }
        double x = f((0.4124 * c[0] + 0.3576 * c[1] + 0.1805 * c[2]) / 0.95047), y = f(0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]), z = f((0.0193 * c[0] + 0.1192 * c[1] + 0.9505 * c[2]) / 1.08883);
        return new double[]{116 * y - 16, 500 * (x - y), 200 * (y - z)};
    }
    private static double f(double t) { return t > 0.008856 ? Math.cbrt(t) : 7.787 * t + 16 / 116.0; }
    static boolean seen(int argb) { return argb >>> 24 > 127; }
    static double far(double[] a, double[] b) { return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2])); }

    static int times(int argb, double k) {
        int out = 0xFF << 24;
        for (int s = 16; s >= 0; s -= 8) out |= Math.max(0, Math.min(255, (int) Math.round((argb >> s & 255) * k))) << s;
        return out;
    }

    static int mix(int a, int b, double share) {
        int out = 0xFF << 24;
        for (int s = 16; s >= 0; s -= 8) out |= (int) Math.round((a >> s & 255) * share + (b >> s & 255) * (1 - share)) << s;
        return out;
    }

    // ------------------------------------------------------------------ the canvas
    /** The picture and which of its lower pixels are his bare skin. */
    static final class Canvas {
        final BufferedImage im = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        final boolean[][] skin = new boolean[64][64];
        final boolean slim;
        Canvas(boolean slim) { this.slim = slim; }

        /** One pixel's own shade, the same in every picture: cloth is never one flat colour. */
        static double grain(int x, int y, int salt) { long h = (x * 73856093L ^ y * 19349663L ^ salt * 83492791L) * 2654435761L; return ((h >>> 16 & 0xFFFF) / 65535.0) * 2 - 1; }

        void px(Limb p, int side, boolean over, int x, int y, int c, double noise) {
            int[] f = face(p, side, over, slim);
            if (x < 0 || y < 0 || x >= f[2] || y >= f[3]) return;
            im.setRGB(f[0] + x, f[1] + y, times(c, 1 + noise * grain(f[0] + x, f[1] + y, 0)));
            if (!over) skin[f[0] + x][f[1] + y] = false;
        }
        void px(Limb p, int side, boolean over, int x, int y, int c) { px(p, side, over, x, y, c, 0.05); }

        void clear(Limb p, int side, int x, int y) { int[] f = face(p, side, true, slim); if (x >= 0 && y >= 0 && x < f[2] && y < f[3]) im.setRGB(f[0] + x, f[1] + y, 0); }

        /** Rows {@code from} to {@code to} all round a limb. */
        void round(Limb p, boolean over, int c, int from, int to, double noise) { for (int side = RIGHT; side <= BACK; side++) side(p, side, over, c, from, to, noise); }
        void side(Limb p, int side, boolean over, int c, int from, int to, double noise) { int[] f = face(p, side, over, slim); for (int y = from; y < Math.min(to, f[3]); y++) for (int x = 0; x < f[2]; x++) px(p, side, over, x, y, c, noise); }
        void end(Limb p, int side, boolean over, int c, double noise) { side(p, side, over, c, 0, 99, noise); }

        void bare(Limb p, int side, int x, int y, int c, double noise) { int[] f = face(p, side, false, slim); if (x >= f[2] || y >= f[3]) return; px(p, side, false, x, y, c, noise); skin[f[0] + x][f[1] + y] = true; }
    }

    // ------------------------------------------------------------------ the body
    private static void body(Canvas k, Figure f) {
        int tone = Figure.rgb(f.tone, 0xFFD9A982), hair = f.colour(Part.HAIR);
        for (Limb p : Limb.values()) for (int side = 0; side < 6; side++) { int[] a = face(p, side, false, k.slim); for (int y = 0; y < a[3]; y++) for (int x = 0; x < a[2]; x++) k.bare(p, side, x, y, tone, 0.05); }
        // the underwear: whoever switches the upper layer off sees no more than this
        int vest = 0xFFCFC9B8, shorts = 0xFF44444C;
        int[] at = ClothPaint.trunk(f.kind(Part.TOP));      // a top with bare shoulders shows them, and a bare belly under a short one
        if (at[1] > 0) k.round(Limb.BODY, false, vest, at[0], Math.min(at[1], 10), 0.04);
        if (at[0] == 0 && at[1] > 0) for (int side : new int[]{FRONT, BACK}) for (int x = 2; x < 6; x++) for (int y = 0; y < (side == FRONT && x > 2 && x < 5 ? 2 : 1); y++) k.bare(Limb.BODY, side, x, y, tone, 0.05);
        if (at[1] < 10) { k.bare(Limb.BODY, FRONT, 4, 8, times(tone, 0.78), 0.02); if (at[1] == 0) { for (int x : new int[]{1, 2, 5, 6}) k.bare(Limb.BODY, FRONT, x, 4, times(tone, 0.88), 0.03); for (int y = 1; y < 7; y++) k.bare(Limb.BODY, FRONT, 4, y, times(tone, 0.93), 0.03); for (int y = 1; y < 9; y++) k.bare(Limb.BODY, BACK, 4, y, times(tone, 0.9), 0.03); } }
        k.round(Limb.BODY, false, shorts, 10, 12, 0.05);
        k.end(Limb.BODY, BOTTOM, false, shorts, 0.05);
        for (Limb l : LEGS) { k.round(l, false, shorts, 0, f.kind(Part.LEGS).equals("bare legs") ? 2 : 3, 0.05); k.end(l, TOP, false, shorts, 0.05); }
        // the face: brows, eyes, the nose's shadow, the mouth, the ears
        int brow = f.kind(Part.HAIR).equals("bald") || f.kind(Part.HAIR).equals("bald on top") ? times(tone, 0.55) : times(hair, 0.9);
        for (int x : new int[]{1, 2, 5, 6}) k.px(Limb.HEAD, FRONT, false, x, 2, brow);
        for (int x : new int[]{1, 6}) k.px(Limb.HEAD, FRONT, false, x, 3, 0xFFEBEBE6, 0.02);
        for (int x : new int[]{2, 5}) k.px(Limb.HEAD, FRONT, false, x, 3, Figure.rgb(f.eyes, 0xFF3A5A8A), 0.02);
        for (int x : new int[]{3, 4}) k.bare(Limb.HEAD, FRONT, x, 4, times(tone, 0.85), 0.03);
        for (int x = 2; x < 6; x++) k.bare(Limb.HEAD, FRONT, x, 6, times(tone, 0.68), 0.03);
        for (int side : new int[]{RIGHT, LEFT}) for (int y = 3; y < 5; y++) k.bare(Limb.HEAD, side, 3, y, times(tone, 0.84), 0.03);
    }

    // ------------------------------------------------------------------ the genes
    /** Skins as thick as plate, and whether clothes go over them (the bark's gene lets him wear none). */
    static final Map<String, Boolean> THICK = Map.of("chitin", true, "bark", false);

    /** One gene's cover: the picture in the skin's own layout; {@code eyes}: it is an eye's colour (its pixel 0,0 the ball, 1,0 the pupil); {@code all}: over the hair too; {@code thick}: over the underwear. */
    record Cover(BufferedImage im, boolean eyes, boolean all, boolean thick) {}

    static Cover cover(String name) {
        try (InputStream in = SkinPaint.class.getResourceAsStream("/data/skins/" + name + ".png")) {
            return in == null ? null : new Cover(ImageIO.read(in), name.equals("slit"), name.equals("bark"), THICK.containsKey(name));
        } catch (Exception e) { return null; }
    }

    private static void wear(Canvas k, Cover c, double tone) {
        if (c.eyes()) {
            int[] f = face(Limb.HEAD, FRONT, false, k.slim);
            for (int x : new int[]{1, 6}) k.im.setRGB(f[0] + x, f[1] + 3, c.im().getRGB(0, 0));
            for (int x : new int[]{2, 5}) k.im.setRGB(f[0] + x, f[1] + 3, c.im().getRGB(1, 0));
            return;
        }
        for (Limb p : Limb.values()) for (int side = 0; side < 6; side++) {
            int[] f = face(p, side, false, k.slim), o = face(p, side, true, k.slim), g = face(p, side, false, false), t = face(p, side, true, false);
            for (int y = 0; y < f[3]; y++) for (int x = 0; x < f[2]; x++) {
                int px = f[0] + x, py = f[1] + y;
                boolean eye = p == Limb.HEAD && side == FRONT && y == 3 && (x == 1 || x == 2 || x == 5 || x == 6);
                boolean mine = k.skin[px][py] || c.thick() && p != Limb.HEAD || c.all() && p == Limb.HEAD && !eye;
                if (!mine) continue;
                int was = k.im.getRGB(px, py), now = c.im().getRGB(g[0] + x, g[1] + y), up = c.im().getRGB(t[0] + x, t[1] + y);
                if (seen(now)) k.im.setRGB(px, py, times(now, k.skin[px][py] ? shade(lab(was)[0], tone) : 1));
                if (c.all() && p == Limb.HEAD) k.im.setRGB(o[0] + x, o[1] + y, 0);
                if (seen(up) && !seen(k.im.getRGB(o[0] + x, o[1] + y))) k.im.setRGB(o[0] + x, o[1] + y, up);
            }
        }
    }

    /** How dark his own pixel is beside his tone: the shadow under a nose stays a shadow, softened. */
    private static double shade(double l, double tone) { return Math.max(0.62, Math.min(1.22, Math.pow(Math.max(4, l) / Math.max(4, tone), 0.8))); }

    // ------------------------------------------------------------------ the whole
    /** The figure with these covers on its skin, the first the lowest; {@code thick}: his clothes are worn further out, over the plates. */
    static BufferedImage paint(Figure f, List<Cover> covers, boolean thick) {
        Canvas k = new Canvas(f.narrow);
        body(k, f);
        HeadPaint.hair(k, f);
        HeadPaint.beard(k, f);
        HeadPaint.mask(k, f);
        HeadPaint.hat(k, f);
        if (!thick) ClothPaint.dress(k, f);
        if (covers.stream().noneMatch(Cover::all)) HeadPaint.mane(k, f);      // what grows over all of the head leaves no hair to fall on the shoulders (the 257th: the bark's ponytail had only its lower half)
        double tone = lab(Figure.rgb(f.tone, 0))[0];
        for (Cover c : covers) wear(k, c, tone);
        return k.im;
    }

    static byte[] png(BufferedImage im) throws Exception { java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream(); ImageIO.write(im, "png", b); return b.toByteArray(); }

    // ------------------------------------------------------------------ somebody's own picture, for its colours (Figure#from)
    /** 64 x 64 whatever came (the old 64 x 32 has one arm and one leg: the other is its mirror); null = no skin. */
    static BufferedImage whole(BufferedImage in) {
        if (in == null || in.getWidth() != 64 || in.getHeight() != 64 && in.getHeight() != 32) return null;
        BufferedImage o = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < in.getHeight(); y++) for (int x = 0; x < 64; x++) o.setRGB(x, y, in.getRGB(x, y));
        if (in.getHeight() == 32) for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) if (in.getRGB(32, 0) == in.getRGB(x, y)) o.setRGB(x, y, 0);      // an old picture's hat layer filled with one colour is no hat
        return o;
    }

    /** What is seen of a face, the second layer over the first. */
    private static List<Integer> shown(BufferedImage s, Limb p, int side, int from, int to) {
        List<Integer> l = new ArrayList<>();
        int[] a = face(p, side, false, false), b = face(p, side, true, false);
        for (int y = from; y < to; y++) for (int x = 0; x < a[2]; x++) { int c = s.getRGB(b[0] + x, b[1] + y); if (!seen(c)) c = s.getRGB(a[0] + x, a[1] + y); if (seen(c)) l.add(c); }
        return l;
    }

    /** The colour there is most of on these rows; null = nothing is painted there. */
    static String most(BufferedImage s, Limb p, int side, int from, int to) {
        Map<Integer, Long> n = new TreeMap<>();
        List<Integer> l = shown(s, p, side, from, to);
        for (int c : l) { double[] a = lab(c); n.put(c, l.stream().filter(x -> far(lab(x), a) < 9).count()); }
        return n.isEmpty() ? null : Figure.hex(n.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey());
    }

    /** Human skin runs from red to yellow and is never grey nor glaring. */
    private static boolean human(double[] l) { double chroma = Math.hypot(l[1], l[2]), hue = Math.toDegrees(Math.atan2(l[2], l[1])); return l[0] > 24 && l[0] < 93 && chroma > 7 && chroma < 48 && hue > 22 && hue < 84; }

    /** The colour his face and his hands agree on, a human one before another; null = nothing there. */
    static double[] tone(BufferedImage s, boolean slim) {
        List<double[]> all = new ArrayList<>();
        for (int c : shown(s, Limb.HEAD, FRONT, 3, 7)) { all.add(lab(c)); all.add(lab(c)); }
        for (Limb a : ARMS) for (int side = RIGHT; side <= BACK; side++) { int[] f = face(a, side, false, slim); for (int y = 10; y < 12; y++) for (int x = 0; x < f[2]; x++) { int c = s.getRGB(f[0] + x, f[1] + y); if (seen(c)) all.add(lab(c)); } }
        double best = -1;
        double[] tone = null;
        for (double[] c : all) { double sum = (human(c) ? 1 : 0.25) * all.stream().mapToDouble(x -> Math.exp(-far(c, x) * far(c, x) / 100)).sum(); if (sum > best) { best = sum; tone = c; } }
        return tone;
    }

    // ------------------------------------------------------------------ the clothes as layers of the pack (thick skin)
    /** What is worn over the top and stands for it there; a dress's skirt for the trousers. */
    static final List<String> COATS = List.of("long coat", "poncho", "open shirt", "open checked shirt", "open suit jacket", "cardigan", "dress", "long dress");
    private static final Map<String, String> SKIRT_OF = Map.of("dress", "skirt", "long dress", "long skirt");

    /** Whose piece is worn there: the coat's instead of the top's, the dress's instead of the trousers'. */
    private static Part worn(Figure f, Part p) { return p == Part.TOP && COATS.contains(f.kind(Part.OVER)) || p == Part.LEGS && SKIRT_OF.containsKey(f.kind(Part.OVER)) ? Part.OVER : p; }

    /** Our pack's name of a piece of clothing worn as armour; "" = none is worn there. */
    static String asset(Figure f, Part p) {
        Part w = worn(f, p);
        String kind = p == Part.LEGS && w == Part.OVER ? SKIRT_OF.get(f.kind(w)) : f.kind(w);
        return w.none(kind) ? "" : assetName(p == Part.LEGS ? p : w, kind);
    }

    private static String assetName(Part p, String kind) { return "cloth_" + p.name().toLowerCase(java.util.Locale.ROOT) + "_" + kind.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_"); }

    static int assetColour(Figure f, Part p) { return f.colour(worn(f, p)); }

    /** The clothes of the pack: {its name, "humanoid" or "humanoid_leggings", its picture}. White as chalk: the game tints them. */
    static List<Object[]> layers() {
        List<Object[]> l = new ArrayList<>();
        int white = 0xFFDADADA;
        for (Part p : new Part[]{Part.TOP, Part.OVER, Part.LEGS, Part.FEET}) for (String kind : p.kinds) {
            if (p == Part.OVER ? !COATS.contains(kind) : p.none(kind)) continue;
            Canvas k = new Canvas(false);
            switch (p) { case TOP -> ClothPaint.top(k, kind, white, true); case OVER -> ClothPaint.over(k, kind, white, true); case LEGS -> ClothPaint.legs(k, kind, white, true); default -> ClothPaint.feet(k, kind, white); }
            BufferedImage o = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);      // the armour's own layout: one arm, one leg, the other its mirror
            for (Limb b : new Limb[]{Limb.BODY, Limb.RARM, Limb.RLEG}) for (int y = 0; y < 16; y++) for (int x = 0; x < 2 * (b.w + b.d); x++) o.setRGB(b.u + x, b.v + y, k.im.getRGB(b.ou + x, b.ov + y));
            l.add(new Object[]{assetName(p, kind), p == Part.LEGS ? "humanoid_leggings" : "humanoid", o});
        }
        return l;
    }

    /** {@code pack <the pack's assets/falloutak>}: writes the clothes and takes away what is drawn no more; {@code kinds <out.png>}: a sheet of every kind of every part, from the front, a side and the back; {@code skins <folder>}: the same, a skin each; {@code one [<out.png> <seed> <cover[!]>]...}: a skin alone, and what is worn over it when it is thick; {@code show <out.png> <seed> <n> [cover[!]]...}: a sheet of figures from the front, the side and the back ({@code !}: thick). */
    public static void main(String[] a) throws Exception {
        if (a[0].equals("pack")) {
            java.nio.file.Path root = java.nio.file.Path.of(a[1]);
            for (String d : new String[]{"equipment", "textures/entity/equipment/humanoid", "textures/entity/equipment/humanoid_leggings"}) for (java.io.File o : java.util.Objects.requireNonNull(root.resolve(d).toFile().listFiles((x, n) -> n.startsWith("cloth_")))) java.nio.file.Files.delete(o.toPath());
            for (Object[] l : layers()) {
                java.nio.file.Path pic = root.resolve("textures/entity/equipment/" + l[1] + "/" + l[0] + ".png");
                ImageIO.write((BufferedImage) l[2], "png", pic.toFile());
                java.nio.file.Files.writeString(root.resolve("equipment/" + l[0] + ".json"), "{\n  \"layers\": {\n    \"" + l[1] + "\": [\n      {\n        \"texture\": \"falloutak:" + l[0] + "\",\n        \"dyeable\": {\n          \"color_when_undyed\": 9139029\n        }\n      }\n    ]\n  }\n}\n");
            }
            System.out.println(layers().size() + " clothes");
            return;
        }
        if (a[0].equals("kinds")) { ImageIO.write(kinds(), "png", new java.io.File(a[1])); return; }
        if (a[0].equals("skins")) { for (Part p : Part.values()) for (String kind : p.kinds) ImageIO.write(paint(model(p, kind), List.of(), false), "png", new java.io.File(a[1], p.name() + "_" + kind.replace(' ', '_') + ".png")); return; }
        if (a[0].equals("one")) {
            for (int i = 1; i + 2 < a.length; i += 3) {
                Figure f = Figure.random(new java.util.Random(Long.parseLong(a[i + 1])));
                boolean thick = a[i + 2].endsWith("!");
                ImageIO.write(paint(f, a[i + 2].equals("-") ? List.of() : List.of(cover(a[i + 2].replace("!", ""))), thick), "png", new java.io.File(a[i]));
                if (thick) System.out.println(a[i + 1] + " Chest " + asset(f, Part.TOP) + " " + Figure.hex(assetColour(f, Part.TOP)) + " Legs " + asset(f, Part.LEGS) + " " + Figure.hex(assetColour(f, Part.LEGS)) + " Feet " + asset(f, Part.FEET) + " " + Figure.hex(assetColour(f, Part.FEET)));
            }
            return;
        }
        int n = Integer.parseInt(a[3]), rows = Math.max(1, a.length - 4), s = 6;
        BufferedImage sheet = new BufferedImage(n * 56 * s, rows * 36 * s, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = sheet.createGraphics();
        g.setColor(new java.awt.Color(0x3C4046)); g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        for (int r = 0; r < rows; r++) for (int i = 0; i < n; i++) {
            Figure f = Figure.random(new java.util.Random(Long.parseLong(a[2]) + i));
            List<Cover> c = new ArrayList<>();
            String on = a.length > 4 ? a[4 + r] : "-";
            if (!on.equals("-")) for (String x : on.replace("!", "").split(",")) c.add(cover(x));
            g.drawImage(view(paint(f, c, on.endsWith("!")), f.narrow), i * 56 * s + s, r * 36 * s + 2 * s, 54 * s, 32 * s, null);
        }
        ImageIO.write(sheet, "png", new java.io.File(a[1]));
    }

    /** One plain man in this kind of this part, for the sheets. */
    private static Figure model(Part p, String kind) {
        Figure f = Figure.plain("x").set(Part.HAIR, "short", "5A3A1E").set(Part.TOP, "shirt", "3A5A8A").set(Part.LEGS, "trousers", "56683E").set(Part.FEET, "boots", "3A2818").set(Part.HEAD, null, "8E1C1C").set(Part.MASK, null, "B4B4B4").set(Part.OVER, null, "7A5230").set(Part.HANDS, null, "1E1E22");
        f.tone = "D9A982"; f.eyes = "3A5A8A"; f.narrow = false;
        if (p == Part.OVER) f.set(Part.TOP, null, "B4B4B4");
        return f.set(p, kind, null);
    }

    /** Every kind of every part on him: the front, a side, the back. */
    private static BufferedImage kinds() {
        int s = 4, w = 48 * s, h = 44 * s, cols = 9, left = 88, rows = 0;
        for (Part p : Part.values()) rows += (p.kinds.size() + cols - 1) / cols;
        BufferedImage sheet = new BufferedImage(left + cols * w, rows * h, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new java.awt.Color(0x3C4046)); g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setColor(java.awt.Color.WHITE);
        int row = 0;
        for (Part p : Part.values()) {
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 12)); g.drawString(p.title, 6, row * h + 60);
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 12));
            for (int i = 0; i < p.kinds.size(); i++) {
                int x = left + i % cols * w, y = (row + i / cols) * h, at = x;
                BufferedImage v = view(paint(model(p, p.kinds.get(i)), List.of(), false), false);
                for (int[] part : new int[][]{{0, 16}, {18, 8}, {28, 16}}) { g.drawImage(v.getSubimage(part[0], 0, part[1], VIEW_H), at, y + 6, part[1] * s, VIEW_H * s, null); at += (part[1] + 2) * s; }
                g.drawString(p.kinds.get(i), x, y + 6 + VIEW_H * s + 15);
            }
            row += (p.kinds.size() + cols - 1) / cols;
        }
        return sheet;
    }

    // ------------------------------------------------------------------ seen from four sides
    static final int VIEW_W = 54, VIEW_H = 32;

    /** Him from the front, his right, the back and his left, side by side, the upper layer over the lower; empty = clear. */
    static BufferedImage view(BufferedImage skin, boolean slim) {
        BufferedImage v = new BufferedImage(VIEW_W, VIEW_H, BufferedImage.TYPE_INT_ARGB);
        int aw = slim ? 3 : 4;
        for (boolean over : new boolean[]{false, true}) {
            for (int back = 0; back < 2; back++) {
                int at = back * 28, side = back == 0 ? FRONT : BACK;
                Limb first = back == 0 ? Limb.RARM : Limb.LARM, second = back == 0 ? Limb.LARM : Limb.RARM, l1 = back == 0 ? Limb.RLEG : Limb.LLEG, l2 = back == 0 ? Limb.LLEG : Limb.RLEG;
                put(v, skin, Limb.HEAD, side, over, slim, at + 4, 0); put(v, skin, Limb.BODY, side, over, slim, at + 4, 8);
                put(v, skin, first, side, over, slim, at + 4 - aw, 8); put(v, skin, second, side, over, slim, at + 12, 8);
                put(v, skin, l1, side, over, slim, at + 4, 20); put(v, skin, l2, side, over, slim, at + 8, 20);
            }
            for (int left = 0; left < 2; left++) {
                int at = left == 0 ? 18 : 46, side = left == 0 ? RIGHT : LEFT;
                put(v, skin, Limb.HEAD, side, over, slim, at, 0);
                put(v, skin, left == 0 ? Limb.RLEG : Limb.LLEG, side, over, slim, at + 2, 20);
                put(v, skin, left == 0 ? Limb.RARM : Limb.LARM, side, over, slim, at + 2, 8);
            }
        }
        return v;
    }

    private static void put(BufferedImage v, BufferedImage s, Limb p, int side, boolean over, boolean slim, int x0, int y0) {
        int[] f = face(p, side, over, slim);
        for (int y = 0; y < f[3]; y++) for (int x = 0; x < f[2]; x++) { int c = s.getRGB(f[0] + x, f[1] + y); if (seen(c)) v.setRGB(x0 + x, y0 + y, c); }
    }
}
