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
            assertNull(Items.equipmentAsset("Metal Armor"), "not drawn yet: the vanilla look");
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
    void everyDrawnSetIsARealSetAndEveryDrawingInThePackIsNamed() throws Exception {
        for (String s : Items.DRAWN) assertNotNull(Data.ARMOUR.get(s), s + ": a set of armour.json");
        Set<String> slugs = new TreeSet<>();
        for (String s : Items.DRAWN) slugs.add(Icons.slug(s));
        Set<String> files = new TreeSet<>();
        for (File f : Objects.requireNonNull(new File(EQ).listFiles())) files.add(f.getName().replace(".json", ""));
        assertEquals(slugs, files, "the pack's drawings are the plugin's DRAWN sets");
        assertEquals(5, files.size());
    }

    /** Opaque pixels in a face of the armour layer's box UV (u, v, w, h, d). */
    private static int painted(BufferedImage im, int[] box, String side) {
        int u = box[0], v = box[1], w = box[2], h = box[3], d = box[4];
        int[] f = switch (side) {
            case "front" -> new int[]{u + d, v + d, w, h};
            case "top" -> new int[]{u + d, v, w, d};
            default -> new int[]{u + 2 * d + w, v + d, w, h};   // back
        };
        int n = 0;
        for (int y = f[1]; y < f[1] + f[3]; y++)
            for (int x = f[0]; x < f[0] + f[2]; x++) if ((im.getRGB(x, y) >>> 24) > 0) n++;
        return n;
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
                    case "Head" -> assertTrue(painted(im, head, "top") >= 48, set + ": the top of the head");
                    case "Chest" -> {
                        assertTrue(painted(im, body, "front") >= 48, set + ": the chest");
                        assertTrue(painted(im, body, "back") >= 60, set + ": the back");
                        assertTrue(painted(im, arm, "front") >= 16, set + ": the arms");
                    }
                    case "Legs" -> {
                        assertTrue(painted(im, leg, "front") >= 40, set + ": the legs");
                        assertTrue(painted(im, body, "front") >= 16, set + ": the hips");
                    }
                    default -> assertTrue(painted(im, leg, "front") >= 12, set + ": the feet");
                }
                String pic = s + "_" + Icons.slug(slot);
                BufferedImage p = javax.imageio.ImageIO.read(new File(TEX + "item/" + pic + ".png"));
                assertEquals(16, p.getWidth(), pic);
                String vanilla = Items.armourMaterial(a, slot).getKey().getKey();
                assertTrue(icons.contains("{\"slug\": \"" + pic + "\", \"items\": [\"" + vanilla + "\"]"), pic + " over " + vanilla);
                pieces++;
            }
        }
        assertEquals(7, pieces, "the raider's five sets: seven pieces");
    }
}
