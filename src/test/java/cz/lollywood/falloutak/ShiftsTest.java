package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 73's rest (Lore `06b` §6, `07d` §2): a longer shift costs more food and the sleep is lost faster; a shorter one saves food
 * (the 179th: *"when there is little food, it works better to work less and eat less"*).
 */
class ShiftsTest {
    @Test
    void theDayFillsTwentyFourHoursAndOnlyLeisureAndSleepGiveWay() {   // the 182nd
        Shifts.Services base = Shifts.Services.BASE;
        assertEquals(2.84, Shifts.upkeep(base), 1e-9, "eating 1.09, washing 0.7, cleaning 0.3, laundry 0.15, chores 0.16, the children 0.44; the kitchen cooks");
        assertEquals(8, Shifts.night(8, 0), 1e-9, "an 8-hour day leaves the full night");
        assertEquals(5.16, Shifts.leisure(8, 0, base), 1e-9, "and 5.2 h free");
        assertEquals(8, Shifts.night(6, 0), 1e-9, "never more than the need without a debt");
        assertEquals(8 - 0.2 * 0.34, Shifts.night(10, 0), 1e-9, "12 minutes an hour short of 8 + 3.5 (Ikeda 2018)");
        assertEquals(1.628, Shifts.leisure(12, 0, base), 1e-9, "the rest from the leisure");
        assertEquals(24 - 14 - 2.84 - 0.5, Shifts.night(14, 0), 1e-9, "at 0.5 h of leisure all of it from the sleep");
        assertTrue(Shifts.night(16.7, 0) < 6, "Parkes 2015: past ~16.7 h a day offshore, under 6 h");
        assertEquals(8 + 1.66, Shifts.night(8, 5), 1e-9, "a debt repaid from the spare time");
        assertEquals(10, Shifts.night(6, 20), 1e-9, "at most 2 h a night");
        assertEquals(Shifts.night(12, 0), Shifts.night(12, 20), 1e-9, "no catching up on a long day");
        Shifts.Services poor = new Shifts.Services(false, 0, false, 0, 0, 0, Shifts.NO_FUN), rich = new Shifts.Services(true, 1, true, 1, 0, 0, Shifts.NO_FUN);
        assertEquals(2.84 + 0.55 + 0.35, Shifts.upkeep(poor), 1e-9, "no kitchen: the cooking; no running water: washing × 1.5");
        assertEquals(2.84 - 0.15 - 0.44, Shifts.upkeep(rich), 1e-9, "a laundry and a nursery take their part");
        assertTrue(Shifts.night(16, 0, rich) > Shifts.night(16, 0, base), "the services buy sleep on a long day");
        Shifts.Services far = new Shifts.Services(true, 0, true, 0, 2, 0, Shifts.NO_FUN);
        assertEquals(Shifts.night(12, 0), Shifts.night(10, 0, far), 1e-9, "2 h of way cost as 2 h of work");
    }

    @Test
    void theLeisuresMoodGrowsWithItsHoursAndTheBuildingsWorth() {
        Shifts.Services none = Shifts.Services.BASE, room = new Shifts.Services(true, 0, true, 0, 0, 5, 1), pub = new Shifts.Services(true, 0, true, 0, 0, 8, 1.5);
        assertEquals(-10 + 10 * 5.16 * 0.5 / 3.5, Shifts.recreationLine(5.16, none), 1e-9, "nothing to do: an hour worth half");
        assertEquals(5, Shifts.recreationLine(5.16, room), 1e-9, "a common room and the leisure wanted: +5");
        assertEquals(-10, Shifts.recreationLine(0, pub), 1e-9, "no leisure at all: −10, whatever the building");
        assertEquals(-10 + 18 * 1.628 * 1.5 / 3.5, Shifts.recreationLine(1.628, pub), 1e-9, "a pub makes a 12-hour day's 1.6 h worth more");
        Population.Group g = new Population.Group();
        g.name = "Diggers";
        Shifts.day(g, 8, 100, room);
        assertEquals(5, Society.sum(g.moodLines, 0), 1e-9);
        assertEquals(5.16, g.leisure, 1e-9);
    }

    @Test
    void aFourteenHourShiftOwesAHourAndAFifthANightAndClimbsTheStages() {
        Population.Group g = new Population.Group();
        g.name = "Farmers";
        List<String> heard = new ArrayList<>();
        int[] first = new int[5];
        for (int d = 1; d <= 60; d++) {   // 6.66 h nights: 1.34 h owed a night
            String m = Shifts.day(g, 14, 100);
            if (m != null) heard.add(m);
            int s = Shifts.stage(g.sleepDebt, 100);
            if (first[s] == 0) first[s] = d;
        }
        assertEquals(60 * 1.34, g.sleepDebt, 1e-6);
        assertEquals(7, first[1], "Minor at 9 h owed: day 7 (Van Dongen's 7-hour nights: 7.7 days)");
        assertEquals(24, first[2], "Advanced at 31 h");
        assertEquals(39, first[3], "Critical at 52 h");
        assertEquals(53, first[4], "Deadly at 71 h");
        assertEquals(4, heard.size(), "told at each stage: " + heard);
        assertEquals(-15, Society.sum(g.moodLines.stream().filter(x -> x.key.equals("sleep")).toList(), 0), 1e-9, "Deadly's mood line");
        assertEquals(0.5, Shifts.work(g), 1e-9, "Deadly: half its work");
        for (int d = 0; d < 12; d++) Shifts.day(g, 8, 100);
        assertEquals(60 * 1.34 - 12 * 1.66, g.sleepDebt, 1e-6, "back on 8 hours it repays its 1.66 h spare a night");
        assertEquals(3, Shifts.stage(g.sleepDebt, 100));
        assertEquals(0.75, Shifts.work(g), 1e-9, "still Critical");
        assertEquals(1, Shifts.stage(g.sleepDebt, 200), "a bigger Sleep bar (a tougher statblock): later stages");
    }

    @Test
    void longerDaysEatMoreAndTheFieldsMostShorterDaysSave() {
        assertEquals(0, Shifts.points(8, Shifts.HARD), 1e-9, "the 8-hour day stays 3 portions");
        assertEquals(0.49, Shifts.points(14, Shifts.HARD) / 24, 0.01, "14 hours in the fields: about half again");
        assertEquals(0.086, Shifts.points(14, Shifts.LIGHT) / 24, 0.005, "in the workshop: about a twelfth");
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
