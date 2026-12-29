package cz.lollywood.falloutak;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A GENE UNDER THE CLOTHES (TODO 273; the 252nd, Marek 12-29: *"the lower layer should be skin and clothes should be above that (with a few exceptions)"*). What a man wears can only be drawn OVER his skin, a pixel off it, so a green or a furred skin is made in HIS OWN
 * skin picture: his bare skin is found by its tone and takes the gene's cover ({@code data/skins/<name>.png}, painted by {@code tools/paint_genes.py} in the skin's own layout: the base layer, and tufts for the second one), every pixel keeping its shade; his hair, his hat,
 * his clothes and his eyes stay. Pure Java without the server: the tests and the preview run it ({@link #main}).
 * <ul>
 * <li><b>the tone</b>: the colour most of his face and his hands agree on, a human one before another ({@link #tone});</li>
 * <li><b>bare</b> ({@link #bare}): near that tone and nearer to it than to his coat's colour or his hair's; on the head the face, the ears and the nape (the crown only if he is bald), on the arms what reaches the hand or has its colour, on the trunk and the legs only what is quite that colour (a brown coat is none);</li>
 * <li><b>the eyes</b> ({@link #eyes}): looked for in rows 3 to 5, for every picture has them elsewhere; a mask and red cheeks sit by them.</li>
 * </ul>
 * The thresholds mine, tried on 32 skins of strangers and our own 21 people.
 */
final class SkinDye {
    private SkinDye() {}

    /** A part of the player's model in the picture: its faces' origin (base), the second layer's, its size. */
    enum Part {
        HEAD(0, 0, 32, 0, 8, 8, 8), BODY(16, 16, 16, 32, 8, 12, 4), RARM(40, 16, 40, 32, 4, 12, 4), LARM(32, 48, 48, 48, 4, 12, 4), RLEG(0, 16, 0, 32, 4, 12, 4), LLEG(16, 48, 0, 48, 4, 12, 4);
        final int u, v, ou, ov, w, h, d;
        Part(int u, int v, int ou, int ov, int w, int h, int d) { this.u = u; this.v = v; this.ou = ou; this.ov = ov; this.w = w; this.h = h; this.d = d; }
        boolean arm() { return this == RARM || this == LARM; }
    }

    /** A face of a part: 0 top, 1 bottom, 2 right (outer on the right limb), 3 front, 4 left, 5 back. Its rectangle, {@code slim}: arms three wide. */
    static int[] face(Part p, int side, boolean over, boolean slim) {
        int u = over ? p.ou : p.u, v = over ? p.ov : p.v, w = p.arm() && slim ? 3 : p.w, h = p.h, d = p.d;
        return switch (side) {
            case 0 -> new int[]{u + d, v, w, d};
            case 1 -> new int[]{u + d + w, v, w, d};
            case 2 -> new int[]{u, v + d, d, h};
            case 3 -> new int[]{u + d, v + d, w, h};
            case 4 -> new int[]{u + d + w, v + d, d, h};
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
    private static boolean seen(int argb) { return argb >>> 24 > 127; }
    static double far(double[] a, double[] b) { return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2])); }

    /** Human skin runs from red to yellow and is never grey nor glaring. */
    private static boolean human(double[] l) { double chroma = Math.hypot(l[1], l[2]), hue = Math.toDegrees(Math.atan2(l[2], l[1])); return l[0] > 24 && l[0] < 93 && chroma > 7 && chroma < 48 && hue > 22 && hue < 84; }

    private static int times(int argb, double k) {
        int out = 0xFF << 24;
        for (int s = 16; s >= 0; s -= 8) out |= Math.max(0, Math.min(255, (int) Math.round((argb >> s & 255) * k))) << s;
        return out;
    }

    // ------------------------------------------------------------------ the picture
    /** 64 x 64 whatever came (the old 64 x 32 has one arm and one leg: the other is its mirror); null = no skin. */
    static BufferedImage whole(BufferedImage in) {
        if (in == null || in.getWidth() != 64 || in.getHeight() != 64 && in.getHeight() != 32) return null;
        BufferedImage o = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < in.getHeight(); y++) for (int x = 0; x < 64; x++) o.setRGB(x, y, in.getRGB(x, y));
        if (in.getHeight() == 64) return o;
        for (int[] k : new int[][]{{0, 0}, {1, 1}, {2, 4}, {3, 3}, {4, 2}, {5, 5}})
            for (Part[] pair : new Part[][]{{Part.RARM, Part.LARM}, {Part.RLEG, Part.LLEG}}) {
                int[] a = face(pair[0], k[0], false, false), b = face(pair[1], k[1], false, false);
                for (int y = 0; y < a[3]; y++) for (int x = 0; x < a[2]; x++) o.setRGB(b[0] + a[2] - 1 - x, b[1] + y, o.getRGB(a[0] + x, a[1] + y));
            }
        for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) if (in.getRGB(32, 0) == in.getRGB(x, y)) o.setRGB(x, y, 0);      // an old picture's hat layer filled with one colour is no hat
        return o;
    }

    /** Arms three wide: the fourth column of the right arm's back face is empty. */
    static boolean slim(BufferedImage s) { for (int y = 20; y < 32; y++) if (seen(s.getRGB(54, y))) return false; return true; }

    // ------------------------------------------------------------------ the tone, the bare skin, the eyes
    /** What is seen of these faces, the second layer over the first. */
    private static List<double[]> shown(BufferedImage s, Part p, int side, int from, int to) {
        List<double[]> l = new ArrayList<>();
        int[] a = face(p, side, false, false), b = face(p, side, true, false);
        for (int y = from; y < to; y++) for (int x = 0; x < a[2]; x++) { int c = s.getRGB(b[0] + x, b[1] + y); if (!seen(c)) c = s.getRGB(a[0] + x, a[1] + y); if (seen(c)) l.add(lab(c)); }
        return l;
    }

    /** The colour there is most of. */
    private static double[] most(List<double[]> l) {
        double[] best = null;
        long n = 0;
        for (double[] c : l) { long k = l.stream().filter(x -> far(x, c) < 9).count(); if (k > n) { n = k; best = c; } }
        return n < 0.2 * l.size() ? null : best;
    }

    private static double share(List<double[]> l, double[] c) { return l.isEmpty() ? 0 : l.stream().filter(x -> far(x, c) < 13).count() / (double) l.size(); }

    /** The colour his face and his hands agree on; what covers his crown is hair or a hat and what covers his trunk is cloth, so they count for less. */
    static double[] tone(BufferedImage s, boolean slim) {
        List<double[]> all = new ArrayList<>();
        List<Double> weight = new ArrayList<>();
        int[] fb = face(Part.HEAD, 3, false, slim), fo = face(Part.HEAD, 3, true, slim);
        for (int y = 3; y < 7; y++) for (int x = 0; x < 8; x++) {      // the middle of the face says most; what a mask or a fringe hides says less
            int c = s.getRGB(fb[0] + x, fb[1] + y), o = s.getRGB(fo[0] + x, fo[1] + y);
            double w = (x > 1 && x < 6 ? 1.3 : 0.8) * (y == 6 ? 0.6 : 1);
            if (seen(c)) { all.add(lab(c)); weight.add(seen(o) ? 0.5 * w : w); }
            if (seen(o)) { all.add(lab(o)); weight.add(0.7 * w); }
        }
        List<double[]> crown = shown(s, Part.HEAD, 0, 0, 8), trunk = shown(s, Part.BODY, 3, 2, 12);
        crown.addAll(shown(s, Part.HEAD, 5, 0, 5));
        trunk.addAll(shown(s, Part.BODY, 5, 0, 12));
        for (Part p : new Part[]{Part.RARM, Part.LARM}) for (int side = 2; side < 6; side++) {
            int[] f = face(p, side, false, slim);
            for (int y = 10; y < 12; y++) for (int x = 0; x < f[2]; x++) { int c = s.getRGB(f[0] + x, f[1] + y); if (seen(c)) { all.add(lab(c)); weight.add(0.25); } }
        }
        double best = -1;
        double[] tone = null;
        for (double[] c : all) {
            double sum = 0;
            double[] mean = new double[3];
            for (int i = 0; i < all.size(); i++) {
                double d = far(c, all.get(i)), w = weight.get(i) * Math.exp(-d * d / 100);
                sum += w;
                for (int k = 0; k < 3; k++) mean[k] += w * all.get(i)[k];
            }
            double score = sum * (human(c) ? 1 : 0.25) * (1 - 0.75 * share(crown, c)) * (1 - 0.6 * share(trunk, c));
            if (score > best) { best = score; for (int k = 0; k < 3; k++) mean[k] /= sum; tone = mean; }
        }
        return tone;
    }

    private static boolean near(double[] l, double[] tone, boolean strict) {
        double dl = l[0] - tone[0], dc = Math.hypot(l[1] - tone[1], l[2] - tone[2]);
        return strict ? far(l, tone) < 11 : dl > -30 && dl < 18 && dc < 9 + 0.22 * Math.abs(dl);
    }

    /** Which pixels are his bare skin, both layers. */
    static boolean[][] bare(BufferedImage s, boolean slim, double[] tone) {
        boolean[][] b = new boolean[64][64];
        if (tone == null) return b;
        double[] cloth = most(shown(s, Part.BODY, 3, 2, 12)), back = most(shown(s, Part.BODY, 5, 0, 12)), legs = most(shown(s, Part.RLEG, 3, 0, 9)), hair = most(shown(s, Part.HEAD, 0, 0, 8));
        boolean man = human(tone);      // whoever has no human skin: his face and his hands alone, for his clothes may be of its colour
        for (boolean over : new boolean[]{false, true}) for (Part p : Part.values()) {
            int crown = 0;
            if (p == Part.HEAD) { int[] t = face(p, 0, over, slim); for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) { int c = s.getRGB(t[0] + x, t[1] + y); if (seen(c) && near(lab(c), tone, false)) crown++; } }
            for (int side = 0; side < 6; side++) {
                int[] f = face(p, side, over, slim);
                boolean[][] like = new boolean[f[2]][f[3]];
                for (int y = 0; y < f[3]; y++) for (int x = 0; x < f[2]; x++) {
                    int c = s.getRGB(f[0] + x, f[1] + y);
                    if (!seen(c)) continue;
                    boolean strict = p == Part.BODY || p == Part.RLEG || p == Part.LLEG;
                    boolean at = p != Part.HEAD ? man || p.arm() && (side == 1 || side > 1 && y > 8) : crown > 38 && man || (side == 3 ? y >= 1 : side == 5 ? y >= 4 : side == 1 || side != 0 && y >= 2);
                    double[] l = lab(c);
                    boolean hand = p.arm() && (side == 1 || side > 1 && y > 8);
                    like[x][y] = at && near(l, tone, strict) && (hand || (p == Part.HEAD ? side == 3 && y > 2 || !nearer(l, hair, tone) : !nearer(l, cloth, tone) && !nearer(l, back, tone) && !nearer(l, legs, tone)));
                }
                if (p.arm() && side > 1) keep(like, 9, 6); else if (p != Part.HEAD) keep(like, 99, 4);
                for (int y = 0; y < f[3]; y++) for (int x = 0; x < f[2]; x++) b[f[0] + x][f[1] + y] = like[x][y];
            }
        }
        return b;
    }

    /** It is his coat's colour (his hair's) rather than his skin's; one bare to the waist has no coat: his trunk is his tone. */
    private static boolean nearer(double[] l, double[] cloth, double[] tone) { return cloth != null && far(cloth, tone) > 6 && far(l, cloth) < far(l, tone); }

    /** Only the patches that reach row {@code from} or are {@code least} pixels large. */
    private static void keep(boolean[][] m, int from, int least) {
        int w = m.length, h = m[0].length;
        boolean[][] done = new boolean[w][h];
        for (int sx = 0; sx < w; sx++) for (int sy = 0; sy < h; sy++) {
            if (!m[sx][sy] || done[sx][sy]) continue;
            List<int[]> patch = new ArrayList<>();
            ArrayDeque<int[]> q = new ArrayDeque<>(List.of(new int[]{sx, sy}));
            done[sx][sy] = true;
            boolean low = false;
            while (!q.isEmpty()) {
                int[] a = q.poll();
                patch.add(a);
                low |= a[1] >= from;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = a[0] + d[0], y = a[1] + d[1];
                    if (x >= 0 && y >= 0 && x < w && y < h && m[x][y] && !done[x][y]) { done[x][y] = true; q.add(new int[]{x, y}); }
                }
            }
            if (!low && patch.size() < least) for (int[] a : patch) m[a[0]][a[1]] = false;
        }
    }

    /** His eyes: {row, the pupils' columns, the whites' columns} on the layer that shows ({@code [3][0]} 1 = the second); null = none found (a visor, a mask). */
    static int[][] eyes(BufferedImage s, boolean[][] bare, double[] tone) {
        int[][] best = null;
        double score = 0;
        for (int y = 3; y <= 5; y++) for (int over = 0; over < 2; over++) {
            int[] f = face(Part.HEAD, 3, over == 1, false);
            List<Integer> pupil = new ArrayList<>(), white = new ArrayList<>();
            double sum = 0;
            for (int x = 0; x < 4; x++) {
                int ca = s.getRGB(f[0] + x, f[1] + y), cb = s.getRGB(f[0] + 7 - x, f[1] + y);
                if (!seen(ca) || !seen(cb) || bare[f[0] + x][f[1] + y] || bare[f[0] + 7 - x][f[1] + y]) continue;
                double[] a = lab(ca), b = lab(cb);
                if (far(a, b) > 40) continue;      // an eye has its twin
                boolean w = a[0] > 70 && Math.hypot(a[1], a[2]) < 16 && (tone == null || far(a, tone) > 14);
                (w ? white : pupil).add(x); (w ? white : pupil).add(7 - x);
                sum += w ? 3 : 1;
            }
            if (pupil.isEmpty() || pupil.size() > 4 || white.size() > 4) continue;      // a whole dark row is a visor or a fringe
            if (white.isEmpty()) sum *= y == 4 ? 1.2 : 1;
            if (sum > score) { score = sum; best = new int[][]{{y}, pupil.stream().mapToInt(i -> i).toArray(), white.stream().mapToInt(i -> i).toArray(), {over}}; }
        }
        return best;
    }

    // ------------------------------------------------------------------ the dye
    /** One gene's cover: the picture in the skin's own layout; {@code eyes}: it is an eye's colour (its pixel 0,0 the ball, 1,0 the pupil); {@code by}: it sits by the eyes (painted for row 3); {@code all}: over the hair too, the eyes free. */
    record Cover(BufferedImage im, boolean eyes, boolean by, boolean all) {}

    static Cover cover(String name) {
        try (InputStream in = SkinDye.class.getResourceAsStream("/data/skins/" + name + ".png")) {
            return in == null ? null : new Cover(ImageIO.read(in), name.equals("slit"), List.of("mask", "cheeks").contains(name), name.equals("bark"));
        } catch (Exception e) { return null; }
    }

    /** His skin with these covers on, the first the lowest; null = it is no skin picture. */
    static BufferedImage dye(BufferedImage in, Boolean slimArms, List<Cover> covers) {
        BufferedImage s = whole(in);
        if (s == null) return null;
        boolean slim = slimArms == null ? slim(s) : slimArms;
        double[] tone = tone(s, slim);
        boolean[][] bare = bare(s, slim, tone);
        int[][] eyes = eyes(s, bare, tone);
        BufferedImage o = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        o.setData(s.getData());
        for (Cover c : covers) {
            if (c.eyes()) {
                if (eyes == null) continue;
                int[] f = face(Part.HEAD, 3, eyes[3][0] == 1, slim);
                int ball = c.im().getRGB(0, 0), pupil = c.im().getRGB(1, 0);
                for (int x : eyes[2]) o.setRGB(f[0] + x, f[1] + eyes[0][0], ball);
                for (int x : eyes[1]) o.setRGB(f[0] + x, f[1] + eyes[0][0], eyes[2].length == 0 ? ball : pupil);
                continue;
            }
            int down = c.by() && eyes != null ? eyes[0][0] - 3 : 0;
            for (boolean over : new boolean[]{false, true}) for (Part p : Part.values()) for (int side = 0; side < 6; side++) {
                int[] f = face(p, side, over, slim), base = face(p, side, false, slim), g = face(p, side, false, false), t = face(p, side, true, false);
                for (int y = 0; y < f[3]; y++) for (int x = 0; x < f[2]; x++) {
                    int px = f[0] + x, py = f[1] + y, was = s.getRGB(px, py);
                    boolean eye = p == Part.HEAD && side == 3 && eyes != null && y == eyes[0][0] && (has(eyes[1], x) || has(eyes[2], x));
                    boolean mine = bare[px][py] || c.all() && p == Part.HEAD && seen(was) && !eye;
                    int cy = p == Part.HEAD && side > 1 ? y - down : y;
                    if (cy < 0 || cy >= g[3]) continue;
                    if (mine && !eye) {
                        int k = c.im().getRGB(g[0] + x, g[1] + cy);
                        if (seen(k)) o.setRGB(px, py, times(k, shade(lab(was)[0], c.all() && !bare[px][py] ? lab(was)[0] : tone[0])));
                    } else if (over && !seen(was) && bare[base[0] + x][base[1] + y]) {      // tufts, where nothing lies over his skin
                        int k = c.im().getRGB(t[0] + x, t[1] + cy);
                        if (seen(k)) o.setRGB(px, py, k);
                    }
                }
            }
        }
        return o;
    }

    private static boolean has(int[] a, int x) { return Arrays.stream(a).anyMatch(i -> i == x); }

    /** How dark his own pixel is beside his tone: the shadow under a chin stays a shadow, softened. */
    private static double shade(double l, double tone) { return Math.max(0.62, Math.min(1.22, Math.pow(Math.max(4, l) / Math.max(4, tone), 0.8))); }

    /** The preview: in.png out.png name[,name]. */
    public static void main(String[] a) throws Exception {
        for (int i = 0; i + 2 < a.length; i += 3) {
            List<Cover> c = new ArrayList<>();
            for (String n : a[i + 2].split(",")) { Cover k = cover(n); if (k == null) throw new IllegalArgumentException("no cover " + n); c.add(k); }
            BufferedImage o = dye(ImageIO.read(new File(a[i])), null, c);
            if (o == null) { System.out.println(a[i] + ": no skin"); continue; }
            ImageIO.write(o, "png", new File(a[i + 1]));
        }
    }
}
