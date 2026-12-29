package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** What a stranger pays (Marek 12-29, the 242nd: *"The toll should be reasonable in Union lands, but completely random and unreasonable the most out of it."*; the 32nd: the towns' tax by the place). */
class TollsTest extends MockGame {
    WorldMap m;

    @BeforeEach
    void map() {
        Arena.use = world;
        m = WorldMapTest.fixture();
        Travel.use(m);
        Tolls.forget();
    }

    @AfterEach
    void noMap() { Arena.use = null; Travel.map = null; Travel.file = null; Caravans.routes.clear(); Caravans.trips.clear(); Caravans.deals.clear(); Tolls.forget(); }

    /** The Union's patrols walk the map's first column of cells. */
    void theUnionInTheWest() {
        float[] a = new float[m.coarseW * m.coarseH];
        for (int i = 0; i < m.coarseH; i++) a[i * m.coarseW] = 0.1f;
        m.coarse.put("patrol:union", a);
        Tolls.forget();
    }

    @Test
    void reasonableInTheUnionsLandAndWilderWithTheWayFromIt() {
        assertEquals(0, Tolls.top(0), "nothing by whim in the Union's land");
        assertEquals(0.05, Tolls.top(0.001), 1e-3);
        assertEquals(0.05 * Math.sqrt(10), Tolls.top(50), 1e-9);
        assertEquals(0.5, Tolls.top(100), 1e-9);
        assertEquals(0.5, Tolls.top(400), 1e-9);
        assertEquals(0.5, Tolls.top(Double.NaN), 1e-9, "a map that does not know the Union");
        Random r = new Random(1);
        int none = 0, big = 0;
        double least = 1;
        for (int k = 0; k < 6000; k++) { double s = Tolls.share(200, r); assertTrue(s >= 0 && s <= 0.5); if (s == 0) none++; else least = Math.min(least, s); if (s > 0.2) big++; }
        assertEquals(1000, none, 120, "one in six waves him through");
        assertTrue(big > 600 && least < 0.003, "from a crumb to half of it all: " + big + " " + least);
    }

    @Test
    void theMeanOfAWhim() {
        double s = 0;
        Random r = new Random(2);
        for (int k = 0; k < 40_000; k++) s -= Math.log(1 - Tolls.whim(0.3, r));
        assertEquals(s / 40_000, Tolls.meanLog(0.3), 0.002);
    }

    @Test
    void theLandIsWhereTheUnionsPatrolsGo() {
        m.coarse.keySet().removeIf(Tolls::union);
        Tolls.forget();
        assertTrue(Double.isNaN(Tolls.km(m, 5, 5)));
        assertEquals("", Tolls.law(Tolls.km(m, 5, 5)));
        theUnionInTheWest();
        assertEquals(0, Tolls.km(m, 5, 0), 1e-9);
        assertTrue(Tolls.law(0).contains("by the book"));
        if (m.coarseW > 1) {
            int j = (m.coarseW - 1) * m.coarseCell;
            assertEquals(m.km(0, 0, 0, j), Tolls.km(m, 5, j), 0.1);
            assertTrue(Tolls.law(Tolls.km(m, 5, j)).contains("nobody's law"));
        }
    }

    @Test
    void aTownsTaxIsItsBosssWhimOfTheWeek() {
        m.coarse.keySet().removeIf(Tolls::union);
        Tolls.forget();
        assertEquals(Caravans.OUTSIDER_TAX, Tolls.tax("Roadside"), 1e-9);
        float[] a = new float[m.coarseW * m.coarseH];
        java.util.Arrays.fill(a, 0.1f);
        m.coarse.put("patrol:union", a);
        Tolls.forget();
        assertEquals(Tolls.TAX_FAIR, Tolls.tax("Roadside"), 1e-9, "the 32nd: a small one where it is safe");
        Caravans.Deal d = new Caravans.Deal();
        Caravans.deals.put("Roadside", d);
        assertEquals(Tolls.TAX_FAIR, Caravans.tax("Roadside"), 1e-9, "a deal never costs more than none");
    }

    @Test
    void theUnionsPassHoldsWithEveryPatrolOfItsLand() {
        float[] a = new float[m.coarseW * m.coarseH];
        java.util.Arrays.fill(a, 0.1f);
        m.coarse.put("patrol:union", a);
        Tolls.forget();
        Caravans.Route r = new Caravans.Route();
        r.name = "Pass";
        Caravans.routes.add(r);
        Caravans.Trip t = new Caravans.Trip();
        t.route = "Pass";
        t.members.add("a");
        t.purse = 100_000;
        WorldMap.Encounter town = new WorldMap.Encounter(CaravansTest.kind("patrol:towns", "A town's patrol"), "talk", 4);
        String s = Caravans.peaceful(t, town);
        assertTrue(s.contains("by the book"), s);
        assertEquals(100_000 - Tolls.flat(1, 0), t.purse);
        r.passes = new java.util.LinkedHashMap<>();
        r.passes.put("union", 0.03);
        t.tolled.clear();
        assertTrue(Caravans.peaceful(t, town).contains("on its pass"));
        assertEquals(100_000 - Tolls.flat(1, 0), t.purse);
    }

    @Test
    void nobodyTakesHisTollTwiceADay() {
        m.coarse.keySet().removeIf(Tolls::union);
        Tolls.forget();
        Travel.today = 5;
        Caravans.Trip t = new Caravans.Trip();
        t.members.add("a");
        t.purse = 100_000;
        WorldMap.Encounter town = new WorldMap.Encounter(CaravansTest.kind("patrol:towns", "A town's patrol"), "talk", 4), count = new WorldMap.Encounter(CaravansTest.kind("patrol:count", "The Count's men"), "talk", 4);
        Caravans.peaceful(t, town);
        int left = t.purse;
        assertTrue(left < 100_000);
        assertTrue(Caravans.peaceful(t, town).contains("had their toll today"));
        assertEquals(left, t.purse);
        Caravans.peaceful(t, count);
        assertTrue(t.purse < left, "another's stamp is nobody's");
        left = t.purse;
        Travel.today = 6;
        Caravans.peaceful(t, town);
        assertTrue(t.purse < left, "a new day");
    }

    @Test
    void thePartyIsAskedOnceAndForSomething() {
        var p = player();
        Travel.Met x = new Travel.Met(new WorldMap.Encounter(CaravansTest.kind("raiders:pond", "Pond raiders"), "talk", 5), true);
        Tolls.dice = new Random(7);
        int a = Talks.toll(p, x);
        assertEquals(a, Talks.toll(p, x), "the same page says the same");
        assertTrue(Tolls.WHY.contains(x.tollWhy));
        x.tollHours = 7;
        assertEquals(7 * Talks.TOLL_A_HEAD, Talks.toll(p, x));
        Reputation.values.put("raiders:pond", Reputation.FRIENDLY);
        try { assertEquals(Talks.TOLL_A_HEAD, Talks.toll(p, x), "friends: the fair one"); } finally { Reputation.values.remove("raiders:pond"); }
        x.tollHours = 0;
        Travel.scene.clear();
        Travel.scene.add(x);
        Talks.talkMenu(plugin, p, x);
        assertTrue(page().text().contains("wave you through"), page().text());
        assertEquals(List.of("Walk on"), page().labels().stream().filter(l -> l.equals("Walk on")).toList());
        Travel.scene.clear();
    }
}
