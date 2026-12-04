package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Pirates' escapees: the lock raccoon *opens any latch, steals food* (round 7), only once the base stands above ground
 * (RULED 12-04 (1): *"only above ground"*). Its animals denned within {@link PowerLines#REACH_KM} of the base take the store's food at
 * night, a statblock's {@code steals} portions each, the cheapest first.
 */
class LockRaccoonTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); }

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    static WorldMap.Src den(int i, int j, double n) {
        WorldMap.Src l = new WorldMap.Src("creature:lockraccoon", "lockraccoon", "", "creature", i, j, 0, n, 2, 2, true, true);
        Travel.map.lairs.add(l);
        return l;
    }

    @Test
    void aThiefThatKeepsAway() {
        Arena.Foe f = Arena.FOES.get("lockraccoon");
        assertEquals(8, f.massKg(), 1e-9, "a raccoon's 5-26 kg");
        assertEquals(100, f.runAway());
        assertEquals(0.5, f.steals(), 1e-9);
        assertEquals(0, f.chews(), 1e-9, "it opens the store, not the lines");
        assertEquals(0, Arena.FOES.get("copperfox").steals(), 1e-9);
        assertNotNull(Travel.map.kinds.get("creature:lockraccoon"), "the sim's row reaches the export");
    }

    @Test
    void theStoreOpenedAtNightAboveGroundOnly() {
        Production pr = new Production();
        pr.build("Ice house", 2, "Ice house");   // nothing spoils: only the raccoons take food
        Base base = new Base(null);
        base.addUnits("Food", 1, 1, 3);
        base.addUnits("Food", 3, 2, 10);
        ProductionTest.Crew crew = new ProductionTest.Crew();
        pr.advance(2, 0, base, crew, 0);
        WorldMap.Place h = Crews.home();
        WorldMap.Src d = den(h.i(), h.j(), 4);   // 4 raccoons: 2 portions a night
        assertEquals(PowerLines.NONE, PowerLines.today(), "no power cut from raccoons");
        assertEquals(2.0, PowerLines.food().share(), 1e-9);
        List<String> out = pr.advance(24, 2, base, crew, 0);
        assertEquals(3, base.count("Food", 1, 1), "below ground the shelter's doors hold: " + out);
        assertTrue(out.stream().noneMatch(s -> s.contains("store opened")), out.toString());
        assertTrue(Works.aboveGroundHint(PowerLines.today(), PowerLines.food()).contains("Lock raccoon, 2 portions of food a night"));
        Works.toggleAboveGround(pr);
        out = pr.advance(24, 26, base, crew, 0);
        assertEquals(1, base.count("Food", 1, 1), "two portions, the cheapest first: " + out);
        assertEquals(10, base.count("Food", 3, 2), "the kept food untouched while the cheap lasts");
        assertTrue(out.stream().anyMatch(s -> s.contains("store opened") && s.contains("Lock raccoon") && s.contains("2 portions")), out.toString());
        out = pr.advance(24, 50, base, crew, 0);
        assertEquals(0, base.count("Food", 1, 1));
        assertEquals(9, base.count("Food", 3, 2), "then the better food");
        d.animals = 1;   // half a portion a night: one every second night
        out = pr.advance(24, 74, base, crew, 0);
        assertEquals(9, base.count("Food", 3, 2), "the first night half a portion: nothing whole yet " + out);
        pr.advance(24, 98, base, crew, 0);
        assertEquals(8, base.count("Food", 3, 2), "the second night the whole one");
        d.cleared = true;
        int before = base.count("Food", 3, 2);
        out = pr.advance(48, 122, base, crew, 0);
        assertEquals(before, base.count("Food", 3, 2), "the area cleared: the store holds");
    }
}
