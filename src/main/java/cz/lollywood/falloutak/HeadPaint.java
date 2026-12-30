package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Figure.Part;
import cz.lollywood.falloutak.SkinPaint.Canvas;
import cz.lollywood.falloutak.SkinPaint.Limb;

import static cz.lollywood.falloutak.SkinPaint.*;

/**
 * THE HEAD OF A FIGURE, painted for {@link SkinPaint} (276): its hair with what of it falls on the shoulders, the beard, what is worn over the mouth and what on the head. The kinds of the 257th (Marek 12-30: *"we are missing sime really wild and long hair,
 * some feminine hairstyles and the option for hair partially bald (at sides)"*; *"goatee and faces only are missing category. +I would add something like stubble only at places"*; *"I would add respirator and allowed respirator or rag to be worn together with
 * other hats. It is also missing female hats and formal hats like fedora"*), drawn after photographs ({@code D:/LollyWood-work/mc-bot/looks-ref/sheet.png}). The face's rows: 2 the brows, 3 the eyes (columns 1, 2, 5, 6: nothing ever lies on them), 6 the mouth;
 * the top's row 0 is the back of the head, its row 7 the forehead; the back's column 0 is his left.
 */
final class HeadPaint {
    private HeadPaint() {}

    /** The nearest column to his face, 7, on the head's right or left side. */
    static int fore(int side, int x) { return side == RIGHT ? x : 7 - x; }

    // ------------------------------------------------------------------ the hair
    /** Where it is cut so short that the skin shows through: all of it, or the sides alone. */
    static boolean cropped(String style, int side, int x, int y) {
        if (side == BOTTOM || side == FRONT) return false;
        return switch (style) {
            case "shaved", "mohawk" -> side == TOP || y < 4;
            case "shaved sides" -> side != TOP && y < 4;
            case "one side shaved" -> side == RIGHT ? y < 4 : side == TOP ? x < 2 : side == BACK && x > 4 && y < 4;
            case "bald on top" -> side == TOP && y < 6;
            default -> false;
        };
    }

    /** Does this hair grow here? */
    static boolean grows(String style, int side, int x, int y) {
        if (side == BOTTOM || List_NONE.contains(style)) return false;
        boolean edge = x == 0 || x == 7, front = side == FRONT, back = side == BACK, top = side == TOP;
        int fore = front || back || top ? 0 : fore(side, x);
        double g = Canvas.grain(x + 8 * side, 1, 21);      // each lock's own length
        return switch (style) {
            case "mohawk" -> x > 2 && x < 5 && (top || back && y < 6 || front && y == 0);
            case "bald on top" -> top ? y == 0 || edge && y < 5 : back ? y < 5 : !front && y < 4 && fore < 4;
            case "receding" -> top ? y < 5 || y < 7 && x > 2 && x < 5 : back ? y < 5 : !front && (y < 1 ? fore < 5 : y < 3 && fore < 4);
            case "shaved sides" -> top || (back ? y < 1 : front ? y == 0 || y == 1 && x > 3 : y < 1);
            case "one side shaved" -> top ? x > 1 : back ? x < 5 : front ? y == 0 && x > 1 || y == 1 && x > 3 || y == 2 && x == 7 || x == 7 : side == LEFT && (fore < 7 || y < 3);
            case "long" -> top || back || (front ? y == 0 || edge && y < 6 : y < 2 || fore <= 4);
            case "long, parted" -> top || back || (front ? y == 0 && x != 4 || y == 1 && (x < 3 || x > 5) || edge : y < 2 || fore != 7 || y > 2);
            case "waves" -> top || back || (front ? y == 0 || y == 1 && x != 3 && x != 4 || y == 2 && x == 0 || edge : true);
            case "wild" -> top || (back ? y < 6 + g : front ? y == 0 || y == 1 && x != 2 && x != 5 || y == 2 && (x == 0 || x == 3 || x == 4 || x == 7) || y == 3 && x == 3 || edge && y < (x == 0 ? 6 : 5) : y < 2 || fore < 7 && y < 5.5 + 2.5 * g);
            case "wild mane" -> top || back || (front ? y < 2 || y == 2 && x % 3 == 0 || edge : fore != 7 || y < 3 || y > 4);
            case "dreadlocks" -> top || back || (front ? y == 0 || y == 1 && x % 2 == 0 || edge && y < 7 : y < 2 || fore < 6);
            case "mullet" -> top || back || (front ? y == 0 || y == 1 && x > 0 && x < 7 && x % 3 != 0 : y < 2 || fore < 3 || fore < 5 && y < 4);
            case "bob" -> top || (back ? y < 7 : front ? y <= 1 || edge && y < 6 : y < 2 || fore != 7 && y < 6);
            case "pixie cut" -> top || (back ? y < 4 || y < 6 && x > 1 && x < 6 : front ? y == 0 || y == 1 && x > 0 || y == 2 && (x == 3 || x == 4 || x == 7) : y < 3 || fore < 3 && y < 4 || fore == 6 && y < 5);
            case "curls" -> top || (back ? y < 6 : front ? y == 0 || y == 1 && x % 3 != 1 || edge && y < 3 : y < 3 || fore < 4 && y < 6);
            case "afro" -> top || (back ? y < 7 : front ? y < 2 || edge && y < 5 : y < 3 || fore < 7 && y < 6);
            case "fringe" -> top || (back ? y < 5 : front ? y <= 1 || y == 2 && x % 2 == 0 : y < 2 || fore < 4 && y < 4);
            case "side parting" -> top || (back ? y < 5 : front ? y == 0 || y == 1 && (x < 4 || x == 7) || y == 2 && x == 0 : y < 2 || fore < 4 && y < 3);
            case "tied back" -> top || (back ? y < 4 || x > 2 && x < 5 : front ? y == 0 : y < 2 || fore < 4 && y < 3);
            case "high ponytail" -> top || (back ? y < 5 || x > 1 && x < 6 : front ? y == 0 || edge && y < 2 : y < 2 || fore < 5 && y < 4);
            case "bun" -> top || (back ? y < 5 : front ? y == 0 || edge && y < 3 : y < 2 || fore < 5 && y < 4);
            case "two plaits" -> top || (back ? y < 6 && (y < 5 || x != 3 && x != 4) : front ? y == 0 || y == 1 && x != 3 && x != 4 || edge && y < 4 : y < 3 || fore < 6 && y < 5 || fore > 3 && fore < 7);
            case "plait over the shoulder" -> top || (back ? y < 5 || x < 4 : front ? y == 0 || y == 1 && x > 2 || x == 7 : side == LEFT ? y < 2 || fore < 7 : y < 2 || fore < 5 && y < 4);
            default -> top || (back ? y < 5 : front ? y == 0 || y == 1 && edge : y < 2 || fore < 4 && y < 3);
        };
    }
    private static final java.util.List<String> List_NONE = java.util.List.of("bald", "shaved");

    /** A strand's own shade. */
    private static double strand(int side, int x, int y) { return 1 + 0.10 * Canvas.grain(x + 11 * side, 3, 7) + 0.05 * Canvas.grain(x, y + 9 * side, 8); }

    /** What this style does to a strand's shade: partings, waves, locks, the knot of a bun; 0 = a gap, nothing stands up here. */
    private static double shape(String style, int side, int x, int y) {
        return switch (style) {
            case "curls" -> Canvas.grain(x + 8 * side, y, 5) < -0.4 ? 0 : 1 + 0.2 * Canvas.grain(x, y + side, 6);
            case "afro" -> 1 + 0.26 * Canvas.grain(x + 8 * side, y, 6);
            case "wild", "wild mane" -> Canvas.grain(x + 8 * side, y / 2, 5) < -0.72 ? 0 : 1 + 0.24 * Canvas.grain(x + 8 * side, y / 3, 6);
            case "side parting" -> side == TOP && x == 4 ? 0.7 : 1;
            case "long, parted", "two plaits" -> side == TOP && x == 4 || style.equals("two plaits") && side == BACK && y < 5 && x == 4 ? 0.62 : 1;
            case "waves" -> (y + (x % 4 < 2 ? 0 : 1)) % 3 == 0 && side != TOP ? 0.8 : 1.06;
            case "dreadlocks" -> side == TOP ? (x + y / 2) % 2 == 0 ? 0.72 : 1.1 : (x + (side == BACK ? 0 : 1)) % 2 == 0 ? 0.62 : 1.15;
            case "shaved sides" -> side == TOP ? 1 + 0.16 * Canvas.grain(x / 2, 1, 6) : 1.05;
            case "high ponytail" -> side == BACK && x > 2 && x < 5 ? y == 1 ? 0.45 : 1.15 : side == BACK && (x == 2 || x == 5) && y > 1 ? 1.02 : 0.88;
            case "bun" -> bun(side, x, y) ? (side == BACK ? y == 0 && (x == 3 || x == 4) || (x == 2 || x == 5) && y == 1 : y == 1) ? 1.3 : 1.08 : side == BACK && y < 4 && x > 0 && x < 7 ? 0.6 : 0.92;
            default -> 1;
        };
    }
    private static boolean bun(int side, int x, int y) { return x > 1 && x < 6 && (side == BACK && y < 3 || side == TOP && y < 2); }

    static void hair(Canvas k, Figure f) {
        String style = f.kind(Part.HAIR);
        int c = f.colour(Part.HAIR), tone = Figure.rgb(f.tone, 0xFFD9A982);
        for (int side = 0; side < 6; side++) for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
            if (cropped(style, side, x, y)) k.bare(Limb.HEAD, side, x, y, mix(c, tone, (style.equals("bald on top") ? 0.08 : side == TOP || y < 3 ? 0.42 : 0.2) + (style.equals("bald on top") ? 0.05 : 0.12) * Canvas.grain(x + 8 * side, y, 4)), 0.03);      // stubble: his skin, only darker
            if (!grows(style, side, x, y)) continue;
            k.px(Limb.HEAD, side, false, x, y, times(c, 0.85 * strand(side, x, y)), 0);
            double s = shape(style, side, x, y);
            if (s > 0) k.px(Limb.HEAD, side, true, x, y, times(c, s * strand(side, x, y)), 0);
        }
    }

    // ------------------------------------------------------------------ what falls on the shoulders and the chest, over the clothes
    /** How many rows of the trunk's front or back this column of the hair covers. */
    static int falls(String style, int side, int x) {
        boolean back = side == BACK;
        double g = Canvas.grain(x + 8 * side, 2, 22);
        return switch (style) {
            case "long" -> !back || x < 1 || x > 6 ? 0 : x == 1 || x == 6 ? 2 : 3;
            case "long, parted" -> back ? x == 0 || x == 7 ? 3 : 5 : x == 0 || x == 7 ? 5 : x == 1 || x == 6 ? 4 : 0;
            case "waves" -> back ? x == 0 || x == 7 ? 4 : x % 2 == 0 ? 6 : 5 : x == 0 || x == 7 ? 6 : x == 1 || x == 6 ? 5 : x == 6 ? 3 : 0;
            case "wild mane" -> back ? (int) Math.round(8 + 2.4 * g) : x < 3 || x > 4 ? (int) Math.round((x == 0 || x == 7 ? 7 : 4.6) + 1.6 * g) : 0;
            case "dreadlocks" -> back ? (int) Math.round(7 + 1.7 * g) : x == 0 || x == 7 ? 6 : x == 1 || x == 6 ? 4 : 0;
            case "mullet" -> back && x > 0 && x < 7 ? x == 1 || x == 6 ? 1 : 2 : 0;
            case "one side shaved" -> back ? x == 0 ? 2 : x < 4 ? 3 : 0 : x > 5 ? 3 : 0;
            case "tied back" -> back && x > 2 && x < 5 ? 4 : 0;
            case "high ponytail" -> back ? x > 2 && x < 5 ? 6 : x == 2 || x == 5 ? 4 : 0 : 0;
            case "two plaits" -> !back && (x == 1 || x == 6) ? 7 : !back && (x == 0 || x == 7) ? 6 : 0;
            case "plait over the shoulder" -> !back && (x == 5 || x == 6) ? 8 : 0;
            default -> 0;
        };
    }

    static void mane(Canvas k, Figure f) {
        String style = f.kind(Part.HAIR);
        int c = f.colour(Part.HAIR);
        if (!f.kind(Part.HEAD).equals("hood")) for (int side : new int[]{FRONT, BACK}) for (int x = 0; x < 8; x++) {
            int n = falls(style, side, x);
            for (int y = 0; y < n; y++) {
                double s = switch (style) {
                    case "tied back" -> y == 0 ? 0.6 : 1;
                    case "waves" -> (y + 8 + (x % 4 < 2 ? 0 : 1)) % 3 == 0 ? 0.8 : 1.06;
                    case "wild mane" -> 1 + 0.24 * Canvas.grain(x + 8 * side, y / 3, 6);
                    case "dreadlocks" -> y == n - 2 ? 1.5 : (x + (side == BACK ? 0 : 1)) % 2 == 0 ? 0.62 : 1.15;
                    case "two plaits", "plait over the shoulder" -> y == n - 2 ? 0.35 : (y / 2 + x) % 2 == 0 ? 1.18 : 0.74;      // the strands crossing, tied at the end
                    default -> 1;
                };
                k.px(Limb.BODY, side, true, x, y, times(c, s * strand(side, x, y)), 0);
            }
        }
        if (style.equals("wild mane") && !f.kind(Part.HEAD).equals("hood")) for (Limb a : ARMS) for (int x = 0; x < 4; x++) { int n = 1 + (Canvas.grain(x, a.ordinal(), 23) > 0 ? 1 : 0); for (int y = 0; y < n; y++) k.px(a, BACK, true, x, y, times(c, strand(BACK, x, y)), 0); k.px(a, TOP, true, x, 0, times(c, strand(TOP, x, 0)), 0); }
        String beard = f.kind(Part.BEARD);
        if (!beard.equals("long beard") && !beard.equals("plaited beard")) return;
        boolean plait = beard.equals("plaited beard");
        int b = f.colour(Part.BEARD);
        for (int x = plait ? 3 : 1; x < (plait ? 5 : 7); x++) for (int y = 0; y < (plait ? 6 : x == 1 || x == 6 ? 1 : x == 2 || x == 5 ? 3 : 5); y++)
            k.px(Limb.BODY, FRONT, true, x, y, times(b, plait ? y == 4 ? 0.4 : (y / 2 + x) % 2 == 0 ? 1.15 : 0.76 : 1.04 + 0.14 * Canvas.grain(x, y / 2, 9)), 0.05);
    }

    // ------------------------------------------------------------------ the beard
    /** Is there a beard here: {@code front} by the face's column, else by the side's nearness to the face ({@link #fore}). */
    static boolean bearded(String style, boolean front, int x, int y) {
        boolean lips = y == 6 && x > 1 && x < 6, mouth = x > 1 && x < 6;
        if (front) return !lips && switch (style) {
            case "moustache" -> y == 5 && mouth;
            case "handlebar moustache" -> y == 5 && x > 0 && x < 7 || y == 6 && (x == 1 || x == 6);
            case "goatee" -> y == 7 && mouth;
            case "goatee and moustache", "stubble round the mouth" -> y == 5 && mouth || y == 6 && (x == 1 || x == 6) || y == 7 && x > 0 && x < 7;
            case "chin beard" -> y == 7 && x > 0 && x < 7 || y == 6 && (x == 1 || x == 6);
            case "sideburns" -> (x == 0 || x == 7) && y > 2 && y < 6;
            case "mutton chops" -> (x == 0 || x == 7) && y > 2 && y < 7 || (x == 1 || x == 6) && (y == 5 || y == 6);
            case "along the jaw" -> y == 7 || (x == 0 || x == 7) && y > 2;
            case "stubble on the cheeks" -> (x == 0 || x == 7) && y > 3 || (x == 1 || x == 6) && y > 4;
            case "patchy stubble" -> y > 4 && Canvas.grain(x, y, 31) > -0.1;
            case "stubble" -> y > 4;
            case "full beard", "long beard", "plaited beard" -> y > 4 || x == 0 || x == 7;
            default -> false;
        };
        return switch (style) {
            case "sideburns" -> x > 4 && y > 2 && y < 6;
            case "mutton chops" -> x > 3 && y > 2 && y < 7 && (y > 4 || x > 4);
            case "along the jaw" -> x > 3 && y == 7 || x > 4 && y == 6 || x > 5 && y > 2;
            case "stubble", "stubble on the cheeks" -> x > 3 && y > 4 && (y > 5 || x > 5);
            case "patchy stubble" -> x > 3 && y > 4 && (y > 5 || x > 5) && Canvas.grain(x, y, 32) > 0.1;
            case "full beard", "long beard", "plaited beard" -> x > 3 && y > 4 && (y > 5 || x > 5);
            default -> false;
        };
    }

    static void beard(Canvas k, Figure f) {
        String style = f.kind(Part.BEARD);
        int c = f.colour(Part.BEARD), tone = Figure.rgb(f.tone, 0xFFD9A982);
        boolean stubble = style.contains("stubble"), full = style.endsWith("beard") && !style.equals("chin beard");
        for (int side : new int[]{RIGHT, FRONT, LEFT}) for (int x = 0; x < 8; x++) for (int y = 3; y < 8; y++) {
            boolean front = side == FRONT;
            if (!bearded(style, front, front ? x : fore(side, x), y)) continue;
            if (stubble) { k.bare(Limb.HEAD, side, x, y, mix(c, tone, (front ? 0.3 : 0.26) + 0.12 * Canvas.grain(front ? x : x + 8 * side, y, 9)), 0.03); continue; }
            k.px(Limb.HEAD, side, false, x, y, times(c, 0.93), 0.08);
            if (full || y == 7 || !front || x == 0 || x == 7 || style.startsWith("handlebar") || style.equals("mutton chops")) k.px(Limb.HEAD, side, true, x, y, times(c, 1.04), 0.12);
        }
        if (full) k.end(Limb.HEAD, BOTTOM, false, times(c, 0.7), 0.06);
    }

    // ------------------------------------------------------------------ over the mouth: with any hat (the 257th)
    static void mask(Canvas k, Figure f) {
        String m = f.kind(Part.MASK);
        int c = f.colour(Part.MASK), strap = 0xFF24221F;
        Limb p = Limb.HEAD;
        switch (m) {
            case "rag over the mouth" -> {
                k.side(p, FRONT, true, c, 4, 8, 0.11);
                k.side(p, RIGHT, true, c, 4, 7, 0.11); k.side(p, LEFT, true, c, 4, 7, 0.11); k.side(p, BACK, true, c, 4, 6, 0.11);
                for (int x = 1; x < 7; x += 2) k.px(p, FRONT, true, x, 5, times(c, 0.8));
                k.px(p, BACK, true, 3, 6, times(c, 0.8)); k.px(p, BACK, true, 4, 6, times(c, 0.8));
            }
            case "cloth mask" -> {      // over the ears, two folds
                for (int y = 4; y < 8; y++) for (int x = 1; x < 7; x++) k.px(p, FRONT, true, x, y, times(c, y == 5 || y == 7 ? 0.84 : 1.05), 0.03);
                for (int y : new int[]{4, 7}) { k.px(p, FRONT, true, 0, y, times(c, 1.1), 0.02); k.px(p, FRONT, true, 7, y, times(c, 1.1), 0.02); }
                for (int side : new int[]{RIGHT, LEFT}) for (int x = 0; x < 8; x++) if (fore(side, x) > 3) for (int y : new int[]{4, 6}) if (y == 4 || fore(side, x) > 4) k.px(p, side, true, x, y, times(c, 1.1), 0.02);
            }
            case "respirator" -> {      // a moulded cup, a valve, two rubber bands round the head
                for (int y = 4; y < 8; y++) for (int x = 1; x < 7; x++) if (y > 4 && y < 7 || x > 1 && x < 6) k.px(p, FRONT, true, x, y, times(c, (x == 1 || x == 6 || y == 7 ? 0.8 : x == 2 && y == 5 ? 1.18 : 1)), 0.03);
                k.px(p, FRONT, true, 4, 6, times(c, 0.62)); k.px(p, FRONT, true, 3, 6, times(c, 0.72)); k.px(p, FRONT, true, 3, 4, 0xFF9A9A94);
                for (int side : new int[]{RIGHT, LEFT, BACK}) for (int x = 0; x < 8; x++) { int fore = side == BACK ? 0 : fore(side, x); k.px(p, side, true, x, side == BACK ? 2 : fore > 5 ? 4 : fore > 2 ? 3 : 2, 0xFFB9A668, 0.03); if (fore < 5) k.px(p, side, true, x, 6, 0xFFB9A668, 0.03); }
                for (int x : new int[]{0, 7}) k.px(p, FRONT, true, x, 5, 0xFFB9A668, 0.03);
            }
            case "half mask with filters" -> {      // rubber over the nose and the mouth, a filter on each cheek
                for (int y = 4; y < 8; y++) for (int x = 2; x < 6; x++) if (y > 4 || x > 2 && x < 5) k.px(p, FRONT, true, x, y, times(c, y == 4 ? 1.15 : x == 2 || x == 5 ? 0.7 : 0.9), 0.04);
                for (int x = 3; x < 5; x++) k.px(p, FRONT, true, x, 6, times(c, 0.45), 0.03);
                for (int x : new int[]{0, 1, 6, 7}) for (int y = 5; y < 8; y++) k.px(p, FRONT, true, x, y, y == 6 && (x == 0 || x == 7) ? 0xFFD8D4C8 : times(c, y == 6 ? 0.4 : 0.55), 0.04);
                for (int side : new int[]{RIGHT, LEFT, BACK}) for (int x = 0; x < 8; x++) {
                    int fore = side == BACK ? 0 : fore(side, x);
                    if (fore > 5) for (int y = 5; y < 8; y++) k.px(p, side, true, x, y, y == 6 && fore == 7 ? 0xFFD8D4C8 : times(c, y == 6 ? 0.4 : 0.55), 0.04);
                    else { k.px(p, side, true, x, 5, strap); if (side == BACK) k.px(p, side, true, x, 2, strap); else if (fore < 5) k.px(p, side, true, x, fore > 2 ? 4 : fore > 0 ? 3 : 2, strap); }
                }
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ on the head
    static void hat(Canvas k, Figure f) {
        String h = f.kind(Part.HEAD);
        int c = f.colour(Part.HEAD), ribbon = lab(c)[0] < 24 ? mix(c, 0xFFB8B4A8, 0.35) : times(c, 0.38);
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
            case "fedora" -> {      // the crown pinched, a ribbon with its bow on the left, the brim down in front and up behind
                k.end(p, TOP, true, c, 0.03);
                for (int y = 1; y < 8; y++) for (int x = 3; x < 5; x++) k.px(p, TOP, true, x, y, times(c, y > 5 ? 0.58 : 0.72), 0.03);
                for (int x : new int[]{2, 5}) for (int y = 5; y < 8; y++) k.px(p, TOP, true, x, y, times(c, 1.16), 0.03);
                k.round(p, true, c, 0, 1, 0.03);
                for (int x = 3; x < 5; x++) k.px(p, FRONT, true, x, 0, times(c, 0.62), 0.03);
                k.round(p, true, ribbon, 1, 2, 0.02);
                k.round(p, true, times(c, 0.86), 2, 3, 0.03);
                k.side(p, BACK, true, times(c, 1.15), 2, 3, 0.03);
                for (int x = 3; x < 5; x++) { k.px(p, LEFT, true, x, 0, ribbon, 0.02); k.px(p, LEFT, true, x, 1, times(ribbon, 1.35), 0.02); }
            }
            case "bowler hat" -> {      // round and hard: a light on the crown, the brim rolled up at the sides
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) { double d = Math.hypot(x - 3.5, y - 3.5); k.px(p, TOP, true, x, y, times(c, d > 4.4 ? 0.66 : d > 3.2 ? 0.88 : x < 4 && y > 3 && d < 2.4 ? 1.4 : 1.08), 0.02); }
                k.round(p, true, c, 0, 1, 0.02);
                k.round(p, true, ribbon, 1, 2, 0.02);
                k.round(p, true, times(c, 1.3), 2, 3, 0.02);
                for (int side : new int[]{RIGHT, LEFT}) for (int x = 2; x < 6; x++) { k.px(p, side, true, x, 1, times(c, 1.3), 0.02); k.px(p, side, true, x, 2, times(c, 0.6), 0.02); }
                for (int side = RIGHT; side <= BACK; side++) for (int x : new int[]{0, 7}) k.px(p, side, true, x, 0, times(c, 0.7), 0.02);
            }
            case "beret" -> {      // soft, pulled over to his right
                k.end(p, TOP, true, c, 0.05);
                k.px(p, TOP, true, 3, 3, times(c, 0.5)); k.px(p, TOP, true, 4, 4, times(c, 1.2));
                k.side(p, RIGHT, true, c, 0, 3, 0.05); k.side(p, LEFT, true, times(c, 0.55), 0, 1, 0.04);
                for (int x = 0; x < 8; x++) for (int side : new int[]{FRONT, BACK}) { int low = (side == FRONT ? x : 7 - x) < 2 ? 3 : (side == FRONT ? x : 7 - x) < 5 ? 2 : 1; for (int y = 0; y < low; y++) k.px(p, side, true, x, y, times(c, y == low - 1 ? 0.55 : 1), 0.05); }
                for (int x = 0; x < 8; x++) k.px(p, RIGHT, true, x, 2, times(c, 0.7));
            }
            case "cloche" -> {      // a bell down to the ears, a light ribbon and a flower on it
                k.end(p, TOP, true, c, 0.04);
                k.side(p, FRONT, true, c, 0, 2, 0.04); k.side(p, RIGHT, true, c, 0, 5, 0.04); k.side(p, LEFT, true, c, 0, 5, 0.04); k.side(p, BACK, true, c, 0, 5, 0.04);
                int light = mix(c, 0xFFF0E8D8, 0.4);
                k.side(p, FRONT, true, light, 1, 2, 0.02);
                for (int side : new int[]{RIGHT, LEFT, BACK}) { k.side(p, side, true, light, 2, 3, 0.02); k.side(p, side, true, times(c, 0.75), 4, 5, 0.04); }
                for (int side : new int[]{RIGHT, LEFT}) for (int x = 0; x < 8; x++) if (fore(side, x) > 5) k.clear(p, side, x, 4);
                int petal = 0xFFE8D8C8;
                k.px(p, LEFT, true, 3, 1, petal); k.px(p, LEFT, true, 2, 2, petal); k.px(p, LEFT, true, 4, 2, petal); k.px(p, LEFT, true, 3, 3, petal); k.px(p, LEFT, true, 3, 2, 0xFFC8A030);
            }
            case "sun hat" -> {      // woven, wide, a light ribbon tied behind
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) k.px(p, TOP, true, x, y, times(c, (x + y) % 2 == 0 ? 1.1 : 0.9), 0.02);
                for (int side = RIGHT; side <= BACK; side++) for (int x = 0; x < 8; x++) { k.px(p, side, true, x, 0, times(c, x % 2 == 0 ? 1.1 : 0.9), 0.02); k.px(p, side, true, x, 1, 0xFFE6E0D0, 0.03); k.px(p, side, true, x, 2, times(c, x % 2 == 0 ? 0.86 : 1.06), 0.02); if (side != FRONT) k.px(p, side, true, x, 3, times(c, x % 2 == 0 ? 0.7 : 0.6), 0.02); }
                for (int x : new int[]{0, 7}) k.px(p, FRONT, true, x, 3, times(c, 0.65), 0.02);
                for (int y = 2; y < 6; y++) { k.px(p, BACK, true, 3, y, 0xFFE6E0D0, 0.03); if (y < 5) k.px(p, BACK, true, 4, y, 0xFFD2CAB6, 0.03); }
            }
            case "hair band with a bow" -> {
                for (int x = 0; x < 8; x++) k.px(p, TOP, true, x, 5, c, 0.04);
                for (int side : new int[]{RIGHT, LEFT}) for (int y = 0; y < 4; y++) k.px(p, side, true, side == RIGHT ? 5 : 2, y, times(c, 0.9), 0.04);
                for (int[] b : new int[][]{{4, 4}, {4, 6}, {6, 4}, {6, 6}, {7, 4}, {7, 6}}) k.px(p, TOP, true, b[0], b[1], times(c, 1.18), 0.04);
                k.px(p, TOP, true, 5, 5, times(c, 0.6), 0.02);
                k.px(p, LEFT, true, 1, 0, times(c, 1.18), 0.04); k.px(p, LEFT, true, 3, 0, times(c, 1.18), 0.04); k.px(p, FRONT, true, 6, 0, times(c, 1.1), 0.04); k.px(p, FRONT, true, 7, 0, times(c, 0.8), 0.04);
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
            default -> { }
        }
    }
}
