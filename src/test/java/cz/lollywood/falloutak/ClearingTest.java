package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * RULED 12-02 (7): *"it should be possible to clear the area to make sure nobody is attacked when working there"*: the party clears the
 * area round it by a fight against the hostile lairs within 1.5 km (a raider base there is the GM's fight first); won, the lairs are
 * emptied and nobody working there (the forage, the crews) is attacked for 14 days; a guard post's held ground is safe too.
 */
class ClearingTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.weather = "clear"; Travel.weatherSet = true; }

    @AfterEach
    void noMap() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.weatherSet = false;
        Travel.safe.clear(); Travel.clearing = null; Travel.clearFight = null;
    }

    private WorldMap.Src lair(String kind) {
        for (WorldMap.Src x : Travel.map.lairs) if (x.kind.equals(kind)) return x;
        throw new AssertionError(kind);
    }

    @Test
    void theResidentsAreTheHostileLairsWithinReach() {
        Travel.here("Westtown");
        var res = Travel.residents();
        assertTrue(res.contains(lair("dogs")) && res.contains(lair("radmie")), "Westtown's dogs and its Radmie");
        assertFalse(res.contains(lair("wolves")), "the wolves are far");
        assertTrue(Travel.basesNear().isEmpty());
        lair("dogs").animals = 0;
        assertFalse(Travel.residents().contains(lair("dogs")), "an empty lair is nobody");
    }

    @Test
    void nothingHostileHereClearAtOnce() {
        Travel.here("Salt depot: Roadside");
        assertTrue(Travel.residents().isEmpty() && Travel.basesNear().isEmpty(), "the depot's ground is empty");
        PlayerMock p = player();
        Travel.today = plugin.character(p).day();
        String r = Travel.clearArea(plugin, p);
        assertTrue(r.startsWith("Nothing hostile lives within"), r);
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        assertTrue(Travel.safeAt(c[0], c[1], Travel.today + Travel.CLEAR_DAYS));
        assertFalse(Travel.safeAt(c[0], c[1], Travel.today + Travel.CLEAR_DAYS + 1));
        assertTrue(Travel.scene.isEmpty());
        // a forage there meets no hostile: the roll's fights are dropped
        Travel.Walk w = Travel.stay(8, 12, WorldMapTest.fixed(0.0));
        assertTrue(w.encs().stream().noneMatch(e -> e.type().equals("fight")), w.encs().toString());
    }

    @Test
    void aRaiderBaseIsTheGmsFightFirst() {
        Travel.pi = 13.5; Travel.pj = 10.5;   // on the Pond raiders' seat
        PlayerMock p = player();
        assertFalse(Travel.basesNear().isEmpty());
        assertTrue(Travel.clearArea(plugin, p).startsWith("! a raider base stands"));
        assertTrue(Travel.clear(3).contains("raider bases"), "the GM clears it");
        assertTrue(Travel.basesNear().isEmpty());
    }

    @Test
    void aWonFightEmptiesTheLairsAndClearsTheArea() {
        Travel.here("Westtown");
        PlayerMock p = player();
        Travel.today = plugin.character(p).day();
        String r = Travel.clearArea(plugin, p);
        assertFalse(r.startsWith("!"), r);
        assertNotNull(Arena.current, "the clearing fight is on the battle map");
        assertSame(Arena.current, Travel.clearFight);
        assertEquals(2, Travel.scene.size(), "the dogs and the Radmie, both seen: the party first");
        for (Battle.Target t : Arena.current.targets.values()) { t.hp = 0; t.dead = true; }   // the party wins
        assertTrue(Travel.beaten(Arena.current));
        plugin.battle.stop(p);   // the fight ends: Travel.afterFight
        assertNull(Travel.clearing);
        assertEquals(0, lair("dogs").animals, 1e-9, "the dogs' lair emptied");
        assertEquals(0, lair("radmie").animals, 1e-9);
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        assertTrue(Travel.safeAt(c[0], c[1], Travel.today + Travel.CLEAR_DAYS));
        assertTrue(Travel.scene.isEmpty());
    }

    @Test
    void aLostFightClearsNothing() {
        Travel.here("Westtown");
        PlayerMock p = player();
        assertFalse(Travel.clearArea(plugin, p).startsWith("!"));
        double dogs = lair("dogs").animals;
        plugin.battle.stop(p);   // he walks away: they are all still in it
        assertNull(Travel.clearing);
        assertEquals(dogs, lair("dogs").animals, 1e-9, "the lair untouched");
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        assertFalse(Travel.safeAt(c[0], c[1], Travel.today));
    }

    @Test
    void beatenMeansEveryEnemyOutOfIt() {
        Battle.Fight f = new Battle.Fight();
        assertFalse(Travel.beaten(f), "nobody fought: nothing won");
        assertFalse(Travel.beaten(null));
        Battle.Target a = new Battle.Target("a", 10, 5, 0, 0, new int[]{5, 5, 5, 5, 5, 5, 5}, 50);
        Battle.Target ally = new Battle.Target("b", 10, 5, 0, 0, new int[]{5, 5, 5, 5, 5, 5, 5}, 50);
        a.melee = true;
        ally.melee = true;
        ally.ally = true;
        f.targets.put(java.util.UUID.randomUUID(), a);
        f.targets.put(java.util.UUID.randomUUID(), ally);
        assertFalse(Travel.beaten(f), "an enemy still standing");
        a.dead = true;
        assertTrue(Travel.beaten(f), "the enemy down; an ally standing does not count");
    }

    @Test
    void heldGroundIsSafe() {
        Travel.here("Westtown");
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        assertFalse(Travel.safeAt(c[0], c[1], 1));
        assertTrue(Travel.hold(1).contains("held"));
        assertTrue(Travel.safeAt(c[0], c[1], 1), "a guard post's ground: nobody working there is attacked");
    }

    @Test
    void theButtonIsOnTheTravelMenu() {
        Travel.here("Westtown");
        PlayerMock p = player();
        Menus.actions(p);
        Ui.Page t = click("Travel (the world map)");
        assertNotNull(t.button("Clear the area (2 lairs within 1.5 km)"), t.labels().toString());
        Travel.here("Salt depot: Roadside");
        Menus.actions(p);
        click("Travel (the world map)");
        Ui.Page after = click("Clear the area");
        assertTrue(after.text().contains("The area round you is cleared"), after.text());
        assertNull(after.button("Clear the area"));
        assertNotNull(new Random(1));
    }
}
