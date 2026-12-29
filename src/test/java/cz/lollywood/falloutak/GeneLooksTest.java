package cz.lollywood.falloutak;

import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 273 (the 249th): what of a gene is seen, and that every picture of it is in the pack. */
class GeneLooksTest extends MockGame {
    private static final Path PACK = Path.of("pack/assets/falloutak");

    @Test
    void everyLookIsPainted() {
        assertTrue(GeneLooks.OF.size() > 50);
        for (Map.Entry<String, GeneLooks.Look> e : GeneLooks.OF.entrySet()) {
            assertTrue(Data.GENES.containsKey(e.getKey()), e.getKey());
            GeneLooks.Look l = e.getValue();
            assertFalse(l.skin().isEmpty() && l.parts().isEmpty() && l.glow().isEmpty(), e.getKey());
            assertTrue(l.glow().isEmpty() || GeneLooks.GLOWS.containsKey(l.glow()), e.getKey());
            if (!l.skin().isEmpty()) {
                assertTrue(Files.isRegularFile(PACK.resolve("equipment/gene_" + l.skin() + ".json")), l.skin());
                assertTrue(Files.isRegularFile(PACK.resolve("textures/entity/equipment/humanoid/gene_" + l.skin() + ".png")), l.skin());
                assertEquals(GeneLooks.COVERS.get(l.skin()).contains("l"), Files.isRegularFile(PACK.resolve("textures/entity/equipment/humanoid_leggings/gene_" + l.skin() + ".png")), l.skin());
            }
            for (String p : l.parts()) {
                assertTrue(GeneLooks.WHERE.containsKey(p), p);
                for (String f : List.of("items/gene/" + p + ".json", "models/item/gene/" + p + ".json", "textures/item/gene/" + p + ".png")) assertTrue(Files.isRegularFile(PACK.resolve(f)), f);
            }
        }
        assertTrue(Set.of("head", "back", "tail").containsAll(GeneLooks.WHERE.values()));
    }

    /** The Look slot's genes are looks: whatever of them has a name for something visible shows it (a charming look and a beauty are the face he has). */
    @Test
    void theFashionAndThePartsAreSeen() {
        Set<String> face = Set.of("Fashion: charming look", "Glamour", "Cool beauty", "Perfect beauty", "Graced beauty");
        for (Data.Gene g : Data.GENES.values()) if (g.slot().equals("Look")) assertEquals(!face.contains(g.name()), GeneLooks.OF.containsKey(g.name()), g.name());
    }

    @Test
    void whatOfHimIsSeen() {
        assertTrue(GeneLooks.of(GenesWorkTest.with()).nothing());
        GeneLooks.Shown s = GeneLooks.of(GenesWorkTest.with("Fur", "Antlers", "Balancing tail"));
        assertEquals("fur", s.body());
        assertEquals("fur", s.head());
        assertEquals(Set.of("ruff", "antlers", "tail_slim"), s.parts());
        s = GeneLooks.of(GenesWorkTest.with("Fur", "Chitin", "Masked face"));
        assertEquals("chitin", s.body(), "the skin over the coat");
        assertEquals("mask", s.head(), "the face's own look first");
        assertEquals(Map.of(EquipmentSlot.HEAD, "mask", EquipmentSlot.CHEST, "chitin"), GeneLooks.slots(s, x -> true), "never over his trousers and his boots");
        assertEquals(Map.of(EquipmentSlot.HEAD, "mask"), GeneLooks.slots(s, x -> x != EquipmentSlot.CHEST), "what he wears covers it");
        assertEquals(4, GeneLooks.slots(GeneLooks.of(GenesWorkTest.with("Bark")), x -> true).size(), "bark alone is a whole coat: with it he wears nothing");
        s = GeneLooks.of(GenesWorkTest.with("Fashion: hair"));
        assertTrue(s.head().isEmpty() && s.body().isEmpty(), "hair is locks from under the hat, never a layer over it");
        assertEquals(Set.of("locks_teal"), s.parts());
        assertTrue(GeneLooks.text(GenesWorkTest.with("Fashion: hair")).contains("teal hair"));
        assertEquals("fur on the hands and the face, ruff", GeneLooks.text(GenesWorkTest.with("Fur")));
        assertTrue(GeneLooks.text(GenesWorkTest.with("Second head")).contains("a second head"));
    }

    /** The 251st: a skin leaves his hat, his hair and his clothes alone. Rows 0 and 1 of the head and its top are the hat's, the upper arm and the trunk the clothes'. */
    @Test
    void aSkinShowsOnlyWhereADressedMansBodyDoes() throws Exception {
        for (String skin : GeneLooks.COVERS.keySet()) {
            if (skin.equals("bark")) continue;
            var im = javax.imageio.ImageIO.read(PACK.resolve("textures/entity/equipment/humanoid/gene_" + skin + ".png").toFile());
            for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) {
                if (im.getRGB(x, y) >>> 24 == 0) continue;
                boolean head = x < 32 && y < 16, arm = x >= 40 && x < 56 && y >= 16;
                assertTrue(head || arm, skin + " on the clothes at " + x + ", " + y);
                assertTrue(head ? y >= 10 : y < 20 ? x >= 48 : y >= 25, skin + (head ? " over the hat at " : " on the sleeve at ") + x + ", " + y);
                assertFalse(head && y == 11 && (x == 9 || x == 10 || x == 13 || x == 14) && !skin.equals("slit"), skin + " over the eyes");
            }
        }
    }

    /** The 251st: a glow is light and sparks: in the dark a light where he stands, by day none; what stood there comes back. */
    @Test
    void aGlowIsALightInTheDark() {
        assertEquals("teal", GeneLooks.of(GenesWorkTest.with("Fashion: glow")).glow());
        assertEquals("gold", GeneLooks.of(GenesWorkTest.with("Fashion: glow", "Shines")).glow(), "the stronger");
        assertTrue(GeneLooks.of(GenesWorkTest.with("Shines")).body().isEmpty(), "no paint");
        var p = player(0.5, 0.5, false);
        assertNull(GeneLooks.light(p, ""));
        var at = p.getLocation().add(0, 1, 0).getBlock();
        boolean dark = Battle.orElse(at::getLightLevel, () -> (byte) 0) < 7;
        assertEquals(dark ? at.getLocation() : null, GeneLooks.light(p, "teal"));
        at.setType(org.bukkit.Material.STONE);
        assertNull(GeneLooks.light(p, "gold"), "never in a wall");
    }

    @Test
    void itTicksWithoutTouchingHim() {
        var p = player(0.5, 0.5, false);
        Items.drawingsOn = true;
        try {
            Character c = plugin.character(p);
            c.therapies.add(new Character.Therapy("Fur", 0, 0, "on", "a test"));
            c.therapies.add(new Character.Therapy("Antlers", 0, 0, "on", "a test"));
            c.therapies.add(new Character.Therapy("Fashion: glow", 0, 0, "on", "a test"));
            for (int i = 0; i < 45; i++) GeneLooks.tick(plugin);
            assertTrue(p.getPassengers().isEmpty(), "a player with passengers cannot be teleported");
            assertTrue(p.getInventory().getChestplate() == null || p.getInventory().getChestplate().isEmpty(), "nothing in his inventory");
            assertEquals(GeneLooks.NECK, GeneLooks.at(p, "head").getY() - p.getLocation().getY(), 1e-9);
            assertEquals(GeneLooks.HIPS, GeneLooks.at(p, "tail").getY() - p.getLocation().getY(), 1e-9);
        } finally { GeneLooks.clear(); Items.drawingsOn = false; }
    }
}
