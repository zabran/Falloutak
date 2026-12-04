package cz.lollywood.falloutak;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 93 (Marek 11-30: *"it would be the best if armor vas visible for every NPC on the character (the model), so that we know what
 * part is protected and by how much"*; *"add more armors to make them look more like specific kind"*; round Jihlava first): a person
 * stands as a Mannequin wearing the pieces he was drawn, his kind's trim on them and its own outfits where it has them.
 */
class LooksTest extends MockGame {

    private static final Map<String, EquipmentSlot> SLOTS = Map.of("Head", EquipmentSlot.HEAD, "Chest", EquipmentSlot.CHEST,
            "Legs", EquipmentSlot.LEGS, "Feet", EquipmentSlot.FEET);

    /** A fight with the given kind on the test map; the player, his state. */
    private Battle.State fight(PlayerMock p, String kind) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "fight", 4), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        return plugin.battle.state(p);
    }

    private void open() {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
    }

    private void close(PlayerMock p) {
        if (p != null && plugin.battle.inBattle(p)) plugin.battle.stop(p);
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear();
    }

    @Test
    void theKindsRoundJihlavaHaveTheirLookAndEveryOutfitFitsOneBody() {
        WorldMap m = WorldMapTest.fixture();
        for (String k : List.of("raiders:cellar", "raiders:d1", "raiders:pond", "raiders:airmen", "traders")) {
            WorldMap.Look l = m.looks.get(k);
            assertNotNull(l, k + ": a look");
            assertNotNull(l.trimPattern(), k);
            assertNotNull(l.trimMaterial(), k);
        }
        assertNull(m.looks.get("bands").trimPattern(), "a small band: no mark of its own, only its men's faces");
        Set<String> marks = new HashSet<>();
        for (WorldMap.Look l : m.looks.values())
            if (l.trimPattern() != null) assertTrue(marks.add(l.trimPattern() + "/" + l.trimMaterial()), "each kind its own mark");
        assertEquals(5, marks.size());
        assertFalse(m.looks.get("raiders:airmen").wears().isEmpty(), "the Airmen: the army's gear");
        // every outfit, the statblocks' and the kinds', is real sets with no two pieces on one slot (the model shows one a slot)
        List<List<String>> all = new ArrayList<>();
        for (Arena.Foe f : Arena.FOES.values()) all.addAll(f.wears());
        for (WorldMap.Look l : m.looks.values()) all.addAll(l.wears());
        assertTrue(all.size() > 10);
        for (List<String> outfit : all) {
            Set<String> slots = new HashSet<>();
            for (String set : outfit) {
                Data.Armour a = Data.ARMOUR.get(set);
                assertNotNull(a, set + ": in armour.json");
                for (String s : a.pieces()) assertTrue(slots.add(s), outfit + ": two pieces on the " + s);
            }
        }
    }

    @Test
    void aTrimGoesOnAPieceByItsNames() {
        ItemStack helmet = Items.piece(new Character.Worn("Ballistic helmet", "Head", 70));   // iron
        assertTrue(Items.trim(helmet, "sentry", "emerald"));
        ArmorMeta am = (ArmorMeta) helmet.getItemMeta();
        assertTrue(am.hasTrim());
        assertEquals(pattern("sentry"), am.getTrim().getPattern());
        assertEquals(REG.getRegistry(io.papermc.paper.registry.RegistryKey.TRIM_MATERIAL).get(org.bukkit.NamespacedKey.minecraft("emerald")),
                am.getTrim().getMaterial());
        assertEquals("armour:Ballistic helmet|Head", Items.id(helmet), "still the same piece");
        assertFalse(Items.trim(Items.piece(new Character.Worn("Ballistic helmet", "Head", 70)), "no-such-pattern", "emerald"));
        assertFalse(Items.trim(Items.make("gear:Stimpak", 1), "sentry", "emerald"), "no armour, no trim");
    }

    @Test
    void aRaiderOfAKindStandsAsAMannequinInHisPiecesWithItsMark() {
        open();
        PlayerMock p = null;
        try {
            p = player();
            plugin.character(p).hp = 1000;
            Battle.State s = fight(p, "raiders:pond");
            WorldMap.Look look = Travel.map.looks.get("raiders:pond");
            int dressed = 0, trimmed = 0;
            for (UUID u : s.targets.keySet()) {
                Battle.Target t = s.targets.get(u);
                Entity en = server.getEntity(u);
                if (t.foe == null || !Loot.PEOPLE.contains(t.foe)) continue;   // a drone or its operator's
                assertInstanceOf(Mannequin.class, en, t.name + ": a man's shape that shows armour");
                assertEquals("the Pond raiders", plainDescription((Mannequin) en).replaceAll(" \\(.*", ""), "his kind under his name");
                EntityEquipment eq = ((LivingEntity) en).getEquipment();
                assertFalse(t.worn.isEmpty());
                for (Character.Worn w : t.worn) {
                    ItemStack it = eq.getItem(SLOTS.get(w.slot()));
                    assertEquals(Items.armourId(w.set(), w.slot()), Items.id(it), t.name + ": his " + w.set() + " on the " + w.slot());
                    assertEquals(w.condition(), Items.worn(it).condition(), 0.01, "at its condition");
                    if (it.getItemMeta() instanceof ArmorMeta am) {
                        assertTrue(am.hasTrim(), w.set());
                        assertEquals(pattern(look.trimPattern()), am.getTrim().getPattern());
                        trimmed++;
                    }
                    dressed++;
                }
            }
            assertTrue(dressed > 0, "some pieces worn");
            assertTrue(trimmed > 0, "some pieces marked");
        } finally { close(p); }
    }

    @Test
    void theAirmenWearTheirOwnOutfitsAndPayForThem() {
        open();
        PlayerMock p = null;
        try {
            p = player();
            plugin.character(p).hp = 1000;
            Battle.State s = fight(p, "raiders:airmen");
            Set<String> army = new HashSet<>();
            for (List<String> o : Travel.map.looks.get("raiders:airmen").wears()) army.addAll(o);
            int n = 0;
            for (Battle.Target t : s.targets.values()) {
                if (t.foe == null || !Loot.PEOPLE.contains(t.foe)) continue;
                for (Character.Worn w : t.worn) assertTrue(army.contains(w.set()), t.name + " wears " + w.set() + ": not the Airmen's");
                // Marek 12-01: *"XP should include the equipment in the calculation"*: bare him and he pays less
                long xp = Battle.killXp(t);
                assertEquals(t.xp, xp, "set as he is made, in the army's gear");
                int[] keep = t.partDt.clone();
                java.util.Arrays.fill(t.partDt, 0);
                assertTrue(Battle.killXp(t) < xp, "the army's gear pays: " + Battle.killXp(t) + " bare / " + xp);
                System.arraycopy(keep, 0, t.partDt, 0, keep.length);
                n++;
            }
            assertTrue(n > 0);
        } finally { close(p); }
    }

    @Test
    void aKindWithoutALookWearsItsStatblocksOutfitsUnmarked() {
        open();
        PlayerMock p = null;
        try {
            p = player();
            plugin.character(p).hp = 1000;
            Battle.State s = fight(p, "bands");
            Set<String> own = new HashSet<>();
            for (List<String> o : Arena.FOES.get("raider").wears()) own.addAll(o);
            for (List<String> o : Arena.FOES.get("raider-bow").wears()) own.addAll(o);
            for (List<String> o : Arena.FOES.get("raider-melee").wears()) own.addAll(o);
            int n = 0;
            for (UUID u : s.targets.keySet()) {
                Battle.Target t = s.targets.get(u);
                if (t.foe == null || !Loot.PEOPLE.contains(t.foe)) continue;
                EntityEquipment eq = ((LivingEntity) server.getEntity(u)).getEquipment();
                for (Character.Worn w : t.worn) {
                    assertTrue(own.contains(w.set()), w.set());
                    ItemStack it = eq.getItem(SLOTS.get(w.slot()));
                    if (it.getItemMeta() instanceof ArmorMeta am) assertFalse(am.hasTrim(), "no mark");
                    n++;
                }
            }
            assertTrue(n > 0);
        } finally { close(p); }
    }

    @Test
    void aCreatureIsNoMannequinAndADeadManDropsNothing() {
        open();
        PlayerMock p = null;
        try {
            p = player();
            plugin.character(p).hp = 1000;
            Battle.State s = fight(p, "raiders:cellar");
            UUID u = null;
            for (UUID x : s.targets.keySet()) if (s.targets.get(x).foe != null && Loot.PEOPLE.contains(s.targets.get(x).foe)) { u = x; break; }
            assertNotNull(u);
            Battle.Target t = s.targets.get(u);
            LivingEntity le = (LivingEntity) server.getEntity(u);
            assertFalse(le.getEquipment().getItem(SLOTS.get(t.worn.get(0).slot())).isEmpty(), "dressed while alive");
            int items = world.getEntitiesByClass(org.bukkit.entity.Item.class).size();
            t.hp = -50;
            t.dead = true;
            plugin.battle.label(le, t);
            for (EquipmentSlot sl : SLOTS.values()) assertTrue(le.getEquipment().getItem(sl).isEmpty(), "his pieces are the search's: " + sl);
            assertEquals(items, world.getEntitiesByClass(org.bukkit.entity.Item.class).size(), "nothing on the ground");
            assertFalse(t.worn.isEmpty(), "the search still finds them");
        } finally { close(p); }
        Arena.Foe boar = Arena.FOES.get("boar");
        LivingEntity b = Arena.spawn(world, boar, new org.bukkit.Location(world, 0.5, 64, 0.5), "boar");
        assertFalse(b instanceof Mannequin, "a creature keeps its own shape");
    }

    @Test
    void everySkinAKindNamesIsPaintedInThePack() throws java.io.IOException {   // tools/paint_skins.py
        WorldMap m = WorldMapTest.fixture();
        int n = 0;
        for (Map.Entry<String, WorldMap.Look> e : m.looks.entrySet()) {
            assertEquals(3, e.getValue().skins().size(), e.getKey() + ": three men");
            for (String s : e.getValue().skins()) {
                java.io.File f = new java.io.File("pack/assets/falloutak/textures/entity/people/" + s + ".png");
                assertTrue(f.isFile(), f + ": painted");
                java.awt.image.BufferedImage im = javax.imageio.ImageIO.read(f);
                assertEquals(64, im.getWidth(), s);
                assertEquals(64, im.getHeight(), s);
                // the base layer is never see-through (it would show black): the head's face, the body's front, a leg's back
                for (int[] px : new int[][]{{8, 8}, {15, 15}, {20, 20}, {27, 31}, {12, 20}, {44, 20}, {36, 52}})
                    assertEquals(255, im.getRGB(px[0], px[1]) >>> 24, s + " at " + px[0] + "," + px[1]);
                n++;
            }
        }
        assertEquals(21, n, "six kinds of men, and the Mývalové's three raccoons (0.196.0)");
    }

    @Test
    void aMansSkinIsOneOfHisKindsOnlyWhileThePackIsRequired() {
        var cfg = new org.bukkit.configuration.MemoryConfiguration();
        assertFalse(FalloutakPlugin.packRequired(cfg), "no pack set: no skins");
        cfg.set("resource-pack.url", "https://example.invalid/pack.zip");
        assertFalse(FalloutakPlugin.packRequired(cfg), "offered, not required: a player without it would see purple and black");
        cfg.set("resource-pack.required", true);
        assertTrue(FalloutakPlugin.packRequired(cfg));
        open();
        PlayerMock p = null;
        boolean was = Arena.skinsOn;
        try {
            p = player();
            plugin.character(p).hp = 1000;
            Arena.skinsOn = true;
            Battle.State s = fight(p, "raiders:d1");
            List<String> skins = Travel.map.looks.get("raiders:d1").skins();
            // MockBukkit's Mannequin keeps no profile (getProfile throws): the man's skin chosen is his Target's
            int n = 0;
            Set<String> seen = new HashSet<>();
            for (UUID u : s.targets.keySet()) {
                Battle.Target t = s.targets.get(u);
                if (t.foe == null || !Loot.PEOPLE.contains(t.foe)) continue;
                assertInstanceOf(Mannequin.class, server.getEntity(u));
                assertTrue(skins.contains(t.skin), t.name + ": one of his kind's skins, not " + t.skin);
                seen.add(t.skin);
                n++;
            }
            assertTrue(n > 0);
            plugin.battle.stop(p);
            Travel.scene.clear();
            Arena.skinsOn = false;
            s = fight(p, "raiders:d1");
            for (UUID u : s.targets.keySet()) {
                Battle.Target t = s.targets.get(u);
                if (t.foe == null || !Loot.PEOPLE.contains(t.foe)) continue;
                assertNull(t.skin, "the pack not required: Minecraft's own face");
            }
        } finally { Arena.skinsOn = was; close(p); }
    }

    private static final io.papermc.paper.registry.RegistryAccess REG = io.papermc.paper.registry.RegistryAccess.registryAccess();

    private static org.bukkit.inventory.meta.trim.TrimPattern pattern(String name) {
        return REG.getRegistry(io.papermc.paper.registry.RegistryKey.TRIM_PATTERN).get(org.bukkit.NamespacedKey.minecraft(name));
    }

    private static String plainDescription(Mannequin m) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(m.getDescription());
    }
}
