package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * THE CARAVAN SIMULATION (Marek 12-13, 30th: *"please, try to simulate a few caravans if they have reasonable returns and if they even
 * makes money"*). Not a test: it runs only when FALLOUTAK_SIM_MAP names a world map (the GM's own, never in this repository) and writes
 * its tables to build/caravan-sim.md. Each trip starts from fresh markets; a smart planner sells at each town the kind scarcest there
 * against home and buys the one most plentiful there, never a unit below (selling) or above (buying) its worth; a careless one takes any
 * price up to three times the worth. The gain is the purse's change plus the goods' worth that came and went, in 9 mm rounds.
 */
@EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_MAP", matches = ".+")
class CaravanSim extends MockGame {

    static final List<String> KINDS = List.of("Food", "Water", "Fuel", "Wood", "Salvage", "Metal", "Stone and glass", "Textile", "Medicine",
            "Seeds", "Livestock");
    static final int TRIPS = Integer.parseInt(System.getenv().getOrDefault("FALLOUTAK_SIM_TRIPS", "20")), PURSE = 2000, OWN = 8;

    record Staff(String name, int people, int hands, int soldiers, boolean leader) {}

    static final List<Staff> STAFF = List.of(new Staff("4 own", 4, 0, 0, false), new Staff("4 own + 4 hired", 4, 4, 0, false),
            new Staff("4 own + 3 escort", 4, 0, 3, false), new Staff("the leader's 6", 6, 0, 0, true));

    Population pop;
    String escort;

    @AfterEach
    void noSim() {
        Caravans.RAIDERS_WEIGH = false; Barter.MARKET_SIZE = 400;
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.weatherSet = false; Travel.safe.clear();
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.deals.clear(); Caravans.file = null;
    }

    void people() {
        pop = plugin.roster.pop;
        pop.people.clear();
        pop.groups.clear();
        Population.Group g = new Population.Group();
        g.name = "Traders";
        pop.groups.add(g);
        for (int k = 1; k <= OWN; k++) {
            Population.Person p = new Population.Person();
            p.name = "Trader" + k; p.group = "Traders"; p.activity = "Idling"; p.hp = 30; p.hpMax = 30;
            pop.people.add(p);
        }
    }

    void economy(int target) throws java.io.IOException {
        Character sb = Character.sample("Traders");
        sb.name = "Traders";
        sb.unspentSkillPoints = 0;
        int idx = Rules.skillIndex("Economy");
        for (int k = 0; k < 6 && Math.round(sb.skill("Economy")) != target; k++) sb.points[idx] += (int) (target - Math.round(sb.skill("Economy")));
        plugin.store.saveNpc("Traders", sb);
    }

    static double gap(String kind, Map<String, Double> there, Map<String, Double> home) { return Barter.plenty(kind, there) - Barter.plenty(kind, home); }

    /** One trip; returns {gain in worth, days, dead, taxes, tolls, wages, sold units, bought units, overrun 0/1}. */
    double[] trip(WorldMap.Place town, String sell, String buy, int econ, Staff st, boolean careless, long seed) {
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.deals.clear();
        plugin.barter.store.markets.clear();
        people();
        int[] s = CaravansTest.tr(sell), b = CaravansTest.tr(buy);
        int ws = Talks.value(s[0], s[1]), wb = Talks.value(b[0], b[1]);
        plugin.base.addUnits(sell, s[0], s[1], 2000);
        int s0 = plugin.base.count(sell, s[0], s[1]), b0 = plugin.base.count(buy, b[0], b[1]);
        Caravans.create(plugin, "Sim", "Traders", List.of(town.name()), st.people, 2, 1);
        Caravans.Route r = Caravans.route("Sim");
        if (st.leader) { r.leader = town.name(); Caravans.deals.put(town.name(), new Caravans.Deal()); }
        r.hands = st.hands;
        if (st.soldiers > 0) { r.escort = escort; r.soldiers = st.soldiers; }
        r.purse = PURSE;
        Caravans.order(r, town.name(), sell, s[0], s[1], true, 400, careless ? 1 : ws);
        Caravans.order(r, town.name(), buy, b[0], b[1], false, 400, careless ? 3 * wb : wb);
        Random rnd = new Random(seed);
        Caravans.advance(plugin, 1, rnd);
        Caravans.Trip t = Caravans.tripOf(r);
        if (t == null) return null;
        int wages = t.wages;
        double hours = 1;
        Caravans.Trip last = t;
        while (Caravans.tripOf(r) != null && hours < 24 * 90) { last = Caravans.tripOf(r); Caravans.advance(plugin, 6, rnd); hours += 6; }
        boolean overrun = last.log.stream().anyMatch(x -> x.contains("overrun"));
        int ds = plugin.base.count(sell, s[0], s[1]) - s0, db = plugin.base.count(buy, b[0], b[1]) - b0;
        if (sell.equals(buy)) db = 0;
        double gain = (r.purse - PURSE) + ds * (double) ws + db * (double) wb;
        boolean raided = last.log.stream().anyMatch(x -> x.contains("a quarter of the goods"));
        return new double[]{gain, hours / 24, OWN - pop.people.size(), last.taxes, last.tolls, wages, last.sold.values().stream().mapToInt(i -> i).sum(),
                last.bought.values().stream().mapToInt(i -> i).sum(), overrun ? 1 : 0, r.purse - PURSE, raided ? 1 : 0};
    }

    @Test
    void simulate() throws Exception {
        WorldMap m;
        try (Reader rd = Files.newBufferedReader(Path.of(System.getenv("FALLOUTAK_SIM_MAP")))) { m = WorldMap.read(rd); }
        Arena.use = world;
        Travel.use(m);
        Travel.weather = "clear";
        Travel.weatherSet = true;
        Caravans.file = null;
        WorldMap.Place home = Crews.home();
        for (WorldMap.Kind k : m.kinds.values()) if (k.key().startsWith("patrol:") && Arena.faction(k.key()) != null) { escort = k.key(); break; }
        if (escort == null) for (WorldMap.Kind k : m.kinds.values()) if (k.key().startsWith("patrol:")) { escort = k.key(); break; }
        Map<String, Double> hl = Forage.grounds(m, home.i(), home.j());
        List<WorldMap.Place> towns = new ArrayList<>();
        for (WorldMap.Place q : m.places) if (q.kind().equals("town") && q != home) towns.add(q);
        towns.sort(Comparator.comparingDouble(q -> m.km(home.i() + 0.5, home.j() + 0.5, q.i() + 0.5, q.j() + 0.5)));
        List<WorldMap.Place> pick = new ArrayList<>();
        double[][] bands = {{10, 30}, {10, 30}, {30, 60}, {30, 60}, {60, 120}};
        for (double[] band : bands)
            for (WorldMap.Place q : towns) {
                double km = m.km(home.i() + 0.5, home.j() + 0.5, q.i() + 0.5, q.j() + 0.5);
                if (km >= band[0] && km < band[1] && !pick.contains(q)) { pick.add(q); break; }
            }
        StringBuilder out = new StringBuilder("# Caravan simulation (" + TRIPS + " trips a row, fresh markets each, season " + Travel.season + ", escort "
                + Caravans.escortName(escort) + ")\n\n");
        out.append("gain = the purse's change + the worth of the goods that came and went, in 9 mm rounds (a round = ").append(Barter.ROUND).append(")\n\n");
        for (WorldMap.Place q : pick) {
            Map<String, Double> land;
            try { land = Forage.grounds(m, q.i(), q.j()); } catch (RuntimeException e) { continue; }
            String sell = KINDS.stream().filter(k -> Production.TYPES.get(k) != null).min(Comparator.comparingDouble(k -> gap(k, land, hl))).orElseThrow();
            String buy = KINDS.stream().filter(k -> Production.TYPES.get(k) != null).max(Comparator.comparingDouble(k -> gap(k, land, hl))).orElseThrow();
            double km = m.km(home.i() + 0.5, home.j() + 0.5, q.i() + 0.5, q.j() + 0.5);
            out.append(String.format(Locale.ROOT, "## %s, %.0f km (sells %s: plenty there %+.2f vs home %+.2f; buys %s: %+.2f vs %+.2f)%n%n", q.name(), km,
                    sell, Barter.plenty(sell, land), Barter.plenty(sell, hl), buy, Barter.plenty(buy, land), Barter.plenty(buy, hl)));
            out.append("| Economy | who goes | planner | gain a trip (mean) | of it the purse | worst | trips at a loss | days | sold / bought units | taxes | tolls | wages | own dead a trip | overrun | raiders' quarter |\n");
            out.append("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|\n");
            for (int econ : new int[]{50, 100, 150, 200})
                for (Staff st : STAFF)
                    for (boolean careless : new boolean[]{false, true}) {
                        if (careless && (st.hands > 0 || st.soldiers > 0 || st.leader)) continue;
                        economy(econ);
                        double[] sum = new double[11];
                        double worst = Double.MAX_VALUE;
                        int n = 0, losses = 0;
                        for (int k = 0; k < TRIPS; k++) {
                            double[] x = trip(q, sell, buy, econ, st, careless, 1000L * k + econ);
                            if (x == null) continue;
                            n++;
                            for (int i = 0; i < 11; i++) sum[i] += x[i];
                            worst = Math.min(worst, x[0]);
                            if (x[0] < 0) losses++;
                        }
                        if (n == 0) { out.append("| ").append(econ).append(" | ").append(st.name).append(" | - | did not set out |\n"); continue; }
                        double r = Barter.ROUND;
                        out.append(String.format(Locale.ROOT, "| %d | %s | %s | %.0f | %.0f | %.0f | %d %% | %.1f | %.0f / %.0f | %.0f | %.0f | %.0f | %.2f | %d %% | %d %% |%n", econ, st.name,
                                careless ? "careless" : "smart", sum[0] / n / r, sum[9] / n / r, worst / r, Math.round(100.0 * losses / n), sum[1] / n, sum[6] / n, sum[7] / n,
                                sum[3] / n / r, sum[4] / n / r, sum[5] / n / r, sum[2] / n, Math.round(100 * sum[8] / n), Math.round(100 * sum[10] / n)));
                    }
            out.append('\n');
        }
        Path f = Path.of("build", "caravan-sim.md");
        Files.writeString(f, out.toString());
        System.out.println(out);
    }

    /** The fixes side by side (FALLOUTAK_SIM_VARIANTS set): as built; raiders weigh the caravan; and with markets 10 and 25 times bigger. */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_VARIANTS", matches = ".+")
    void variants() throws Exception {
        WorldMap m;
        try (Reader rd = Files.newBufferedReader(Path.of(System.getenv("FALLOUTAK_SIM_MAP")))) { m = WorldMap.read(rd); }
        Arena.use = world;
        Travel.use(m);
        Travel.weather = "clear";
        Travel.weatherSet = true;
        Caravans.file = null;
        WorldMap.Place home = Crews.home();
        for (WorldMap.Kind k : m.kinds.values()) if (k.key().startsWith("patrol:") && Arena.faction(k.key()) != null) { escort = k.key(); break; }
        Map<String, Double> hl = Forage.grounds(m, home.i(), home.j());
        List<WorldMap.Place> towns = new ArrayList<>();
        for (WorldMap.Place q : m.places) if (q.kind().equals("town") && q != home) towns.add(q);
        towns.sort(Comparator.comparingDouble(q -> m.km(home.i() + 0.5, home.j() + 0.5, q.i() + 0.5, q.j() + 0.5)));
        List<WorldMap.Place> pick = new ArrayList<>();
        for (double[] band : new double[][]{{10, 30}, {30, 60}, {60, 120}, {90, 160}})
            for (WorldMap.Place q : towns) {
                double km = m.km(home.i() + 0.5, home.j() + 0.5, q.i() + 0.5, q.j() + 0.5);
                if (km >= band[0] && km < band[1] && !pick.contains(q)) { pick.add(q); break; }
            }
        String[] names = {"as built", "raiders weigh", "+ market 4000", "+ market 10000"};
        StringBuilder out = new StringBuilder("# Caravan simulation: the fixes (" + TRIPS + " trips a cell, a careful planner; gain a trip in 9 mm rounds, the share of trips at a loss)\n\n");
        for (WorldMap.Place q : pick) {
            Map<String, Double> land;
            try { land = Forage.grounds(m, q.i(), q.j()); } catch (RuntimeException e) { continue; }
            String sell = KINDS.stream().filter(k -> Production.TYPES.get(k) != null).min(Comparator.comparingDouble(k -> gap(k, land, hl))).orElseThrow();
            String buy = KINDS.stream().filter(k -> Production.TYPES.get(k) != null).max(Comparator.comparingDouble(k -> gap(k, land, hl))).orElseThrow();
            double km = m.km(home.i() + 0.5, home.j() + 0.5, q.i() + 0.5, q.j() + 0.5);
            out.append(String.format(Locale.ROOT, "## %s, %.0f km (sells %s, buys %s)%n%n| Economy | who goes | %s |%n|---|---|---|---|---|---|%n", q.name(), km, sell, buy, String.join(" | ", names)));
            for (int econ : new int[]{100, 150, 200})
                for (Staff st : List.of(STAFF.get(0), STAFF.get(2), STAFF.get(3))) {
                    StringBuilder row = new StringBuilder("| " + econ + " | " + st.name + " |");
                    for (int v = 0; v < names.length; v++) {
                        Caravans.RAIDERS_WEIGH = v >= 1;
                        Barter.MARKET_SIZE = v == 2 ? 4000 : v == 3 ? 10000 : 400;
                        economy(econ);
                        double sum = 0;
                        int n = 0, losses = 0;
                        for (int k = 0; k < TRIPS; k++) {
                            double[] x = trip(q, sell, buy, econ, st, false, 1000L * k + econ);
                            if (x == null) continue;
                            n++; sum += x[0];
                            if (x[0] < 0) losses++;
                        }
                        row.append(n == 0 ? " - |" : String.format(Locale.ROOT, " %.0f (%d %%) |", sum / n / Barter.ROUND, Math.round(100.0 * losses / n)));
                    }
                    out.append(row).append('\n');
                }
            out.append('\n');
        }
        Caravans.RAIDERS_WEIGH = false;
        Barter.MARKET_SIZE = 400;
        Files.writeString(Path.of("build", "caravan-sim-variants.md"), out.toString());
    }
}
