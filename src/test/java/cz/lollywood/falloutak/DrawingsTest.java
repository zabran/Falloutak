package cz.lollywood.falloutak;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 93 (Marek 11-30: *"add more armors to make them look more like specific kind"*; round Jihlava first, then the shelter's Tier
 * I-II, each judged by Marek): our own drawings of the pieces (tools/paint_armour.py) worn on the body while the pack is required.
 */
class DrawingsTest extends MockGame {

    private static final String EQ = "pack/assets/falloutak/equipment/", TEX = "pack/assets/falloutak/textures/";

    @Test
    void aDrawnSetsPiecesWearItsDrawingOnlyWhileThePackIsRequired() {
        boolean was = Items.drawingsOn;
        try {
            Items.drawingsOn = false;
            assertNull(Items.equipmentAsset("Raider Armor"), "no pack required: the vanilla look");
            Items.drawingsOn = true;
            assertEquals("falloutak:raider_armor", Items.equipmentAsset("Raider Armor"));
            assertEquals("falloutak:work_trousers_with_knee_pads", Items.equipmentAsset("Work trousers with knee pads"));
            assertFalse(Items.DRAWN.contains("Riot gear"));
            assertNull(Items.equipmentAsset("Riot gear"), "not drawn yet: the vanilla look");
            assertNull(Items.equipmentAsset(null));
            // a piece is still made whole (the component is cosmetic: a mock server without it makes the piece as before)
            var it = Items.piece(new Character.Worn("Raider Armor", "Chest", 70, Character.STANDARD, ""));
            assertEquals("armour:Raider Armor|Chest", Items.id(it));
            assertEquals(70, Items.worn(it).condition(), 1e-9);
            // MockBukkit gives a piece no equippable of its material (getData is null), so the asset itself is checked in the game
        } finally {
            Items.drawingsOn = was;
        }
    }

    @Test
    void aPieceUnderARenamedSetsOldNameKeepsItsSetItsDesignAndItsDrawing() {
        // Marek 12-01: "Brahmin Armor - just rename it to hide armor, no brahmins in Czechia." (armour.json "was")
        boolean was = Items.drawingsOn;
        try {
            Items.drawingsOn = true;
            assertNotNull(Data.ARMOUR.get("Brahmin Armor"), "the old name finds its set");
            assertEquals("Hide armour", Data.ARMOUR.get("Brahmin Armor").name());
            assertNotNull(Production.piece("Hide armour", "Chest"));
            assertSame(Production.piece("Hide armour", "Chest"), Production.piece("Brahmin Armor", "Chest"), "the old name finds its design");
            assertEquals("falloutak:hide_armour", Items.equipmentAsset("Brahmin Armor"), "and its drawing");
        } finally {
            Items.drawingsOn = was;
        }
    }

    @Test
    void everyDrawnSetIsARealSetAndEveryDrawingInThePackIsNamed() throws Exception {
        for (String s : Items.DRAWN) assertNotNull(Data.ARMOUR.get(s), s + ": a set of armour.json");
        Set<String> slugs = new TreeSet<>();
        for (String s : Items.DRAWN) slugs.add(Icons.slug(s));
        Set<String> files = new TreeSet<>();
        for (File f : Objects.requireNonNull(new File(EQ).listFiles())) files.add(f.getName().replace(".json", ""));
        Set<String> genes = new TreeSet<>();   // TODO 273: the genes' layers are no armour: each a skin some gene shows
        files.removeIf(f -> f.startsWith("gene_") && genes.add(f.substring(5)));
        assertEquals(new TreeSet<>(GeneLooks.WORN_OVER.keySet()), genes, "the pack's gene layers are what a gene wears over the clothes");
        Set<String> cloth = new TreeSet<>(), made = new TreeSet<>();   // 276: a figure's clothes over thick skin
        files.removeIf(f -> f.startsWith("cloth_") && cloth.add(f));
        for (Object[] l : SkinPaint.layers()) {
            made.add((String) l[0]);
            var a = (java.awt.image.BufferedImage) l[2]; var b = javax.imageio.ImageIO.read(new File("pack/assets/falloutak/textures/entity/equipment/" + l[1] + "/" + l[0] + ".png"));
            for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) assertEquals(a.getRGB(x, y), b.getRGB(x, y), l[0] + " in the pack is as SkinPaint paints it (SkinPaint pack <the pack>)");
        }
        assertEquals(made, cloth);
        assertEquals(slugs, files, "the pack's drawings are the plugin's DRAWN sets");
        assertEquals(38, files.size(), "Jihlava's kinds' fifteen and every other set of Tier I-II (0.192.0: the silk vest, the down jacket)");
    }

    @Test
    void everySetOfTiersOneAndTwoIsDrawn() {
        // Marek 11-30: "lets start with these we will need at the start, in the shelter and in Jihlava": the shelter's Tier I-II.
        // A new set of Tier I or II needs its drawing (tools/paint_armour.py) and its place in Items.DRAWN.
        List<String> missing = new ArrayList<>();
        int n = 0;
        for (Data.Armour a : new LinkedHashSet<>(Data.ARMOUR.values()))
            if (a.tier() <= 2) { n++; if (!Items.DRAWN.contains(a.name())) missing.add(a.name()); }
        assertEquals(List.of(), missing);
        assertEquals(34, n, "sixteen of Tier I, eighteen of Tier II (0.192.0: the silk vest, the down jacket)");
    }

    /** A face of the armour layer's box UV (u, v, w, h, d): {x, y, w, h}. */
    private static int[] face(int[] box, String side) {
        int u = box[0], v = box[1], w = box[2], h = box[3], d = box[4];
        return switch (side) {
            case "front" -> new int[]{u + d, v + d, w, h};
            case "top" -> new int[]{u + d, v, w, d};
            default -> new int[]{u + 2 * d + w, v + d, w, h};   // back
        };
    }

    /** The rows of a face with any opaque pixel: the piece is drawn there. Rows, not pixels: mail is see-through between its rings as
     *  Minecraft's chainmail (Marek 12-01), a ghillie frays, a jacket hangs open. */
    private static int rowsPainted(BufferedImage im, int[] box, String side) {
        int[] f = face(box, side);
        int n = 0;
        for (int y = f[1]; y < f[1] + f[3]; y++)
            for (int x = f[0]; x < f[0] + f[2]; x++) if ((im.getRGB(x, y) >>> 24) > 0) { n++; break; }
        return n;
    }

    @Test
    void mailIsSeeThroughBetweenItsRingsAsMinecraftsChainmail() throws Exception {
        // Marek 12-01: "mail - I would use the way MC does mail, as a part steel and transparent pixels."
        int[] body = {16, 16, 8, 12, 4}, leg = {0, 16, 4, 12, 4};
        for (String[] l : new String[][]{{"humanoid", "body"}, {"humanoid_leggings", "leg"}}) {
            BufferedImage im = javax.imageio.ImageIO.read(new File(TEX + "entity/equipment/" + l[0] + "/mail.png"));
            int[] f = face(l[1].equals("body") ? body : leg, "front");
            int holes = 0, rings = 0;
            for (int y = f[1] + 1; y < f[1] + 8; y++)
                for (int x = f[0]; x < f[0] + f[2]; x++) if ((im.getRGB(x, y) >>> 24) == 0) holes++; else rings++;
            assertTrue(holes >= rings / 2 && rings >= holes / 2, l[0] + ": rings and holes, " + rings + " and " + holes);
        }
    }

    @Test
    void aDrawnHelmetLeavesTheEyesFree() throws Exception {
        // Marek 12-01, on the hard hat: "it is so big that it covers the eyes - they could not see with it". The skins' eyes are the
        // face's row 3 (y 28-29 of the head's 24-32), x -3..-1 and 1..3. The helmet's box is blown up by 1 (rows and columns of
        // 1.25 px from y 33, x -5): its row 3 and columns 1, 2, 5, 6 lie before them; the hat's by 1.5 (1.375 px from y 33.5,
        // x -5.5): its row 3 and the same columns. The front faces start at (8, 8) and (40, 8).
        int helmets = 0;
        for (String set : Items.DRAWN) {
            if (!Data.ARMOUR.get(set).pieces().contains("Head")) continue;
            BufferedImage im = javax.imageio.ImageIO.read(new File(TEX + "entity/equipment/humanoid/" + Icons.slug(set) + ".png"));
            for (int x : new int[]{1, 2, 5, 6}) {
                assertEquals(0, im.getRGB(8 + x, 8 + 3) >>> 24, set + ": the helmet over an eye, column " + x);
                assertEquals(0, im.getRGB(40 + x, 8 + 3) >>> 24, set + ": the hat's box over an eye, column " + x);
            }
            helmets++;
        }
        assertEquals(12, helmets, "nine, the desert wrap, the hockey helmet, the trapper hat");
    }

    @Test
    void eachDrawnPieceIsPaintedWhereItIsWornAndHasItsPicture() throws Exception {
        String icons = Files.readString(Path.of("pack/icons.json"));
        int[] head = {0, 0, 8, 8, 8}, body = {16, 16, 8, 12, 4}, arm = {40, 16, 4, 12, 4}, leg = {0, 16, 4, 12, 4};
        int pieces = 0;
        for (String set : Items.DRAWN) {
            String s = Icons.slug(set);
            Data.Armour a = Data.ARMOUR.get(set);
            JsonObject layers = JsonParser.parseString(Files.readString(Path.of(EQ + s + ".json"))).getAsJsonObject().getAsJsonObject("layers");
            boolean top = a.pieces().stream().anyMatch(p -> !p.equals("Legs")), legs = a.pieces().contains("Legs");
            assertEquals(top, layers.has("humanoid"), set + ": the outer layer only for a helmet, a chest or boots");
            assertEquals(legs, layers.has("humanoid_leggings"), set + ": the trousers' layer only for trousers");
            for (String layer : List.of("humanoid", "humanoid_leggings")) {
                if (!layers.has(layer)) continue;
                assertEquals("falloutak:" + s, layers.getAsJsonArray(layer).get(0).getAsJsonObject().get("texture").getAsString());
                BufferedImage im = javax.imageio.ImageIO.read(new File(TEX + "entity/equipment/" + layer + "/" + s + ".png"));
                assertEquals(64, im.getWidth(), set);
                assertEquals(32, im.getHeight(), set);
            }
            for (String slot : a.pieces()) {
                String layer = slot.equals("Legs") ? "humanoid_leggings" : "humanoid";
                BufferedImage im = javax.imageio.ImageIO.read(new File(TEX + "entity/equipment/" + layer + "/" + s + ".png"));
                switch (slot) {   // the piece covers what it says it covers (pieceText): it is drawn there
                    case "Head" -> assertTrue(rowsPainted(im, head, "top") >= 6, set + ": the top of the head");
                    case "Chest" -> {
                        assertTrue(rowsPainted(im, body, "front") >= 10, set + ": the chest");
                        assertTrue(rowsPainted(im, body, "back") >= 10, set + ": the back");
                        assertTrue(rowsPainted(im, arm, "front") >= 4, set + ": the arms");
                    }
                    case "Legs" -> {
                        assertTrue(rowsPainted(im, leg, "front") >= 9, set + ": the legs");
                        assertTrue(rowsPainted(im, body, "front") >= 3, set + ": the hips");
                    }
                    default -> assertTrue(rowsPainted(im, leg, "front") >= 3, set + ": the feet");
                }
                String pic = s + "_" + Icons.slug(slot);
                BufferedImage p = javax.imageio.ImageIO.read(new File(TEX + "item/" + pic + ".png"));
                assertEquals(16, p.getWidth(), pic);
                String vanilla = Items.armourMaterial(a, slot).getKey().getKey();
                assertTrue(icons.contains("{\"slug\": \"" + pic + "\", \"items\": [\"" + vanilla + "\"]"), pic + " over " + vanilla);
                pieces++;
            }
        }
        assertEquals(68, pieces, "thirty-eight sets: sixty-eight pieces (0.192.0: the silk vest, the down jacket)");
    }
}
