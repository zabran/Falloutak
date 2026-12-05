package cz.lollywood.falloutak;

import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the food animals (`09d` §1, round 6, Marek 11-22): the deer (*"hard to catch, run fast and are quite vulnerable to radiation.
 * But the meat is safe."*) and the feral livestock (*"common and great food source"*) as world-map kinds at their 2046 densities
 * (`fallout_danger_sim.py`, ČSÚ's Vysočina), statblocks on the battle map, hunted near the living, the deer never on hot ground.
 */
class FoodAnimalsTest extends MockGame {

    static final List<String> FOOD = List.of("roe", "deer", "mouflon", "cattle", "pigs", "horses");

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Loot.clear(); }

    @Test
    void eachHasItsStatblockItsKindAndItsMeat() {
        Map<String, EntityType> mob = Map.of("roe", EntityType.GOAT, "deer", EntityType.GOAT, "mouflon", EntityType.GOAT, "cattle", EntityType.COW,
                "pigs", EntityType.PIG, "horses", EntityType.HORSE);
        for (String k : FOOD) {
            Arena.Foe f = Arena.FOES.get(k);
            assertNotNull(f, k + ": a statblock");
            assertEquals(mob.get(k).name(), f.mob(), k);
            assertTrue(f.meatKg() > 0 && f.meatKg() < f.massKg() / 2, k + ": its meat, less than half its mass");
            assertEquals(1, f.hides(), k);
            assertEquals(Rules.bodyHp(f.massKg(), f.a(), Rules.BODY_TEMPLATE_HP), f.hp(), k + ": its HP from its mass");
            WorldMap.Kind kind = Travel.map.kinds.get("creature:" + k);
            assertNotNull(kind, k + ": a world-map kind");
            assertEquals("sight", kind.peace(), k + ": met in peace it is a sight to hunt");
            assertTrue(kind.hostile() <= 0.05, k + ": it hardly ever attacks");
            assertTrue(Travel.map.tick.hunted.contains(k), k + ": the living hunt it");
        }
        for (String k : List.of("roe", "deer", "mouflon")) {
            assertEquals(100, Arena.FOES.get(k).runAway(), k + ": it runs at once");
            assertTrue(Travel.map.kinds.get("creature:" + k).notice() >= 85, k + ": hard to come near");
            assertTrue(Arena.FOES.get(k).a()[Rules.A] >= 8, k + ": fast");
        }
        assertTrue(Arena.FOES.get("cattle").massKg() > Arena.FOES.get("roe").massKg() * 10, "a cow feeds far more than a roe");
    }

    @Test
    void theDeerFoundNewLairsOnlyOnCleanOrLightGroundTheLivestockAnywhere() {
        WorldMap m = Travel.map;
        assertEquals(2, m.groundAt(26, 32), "the fixture's medium ground (south-east)");
        WorldMap.Src roe = new WorldMap.Src("creature:roe", "roe", "", "creature", 26, 32, 0, 300, 3, 1, true, true);
        roe.cap = 4.8;
        WorldMap.Src pigs = new WorldMap.Src("creature:pigs", "pigs", "", "creature", 26, 32, 0, 300, 6, 2, true, true);
        pigs.cap = 9.6;
        m.lairs.add(roe);
        m.lairs.add(pigs);
        Tick t = new Tick(m, new Random(11));
        t.week = 45;   // no winter, no births
        // every new lair kept and checked (the cap, 1.6 x the start's one lair, would keep a single new one, chosen by the draw)
        t.startCount.put("roe", 1000); t.startCount.put("pigs", 1000);
        t.creatures();
        int roeNew = 0, pigsHot = 0;
        for (WorldMap.Src l : m.lairs) {
            if (l == roe || l == pigs) continue;
            if (l.kind.equals("roe")) { roeNew++; assertTrue(m.groundAt(l.i, l.j) <= 1, "a roe lair on ground " + m.groundAt(l.i, l.j) + " at " + l.i + "," + l.j); }
            if (l.kind.equals("pigs") && m.groundAt(l.i, l.j) >= 2) pigsHot++;
        }
        assertTrue(roeNew > 0, "the overfull roe lair founded new ones (the test is not empty)");
        assertTrue(pigsHot > 0, "the pigs do not mind the ground");
        assertArrayEquals(new double[]{1, 0.5, 0, 0}, m.tick.creatures.get("roe").ground(), 1e-9);
        assertEquals(1, m.tick.creatures.get("cattle").fit(3), 1e-9);
    }

    @Test
    void theLivingHuntTheFoodAnimalsRoundTheirPlaces() {
        WorldMap m = Travel.map;
        int best = 0;
        for (int p = 1; p < m.tick.pop.length; p++) if (m.tick.pop[p] > m.tick.pop[best]) best = p;
        int i = m.tick.pi[best], j = m.tick.pj[best];
        WorldMap.Src cattle = new WorldMap.Src("creature:cattle", "cattle", "", "creature", i, j, 0, 10, 12, 3, true, true);
        cattle.cap = 1000;
        WorldMap.Src radmie = new WorldMap.Src("creature:radmie", "radmie", "", "creature", i, j, 0, 10, 1, 3, true, true);
        radmie.cap = 1000;
        m.lairs.add(cattle);
        m.lairs.add(radmie);
        m.tick.hunt = 1000;   // a hunt that takes all within its reach
        Tick t = new Tick(m, new Random(2));
        t.week = 45;
        t.creatures();
        assertFalse(m.lairs.contains(cattle), "the cattle by the village are eaten");
        assertTrue(m.lairs.contains(radmie) && radmie.animals > 5, "nobody hunts the Radmie: " + radmie.animals);
    }

    @Test
    void aHuntedRoeHerdRunsOnTheBattleMap() {
        PlayerMock a = player();
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:roe"), "sight", 3), true);
        m.hunt = true;
        Travel.scene.add(m);
        Travel.sceneTerrain = "forest";
        String r = Travel.battleMap(plugin, a, Arena.Mode.HUNT);
        assertTrue(r.startsWith("THE HUNT"), r);
        Battle.State s = plugin.battle.state(a);
        assertEquals(3, s.targets.size());
        for (UUID u : s.targets.keySet()) {
            Battle.Target t = s.targets.get(u);
            Entity e = server.getEntity(u);
            assertEquals("roe", t.foe);
            assertEquals(EntityType.GOAT, e.getType(), "a goat stands in for the roe deer");
            assertTrue(t.flees, "not hostile: it runs");
            assertEquals(10, t.meatKg, 1e-9);
        }
        plugin.battle.stop(a);
    }
}
