package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 73's rest (Lore `06b` §6, `07d` §2): a longer shift costs more food and the sleep is lost faster; a shorter one saves food
 * (the 179th: *"when there is little food, it works better to work less and eat less"*).
 */
class ShiftsTest {
    @Test
    void theDayFillsTwentyFourHoursAndOnlyLeisureAndSleepGiveWay() {   // the 182nd, corrected by the 183rd
        Shifts.Services base = Shifts.Services.BASE;
        assertEquals(0.6 + 0.7 + 0.3 + 0.16 + 2.3, Shifts.upkeep(base), 1e-9, "rushed meals, washing, cleaning, chores, the children without a nursery (BLS 2025: 2.3 h); the kitchen cooks, the laundry washes");
        assertEquals(8 - 0.2 * 0.06, Shifts.night(8, 0), 1e-9, "the children's care leaves an 8-hour day just short of 8 + 4");
        assertEquals(3.952, Shifts.leisure(8, 0, base), 1e-9, "and 4 h free");
        assertEquals(8 - 0.2 * 2.06, Shifts.night(10, 0), 1e-9, "12 minutes an hour short of 8 + 4 (Ikeda 2018)");
        assertEquals(0.752, Shifts.leisure(12, 0, base), 1e-9, "the rest from the leisure");
        assertEquals(24 - 14 - 4.06 - 0.5, Shifts.night(14, 0), 1e-9, "at 0.5 h of leisure all of it from the sleep");
        assertEquals(8, Shifts.night(8, 0, base, kidless()), 1e-9, "without children the full night");
        assertTrue(Shifts.night(16.7, 0) < 6, "Parkes 2015: past ~16.7 h a day offshore, under 6 h");
        assertEquals(10, Shifts.night(8, 5, base, kidless()), 1e-9, "a debt repaid from the spare time, 2 h a night at most");
        assertEquals(9.94, Shifts.night(6, 20), 1e-9, "the spare time decides, up to 2 h a night");
        assertEquals(10, Shifts.night(6, 20, base, kidless()), 1e-9);
        assertEquals(Shifts.night(12, 0), Shifts.night(12, 20), 1e-9, "no catching up on a long day");
        Shifts.Services poor = new Shifts.Services(false, 0, false, 0, 0, 0, Set.of(), false), rich = new Shifts.Services(true, 1, true, 1, 0, 0, Set.of(), false);
        assertEquals(0.6 + 1.05 + 1.5 + 0.3 + 0.15 + 0.16 + 2.3, Shifts.upkeep(poor), 1e-9, "no kitchen: 1.5 h of cooking (the 183rd); no running water: washing × 1.5");
        assertEquals(0.6 + 0.7 + 0.3 + 0.16 + 0.44, Shifts.upkeep(rich), 1e-9, "a nursery and school: the Survey's 0.44");
        assertTrue(Shifts.night(16, 0, rich) > Shifts.night(16, 0, base), "the services buy sleep on a long day");
        Shifts.Services far = new Shifts.Services(true, 1, true, 0, 2, 0, Set.of(), false);
        assertEquals(Shifts.night(12, 0), Shifts.night(10, 0, far), 1e-9, "2 h of way cost as 2 h of work");
        Shifts.Services crowded = new Shifts.Services(true, 1, true, 0, 0, 6, Set.of(), false);
        assertEquals(4.06 - 0.3 * 0.75, Shifts.upkeep(crowded), 1e-9, "6 m² a head: a quarter of a home's cleaning");
        Population.Group none = new Population.Group(), many = new Population.Group();
        none.leanings.put("kids", 0); none.leanings.put("social", 0);
        many.leanings.put("kids", 2); many.leanings.put("social", 2);
        assertEquals(4.06 - 2.3, Shifts.upkeep(base, none), 1e-9, "no children, no care");
        assertEquals(4.06 + 2.3, Shifts.upkeep(base, many), 1e-9);
        assertEquals(2, Shifts.want(none), 1e-9, "an unsociable group wants half the leisure");
        assertEquals(6, Shifts.want(many), 1e-9);
    }

    private static Population.Group kidless() { Population.Group g = new Population.Group(); g.leanings.put("kids", 0); return g; }

    @Test
    void eachGroupFindsItsOwnRecreationInTheBuildings() {   // the 183rd: Czechia's atheists, the drinkers, the gamblers
        Population.Group g = new Population.Group();
        g.name = "Diggers";
        Shifts.Services none = Shifts.Services.BASE, room = new Shifts.Services(true, 1, true, 0, 0, 0, Set.of("Common room"), false);
        assertEquals(-10 + 10 * 4.24 * 0.5 / 4, Shifts.recreationLine(4.24, none, g), 1e-9, "nothing to do: an hour worth half");
        assertEquals(5, Shifts.recreationLine(4.24, room, g), 1e-9, "a common room and the leisure wanted: +5");
        assertEquals(-10, Shifts.recreationLine(0, room, g), 1e-9, "no leisure at all: −10");
        Shifts.Services chapel = new Shifts.Services(true, 1, true, 0, 0, 0, Set.of("Chapel"), false);
        assertEquals(0, Shifts.recreation(chapel, g)[1], 1e-9, "an atheist group: the chapel is nothing to it");
        g.leanings.put("faith", 2);
        assertArrayEquals(new double[]{1.5, 8}, Shifts.recreation(chapel, g), 1e-9, "the devout");
        Shifts.Services dry = new Shifts.Services(true, 1, true, 0, 0, 0, Set.of("Pub"), false), wet = new Shifts.Services(true, 1, true, 0, 0, 0, Set.of("Pub"), true);
        g.leanings.put("drink", 2);
        assertArrayEquals(new double[]{1, 5}, Shifts.recreation(dry, g), 1e-9, "a dry pub is a common room");
        assertArrayEquals(new double[]{1.75, 10}, Shifts.recreation(wet, g), 1e-9, "a drinking group at a pouring pub");
        Shifts.Services both = new Shifts.Services(true, 1, true, 0, 0, 0, Set.of("Pub", "Chapel", "Casino"), true);
        g.leanings.put("gambling", 0);
        assertEquals(10 + 2, Shifts.recreation(both, g)[1], 1e-9, "the best +2 for the chapel beside it; the casino nothing to a non-gambler");
        Shifts.day(g, 8, 100, room);
        assertEquals(-10 + 15 * 3.952 / 4, Society.sum(g.moodLines, 0), 0.05, "4 h free of the 4 wanted, nearly");
        assertEquals(3.952, g.leisure, 1e-9);
    }

    @Test
    void aFourteenHourShiftOwesAHourAndAFifthANightAndClimbsTheStages() {
        Population.Group g = new Population.Group();
        g.name = "Farmers";
        List<String> heard = new ArrayList<>();
        int[] first = new int[5];
        for (int d = 1; d <= 60; d++) {   // 5.44 h nights: 2.56 h owed a night
            String m = Shifts.day(g, 14, 100);
            if (m != null) heard.add(m);
            int s = Shifts.stage(g.sleepDebt, 100);
            if (first[s] == 0) first[s] = d;
        }
        assertEquals(60 * 2.56, g.sleepDebt, 1e-6);
        assertEquals(4, first[1], "Minor at 9 h owed: day 4 (Van Dongen's 5-6 h nights: 3.7-4.7 days)");
        assertEquals(13, first[2], "Advanced at 31 h");
        assertEquals(21, first[3], "Critical at 52 h");
        assertEquals(28, first[4], "Deadly at 71 h");
        assertEquals(4, heard.size(), "told at each stage: " + heard);
        assertEquals(-15, Society.sum(g.moodLines.stream().filter(x -> x.key.equals("sleep")).toList(), 0), 1e-9, "Deadly's mood line");
        assertEquals(0.5, Shifts.work(g), 1e-9, "Deadly: half its work");
        g.leanings.put("kids", 0);
        for (int d = 0; d < 12; d++) Shifts.day(g, 6, 100);
        assertEquals(60 * 2.56 - 12 * 2, g.sleepDebt, 1e-6, "on 6 hours, no children: 2 h repaid a night");
        assertEquals(4, Shifts.stage(g.sleepDebt, 100));
        assertEquals(0.5, Shifts.work(g), 1e-9, "still Deadly");
        assertEquals(3, Shifts.stage(g.sleepDebt, 200), "a bigger Sleep bar (a tougher statblock): a stage less");
    }

    @Test
    void longerDaysEatMoreAndTheFieldsMostShorterDaysSave() {
        assertEquals(0, Shifts.points(8, Shifts.HARD), 1e-9, "the 8-hour day stays 3 portions");
        assertEquals(0.49, Shifts.points(14, Shifts.HARD) / 24, 0.01, "14 hours in the fields: about half again");
        assertEquals(0.096, Shifts.points(14, Shifts.LIGHT) / 24, 0.005, "in the workshop: about a tenth");
        assertEquals(-0.157, Shifts.points(6, Shifts.HARD) / 24, 0.005, "6 hours in the fields save a sixth");
        assertTrue(Shifts.points(6, Shifts.LIGHT) < 0);
        double last = -1e9;
        for (int h : Society.SHIFTS) { double p = Shifts.points(h, Shifts.HARD); assertTrue(p > last, "more hours, more food: " + h); last = p; }
        Production.Building f = new Production.Building();
        f.kind = "Field";
        assertEquals(Shifts.HARD, Shifts.rate(f));
        f.kind = "Workshop";
        assertEquals(Shifts.LIGHT, Shifts.rate(f));
        f.site = true;
        assertEquals(Shifts.HARD, Shifts.rate(f), "a building site is hard labour");
    }

    @Test
    void theBaseFeedsTheCrewsLongerShifts() {
        Production pr = new Production();
        pr.shelter();
        Production.Building ws = pr.buildings.stream().filter(b -> b.kind.equals("Workshop")).findFirst().orElseThrow();
        Base base = new Base(null);
        base.addUnits("Metal", 1, 1, 60);
        base.addUnits("Fuel", 2, 1, 40);
        base.addUnits("Gear and tools", 2, 1, 1);
        base.addUnits("Food", 3, 1, 200);
        ws.upkeepWeek = 0;
        ws.upkeepDone = ws.upkeepNeed() + 1;
        ProductionTest.Crew crew = new ProductionTest.Crew(ProductionTest.worker("H1", "Crafting", 60), ProductionTest.worker("H2", "Crafting", 60)) {
            @Override public double hours(String id) { return 14; }
        };
        pr.start(ws, ProductionTest.recipe("recast-scrap"), 20, 1, crew);
        assertFalse(ws.crew.isEmpty());
        List<String> out = pr.advance(30, 0, base, crew, 10);
        assertEquals(ws.crew.size() * Shifts.portions(14, Shifts.LIGHT), pr.shiftFood, 1e-9);
        String food = out.stream().filter(s -> s.startsWith("Food:")).findFirst().orElseThrow();
        assertTrue(food.contains("the shifts +"), food);
    }

    @Test
    void aDeepSleepDebtSlowsTheGroupsPace() {
        Population.Group g = new Population.Group();
        g.name = "Farmers";
        double before = Society.pace(g, 0);
        g.sleepDebt = 60;
        assertEquals(before * 0.75, Society.pace(g, 0), 1e-9, "Critical: × 0.75");
    }
}
