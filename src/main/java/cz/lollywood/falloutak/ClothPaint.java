package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Figure.Part;
import cz.lollywood.falloutak.SkinPaint.Canvas;
import cz.lollywood.falloutak.SkinPaint.Limb;

import java.util.List;

import static cz.lollywood.falloutak.SkinPaint.*;

/**
 * THE CLOTHES OF A FIGURE, painted for {@link SkinPaint} (276): on the upper layer, what is tight on the leg on the lower one. The kinds of the 257th (Marek 12-30: *"It is missing any female tops, bear chest, sweater, and suit"*; *"suspenders, female clothes
 * and open shirt, open suit"*; *"more skirt types, skinny pants, and naked"*), drawn after photographs ({@code D:/LollyWood-work/mc-bot/looks-ref/sheet.png}). {@code one}: in one colour alone, as a layer of the pack that the game tints (thick skin,
 * {@link SkinPaint#layers}), so nothing in a colour of its own.
 */
final class ClothPaint {
    private ClothPaint() {}

    /** Tops with bare shoulders: the first row of cloth under the straps, the row it ends at. */
    static int[] trunk(String top) {
        return switch (top) { case "strap top" -> new int[]{2, 12}; case "crop top" -> new int[]{2, 6}; case "corset" -> new int[]{3, 12}; case "chest wrap" -> new int[]{2, 5}; case "bare chest" -> new int[]{0, 0}; default -> new int[]{0, 12}; };
    }
    static final int LINEN = 0xFFE4E0D4;

    // ------------------------------------------------------------------ the pieces they share
    private static void sleeves(Canvas k, int c, int to, double noise) { for (Limb a : ARMS) { k.round(a, true, c, 0, to, noise); k.end(a, TOP, true, c, noise); } }

    private static void trunk(Canvas k, int c, double noise) { k.round(Limb.BODY, true, c, 0, 12, noise); k.end(Limb.BODY, TOP, true, c, noise); k.end(Limb.BODY, BOTTOM, true, times(c, 0.8), noise); }

    /** Two straps over the shoulders to the row {@code to}. */
    private static void straps(Canvas k, int c, int left, int right, int to) {
        for (int side : new int[]{FRONT, BACK}) for (int x : new int[]{left, right}) for (int y = 0; y < to; y++) k.px(Limb.BODY, side, true, x, y, c);
        for (int x : new int[]{left, right}) for (int y = 0; y < 4; y++) k.px(Limb.BODY, TOP, true, x, y, c);
    }

    /** Blotches of three shades over whatever is painted there. */
    private static void blotches(Canvas k, Limb p, int c, int to) {
        for (int side = 0; side < 6; side++) { int[] a = face(p, side, true, k.slim); for (int y = 0; y < (side < 2 ? a[3] : to); y++) for (int x = 0; x < a[2]; x++) {
            double g = Canvas.grain(x / 2 + 5 * side + 31 * p.ordinal(), (y + x % 2) / 2, 12);
            if (Math.abs(g) > 0.25) k.px(p, side, true, x, y, times(c, g > 0.62 ? 1.35 : g > 0 ? 0.72 : g < -0.62 ? 0.42 : 1.12));
        } }
    }

    private static void checks(Canvas k, Limb p, int side, int c, int x, int y) { if ((x / 2 + y / 2) % 2 == 0 || y % 4 == 0) k.px(p, side, true, x, y, times(c, (x / 2 + y / 2) % 2 == 0 && y % 4 == 0 ? 0.45 : 0.65)); }

    /** A coarse knit: ribs with their stitches slanting, a ribbed hem and cuffs. */
    private static void knit(Canvas k, int c, int from) {
        for (Limb p : new Limb[]{Limb.BODY, Limb.RARM, Limb.LARM}) for (int side = RIGHT; side <= BACK; side++) { int[] a = face(p, side, true, k.slim); int to = p.arm() ? 10 : 12; for (int y = from; y < to; y++) for (int x = 0; x < a[2]; x++)
            if (seen(k.im.getRGB(a[0] + x, a[1] + y))) k.px(p, side, true, x, y, times(c, y >= to - 2 ? x % 2 == 0 ? 0.7 : 0.92 : x % 4 == 1 ? 0.72 : x % 4 == 3 ? 1.12 : (y + x / 2) % 2 == 0 ? 1.04 : 0.88), 0.03); }
    }

    // ------------------------------------------------------------------ the top
    static void top(Canvas k, String kind, int c, boolean one) {
        if (kind.equals("bare chest")) return;
        int silver = one ? times(c, 1.2) : 0xFFB0B0A8, linen = one ? times(c, 1.25) : LINEN;
        int[] at = trunk(kind);
        if (at[0] > 0) { bareShoulders(k, kind, c, at, silver); belt(k, kind, one, silver); return; }
        int to = switch (kind) { case "T-shirt" -> 4; case "blouse" -> 5; case "undershirt" -> 0; default -> 10; };
        trunk(k, c, 0.06);
        if (to > 0) sleeves(k, c, to, 0.06);
        switch (kind) {
            case "shirt" -> {
                for (int x : new int[]{2, 5}) k.px(Limb.BODY, FRONT, true, x, 0, times(c, 1.18));
                for (int y = 0; y < 12; y++) k.px(Limb.BODY, FRONT, true, 4, y, times(c, y % 3 == 1 ? 0.6 : 0.86));
                for (Limb a : ARMS) k.round(a, true, times(c, 0.85), 9, 10, 0.04);
            }
            case "checked shirt" -> { for (Limb p : new Limb[]{Limb.BODY, Limb.RARM, Limb.LARM}) for (int side = 0; side < 6; side++) { int[] a = face(p, side, true, k.slim); for (int y = 0; y < (side > 1 && p.arm() ? 10 : a[3]); y++) for (int x = 0; x < a[2]; x++) checks(k, p, side, c, x, y); } }
            case "sweater", "rolled-neck sweater" -> {
                knit(k, c, 0);
                if (kind.startsWith("rolled")) { k.round(Limb.BODY, true, times(c, 1.22), 0, 2, 0.03); for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 8; x++) k.px(Limb.BODY, side, true, x, 1, times(c, x % 2 == 0 ? 0.66 : 0.8), 0.02); k.end(Limb.BODY, TOP, true, times(c, 1.22), 0.03); }
                else for (int x = 2; x < 6; x++) k.px(Limb.BODY, FRONT, true, x, 0, times(c, 0.62));
            }
            case "hoodie" -> {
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
            case "suit" -> {      // buttoned: the shirt and the tie between the lapels, a handkerchief, the cuffs
                int tie = one ? times(c, 0.5) : Math.abs(lab(c)[1]) > 26 ? 0xFF23242C : 0xFF7A1E24;
                for (int[] w : new int[][]{{2, 0}, {5, 0}, {2, 1}, {5, 1}, {2, 2}, {5, 2}}) k.px(Limb.BODY, FRONT, true, w[0], w[1], linen, 0.02);
                for (int y = 0; y < 5; y++) { k.px(Limb.BODY, FRONT, true, 3, y, times(tie, y == 0 ? 1.35 : 1.1), 0.02); k.px(Limb.BODY, FRONT, true, 4, y, times(tie, y == 0 ? 1.2 : 0.9), 0.02); }
                for (int[] l : new int[][]{{1, 0}, {6, 0}, {1, 1}, {6, 1}, {1, 2}, {6, 2}, {2, 3}, {5, 3}, {2, 4}, {5, 4}}) k.px(Limb.BODY, FRONT, true, l[0], l[1], times(c, 0.68), 0.02);
                for (int y = 5; y < 12; y++) k.px(Limb.BODY, FRONT, true, 4, y, times(c, y == 6 || y == 8 ? 1.7 : 0.72), 0.02);
                k.px(Limb.BODY, FRONT, true, 6, 4, linen, 0.02);
                for (int x : new int[]{1, 6}) k.px(Limb.BODY, FRONT, true, x, 8, times(c, 0.66), 0.02);
                for (int y = 8; y < 12; y++) k.px(Limb.BODY, BACK, true, 4, y, times(c, 0.7), 0.02);
                for (Limb a : ARMS) k.round(a, true, linen, 9, 10, 0.02);
            }
            case "patched rags" -> {
                int[] cloth = {0xFF2E3A5A, 0xFF7A2E22, 0xFFB8A070, 0xFF3A4A2A, 0xFF5A2E4A};
                int[][] on = {{0, 3, 1, 2}, {0, 3, 5, 6}, {0, 5, 4, 2}, {0, 5, 1, 7}, {1, 2, 1, 3}, {1, 3, 0, 6}, {2, 4, 1, 1}, {2, 3, 1, 5}, {2, 5, 0, 7}};
                for (int i = 0; i < on.length; i++) {
                    int p = one ? times(c, i % 2 == 0 ? 0.6 : 1.25) : cloth[i % cloth.length];
                    for (int dx = 0; dx < 2; dx++) for (int dy = 0; dy < 3; dy++) k.px(DRESSED[on[i][0]], on[i][1], true, on[i][2] + dx, on[i][3] + dy, dx == 0 && dy == 0 ? times(p, 0.4) : p, 0.08);
                }
                for (int side = RIGHT; side <= BACK; side++) for (int x = 1; x < 8; x += 3) k.clear(Limb.BODY, side, x, 11);
            }
            case "T-shirt" -> { for (int x = 3; x < 5; x++) k.clear(Limb.BODY, FRONT, x, 0); for (Limb a : ARMS) k.round(a, true, times(c, 0.82), 3, 4, 0.04); }
            case "undershirt" -> { for (int side : new int[]{FRONT, BACK}) for (int x = 2; x < 6; x++) for (int y = 0; y < (side == FRONT && x > 2 && x < 5 ? 2 : 1); y++) k.clear(Limb.BODY, side, x, y); k.end(Limb.BODY, TOP, true, c, 0.05); }
            case "blouse" -> {      // puffed sleeves, a bow at the neck, taken in at the waist
                for (Limb a : ARMS) for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 4; x++) { for (int y = 0; y < 4; y++) k.px(a, side, true, x, y, times(c, x % 2 == 0 ? 0.9 : 1.1), 0.02); k.px(a, side, true, x, 4, times(c, 0.7), 0.02); }
                for (int x = 2; x < 6; x++) k.px(Limb.BODY, FRONT, true, x, 0, times(c, 1.25), 0.02);
                for (int[] b : new int[][]{{2, 1}, {5, 1}, {3, 2}, {4, 2}, {3, 3}}) k.px(Limb.BODY, FRONT, true, b[0], b[1], times(c, 1.25), 0.02);
                for (int x = 3; x < 5; x++) k.px(Limb.BODY, FRONT, true, x, 1, times(c, 0.68), 0.02);
                for (int y = 4; y < 11; y += 2) k.px(Limb.BODY, FRONT, true, 4, y, times(c, 0.6), 0.02);
                waist(k, c, 0.76);
            }
            default -> { }
        }
        belt(k, kind, one, silver);
    }

    /** Darker at the sides and behind the ribs: narrower there. */
    private static void waist(Canvas k, int c, double dark) {
        for (int y = 6; y < 9; y++) { for (int side : new int[]{FRONT, BACK}) for (int x : new int[]{0, 7}) k.px(Limb.BODY, side, true, x, y, times(c, dark), 0.02); for (int side : new int[]{RIGHT, LEFT}) for (int x = 0; x < 4; x++) k.px(Limb.BODY, side, true, x, y, times(c, dark), 0.02); }
    }

    private static void bareShoulders(Canvas k, String kind, int c, int[] at, int silver) {
        for (int side = RIGHT; side <= BACK; side++) k.side(Limb.BODY, side, true, c, at[0], at[1], 0.05);
        if (at[1] == 12) k.end(Limb.BODY, BOTTOM, true, times(c, 0.8), 0.05);
        if (!kind.equals("chest wrap") && !kind.equals("corset")) straps(k, times(c, 0.9), 1, 6, 2);
        switch (kind) {
            case "strap top" -> { for (int x = 3; x < 5; x++) k.clear(Limb.BODY, FRONT, x, 2); for (int side : new int[]{RIGHT, LEFT}) k.side(Limb.BODY, side, true, times(c, 0.85), 2, 3, 0.02); waist(k, c, 0.8); }
            case "crop top" -> { for (int x = 3; x < 5; x++) k.clear(Limb.BODY, FRONT, x, 2); k.round(Limb.BODY, true, times(c, 0.72), 5, 6, 0.02); for (int y = 5; y < 8; y++) k.px(Limb.BODY, FRONT, true, y == 7 ? 5 : 3 + (y - 5), y, times(c, 0.85), 0.02); }
            case "corset" -> {      // whalebones, laced in front, a light trim
                for (int side = RIGHT; side <= BACK; side++) { int[] a = face(Limb.BODY, side, true, k.slim); for (int y = 3; y < 12; y++) for (int x = 0; x < a[2]; x++) k.px(Limb.BODY, side, true, x, y, times(c, x % 2 == 0 ? 0.72 : 1.08), 0.02); for (int x = 0; x < a[2]; x++) { k.px(Limb.BODY, side, true, x, 3, times(c, 1.5), 0.03); k.px(Limb.BODY, side, true, x, 11, times(c, 1.35), 0.03); } }
                for (int y = 4; y < 11; y++) for (int x = 3; x < 5; x++) k.px(Limb.BODY, FRONT, true, x, y, (x + y) % 2 == 0 ? silver : times(c, 0.45), 0.02);
                for (int x : new int[]{2, 5}) k.px(Limb.BODY, FRONT, true, x, 3, times(c, 1.5), 0.02);
                for (int x = 3; x < 5; x++) k.clear(Limb.BODY, FRONT, x, 3);
                waist(k, c, 0.6);
            }
            default -> { for (int side = RIGHT; side <= BACK; side++) { int[] a = face(Limb.BODY, side, true, k.slim); for (int y = 2; y < 5; y++) for (int x = 0; x < a[2]; x++) k.px(Limb.BODY, side, true, x, y, times(c, (y + (x + 3 * side) / 3) % 2 == 0 ? 0.78 : 1.06), 0.05); } k.px(Limb.BODY, FRONT, true, 5, 5, times(c, 0.85)); }      // strips of cloth wound round
        }
    }

    private static final List<String> BELTED = List.of("shirt", "checked shirt", "leather jacket", "patched rags", "T-shirt", "undershirt", "strap top");
    private static void belt(Canvas k, String kind, boolean one, int silver) {
        if (one || !BELTED.contains(kind)) return;
        k.round(Limb.BODY, true, 0xFF2A2018, 11, 12, 0.05);
        k.px(Limb.BODY, FRONT, true, 3, 11, silver); k.px(Limb.BODY, FRONT, true, 4, 11, silver);
    }

    // ------------------------------------------------------------------ over it
    static void over(Canvas k, String kind, int c, boolean one) {
        int silver = one ? times(c, 1.3) : 0xFFCDD2D7;
        switch (kind) {
            case "long coat" -> {
                trunk(k, c, 0.07);
                sleeves(k, c, 10, 0.07);
                for (Limb a : ARMS) k.round(a, true, times(c, 0.75), 8, 10, 0.05);
                if (!one) for (Limb l : SkinPaint.LEGS) { k.round(l, true, c, 0, 7, 0.07); k.round(l, true, times(c, 0.82), 6, 7, 0.05); }
                for (int y = 0; y < 12; y++) { k.px(Limb.BODY, FRONT, true, 3, y, times(c, 0.7)); k.px(Limb.BODY, FRONT, true, 4, y, y % 3 == 0 && y > 0 && !one ? 0xFFB87333 : times(c, 0.86)); }
                for (int x : new int[]{1, 2, 5, 6}) k.px(Limb.BODY, FRONT, true, x, 0, times(c, 1.2));
                k.round(Limb.BODY, true, times(c, 0.62), 8, 9, 0.04);
            }
            case "waistcoat" -> { for (int side = RIGHT; side <= BACK; side++) for (int y = 0; y < 11; y++) for (int x = 0; x < 8; x++) if (side != FRONT || (x < 3 || x > 4)) k.px(Limb.BODY, side, true, x, y, times(c, side == FRONT && (x == 2 || x == 5) ? 0.75 : 1), 0.06); for (int y = 2; y < 10; y += 3) k.px(Limb.BODY, FRONT, true, 5, y, silver); }
            case "suspenders" -> {      // two in front, crossing behind, their clips on the trousers
                straps(k, c, 1, 6, 0);
                for (int y = 0; y < 12; y++) for (int x : new int[]{1, 6}) k.px(Limb.BODY, FRONT, true, x, y, y == 10 ? silver : times(c, y == 9 ? 0.6 : 1), 0.03);
                for (int y = 0; y < 12; y++) { int d = Math.min(2, y / 2); for (int x : new int[]{1 + d, 6 - d}) k.px(Limb.BODY, BACK, true, x, y, y == 10 ? silver : times(c, y == 4 ? 0.6 : 1), 0.03); }
            }
            case "open shirt", "open checked shirt", "open suit jacket" -> {
                boolean suit = kind.contains("suit"), checked = kind.contains("checked");
                sleeves(k, c, 10, 0.05);
                k.end(Limb.BODY, TOP, true, c, 0.05);
                for (int side : new int[]{RIGHT, LEFT, BACK}) k.side(Limb.BODY, side, true, c, 0, 12, 0.05);
                for (int y = 0; y < 12; y++) for (int x : y % 5 == 4 && !suit ? new int[]{0, 1, 7} : new int[]{0, 1, 6, 7}) k.px(Limb.BODY, FRONT, true, x, y, c, 0.05);
                if (checked) { for (Limb a : ARMS) for (int side = RIGHT; side <= BACK; side++) for (int y = 0; y < 10; y++) for (int x = 0; x < 4; x++) checks(k, a, side, c, x, y); for (int side = RIGHT; side <= BACK; side++) for (int y = 0; y < 12; y++) for (int x = 0; x < 8; x++) if (side != FRONT || x < 2 || x > 5) checks(k, Limb.BODY, side, c, x, y); }
                if (suit) {
                    for (int y = 0; y < 7; y++) for (int x : new int[]{y < 4 ? 2 : 1, y < 4 ? 5 : 6}) k.px(Limb.BODY, FRONT, true, x, y, times(c, 0.66), 0.02);
                    k.px(Limb.BODY, FRONT, true, 6, 4, one ? times(c, 1.3) : LINEN, 0.02);
                    k.px(Limb.BODY, FRONT, true, 6, 8, times(c, 1.6), 0.02);
                    for (int y = 8; y < 12; y++) k.px(Limb.BODY, BACK, true, 4, y, times(c, 0.7), 0.02);
                    if (!one) for (Limb l : SkinPaint.LEGS) { int out = l == Limb.RLEG ? RIGHT : LEFT; k.side(l, out, true, c, 0, 2, 0.05); k.side(l, BACK, true, c, 0, 2, 0.05); k.px(l, FRONT, true, l == Limb.RLEG ? 0 : 3, 0, c, 0.05); }
                } else {
                    for (int x : new int[]{1, 2, 5, 6}) k.px(Limb.BODY, FRONT, true, x, 0, times(c, 1.25), 0.02);      // the collar
                    for (int y = 1; y < 12; y++) for (int x : new int[]{1, 6}) if (!checked && k.im.getRGB(face(Limb.BODY, FRONT, true, k.slim)[0] + x, face(Limb.BODY, FRONT, true, k.slim)[1] + y) != 0) k.px(Limb.BODY, FRONT, true, x, y, times(c, 0.82), 0.03);
                }
                for (Limb a : ARMS) k.round(a, true, times(c, 0.78), 9, 10, 0.03);
            }
            case "cardigan" -> {      // knitted, open to the breast, buttoned below
                sleeves(k, c, 10, 0.05);
                k.end(Limb.BODY, TOP, true, c, 0.05);
                for (int side : new int[]{RIGHT, LEFT, BACK}) k.side(Limb.BODY, side, true, c, 0, 12, 0.05);
                for (int y = 0; y < 12; y++) for (int x = 0; x < 8; x++) if (y > 4 || x < 2 + (y > 2 ? 1 : 0) || x > 5 - (y > 2 ? 1 : 0)) k.px(Limb.BODY, FRONT, true, x, y, c, 0.05);
                knit(k, c, 0);
                for (int y = 0; y < 12; y++) if (y < 5) for (int x : new int[]{y > 2 ? 2 : 1, y > 2 ? 5 : 6}) k.px(Limb.BODY, FRONT, true, x, y, times(c, 0.64), 0.02); else k.px(Limb.BODY, FRONT, true, 4, y, y % 2 == 0 ? silver : times(c, 0.64), 0.02);
            }
            case "dress", "long dress" -> {      // no sleeves: a bodice, a sash, a full skirt
                boolean lng = kind.startsWith("long");
                for (int side = RIGHT; side <= BACK; side++) k.side(Limb.BODY, side, true, c, 1, 12, 0.04);
                straps(k, c, 1, 6, 1); straps(k, c, 2, 5, lng ? 0 : 1);
                for (int x = 3; x < 5; x++) k.clear(Limb.BODY, FRONT, x, 1);
                waist(k, c, 0.78);
                k.round(Limb.BODY, true, one ? times(c, 0.55) : mix(c, 0xFFF0E8D8, 0.45), 8, 9, 0.02);
                if (!one) skirt(k, lng ? "long skirt" : "skirt", c);
                for (int y = 9; y < 12; y++) for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 8; x += 2) k.px(Limb.BODY, side, true, x, y, times(c, 0.84), 0.02);
            }
            case "apron" -> {
                straps(k, c, 2, 5, 2);
                for (int y = 2; y < 12; y++) for (int x = 1; x < 7; x++) k.px(Limb.BODY, FRONT, true, x, y, times(c, y == 2 ? 0.8 : x == 1 || x == 6 ? 0.88 : 1), 0.04);
                for (int side : new int[]{RIGHT, LEFT, BACK}) k.side(Limb.BODY, side, true, times(c, 0.8), 8, 9, 0.02);
                for (int[] b : new int[][]{{2, 7}, {5, 7}, {3, 8}, {4, 8}, {2, 9}, {5, 9}, {3, 10}}) k.px(Limb.BODY, BACK, true, b[0], b[1], times(c, 1.1), 0.02);
                for (int x = 2; x < 6; x++) for (int y = 9; y < 11; y++) k.px(Limb.BODY, FRONT, true, x, y, times(c, y == 9 ? 0.68 : 0.9), 0.02);
                if (!one) for (Limb l : SkinPaint.LEGS) for (int y = 0; y < 5; y++) for (int x = 0; x < 4; x++) if (x != (l == Limb.RLEG ? 0 : 3)) k.px(l, FRONT, true, x, y, times(c, y == 4 ? 0.8 : 1), 0.04);
            }
            case "shawl" -> {      // over the shoulders, a point down the back, held by a pin
                for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 8; x++) { int to = side == BACK ? 5 + (x < 4 ? x : 7 - x) : side == FRONT ? x < 4 ? 3 + x : 10 - x : 5; for (int y = 0; y < to; y++) k.px(Limb.BODY, side, true, x, y, times(c, y == to - 1 ? x % 2 == 0 ? 0.6 : 1.3 : (x + y) % 4 == 0 ? 1.18 : 1), 0.05); }
                k.end(Limb.BODY, TOP, true, c, 0.05);
                sleeves(k, c, 4, 0.05);
                for (Limb a : ARMS) for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 4; x++) k.px(a, side, true, x, 4, times(c, x % 2 == 0 ? 0.6 : 1.3), 0.04);
                k.px(Limb.BODY, FRONT, true, 3, 3, silver); k.px(Limb.BODY, FRONT, true, 4, 3, times(silver, 0.7));
            }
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

    // ------------------------------------------------------------------ the legs
    static boolean skirted(String kind) { return kind.contains("skirt"); }

    private static void skirt(Canvas k, String kind, int c) {
        int to = switch (kind) { case "short skirt" -> 4; case "pleated skirt" -> 6; case "long skirt" -> 11; case "tattered skirt" -> 9; default -> 7; };
        for (Limb l : SkinPaint.LEGS) {
            int in = l == Limb.RLEG ? LEFT : RIGHT;
            k.end(l, TOP, true, c, 0.05);
            for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 4; x++) for (int y = 0; y < to; y++) {
                if (kind.startsWith("tattered") && y > 5 + 3 * Math.abs(Canvas.grain(x + 4 * side, l.ordinal(), 41))) { k.clear(l, side, x, y); continue; }
                double s = switch (kind) {
                    case "short skirt" -> y == to - 1 ? 0.78 : 1;
                    case "pleated skirt" -> y == to - 1 ? x % 2 == 0 ? 0.75 : 1.35 : x % 2 == 0 ? 0.62 : 1.12;
                    case "long skirt" -> x == 1 ? 0.78 : x == 3 && y > 2 ? 1.12 : y == to - 1 ? 0.7 : 1;
                    case "tattered skirt" -> 0.9 + 0.22 * Canvas.grain(x + 4 * side, y / 2, 42);
                    default -> x % 2 == 0 && y > 0 ? 0.84 : 1;
                };
                k.px(l, side, true, x, y, times(c, side == in ? 0.7 : s), 0.04);
            }
        }
    }

    static void legs(Canvas k, String kind, int c, boolean one) {
        if (kind.equals("bare legs")) return;
        if (skirted(kind)) { skirt(k, kind, c); k.round(Limb.BODY, true, times(c, 0.8), one ? 10 : 11, 12, 0.05); return; }
        if (kind.equals("skinny trousers")) {      // tight: on the leg's own layer, so it is thinner than any other
            for (Limb l : SkinPaint.LEGS) for (int side = 0; side < 6; side++) { if (side == BOTTOM) continue; int[] a = face(l, side, false, k.slim); for (int y = 0; y < (side == TOP ? 4 : 11); y++) for (int x = 0; x < a[2]; x++) k.px(l, side, one, x, y, times(c, side == TOP ? 1 : side == (l == Limb.RLEG ? LEFT : RIGHT) || (side == FRONT || side == BACK) && x == ((l == Limb.RLEG) == (side == FRONT) ? 3 : 0) ? 0.66 : side == FRONT && (y == 5 && x > 0 && x < 3 || y == 9) ? 0.82 : side == FRONT && y > 0 && y < 4 && x == 1 ? 1.14 : 1), 0.03); }
            k.round(Limb.BODY, one, times(c, 0.9), 10, 12, 0.04);
            return;
        }
        int to = kind.equals("shorts") ? 5 : 12;
        for (Limb l : SkinPaint.LEGS) {
            k.round(l, true, c, 0, to, 0.06);
            k.end(l, TOP, true, c, 0.06);
            int out = l == Limb.RLEG ? RIGHT : LEFT;
            switch (kind) {
                case "pocket trousers" -> { for (int x = 1; x < 4; x++) { k.px(l, out, true, x, 4, times(c, 0.62)); k.px(l, out, true, x, 5, times(c, 1.15)); k.px(l, out, true, x, 6, times(c, 1.15)); } k.px(l, FRONT, true, l == Limb.RLEG ? 0 : 3, 1, times(c, 0.65)); }
                case "torn trousers" -> { for (int[] h : l == Limb.RLEG ? new int[][]{{1, 5}, {2, 5}, {2, 6}} : new int[][]{{1, 4}, {2, 5}, {1, 5}}) k.clear(l, FRONT, h[0], h[1]); k.clear(l, BACK, 1, 7); k.px(l, FRONT, true, 0, 5, times(c, 1.3)); k.px(l, FRONT, true, 3, 5, times(c, 1.3)); }
                case "camouflage trousers" -> blotches(k, l, c, 12);
                case "suit trousers" -> { for (int side : new int[]{FRONT, BACK}) for (int y = 0; y < 12; y++) { k.px(l, side, true, l == Limb.RLEG ? 1 : 2, y, times(c, 1.24), 0.02); k.px(l, side, true, l == Limb.RLEG ? 2 : 1, y, times(c, 0.84), 0.02); } }      // the crease
                case "waders" -> k.round(l, true, times(c, 0.9), 5, 6, 0.04);
                default -> { for (int y = 0; y < Math.min(to, 9); y++) k.px(l, out, true, 2, y, times(c, 0.84)); }
            }
        }
        if (kind.equals("waders") || one) k.round(Limb.BODY, true, c, kind.equals("waders") ? 5 : 10, 12, 0.05);
        if (kind.equals("waders")) for (int side : new int[]{FRONT, BACK}) for (int y = 0; y < 5; y++) for (int x : new int[]{1, 6}) k.px(Limb.BODY, side, true, x, y, times(c, 0.75));
    }

    // ------------------------------------------------------------------ the feet and the hands
    static void feet(Canvas k, String kind, int c) {
        int from = switch (kind) { case "high boots" -> 6; case "shoes" -> 11; case "wrapped rags" -> 8; default -> 9; };
        for (Limb l : SkinPaint.LEGS) {
            k.round(l, true, c, from, 12, 0.06);
            k.end(l, BOTTOM, true, times(c, 0.6), 0.05);
            if (kind.equals("shoes")) k.side(l, FRONT, true, c, 10, 12, 0.05);
            if (kind.contains("boots")) { k.round(l, true, times(c, 1.2), from, from + 1, 0.05); for (int y = from + 1; y < 11; y++) k.px(l, FRONT, true, 1 + y % 2, y, times(c, 0.6)); k.round(l, true, times(c, 0.65), 11, 12, 0.04); }
            if (kind.equals("wrapped rags")) for (int side = RIGHT; side <= BACK; side++) for (int y = from; y < 12; y++) for (int x = 0; x < 4; x++) if ((x + 2 * y) % 4 == 0) k.px(l, side, true, x, y, times(c, 0.6));
        }
    }

    static void hands(Canvas k, String kind, int c) {
        if (kind.equals("bare")) return;
        for (Limb a : ARMS) { k.round(a, true, c, 10, kind.equals("gloves") ? 12 : 11, 0.05); if (kind.equals("gloves")) k.end(a, BOTTOM, true, times(c, 0.85), 0.05); }
    }

    // ------------------------------------------------------------------ all of it
    static void dress(Canvas k, Figure f) {
        String over = f.kind(Part.OVER), legs = f.kind(Part.LEGS);
        int c = f.colour(Part.LEGS);
        if (!legs.equals("waders") && !skirted(legs)) legs(k, legs, c, false);
        feet(k, f.kind(Part.FEET), f.colour(Part.FEET));
        if (trunk(f.kind(Part.TOP))[1] < 12 && !legs.equals("bare legs")) k.round(Limb.BODY, true, times(c, 0.85), 10, 12, 0.04);      // the waistband on a bare belly
        top(k, f.kind(Part.TOP), f.colour(Part.TOP), false);
        if (legs.equals("waders") || skirted(legs)) legs(k, legs, c, false);      // over the shirt, and over the boots' shafts when it is long
        if (skirted(legs) && !legs.equals("long skirt")) feet(k, f.kind(Part.FEET), f.colour(Part.FEET));
        hands(k, f.kind(Part.HANDS), f.colour(Part.HANDS));
        over(k, over, f.colour(Part.OVER), false);
        if (over.equals("dress")) feet(k, f.kind(Part.FEET), f.colour(Part.FEET));
    }
}
