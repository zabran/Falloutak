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
 * makes money"*; 31st: *"Where is the next part we are losing money?"*). Not a test: it runs only when FALLOUTAK_SIM_MAP names a world
 * map (the GM's own, never in this repository) and writes its tables to build/. Each trip starts from fresh markets; a smart planner
 * never sells a unit below its worth (after the town's tax) nor buys one above it; a careless one takes any price up to three times the
 * worth. The gain is the purse's change plus the goods' worth that came and went, in 9 mm rounds; it splits into the premium (what the
 * trade got above the goods' worth, before the tax), the taxes, the tolls, the wages and what raiders and attacks took.
 */
@EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_MAP", matches = ".+")
class CaravanSim extends MockGame {

    static final List<String> KINDS = List.of("Food", "Water", "Fuel", "Wood", "Salvage", "Metal", "Stone and glass", "Textile", "Medicine",
            "Seeds", "Livestock");
    static final int TRIPS = Integer.parseInt(System.getenv().getOrDefault("FALLOUTAK_SIM_TRIPS", "20")), PURSE = 3000, OWN = 8;

    record Staff(String name, int people, int animals, int hands, int soldiers, boolean leader) {}

    static final Staff OWN4 = new Staff("4 own", 4, 0, 0, 0, false), ESC = new Staff("4 own + 3 escort", 4, 0, 0, 3, false),
            BIG = new Staff("4 own + 4 animals + 3 escort", 4, 4, 0, 3, false);
    static final List<Staff> STAFF = List.of(OWN4, new Staff("4 own + 4 hired", 4, 0, 4, 0, false), ESC, new Staff("the leader's 6", 6, 0, 0, 0, true));

    /** A row of the store: type, tier, rarity. */
    record Row(String type, int tier, int rarity) {
        int worth() { return Talks.value(tier, rarity); }
        String text() { return Base.genericName(type, tier, rarity) + " (" + type + " " + "I II III IV".split(" ")[tier - 1] + " R" + rarity + ")"; }
    }

    /** One trip's plan: where, what is sold (and bought), by whom, on what terms ("outsider", "deal", "stall"), a kind the town lacks. */
    record Case(WorldMap.Place town, Row sell, Row buy, int econ, Staff staff, boolean careless, String terms, String shortOf) {}

    Population pop;
    String escort;

    @AfterEach
    void noSim() {
        Barter.MARKET_SCALE = 1;
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.weatherSet = false; Travel.safe.clear();
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.deals.clear(); Caravans.file = null;
    }

    WorldMap load() throws java.io.IOException {
        WorldMap m;
        try (Reader rd = Files.newBufferedReader(Path.of(System.getenv("FALLOUTAK_SIM_MAP")))) { m = WorldMap.read(rd); }
        Arena.use = world;
        Travel.use(m);
        Travel.weather = "clear";
        Travel.weatherSet = true;
        Caravans.file = null;
        for (WorldMap.Kind k : m.kinds.values()) if (k.key().startsWith("patrol:") && Arena.faction(k.key()) != null) { escort = k.key(); break; }
        if (escort == null) for (WorldMap.Kind k : m.kinds.values()) if (k.key().startsWith("patrol:")) { escort = k.key(); break; }
        return m;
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

    static Row first(String type) { int[] t = CaravansTest.tr(type); return new Row(type, t[0], t[1]); }

    static double km(WorldMap m, WorldMap.Place a, WorldMap.Place b) { return m.km(a.i() + 0.5, a.j() + 0.5, b.i() + 0.5, b.j() + 0.5); }

    /** The outcome of a trip (every sum in worth). */
    static final class Out {
        double gain, days, dead, taxes, tolls, wages, sold, bought, overrun, purse, raided, premium, lost;

        void add(Out o) {
            gain += o.gain; days += o.days; dead += o.dead; taxes += o.taxes; tolls += o.tolls; wages += o.wages; sold += o.sold; bought += o.bought;
            overrun += o.overrun; purse += o.purse; raided += o.raided; premium += o.premium; lost += o.lost;
        }

        void div(int n) {
            gain /= n; days /= n; dead /= n; taxes /= n; tolls /= n; wages /= n; sold /= n; bought /= n; overrun /= n; purse /= n; raided /= n;
            premium /= n; lost /= n;
        }
    }

    /** One trip of a case; null if it did not set out. */
    Out trip(Case c, long seed) {
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.deals.clear();
        plugin.barter.store.markets.clear();
        String town = c.town().name();
        if (c.shortOf() != null) plugin.barter.store.markets.computeIfAbsent(town, k -> new java.util.LinkedHashMap<>()).put(c.shortOf(), new double[]{-1, Barter.week()});
        people();
        Row s = c.sell(), b = c.buy();
        plugin.base.addUnits(s.type(), s.tier(), s.rarity(), 4000);
        int s0 = plugin.base.count(s.type(), s.tier(), s.rarity()), b0 = b == null ? 0 : plugin.base.count(b.type(), b.tier(), b.rarity());
        Staff st = c.staff();
        Caravans.create(plugin, "Sim", "Traders", List.of(town), st.people(), st.animals(), 1);
        Caravans.Route r = Caravans.route("Sim");
        if (st.leader()) { r.leader = town; Caravans.deals.put(town, new Caravans.Deal()); }
        if (c.terms().equals("deal")) { Caravans.Deal d = new Caravans.Deal(); d.economy = c.econ(); Caravans.deals.put(town, d); }   // the same people's Economy: the 50 alone
        if (c.terms().equals("stall")) Caravans.stall(r, town, 2);
        r.hands = st.hands();
        if (st.soldiers() > 0) { r.escort = escort; r.soldiers = st.soldiers(); }
        r.purse = PURSE;
        Caravans.order(r, town, s.type(), s.tier(), s.rarity(), true, 2000, c.careless() ? 1 : s.worth());
        if (b != null) Caravans.order(r, town, b.type(), b.tier(), b.rarity(), false, 2000, c.careless() ? 3 * b.worth() : b.worth());
        Random rnd = new Random(seed);
        Caravans.advance(plugin, 1, rnd);
        Caravans.Trip t = Caravans.tripOf(r);
        if (t == null) return null;
        Out o = new Out();
        o.wages = t.wages;
        double hours = 1;
        Caravans.Trip last = t;
        while (Caravans.tripOf(r) != null && hours < 24 * 90) { last = Caravans.tripOf(r); Caravans.advance(plugin, 6, rnd); hours += 6; }
        int ds = plugin.base.count(s.type(), s.tier(), s.rarity()) - s0, db = b == null ? 0 : plugin.base.count(b.type(), b.tier(), b.rarity()) - b0;
        if (b != null && b.equals(s)) db = 0;
        o.gain = (r.purse - PURSE) + ds * (double) s.worth() + (b == null ? 0 : db * (double) b.worth());
        double soldWorth = 0, boughtWorth = 0;
        for (var e : last.sold.entrySet()) { String[] k = e.getKey().split("\\|"); soldWorth += Talks.value(Integer.parseInt(k[1]), Integer.parseInt(k[2])) * (double) e.getValue(); }
        for (var e : last.bought.entrySet()) { String[] k = e.getKey().split("\\|"); boughtWorth += Talks.value(Integer.parseInt(k[1]), Integer.parseInt(k[2])) * (double) e.getValue(); }
        o.taxes = last.taxes; o.tolls = last.tolls;
        o.premium = (last.income - soldWorth) + (boughtWorth - last.spent) + last.taxes;
        o.lost = o.premium - o.taxes - o.tolls - o.wages - o.gain;
        o.days = hours / 24; o.dead = OWN - pop.people.size();
        o.sold = last.sold.values().stream().mapToInt(i -> i).sum(); o.bought = last.bought.values().stream().mapToInt(i -> i).sum();
        o.overrun = last.log.stream().anyMatch(x -> x.contains("overrun")) ? 1 : 0;
        o.raided = last.log.stream().anyMatch(x -> x.contains("a quarter of the goods")) ? 1 : 0;
        o.purse = r.purse - PURSE;
        return o;
    }

    /** The mean of a case over TRIPS seeds; losses[0] = the share of trips at a loss. */
    Out mean(Case c, double[] losses) throws java.io.IOException {
        economy(c.econ());
        Out sum = new Out();
        int n = 0, lost = 0;
        for (int k = 0; k < TRIPS; k++) {
            Out o = trip(c, 1000L * k + c.econ());
            if (o == null) continue;
            n++; sum.add(o);
            if (o.gain < 0) lost++;
        }
        losses[0] = n == 0 ? Double.NaN : (double) lost / n;
        if (n == 0) return null;
        sum.div(n);
        return sum;
    }

    static String cell(Out o, double loss) { return o == null ? " - |" : String.format(Locale.ROOT, " %.0f (%d %%) |", o.gain / Barter.ROUND, Math.round(100 * loss)); }

    /** The towns nearest the given distances. */
    static List<WorldMap.Place> towns(WorldMap m, double[][] bands) {
        WorldMap.Place home = Crews.home();
        List<WorldMap.Place> all = new ArrayList<>();
        for (WorldMap.Place q : m.places) if (q.kind().equals("town") && q != home) all.add(q);
        all.sort(Comparator.comparingDouble(q -> km(m, home, q)));
        List<WorldMap.Place> pick = new ArrayList<>();
        for (double[] band : bands)
            for (WorldMap.Place q : all) {
                double km = km(m, home, q);
                if (km >= band[0] && km < band[1] && !pick.contains(q)) { pick.add(q); break; }
            }
        return pick;
    }

    /** The first run (30th): the land's own gaps, a planner per town; every crew and Economy. */
    @Test
    void simulate() throws Exception {
        WorldMap m = load();
        WorldMap.Place home = Crews.home();
        Map<String, Double> hl = Forage.grounds(m, home.i(), home.j());
        StringBuilder out = new StringBuilder("# Caravan simulation (" + TRIPS + " trips a row, fresh markets each, season " + Travel.season + ", escort "
                + Caravans.escortName(escort) + ")\n\ngain = the purse's change + the worth of the goods that came and went, in 9 mm rounds (a round = " + Barter.ROUND + ")\n\n");
        for (WorldMap.Place q : towns(m, new double[][]{{10, 30}, {10, 30}, {30, 60}, {30, 60}, {60, 120}})) {
            Map<String, Double> land;
            try { land = Forage.grounds(m, q.i(), q.j()); } catch (RuntimeException e) { continue; }
            String sell = KINDS.stream().filter(k -> Production.TYPES.get(k) != null).min(Comparator.comparingDouble(k -> gap(k, land, hl))).orElseThrow();
            String buy = KINDS.stream().filter(k -> Production.TYPES.get(k) != null).max(Comparator.comparingDouble(k -> gap(k, land, hl))).orElseThrow();
            out.append(String.format(Locale.ROOT, "## %s, %.0f km, %d people (sells %s, buys %s)%n%n| Economy | who goes | planner | gain a trip | trips at a loss | premium | taxes | tolls | wages | lost |%n|---|---|---|---|---|---|---|---|---|---|%n",
                    q.name(), km(m, home, q), (int) Barter.people(q.name()), sell, buy));
            for (int econ : new int[]{50, 100, 150, 200})
                for (Staff st : STAFF)
                    for (boolean careless : new boolean[]{false, true}) {
                        if (careless && (st.hands() > 0 || st.soldiers() > 0 || st.leader())) continue;
                        double[] l = new double[1];
                        Out o = mean(new Case(q, first(sell), first(buy), econ, st, careless, "outsider", null), l);
                        if (o == null) { out.append("| ").append(econ).append(" | ").append(st.name()).append(" | - | did not set out |\n"); continue; }
                        double r = Barter.ROUND;
                        out.append(String.format(Locale.ROOT, "| %d | %s | %s | %.0f | %d %% | %.0f | %.0f | %.0f | %.0f | %.0f |%n", econ, st.name(), careless ? "careless" : "smart",
                                o.gain / r, Math.round(100 * l[0]), o.premium / r, o.taxes / r, o.tolls / r, o.wages / r, o.lost / r));
                    }
            out.append('\n');
        }
        Files.writeString(Path.of("build", "caravan-sim.md"), out.toString());
    }

    /**
     * The 31st's fixes (FALLOUTAK_SIM_FIXES set): raiders weigh the caravan, the markets by the towns' people, the deal's prepared prices
     * and the stall; A. Food into a town short of it; B. where the gain goes; C. what pays (the goods by their worth a kg); D. a good the far
     * town lacks (salt), by distance.
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_FIXES", matches = ".+")
    void fixes() throws Exception {
        WorldMap m = load();
        WorldMap.Place home = Crews.home();
        double r = Barter.ROUND;
        String[] terms = {"outsider", "deal", "stall"};
        String[] termsName = {"an outsider (they start it: −50)", "the leader's deal (prepared prices: 0)", "a 2-day stall (the customers start it: +50)"};
        StringBuilder out = new StringBuilder("# Caravan simulation: the 31st's fixes (" + TRIPS + " trips a cell; a careful planner; gain a trip in 9 mm rounds, "
                + "the share of trips at a loss; escort " + Caravans.escortName(escort) + ")\n\nThe built rules: raiders weigh the caravan; each town's market by its people "
                + "(Food 25 worth a head); the deal's prepared prices; the stall. The deal here is made by the caravan's own Economy (its 50 alone).\n\n");
        List<WorldMap.Place> near = towns(m, new double[][]{{10, 30}, {30, 60}});
        Row food = first("Food");
        out.append("## A. Food I sold into a town short of Food\n\n");
        for (WorldMap.Place q : near) {
            out.append(String.format(Locale.ROOT, "### %s, %.0f km, %d people (its Food market %.0f worth)%n%n| Economy | who goes | %s |%n|---|---|---|---|---|%n",
                    q.name(), km(m, home, q), (int) Barter.people(q.name()), Barter.size(q.name(), "Food"), String.join(" | ", termsName)));
            for (int econ : new int[]{100, 150, 200})
                for (Staff st : List.of(OWN4, ESC, BIG)) {
                    StringBuilder row = new StringBuilder("| " + econ + " | " + st.name() + " |");
                    for (String tm : terms) { double[] l = new double[1]; row.append(cell(mean(new Case(q, food, null, econ, st, false, tm, "Food"), l), l[0])); }
                    out.append(row).append('\n');
                }
            out.append('\n');
        }
        out.append("## B. Where the gain goes (Economy 100, Food I into the short town; a trip's mean in rounds)\n\n| town | who goes | terms | units sold | premium (before tax) | taxes | tolls | wages | lost to raiders and attacks | gain |\n|---|---|---|---|---|---|---|---|---|---|\n");
        for (WorldMap.Place q : near)
            for (Staff st : List.of(OWN4, ESC, BIG))
                for (String tm : terms) {
                    double[] l = new double[1];
                    Out o = mean(new Case(q, food, null, 100, st, false, tm, "Food"), l);
                    if (o == null) continue;
                    out.append(String.format(Locale.ROOT, "| %s | %s | %s | %.0f | %.0f | %.0f | %.0f | %.0f | %.0f | %.0f |%n", q.name(), st.name(), tm, o.sold, o.premium / r, o.taxes / r,
                            o.tolls / r, o.wages / r, o.lost / r, o.gain / r));
                }
        List<Row> goods = List.of(food, new Row("Chemicals", 1, 2), first("Textile"), first("Metal"), new Row("Medicine", 2, 1), new Row("Food", 3, 2));
        WorldMap.Place mid = near.get(near.size() - 1);
        out.append(String.format(Locale.ROOT, "%n## C. What pays: each good into %s (%.0f km) where it is short, Economy 100, the deal / the stall%n%n| good | worth a kg | %s | %s | %s |%n|---|---|---|---|---|%n",
                mid.name(), km(m, home, mid), OWN4.name(), ESC.name(), BIG.name()));
        for (Row g : goods) {
            StringBuilder row = new StringBuilder(String.format(Locale.ROOT, "| %s | %.0f |", g.text(), g.worth() / Items.unitKg(g.type(), g.tier())));
            for (Staff st : List.of(OWN4, ESC, BIG)) {
                double[] l1 = new double[1], l2 = new double[1];
                Out a = mean(new Case(mid, g, null, 100, st, false, "deal", g.type()), l1), b = mean(new Case(mid, g, null, 100, st, false, "stall", g.type()), l2);
                row.append(String.format(Locale.ROOT, " %s / %s |", a == null ? "-" : String.format(Locale.ROOT, "%.0f", a.gain / r), b == null ? "-" : String.format(Locale.ROOT, "%.0f", b.gain / r)));
            }
            out.append(row).append('\n');
        }
        Row salt = new Row("Chemicals", 1, 2);
        out.append("\n## D. Salt (Chemicals I R2) into a town that lacks it, by distance (Economy 100, " + BIG.name() + "; the deal | the stall; days a trip)\n\n| town | km | people | the deal | the stall | days |\n|---|---|---|---|---|---|\n");
        for (WorldMap.Place q : towns(m, new double[][]{{10, 30}, {30, 60}, {60, 120}, {120, 250}})) {
            double[] l1 = new double[1], l2 = new double[1];
            Out a = mean(new Case(q, salt, null, 100, BIG, false, "deal", "Chemicals"), l1), b = mean(new Case(q, salt, null, 100, BIG, false, "stall", "Chemicals"), l2);
            out.append(String.format(Locale.ROOT, "| %s | %.0f | %d |%s%s %.1f |%n", q.name(), km(m, home, q), (int) Barter.people(q.name()), cell(a, l1[0]), cell(b, l2[0]),
                    b == null ? Double.NaN : b.days));
        }
        Files.writeString(Path.of("build", "caravan-sim-fixes.md"), out.toString());
    }
}
