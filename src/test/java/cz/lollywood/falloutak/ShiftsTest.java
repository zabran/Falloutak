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
    void aLongerDayTakesTwelveMinutesAnHourFromTheNightUntilTheFloor() {
        assertEquals(8, Shifts.night(8, 0), 1e-9, "an 8-hour day leaves the full night");
        assertEquals(8, Shifts.night(6, 0), 1e-9, "never more than the need without a debt");
        assertEquals(7.6, Shifts.night(10, 0), 1e-9);
        assertEquals(6.8, Shifts.night(14, 0), 1e-9, "Ikeda 2018: 6.7 h with 14 h off work, 5.9 h with 10");
        assertEquals(6.4, Shifts.night(16, 0), 1e-9, "Marek's 16-hour days: more, but by will");
        assertTrue(Shifts.night(16.7, 0) < 6, "Parkes 2015: past ~16.7 h a day offshore, under 6 h");
        assertEquals(24 - 17 - Shifts.FLOOR, Shifts.night(17, 0), 1e-9, "past it, the floor of 1.5 h awake decides");
        assertEquals(10, Shifts.night(8, 5), 1e-9, "a debt repaid: at most 2 h a night");
        assertEquals(7.2, Shifts.night(12, 20), 1e-9, "no catching up on a long day");
    }

    @Test
    void aFourteenHourShiftOwesAHourAndAFifthANightAndClimbsTheStages() {
        Population.Group g = new Population.Group();
        g.name = "Farmers";
        List<String> heard = new ArrayList<>();
        int[] first = new int[5];
        for (int d = 1; d <= 60; d++) {
            String m = Shifts.day(g, 14, 100);
            if (m != null) heard.add(m);
            int s = Shifts.stage(g.sleepDebt, 100);
            if (first[s] == 0) first[s] = d;
        }
        assertEquals(72, g.sleepDebt, 1e-6, "1.2 h a night for 60 nights");
        assertEquals(8, first[1], "Minor at 9 h owed: day 8 (Van Dongen's 7-hour nights: 7.7 days)");
        assertEquals(26, first[2], "Advanced at 31 h");
        assertEquals(44, first[3], "Critical at 52 h");
        assertEquals(60, first[4], "Deadly at 71 h");
        assertEquals(4, heard.size(), "told at each stage: " + heard);
        assertEquals(-15, Society.sum(g.moodLines, 0), 1e-9, "Deadly's mood line");
        assertEquals(0.5, Shifts.work(g), 1e-9, "Deadly: half its work");
        for (int d = 0; d < 12; d++) Shifts.day(g, 8, 100);
        assertEquals(72 - 24, g.sleepDebt, 1e-6, "back on 8 hours it repays 2 h a night");
        assertEquals(2, Shifts.stage(g.sleepDebt, 100));
        assertEquals(1, Shifts.work(g), 1e-9, "Advanced: its work whole again");
        assertEquals(1, Shifts.stage(g.sleepDebt, 200), "a bigger Sleep bar (a tougher statblock): later stages");
    }

    @Test
    void longerDaysEatMoreAndTheFieldsMostShorterDaysSave() {
        assertEquals(0, Shifts.points(8, Shifts.HARD), 1e-9, "the 8-hour day stays 3 portions");
        assertEquals(0.48, Shifts.points(14, Shifts.HARD) / 24, 0.01, "14 hours in the fields: about half again");
        assertEquals(0.084, Shifts.points(14, Shifts.LIGHT) / 24, 0.005, "in the workshop: about a twelfth");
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
