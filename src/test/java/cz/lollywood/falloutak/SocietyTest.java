package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * THE SOCIETY, STAGE 2 (`06b-SOCIETY` §2-§3): every group's mood and loyalty as sums of dated lines, the bar's daily caps, the bands,
 * the effects on work (the mood's factor × the dues), the base's live thoughts, the spreading, a death, the weekly breaks.
 */
class SocietyTest {
    private static Population.Group group(String name) {
        Population.Group g = new Population.Group();
        g.name = name;
        g.heads = 10;
        return g;
    }

    /** A Random whose rolls are always this. */
    private static Random always(double roll) {
        return new Random() { @Override public double nextDouble() { return roll; } };
    }

    @Test
    void linesAreLiveOrDatedAndOneAKey() {
        List<Society.Line> l = new ArrayList<>();
        Society.live(l, "food", "fine meals", 5);
        Society.live(l, "food", "poor meals", -4);
        assertEquals(-4, Society.sum(l, 0), 1e-9, "a live line by its key is replaced");
        Society.add(l, "gift", "a gift", 10, 30, 0);
        Society.add(l, "gift", "a bigger gift", 15, 30, 0);
        assertEquals(11, Society.sum(l, 0), 1e-9, "a dated line of the same key replaces, never stacks");
        Society.add(l, "", "a death in the base", -3, 6, 0);
        Society.add(l, "", "a death in the base", -3, 6, 0);
        assertEquals(5, Society.sum(l, 0), 1e-9, "the keyless lines add up (two deaths)");
        assertEquals(-4 + 15, Society.sum(l, 7 * 24), 1e-9, "the deaths' 6 days ended");
        Society.expire(l, 31 * 24);
        assertEquals(1, l.size(), "only the live line stays");
        Society.live(l, "food", "", 0);
        assertTrue(l.isEmpty(), "a live line at 0 goes");
    }

    @Test
    void theBarClimbsTwelveAndFallsEightADay() {
        assertEquals(62, Society.step(50, 90, 1), 1e-9);
        assertEquals(42, Society.step(50, 10, 1), 1e-9);
        assertEquals(55, Society.step(50, 55, 1), 1e-9, "never past the target");
        assertEquals(26, Society.step(50, 0, 3), 1e-9);
    }

    @Test
    void moodMovesWorkAsTheRecordAndStellaris() {
        assertEquals(1.00, Society.output(50), 1e-9);
        assertEquals(1.12, Society.output(80), 1e-9, "the record's +12 % (the lab), +13 % (BT)");
        assertEquals(1.20, Society.output(100), 1e-9);
        assertEquals(0.70, Society.output(20), 1e-9, "The Last Autumn's −30 % at the bottom");
        assertEquals(0.50, Society.output(0), 1e-9);
    }

    @Test
    void loyaltyIsItsLinesAndHalfItsMoodOnTheReputationsBands() {
        Population.Group g = group("Diggers");
        g.mood = 30;
        Society.add(g.loyaltyLines, "promise", "a promise kept", 10, 60, 0);
        assertEquals(10 - 10, Society.loyalty(g, 0), 1e-9, "(30 − 50) ÷ 2 = −10");
        assertEquals("restive", Society.band(0));
        assertEquals("loyal", Society.band(50));
        assertEquals("content", Society.band(20));
        assertEquals("disloyal", Society.band(-20));
        assertEquals("hostile", Society.band(-50));
        assertEquals(1.0, Society.dues(20), 1e-9);
        assertEquals(0.5, Society.dues(0), 1e-9);
        assertEquals(0.5, Society.dues(-19), 1e-9);
        assertEquals(0.0, Society.dues(-20), 1e-9);
        Society.add(g.loyaltyLines, "force", "its speaker arrested", -200, 365, 0);
        assertEquals(-100, Society.loyalty(g, 0), 1e-9, "never past −100");
    }

    @Test
    void aGroupsPaceIsItsMoodTimesItsDuesAndNothingInABreak() {
        Population.Group g = group("Diggers");
        g.mood = 80;
        Society.add(g.loyaltyLines, "seat", "an office held", 15, 365, 0);   // 15 + 15 = 30: content, full dues
        assertEquals(1.12, Society.pace(g, 0), 1e-9);
        g.mood = 20;                                                         // 15 − 15 = 0: restive, half dues
        assertEquals(0.70 * 0.5, Society.pace(g, 0), 1e-9);
        g.idleUntil = 24;
        assertEquals(0, Society.pace(g, 10), 1e-9, "in a break: no work");
        assertEquals(1.0, Society.pace(null, 0), 1e-9, "no group: a PC's pace");
    }

    @Test
    void theShelterOnItsThirdDay() {
        // Food III, the staff quarters' Tier II beds, cramped, below ground, washed, no recreation, the 12 rooms
        Population.Group g = group("Diggers");
        Society.liveMood(g, new Society.State(3, 0, 2, 0.8, true, false, 0, 0, 3, 12));
        double expect = 50 + 5 - 3 - 5 - 7 + 3 - 10 + 10 + 30;
        assertEquals(expect, Society.target(g, 0), 1e-9);
        // the store runs short and dark: hungry, starving, darkness
        Society.liveMood(g, new Society.State(2, 0.6, 2, 0.8, true, true, 5, 0, 20, 12));
        assertEquals(50 - 4 - 12 - 3 - 5 - 7 - 5 - 3 - 10 + 0 + 30, Society.target(g, 0), 1e-9);
        assertEquals(30, Society.expectations(12));
        assertEquals(0, Society.expectations(100));
    }

    @Test
    void despairAndCheerSpread() {
        Population.Group a = group("A"), b = group("B"), c = group("C");
        b.mood = 20;
        c.mood = 70;
        Society.spread(a, List.of(a, b, c));
        assertEquals(-3 + 4, Society.sum(a.moodLines, 0), 1e-9, "Barsade's −0.26 / +0.41 of 9 points");
        Society.spread(b, List.of(a, b));
        assertEquals(0, Society.sum(b.moodLines, 0), 1e-9, "its own despair does not spread to itself");
    }

    @Test
    void aDeathWeighsOnItsGroupAndTheBase() {
        Population pop = new Population();
        pop.groupOrNew("Diggers").heads = 10;
        pop.groupOrNew("Cooks").heads = 5;
        pop.groupOrNew("Raiders").faction = "the Pond raiders";
        Society.death(pop, "Diggers", 0);
        assertEquals(-10, Society.sum(pop.group("Diggers").moodLines, 0), 1e-9);
        assertEquals(-3, Society.sum(pop.group("Cooks").moodLines, 0), 1e-9);
        assertTrue(pop.group("Raiders").moodLines.isEmpty(), "another faction does not mourn");
        assertEquals(0, Society.sum(pop.group("Cooks").moodLines, 7 * 24), 1e-9, "6 days");
    }

    @Test
    void theWeekRollsBreaksAndCatharsis() {
        Population.Group g = group("Diggers");
        g.mood = 4;
        Society.live(g.moodLines, "x", "despair", -46);             // the target stays 4
        List<String> m = Society.day(g, 0, true, always(0.99));
        assertTrue(m.get(0).contains("gave up"), m.toString());
        assertEquals(7 * 24, g.idleUntil, 1e-9, "a week idle");
        assertTrue(Society.day(g, 24, true, always(0)).isEmpty(), "no new roll in a break");
        Society.day(g, 7 * 24, false, always(0.99));
        assertEquals(40 - 46, Society.sum(g.moodLines, 7 * 24), 1e-9, "after it: catharsis +40 for 3 days");
        Population.Group h = group("Cooks");
        h.mood = 30;
        Society.live(h.moodLines, "x", "gloom", -20);
        assertTrue(Society.day(h, 0, true, always(0.99)).isEmpty(), "a minor break is a third a week");
        assertTrue(Society.day(h, 168, true, always(0.1)).get(0).contains("sulks"));
        Population.Group i = group("Glad");
        i.mood = 90;
        Society.live(i.moodLines, "x", "joy", 40);
        assertTrue(Society.day(i, 0, true, always(0.1)).get(0).contains("inspired"), "at 90: 40 % a week");
        assertTrue(Society.day(i, 168, true, always(0.5)).isEmpty());
    }

    // ------------------------------------------------------------------ stage 3
    @Test
    void aShiftsDayFollowsPencavel() {
        assertEquals(8 / 24.0, Production.dayWork(8), 1e-9, "in full to 8 h");
        assertEquals(9 / 24.0, Production.dayWork(10), 1e-9, "half for the 9th and 10th");
        assertEquals(9.25 / 24.0, Production.dayWork(12), 1e-9, "flat to 12: 70 h a week no better than ~56 (Pencavel)");
        assertEquals(8.25 / 24.0, Production.dayWork(14), 1e-9, "less past 12");
        assertEquals(1, Production.dayWork(24), 1e-9, "no shift: the whole slot as before");
        assertEquals(1 / 3.0, Production.presence(8), 1e-9, "three 8-hour heads fill a slot");
    }

    @Test
    void threeShiftsOfHeadsFillASlotAndWorkAsOneWholeDay() {
        // a Tier II workshop's recast run (4 h at x2 = 2 h): one worker of no shift, or three of 8 hours, or one of 8 hours
        double[] metal = new double[3];
        int[][] crews = {{1, 24}, {3, 8}, {1, 8}};
        for (int k = 0; k < 3; k++) {
            Production pr = new Production();
            pr.shelter();
            Production.Building ws = pr.buildings.stream().filter(b -> b.kind.equals("Workshop")).findFirst().orElseThrow();
            Base base = new Base(null);
            base.addUnits("Metal", 1, 1, 60);
            base.addUnits("Fuel", 2, 1, 40);
            base.addUnits("Gear and tools", 2, 1, 1);
            ws.upkeepWeek = 0;
            ws.upkeepDone = ws.upkeepNeed() + 1;
            final int hours = crews[k][1];
            List<Production.Worker> ws_ = new ArrayList<>();
            for (int i = 0; i < crews[k][0]; i++) ws_.add(ProductionTest.worker("H" + i, "Crafting", 60));
            ProductionTest.Crew crew = new ProductionTest.Crew(ws_.toArray(new Production.Worker[0])) {
                @Override public double hours(String id) { return hours; }
            };
            pr.start(ws, ProductionTest.recipe("recast-scrap"), 20, 1, crew);
            if (crews[k][0] > 1) assertEquals(3, ws.crew.size(), "three 8-hour heads in one slot");
            pr.advance(6, 0, base, crew, 0);
            metal[k] = base.count("Metal", 2, 1);
        }
        assertEquals(metal[0], metal[1], 1e-9, "three shifts of 8 hours = a slot's whole day");
        assertEquals(metal[0] / 3, metal[2], 2.01, "one 8-hour head: a third of it");
    }

    @Test
    void cloutIsHeadsTimesTheRootOfLevelArmsAndSeats() {
        Population pop = new Population();
        pop.groupOrNew("Guards").heads = 10;
        pop.groupOrNew("Cooks").heads = 10;
        var c = Society.clout(pop, g -> g.name.equals("Guards"), java.util.Map.of());
        assertEquals(2 / 3.0, c.get("Guards"), 1e-9, "armed: × 2");
        var s = Society.clout(pop, g -> false, java.util.Map.of("Cooks", 2));
        assertEquals((1 + 0.1 * 2) / (2 + 0.2), s.get("Cooks"), 1e-9, "+5 % of the faction a seat");
        pop.group("Cooks").xp = 10 * Rules.xpForLevel(4);                       // level 4: √4 = 2
        var l = Society.clout(pop, g -> false, java.util.Map.of());
        assertEquals(2 / 3.0, l.get("Cooks"), 1e-6, "√level (RULED 211)");
    }

    @Test
    void thePoliticsLines() {
        Population pop = new Population();
        Population.Group g = group("Diggers");
        pop.groups.add(g);
        pop.leader = "Ota";
        Society.politics(pop, g, 60, 0.3, false, "hours", false);
        double appointed = -10, leader = 6, noSeat = -40, eightHours = 10;
        assertEquals(appointed + leader + noSeat + eightHours, Society.sum(g.loyaltyLines, 0), 1e-9);
        pop.government = "assembly";
        pop.laws.put("pay", "common store");
        pop.shifts.put("Diggers", 12);
        Society.politics(pop, g, 60, 0.1, true, "hours", false);
        assertEquals(10 + 6 + 15 - 10 - 10, Society.sum(g.loyaltyLines, 0), 1e-9, "assembly, seated, the common store and 12 h against hours");
        assertEquals(-6, Society.sum(g.moodLines, 0), 1e-9, "a 12-hour day: −3 a 2 hours past 8");
        assertEquals(0.9, g.lawPace, 1e-9, "the common store: −10 % (Plymouth)");
        pop.laws.put("food", "fighters first");
        Society.politics(pop, g, 60, 0.1, true, "hours", true);
        assertEquals(10 + 6 + 15 - 10 - 10 - 10, Society.sum(g.loyaltyLines, 0), 1e-9, "fed last when short: −10");
        pop.laws.put("rations", "hunger");
        assertEquals(0.5, Society.rations(pop), 1e-9);
        Society.politics(pop, g, 60, 0.1, true, "families", false);
        assertEquals(-12 - 6, Society.sum(g.moodLines, 0), 1e-9, "hunger rations −12 beside the 12-hour day");
    }

    @Test
    void aHalfPacedCrewWorksHalfAsFast() {
        // the society on production: the same Tier II workshop's recast run, at pace 1 and 0.5
        double[] metal = new double[2];
        double[] paces = {1, 0.5};
        for (int k = 0; k < 2; k++) {
            Production pr = new Production();
            pr.shelter();
            Production.Building ws = pr.buildings.stream().filter(b -> b.kind.equals("Workshop")).findFirst().orElseThrow();
            Base base = new Base(null);
            base.addUnits("Metal", 1, 1, 6);
            base.addUnits("Fuel", 2, 1, 4);
            base.addUnits("Gear and tools", 2, 1, 1);
            ws.upkeepWeek = 0;
            ws.upkeepDone = ws.upkeepNeed() + 1;                                        // no upkeep due
            final double pace = paces[k];
            ProductionTest.Crew crew = new ProductionTest.Crew(ProductionTest.worker("Honza", "Crafting", 60)) {
                @Override public double pace(String id) { return pace; }
            };
            pr.start(ws, ProductionTest.recipe("recast-scrap"), 2, 1, crew);
            pr.advance(2, 0, base, crew, 0);                                           // 2 h: one run at x2, or half of it
            metal[k] = base.count("Metal", 2, 1);
        }
        assertEquals(2, metal[0], 1e-9);
        assertEquals(0, metal[1], 1e-9, "at half pace the run is half done");
    }
}
