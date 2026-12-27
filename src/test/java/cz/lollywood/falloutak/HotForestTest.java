package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 77, the 231st's two of the hot forests: the acid slug ({@link Slime}) and the puffballs ({@link Spores}); the snow leopards' statblock. */
class HotForestTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Tracks.clear(); }

    private static Character.Worn w(String set, String slot) { return new Character.Worn(set, slot, 80); }

    // ------------------------------------------------------------------ the acid slug
    @Test
    void itIsBigSlowAndNearlyHarmless() {
        Arena.Foe f = Arena.FOES.get("acidslug");
        assertEquals(400, f.massKg(), 1e-9);
        assertTrue(Rules.ap(f.a()) < Rules.ap(new int[]{5, 5, 5, 5, 5, 5, 5}), "anybody walks away from it");
        assertTrue(f.maxDmg() <= 4 && f.slime() == 15);
        assertEquals("Acid slime", f.parts().get(0).name());
        assertTrue(Production.TYPES.get("Chemicals").items.stream().anyMatch(n -> n.name.equals("Acid slime") && n.tier == 2 && n.rarity == 1), "an acid of the catalogue: Chemicals II R1");
        assertNull(Taming.into("acidslug"));
        WorldMap.Kind k = Travel.map.kinds.get("creature:acidslug");
        assertNotNull(k);
        assertTrue(k.night() > k.day() && k.season()[0] == 0, "by night, never in winter");
        assertArrayEquals(new double[]{0, 0.3, 1, 1}, Travel.map.tick.creatures.get("acidslug").ground(), 1e-9, "on hot ground only");
        assertNotNull(Creatures.KINDS.get(f.creature()), "it has its own model");
    }

    @Test
    void itsSlimeEatsLeatherAndRubberAndNothingElse() {
        for (Character.Worn x : List.of(w("Leather Armor", "Chest"), w("Gas mask", "Head"), w("Army boots", "Feet"), w("Riot gear", "Feet"), w("Winter clothes", "Feet"))) assertTrue(Slime.eats(x), x.set());
        for (Character.Worn x : List.of(w("Metal Armor", "Chest"), w("Riot gear", "Chest"), w("Power Armor", "Feet"), w("Forged plate harness", "Feet"), w("Gambeson", "Chest"))) assertFalse(Slime.eats(x), x.set());
        assertFalse(Slime.eats(null));
        for (String s : Slime.EATEN) assertTrue(Data.ARMOUR.containsKey(s), s + " is no set of the catalogue");
        for (String s : Slime.STEEL_SHOD) assertTrue(Data.ARMOUR.containsKey(s), s);
        Character c = plugin.character(player());
        c.armour.clear();
        c.armour.put("Chest", w("Leather Armor", "Chest"));
        assertTrue(Slime.touch(c, Rules.Part.TORSO, 15).contains("80 → 65 %"));
        assertEquals(65, c.armour.get("Chest").condition(), 1e-9);
        c.armour.put("Chest", w("Metal Armor", "Chest"));
        assertEquals("", Slime.touch(c, Rules.Part.TORSO, 15), "metal does not mind it");
    }

    @Test
    void itsTrail() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.Fight f = new Battle.Fight();
        Block b = world.getBlockAt(5, 64, 5);
        Slime.creep(f, b.getLocation().add(0.5, 0, 0.5));
        c.armour.remove("Feet");
        c.hp = 10;
        assertTrue(Slime.tread(f, c, b).contains("bare feet"));
        assertEquals(9, c.hp);
        c.armour.put("Feet", w("Army boots", "Feet"));
        Slime.tread(f, c, b);
        assertEquals(75, c.armour.get("Feet").condition(), 1e-9);
        assertEquals("", Slime.tread(f, c, world.getBlockAt(6, 64, 5)), "beside it");
        assertEquals("", Slime.tread(null, c, b));
        assertNotEquals(Slime.key(-3, 64, 7), Slime.key(7, 64, -3));
    }

    // ------------------------------------------------------------------ the fight
    private Battle.Fight fight(PlayerMock a, String kind, int n) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "fight", n), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
        return plugin.battle.state(a).fight;
    }

    @Test
    void itsRaspEatsTheArmourItTouches() {
        PlayerMock a = player();
        Battle.Fight f = fight(a, "creature:acidslug", 1);
        UUID u = f.targets.keySet().iterator().next();
        LivingEntity le = (LivingEntity) server.getEntity(u);
        Location here = a.getLocation();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 0; y <= 3; y++) world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        le.teleport(here.clone().add(0, 0, 1));
        Battle.Target t = f.targets.get(u);
        assertEquals(15, t.slime, 1e-9);
        Character c = plugin.character(a);
        for (String s : List.of("Head", "Chest", "Legs", "Feet")) c.armour.put(s, new Character.Worn("Rubber boots", s, 100));   // whatever it touches is rubber
        plugin.battle.d100 = () -> 20;
        c.hp = c.hpMax();
        plugin.battle.raiders.bite(a, plugin.battle.state(a), c, le, t);
        String heard = said(a);
        assertTrue(heard.contains("The slime eats your Rubber boots"), heard);
        plugin.battle.stop(a);
    }

    // ------------------------------------------------------------------ the puffballs
    private int puffs(Arena.Layout l) {
        int n = 0;
        for (int x = l.x0(); x < l.x0() + l.size(); x++) for (int z = l.z0(); z < l.z0() + l.size(); z++) if (world.getBlockAt(x, Arena.Y, z).getType() == Spores.PUFF) n++;
        return n;
    }

    @Test
    void theirBedsLieOnlyInHotForests() {
        Arena.Layout l = Arena.build(world, "forest", 11);
        assertEquals(0, puffs(l), "the forest's own things are none of them");
        Spores.grow(world, l, 11, 0);
        assertEquals(0, puffs(l), "clean ground");
        Spores.grow(world, l, 11, 1);
        int light = puffs(l);
        assertTrue(light > 5, String.valueOf(light));
        for (List<Arena.Spot> s : List.of(l.cover(), l.open(), l.far(), l.ring())) for (Arena.Spot x : s) assertTrue(Spores.beside(world.getBlockAt(x.x(), Arena.Y, x.z())).isEmpty(), "nobody starts beside one");
        l = Arena.build(world, "forest", 11);
        Spores.grow(world, l, 11, 3);
        assertTrue(puffs(l) > light, "more on the worse ground");
        l = Arena.build(world, "field", 11);
        Spores.grow(world, l, 11, 3);
        assertEquals(0, puffs(l));
    }

    @Test
    void oneBurstsAndWhoBreathesItDreams() {
        PlayerMock a = player();
        Battle.Fight f = fight(a, "creature:dogs", 3);
        Character c = plugin.character(a);
        Location at = a.getLocation();
        Block puff = at.getBlock().getRelative(1, 0, 0);
        puff.setType(Spores.PUFF);
        int i = 0;
        for (Map.Entry<UUID, Battle.Target> t : f.targets.entrySet()) ((LivingEntity) server.getEntity(t.getKey())).teleport(at.clone().add(i++ == 0 ? 2 : 20 + i, 0, 0));
        said(a);
        Spores.step(plugin.battle, f, at.getBlock(), a.getName());
        assertTrue(said(a).contains("it bursts"));
        assertEquals(Material.AIR, puff.getType());
        assertTrue(Spores.near(f, at));
        assertEquals(1, f.targets.values().stream().filter(t -> t.flees).count(), "the dog beside it runs, the others stand far off");
        plugin.dream.second(a, c, Map.of());
        assertTrue(Dream.dreaming(c), "he breathed it");
        f.round += Spores.ROUNDS + 1;
        assertFalse(Spores.near(f, at), "the cloud is gone");
        Block far = at.getBlock().getRelative(6, 0, 0);
        far.setType(Spores.PUFF);
        Spores.blast(plugin.battle, f, at, 3);
        assertEquals(Spores.PUFF, far.getType(), "out of the blast");
        Spores.blast(plugin.battle, f, at.clone().add(3, 0, 0), 3);
        assertEquals(Material.AIR, far.getType());
        plugin.battle.stop(a);
    }

    @Test
    void driedTheyAreDream() {
        Forage.Catch c = Forage.CATCHES.get(Forage.idx("puffballs"));
        assertEquals(Spores.DRY_NEED, c.need());
        int[] n = new int[Forage.CATCHES.size()];
        n[Forage.idx("puffballs")] = 2;
        assertEquals(2, Forage.items(n, 100, false).get(Dream.DOSE), "a dose he can swallow, not a store's row");
        WorldMap m = Travel.map;
        java.util.Arrays.fill(m.ground, (byte) 0);
        assertEquals(0, Spores.land(m, 20, 35), 1e-9, "a clean forest has none");
        java.util.Arrays.fill(m.ground, (byte) 2);
        assertTrue(Spores.land(m, 20, 35) > 0);
        assertEquals(Spores.land(m, 20, 35), Forage.grounds(m, 20, 35).get("spores"), 1e-9);
        assertFalse(Spores.pickersNear(m, 3, 3), "no pickers on the tests' map");
        m.places.add(new WorldMap.Place("Javořice", 4, 4, "town", "", 0));
        assertTrue(Spores.pickersNear(m, 3, 3));
        assertTrue(Spores.forSale(m, 3, 3, WorldMapTest.fixed(0.1)) >= 1);
        assertEquals(0, Spores.forSale(m, 3, 3, WorldMapTest.fixed(0.9)));
        assertTrue(Talks.worth(Dream.DOSE) > 0, "it has its price");
    }

    // ------------------------------------------------------------------ the snow leopards
    @Test
    void theSnowLeopardsAreShy() {
        Arena.Foe f = Arena.FOES.get("leopards");
        assertEquals(100, f.runAway());
        assertTrue(f.watchful() && f.massKg() == 45);
        assertNotNull(Creatures.KINDS.get(f.creature()));
        WorldMap.Kind k = Travel.map.kinds.get("creature:leopards");
        if (k != null) assertEquals(0, k.hostile(), 1e-9, "never a fight of theirs");
    }
}
