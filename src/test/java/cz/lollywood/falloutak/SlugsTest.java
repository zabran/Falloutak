package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static cz.lollywood.falloutak.ProductionTest.Crew;
import static cz.lollywood.falloutak.ProductionTest.recipe;
import static cz.lollywood.falloutak.ProductionTest.worker;
import static org.junit.jupiter.api.Assertions.*;

/** TODO 77, the 231st: a wet year's Spanish slugs on the fields ({@link Slugs}). */
class SlugsTest extends MockGame {
    @AfterEach
    void season() { Travel.season = 3; Travel.map = null; }

    private static Production farm(int plots) {
        Production pr = new Production();
        pr.ground = "light";
        pr.build("Granary", 2, "Granary");
        Production.Building b = pr.build("Field", 2, Fields.freeName(pr));
        b.units = plots;
        pr.fieldYear = 5;
        return pr;
    }

    private static Base store() {
        Base b = new Base(null);
        b.addUnits("Seeds", 2, 1, 100);
        b.addUnits("Gear and tools", 2, 1, 60);
        return b;
    }

    /** A field of potatoes from sowing to harvest; what the slugs ate of it. */
    private static double grow(Production pr, Base base, List<String> said) {
        Travel.season = 1;
        Production.Building f = pr.buildings.get(1);
        Crew farmer = new Crew(worker("F", "Biology", 30));
        pr.start(f, recipe("field-potatoes"), 1, 1, farmer);
        double most = 0;
        for (int d = 0; d < 130; d++) {
            said.addAll(pr.advance(24, d * 24.0, base, farmer, 0));
            if (f.job != null) most = Math.max(most, f.job.eaten);
        }
        return most;
    }

    private static int food(List<String> said) {
        for (String s : said) { var m = java.util.regex.Pattern.compile("(\\d+) Food II R1").matcher(s); if (m.find()) return Integer.parseInt(m.group(1)); }
        return 0;
    }

    @Test
    void oneYearInThreeIsWetAndAlwaysTheSameOne() {
        int n = 0;
        for (int y = 0; y < 3000; y++) if (Slugs.drawn(2046, y)) n++;
        assertEquals(1000, n, 80);
        assertEquals(Slugs.drawn(7, 2049), Slugs.drawn(7, 2049));
        Production pr = farm(10);
        assertFalse(Slugs.wet(pr), "no calendar, no weather");
        Slugs.set(pr, true);
        assertTrue(Slugs.wet(pr));
        for (int s = 0; s < 4; s++) { Travel.season = s; assertEquals(s == 1 || s == 2, Slugs.out(pr), WorldMap.SEASONS[s]); }
        pr.fieldYear++;
        assertFalse(Slugs.wet(pr), "the GM's word is on one year");
        Slugs.set(pr, false);
        assertFalse(Slugs.wet(pr));
    }

    @Test
    void unguardedTheyEatTheCropsShare() {
        List<String> dry = new ArrayList<>(), wet = new ArrayList<>();
        Production a = farm(10), b = farm(10);
        assertEquals(0, grow(a, store(), dry), 1e-9);
        Slugs.set(b, true);
        double eaten = grow(b, store(), wet);
        assertEquals(Slugs.share("potatoes"), eaten, 0.02, "sixteen weeks of them");
        assertEquals(food(dry) * (1 - eaten), food(wet), 2, "the harvest's part");
        assertTrue(wet.stream().anyMatch(s -> s.contains("the Spanish slugs are out")), wet.toString());
        assertTrue(Slugs.share("rape") > Slugs.share("grain"), "tender leaves first");
        assertEquals(Slugs.OTHER, Slugs.share("something new"), 1e-9);
        for (String c : Slugs.SHARE.keySet()) assertTrue(Production.RECIPES.values().stream().anyMatch(r -> c.equals(r.crop)), c + " is a crop of the catalogue");
    }

    @Test
    void theDucksGuardForNothingTheAshFromTheStore() {
        Production pr = farm(10);
        Slugs.set(pr, true);
        Base base = store();
        base.addUnits("Livestock", 2, 1, 2);   // two heads: the ten plots
        assertEquals(0, grow(pr, base, new ArrayList<>()), 1e-9);
        assertEquals(10, Slugs.ducks(base));

        pr = farm(20);
        Slugs.set(pr, true);
        base = store();
        base.addUnits("Livestock", 2, 1, 2);
        double half = grow(pr, base, new ArrayList<>());
        assertEquals(Slugs.share("potatoes") / 2, half, 0.02, "half the land unguarded");

        pr = farm(10);
        Slugs.set(pr, true);
        Slugs.turn(pr);
        assertEquals(Slugs.RINGS, pr.slugGuard);
        base = store();
        base.addUnits("Chemicals", 1, 1, 100);
        assertEquals(0, grow(pr, base, new ArrayList<>()), 1e-9);
        int used = 100 - base.count("Chemicals", 1, 1);
        assertTrue(used >= 14 && used <= 20, "a unit a week for ten plots: " + used);

        pr = farm(10);
        Slugs.set(pr, true);
        Slugs.turn(pr);
        List<String> said = new ArrayList<>();
        double open = grow(pr, store(), said);
        assertTrue(open > 0.1, "an empty store guards nothing");
        assertTrue(said.stream().anyMatch(s -> s.contains("short of ash")), said.toString());
        Slugs.turn(pr);
        assertEquals(Slugs.TRAPS, pr.slugGuard);
        assertArrayEquals(new String[]{"Water", "3", "2"}, Slugs.row(pr.slugGuard), "beer");
        assertTrue(Production.TYPES.get("Water").items.stream().anyMatch(n -> n.name.equals("Beer") && n.tier == 3 && n.rarity == 2));
        Slugs.turn(pr);
        assertEquals(Slugs.NONE, pr.slugGuard);
    }

    @Test
    void thePageSaysSoAndTheSwitchTurns() {
        PlayerMock p = player();
        p.setOp(true);
        Production pr = plugin.production;
        pr.build("Field", 2, Fields.freeName(pr));
        pr.fieldYear = 5;
        pr.prologue = false;
        Travel.season = 2;
        Works.fields(p);
        assertFalse(page().text().contains("slugs are out"));
        click("GM: a wet year");
        assertTrue(page().text().contains("the Spanish slugs are out"), page().text());
        click("Against the slugs: nothing");
        assertTrue(page().labels().contains("Against the slugs: rings of ash"), page().labels().toString());
    }
}
