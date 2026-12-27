package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the rabid martens and badgers (`09d` §1, Marek 11-22: rabies and radiation *"should make martens more dangerous - faster and more
 * agresive"*; of the badgers *"only these with rabies and radiation, that love the taste of human meat, would attack humans"*; the foxes
 * *"do not attack and stay out"*): their statblocks, their bites, that they never run and nobody tames them.
 */
class RabidTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    @Test
    void aMartenIsQuickAndWeakABadgerSlowAndTough() {
        Arena.Foe m = Arena.FOES.get("martens"), b = Arena.FOES.get("badgers");
        assertEquals(Rules.bodyHp(m.massKg(), m.a(), Rules.BODY_TEMPLATE_HP), m.hp());
        assertEquals(Rules.bodyHp(b.massKg(), b.a(), Rules.BODY_TEMPLATE_HP), b.hp());
        assertTrue(Rules.ap(m.a()) / m.attackAp() >= 3, "three bites a turn");
        assertTrue(Rules.ap(b.a()) / b.attackAp() == 1);
        assertTrue(b.hp() > 2 * m.hp() && m.ac() > b.ac());
        for (Arena.Foe f : List.of(m, b)) {
            assertEquals(0, f.runAway(), f.name() + " never runs");
            assertTrue(Arena.MARKS.get(f.key()).radiation() && !Arena.MARKS.get(f.key()).genes());
            assertTrue(f.rabies() > 0);
            assertNull(Taming.into(f.key()), "a rabid beast is nobody's");
        }
        assertNull(Arena.FOES.get("foxes"), "a fox stays out of the way: nothing to fight");
    }

    @Test
    void theWorldMapMeetsThemMostlyAtNight() {
        for (String k : List.of("martens", "badgers")) {
            WorldMap.Kind w = Travel.map.kinds.get("creature:" + k);
            assertNotNull(w, k + ": the sim's row reaches the export");
            assertEquals(k, Arena.foe("creature:" + k).key());
            assertTrue(w.night() > w.day(), k + " by night");
        }
        assertNull(Travel.map.kinds.get("creature:foxes"));
    }

    @Test
    void aBiteThatGetsThroughCarriesIt() {
        PlayerMock a = player();
        Battle.Fight f;
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:dogs"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
        f = plugin.battle.state(a).fight;
        UUID u = f.targets.keySet().iterator().next();
        LivingEntity le = (LivingEntity) server.getEntity(u);
        Location here = a.getLocation();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 0; y <= 3; y++) world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        le.teleport(here.clone().add(0, 0, 1));
        Battle.Target t = f.targets.get(u);
        t.minDmg = t.maxDmg = 25;   // through whatever he wears
        plugin.battle.d100 = () -> 20;
        Battle.State s = plugin.battle.state(a);
        Character c = plugin.character(a);
        c.hp = c.hpMax();
        t.rabies = 0;
        said(a);
        plugin.battle.raiders.bite(a, s, c, le, t);
        assertFalse(said(a).contains("Rabies"), "a sound dog's bite");
        t.rabies = 100;
        c.hp = c.hpMax();
        le.teleport(a.getLocation().clone().add(0, 0, 1));   // the first bite threw him back
        plugin.battle.raiders.bite(a, s, c, le, t);
        String heard = said(a);
        assertTrue(heard.contains("bite: Rabies"), heard);
        plugin.battle.stop(a);
    }
}
