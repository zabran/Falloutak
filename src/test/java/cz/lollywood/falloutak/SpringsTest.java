package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The 158th (Marek 12-20: *""Mineral water is filled at a spring the GM puts on the map" - please add them based on existing springs."*):
 * the real mineral springs are places of the world map (kind "spring", `fallout_springs.py`); the party fills mineral water at one, the
 * base's way runs only with one within an hour's walk of its home.
 */
class SpringsTest extends MockGame {

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    @Test
    void thePartyFillsMineralWaterAtASpringItStandsBy() {
        WorldMap m = WorldMapTest.fixture();
        WorldMap.Place home = m.places.get(0);
        m.places.add(new WorldMap.Place("Test kyselka", home.i() + 30, home.j(), "spring", "a mineral spring"));
        Travel.use(m);
        assertTrue(Travel.springs().contains("Test kyselka"));
        Travel.here(home.name());
        assertNull(Travel.springHere());
        PlayerMock a = player();
        assertTrue(Travel.fill(a, 5).startsWith("! "), "no spring here");
        Travel.here("Test kyselka");
        assertEquals("Test kyselka", Travel.springHere().name());
        assertTrue(Travel.fill(a, 12).contains("12 l of mineral water"));
        String id = Items.storeId("Water", 3, 3, "Mineral water");
        int n = 0;
        for (var e : Items.carried(a).entrySet()) if (e.getKey().equals(id)) n += e.getValue();
        assertEquals(12, n);
        assertNotEquals("Test kyselka", m.nearest(home.i() + 30, home.j()).name(), "a spring never names where the party is");
    }

    @Test
    void theBasesWayRunsOnlyWithASpringNearItsHome() {
        Production.Recipe r = Production.RECIPES.get(Travel.FILL_RECIPE);
        assertNotNull(r);
        assertNotNull(Travel.springRefusal(r), "no map: no spring known");
        WorldMap m = WorldMapTest.fixture();
        WorldMap.Place home = m.places.get(0);
        m.places.add(new WorldMap.Place("Far kyselka", home.i() + 400, home.j(), "spring", ""));
        Travel.use(m);
        String why = Travel.springRefusal(r);
        assertNotNull(why);
        assertTrue(why.contains("the nearest is Far kyselka"), why);
        m.places.add(new WorldMap.Place("Near kyselka", home.i() + 2, home.j(), "spring", ""));
        assertNull(Travel.springRefusal(r), "within an hour's walk");
        assertNull(Travel.springRefusal(Production.RECIPES.get("boil-water")), "any other way is not the springs'");
    }
}
