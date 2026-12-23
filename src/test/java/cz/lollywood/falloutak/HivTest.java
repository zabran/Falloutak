package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The 188th (Marek 12-23: *"please add HIV as well"*; Lore `04b` §7): HIV among the groups, in the houses and towns, in a character. */
class HivTest {
    private static final String HIV = "HIV";

    @AfterEach
    void hooks() { Venereal.deaths = (g, n) -> { }; }

    private static int[] of(Map<String, int[]> ill) { return Venereal.of(ill, HIV); }

    private static Character carrier(double sev) {
        Character c = new Character();
        Diseases.Case k = Diseases.infect(c, Diseases.ALL.get(HIV), new Random(1));
        k.incubation = 0;
        k.sev = sev;
        k.dose = 1;
        k.stage = Diseases.ALL.get(HIV).stageAt(sev);
        return c;
    }

    private static String hours(Character c, int n) {
        StringBuilder s = new StringBuilder();
        for (int h = 0; h < n; h++) { String o = Diseases.hour(c, new Random(h)); if (o != null) s.append(o).append('\n'); c.clock += 1; }
        return s.toString();
    }

    /** What 2 000 days of a house of 100 leave among 100 000 clients; the house's state set anew each day. */
    private static int caught(int hiv, int syphilis, boolean condoms) {
        VenerealTest.World x = new VenerealTest.World(100000, 100, 0);
        x.house.condoms = condoms;
        Random rnd = new Random(8);
        int all = 0;
        for (int d = 1; d <= 2000; d++) {
            x.house.ill.clear();
            x.g.ill.clear();
            Venereal.of(x.house.ill, "Syphilis")[0] = syphilis;
            of(x.house.ill)[0] = hiv;
            x.run(d, d + 1, rnd);
            all += of(x.g.ill)[0];
        }
        return all;
    }

    @Test
    void itPassesRarelyOnlyFromACarrierMoreWithSoresLessWithACondom() {
        assertEquals(0, caught(0, 100, false), "nobody has it: nobody catches it");
        double visits = 2000 * 200;
        assertEquals(visits * 0.0004, caught(100, 0, false), 40, "0.04 % a contact");
        assertEquals(visits * 0.0004 * 5.3, caught(100, 100, false), 100, "a syphilis's sores: × 5.3");
        assertEquals(visits * 0.0004 * 0.2, caught(100, 0, true), 20, "a condom: × 0.2");
    }

    @Test
    void untreatedItKillsAfterYearsAndEveryCaseIsAccountedFor() {
        Map<String, int[]> ill = new LinkedHashMap<>();
        of(ill)[0] = 2000;
        int dead = 0, day = 1;
        Random rnd = new Random(2);
        for (; day <= 3 * 365; day++) dead += Venereal.hiv(ill, null, 0, false, day, rnd);
        int[] a = of(ill);
        assertEquals(2000, a[0] + a[1] + dead);
        assertEquals(2000 * Math.exp(-3 * 365 / 3760.0), a[0], 90, "three years: three in four still know nothing");
        assertTrue(dead > 150 && dead < 350, dead + " dead of " + (2000 - a[0]) + " with AIDS so far");
        for (; day <= 40 * 365; day++) dead += Venereal.hiv(ill, null, 0, false, day, rnd);
        assertTrue(dead > 1900, "in the end nearly all: " + dead);
    }

    @Test
    void theDrugsHoldItABoxAMonthAndWithoutThemItComesBack() {
        VenerealTest.World x = new VenerealTest.World(100, 0, 3);
        of(x.g.ill)[2] = 10;
        x.run(1, 361, new Random(3));
        assertArrayEquals(new int[]{0, 0, 0, 10}, of(x.g.ill), "held all year");
        assertEquals(10 + 12 * 10, x.used(), "a box now and one every 30 days");
        assertEquals(10, Venereal.sum(x.g.ill));
        assertEquals(0, Venereal.away(x.g.ill), "held, they pass nothing on");
        assertTrue(Venereal.report(x.pr, List.of(x.g)).contains("10 HIV (10 held by the drugs)"));
        x.base.takeUnits("Medicine", 3, 1, x.base.count("Medicine", 3, 1));
        x.run(361, 391, new Random(3));
        assertEquals(10, of(x.g.ill)[2] + of(x.g.ill)[1], "the store empty: it grows again");
        VenerealTest.World y = new VenerealTest.World(100, 0, 4);
        of(y.g.ill)[2] = 5;
        of(y.g.ill)[3] = 5;
        y.run(1, 2, new Random(3));
        assertEquals(0, Venereal.sum(y.g.ill), "an Infirmary IV removes it");
        assertEquals(0, y.used());
    }

    /** The probe behind `04b` §7's HIV numbers (FALLOUTAK_SIM_HIV set): towns of 2 000 by the years since day D, and 116 of ours with one carrier
     *  among the 4 workers or among the clients for 5 years. */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_HIV", matches = ".+")
    void probe() {
        for (double y : new double[]{0, 1.5, 6}) {
            int runs = 200;
            double[] s = java.util.stream.IntStream.range(0, runs).parallel().mapToObj(r -> {
                Venereal.Town t = Venereal.town(new LinkedHashMap<>(), "T", 2000, "free", 3000, Math.round(365 * y), new Random(r));
                int[] a = of(t.ill), h = of(t.house);
                return new double[]{a[0] + a[1] + a[2] + h[0] > 0 ? 1 : 0, (a[0] + a[1] + a[2]) / (double) Venereal.adults(t.pop, t.g), h[0] / (double) t.b.crew.size()};
            }).reduce(new double[3], (a, b) -> new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]});
            System.out.printf(java.util.Locale.ROOT, "HIV town, %.1f years: with it %.0f %%, adults %.2f %%, workers %.1f %%%n", y, 100 * s[0] / runs, 100 * s[1] / runs, 100 * s[2] / runs);
        }
        for (String[] p : new String[][]{{"worker", "", "0"}, {"worker", "", "3"}, {"worker", "k", "3"}, {"worker", "k", "4"}, {"worker", "c", "3"}, {"client", "", "3"}, {"client", "k", "3"}}) {
            int runs = 400;
            double[] s = java.util.stream.IntStream.range(0, runs).parallel().mapToObj(r -> {
                VenerealTest.World x = new VenerealTest.World(116, 4, Integer.parseInt(p[2]));
                x.house.condoms = p[1].contains("c");
                x.house.checks = p[1].contains("k");
                (p[0].equals("worker") ? of(x.house.ill) : of(x.g.ill))[0] = 1;
                Random rnd = new Random(r);
                double dead = 0;
                for (int d = 1; d <= 5 * 365; d++) { int before = total(x); x.run(d, d + 1, rnd); dead += Math.max(0, before - total(x)); }
                return new double[]{total(x), dead, x.used() / 5.0};
            }).reduce(new double[3], (a, b) -> new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]});
            System.out.printf(java.util.Locale.ROOT, "HIV shelter, a %s, rules '%s', Infirmary %s, 5 years: living with it %.2f, dead or removed %.2f, Medicine III a year %.1f%n", p[0], p[1], p[2], s[0] / runs, s[1] / runs, s[2] / runs);
        }
    }

    private static int total(VenerealTest.World x) { int[] a = of(x.g.ill); return a[0] + a[1] + a[2] + a[3] + of(x.house.ill)[0]; }

    @Test
    void theDeadLeaveTheirGroup() {
        VenerealTest.World x = new VenerealTest.World(1000, 0, 0);
        of(x.g.ill)[1] = 500;
        int[] dead = {0};
        Venereal.deaths = (g, n) -> { assertSame(x.g, g); dead[0] += n; };
        List<String> said = new ArrayList<>();
        for (int d = 1; d <= 60; d++) said.addAll(Venereal.day(x.pr, x.pop, List.of(x.g), x.base, d, new Random(d)));
        assertEquals(500, of(x.g.ill)[1] + dead[0]);
        assertTrue(dead[0] > 20 && dead[0] < 100, dead[0] + " of 500 in 60 days");
        assertTrue(said.stream().anyMatch(s -> s.startsWith("! Diggers: ") && s.endsWith("of AIDS")), said.toString());
        assertTrue(x.g.illShare > 0.3, "AIDS is felt");
    }

    @Test
    void aWorkerFoundWithItGoesBackToHerGroupAndTheTracingFindsTheClients() {
        for (int tier : new int[]{2, 3, 4}) {
            VenerealTest.World x = new VenerealTest.World(1000, 100, tier);
            of(x.house.ill)[0] = 100;
            int found = Venereal.check(x.house, x.pop, List.of(x.g), x.base, tier, 7, new Random(3));
            assertEquals(tier == 2 ? 0 : tier == 3 ? 95 : 100, found, 7, "it does not show: only a laboratory finds it");
            assertEquals(100 - found, of(x.house.ill)[0]);
            assertEquals(tier == 3 ? found : 0, of(x.g.ill)[2], "a III: home, known; a IV: gone");
            assertEquals(100, Venereal.serving(x.house), "others take their places");
        }
        for (String law : List.of("duty to be treated", "duty and tracing")) {
            VenerealTest.World x = new VenerealTest.World(1000, 100, 3);
            x.pop.laws.put("disease", law);
            x.house.checks = true;
            of(x.house.ill)[0] = 100;
            of(x.g.ill)[0] = 200;
            x.run(7, 8, new Random(4));
            int[] a = of(x.g.ill);
            if (law.endsWith("tracing")) assertEquals(10, a[0], 12, "the clients tested too");
            else assertTrue(a[0] >= 195, "the clients not asked: " + a[0]);
        }
    }

    @Test
    void aWorkersIllnessesMoveWithHim() {
        VenerealTest.World x = new VenerealTest.World(100, 0, 0);
        for (int i = 1; i <= 100; i++) x.house.crew.add(Population.headId("Diggers", i));
        for (String g : List.of("Gonorrhoea", "Syphilis", HIV)) Venereal.of(x.g.ill, g)[0] = Venereal.adults(x.pop, x.g);
        int adults = Venereal.adults(x.pop, x.g);
        Venereal.moves(x.house, x.pop, new Random(5));
        for (String g : List.of("Gonorrhoea", "Syphilis", HIV)) {
            assertTrue(Venereal.of(x.house.ill, g)[0] > 50, g + " came with them: " + Venereal.of(x.house.ill, g)[0]);
            assertEquals(adults, Venereal.of(x.house.ill, g)[0] + Venereal.of(x.g.ill, g)[0], "none new, none lost");
        }
        x.house.crew.clear();
        Venereal.moves(x.house, x.pop, new Random(6));
        for (String g : List.of("Gonorrhoea", "Syphilis", HIV)) {
            assertEquals(0, Venereal.of(x.house.ill, g)[0]);
            assertEquals(adults, Venereal.of(x.g.ill, g)[0], "home again");
        }
    }

    @Test
    void aTownHasItFromTheStartOrNever() {
        int with = 0;
        for (int r = 0; r < 200; r++) {
            Venereal.Town t = Venereal.town(new LinkedHashMap<>(), "T", 2000, "free", 1000, 0, new Random(r));
            if (of(t.ill)[0] + of(t.ill)[1] + of(t.house)[0] > 0) with++;
        }
        assertEquals(200 * (1 - Math.exp(-0.0005 * 2000 * (1 - Shifts.CHILDREN) - 0.26)), with, 22, "0.05 % of the adults, 1 % of the workers");
    }

    @Test
    void aCharacterCarriesItUnnamedForYearsAndDiesOfItUntreated() {
        Diseases.Disease d = Diseases.ALL.get(HIV);
        assertEquals(11.8, 1 / d.rS() / 365, 0.1, "untreated, years to death");
        assertFalse(d.bacterial());
        Character c = new Character();
        Diseases.Case k = Diseases.infect(c, d, new Random(1));
        k.incubation = 1;
        String s = hours(c, 60 * 24);
        assertTrue(s.contains("A fever and a sore throat") && !s.contains(HIV) && !s.contains("Carrier"), s);
        assertTrue(c.effects.stream().noneMatch(e -> e.slot().equals("disease:HIV")), "a carrier feels nothing and is told nothing");
        assertTrue(Diseases.actions(d, k).isEmpty(), "nothing at the bedside gives it away");
        k.sev = 0.7199;
        s = hours(c, 48);
        assertTrue(s.contains("Wasting away") && !s.contains(HIV), s);
        k.sev = 0.99999;
        s = hours(c, 24);
        assertTrue(c.dead || c.inArrest(), s);
    }

    @Test
    void theDrugsHoldACharacterAndTheInfirmaryFindsOrRemovesIt() {
        VenerealTest.World x = new VenerealTest.World(10, 0, 3);
        Character c = carrier(0.9);
        Diseases.Case k = Diseases.active(c, HIV);
        assertFalse(Diseases.nextBox(c));
        String r = "";
        for (int i = 0; i < 20 && !k.known; i++) r = Venereal.checkUp(c, x.base, 3, new Random(i));
        assertTrue(r.startsWith("HIV: found; no medicine removes it, an Infirmary IV does."), r);
        assertEquals(1, x.used(), "the first box");
        assertSame(k, Diseases.active(c, HIV), "a III never removes it");
        assertFalse(Venereal.catching(k), "held, he gives it to nobody");
        hours(c, 28 * 24);
        assertEquals(0.9 - 28 / 730.0, k.sev, 0.002, "the body mends while they last");
        assertFalse(Diseases.nextBox(c));
        hours(c, 36);
        assertTrue(Diseases.nextBox(c), "the last day: the next box");
        Diseases.hold(c);
        assertEquals(30 * 24 + 12, k.heldUntil - c.now(), 1, "added to the first");
        double low = k.sev;
        String s = hours(c, 32 * 24);
        assertTrue(s.contains("the last box of antiretrovirals is empty: HIV grows again"), s);
        assertTrue(k.sev > low - 31 / 730.0 && Venereal.catching(k));
        k.sev = 0.03;
        Diseases.hold(c);
        hours(c, 29 * 24);
        assertEquals(0.02, k.sev, 1e-6, "never gone");
        assertTrue(Venereal.checkUp(c, x.base, 4, new Random(1)).contains("HIV: found and removed"));
        assertTrue(c.diseases.isEmpty());
    }

    @Test
    void itLeavesTheBodyOpenToEverythingElse() {
        double[] imm = new double[2];
        for (int i = 0; i < 2; i++) {
            Character c = i == 0 ? new Character() : carrier(0.95);
            Diseases.Case flu = Diseases.infect(c, Diseases.ALL.get("Influenza"), new Random(4));
            flu.incubation = 0;
            hours(c, 24);
            imm[i] = flu.imm;
        }
        assertEquals(0.25, imm[1] / imm[0], 0.03, "AIDS: a quarter of the defence");
        Character c = carrier(0.3);
        assertEquals(14, Diseases.tuberculosis(c), 1e-9);
        Diseases.hold(c);
        assertEquals(5, Diseases.tuberculosis(c), 1e-9);
        assertEquals(1, Diseases.tuberculosis(new Character()), 1e-9);
        assertEquals(1, Diseases.defence(new Character()), 1e-9);
    }

    @Test
    void aCarriersBloodPassesItOn() {
        int n = 0;
        Random rnd = new Random(1);
        Character held = carrier(0.3);
        Diseases.hold(held);
        for (int i = 0; i < 200; i++) {
            Character c = new Character();
            assertNull(Venereal.blood(new Character(), c, new Random(i)), "clean blood");
            assertNull(Venereal.blood(held, c, new Random(i)), "held");
            Venereal.blood(carrier(0.3), c, rnd);
            if (Diseases.active(c, HIV) != null) n++;
        }
        assertTrue(n > 135 && n < 190, n + " of 200: 92.5 %, less a Lucky Escape");
    }
}
