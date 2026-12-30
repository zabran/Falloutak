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
 * The shapes began as those of our own drawn people ({@code tools/paint_skins.py}, *"Rest seems good."*). Pure Java without the server; {@link #main} writes the pack's clothes and a sheet of figures to look at.
 */
final class SkinPaint {
    private SkinPaint() {}

    /** Another picture for the same figure (the painter changed): it is signed anew. */
    static final String VERSION = "1";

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
    /** The nearest column to his face, 7, on the head's right or left side. */
    private static int fore(int side, int x) { return side == RIGHT ? x : 7 - x; }

    private static void body(Canvas k, Figure f) {
        int tone = Figure.rgb(f.tone, 0xFFD9A982), hair = f.colour(Part.HAIR);
        for (Limb p : Limb.values()) for (int side = 0; side < 6; side++) { int[] a = face(p, side, false, k.slim); for (int y = 0; y < a[3]; y++) for (int x = 0; x < a[2]; x++) k.bare(p, side, x, y, tone, 0.05); }
        // the underwear: whoever switches the upper layer off sees no more than this
        int vest = 0xFFCFC9B8, shorts = 0xFF44444C;
        k.round(Limb.BODY, false, vest, 0, 10, 0.04);
        for (int side : new int[]{FRONT, BACK}) for (int x = 2; x < 6; x++) for (int y = 0; y < (side == FRONT && x > 2 && x < 5 ? 2 : 1); y++) k.bare(Limb.BODY, side, x, y, tone, 0.05);
        k.round(Limb.BODY, false, shorts, 10, 12, 0.05);
        k.end(Limb.BODY, BOTTOM, false, shorts, 0.05);
        for (Limb l : LEGS) { k.round(l, false, shorts, 0, 3, 0.05); k.end(l, TOP, false, shorts, 0.05); }
        // the face: brows, eyes, the nose's shadow, the mouth, the ears
        int brow = f.kind(Part.HAIR).equals("bald") ? times(tone, 0.55) : times(hair, 0.9);
        for (int x : new int[]{1, 2, 5, 6}) k.px(Limb.HEAD, FRONT, false, x, 2, brow);
        for (int x : new int[]{1, 6}) k.px(Limb.HEAD, FRONT, false, x, 3, 0xFFEBEBE6, 0.02);
        for (int x : new int[]{2, 5}) k.px(Limb.HEAD, FRONT, false, x, 3, Figure.rgb(f.eyes, 0xFF3A5A8A), 0.02);
        for (int x : new int[]{3, 4}) k.bare(Limb.HEAD, FRONT, x, 4, times(tone, 0.85), 0.03);
        for (int x = 2; x < 6; x++) k.bare(Limb.HEAD, FRONT, x, 6, times(tone, 0.68), 0.03);
        for (int side : new int[]{RIGHT, LEFT}) for (int y = 3; y < 5; y++) k.bare(Limb.HEAD, side, 3, y, times(tone, 0.84), 0.03);
    }

    /** Does this hair grow here? */
    static boolean grows(String style, int side, int x, int y) {
        if (side == BOTTOM) return false;
        if (style.equals("mohawk")) return x > 2 && x < 5 && (side == TOP || side == BACK && y < 6 || side == FRONT && y == 0);
        if (style.equals("bald") || style.equals("shaved")) return false;
        if (side == TOP) return true;
        int fore = side == FRONT || side == BACK ? 0 : fore(side, x);
        boolean edge = x == 0 || x == 7;
        return switch (style) {
            case "long" -> side == BACK || (side == FRONT ? y == 0 || edge && y < 6 : y < 2 || fore <= 4);
            case "bob" -> side == BACK ? y < 7 : side == FRONT ? y <= 1 || edge && y < 6 : y < 2 || fore != 7 && y < 6;
            case "curls" -> side == BACK ? y < 6 : side == FRONT ? y == 0 || y == 1 && x % 3 != 1 || edge && y < 3 : y < 3 || fore < 4 && y < 6;
            case "fringe" -> side == BACK ? y < 5 : side == FRONT ? y <= 1 || y == 2 && x % 2 == 0 : y < 2 || fore < 4 && y < 4;
            case "side parting" -> side == BACK ? y < 5 : side == FRONT ? y == 0 || y == 1 && (x < 4 || x == 7) || y == 2 && x == 0 : y < 2 || fore < 4 && y < 3;
            case "tied back" -> side == BACK ? y < 4 || x > 2 && x < 5 : side == FRONT ? y == 0 : y < 2 || fore < 4 && y < 3;
            default -> side == BACK ? y < 5 : side == FRONT ? y == 0 || y == 1 && edge : y < 2 || fore < 4 && y < 3;
        };
    }

    /** A strand's own shade. */
    private static double strand(int side, int x, int y) { return 1 + 0.10 * Canvas.grain(x + 11 * side, 3, 7) + 0.05 * Canvas.grain(x, y + 9 * side, 8); }

    private static void hair(Canvas k, Figure f) {
        String style = f.kind(Part.HAIR);
        int c = f.colour(Part.HAIR), tone = Figure.rgb(f.tone, 0xFFD9A982);
        if (style.equals("shaved") || style.equals("mohawk"))
            for (int side : new int[]{TOP, RIGHT, LEFT, BACK}) for (int y = 0; y < (side == TOP ? 8 : 4); y++) for (int x = 0; x < 8; x++) k.bare(Limb.HEAD, side, x, y, mix(c, tone, (side == TOP || y < 3 ? 0.42 : 0.2) + 0.12 * Canvas.grain(x + 8 * side, y, 4)), 0.03);      // stubble: his skin, only darker
        for (int side = 0; side < 6; side++) for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
            if (!grows(style, side, x, y)) continue;
            k.px(Limb.HEAD, side, false, x, y, times(c, 0.85 * strand(side, x, y)), 0);
            if (style.equals("curls") && Canvas.grain(x + 8 * side, y, 5) < -0.4) continue;      // the gaps between the curls
            k.px(Limb.HEAD, side, true, x, y, times(c, (style.equals("curls") ? 1 + 0.2 * Canvas.grain(x, y + side, 6) : style.equals("side parting") && side == TOP && x == 4 ? 0.7 : 1) * strand(side, x, y)), 0);
        }
        beard(k, f, c, tone);
    }

    private static void beard(Canvas k, Figure f, int c, int tone) {
        String style = f.kind(Part.BEARD);
        if (style.equals("none")) return;
        boolean stubble = style.equals("stubble"), full = style.equals("full beard");
        for (int x = 0; x < 8; x++) for (int y = 4; y < 8; y++) {
            boolean edge = x < 2 || x > 5, lips = y == 6 && !edge;
            boolean on = switch (style) {
                case "moustache" -> y == 5 && !edge;
                case "chin beard" -> y == 7 && !edge || y == 6 && (x == 1 || x == 6) || y == 7 && (x == 1 || x == 6);
                default -> !lips && (y > 4 || full && (x == 0 || x == 7));
            };
            if (!on) continue;
            if (stubble) { k.bare(Limb.HEAD, FRONT, x, y, mix(c, tone, 0.3 + 0.12 * Canvas.grain(x, y, 9)), 0.03); continue; }
            k.px(Limb.HEAD, FRONT, false, x, y, times(c, 0.95), 0.08);
            if (full || y == 7) k.px(Limb.HEAD, FRONT, true, x, y, times(c, 1.05), 0.12);
        }
        if (!stubble && !full) return;
        for (int side : new int[]{RIGHT, LEFT}) for (int x = 0; x < 8; x++) for (int y = 5; y < 8; y++) {
            int fore = fore(side, x);
            if (fore < 4 || y == 5 && fore < 6) continue;
            if (stubble) { k.bare(Limb.HEAD, side, x, y, mix(c, tone, 0.26 + 0.12 * Canvas.grain(x + 8 * side, y, 9)), 0.03); continue; }
            k.px(Limb.HEAD, side, false, x, y, times(c, 0.9), 0.08);
            k.px(Limb.HEAD, side, true, x, y, c, 0.12);
        }
        if (full) k.end(Limb.HEAD, BOTTOM, false, times(c, 0.7), 0.06);
    }

    /** What falls on the shoulders, over the clothes. */
    private static void mane(Canvas k, Figure f) {
        String style = f.kind(Part.HAIR);
        int c = f.colour(Part.HAIR);
        if (style.equals("long") && !f.kind(Part.HEAD).equals("hood")) for (int x = 1; x < 7; x++) for (int y = 0; y < (x == 1 || x == 6 ? 2 : 3); y++) k.px(Limb.BODY, BACK, true, x, y, times(c, strand(BACK, x, y)), 0);
        if (style.equals("tied back")) for (int x = 3; x < 5; x++) for (int y = 0; y < 4; y++) k.px(Limb.BODY, BACK, true, x, y, times(c, strand(BACK, x, y) * (y == 0 ? 0.6 : 1)), 0);
    }

    // ------------------------------------------------------------------ on the head
    private static void hat(Canvas k, Figure f) {
        String h = f.kind(Part.HEAD);
        int c = f.colour(Part.HEAD);
        Limb p = Limb.HEAD;
        switch (h) {
            case "knitted cap" -> {
                k.end(p, TOP, true, c, 0.09);
                k.round(p, true, c, 0, 3, 0.09);
                for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 8; x += 2) k.px(p, side, true, x, 2, times(c, 0.78));
            }
            case "peaked cap" -> {
                k.end(p, TOP, true, c, 0.05);
                k.round(p, true, c, 0, 2, 0.05);
                k.side(p, FRONT, true, times(c, 0.5), 2, 3, 0.03);
                for (int x = 1; x < 7; x++) k.px(p, FRONT, true, x, 1, times(c, 0.85));
            }
            case "wide hat" -> {
                k.end(p, TOP, true, c, 0.07);
                k.round(p, true, times(c, 0.88), 0, 1, 0.07);
                k.round(p, true, times(c, 0.45), 1, 2, 0.05);
                k.round(p, true, times(c, 1.12), 2, 3, 0.05);
            }
            case "headscarf", "hood" -> {
                boolean hood = h.equals("hood");
                k.end(p, TOP, true, c, 0.07);
                for (int side : new int[]{RIGHT, LEFT, BACK}) k.side(p, side, true, c, 0, 8, 0.08);
                k.side(p, FRONT, true, c, 0, 1, 0.07);
                for (int y = 1; y < 8; y++) { k.px(p, FRONT, true, 0, y, times(c, hood ? 0.7 : 0.9)); k.px(p, FRONT, true, 7, y, times(c, hood ? 0.7 : 0.9)); }
                if (!hood) for (int x = 1; x < 7; x++) k.px(p, FRONT, true, x, 7, x == 3 || x == 4 ? times(c, 0.75) : c);
            }
            case "bandana" -> {
                k.end(p, TOP, true, c, 0.07);
                k.round(p, true, c, 0, 2, 0.08);
                for (int side = RIGHT; side <= BACK; side++) for (int x = 1; x < 8; x += 3) k.px(p, side, true, x, 0, times(c, 1.5));
                k.px(p, BACK, true, 3, 2, times(c, 0.8)); k.px(p, BACK, true, 4, 2, c); k.px(p, BACK, true, 3, 3, c);
            }
            case "goggles" -> {
                int strap = 0xFF1A1816, glass = mix(c, 0xFF28342C, 0.5);
                k.round(p, true, strap, 1, 2, 0.05);
                for (int x : new int[]{1, 2, 5, 6}) { k.px(p, FRONT, true, x, 1, glass); k.px(p, FRONT, true, x, 2, strap); k.px(p, FRONT, true, x, 0, strap); }
                k.px(p, FRONT, true, 1, 1, mix(glass, 0xFFFFFFFF, 0.5)); k.px(p, FRONT, true, 5, 1, mix(glass, 0xFFFFFFFF, 0.5));
            }
            case "rag over the mouth" -> {
                k.side(p, FRONT, true, c, 4, 8, 0.11);
                k.side(p, RIGHT, true, c, 4, 7, 0.11); k.side(p, LEFT, true, c, 4, 7, 0.11); k.side(p, BACK, true, c, 4, 6, 0.11);
                for (int x = 1; x < 7; x += 2) k.px(p, FRONT, true, x, 5, times(c, 0.8));
                k.px(p, BACK, true, 3, 6, times(c, 0.8)); k.px(p, BACK, true, 4, 6, times(c, 0.8));
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ the clothes; `one`: in one colour alone (a layer of the pack, tinted), so nothing in a colour of its own
    private static void sleeves(Canvas k, int c, int to, double noise) { for (Limb a : ARMS) { k.round(a, true, c, 0, to, noise); k.end(a, TOP, true, c, noise); } }

    private static void trunk(Canvas k, int c, double noise) { k.round(Limb.BODY, true, c, 0, 12, noise); k.end(Limb.BODY, TOP, true, c, noise); k.end(Limb.BODY, BOTTOM, true, times(c, 0.8), noise); }

    /** Blotches of three shades over whatever is painted there. */
    private static void blotches(Canvas k, Limb p, int c, int to) {
        for (int side = 0; side < 6; side++) { int[] a = face(p, side, true, k.slim); for (int y = 0; y < (side < 2 ? a[3] : to); y++) for (int x = 0; x < a[2]; x++) {
            double g = Canvas.grain(x / 2 + 5 * side + 31 * p.ordinal(), (y + x % 2) / 2, 12);
            if (Math.abs(g) > 0.25) k.px(p, side, true, x, y, times(c, g > 0.62 ? 1.35 : g > 0 ? 0.72 : g < -0.62 ? 0.42 : 1.12));
        } }
    }

    static void top(Canvas k, String kind, int c, boolean one) {
        int silver = one ? times(c, 1.2) : 0xFFB0B0A8;
        int to = switch (kind) { case "T-shirt" -> 4; case "undershirt" -> 0; default -> 10; };
        trunk(k, c, 0.06);
        if (to > 0) sleeves(k, c, to, 0.06);
        switch (kind) {
            case "shirt" -> {
                for (int x : new int[]{2, 5}) k.px(Limb.BODY, FRONT, true, x, 0, times(c, 1.18));
                for (int y = 0; y < 12; y++) k.px(Limb.BODY, FRONT, true, 4, y, times(c, y % 3 == 1 ? 0.6 : 0.86));
                for (Limb a : ARMS) k.round(a, true, times(c, 0.85), 9, 10, 0.04);
            }
            case "checked shirt" -> { for (Limb p : new Limb[]{Limb.BODY, Limb.RARM, Limb.LARM}) for (int side = 0; side < 6; side++) { int[] a = face(p, side, true, k.slim); for (int y = 0; y < (side > 1 && p.arm() ? 10 : a[3]); y++) for (int x = 0; x < a[2]; x++) if ((x / 2 + y / 2) % 2 == 0 || y % 4 == 0) k.px(p, side, true, x, y, times(c, (x / 2 + y / 2) % 2 == 0 && y % 4 == 0 ? 0.45 : 0.65)); } }
            case "jumper" -> {
                for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 8; x++) { if (x % 2 == 0) k.px(Limb.BODY, side, true, x, 11, times(c, 0.75)); for (int y = 1; y < 11; y += 2) if (x % 2 == 0) k.px(Limb.BODY, side, true, x, y, times(c, 0.9)); }
                for (int x = 2; x < 6; x++) k.px(Limb.BODY, FRONT, true, x, 0, times(c, 0.78));
                for (Limb a : ARMS) k.round(a, true, times(c, 0.78), 9, 10, 0.05);
            }
            case "hooded jumper" -> {
                k.side(Limb.BODY, BACK, true, times(c, 0.75), 0, 3, 0.05);
                for (int x = 2; x < 6; x++) for (int y = 7; y < 10; y++) k.px(Limb.BODY, FRONT, true, x, y, times(c, 0.82));
                for (int x = 1; x < 7; x++) k.px(Limb.BODY, FRONT, true, x, 0, times(c, 0.78));
                k.px(Limb.BODY, FRONT, true, 3, 1, one ? times(c, 1.3) : 0xFFC8C8C8); k.px(Limb.BODY, FRONT, true, 4, 2, one ? times(c, 1.3) : 0xFFC8C8C8);
            }
            case "work jacket" -> {
                for (int y = 0; y < 12; y++) k.px(Limb.BODY, FRONT, true, 4, y, times(c, 0.62));
                for (int x : new int[]{1, 2, 5, 6}) { k.px(Limb.BODY, FRONT, true, x, 3, times(c, 0.7)); for (int y = 4; y < 6; y++) k.px(Limb.BODY, FRONT, true, x, y, times(c, 1.14)); }
                k.round(Limb.BODY, true, times(c, 0.8), 0, 1, 0.05);
                for (Limb a : ARMS) { k.round(a, true, times(c, 0.8), 0, 1, 0.05); k.round(a, true, times(c, 0.7), 9, 10, 0.05); }
            }
            case "leather jacket" -> {
                for (int y = 0; y < 12; y++) k.px(Limb.BODY, FRONT, true, 4, y, y % 2 == 0 ? silver : times(c, 0.6));
                for (int x : new int[]{2, 3, 5, 6}) k.px(Limb.BODY, FRONT, true, x, 0, times(c, 1.6));
                k.px(Limb.BODY, FRONT, true, 2, 1, times(c, 1.4)); k.px(Limb.BODY, FRONT, true, 6, 1, times(c, 1.4));
                for (Limb a : ARMS) for (int x = 0; x < 4; x++) for (int y = 0; y < 4; y++) if ((x + y) % 2 == 0) k.px(a, TOP, true, x, y, silver);
            }
            case "camouflage jacket" -> { blotches(k, Limb.BODY, c, 12); for (Limb a : ARMS) blotches(k, a, c, 10); for (int y = 0; y < 12; y++) k.px(Limb.BODY, FRONT, true, 4, y, times(c, 0.55)); }
            case "patched rags" -> {
                int[] cloth = {0xFF2E3A5A, 0xFF7A2E22, 0xFFB8A070, 0xFF3A4A2A, 0xFF5A2E4A};
                int[][] at = {{0, 3, 1, 2}, {0, 3, 5, 6}, {0, 5, 4, 2}, {0, 5, 1, 7}, {1, 2, 1, 3}, {1, 3, 0, 6}, {2, 4, 1, 1}, {2, 3, 1, 5}, {2, 5, 0, 7}};
                for (int i = 0; i < at.length; i++) {
                    int p = one ? times(c, i % 2 == 0 ? 0.6 : 1.25) : cloth[i % cloth.length];
                    for (int dx = 0; dx < 2; dx++) for (int dy = 0; dy < 3; dy++) k.px(DRESSED[at[i][0]], at[i][1], true, at[i][2] + dx, at[i][3] + dy, dx == 0 && dy == 0 ? times(p, 0.4) : p, 0.08);
                }
                for (int side = RIGHT; side <= BACK; side++) for (int x = 1; x < 8; x += 3) k.clear(Limb.BODY, side, x, 11);
            }
            case "T-shirt" -> { for (int x = 3; x < 5; x++) k.clear(Limb.BODY, FRONT, x, 0); for (Limb a : ARMS) k.round(a, true, times(c, 0.82), 3, 4, 0.04); }
            case "undershirt" -> { for (int side : new int[]{FRONT, BACK}) for (int x = 2; x < 6; x++) for (int y = 0; y < (side == FRONT && x > 2 && x < 5 ? 2 : 1); y++) k.clear(Limb.BODY, side, x, y); k.end(Limb.BODY, TOP, true, c, 0.05); }
            default -> { }
        }
        if (List.of("shirt", "checked shirt", "leather jacket", "patched rags", "T-shirt", "undershirt").contains(kind) && !one) {
            k.round(Limb.BODY, true, 0xFF2A2018, 11, 12, 0.05);
            k.px(Limb.BODY, FRONT, true, 3, 11, silver); k.px(Limb.BODY, FRONT, true, 4, 11, silver);
        }
    }

    static void over(Canvas k, String kind, int c, boolean one) {
        int silver = one ? times(c, 1.3) : 0xFFCDD2D7;
        switch (kind) {
            case "long coat" -> {
                trunk(k, c, 0.07);
                sleeves(k, c, 10, 0.07);
                for (Limb a : ARMS) k.round(a, true, times(c, 0.75), 8, 10, 0.05);
                if (!one) for (Limb l : LEGS) { k.round(l, true, c, 0, 7, 0.07); k.round(l, true, times(c, 0.82), 6, 7, 0.05); }
                for (int y = 0; y < 12; y++) { k.px(Limb.BODY, FRONT, true, 3, y, times(c, 0.7)); k.px(Limb.BODY, FRONT, true, 4, y, y % 3 == 0 && y > 0 && !one ? 0xFFB87333 : times(c, 0.86)); }
                for (int x : new int[]{1, 2, 5, 6}) k.px(Limb.BODY, FRONT, true, x, 0, times(c, 1.2));
                k.round(Limb.BODY, true, times(c, 0.62), 8, 9, 0.04);
            }
            case "waistcoat" -> { for (int side = RIGHT; side <= BACK; side++) for (int y = 0; y < 11; y++) for (int x = 0; x < 8; x++) if (side != FRONT || (x < 3 || x > 4)) k.px(Limb.BODY, side, true, x, y, times(c, side == FRONT && (x == 2 || x == 5) ? 0.75 : 1), 0.06); for (int y = 2; y < 10; y += 3) k.px(Limb.BODY, FRONT, true, 5, y, silver); }
            case "poncho" -> {
                k.round(Limb.BODY, true, c, 0, 10, 0.07); k.end(Limb.BODY, TOP, true, c, 0.07);
                sleeves(k, c, 7, 0.07);
                k.round(Limb.BODY, true, times(c, 1.45), 5, 6, 0.05); k.round(Limb.BODY, true, times(c, 0.6), 7, 8, 0.05);
                for (Limb a : ARMS) { k.round(a, true, times(c, 1.45), 4, 5, 0.05); k.round(a, true, times(c, 0.6), 6, 7, 0.05); }
                for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 8; x += 2) k.px(Limb.BODY, side, true, x, 9, times(c, 0.6));
            }
            case "road vest" -> { for (int side = RIGHT; side <= BACK; side++) for (int y = 0; y < 11; y++) for (int x = 0; x < 8; x++) if (side != FRONT || y > 3 || x < 3 || x > 4) k.px(Limb.BODY, side, true, x, y, y == 6 || y == 9 ? silver : c, 0.07); }
            case "scarf" -> { k.round(Limb.BODY, true, c, 0, 2, 0.1); for (int y = 2; y < 6; y++) { k.px(Limb.BODY, FRONT, true, 5, y, times(c, y == 5 ? 0.7 : 1)); k.px(Limb.BODY, FRONT, true, 6, y, times(c, y == 5 ? 0.8 : 0.9)); } }
            default -> { }
        }
    }

    static void legs(Canvas k, String kind, int c, boolean one) {
        int to = switch (kind) { case "shorts" -> 5; case "skirt" -> 7; default -> 12; };
        for (Limb l : LEGS) {
            k.round(l, true, c, 0, to, 0.06);
            k.end(l, TOP, true, c, 0.06);
            int out = l == Limb.RLEG ? RIGHT : LEFT, in = l == Limb.RLEG ? LEFT : RIGHT;
            switch (kind) {
                case "pocket trousers" -> { for (int x = 1; x < 4; x++) { k.px(l, out, true, x, 4, times(c, 0.62)); k.px(l, out, true, x, 5, times(c, 1.15)); k.px(l, out, true, x, 6, times(c, 1.15)); } k.px(l, FRONT, true, l == Limb.RLEG ? 0 : 3, 1, times(c, 0.65)); }
                case "torn trousers" -> { for (int[] h : l == Limb.RLEG ? new int[][]{{1, 5}, {2, 5}, {2, 6}} : new int[][]{{1, 4}, {2, 5}, {1, 5}}) k.clear(l, FRONT, h[0], h[1]); k.clear(l, BACK, 1, 7); k.px(l, FRONT, true, 0, 5, times(c, 1.3)); k.px(l, FRONT, true, 3, 5, times(c, 1.3)); }
                case "camouflage trousers" -> blotches(k, l, c, 12);
                case "waders" -> k.round(l, true, times(c, 0.9), 5, 6, 0.04);
                case "skirt" -> { for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 4; x += 2) for (int y = 1; y < 7; y++) k.px(l, side, true, x, y, times(c, 0.84)); for (int y = 0; y < 7; y++) for (int x = 0; x < 4; x++) k.px(l, in, true, x, y, times(c, 0.7)); }
                default -> { for (int y = 0; y < Math.min(to, 9); y++) k.px(l, out, true, 2, y, times(c, 0.84)); }
            }
        }
        if (kind.equals("waders") || one) k.round(Limb.BODY, true, c, kind.equals("waders") ? 5 : 10, 12, 0.05);
        if (kind.equals("waders")) for (int side : new int[]{FRONT, BACK}) for (int y = 0; y < 5; y++) for (int x : new int[]{1, 6}) k.px(Limb.BODY, side, true, x, y, times(c, 0.75));
        if (kind.equals("skirt")) k.round(Limb.BODY, true, times(c, 0.8), 11, 12, 0.05);
    }

    static void feet(Canvas k, String kind, int c) {
        int from = switch (kind) { case "high boots" -> 6; case "shoes" -> 11; case "wrapped rags" -> 8; default -> 9; };
        for (Limb l : LEGS) {
            k.round(l, true, c, from, 12, 0.06);
            k.end(l, BOTTOM, true, times(c, 0.6), 0.05);
            if (kind.equals("shoes")) k.side(l, FRONT, true, c, 10, 12, 0.05);
            if (kind.contains("boots")) { k.round(l, true, times(c, 1.2), from, from + 1, 0.05); for (int y = from + 1; y < 11; y++) k.px(l, FRONT, true, 1 + y % 2, y, times(c, 0.6)); k.round(l, true, times(c, 0.65), 11, 12, 0.04); }
            if (kind.equals("wrapped rags")) for (int side = RIGHT; side <= BACK; side++) for (int y = from; y < 12; y++) for (int x = 0; x < 4; x++) if ((x + 2 * y) % 4 == 0) k.px(l, side, true, x, y, times(c, 0.6));
        }
    }

    private static void hands(Canvas k, String kind, int c) {
        if (kind.equals("bare")) return;
        for (Limb a : ARMS) { k.round(a, true, c, 10, kind.equals("gloves") ? 12 : 11, 0.05); if (kind.equals("gloves")) k.end(a, BOTTOM, true, times(c, 0.85), 0.05); }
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
        hair(k, f);
        hat(k, f);
        if (!thick) dress(k, f);
        mane(k, f);
        double tone = lab(Figure.rgb(f.tone, 0))[0];
        for (Cover c : covers) wear(k, c, tone);
        return k.im;
    }

    private static void dress(Canvas k, Figure f) {
        String over = f.kind(Part.OVER), legs = f.kind(Part.LEGS);
        legs(k, "waders".equals(legs) ? "trousers" : legs, f.colour(Part.LEGS), false);
        feet(k, f.kind(Part.FEET), f.colour(Part.FEET));
        top(k, f.kind(Part.TOP), f.colour(Part.TOP), false);
        if (legs.equals("waders") || legs.equals("skirt")) legs(k, legs, f.colour(Part.LEGS), false);      // over the shirt
        if (legs.equals("skirt")) feet(k, f.kind(Part.FEET), f.colour(Part.FEET));
        hands(k, f.kind(Part.HANDS), f.colour(Part.HANDS));
        over(k, over, f.colour(Part.OVER), false);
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
    static final List<String> COATS = List.of("long coat", "poncho");

    /** Our pack's name of a piece of clothing worn as armour; "" = none is worn there. */
    static String asset(Figure f, Part p) {
        if (p == Part.TOP && COATS.contains(f.kind(Part.OVER))) p = Part.OVER;
        return "cloth_" + p.name().toLowerCase(java.util.Locale.ROOT) + "_" + f.kind(p).toLowerCase(java.util.Locale.ROOT).replace(' ', '_').replace("-", "_");
    }

    static int assetColour(Figure f, Part p) { return f.colour(p == Part.TOP && COATS.contains(f.kind(Part.OVER)) ? Part.OVER : p); }

    /** The clothes of the pack: {its name, "humanoid" or "humanoid_leggings", its picture}. White as chalk: the game tints them. */
    static List<Object[]> layers() {
        List<Object[]> l = new ArrayList<>();
        int white = 0xFFDADADA;
        Figure f = new Figure();
        for (Part p : new Part[]{Part.TOP, Part.OVER, Part.LEGS, Part.FEET}) for (String kind : p.kinds) {
            if (p == Part.OVER && !COATS.contains(kind)) continue;
            Canvas k = new Canvas(false);
            switch (p) { case TOP -> top(k, kind, white, true); case OVER -> over(k, kind, white, true); case LEGS -> legs(k, kind, white, true); default -> feet(k, kind, white); }
            BufferedImage o = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);      // the armour's own layout: one arm, one leg, the other its mirror
            for (Limb b : new Limb[]{Limb.BODY, Limb.RARM, Limb.RLEG}) for (int y = 0; y < 16; y++) for (int x = 0; x < 2 * (b.w + b.d); x++) o.setRGB(b.u + x, b.v + y, k.im.getRGB(b.ou + x, b.ov + y));
            f.kind.clear();
            f.kind.put(p, kind);
            l.add(new Object[]{asset(f, p), p == Part.LEGS ? "humanoid_leggings" : "humanoid", o});
        }
        return l;
    }

    /** {@code pack <the pack's assets/falloutak>}: writes the clothes; {@code one [<out.png> <seed> <cover[!]>]...}: a skin alone, and what is worn over it when it is thick; {@code show <out.png> <seed> <n> [cover[!]]...}: a sheet of figures from the front, the side and the back ({@code !}: thick). */
    public static void main(String[] a) throws Exception {
        if (a[0].equals("pack")) {
            java.nio.file.Path root = java.nio.file.Path.of(a[1]);
            for (Object[] l : layers()) {
                java.nio.file.Path pic = root.resolve("textures/entity/equipment/" + l[1] + "/" + l[0] + ".png");
                ImageIO.write((BufferedImage) l[2], "png", pic.toFile());
                java.nio.file.Files.writeString(root.resolve("equipment/" + l[0] + ".json"), "{\n  \"layers\": {\n    \"" + l[1] + "\": [\n      {\n        \"texture\": \"falloutak:" + l[0] + "\",\n        \"dyeable\": {\n          \"color_when_undyed\": 9139029\n        }\n      }\n    ]\n  }\n}\n");
            }
            System.out.println(layers().size() + " clothes");
            return;
        }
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
