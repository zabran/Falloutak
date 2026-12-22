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
    void theNightIsTheTimeOffLessTheRestAndTwelveHourNursesSleptFiveAndAHalf() {
        assertEquals(8, Shifts.night(8, 0), 1e-9, "an 8-hour day leaves the full night");
        assertEquals(8, Shifts.night(6, 0), 1e-9, "never more than the need without a debt");
        assertEquals(7.5, Shifts.night(10, 0), 1e-9);
        assertEquals(5.5, Shifts.night(12, 0), 1e-9, "Geiger-Brown 2012: 5.5 h between 12-hour shifts");
        assertEquals(3.5, Shifts.night(14, 0), 1e-9);
        assertEquals(9.5, Shifts.night(8, 5), 1e-9, "with a debt: up to the time off less the rest");
        assertEquals(11.5, Shifts.night(6, 20), 1e-9);
    }

    @Test
    void aTwelveHourShiftOwesTwoAndAHalfHoursANightAndClimbsTheStages() {
        Population.Group g = new Population.Group();
        g.name = "Farmers";
        List<String> heard = new ArrayList<>();
        int[] first = new int[5];
        for (int d = 1; d <= 30; d++) {
            String m = Shifts.day(g, 12, 100);
            if (m != null) heard.add(m);
            int s = Shifts.stage(g.sleepDebt, 100);
            if (first[s] == 0) first[s] = d;
        }
        assertEquals(75, g.sleepDebt, 1e-9, "2.5 h a night for 30 nights");
        assertEquals(4, first[1], "Minor at 9 h owed: day 4 (Van Dongen's 5-6 h nights: 3.7-4.7 days)");
        assertEquals(13, first[2], "Advanced at 31 h");
        assertEquals(21, first[3], "Critical at 52 h");
        assertEquals(29, first[4], "Deadly at 71 h");
        assertEquals(4, heard.size(), "told at each stage: " + heard);
        assertEquals(-15, Society.sum(g.moodLines, 0), 1e-9, "Deadly's mood line");
        assertEquals(0.5, Shifts.work(g), 1e-9, "Deadly: half its work");
        for (int d = 0; d < 10; d++) Shifts.day(g, 8, 100);
        assertEquals(75 - 15, g.sleepDebt, 1e-9, "back on 8 hours it repays 1.5 h a night");
        assertEquals(3, Shifts.stage(g.sleepDebt, 100));
        assertEquals(0.75, Shifts.work(g), 1e-9);
        assertEquals(1, Shifts.stage(g.sleepDebt, 200), "a bigger Sleep bar (a tougher statblock): later stages");
    }

    @Test
    void longerDaysEatMoreAndTheFieldsMostShorterDaysSave() {
        assertEquals(0, Shifts.points(8, Shifts.HARD), 1e-9, "the 8-hour day stays 3 portions");
        assertEquals(0.52, Shifts.points(14, Shifts.HARD) / 24, 0.01, "14 hours in the fields: about half again");
        assertEquals(0.12, Shifts.points(14, Shifts.LIGHT) / 24, 0.01, "in the workshop: about a tenth");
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
