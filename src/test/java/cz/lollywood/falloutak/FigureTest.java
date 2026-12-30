package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Figure.Part;
import cz.lollywood.falloutak.SkinPaint.Limb;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** 276 (the 255th and the 256th): a character's look made in the game: {@link Figure}, {@link SkinPaint}, {@link FigureMenus}. */
class FigureTest extends MockGame {
    static List<SkinPaint.Cover> with(String... names) { List<SkinPaint.Cover> l = new ArrayList<>(); for (String n : names) l.add(java.util.Objects.requireNonNull(SkinPaint.cover(n), n)); return l; }

    /** How many pixels of a layer of a limb differ, and how many are painted. */
    private static int[] differ(BufferedImage a, BufferedImage b, Limb p, boolean over, boolean slim) {
        int n = 0, seen = 0;
        for (int side = 0; side < 6; side++) { int[] f = SkinPaint.face(p, side, over, slim); for (int y = 0; y < f[3]; y++) for (int x = 0; x < f[2]; x++) { if (a.getRGB(f[0] + x, f[1] + y) != b.getRGB(f[0] + x, f[1] + y)) n++; if (SkinPaint.seen(a.getRGB(f[0] + x, f[1] + y))) seen++; } }
        return new int[]{n, seen};
    }

    /** *"genes and other effects changing skin would be set the the places that we know the bare skin should be in"*: whatever he wears, on whatever head, a gene's colour goes on his body and never on his clothes, his hair or his hat. */
    @Test
    void aGenePaintsTheBodyAlone() {
        for (int seed = 0; seed < 60; seed++) {
            Figure f = Figure.random(new Random(seed));
            BufferedImage plain = SkinPaint.paint(f, List.of(), false), green = SkinPaint.paint(f, with("green"), false);
            for (Limb p : Limb.values()) assertEquals(0, differ(plain, green, p, true, f.narrow)[0], f.text() + ": " + p + ", the upper layer");
            assertTrue(differ(plain, green, Limb.HEAD, false, f.narrow)[0] > 25, f.text() + ": his face");
            for (Limb p : SkinPaint.ARMS) { int[] d = differ(plain, green, p, false, f.narrow); assertEquals(d[1], d[0], f.text() + ": the whole arm, also under the sleeve"); }
            int hair = f.colour(Part.HAIR);
            if (List.of("long", "bob").contains(f.kind(Part.HAIR))) { int[] t = SkinPaint.face(Limb.HEAD, SkinPaint.TOP, false, f.narrow); assertEquals(plain.getRGB(t[0] + 3, t[1] + 3), green.getRGB(t[0] + 3, t[1] + 3), "hair stays hair " + Integer.toHexString(hair)); }
        }
    }

    /** The two faults of the 255th: *"The options with hat or no hair looks bad with head skin changes, because the other part of skin is missing."* */
    @Test
    void aBaldHeadIsAllOfIt() {
        for (String kind : List.of("bald", "shaved")) {
            Figure f = Figure.plain("x").set(Part.HAIR, kind, null).set(Part.HEAD, "wide hat", "3A2818");
            int[] d = differ(SkinPaint.paint(f, List.of(), false), SkinPaint.paint(f, with("red"), false), Limb.HEAD, false, f.narrow);
            assertTrue(d[0] >= d[1] - 8, kind + ": all of his head but the brows and the eyes, " + d[0] + " of " + d[1]);
        }
    }

    /** Whoever switches the upper layer off sees a man in his underwear; and the lower layer is never see-through. */
    @Test
    void underTheClothesIsUnderwear() {
        Figure f = Figure.plain("x");
        BufferedImage s = SkinPaint.paint(f, List.of(), false);
        for (Limb p : Limb.values()) for (int side = 0; side < 6; side++) { int[] a = SkinPaint.face(p, side, false, f.narrow); for (int y = 0; y < a[3]; y++) for (int x = 0; x < a[2]; x++) assertTrue(SkinPaint.seen(s.getRGB(a[0] + x, a[1] + y)), p + " " + side); }
        double[] tone = SkinPaint.lab(Figure.rgb(f.tone, 0));
        int[] hips = SkinPaint.face(Limb.RLEG, SkinPaint.FRONT, false, f.narrow), trunk = SkinPaint.face(Limb.BODY, SkinPaint.FRONT, false, f.narrow);
        assertTrue(SkinPaint.far(tone, SkinPaint.lab(s.getRGB(hips[0] + 1, hips[1] + 1))) > 20);
        assertTrue(SkinPaint.far(tone, SkinPaint.lab(s.getRGB(trunk[0] + 1, trunk[1] + 5))) > 10);
    }

    /** Plates fill the second layer and his clothes are gone from his picture: they are worn over it. */
    @Test
    void thickSkinPushesTheClothesOut() {
        Figure f = Figure.plain("x");
        BufferedImage dressed = SkinPaint.paint(f, List.of(), false), shell = SkinPaint.paint(f, with("chitin"), true);
        for (Limb p : SkinPaint.DRESSED) assertTrue(differ(dressed, shell, p, true, f.narrow)[0] > 60, p + "");
        int[] t = SkinPaint.face(Limb.BODY, SkinPaint.FRONT, true, f.narrow);
        assertFalse(SkinPaint.seen(shell.getRGB(t[0] + 1, t[1] + 3)), "the joints between the plates lie deeper");
        assertTrue(SkinPaint.seen(shell.getRGB(t[0] + 1, t[1] + 1)));
        assertEquals("cloth_top_shirt", SkinPaint.asset(f, Part.TOP));
        f.set(Part.OVER, "long coat", "6E4E2E");
        assertEquals("cloth_over_long_coat", SkinPaint.asset(f, Part.TOP), "the coat lies over the shirt");
        assertEquals(0xFF6E4E2E, SkinPaint.assetColour(f, Part.TOP));
        for (Object[] l : SkinPaint.layers()) assertTrue(java.nio.file.Files.isRegularFile(java.nio.file.Path.of("pack/assets/falloutak/equipment/" + l[0] + ".json")), l[0] + "");
    }

    /** *"the same look as last time"*, and every kind paints something of its own. */
    @Test
    void everyKindIsAnotherPictureAndTheSameFigureTheSame() {
        for (Part p : Part.values()) {
            java.util.Set<String> codes = new java.util.HashSet<>(), pictures = new java.util.HashSet<>();
            for (String k : p.kinds) {
                Figure f = Figure.plain("x").set(p, k, null);
                assertTrue(codes.add(f.code()), p + " " + k);
                BufferedImage s = SkinPaint.paint(f, List.of(), false);
                assertTrue(pictures.add(java.util.Arrays.toString(s.getRGB(0, 0, 64, 64, null, 0, 64))), p + " " + k + " is painted as another");
                assertEquals(f.code(), f.copy().code());
            }
        }
        Character c = Character.sample("x");
        c.figure = Figure.random(new Random(3));
        assertEquals(c.figure.code(), Store.fromJson(Store.toJson(c)).figure.code(), "saved with him");
        Figure f = Figure.plain("x");
        f.kind.put(Part.HEAD, "a crown nobody draws");
        assertEquals("nothing", f.kind(Part.HEAD), "a kind that is gone");
    }

    /** His own skin says what colours to begin with. */
    @Test
    void hisOwnSkinGivesTheColours() throws Exception {
        Figure f = Figure.from(javax.imageio.ImageIO.read(new File("pack/assets/falloutak/textures/entity/people/bands_3.png")), false);
        assertEquals("pale", Figure.name(Figure.TONES, f.tone));
        assertEquals("ginger", Figure.name(Figure.COLOURS, Figure.hex(f.colour(Part.HAIR))));
        assertFalse(f.made);
        assertNull(Figure.from(new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB), false));
    }

    /** The preview's letters: each line three rows of the picture, each row as wide as the last, the glyphs those of the pack. */
    @Test
    void theFigureIsDrawnInTheText() throws Exception {
        Figure f = Figure.plain("x");
        String t = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(FigureMenus.picture(SkinPaint.view(SkinPaint.paint(f, List.of(), false), f.narrow)));
        var font = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(java.nio.file.Path.of("pack/assets/falloutak/font/pixels.json"))).getAsJsonObject().getAsJsonArray("providers");
        assertEquals(String.join("", FigureMenus.PIXEL), font.get(0).getAsJsonObject().getAsJsonArray("chars").get(0).getAsString());
        assertTrue(font.get(0).getAsJsonObject().get("ascent").getAsInt() <= font.get(0).getAsJsonObject().get("height").getAsInt(), "the client refuses a letter that stands higher than it is");
        var adv = font.get(1).getAsJsonObject().getAsJsonObject("advances");
        String[] lines = t.split("\n");
        assertEquals((SkinPaint.VIEW_H + 2) / 3, lines.length);
        for (String l : lines) {
            int x = 0, rows = 1;
            for (char ch : l.toCharArray()) { String s = String.valueOf(ch); if (s.equals(FigureMenus.LINE)) { assertEquals(3 * SkinPaint.VIEW_W, x, "a whole row before the next"); rows++; } x += adv.has(s) ? adv.get(s).getAsInt() : 4; }
            assertEquals(3, rows);
            assertEquals(3 * SkinPaint.VIEW_W, x);
        }
    }

    @Test
    void thePagesAmongHisActions() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.figure = Figure.plain("x");
        String was = c.figure.code();
        Menus.actions(p);
        assertNotNull(page().button("! Your look"), "not made by him yet");
        click("! Your look");
        click("Top: ");
        click("jumper");
        click("Colour: ");
        click("Take the sliders' colour", "hue", 240f, "strength", 100f, "light", 50f);
        click("Back");
        assertEquals(was, c.figure.code(), "nothing before he is done");
        click("Done: this is me");
        assertEquals("jumper", c.figure.kind(Part.TOP));
        assertEquals("000080", Figure.hex(c.figure.colour(Part.TOP)));
        Menus.actions(p);
        assertNotNull(page().button("Your look"));
        click("Your look");
        click("Somebody else");
        click("As last time");
        assertNull(page().button("As last time"), "it is he again");
        for (Part part : Part.values()) for (String k : part.kinds) { click(part.title + ": "); click(page().labels().contains(k) ? k : "✓ " + k); click("Back"); }
        click("Skin: ");
        click("ebony");
        click("Arms: ");
        click("Done: this is me");
        assertEquals(Figure.TONES.get("ebony"), c.figure.tone);
        for (Map.Entry<Part, String> e : c.figure.kind.entrySet()) assertEquals(e.getKey().kinds.getLast(), e.getValue());
    }
}
