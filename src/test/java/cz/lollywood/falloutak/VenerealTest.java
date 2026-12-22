package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The 186th (Lore `04b` §7): the brothel's diseases, the house's rules, the faction's laws; {@link Venereal}. */
class VenerealTest {
    /** A base: an infirmary, a brothel with its workers, one group of so many. */
    static final class World {
        final Production pr = new Production();
        final Population pop = new Population();
        final Base base = new Base(null);
        final Production.Building house;
        final Population.Group g;
        final Map<String, Integer> away = new LinkedHashMap<>();
        final int stock = 100000;

        World(int people, int workers, int infirmary) {
            pr.people = people;
            if (infirmary > 0) pr.build("Infirmary", infirmary, "Infirmary");
            house = pr.build("Brothel", 2, "The house");
            for (int i = 1; i <= workers; i++) house.crew.add("w" + i);
            g = pop.groupOrNew("Diggers");
            g.heads = people;
            base.addUnits("Medicine", 3, 1, stock);
        }

        void run(int from, int to, Random rnd) { for (int d = from; d < to; d++) Venereal.day(pr, pop, List.of(g), base, away, d, rnd); }

        int workersIll(String germ) { int[] a = Venereal.of(house.ill, germ); return a[0] + a[1] + a[2]; }

        int clientsIll(String germ) { int[] a = Venereal.of(g.ill, germ); return a[0] + a[1]; }

        int used() { return stock - base.count("Medicine", 3, 1); }
    }

    /** The probe behind `04b` §7's table (FALLOUTAK_SIM_VD set): the shelter's 116 with 4 workers and 6 people on the roads, and a town's
     *  2 000 with 60; a policy a thread. "half": condoms every other day (the surveyed houses used some). */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_VD", matches = ".+")
    void probe() {
        List<String[]> policies = List.of(new String[]{"no rules", "", "free", "voluntary", "3"}, new String[]{"no rules, no infirmary", "", "free", "voluntary", "0"},
                new String[]{"checks by the eye (Infirmary II)", "k", "free", "voluntary", "2"}, new String[]{"checks in the laboratory (III)", "k", "free", "voluntary", "3"},
                new String[]{"condoms half the time", "h", "free", "voluntary", "3"}, new String[]{"condoms", "c", "free", "voluntary", "3"},
                new String[]{"licensed (both)", "", "licensed", "voluntary", "3"}, new String[]{"duty to be treated", "", "free", "duty to be treated", "3"},
                new String[]{"duty and tracing", "", "free", "duty and tracing", "3"}, new String[]{"banned", "", "banned", "voluntary", "3"});
        for (int[] size : new int[][]{{116, 4, 6, 300, 3}, {2000, 60, 60, 4, 6}})
            policies.parallelStream().map(p -> cell(p, size)).toList().forEach(System.out::println);
    }

    /** One policy's cell: the last of its years counted (the immunity takes years to settle). */
    private static String cell(String[] p, int[] size) {
        int runs = size[3], last = 365 * (size[4] - 1);
        double[] w = new double[2], c = new double[2];
        double med = 0, any = 0;
        for (int r = 0; r < runs; r++) {
            World x = new World(size[0], size[1], Integer.parseInt(p[4]));
            x.house.condoms = p[1].contains("c");
            x.house.checks = p[1].contains("k");
            x.pop.laws.put("brothel", p[2]);
            x.pop.laws.put("disease", p[3]);
            x.away.put("Diggers", size[2]);
            Random rnd = new Random(100 + r);
            int before = 0;
            for (int d = 0; d < last + 365; d++) {
                if (d == last) before = x.used();
                if (p[1].contains("h")) x.house.condoms = d % 2 == 0;
                x.run(d, d + 1, rnd);
                if (d < last) continue;
                for (int i = 0; i < 2; i++) { String m = Venereal.GERMS.get(i).name(); w[i] += x.workersIll(m); c[i] += x.clientsIll(m); }
                if (Venereal.sum(x.house.ill) + Venereal.sum(x.g.ill) > 0) any++;
            }
            med += x.used() - before;
        }
        double n = runs * 365.0;
        return String.format(Locale.ROOT, "VD %d: %-33s workers %5.1f %% gon %5.1f %% syph | clients %5.2f %% %5.2f %% | Medicine III a year %.0f | days with a case %.0f %%", size[0], p[0],
                100 * w[0] / n / size[1], 100 * w[1] / n / size[1], 100 * c[0] / n / size[0], 100 * c[1] / n / size[0], med / runs, 100 * any / n);
    }

    private static void ill(Map<String, int[]> m, String germ, int unknowing, int felt) { int[] a = Venereal.of(m, germ); a[0] = unknowing; a[1] = felt; }

    @Test
    void theHousesRuleIsNoCondomNoServiceAndABoxServesAHundred() {
        World x = new World(200, 4, 3);
        x.house.condoms = true;
        x.base.takeUnits("Medicine", 3, 1, x.stock);
        assertTrue(Venereal.day(x.pr, x.pop, List.of(x.g), x.base, x.away, 1, new Random(1)).get(0).contains("no condoms"));
        assertTrue(x.house.shut);
        assertTrue(x.pr.moodRooms().isEmpty(), "shut: nobody served");
        x.base.addUnits("Medicine", 3, 1, 1);
        x.run(2, 3, new Random(1));
        assertFalse(x.house.shut);
        assertEquals(92, x.house.condomsLeft, 1e-9, "4 workers x 2 clients");
        assertEquals(0, x.base.count("Medicine", 3, 1), "the box");
        assertEquals(0.28, x.pr.moodRooms().get(0).share(), 1e-9, "56 regulars of 200");
        assertEquals(100, Meds.USES.get("Condoms"), "a character's own box");
    }

    @Test
    void aContactPassesItByItsChanceAndACondomCutsItToAFifth() {
        int[] got = new int[2];
        for (int k = 0; k < 2; k++) {
            World x = new World(20000, 300, 0);
            x.house.condoms = k == 1;
            ill(x.house.ill, "Gonorrhoea", 300, 0);
            x.run(1, 2, new Random(7));   // 600 clients
            got[k] = x.clientsIll("Gonorrhoea");
        }
        assertEquals(240, got[0], 45, "600 x 0.4");
        assertEquals(48, got[1], 25, "x 0.2 with a condom");
        World y = new World(20000, 300, 0);
        y.g.leanings.put("brothel", 0);
        ill(y.house.ill, "Gonorrhoea", 300, 0);
        y.run(1, 2, new Random(7));
        assertEquals(0, y.clientsIll("Gonorrhoea"), "a group that shuns it");
    }

    @Test
    void theLaboratoryFindsTheUnknowingTheEyeOnlyWhatShows() {
        for (int tier : new int[]{2, 3}) {
            World x = new World(100, 100, tier);
            ill(x.house.ill, "Gonorrhoea", 40, 20);
            int found = Venereal.check(x.house, x.base, tier, 7, new Random(3));
            assertEquals(tier == 2 ? 20 : 57, found, tier == 2 ? 0 : 5);
            assertEquals(found, x.house.rest.size(), "cured, a week's rest");
            assertEquals(found, x.used(), "a dose a case");
            assertEquals(100 - found, Venereal.serving(x.house));
        }
        World x = new World(100, 100, 3);
        x.base.takeUnits("Medicine", 3, 1, x.stock);
        ill(x.house.ill, "Gonorrhoea", 0, 100);
        int found = Venereal.check(x.house, x.base, 3, 7, new Random(3));
        assertEquals(found, Venereal.off(x.house), "no medicine: off duty until it ends");
        assertEquals(0, Venereal.check(x.house, x.base, 1, 7, new Random(3)), "no doctor's room worth the name");
    }

    @Test
    void theLawsLicenseBanAndTrace() {
        World x = new World(200, 4, 3);
        x.pop.laws.put("brothel", "licensed");
        assertTrue(Venereal.condoms(x.house, x.pop) && Venereal.checks(x.house, x.pop), "both rules always");
        x.pop.laws.put("brothel", "banned");
        x.run(1, 2, new Random(1));
        assertTrue(x.pr.moodRooms().isEmpty());
        World y = new World(200, 40, 3);   // tracing: a case at the doctor's sends him to the house
        y.pop.laws.put("disease", "duty and tracing");
        ill(y.g.ill, "Syphilis", 0, 30);
        ill(y.house.ill, "Syphilis", 40, 0);
        y.run(1, 2, new Random(2));
        assertTrue(y.workersIll("Syphilis") <= 6, "the laboratory finds 95 %: " + y.workersIll("Syphilis"));
        assertEquals(List.of("free", "licensed", "banned"), Society.LAWS.get("brothel"));
        Population pop = new Population();
        Population.Group g = pop.groupOrNew("Families");
        g.heads = 10;
        double was = Society.lawsFavour(pop, "Families", "families", false, false);
        pop.laws.put("brothel", "banned");
        assertEquals(was + 5, Society.lawsFavour(pop, "Families", "families", false, false), 1e-9);
        assertEquals(was + 10, Society.lawsFavour(pop, "Families", "faith", false, false), 1e-9);
        g.leanings.put("brothel", 2);
        assertEquals(was - 5, Society.lawsFavour(pop, "Families", "families", false, false), 1e-9, "its regulars");
    }

    @Test
    void theRoadsBringItHomeAndTheIllCostWorkAndMood() {
        World x = new World(100000, 0, 0);
        x.away.put("Diggers", 50000);
        for (int d = 0; d < 28; d++) x.run(d, d + 1, new Random(d));
        assertEquals(50 * 11.89, x.clientsIll("Gonorrhoea") + x.clientsIll("Syphilis"), 130, "11.89 a 1 000 in four weeks, some over by then");
        World y = new World(100, 0, 0);
        ill(y.g.ill, "Gonorrhoea", 0, 50);
        y.run(1, 2, new Random(4));
        assertEquals(0.5, y.g.illShare, 0.05);
        assertEquals(1 - 0.2 * y.g.illShare, Venereal.work(y.g), 1e-9);
        double line = y.g.moodLines.stream().filter(l -> l.key.equals("ill")).mapToDouble(l -> l.value).sum();
        assertEquals(-5 * y.g.illShare, line, 0.051);
    }

    @Test
    void anUntreatedSyphilisLeavesItsPeopleImmuneAndTheCountsHoldToTheCrew() {
        World x = new World(1000, 0, 0);
        ill(x.g.ill, "Syphilis", 500, 0);
        x.run(0, 700, new Random(5));
        int[] a = Venereal.of(x.g.ill, "Syphilis");
        assertTrue(a[0] + a[1] < 20 && a[3] > 250, a[0] + " ill, " + a[3] + " immune");
        World y = new World(100, 10, 0);
        ill(y.house.ill, "Gonorrhoea", 10, 0);
        y.house.crew.subList(4, 10).clear();
        y.run(1, 2, new Random(6));
        assertTrue(y.workersIll("Gonorrhoea") <= 4, "the moved take theirs along");
    }

    @Test
    void theHousesSheetsLoadTheLaundry() {
        Production pr = new Production();
        pr.people = 50;
        pr.build("Laundry", 1, "Tubs").chargedDay = 1;
        assertEquals(0.7, pr.laundryServed(), 1e-9, "35 of 50");
        Production.Building h = pr.build("Brothel", 1, "House");
        for (int i = 0; i < 4; i++) h.crew.add("w" + i);
        assertEquals(35 / (50 + 4 * 9.8), pr.laundryServed(), 1e-9, "a worker's sheets and towels ~10 people's washing");
    }

    @Test
    void aCharactersEveningIsTheGmsToKnow() {
        World x = new World(100, 4, 0);
        ill(x.house.ill, "Gonorrhoea", 4, 0);
        Character c = new Character();
        String r = "";
        for (int i = 0; i < 60 && Diseases.active(c, "Gonorrhoea") == null; i++) r = Venereal.visit(x.house, c, false, new Random(i));
        assertTrue(r.contains("CAUGHT"), r);
        Diseases.Case k = Diseases.active(c, "Gonorrhoea");
        assertFalse(Venereal.catching(k), "not before it shows");
        k.incubation = 0;
        World y = new World(100, 4, 0);
        for (int i = 0; i < 60 && y.workersIll("Gonorrhoea") == 0; i++) Venereal.visit(y.house, c, false, new Random(i));
        assertEquals(1, y.workersIll("Gonorrhoea"), "he leaves it there");
    }

    @Test
    void theStrainDecidesTheAntibiotic() {
        assertEquals(List.of("ciprofloxacin", "penicillins", "tetracyclines"), Diseases.ALL.get("Gonorrhoea").families());
        for (double strain : new double[]{0.1, 0.9}) for (String f : List.of("ciprofloxacin", "tetracyclines", "penicillins")) {
            Character c = new Character();
            Diseases.Case k = Diseases.infect(c, Diseases.ALL.get("Gonorrhoea"), new Random(1));
            k.incubation = 0;
            k.sev = 0.05;
            k.strain = strain;
            Diseases.treat(c, "Gonorrhoea", "antibiotics", f, 1);
            StringBuilder s = new StringBuilder();
            for (int h = 0; h < 30; h++) { String o = Diseases.hour(c, new Random(h)); if (o != null) s.append(o); c.clock = c.clock + 1; }
            boolean works = f.equals("penicillins") || f.equals("ciprofloxacin") == strain > 0.658;
            assertEquals(works, Diseases.active(c, "Gonorrhoea") == null, f + " on strain " + strain + ": " + s);
        }
    }
}
