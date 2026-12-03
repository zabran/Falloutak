package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Pirates' escapees (round 7: *"accepted"*; `09d` §1): the copper fox eats wire, cells and batteries, the base's power
 * lines. Its animals denned within {@link PowerLines#REACH_KM} of the base cut the day's power, a statblock's {@code chews} each.
 */
class CopperFoxTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); }

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    /** A lair of {@code n} copper foxes at the cell (i, j). */
    static WorldMap.Src den(int i, int j, double n) {
        WorldMap.Src l = new WorldMap.Src("creature:copperfox", "copperfox", "", "creature", i, j, 0, n, 2, 2, true, true);
        Travel.map.lairs.add(l);
        return l;
    }

    /** A cell beyond the reach from the base's place. */
    static int[] far() {
        WorldMap.Place h = Crews.home();
        for (int dj = 1; dj < 400; dj++)
            for (int sgn : new int[]{1, -1}) {
                int j = h.j() + sgn * dj;
                if (Travel.map.km(h.i() + 0.5, h.j() + 0.5, h.i() + 0.5, j + 0.5) > PowerLines.REACH_KM + 1) return new int[]{h.i(), j};
            }
        throw new AssertionError("no cell beyond the reach");
    }

    @Test
    void aFoxThatKeepsAway() {
        Arena.Foe f = Arena.FOES.get("copperfox");
        assertEquals(7, f.massKg(), 1e-9, "a red fox's 4-10 kg");
        assertEquals(100, f.runAway(), "keeps away from people as foxes do");
        assertEquals(0.1, f.chews(), 1e-9);
        assertSame(f, Arena.foe("creature:copperfox"));
        assertEquals(0, Arena.FOES.get("deer2").chews(), 1e-9, "only the chewers chew");
        assertNotNull(Travel.map.kinds.get("creature:copperfox"), "the sim's row reaches the export");
    }

    @Test
    void theFoxesRoundTheBaseChewItsLines() {
        assertEquals(PowerLines.NONE, PowerLines.today(), "no fox round the base");
        WorldMap.Place h = Crews.home();
        WorldMap.Src near = den(h.i(), h.j(), 2);
        PowerLines.Chew c = PowerLines.today();
        assertEquals(0.2, c.share(), 1e-9, "two foxes, a tenth each");
        assertEquals("Copper fox", c.who());
        int[] o = far();
        den(o[0], o[1], 3);
        assertEquals(0.2, PowerLines.today().share(), 1e-9, "a den beyond the reach chews nothing of ours");
        den(h.i(), h.j(), 8);
        assertEquals(PowerLines.MAX, PowerLines.today().share(), 1e-9, "the crews splice what they can: at most half");
        Travel.map.lairs.removeIf(l -> l != near && l.kind.equals("copperfox") && l.i == h.i() && l.j == h.j());
        near.cleared = true;
        assertEquals(PowerLines.NONE, PowerLines.today(), "the area cleared round the base");
        Travel.map = null;
        assertEquals(PowerLines.NONE, PowerLines.today(), "no map, no foxes");
    }

    @Test
    void theBaseHasLessPowerThatDay() {
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        Base base = new Base(null);
        ProductionTest.Crew crew = new ProductionTest.Crew();
        pr.advance(2, 0, base, crew, 0);
        double full = pr.powerCap();
        assertTrue(full > 0);
        WorldMap.Place h = Crews.home();
        WorldMap.Src d = den(h.i(), h.j(), 3);
        // Marek 12-03: "they should not be able to get inside shelter, so they should not have the effect until the base gets above ground"
        assertFalse(pr.aboveGround, "the base starts as the shelter");
        List<String> out = pr.advance(24, 2, base, crew, 0);
        assertEquals(full, pr.powerCap(), 1e-6, "below ground the foxes never reach the lines " + out);
        assertTrue(out.stream().noneMatch(s -> s.contains("power lines chewed")), out.toString());
        assertTrue(Works.aboveGroundHint(PowerLines.today()).contains("Copper fox, power −30 % a day once above ground"));
        Works.toggleAboveGround(pr);
        assertEquals("The base: above ground", Works.aboveGroundLabel(pr));
        out = pr.advance(24, 26, base, crew, 0);
        assertEquals(full * 0.7, pr.powerCap(), 1e-6, "three foxes: power −30 % " + out);
        assertTrue(out.stream().anyMatch(s -> s.contains("power lines chewed") && s.contains("Copper fox") && s.contains("−30 %")), out.toString());
        Works.toggleAboveGround(pr);
        assertEquals(full, pr.powerCap(), 1e-6, "back below ground: at once");
        Works.toggleAboveGround(pr);
        d.cleared = true;
        out = pr.advance(24, 50, base, crew, 0);
        assertEquals(full, pr.powerCap(), 1e-6, "cleared: the lines hold");
        assertTrue(out.stream().noneMatch(s -> s.contains("power lines chewed")), out.toString());
        assertTrue(Works.aboveGroundHint(PowerLines.today()).endsWith("Round the base now: none"));
    }

    @Test
    void aboveGroundIsKept() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("falloutak-pr");
        Production pr = Production.load(dir);
        assertFalse(pr.aboveGround);
        Works.toggleAboveGround(pr);
        pr.save();
        assertTrue(Production.load(dir).aboveGround, "the GM's switch survives a restart");
    }
}
