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
            assertTrue(differ(plain, green, Limb.HEAD, false, f.narrow)[0] > 8, f.text() + ": his face, what the hair and the beard leave of it");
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
                assertTrue(pictures.add(java.util.Arrays.toString(s.getRGB(0, 0, 64, 64, null, 0, 64)) + LookParts.of(f, GeneLooks.Shown.NONE, false)), p + " " + k + " is painted as another");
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
        BufferedImage v = FigureView.view(f, GeneLooks.Shown.NONE, true);
        var whole = FigureMenus.picture(v);
        String t = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(whole);
        var font = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(java.nio.file.Path.of("pack/assets/falloutak/font/pixels.json"))).getAsJsonObject().getAsJsonArray("providers");
        var chars = font.get(0).getAsJsonObject().getAsJsonArray("chars");
        BufferedImage letters = javax.imageio.ImageIO.read(new File("pack/assets/falloutak/textures/font/pixel.png"));
        java.util.Map<java.lang.Character, int[]> strokes = new java.util.HashMap<>();      // which row, how long: as the client reads the font's picture
        for (int r = 0; r < 9; r++) for (int i = 0; i < 4; i++) {
            assertEquals((char) (FigureMenus.PIXEL + 4 * r + i), chars.get(r).getAsString().charAt(i));
            int n = 0;
            for (int y = 0; y < 9; y++) for (int x = 0; x < 8; x++) if (SkinPaint.seen(letters.getRGB(8 * i + x, 9 * r + y))) { assertEquals(r, y); n++; }
            strokes.put((char) (FigureMenus.PIXEL + 4 * r + i), new int[]{r, n});
        }
        assertTrue(font.get(0).getAsJsonObject().get("ascent").getAsInt() <= font.get(0).getAsJsonObject().get("height").getAsInt(), "the client refuses a letter that stands higher than it is");
        var adv = font.get(1).getAsJsonObject().getAsJsonObject("advances");
        String[] lines = t.split("\n");
        assertEquals((FigureView.H + 8) / 9, lines.length);
        boolean[][] drawn = new boolean[FigureView.W][FigureView.H];
        for (int n = 0; n < lines.length; n++) {
            int x = 0;
            for (char ch : lines[n].toCharArray()) {
                int[] s = strokes.get(ch);
                if (s != null) for (int i = 0; i < s[1]; i++) { assertFalse(drawn[x + i][9 * n + s[0]], "twice"); drawn[x + i][9 * n + s[0]] = true; }
                x += s == null ? adv.get(String.valueOf(ch)).getAsInt() : s[1] + 1;      // the client leaves a pixel after each letter
            }
            assertEquals(FigureView.W, x, "every line as wide, or they are centred apart");
        }
        for (int y = 0; y < FigureView.H; y++) for (int x = 0; x < FigureView.W; x++) assertEquals(SkinPaint.seen(v.getRGB(x, y)), drawn[x][y], x + ", " + y);
        assertTrue(whole.children().size() < 7000, "not too long a text: " + whole.children().size());
    }

    // ------------------------------------------------------------------ what stands out of him (277)
    /** *"3D models - yes, make it 3D"*: every hat with a brim, the bun, the ponytails and the twintails have their model in the pack and in the jar; a hat that is one is not painted on his skin. */
    @Test
    void theBrimsAndThePonytailsAreModels() {
        java.util.Set<String> kinds = new java.util.HashSet<>();
        for (LookParts.Row r : LookParts.ROWS) {
            assertTrue(r.part().kinds.contains(r.kind()), r.kind());
            assertTrue(kinds.add(r.kind()));
            for (String f : List.of("items/look/%s.json", "models/item/look/%s.json", "textures/item/look/%s.png")) assertTrue(java.nio.file.Files.isRegularFile(java.nio.file.Path.of("pack/assets/falloutak/" + f.formatted(r.model()))), r.model());
            assertNotNull(LookParts.class.getResourceAsStream("/pack/models/item/look/" + r.model() + ".json"), "the menus draw the same: " + r.model());
            Figure f = Figure.plain("x").set(r.part(), r.kind(), "3A5A8A");
            List<LookParts.Hung> l = LookParts.of(f, GeneLooks.Shown.NONE, false);
            assertEquals(1, l.size());
            assertEquals("look/" + r.model(), l.getFirst().model());
        }
        assertEquals(java.util.Set.of("fedora", "bowler hat", "wide hat", "sun hat", "cloche", "peaked cap", "bun", "high ponytail", "tied back", "twintails"), kinds);
        Figure bare = Figure.plain("x"), hat = Figure.plain("x").set(Part.HEAD, "fedora", "3A5A8A");
        assertEquals(0, differ(SkinPaint.paint(bare, List.of(), false), SkinPaint.paint(hat, List.of(), false), Limb.HEAD, true, bare.narrow)[0], "no stripes of a cap under the model");
    }

    /** Under a hat the hair is tied lower, in a hood none is seen, under bark there is neither, a real helmet takes the hat's place. */
    @Test
    void hairAndHatsMakeRoom() {
        java.util.function.BiFunction<Figure, Boolean, java.util.Map<String, Double>> on = (f, helmet) -> { java.util.Map<String, Double> m = new java.util.TreeMap<>(); for (LookParts.Hung h : LookParts.of(f, GeneLooks.Shown.NONE, helmet)) m.put(h.model(), h.low()); return m; };
        Figure f = Figure.plain("x").set(Part.HAIR, "twintails", "C8A868");
        assertEquals(Map.of("look/twintails", 0.0), on.apply(f, false));
        f.set(Part.HEAD, "goggles", null);
        assertEquals(Map.of("look/twintails", 0.0), on.apply(f, false));
        f.set(Part.HEAD, "sun hat", null);
        assertEquals(Map.of("look/twintails", -4.0, "look/sun_hat", 0.0), on.apply(f, false));
        assertEquals(Map.of("look/twintails", -4.0), on.apply(f, true), "a helmet over it: no straw hat sticks out");
        assertEquals(Map.of(), on.apply(f.copy().set(Part.HAIR, "bun", null).set(Part.HEAD, "nothing", null), true), "no bun through a helmet");
        for (String h : LookParts.SWALLOWS) assertEquals(Map.of(), on.apply(f.copy().set(Part.HEAD, h, null), false), h);
        assertEquals(List.of(), LookParts.of(f, new GeneLooks.Shown(List.of("bark"), "", java.util.Set.of(), ""), false));
        assertEquals(List.of(), LookParts.of(null, GeneLooks.Shown.NONE, false));
        assertEquals(List.of("gene/horns", "look/twintails", "look/sun_hat"), LookParts.all(f, new GeneLooks.Shown(List.of(), "", java.util.Set.of("horns"), ""), false).stream().map(LookParts.Hung::model).sorted(java.util.Comparator.comparing((String m) -> m.startsWith("look") ? m.contains("tails") ? 1 : 2 : 0)).toList());
    }

    /** *"they only need to see it right in the character creation menu"*: the brim, the tails, a gene's horns and the clothes over a beetle's plates stand in the menus' picture. */
    @Test
    void theMenusShowThem() {
        Figure f = Figure.plain("x").set(Part.HAIR, "bald", "C8A868");
        java.util.function.Function<BufferedImage, int[]> sides = v -> { int[] n = new int[2]; for (int y = 0; y < FigureView.H; y++) for (int x = 0; x < FigureView.W; x++) if (SkinPaint.seen(v.getRGB(x, y))) n[x * 2 / FigureView.W]++; return n; };
        int[] bald = sides.apply(FigureView.view(f, GeneLooks.Shown.NONE, true)), hat = sides.apply(FigureView.view(f.copy().set(Part.HEAD, "sun hat", null), GeneLooks.Shown.NONE, true)), tail = sides.apply(FigureView.view(f.copy().set(Part.HAIR, "twintails", null), GeneLooks.Shown.NONE, true));
        for (int i = 0; i < 2; i++) assertTrue(hat[i] > bald[i] + 400 && tail[i] > bald[i] + 100, bald[i] + ", " + hat[i] + ", " + tail[i]);
        BufferedImage deer = FigureView.view(f, new GeneLooks.Shown(List.of(), "", java.util.Set.of("antlers"), ""), false);
        int high = 0;
        for (int y = 0; y < 15; y++) for (int x = 0; x < FigureView.W / 2; x++) if (SkinPaint.seen(deer.getRGB(x, y)) && (deer.getRGB(x, y) >> 16 & 255) > 150) high++;
        assertTrue(high > 20, "his antlers, bone white over his head, the whole of them: " + high);
        f.set(Part.TOP, "shirt", "2A4AFF");
        BufferedImage shell = FigureView.view(f, new GeneLooks.Shown(List.of("chitin"), "", java.util.Set.of(), ""), false);
        int blue = 0;
        for (int y = 0; y < FigureView.H; y++) for (int x = 0; x < FigureView.W; x++) { int c = shell.getRGB(x, y); if (SkinPaint.seen(c) && (c & 255) > 100 && (c >> 16 & 255) < 70) blue++; }
        assertTrue(blue > 400, "his shirt over the plates: " + blue);
        for (String g : GeneLooks.WHERE.keySet()) {
            BufferedImage v = FigureView.view(f, new GeneLooks.Shown(List.of(), "leaves", java.util.Set.of(g), ""), true);
            for (int x = 0; x < FigureView.W; x++) assertFalse(SkinPaint.seen(v.getRGB(x, 0)), g + " cut off at the top");
        }
    }

    /** The 257th: *"the bark gene has nothing from the head of the original skin, but then gets the lower part of ponytail without the upper part"*. */
    @Test
    void whatCoversTheWholeHeadLeavesNoHairOnTheShoulders() {
        for (String hair : Part.HAIR.kinds) for (String beard : List.of("none", "long beard", "plaited beard")) {
            Figure f = Figure.plain("x").set(Part.HAIR, hair, "C8A868").set(Part.BEARD, beard, null), bald = Figure.plain("x").set(Part.HAIR, "bald", "C8A868");
            assertEquals(0, differ(SkinPaint.paint(f, with("bark"), true), SkinPaint.paint(bald, with("bark"), true), Limb.BODY, true, f.narrow)[0], hair + ", " + beard);
        }
        Figure f = Figure.plain("x").set(Part.HAIR, "waves", "C8A868"), bald = f.copy().set(Part.HAIR, "bald", null);
        assertTrue(differ(SkinPaint.paint(f, with("chitin"), true), SkinPaint.paint(bald, with("chitin"), true), Limb.BODY, true, f.narrow)[0] > 0, "over the beetle's plates it still falls");
    }

    /** Nothing he wears or grows ever lies on his eyes. */
    @Test
    void theEyesAreFree() {
        for (Part p : Part.values()) for (String k : p.kinds) {
            Figure f = Figure.plain("x").set(p, k, null);
            BufferedImage s = SkinPaint.paint(f, List.of(), false);
            int[] up = SkinPaint.face(Limb.HEAD, SkinPaint.FRONT, true, f.narrow), low = SkinPaint.face(Limb.HEAD, SkinPaint.FRONT, false, f.narrow);
            for (int x : new int[]{1, 2, 5, 6}) assertFalse(SkinPaint.seen(s.getRGB(up[0] + x, up[1] + 3)), p + " " + k + ", column " + x);
            assertTrue(SkinPaint.far(SkinPaint.lab(s.getRGB(low[0] + 2, low[1] + 3)), SkinPaint.lab(Figure.rgb(f.eyes, 0))) < 5, p + " " + k);
        }
    }

    /** *"allowed respirator or rag to be worn together with other hats"*. */
    @Test
    void aMaskGoesWithAnyHat() {
        for (String hat : Part.HEAD.kinds) for (String mask : Part.MASK.kinds) {
            Figure f = Figure.plain("x").set(Part.HEAD, hat, "8E1C1C").set(Part.MASK, "nothing", "E6E4DC");
            BufferedImage without = SkinPaint.paint(f, List.of(), false), s = SkinPaint.paint(f.copy().set(Part.MASK, mask, null), List.of(), false);
            assertEquals(mask.equals("nothing"), differ(without, s, Limb.HEAD, true, f.narrow)[0] == 0, hat + " and " + mask);
        }
    }

    /** What 0.368.0 kept: its names, the rag that was a hat, the beard in the hair's colour until it has its own. */
    @Test
    void anOldFigureStaysAsItWas() {
        Figure f = new com.google.gson.Gson().fromJson("{\"kind\":{\"TOP\":\"jumper\",\"HEAD\":\"rag over the mouth\",\"BEARD\":\"full beard\"},\"colour\":{\"HEAD\":\"8E1C1C\",\"HAIR\":\"C8A868\"},\"tone\":\"D9A982\",\"eyes\":\"3A5A8A\"}", Figure.class);
        for (Figure x : List.of(f, f.copy())) {
            assertEquals("sweater", x.kind(Part.TOP));
            assertEquals("nothing", x.kind(Part.HEAD));
            assertEquals("rag over the mouth", x.kind(Part.MASK));
            assertEquals("8E1C1C", Figure.hex(x.colour(Part.MASK)));
            assertEquals("C8A868", Figure.hex(x.colour(Part.BEARD)));
            x.set(Part.HAIR, null, "1E1E22");
            assertEquals("1E1E22", Figure.hex(x.colour(Part.BEARD)), "it follows the hair");
            x.set(Part.BEARD, null, "E6E4DC");
            assertEquals("E6E4DC", Figure.hex(x.copy().colour(Part.BEARD)), "until it is chosen");
        }
    }

    /** *"bear chest"*, *"naked"*: his own skin, so a gene shows there; and thick skin wears nothing there. */
    @Test
    void bareIsBare() {
        Figure f = Figure.plain("x").set(Part.TOP, "bare chest", null).set(Part.LEGS, "bare legs", null);
        BufferedImage s = SkinPaint.paint(f, List.of(), false), red = SkinPaint.paint(f, with("red"), false);
        int[] t = SkinPaint.face(Limb.BODY, SkinPaint.FRONT, false, f.narrow), up = SkinPaint.face(Limb.BODY, SkinPaint.FRONT, true, f.narrow);
        for (int y = 0; y < 10; y++) for (int x = 0; x < 8; x++) { assertNotEquals(s.getRGB(t[0] + x, t[1] + y), red.getRGB(t[0] + x, t[1] + y)); assertFalse(SkinPaint.seen(s.getRGB(up[0] + x, up[1] + y))); }
        assertEquals("", SkinPaint.asset(f, Part.TOP));
        assertEquals("", SkinPaint.asset(f, Part.LEGS));
        f.set(Part.OVER, "dress", "8E1C1C");
        assertEquals("cloth_over_dress", SkinPaint.asset(f, Part.TOP));
        assertEquals("cloth_legs_skirt", SkinPaint.asset(f, Part.LEGS), "the dress has its skirt with it");
        assertEquals(0xFF8E1C1C, SkinPaint.assetColour(f, Part.LEGS));
    }

    /** *"can the color be created"*: by the sliders, or by its code. */
    @Test
    void aColourOfHisOwn() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.figure = Figure.plain("x").set(Part.BEARD, "goatee", null);
        FigureMenus.mine(p, c);
        click("Beard: ");
        assertNull(page().button("As the hair"));
        click("Colour: ");
        click("Take my own colour", "hue", 0f, "strength", 0f, "light", 0f, "code", "#12ab9F");
        assertNotNull(page().button("As the hair"));
        click("Back");
        click("Hair: ");
        click("Colour: ");
        click("Take my own colour", "hue", 0f, "strength", 100f, "light", 100f, "code", "no such");
        click("Back");
        click("Done: this is me");
        assertEquals("12AB9F", Figure.hex(c.figure.colour(Part.BEARD)));
        assertEquals("FF0000", Figure.hex(c.figure.colour(Part.HAIR)), "a code that is none: the sliders'");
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
        click("sweater");
        click("Colour: ");
        click("Take my own colour", "hue", 240f, "strength", 100f, "light", 50f, "code", "");
        click("Back");
        assertEquals(was, c.figure.code(), "nothing before he is done");
        click("Done: this is me");
        assertEquals("sweater", c.figure.kind(Part.TOP));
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
