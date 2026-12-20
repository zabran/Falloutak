package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A1b (`07d` §5b-5c; Marek's 124th: *"latrines ... Important for disease prevention, which we can incorportate into illness system"*,
 * *"The dormitories are needed in more versions by everyone"*; the 129th AGREED): the latrines' seats and their factor on the household's
 * gut diseases, crowding by the sleeping floor, the shelter's toilets and concrete dormitory, the flush toilets' water, the new builds.
 */
class HygieneBedsTest {
    private static Production.Building of(Production pr, String kind) {
        return pr.buildings.stream().filter(b -> b.kind.equals(kind)).findFirst().orElseThrow();
    }

    private static Random fixed(double v) {
        return new Random() { @Override public double nextDouble() { return v; } @Override public int nextInt(int b) { return 0; } };
    }

    @Test
    void theShelterHasDryToiletsAndAConcreteDormitoryForItsAir() {
        Production pr = new Production();
        assertEquals(12, pr.shelter());   // the 143rd: + the food store
        Production.Building d = of(pr, "Dormitories");
        assertEquals(3, d.tier, "the 129th: its dormitory concrete (III)");
        assertEquals(3, d.units, "three halls of 80 m2: the scrubbers' 57.7 at IFC's 4 m2");
        assertEquals(320, pr.bedArea(), 1e-9, "the 138th: the staff quarters count too (yes in the start)");
        Production.Building t = of(pr, "Dry toilets");
        assertEquals("Toilets", t.name);
        assertEquals(3, t.tier);
        assertEquals(60, t.kind().serves(3), 1e-9, "BABS: a dry toilet for 30 occupants, two of them");
        assertEquals(0, t.kind().waterPerPerson(3), 1e-9, "dry: no water from the filtration's 400 l");
        // the 137th ("just upgrade them"): an older save's Tier I dormitory is raised in place when it loads, its toilets added
        Production old = new Production();
        Production.Building was = old.build("Dormitories", 1, "Dormitories");
        old.build("Reactor", 4, "Reactor");
        assertEquals(10, old.upgradeShelter());   // the 143rd: + the food store
        assertEquals(0, new Production().upgradeShelter(), "no shelter placed yet: nothing added");
        assertEquals(3, was.tier);
        assertEquals(3, was.units);
        assertEquals(2, old.buildings.stream().filter(b -> b.kind.equals("Dormitories")).count(), "the hall raised, the staff quarters added");
    }

    @Test
    void latrinesServeTheirSeatsTheBestFirstTheRestCountAsWithout() {
        Production pr = new Production();
        pr.people = 60;
        assertEquals(1, pr.sanitation(), 1e-9, "no latrine: the household's spread as it was");
        pr.build("Dry toilets", 3, "Toilets");
        assertEquals(0.76, pr.sanitation(), 1e-9, "60 served at Wolf 2022's 0.76");
        pr.people = 120;
        assertEquals((60 * 0.76 + 60) / 120, pr.sanitation(), 1e-9, "the people beyond the seats count as without");
        pr.build("Latrine", 1, "Pit");                                                // a plain pit: one hole, 20 people at 0.90
        assertEquals((60 * 0.76 + 20 * 0.90 + 40) / 120, pr.sanitation(), 1e-9);
        Production.Building f = pr.build("Latrine", 3, "Flush");
        assertEquals((60 * 0.76 + 20 * 0.90 + 40) / 120, pr.sanitation(), 1e-9, "flush toilets serve nobody on a day without their water");
        f.chargedDay = pr.day;
        assertEquals((60 * 0.48 + 60 * 0.76) / 120, pr.sanitation(), 1e-9, "a sewer's 0.48 first, then the dry toilets, the pit unused");
        assertEquals(60, pr.served(f), 1e-9);
        f.condition = 37.5;                                                           // efficiency 0.75: nearer 1
        double flush = 1 - 0.52 * 0.75;
        assertEquals((60 * flush + 60 * 0.76) / 120, pr.sanitation(), 1e-9);
        f.condition = 0;
        assertEquals((60 * 0.76 + 20 * 0.90 + 40) / 120, pr.sanitation(), 1e-9, "a ruined latrine serves nobody");
        Production.Kind l = Production.KINDS.get("Latrine");
        // the 137th: "T1 seems better than T2. Please rework this": each tier serves no fewer and keeps the diseases down more
        for (int t = 1; t < 3; t++) {
            assertTrue(l.sanitation(t + 1) < l.sanitation(t), "Tier " + (t + 1) + " better than " + t);
            assertTrue(l.serves(t + 1) >= l.serves(t), "Tier " + (t + 1) + " serves no fewer");
        }
        assertEquals(20, l.serves(1), 1e-9, "a plain pit: one hole");
    }

    @Test
    void flushToiletsDrawTwentyLitresAPersonTheyServeTierIFirst() {
        Production pr = new Production();
        pr.people = 30;
        Production.Building f = pr.build("Latrine", 3, "Flush");
        Base base = new Base(null);
        base.addUnits("Water", 1, 1, 1000);
        assertTrue(pr.charge(f, base));
        assertEquals(1000 - 600, base.count("Water", 1, 0), "20 l x the 30 it serves");
        Production.Building pit = pr.build("Latrine", 1, "Pit");
        assertTrue(pr.charge(pit, base));
        assertEquals(400, base.count("Water", 1, 0), "a pit takes no water");
    }

    @Test
    void crowdedUnderThreePointFiveSquareMetresAPersonFourPointFiveInTheHeatingSeason() {
        int was = Travel.season;
        try {
            Production pr = new Production();
            pr.shelter();
            pr.people = 80;                                                           // 320 m2 (the 138th's staff quarters in it): 4 a person
            Travel.season = 2;
            assertFalse(pr.crowded());
            assertEquals(1, pr.household("Common cold"), 1e-9);
            Travel.season = 0;
            assertTrue(pr.crowded(), "4 m2 a person in winter: under 4.5");
            assertEquals(1.96, pr.household("Influenza"), 1e-9);
            assertEquals(1, pr.household("Measles"), 1e-9, "crowding counts for the colds and flu");
            pr.build("Dormitories", 3, "Hall").units = 1;                             // + 80 m2
            assertFalse(pr.crowded(), "400 m2 for 80: 5 a person");
            assertEquals(196, Production.KINDS.get("Villa").area(2), 1e-9);
        } finally {
            Travel.season = was;
        }
    }

    @Test
    void theBaseSetsTheHouseholdChanceAndSoapKeepsColdsDownLess() {
        int was = Travel.season;
        Production pr = new Production();
        pr.people = 60;
        pr.build("Dry toilets", 3, "Toilets");
        try {
            assertEquals(1, Diseases.household("Dysentery"), 1e-9, "no base known: as before");
            Diseases.home = pr;
            assertEquals(0.76, Diseases.household("Dysentery"), 1e-9);
            Travel.season = 0;
            assertEquals(1.96, Diseases.household("Common cold"), 1e-9, "no beds at all: crowded");
            String m = Diseases.expose(DiseasesTest.human(), "Common cold", 10, true, true, fixed(0.99));
            assertTrue(m.contains("soap × 0.83"), m);
            m = Diseases.expose(DiseasesTest.human(), "Dysentery", 10, true, true, fixed(0.99));
            assertTrue(m.contains("soap × 0.7"), m);
            // an hour beside the sick: dysentery's 4 % a day is 0.170 % an hour, x 0.76 at home 0.129 %
            Character sick = DiseasesTest.human(), c = DiseasesTest.human();
            Diseases.infect(sick, Diseases.find("Dysentery"), fixed(0.5));
            sick.diseases.get(0).incubation = 0;
            c.nearby = List.of(sick);
            double res = Diseases.resistance(c), at = 100 * (1 - Math.pow(1 - 0.04 * 0.76, 1.0 / 24)) * (1 - res),
                    away = 100 * (1 - Math.pow(1 - 0.04, 1.0 / 24)) * (1 - res);
            Diseases.nearby(c, fixed((at + away) / 2 / 100));
            assertTrue(c.diseases.isEmpty(), "at home the roll between the two misses");
            Diseases.home = null;
            Diseases.nearby(c, fixed((at + away) / 2 / 100));
            assertEquals(1, c.diseases.size(), "without the latrines it is caught");
        } finally {
            Diseases.home = null;
            Travel.season = was;
        }
    }

    @Test
    void eachLatrineAndBedIsBuiltByItsResearchCard() {
        for (String[] x : new String[][]{{"dig-a-pit-latrine", "Latrine", "1"}, {"build-a-vip-latrine", "Latrine", "2"},
                {"build-flush-toilets", "Latrine", "3"}, {"set-up-dry-toilets", "Dry toilets", "3"}, {"make-a-hide-tent", "Tent", "1"}, {"make-a-canvas-tent", "Tent", "2"},
                {"make-a-family-tent", "Tent", "3"}, {"build-a-log-hall", "Dormitories", "1"}, {"build-a-brick-barracks", "Dormitories", "2"},
                {"build-a-concrete-dormitory", "Dormitories", "3"}, {"build-a-brick-villa", "Villa", "2"}, {"build-a-modern-house", "Villa", "3"}}) {
            Production.Recipe r = Production.RECIPES.get(x[0]);
            assertNotNull(r, x[0]);
            assertEquals("research", r.known, x[0] + ": the 124th, all needs researches");
            assertEquals(x[1], r.builds.kind, x[0]);
            assertEquals(Integer.parseInt(x[2]), r.builds.tier, x[0]);
            assertTrue(Research.CARDS.values().stream().anyMatch(c -> c.recipes.contains(x[0])), x[0] + " has a card");
        }
    }
}
