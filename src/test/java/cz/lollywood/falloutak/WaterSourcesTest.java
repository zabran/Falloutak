package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 04b §4 (0.124.0; RULED 11-28 to me, Marek: *"try to either balance worth, change the rarity or even tier or some other action. Having
 * more versions which player can select is fine. And yes, clean river water can be T2."*): the water sources as names of the water rows
 * with their own harms; no name in a row better in every harm than another.
 */
class WaterSourcesTest {

    /** A rads-free human with Luck 0 (no Lucky Escape), resistances 0. */
    private static Character human() { return DiseasesTest.human(); }

    private static int tierOf(String name) {
        for (Production.Named n : Production.TYPES.get("Water").items) if (n.name.equals(name)) return n.tier;
        return 0;
    }

    @Test
    void everySourceIsANameOfItsRow() {
        assertEquals(1, tierOf("Sewer water"));
        assertEquals(1, tierOf("Cellar water"));
        assertEquals(1, tierOf("Black rain water"));
        assertEquals(1, tierOf("Crater-lake water"));
        assertEquals(2, tierOf("River water"), "the clean river: Water II (Marek)");
        for (String n : Meals.SOURCES.keySet()) assertTrue(tierOf(n) > 0, n + " is a name of the Water row");
    }

    @Test
    void noNameInARowIsBetterInEveryHarm() {
        for (int tier = 1; tier <= 2; tier++) {
            List<String> row = new ArrayList<>();
            for (String n : Meals.SOURCES.keySet()) if (tierOf(n) == tier) row.add(n);
            assertTrue(row.size() >= 3, "a vector of names in Water " + tier);
            for (String a : row) for (String b : row) {
                if (a.equals(b)) continue;
                Meals.Source x = Meals.SOURCES.get(a), y = Meals.SOURCES.get(b);
                boolean same = x.germs() == y.germs() && x.rads() == y.rads();
                boolean dominates = x.germs() <= y.germs() && x.rads() <= y.rads() && !same;
                assertFalse(dominates, a + " is better than " + b + " in every harm");
            }
        }
    }

    @Test
    void waterOnesNamesAreAboutAsBadAsDirtyWater() {
        // 1 % a day = 1.7 rads a litre [mine]: each Water I name within a quarter of Dirty water's
        double k = 0.6, dirty = Meals.GERMS_T1 + k * Meals.RADS_WATER;
        for (Map.Entry<String, Meals.Source> e : Meals.SOURCES.entrySet()) {
            if (tierOf(e.getKey()) != 1) continue;
            double w = e.getValue().germs() + k * e.getValue().rads();
            assertEquals(dirty, w, dirty * 0.25, e.getKey());
        }
        double worstII = 0;
        for (Map.Entry<String, Meals.Source> e : Meals.SOURCES.entrySet())
            if (tierOf(e.getKey()) == 2) worstII = Math.max(worstII, e.getValue().germs() + k * e.getValue().rads());
        assertTrue(worstII < dirty * 0.6, "every Water II name well under Water I's");
    }

    @Test
    void aLitreDoesItsNamesOwnHarm() {
        Character c = human();
        String r = Meals.drink(c, 1, "Sewer water", new PoisonTest.Dice(99));   // the germs' roll passed at 99
        assertEquals(0, c.survival.getOrDefault(Rules.Stat.RADS, 0.0), 1e-9, "sewer water: no rads");
        assertFalse(r.contains("rads"), r);
        Character b = human();
        b.clock = 10;
        double kept = 1 - b.resistances()[1] / 100;   // his radiation resistance
        Meals.drink(b, 1, "Black rain water", new PoisonTest.Dice(99));
        assertEquals(36 * kept, b.survival.getOrDefault(Rules.Stat.RADS, 0.0), 1e-9);
        Character d = human();
        Meals.drink(d, 1, "", new PoisonTest.Dice(99));
        assertEquals(18 * kept, d.survival.getOrDefault(Rules.Stat.RADS, 0.0), 1e-9, "an unnamed Water I: Dirty water's");
        Character v = human();
        Meals.drink(v, 2, "River water", new PoisonTest.Dice(99));
        assertEquals(5 * kept, v.survival.getOrDefault(Rules.Stat.RADS, 0.0), 1e-9);
        assertTrue(Meals.harmText("Water", 1, 1, "Cellar water").contains("leptospirosis"));
        assertEquals("+18 rads a litre (boiled: the germs gone)", Meals.harmText("Water", 2, 1, "Boiled water"));
        assertEquals("the germs' roll (25 % a day), no rads", Meals.harmText("Water", 1, 1, "Sewer water"));
        assertEquals("clean", Meals.harmText("Water", 3, 1, "Purified water"));
    }

    /** The doubles in order (the germs' roll, the disease's pick, its own roll, ...), then 0.5. */
    private static final class Seq extends Random {
        private final double[] v;
        private int i;
        Seq(double... v) { this.v = v; }
        @Override public double nextDouble() { return i < v.length ? v[i++] : 0.5; }
        @Override public int nextInt(int bound) { return bound / 2; }
    }

    @Test
    void cellarWaterCanGiveLeptospirosis() {
        Character c = human();
        // the germs' roll caught (0), the pick at 60 of 100 (food poisoning 0-50, leptospirosis 50-80), its own roll caught (0)
        Meals.drink(c, 1, "Cellar water", new Seq(0.0, 0.6, 0.0));
        assertTrue(c.diseases.stream().anyMatch(x -> x.name.equals("Leptospirosis")), "the rats' disease among the cellar's");
        Character s = human();
        Meals.drink(s, 1, "Sewer water", new Seq(0.0, 0.6, 0.0));
        assertTrue(s.diseases.stream().anyMatch(x -> x.name.equals("Dysentery")), "the sewer's pick at 60: dysentery (45-75)");
        assertFalse(s.diseases.stream().anyMatch(x -> x.name.equals("Leptospirosis")));
    }
}
