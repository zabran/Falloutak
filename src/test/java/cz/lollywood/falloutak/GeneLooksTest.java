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
            assertTrue(l.skin().isEmpty() || GeneLooks.UNDER.contains(l.skin()) || GeneLooks.WORN_OVER.containsKey(l.skin()), e.getKey());
            if (GeneLooks.UNDER.contains(l.skin())) assertNotNull(SkinPaint.cover(l.skin()), l.skin());
            if (GeneLooks.WORN_OVER.containsKey(l.skin())) {
                assertTrue(Files.isRegularFile(PACK.resolve("equipment/gene_" + l.skin() + ".json")), l.skin());
                assertTrue(Files.isRegularFile(PACK.resolve("textures/entity/equipment/humanoid/gene_" + l.skin() + ".png")), l.skin());
                assertEquals(GeneLooks.WORN_OVER.get(l.skin()).contains("l"), Files.isRegularFile(PACK.resolve("textures/entity/equipment/humanoid_leggings/gene_" + l.skin() + ".png")), l.skin());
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
        assertEquals(List.of("fur"), s.under());
        assertEquals("", s.over(), "fur is his own skin's, under the clothes");
        assertEquals(Set.of("ruff", "antlers", "tail_slim"), s.parts());
        s = GeneLooks.of(GenesWorkTest.with("Fashion: slit pupils", "Chitin", "Fur", "Masked face"));
        assertEquals(List.of("fur", "chitin", "mask", "slit"), s.under(), "the skin over the coat, the face's looks over both, the eyes last");
        Figure f = Figure.plain("x");
        assertEquals("", s.over(), "plates are his own skin");
        assertTrue(GeneLooks.thick(s));
        assertEquals(Map.of(EquipmentSlot.CHEST, Figure.Part.TOP, EquipmentSlot.LEGS, Figure.Part.LEGS, EquipmentSlot.FEET, Figure.Part.FEET), GeneLooks.clothes(s, f, x -> true), "his clothes go over them (the 255th: \"it would be made to armor layer\")");
        assertEquals(Set.of(EquipmentSlot.LEGS, EquipmentSlot.FEET), GeneLooks.clothes(s, f, x -> x != EquipmentSlot.CHEST).keySet(), "armour he wears covers them");
        assertEquals(Map.of(), GeneLooks.clothes(GeneLooks.of(GenesWorkTest.with("Bark")), f, x -> true), "with bark he wears nothing");
        assertEquals(Map.of(), GeneLooks.clothes(GeneLooks.of(GenesWorkTest.with("Fur")), f, x -> true), "over fur they are in his picture");
        assertEquals(Map.of(EquipmentSlot.CHEST, "leaves"), GeneLooks.slots(GeneLooks.of(GenesWorkTest.with("Layered leaves")), x -> true), "never over his hat, his trousers and his boots");
        s = GeneLooks.of(GenesWorkTest.with("Fashion: hair"));
        assertTrue(s.under().isEmpty() && s.over().isEmpty(), "hair is locks from under the hat, never a layer over it");
        assertEquals(Set.of("locks_teal"), s.parts());
        assertTrue(GeneLooks.text(GenesWorkTest.with("Fashion: hair")).contains("teal hair"));
        assertEquals("fur, ruff", GeneLooks.text(GenesWorkTest.with("Fur")));
        assertTrue(GeneLooks.text(GenesWorkTest.with("Second head")).contains("a second head"));
    }

    /** What is worn over the clothes leaves his head and his trunk alone (the 251st and the 252nd: *"looks like there is another head under the skin"*). */
    @Test
    void aSkinShowsOnlyWhereADressedMansBodyDoes() throws Exception {
        for (String skin : GeneLooks.WORN_OVER.keySet()) {
            var im = javax.imageio.ImageIO.read(PACK.resolve("textures/entity/equipment/humanoid/gene_" + skin + ".png").toFile());
            for (int x = 0; x < 64; x++) for (int y = 0; y < 32; y++) {
                if (im.getRGB(x, y) >>> 24 == 0) continue;
                assertTrue(x >= 40 && x < 56 && y >= 16, skin + " off the arms at " + x + ", " + y);
                assertTrue(y < 20 ? x >= 48 : y >= 25, skin + " on the sleeve at " + x + ", " + y);
            }
        }
    }

    /** The 251st: a glow is light and sparks: in the dark a light where he stands, by day none; what stood there comes back. */
    @Test
    void aGlowIsALightInTheDark() {
        assertEquals("teal", GeneLooks.of(GenesWorkTest.with("Fashion: glow")).glow());
        assertEquals("gold", GeneLooks.of(GenesWorkTest.with("Fashion: glow", "Shines")).glow(), "the stronger");
        assertTrue(GeneLooks.of(GenesWorkTest.with("Shines")).under().isEmpty(), "no paint");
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
        } finally { GeneLooks.clear(plugin); Items.drawingsOn = false; }
    }
}
