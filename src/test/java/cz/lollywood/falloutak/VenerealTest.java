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

        void run(int from, int to, Random rnd) { for (int d = from; d < to; d++) Venereal.day(pr, pop, List.of(g), base, d, rnd); }

        int workersIll(String germ) { int[] a = Venereal.of(house.ill, germ); return a[0] + a[1] + a[2]; }

        int clientsIll(String germ) { int[] a = Venereal.of(g.ill, germ); return a[0] + a[1]; }

        int used() { return stock - base.count("Medicine", 3, 1); }
    }

    /** The probe behind `04b` §7's table (FALLOUTAK_SIM_VD set): the shelter's 116 with 4 workers and a caravan of 3 that stops in two towns every
     *  second week, and a town's 2 000 with 26 workers and 60 people on the roads; a policy a thread. "half": condoms every other day (the surveyed
     *  houses used some). */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_VD", matches = ".+")
    void probe() {
        List<String[]> policies = List.of(new String[]{"no rules", "", "free", "voluntary", "3"}, new String[]{"no rules, no infirmary", "", "free", "voluntary", "0"},
                new String[]{"checks by the eye (Infirmary II)", "k", "free", "voluntary", "2"}, new String[]{"checks in the laboratory (III)", "k", "free", "voluntary", "3"},
                new String[]{"no rules, an Infirmary IV", "", "free", "voluntary", "4"}, new String[]{"checks at an Infirmary IV", "k", "free", "voluntary", "4"},
                new String[]{"condoms half the time", "h", "free", "voluntary", "3"}, new String[]{"condoms", "c", "free", "voluntary", "3"},
                new String[]{"licensed (both)", "", "licensed", "voluntary", "3"}, new String[]{"duty to be treated", "", "free", "duty to be treated", "3"},
                new String[]{"duty and tracing", "", "free", "duty and tracing", "3"}, new String[]{"banned", "", "banned", "voluntary", "3"});
        for (int[] size : new int[][]{{116, 4, 3, 200, 3}, {2000, 26, 60, 24, 5}})
            policies.parallelStream().map(p -> cell(p, size)).toList().forEach(System.out::println);
    }

    /** One policy's cell: the last of its years counted (the immunity takes years to settle). */
    private static String cell(String[] p, int[] size) {
        int runs = size[3], last = 365 * (size[4] - 1);
        double[] w = new double[2], c = new double[2];
        double med = 0, any = 0, caught = 0;
        for (int r = 0; r < runs; r++) {
            World x = new World(size[0], size[1], Integer.parseInt(p[4]));
            x.house.condoms = p[1].contains("c");
            x.house.checks = p[1].contains("k");
            x.pop.laws.put("brothel", p[2]);
            x.pop.laws.put("disease", p[3]);
            Random rnd = new Random(100 + r);
            Map<String, Venereal.Town> towns = new LinkedHashMap<>();
            Map<String, Map<String, int[]>> carried = new LinkedHashMap<>();
            int before = 0;
            for (int d = 0; d < last + 365; d++) {
                if (d == last) before = x.used();
                if (p[1].contains("h")) x.house.condoms = d % 2 == 0;
                x.run(d, d + 1, rnd);
                if (size[2] > 0 && (d % 14 == 4 || d % 14 == 8))
                    caught += Venereal.evening("T" + d % 14, Venereal.town(towns, "T" + d % 14, 2000, "free", 550 + d, 550 + d, rnd), x.pop, Map.of(x.g, size[2]), carried, rnd).size() * (d >= last ? 1 : 0);
                if (d % 14 == 12) Venereal.home(x.pop, carried);
                if (d < last) continue;
                for (int i = 0; i < 2; i++) { String m = Venereal.GERMS.get(i).name(); w[i] += x.workersIll(m); c[i] += x.clientsIll(m); }
                if (Venereal.sum(x.house.ill) + Venereal.sum(x.g.ill) > 0) any++;
            }
            med += x.used() - before;
        }
        double n = runs * 365.0;
        return String.format(Locale.ROOT, "VD %d: %-33s workers %5.1f %% gon %5.1f %% syph | clients %5.2f %% %5.2f %% | Medicine III a year %.0f | days with a case %.0f %% | brought home a year %.1f", size[0], p[0],
                100 * w[0] / n / size[1], 100 * w[1] / n / size[1], 100 * c[0] / n / size[0], 100 * c[1] / n / size[0], med / runs, 100 * any / n, caught / runs);
    }

    /** The fit of a town's workers (FALLOUTAK_SIM_TOWN set): their share of the people against the surveyed workers (gonorrhoea 24 %, syphilis 14 %). */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_TOWN", matches = ".+")
    void towns() {
        for (double w : new double[]{0.006, 0.009, 0.012, 0.015, 0.02, 0.03}) for (double y : new double[]{1.5, 6}) town(2000, w, y);
        Character c = new Character();
        java.util.Arrays.fill(c.base, 5);
        System.out.println("VD average body: resistance " + Diseases.resistance(c));
    }

    private static void town(int people, double workers, double y) {
        int runs = 120;
        double[] s = java.util.stream.IntStream.range(0, runs).parallel().mapToObj(r -> {
            Venereal.Town t = new Venereal.Town();
            t.people = people;
            t.workers = workers;
            t.day = 3000 - Math.round(365 * y);
            Random rnd = new Random(r);
            Venereal.town(new LinkedHashMap<>(Map.of("T", t)), "T", people, "free", t.day, 0, rnd);
            Venereal.join(t.g, people, Venereal.PREWAR, rnd);
            Venereal.town(new LinkedHashMap<>(Map.of("T", t)), "T", people, "free", 3000, 0, rnd);
            int[] g = Venereal.of(t.house, "Gonorrhoea"), x = Venereal.of(t.house, "Syphilis"), cg = Venereal.of(t.ill, "Gonorrhoea");
            double n = t.b.crew.size();
            return new double[]{(g[0] + g[1]) / n, (x[0] + x[1]) / n, g[0] + g[1] > 0 ? 1 : 0, x[0] + x[1] > 0 ? 1 : 0, (cg[0] + cg[1]) / (double) people};
        }).reduce(new double[5], (a, b) -> { double[] o = new double[5]; for (int i = 0; i < 5; i++) o[i] = a[i] + b[i]; return o; });
        System.out.printf(Locale.ROOT, "VD town %d, workers %.1f %%, %.1f years: workers gon %.0f %%, syph %.0f %%; towns with it %.0f %%, %.0f %%; the people's gon %.1f %%%n",
                people, 100 * workers, y, 100 * s[0] / runs, 100 * s[1] / runs, 100 * s[2] / runs, 100 * s[3] / runs, 100 * s[4] / runs);
    }

    private static void ill(Map<String, int[]> m, String germ, int unknowing, int felt) { int[] a = Venereal.of(m, germ); a[0] = unknowing; a[1] = felt; }

    @Test
    void theHousesRuleIsNoCondomNoServiceAndABoxServesAHundred() {
        World x = new World(200, 4, 3);
        x.house.condoms = true;
        x.base.takeUnits("Medicine", 3, 1, x.stock);
        assertTrue(Venereal.day(x.pr, x.pop, List.of(x.g), x.base, 1, new Random(1)).get(0).contains("no condoms"));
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
            int found = Venereal.check(x.house, x.pop, List.of(x.g), x.base, tier, 7, new Random(3));
            assertEquals(tier == 2 ? 20 : 57, found, tier == 2 ? 0 : 5);
            assertEquals(found, x.house.rest.size(), "cured, a week's rest");
            assertEquals(found, x.used(), "a dose a case");
            assertEquals(100 - found, Venereal.serving(x.house));
        }
        World x = new World(100, 100, 3);
        x.base.takeUnits("Medicine", 3, 1, x.stock);
        ill(x.house.ill, "Gonorrhoea", 0, 100);
        int found = Venereal.check(x.house, x.pop, List.of(x.g), x.base, 3, 7, new Random(3));
        assertEquals(found, Venereal.off(x.house), "no medicine: off duty until it ends");
        assertEquals(0, Venereal.check(x.house, x.pop, List.of(x.g), x.base, 1, 7, new Random(3)), "no doctor's room worth the name");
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
    void withNobodyIllNobodyCatchesIt() {   // the 187th: "there must be someone to catch it from first. The diseases should not appear from nothing."
        World x = new World(2000, 60, 0);
        x.run(0, 730, new Random(11));
        assertEquals(0, Venereal.sum(x.house.ill) + Venereal.sum(x.g.ill), "two years, no case");
        Character c = new Character();
        for (int i = 0; i < 300; i++) assertEquals("nothing passed", Venereal.visit(x.house, x.pop, c, false, new Random(i)));
        Venereal.Town clean = new Venereal.Town();   // a town where nobody has it
        clean.people = 2000;
        clean.day = 400;
        Map<String, Venereal.Town> towns = new LinkedHashMap<>(Map.of("Clean", clean));
        Venereal.Town t = Venereal.town(towns, "Clean", 2000, "free", 400, 400, new Random(1));
        assertSame(clean, t);
        assertTrue(Venereal.evening("Clean", t, x.pop, Map.of(x.g, 500), new LinkedHashMap<>(), new Random(2)).isEmpty());
        assertEquals(0, Venereal.sum(t.ill) + Venereal.sum(t.house) + Venereal.sum(x.g.ill));
    }

    @Test
    void aTownsIllWorkersGiveItToThoseWhoStopThereAndTheyBringItHome() {
        World x = new World(2000, 0, 0);
        Venereal.Town t = new Venereal.Town();
        t.people = 2000;
        t.day = 10;
        Map<String, Venereal.Town> towns = new LinkedHashMap<>(Map.of("Ill", t));
        Venereal.town(towns, "Ill", 2000, "free", 10, 10, new Random(1));
        ill(t.house, "Gonorrhoea", t.b.crew.size(), 0);
        Map<String, Map<String, int[]>> carried = new LinkedHashMap<>();
        List<String> said = Venereal.evening("Ill", t, x.pop, Map.of(x.g, 1500), carried, new Random(3));
        assertEquals(1, said.size());
        assertTrue(said.get(0).startsWith("Ill: ") && said.get(0).contains("of the Diggers caught gonorrhoea from a worker of its house"), said.get(0));
        assertEquals(0, x.clientsIll("Gonorrhoea"), "not at home yet");
        int[] c = carried.get("Diggers").get("Gonorrhoea");
        double room = 2.0 * t.b.crew.size() / (Venereal.adults(t.pop, t.g) / 7.0);
        assertEquals(1500 * room / 7 * 0.4, c[0] + c[1], 20, "each goes as the townsfolk do, 0.4 a contact");
        Venereal.home(x.pop, carried);
        assertEquals(c[0] + c[1], x.clientsIll("Gonorrhoea"));
        assertTrue(carried.isEmpty());
        assertTrue(Venereal.evening("Ill", Venereal.town(towns, "Ill", 2000, "banned", 10, 10, new Random(1)), x.pop, Map.of(x.g, 1500), carried, new Random(3)).isEmpty(), "its law bans the house");
        Diplomacy.FactionSystem sy = new Diplomacy.FactionSystem();
        sy.government = "council";
        assertEquals("free", Venereal.townLaw(null));
        assertEquals("free", Venereal.townLaw(sy));
        sy.government = "theocracy";
        assertEquals("banned", Venereal.townLaw(sy));
        sy.laws.put("brothel", "licensed");
        assertEquals("licensed", Venereal.townLaw(sy));
        t.day = 10;
        Venereal.town(towns, "Ill", 2000, "licensed", 38, 38, new Random(1));
        assertEquals(38, t.day);
        int[] h = Venereal.of(t.house, "Gonorrhoea");
        assertTrue(h[0] + h[1] <= 1 && h[2] > 0, "four weekly checks: those found stay off duty");
    }

    @Test
    void aTownStartsWithEuropesShareAndThoseWhoJoinBringWhatTheirPlaceHas() {
        World x = new World(0, 0, 0);
        int[] got = Venereal.join(x.g, 1_000_000, Venereal.PREWAR, new Random(1));
        double adults = 1_000_000 * (1 - Shifts.CHILDREN);
        assertEquals(0.003, got[0] / adults, 0.0003);
        assertEquals(0.0011, got[1] / adults, 0.0002);
        assertEquals(0.0005, got[2] / adults, 0.0001);
        assertEquals(got[0], x.clientsIll("Gonorrhoea"));
        assertArrayEquals(new int[3], Venereal.join(x.g, 1000, new double[3], new Random(1)), "from a place with nobody ill");
        Venereal.Town t = Venereal.town(new LinkedHashMap<>(), "T", 50000, "free", 1000, 0, new Random(4));
        assertEquals(Venereal.QUARTER, t.people);
        assertEquals(26, t.b.crew.size(), "1.3 %");
        ill(t.ill, "Syphilis", 100, 63);
        assertEquals(163.0 / Venereal.adults(t.pop, t.g), Venereal.share(t)[1], 1e-9);
    }

    @Test
    void theResistanceDecidesTheContact() {   // the 187th: "disease resistance should affect chance to catch the illness"
        Character five = new Character();
        java.util.Arrays.fill(five.base, 5);
        assertEquals(Venereal.AVERAGE, Venereal.resistance(five), 0.005, "an average body");
        assertEquals(1, Venereal.takes(Venereal.AVERAGE), 1e-9, "the found chance");
        assertEquals(0, Venereal.takes(1), 1e-9);
        int[] got = new int[3];
        double[] res = {0.29, 0.645, 1};
        for (int k = 0; k < 3; k++) {
            World x = new World(20000, 300, 0);
            x.g.resistance = res[k];
            ill(x.house.ill, "Gonorrhoea", 300, 0);
            x.run(1, 2, new Random(7));
            got[k] = x.clientsIll("Gonorrhoea");
        }
        assertEquals(240, got[0], 45);
        assertEquals(120, got[1], 35, "half as often at 64.5 %");
        assertEquals(0, got[2], "a body that cannot fall ill");
        World y = new World(100, 4, 0);   // the workers by their own group's
        y.house.crew.clear();
        for (int i = 1; i <= 4; i++) y.house.crew.add(Population.headId("Diggers", i));
        y.g.resistance = 0.7;
        assertEquals(0.7, Venereal.resistance(y.house, y.pop), 1e-9);
        assertEquals(Venereal.AVERAGE, Venereal.resistance((Character) null), 1e-9);
        Character weak = new Character(), tough = new Character();
        weak.base[Rules.E] = 1;
        tough.base[Rules.E] = 10;
        assertTrue(Venereal.resistance(tough) > Venereal.resistance(weak) + 0.4);
        int[] c = new int[2];
        World z = new World(100, 4, 0);
        ill(z.house.ill, "Gonorrhoea", 4, 0);
        for (int k = 0; k < 2; k++) for (int i = 0; i < 400; i++) {
            Character p = new Character();
            p.base[Rules.E] = k == 0 ? 1 : 10;
            Venereal.visit(z.house, z.pop, p, false, new Random(i));
            if (Diseases.active(p, "Gonorrhoea") != null) c[k]++;
        }
        assertTrue(c[0] > 1.5 * c[1] && c[1] > 0, c[0] + " and " + c[1]);
    }

    @Test
    void anInfirmaryIVFindsAndRemovesEveryCase() {   // the 187th: "Infirmary IV should also be able to remove it"
        World x = new World(100, 100, 4);
        x.base.takeUnits("Medicine", 3, 1, x.stock);
        ill(x.house.ill, "Gonorrhoea", 40, 20);
        ill(x.house.ill, "Syphilis", 10, 0);
        assertEquals(70, Venereal.check(x.house, x.pop, List.of(x.g), x.base, 4, 7, new Random(3)));
        assertEquals(0, Venereal.sum(x.house.ill));
        assertEquals(100, Venereal.serving(x.house), "back the same day, no dose");
        for (int tier = 1; tier <= 4; tier++) {
            Character c = new Character();
            Diseases.infect(c, Diseases.ALL.get("Gonorrhoea"), new Random(1));
            Diseases.infect(c, Diseases.ALL.get("Syphilis"), new Random(1)).incubation = 0;
            World y = new World(10, 0, tier);
            String r = Venereal.checkUp(c, y.base, tier, new Random(5));
            if (tier < 3) { assertTrue(r.startsWith("!")); assertEquals(2, c.diseases.size()); continue; }
            assertTrue(c.diseases.isEmpty(), r);
            assertEquals(tier == 3 ? 2 : 0, y.used(), "a III's doses, a IV's none");
        }
        Character c = new Character();
        Diseases.infect(c, Diseases.ALL.get("Syphilis"), new Random(1));
        World y = new World(10, 0, 3);
        y.base.takeUnits("Medicine", 3, 1, y.stock);
        assertTrue(Venereal.checkUp(c, y.base, 3, new Random(5)).contains("no Medicine III"));
        assertEquals(1, c.diseases.size());
        assertEquals("nothing found", Venereal.checkUp(new Character(), y.base, 4, new Random(5)));
    }

    @Test
    void theIllCostWorkAndMood() {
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
        for (int i = 0; i < 60 && Diseases.active(c, "Gonorrhoea") == null; i++) r = Venereal.visit(x.house, x.pop, c, false, new Random(i));
        assertTrue(r.contains("CAUGHT"), r);
        Diseases.Case k = Diseases.active(c, "Gonorrhoea");
        assertFalse(Venereal.catching(k), "not before it shows");
        k.incubation = 0;
        World y = new World(100, 4, 0);
        for (int i = 0; i < 60 && y.workersIll("Gonorrhoea") == 0; i++) Venereal.visit(y.house, y.pop, c, false, new Random(i));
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
