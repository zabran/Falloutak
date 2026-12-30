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
        double expect = 50 + 5 - 3 - 5 - 7 + 3 + 10 + 30;   // the recreation line is the day's now (ShiftsTest)
        assertEquals(expect, Society.target(g, 0), 1e-9);
        // the store runs short and dark: hungry, starving, darkness
        Society.liveMood(g, new Society.State(2, 0.6, 2, 0.8, true, true, 5, 0, 20, 12));
        assertEquals(50 - 4 - 12 - 3 - 5 - 7 - 5 - 3 + 0 + 30, Society.target(g, 0), 1e-9);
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
        assertEquals(0, Society.sum(g.moodLines, 0), 1e-9, "no shift line: the day's leisure and sleep carry a 12-hour day (the 182nd)");
        assertEquals(0.9, g.lawPace, 1e-9, "the common store: −10 % (Plymouth)");
        pop.laws.put("food", "fighters first");
        Society.politics(pop, g, 60, 0.1, true, "hours", true);
        assertEquals(10 + 6 + 15 - 10 - 10 - 10, Society.sum(g.loyaltyLines, 0), 1e-9, "fed last when short: −10");
        pop.laws.put("rations", "hunger");
        assertEquals(0.5, Society.rations(pop), 1e-9);
        Society.politics(pop, g, 60, 0.1, true, "families", false);
        assertEquals(-12, Society.sum(g.moodLines, 0), 1e-9, "hunger rations −12");
    }

    // ------------------------------------------------------------------ stage 4: the ladder
    private static Population faction(String... names) {
        Population pop = new Population();
        for (String n : names) pop.groupOrNew(n).heads = 10;
        return pop;
    }

    private static void loyalty(Population.Group g, double v) { Society.live(g.loyaltyLines, "test", "test", v); g.mood = Society.BASE; }

    @Test
    void theRestiveDemandTheDisloyalStrikeTheHostilePlot() {
        Population pop = faction("Cooks", "Workers", "Guards");
        loyalty(pop.group("Cooks"), 0);
        loyalty(pop.group("Workers"), -30);
        loyalty(pop.group("Guards"), -60);
        java.util.Map<String, Double> clout = java.util.Map.of("Cooks", 0.2, "Workers", 0.3, "Guards", 0.5);
        List<String> m = Society.ladder(pop, pop.groups, clout, g -> g.name.equals("Cooks") ? "food" : "hours", g -> g.name.equals("Guards"), 0, always(0.1));
        assertEquals("better food", pop.group("Cooks").demand);
        assertEquals(7 * 24, pop.group("Cooks").demandUntil, 1e-9);
        assertTrue(pop.group("Workers").striking);
        assertEquals(0, Society.pace(pop.group("Workers"), 0), 1e-9, "a strike: no work");
        assertFalse(pop.group("Guards").plot.isEmpty());
        Society.Plot p = Society.plotOf(pop, pop.group("Guards"));
        assertEquals("leader", p.goal, "the armed plot for a new leader");
        assertTrue(p.groups.contains("Workers"), "the disloyal join half the weeks (rolled 0.1)");
        assertEquals(28 * 24, p.countdown, 1e-9, "80 % of the clout: past a third, 4 weeks");
        assertTrue(m.stream().anyMatch(s -> s.contains("ultimatum in 4 weeks")), m.toString());
    }

    @Test
    void aFallOfThirtyInAWeekJumpsToAPlotOfAWeek() {
        Population pop = faction("Workers", "Cooks");
        Population.Group w = pop.group("Workers");
        w.lastLoyalty = 25;
        loyalty(w, -10);                                                          // −35 in a week, still restive
        loyalty(pop.group("Cooks"), 30);
        Society.ladder(pop, pop.groups, java.util.Map.of("Workers", 0.5, "Cooks", 0.5), g -> "hours", g -> false, 0, always(0.9));
        Society.Plot p = Society.plotOf(pop, w);
        assertNotNull(p, "the jump (164th)");
        assertEquals(7 * 24, p.countdown, 1e-9, "a week");
    }

    @Test
    void aDemandIgnoredAndAStrikeBrokenByItself() {
        Population pop = faction("Cooks");
        Population.Group g = pop.group("Cooks");
        g.demand = "better food";
        g.demandUntil = 24;
        g.striking = true;
        Society.ladderDay(pop, g, 24, always(0.05));
        assertEquals("", g.demand);
        assertFalse(g.striking, "8 % a day (rolled 0.05)");
        assertEquals(-20, Society.sum(g.loyaltyLines, 24), 1e-9, "ignored −10, the strike gave nothing −10");
    }

    @Test
    void theLeadersAnswers() {
        Population pop = faction("Cooks", "Guards");
        Population.Group g = pop.group("Cooks");
        g.demand = "better food";
        Society.grant(g, 0);
        assertEquals(10, Society.sum(g.loyaltyLines, 0), 1e-9);
        g.demand = "x";
        Society.promise(g, 0);
        Society.keep(g, 0.1, false, 0);
        assertEquals(10 - 20, Society.sum(g.loyaltyLines, 0), 1e-9, "a promise broken −20");
        Society.keep(g, 0.3, false, 0);
        assertEquals(10 - 30, Society.sum(g.loyaltyLines, 0), 1e-9, "a powerful group's −30");
        g.demand = "x";
        Society.talkDown(g, 200, 0, always(0.99));
        assertEquals("", g.demand, "Rhetorics 200 against 50 + |loyalty|: sure");
        g.striking = true;
        loyalty(pop.group("Guards"), 10);
        assertNotNull(Society.breakStrike(pop, g, pop.group("Guards"), 0), "guards below +20 will not");
        loyalty(pop.group("Guards"), 40);
        assertNull(Society.breakStrike(pop, g, pop.group("Guards"), 0));
        assertFalse(g.striking);
        assertEquals(-10, Society.sum(pop.group("Guards").loyaltyLines, 0) - 40, 1e-9, "every group −10 for the force");
        pop.government = "strongman";
        Society.force(pop, g, "x", 0);
        assertEquals(-10 - 5, Society.sum(pop.group("Guards").loyaltyLines, 0) - 40, 1e-9, "a strongman's force −5");
    }

    @Test
    void theUltimatumAndTheCoup() {
        Population pop = faction("Guards", "Cooks");
        pop.leader = "Old";
        Society.Plot p = Society.plotFor(pop, "leader");
        p.groups.add("Guards");
        pop.group("Guards").plot = p.id;
        p.countdown = 24;
        assertTrue(Society.ultimatums(pop, 24).get(0).contains("ULTIMATUM"));
        assertEquals(4 * 24, p.ultimatum, 1e-9, "3 days to answer");
        loyalty(pop.group("Cooks"), 30);
        int[] fell = {0};
        java.util.Map<String, Double> clout = java.util.Map.of("Guards", 0.75, "Cooks", 0.25);
        List<String> m = Society.coup(pop, p, clout, "Ota", "strongman", 24, always(0.5), (gr, n) -> fell[0] += n);
        assertTrue(m.get(0).contains("75 % to win") && m.get(0).contains("WIN"), m.toString());
        assertEquals("Ota", pop.leader);
        assertEquals(2, fell[0], "a tenth of each side's heads");
        assertTrue(pop.plots.isEmpty());
        Society.Plot q = Society.plotFor(pop, "government");
        q.groups.add("Cooks");
        pop.group("Cooks").plot = q.id;
        loyalty(pop.group("Guards"), 40);
        Society.coup(pop, q, java.util.Map.of("Guards", 0.75, "Cooks", 0.25), "", "assembly", 24, always(0.5), (gr, n) -> { });
        assertEquals("appointed", pop.government, "25 % to win, rolled 0.5: crushed");
        assertTrue(Society.sum(pop.group("Cooks").loyaltyLines, 24) < 30 - 19, "crushed: force on it");
    }

    @Test
    void ourLeaderGoneByACoupOrAStrongmanSteppingDownSoftensHisPassingLines() {   // the 180th
        Diplomacy.st = new Diplomacy.State();
        Population pop = faction("Guards", "Cooks");
        pop.leader = "Old";
        Society.force(pop, pop.group("Cooks"), "a strike broken", 0);   // −20 a year on the cooks, −10 on everyone
        Society.live(pop.group("Cooks").loyaltyLines, "test", "test", 10);
        Diplomacy.st.danger.put(Diplomacy.dk(Diplomacy.US, "community:villages"), 20.0);
        Society.Plot p = Society.plotFor(pop, "leader");
        p.groups.add("Guards");
        List<String> m = Society.coup(pop, p, java.util.Map.of("Guards", 1.0), "Ota", "council", 24, always(0.1), (gr, n) -> { });
        assertTrue(String.join(" ", m).contains("keep 75 %"), m.toString());
        assertEquals(10 - 30 * 0.75 - 5, Society.sum(pop.group("Cooks").loyaltyLines, 24), 1e-9, "the force softened; the leader gave way −5 new");
        assertEquals(15, Diplomacy.st.danger.get(Diplomacy.dk(Diplomacy.US, "community:villages")), 1e-9, "the danger others see in us");
        pop.government = "strongman";
        Society.Plot q = Society.plotFor(pop, "leader");
        q.groups.add("Cooks");
        double before = Society.sum(pop.group("Guards").loyaltyLines, 24);
        Society.accept(pop, q, "Krutor", "", 24);
        assertEquals(before * 0.75 - 5, Society.sum(pop.group("Guards").loyaltyLines, 24), 1e-9,
                "a strongman stepping down: all its passing lines soften (the last plot's +20 too); 'the leader gave way' new");
    }

    // ------------------------------------------------------------------ stage 4b: schemes (06b §8)
    /** A scheme put straight on the list (start's checks tested apart). */
    private static Society.Scheme scheme(Population pop, String kind, String schemer, String side, String target) {
        Society.Scheme s = new Society.Scheme();
        s.kind = kind; s.schemer = schemer; s.side = side; s.target = target; s.placed = true;
        pop.schemes.add(s);
        return s;
    }

    @Test
    void aSchemesWeeklyOddsAreCk3sAndCivs() {
        assertEquals(0.20, Society.success(50, 2, 50), 1e-9, "5 % + 2 agents' 20 % − 5 %");
        assertEquals(0.40, Society.success(400, 1, 0), 1e-9, "the schemer's own part at most 30 %");
        assertEquals(0.90, Society.success(100, 20, 0), 1e-9, "never past 90 %, the agents uncapped (165th)");
        assertEquals(0, Society.success(0, 0, 100), 1e-9);
        assertEquals(0.05 + 0.02 + 0.025, Society.discovery(50, 2, 100), 1e-9, "its own roll: 5 % + 1 % an agent + (100 − 50) ÷ 20 %");
        assertEquals(0, Society.discovery(300, 0, 0), 1e-9, "a master unseen");
    }

    @Test
    void itsAgentsAreTheWillingAndAnotherFactionNeedsOnePlacedInside() {
        Population pop = faction("Workers", "Guards");
        loyalty(pop.group("Workers"), -30);
        loyalty(pop.group("Guards"), 30);
        Society.Scheme s = new Society.Scheme();
        s.kind = "incite"; s.schemer = "Ota"; s.target = "Guards"; s.agents = 11;
        assertTrue(Society.start(pop, s, 0).startsWith("only 10 willing"), "against our own rule: the disloyal Workers' 10");
        s.agents = 10;
        assertNull(Society.start(pop, s, 0));
        assertEquals("scheme1-incite", s.id);
        Society.Scheme w = new Society.Scheme();
        w.kind = "sway"; w.target = "Workers";
        assertEquals(10, Society.willing(pop, w, 0), "for the leader's rule: the loyal Guards");
        Society.Scheme f = new Society.Scheme();
        f.kind = "sabotage"; f.schemer = "Ota"; f.target = "the mill"; f.against = "Raiders"; f.agents = 2;
        assertTrue(Society.start(pop, f, 0).contains("placed inside"));
        f.placed = true;
        assertNull(Society.start(pop, f, 0));
        Society.Scheme r = new Society.Scheme();
        r.kind = "incite"; r.schemer = "Krutor"; r.side = "Raiders"; r.target = "Guards"; r.agents = 99;
        assertTrue(Society.start(pop, r, 0).contains("placed inside"), "their scheme against us needs a man inside us");
        r.placed = true;
        assertNull(Society.start(pop, r, 0), "their own agents: the GM's count");
        Society.Scheme b = new Society.Scheme();
        b.kind = "back"; b.schemer = "Ota"; b.target = "plot9";
        assertEquals("no such plot", Society.start(pop, b, 0));
        assertEquals(3, pop.schemes.size());
    }

    @Test
    void theWeeksTwoRollsAndAFoundSchemeStaysFound() {
        Population pop = faction("Workers");
        Society.Scheme s = scheme(pop, "sway", "Ota", "", "Workers");
        List<Society.Roll> r = Society.roll(pop, always(0.07), n -> 200, 100);   // 20 % − 10 % = 10 %; found 5 % + (100 − 200) ÷ 20 % = 0
        assertEquals(0.10, r.get(0).chance(), 1e-9);
        assertTrue(r.get(0).done() && !r.get(0).found());
        pop.schemes.clear();
        Society.Scheme t = scheme(pop, "incite", "Nobody", "", "Workers");
        t.skill = 0;
        t.defence = 300;
        r = Society.roll(pop, always(0.1), n -> 999, 0);
        assertEquals(0.20, r.get(0).findChance(), 1e-9, "5 % + 300 ÷ 20 %; its own skill, the GM's defence");
        assertTrue(!r.get(0).done() && r.get(0).found() && t.discovered);
        r = Society.roll(pop, always(0.1), n -> 999, 0);
        assertFalse(r.get(0).found(), "found once: no news again");
        assertTrue(t.discovered);
    }

    @Test
    void inciteSwayAndAForeignSwayOnTheirStanding() {
        Population pop = faction("Workers", "Guards");
        Society.Scheme i = scheme(pop, "incite", "Ota", "", "Workers");
        assertTrue(Society.succeed(pop, i, 100, 0).get(0).contains("incited"));
        assertEquals(-20, Society.sum(pop.group("Workers").loyaltyLines, 0), 1e-9);
        assertEquals(0, Society.sum(pop.group("Workers").loyaltyLines, 91 * 24), 1e-9, "3 months");
        assertFalse(pop.schemes.contains(i), "done: off the list");
        Society.Scheme f = scheme(pop, "sway", "Krutor", "Raiders", "Guards");
        Society.succeed(pop, f, 100, 0);
        assertEquals(20, Society.sum(pop.group("Guards").toward.get("Raiders"), 0), 1e-9, "their standing with the Raiders");
        assertEquals(0, Society.sum(pop.group("Guards").loyaltyLines, 0), 1e-9, "not their loyalty");
        Society.Scheme o = scheme(pop, "sway", "Ota", "", "Guards");
        Society.succeed(pop, o, 100, 0);
        assertEquals(20, Society.sum(pop.group("Guards").loyaltyLines, 0), 1e-9, "ours: their loyalty");
    }

    @Test
    void aBackersFightersCountInThePlotsClout() {
        Population pop = faction("Guards", "Cooks");
        loyalty(pop.group("Guards"), 40);
        Society.Plot p = Society.plotFor(pop, "leader");
        p.groups.add("Cooks");
        Society.Scheme b = scheme(pop, "back", "Krutor", "Raiders", p.id);
        b.fighters = 10;
        java.util.Map<String, Double> clout = java.util.Map.of("Guards", 0.75, "Cooks", 0.25);
        assertEquals(0.25, Society.clout(p, clout), 1e-9);
        Society.succeed(pop, b, 20, 0);   // their 10 armed (20) against our power of 20: half as much again
        assertEquals(0.25 + 0.5, Society.clout(p, clout), 1e-9);
        assertEquals("Raiders", p.backer);
        List<String> m = Society.coup(pop, p, clout, "Krutor", "strongman", 0, always(0.4), (g, n) -> { });
        assertTrue(m.get(0).contains("backed by Raiders") && m.get(0).contains("50 % to win") && m.get(0).contains("WIN"), m.toString());
    }

    @Test
    void uncoverFindsTheSchemesAgainstItsSide() {
        Population pop = faction("Guards");
        Society.Scheme theirs = scheme(pop, "incite", "Krutor", "Raiders", "Guards");
        Society.Scheme ours = scheme(pop, "sabotage", "Ota", "", "the mill");
        ours.against = "Raiders";
        List<String> m = Society.succeed(pop, scheme(pop, "uncover", "Ota", "", ""), 10, 0);
        assertTrue(theirs.discovered && !ours.discovered, "only those against us");
        assertTrue(m.get(0).contains("UNCOVERED") && m.get(0).contains("Krutor"), m.toString());
        Society.succeed(pop, scheme(pop, "uncover", "Krutor", "Raiders", ""), 10, 0);
        assertTrue(ours.discovered, "theirs finds ours against them");
    }

    @Test
    void aFoundSchemerArrestedEndsItWithForce() {
        Population pop = faction("Workers", "Cooks");
        Society.Scheme s = scheme(pop, "murder", "Jirka", "", "Old");
        s.discovered = true;
        assertTrue(Society.arrestSchemer(pop, s, "Workers", 0).get(0).contains("arrested"));
        assertTrue(pop.schemes.isEmpty());
        assertEquals(-30, Society.sum(pop.group("Workers").loyaltyLines, 0), 1e-9, "force: −20 on his group, −10 on every group");
        assertEquals(-10, Society.sum(pop.group("Cooks").loyaltyLines, 0), 1e-9);
    }

    @Test
    void aMurderedLeadersSuccessorByTheGovernment() {
        Population pop = faction("Guards", "Cooks");
        pop.leader = "Old";
        pop.offices.put("Guard Captain", "Ota");
        pop.offices.put("Speaker", "Old");
        pop.government = "strongman";
        assertEquals("Krutor", Society.successor(pop, "Krutor"), "a strongman's: the strongest group's man");
        pop.government = "command";
        assertEquals("Ota", Society.successor(pop, "Krutor"), "the next in rank");
        pop.government = "assembly";
        assertEquals("", Society.successor(pop, "Krutor"));
        assertTrue(Society.leaderDied(pop, "", 0).get(0).contains("an election"));
        assertFalse(pop.offices.containsValue("Old"), "his offices fall vacant");
        pop.government = "monarchy";
        pop.leader = "Karel";
        Society.leaderDied(pop, "Václav", 0);
        assertEquals("Václav", pop.leader);
        assertEquals(-10, Society.sum(pop.group("Cooks").loyaltyLines, 0), 1e-9, "a monarchy's every succession −10");
    }

    @Test
    void anyFactionsLeaderIsSucceededByItsRule() {   // the 170th: the other factions resolve themselves
        Population pop = faction("Guards", "Cooks", "Priests");
        pop.group("Guards").heads = 20;   // the strongest and the largest
        java.util.Map<String, String> grp = java.util.Map.of("Ota", "Guards", "Ivo", "Guards", "Eva", "Cooks", "Jan", "Priests");
        java.util.Map<String, Double> lead = java.util.Map.of("Ota", 40.0, "Ivo", 60.0, "Eva", 80.0, "Jan", 20.0);
        List<String> people = List.of("Ota", "Ivo", "Eva", "Jan");
        java.util.Map<String, Double> clout = java.util.Map.of("Guards", 0.6, "Cooks", 0.25, "Priests", 0.15);
        java.util.function.ToDoubleBiFunction<String, String> skill = (n, k) -> k.equals("Leadership") ? lead.get(n)
                : k.equals("Rhetorics") ? (n.equals("Jan") ? 90 : 10) : k.equals("Economy") ? (n.equals("Ota") ? 70 : 10) : 0;
        java.util.function.Function<Population, String> auto = q -> Society.autoSuccessor(q, people, clout, "Guards", skill, grp::get, g -> g.equals("Guards"));
        pop.government = "strongman";
        assertEquals("Ivo", auto.apply(pop), "the strongest group's best");
        pop.government = "assembly";
        assertEquals("Ivo", auto.apply(pop), "the largest group's best");
        pop.government = "chiefdom";
        assertEquals("Eva", auto.apply(pop), "the best of ANOTHER group than the old chief's");
        pop.government = "monarchy";
        assertEquals("Ivo", auto.apply(pop), "the heir: his own group's best");
        pop.government = "theocracy";
        assertEquals("Jan", auto.apply(pop), "no Bishop: the best Rhetorics");
        pop.offices.put("Bishop", "Eva");
        assertEquals("Eva", auto.apply(pop));
        pop.offices.put("Guard Captain", "Ota");
        pop.government = "council";
        assertEquals("Ota", auto.apply(pop), "the strongest seated group's best holder");
        pop.government = "command";
        assertEquals("Ota", auto.apply(pop), "the next in rank");
        pop.offices.clear();
        assertEquals("Ivo", auto.apply(pop), "no Guard Captain: the strongest armed group's best");
        pop.government = "company";
        assertEquals("Ota", auto.apply(pop), "the strongest group's best Economy");
        pop.government = "appointed";
        assertEquals("Eva", auto.apply(pop), "nobody in office: anyone rather than nobody, the best Leadership");
        pop.government = "households";
        assertEquals("", auto.apply(pop));
        pop.government = "assembly";
        pop.leader = "Old";
        assertTrue(Society.leaderDied(pop, "", 0, "Ivo").get(0).contains("the rule would pick Ivo"), "ours: the GM names him, the rule suggests");
    }

    @Test
    void aBackersFightersWeighByTheirLevel() {   // the 170th: "why lvl 1?"
        Population pop = faction("Cooks");
        Society.Plot p = Society.plotFor(pop, "leader");
        p.groups.add("Cooks");
        Society.Scheme b = scheme(pop, "back", "Krutor", "Raiders", p.id);
        b.fighters = 10;
        b.level = 4;
        Society.succeed(pop, b, 40, 0);
        assertEquals(0.5, p.backing, 1e-9, "10 armed × √4 = 40 against our 40");
    }

    @Test
    void theCoupsBattleDecidesItWhenPlayersCanBeThere() {   // the 168th
        Population pop = faction("Guards", "Cooks");
        pop.leader = "Old";
        loyalty(pop.group("Guards"), 40);
        Society.Plot p = Society.plotFor(pop, "leader");
        p.groups.add("Cooks");
        p.coupPending = true;
        java.util.Map<String, Double> clout = java.util.Map.of("Guards", 0.75, "Cooks", 0.25);
        List<String> m = Society.coup(pop, p, clout, "Ota", "strongman", 0, always(0.99), (g, n) -> { }, true);
        assertTrue(m.get(0).contains("the battle") && m.get(0).contains("WIN"), "a 25 % plot wins its battle (the roll would lose): " + m);
        assertEquals("Ota", pop.leader);
        assertFalse(p.coupPending);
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

    /** The 253rd (Marek 12-30): *"lets add the restriction, but with being able to set all laws on creating a faction (i.e. when starting from nothing instead of changing something that exists)"*. */
    @Test
    void aLawTakesAMonthButANewFactionSetsThemAll() {
        Population pop = new Population();
        pop.worldHours = 1000;
        assertTrue(Society.founding(pop));
        assertFalse(Society.enact(pop, "pay", "common store").startsWith("!"));
        assertFalse(Society.enact(pop, "pay", "wages").startsWith("!"), "on the first day as often as they like");
        assertFalse(Society.enact(pop, "trade", "licensed").startsWith("!"));
        pop.worldHours += Society.FOUNDING;
        assertFalse(Society.founding(pop));
        assertEquals("! the law on pay was changed lately: a new one is ready in 29 days", Society.enact(pop, "pay", "shares"));
        assertEquals("wages", Society.law(pop, "pay"));
        assertTrue(Society.enact(pop, "pay", "wages").contains("already"), "no change, no wait");
        assertFalse(Society.enact(pop, "faith", "one faith").startsWith("!"), "one nobody touched may change, once");
        assertTrue(Society.enact(pop, "faith", "free").startsWith("!"));
        assertEquals(List.of("rations", "food", "territory", "newcomers"), Society.ordersFirst().stream().limit(4).map(java.util.Map.Entry::getKey).toList(), "the orders of the day stand first");
        assertEquals(Society.LAWS.size(), Society.ordersFirst().size(), "and no law is lost by it");
        for (String o : Society.ORDERS) for (int i = 0; i < 2; i++) for (String s : Society.LAWS.get(o)) assertFalse(Society.enact(pop, o, s).startsWith("!"), "an order of the day changes at any time: " + o);
        pop.worldHours += 29 * 24;
        assertFalse(Society.enact(pop, "pay", "shares").startsWith("!"));
    }

    /** Somebody took a faction over that had laws: nothing is founded by a new law; leading for the first time founds it. */
    @Test
    void anOldFactionIsNotFoundedAgain() {
        Population pop = new Population();
        pop.worldHours = 5000;
        pop.laws.put("pay", "wages");
        assertFalse(Society.founding(pop));
        assertFalse(Society.enact(pop, "pay", "shares").startsWith("!"));
        assertTrue(Society.enact(pop, "pay", "common store").startsWith("!"));
        Society.found(pop);
        assertTrue(Society.founding(pop), "the players' first day in the lead");
        assertFalse(Society.enact(pop, "pay", "common store").startsWith("!"));
        pop.worldHours += 100;
        double at = pop.founded;
        Society.found(pop);
        assertEquals(at, pop.founded, "once");
    }
}
