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
    static final int TRIPS = Integer.parseInt(System.getenv().getOrDefault("FALLOUTAK_SIM_TRIPS", "20")), PURSE = 3000, OWN = 12;

    record Staff(String name, int people, int animals, int hands, int soldiers, boolean leader) {}

    static final Staff OWN4 = new Staff("4 own", 4, 0, 0, 0, false), ESC = new Staff("4 own + 3 escort", 4, 0, 0, 3, false),
            BIG = new Staff("4 own + 4 animals + 3 escort", 4, 4, 0, 3, false);
    static final List<Staff> STAFF = List.of(OWN4, new Staff("4 own + 4 hired", 4, 0, 4, 0, false), ESC, new Staff("the leader's 6", 6, 0, 0, 0, true));

    /** A row of the store: type, tier, rarity. */
    record Row(String type, int tier, int rarity) {
        int worth() { return Talks.value(type, tier, rarity); }
        String text() { return Base.genericName(type, tier, rarity) + " (" + type + " " + "I II III IV".split(" ")[tier - 1] + " R" + rarity + ")"; }
    }

    /** One trip's plan: where, what is sold (and bought), by whom, on what terms ("outsider", "deal", "stall"), a kind the town lacks. */
    record Case(WorldMap.Place town, Row sell, Row buy, int econ, Staff staff, boolean careless, String terms, String shortOf) {}

    Population pop;
    String escort;
    /** The designed run's routes hold a pass from every power on their way but the escort's own (33rd); the powers they hold. */
    boolean passes;
    java.util.Set<String> passed = new java.util.TreeSet<>();
    /** The last trip's log and the trip (the probe's). */
    List<String> lastLog = new ArrayList<>();
    Caravans.Trip lastTrip;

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
        double gain, days, dead, taxes, tolls, wages, sold, bought, overrun, purse, raided, premium, lost, tollN, keep, fares, hungry, income, cost;

        void add(Out o) {
            tollN += o.tollN; keep += o.keep; fares += o.fares; hungry += o.hungry; income += o.income; cost += o.cost;
            gain += o.gain; days += o.days; dead += o.dead; taxes += o.taxes; tolls += o.tolls; wages += o.wages; sold += o.sold; bought += o.bought;
            overrun += o.overrun; purse += o.purse; raided += o.raided; premium += o.premium; lost += o.lost;
        }

        void div(int n) {
            tollN /= n; keep /= n; fares /= n; hungry /= n; income /= n; cost /= n; gain /= n; days /= n; dead /= n; taxes /= n; tolls /= n; wages /= n; sold /= n; bought /= n; overrun /= n; purse /= n; raided /= n;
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
        o.raided = last.log.stream().anyMatch(x -> x.contains("took what they liked")) ? 1 : 0;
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
        Map<String, Double> hl = Barter.landAt(m, home.i(), home.j());
        StringBuilder out = new StringBuilder("# Caravan simulation (" + TRIPS + " trips a row, fresh markets each, season " + Travel.season + ", escort "
                + Caravans.escortName(escort) + ")\n\ngain = the purse's change + the worth of the goods that came and went, in 9 mm rounds (a round = " + Barter.ROUND + ")\n\n");
        for (WorldMap.Place q : towns(m, new double[][]{{10, 30}, {10, 30}, {30, 60}, {30, 60}, {60, 120}})) {
            Map<String, Double> land;
            try { land = Barter.landAt(m, q.i(), q.j()); } catch (RuntimeException e) { continue; }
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

    // ------------------------------------------------------------------ the designed trades (32nd)
    /** A stop of a designed trip: its town, terms ("outsider", "deal" the leader's, "direct" its producers, "stall"), what is sold and bought. */
    record Stop(String town, String terms, Row sell, Row buy) {}

    /** A designed trip: its stops in order, the rows the base holds for it, the crew, the season, the purse. */
    record Plan(List<Stop> stops, List<Row> stock, Staff staff, int econ, int season, int purse) {}

    /** One trip of a plan (fresh markets): the gain = the purse's change + the worth of the base's rows that came and went. */
    Out run(Plan p, long seed, double[] kg) { return run(p, seed, kg, true); }

    /** One trip; {@code fresh}: from fresh markets (else the markets as the last trip left them, a season's). The gain = the purse's change
     *  + the base's own rows at their worth + what it bought and brought home unsold at what it paid (35th: profit is made by sales). */
    Out run(Plan p, long seed, double[] kg, boolean fresh) {
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.deals.clear();
        if (fresh) plugin.barter.store.markets.clear();
        Travel.season = p.season();
        people();
        List<Row> rows = new ArrayList<>(p.stock());
        for (Stop s : p.stops()) for (Row x : new Row[]{s.sell(), s.buy()}) if (x != null && !rows.contains(x)) rows.add(x);
        for (Ord o : extra) if (!rows.contains(o.row())) rows.add(o.row());
        for (Row x : rows) plugin.base.takeUnits(x.type(), x.tier(), x.rarity(), plugin.base.count(x.type(), x.tier(), x.rarity()));   // each trip from none (34th's probe: the last trip's unsold salt rode out again)
        for (Row x : p.stock()) plugin.base.addUnits(x.type(), x.tier(), x.rarity(), 4000);
        int[] c0 = new int[rows.size()];
        for (int k = 0; k < rows.size(); k++) c0[k] = plugin.base.count(rows.get(k).type(), rows.get(k).tier(), rows.get(k).rarity());
        Staff st = p.staff();
        Caravans.create(plugin, "Sim", "Traders", p.stops().stream().map(Stop::town).toList(), st.people(), st.animals(), 1);
        Caravans.Route r = Caravans.route("Sim");
        r.hands = st.hands();
        if (st.soldiers() > 0) { r.escort = escort; r.soldiers = st.soldiers(); }
        r.purse = p.purse();
        for (Stop s : p.stops()) {
            switch (s.terms()) {
                case "deal" -> { Caravans.Deal d = new Caravans.Deal(); d.economy = p.econ(); Caravans.deals.put(s.town(), d); }
                case "direct" -> Caravans.direct(s.town());
                case "stall" -> Caravans.stall(r, s.town(), 2);
                default -> { }
            }
            if (s.sell() != null) Caravans.order(r, s.town(), s.sell().type(), s.sell().tier(), s.sell().rarity(), true, 4000, s.sell().worth());
            if (s.buy() != null) Caravans.order(r, s.town(), s.buy().type(), s.buy().tier(), s.buy().rarity(), false, 4000, s.buy().worth());
        }
        for (Ord o : extra) Caravans.order(r, o.town(), o.row().type(), o.row().tier(), o.row().rarity(), o.sell(), o.n(), o.limit());
        if (passes)
            for (String pw : Caravans.powersOn(r))
                if (st.soldiers() == 0 || !Caravans.samePower("patrol:" + pw, escort)) { r.passes.put(pw, Caravans.PASS_SHARE); passed.add(pw); }
        Random rnd = new Random(seed);
        Caravans.advance(plugin, 1, rnd);
        Caravans.Trip t = Caravans.tripOf(r);
        if (t == null) return null;
        Out o = new Out();
        o.wages = t.wages;
        double hours = 1;
        Caravans.Trip last = t;
        while (Caravans.tripOf(r) != null && hours < 24 * 150) { last = Caravans.tripOf(r); Caravans.advance(plugin, 6, rnd); hours += 6; }
        o.gain = r.purse - p.purse();
        for (int k = 0; k < rows.size(); k++) {
            Row x = rows.get(k);
            String key = x.type() + "|" + x.tier() + "|" + x.rarity();
            int d = plugin.base.count(x.type(), x.tier(), x.rarity()) - c0[k], nb = last.bought.getOrDefault(key, 0);
            o.gain += d * (p.stock().contains(x) || d < 0 || nb == 0 ? (double) x.worth() : (double) last.paid.getOrDefault(key, 0) / nb);   // bought on the trip: at its cost
        }
        o.keep = last.keep; o.fares = last.fares; o.hungry = last.hungry; o.income = last.income; o.cost = last.spent;
        double soldWorth = 0, boughtWorth = 0, kgBought = 0;
        for (var e : last.sold.entrySet()) { String[] k = e.getKey().split("\\|"); soldWorth += Talks.value(Integer.parseInt(k[1]), Integer.parseInt(k[2])) * (double) e.getValue(); }
        for (var e : last.bought.entrySet()) {
            String[] k = e.getKey().split("\\|");
            boughtWorth += Talks.value(Integer.parseInt(k[1]), Integer.parseInt(k[2])) * (double) e.getValue();
            kgBought += Items.unitKg(k[0], Integer.parseInt(k[1])) * e.getValue();
        }
        kg[0] = kgBought;
        o.taxes = last.taxes; o.tolls = last.tolls;
        o.premium = (last.income - soldWorth) + (boughtWorth - last.spent) + last.taxes;
        o.lost = o.premium - o.taxes - o.tolls - o.wages - o.gain;
        o.days = hours / 24; o.dead = OWN - pop.people.size();
        o.sold = last.sold.values().stream().mapToInt(i -> i).sum(); o.bought = last.bought.values().stream().mapToInt(i -> i).sum();
        o.purse = r.purse - p.purse();
        o.tollN = last.log.stream().filter(x -> x.contains("toll")).count();
        lastLog = new ArrayList<>(last.log);
        lastTrip = last;
        return o;
    }

    /** The mean of a plan over TRIPS seeds; extra[0] the share of trips at a loss, extra[1] the kg bought a trip. */
    Out mean(Plan p, double[] extra) throws java.io.IOException {
        economy(p.econ());
        Out sum = new Out();
        int n = 0, lost = 0;
        double kg = 0;
        for (int k = 0; k < TRIPS; k++) {
            double[] g = new double[1];
            Out o = run(p, 1000L * k + p.econ(), g);
            if (o == null) continue;
            n++; sum.add(o); kg += g[0];
            if (o.gain < 0) lost++;
        }
        if (n == 0) return null;
        extra[0] = (double) lost / n; extra[1] = kg / n;
        sum.div(n);
        return sum;
    }

    static String line(String name, Out o, double[] x) {
        double r = Barter.ROUND;
        return o == null ? "| " + name + " | did not set out |\n" : String.format(Locale.ROOT, "| %s | %.0f | %d %% | %.1f | %.0f | %.0f | %.0f | %.0f | %.0f (%.0f) | %.0f | %.0f |%n", name, o.gain / r,
                Math.round(100 * x[0]), o.days, x[1], o.sold, o.premium / r, o.taxes / r, o.tolls / r, o.tollN, o.wages / r, o.lost / r);
    }

    static final String HEAD = "| plan | gain a trip | trips at a loss | days | kg bought | units sold | premium | taxes | tolls (times) | wages | lost |\n|---|---|---|---|---|---|---|---|---|---|---|\n";

    /**
     * THE DESIGNED TRADES (Marek 12-13, 32nd: *"If you want to sell food, you have to do so in some area where food is poor. Or buy it during
     * harvest and sell during spring."*, *"there is no caravan without pack animals"*, the salt and the communities' advantages *"the most
     * basic premise"*; FALLOUTAK_SIM_DESIGNED set): E. salt bought at its works (or on its road at Linz) and sold in the district; F. the
     * district's Food sold where Food is poor, autumn and spring; G. Food bought from a producer at harvest and sold in spring.
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_DESIGNED", matches = ".+")
    void designed() throws Exception {
        WorldMap m = load();
        WorldMap.Place home = Crews.home();
        Row salt = new Row("Chemicals", 1, 2), food = first("Food");
        List<Staff> crews = List.of(new Staff("4 own + 8 animals", 4, 8, 0, 0, false), new Staff("4 own + 8 animals + 3 escort", 4, 8, 0, 3, false),
                new Staff("10 own + 20 animals + 6 escort", 10, 20, 0, 6, false));
        StringBuilder out = new StringBuilder("# Caravan simulation: the designed trades (32nd; " + TRIPS + " trips a row, a careful planner: never sells under a "
                + "unit's worth nor buys above it; gain a trip in 9 mm rounds; escort " + Caravans.escortName(escort) + "; home " + home.name() + ", untaxed)\n\n");
        out.append("Salt's plenty by its works: ").append(String.join(", ", List.of("Jihlava", "Třešť", "Linz", "Bad Ischl", "Wieliczka", "Praha", "Brno").stream()
                .filter(nm -> m.place(nm) != null).map(nm -> { WorldMap.Place q = m.place(nm); return nm + " " + String.format(Locale.ROOT, "%+.2f", Barter.plenty("Salt", Barter.landAt(m, q.i(), q.j()))); }).toList()))
                .append("; Jihlava's salt market ").append(String.format(Locale.ROOT, "%.0f", Barter.size("Jihlava", "Salt"))).append(" worth\n\n");
        // E. salt in
        List<Stop> district = List.of(new Stop("Třešť", "deal", salt, null), new Stop("Polná", "deal", salt, null), new Stop(home.name(), "deal", salt, null));
        out.append("## E. Salt (Chemicals I R2, 20 a kg) from its works into the district (Economy 100, autumn, a purse of 2 000 rounds; sold at Třešť and Polná on "
                + "their leaders' deals, then at home)\n\n").append(HEAD);
        for (String[] src : new String[][]{{"Bad Ischl", "direct"}, {"Linz", "outsider"}, {"Wieliczka", "direct"}}) {
            if (m.place(src[0]) == null) continue;
            List<Stop> stops = new ArrayList<>();
            stops.add(new Stop(src[0], src[1], null, salt));
            stops.addAll(district);
            for (Staff st : crews) {
                double[] x = new double[2];
                out.append(line(src[0] + " (" + src[1] + "), " + st.name(), mean(new Plan(stops, List.of(), st, 100, 3, 20000), x), x));
            }
            if (src[1].equals("direct")) {   // 33rd: the powers on the way give the salt road a pass for a share of its sales
                passes = true; passed.clear();
                for (Staff st : crews) {
                    double[] x = new double[2];
                    out.append(line(src[0] + " (" + src[1] + "), " + st.name() + ", WITH THE POWERS' PASSES", mean(new Plan(stops, List.of(), st, 100, 3, 20000), x), x));
                }
                passes = false;
                out.append("| (the passes: ").append(String.join(", ", passed.stream().map(Caravans::powerName).toList())).append(", ")
                        .append(Math.round(100 * Caravans.PASS_SHARE)).append(" % of the sales each) |\n");
            }
        }
        // F. Food out to food-poor land
        List<WorldMap.Place> poor = new ArrayList<>();
        for (WorldMap.Place q : m.places) if (q.kind().equals("town") && km(m, home, q) >= 40 && km(m, home, q) <= 200 && Barter.people(q.name()) >= 2000) poor.add(q);
        poor.sort(Comparator.comparingDouble(q -> Barter.plenty("Food", Barter.landAt(m, q.i(), q.j()))));
        poor = poor.subList(0, Math.min(3, poor.size()));
        out.append("\n## F. The district's Food I (20 a kg) sold where Food is poor (the lowest Food plenty within 40-200 km, 2 000 people or more; Economy 100, "
                + "the leader's deal; from the base's stock)\n\n").append(HEAD);
        for (WorldMap.Place q : poor)
            for (int season : new int[]{3, 1})
                for (Staff st : crews.subList(0, 2)) {
                    double[] x = new double[2];
                    out.append(line(String.format(Locale.ROOT, "%s (%.0f km, Food %+.2f, %d people), %s, %s", q.name(), km(m, home, q),
                            Barter.plenty("Food", Barter.landAt(m, q.i(), q.j())), (int) Barter.people(q.name()), WorldMap.SEASONS[season], st.name()),
                            mean(new Plan(List.of(new Stop(q.name(), "deal", food, null)), List.of(food), st, 100, season, 3000), x), x));
                }
        // G. bought at harvest, sold in spring
        WorldMap.Place farm = null;
        for (WorldMap.Place q : m.places)
            if (q.kind().equals("town") && q != home && km(m, home, q) <= 25 && Barter.produced(Barter.landAt(m, q.i(), q.j())).contains("Food")
                    && (farm == null || km(m, home, q) < km(m, home, farm))) farm = q;
        if (farm != null && !poor.isEmpty()) {
            out.append(String.format(Locale.ROOT, "%n## G. Food I bought from %s's farmsteads at harvest (autumn, direct, %.0f km) and sold in spring at %s (the leader's deal)%n%n", farm.name(),
                    km(m, home, farm), poor.get(0).name())).append(HEAD);
            for (Staff st : crews.subList(0, 2)) {
                double[] x1 = new double[2], x2 = new double[2];
                Out a = mean(new Plan(List.of(new Stop(farm.name(), "direct", null, food)), List.of(), st, 100, 3, 6000), x1);
                Out b = mean(new Plan(List.of(new Stop(poor.get(0).name(), "deal", food, null)), List.of(food), st, 100, 1, 3000), x2);
                out.append(line("autumn: buy, " + st.name(), a, x1)).append(line("spring: sell, " + st.name(), b, x2));
                if (a != null && b != null)
                    out.append(String.format(Locale.ROOT, "| the year, %s | %.0f | | %.1f | | | | | | | |%n", st.name(), (a.gain + b.gain) / Barter.ROUND, a.days + b.days));
            }
        }
        Files.writeString(Path.of("build", "caravan-sim-designed.md"), out.toString());
    }

    /** The 34th's question (FALLOUTAK_SIM_PROBE set): why the big caravan earns no more: where its buying and selling stop, more markets, its people's keep. */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_PROBE", matches = ".+")
    void probe() throws Exception {
        WorldMap m = load();
        WorldMap.Place home = Crews.home();
        Row salt = new Row("Chemicals", 1, 2);
        Staff small = new Staff("4 own + 8 animals + 3 escort", 4, 8, 0, 3, false), big = new Staff("10 own + 20 animals + 6 escort", 10, 20, 0, 6, false);
        List<Stop> three = List.of(new Stop("Bad Ischl", "direct", null, salt), new Stop("Třešť", "deal", salt, null), new Stop("Polná", "deal", salt, null),
                new Stop(home.name(), "deal", salt, null));
        List<Stop> five = List.of(new Stop("Bad Ischl", "direct", null, salt), new Stop("Pelhřimov", "deal", salt, null), new Stop("Havlíčkův Brod", "deal", salt, null),
                new Stop("Polná", "deal", salt, null), new Stop("Třešť", "deal", salt, null), new Stop(home.name(), "deal", salt, null));
        StringBuilder out = new StringBuilder("# Probe: the big caravan (34th), salt from Bad Ischl with the powers' passes, Economy 100, autumn\n\n");
        out.append("Salt markets (worth to flood it from lacking to middling): ");
        for (Stop s : five) if (s.sell() != null) out.append(s.town()).append(' ').append(Math.round(Barter.size(s.town(), "Salt"))).append(", ");
        out.append("Bad Ischl ").append(Math.round(Barter.size("Bad Ischl", "Salt"))).append("\n\n");
        passes = true;
        out.append(HEAD.replace("| lost |", "| lost | their keep (a resting day: 3 portions of Food I + 2 l of Water I, 50 a head) | gain with the keep |").replace("|---|---|---|---|---|---|---|---|---|---|---|", "|---|---|---|---|---|---|---|---|---|---|---|---|---|"));
        for (Object[] pl : new Object[][]{{"3 district markets", three}, {"5 district markets", five}})
            for (Staff st : List.of(small, big)) {
                @SuppressWarnings("unchecked") List<Stop> stops = (List<Stop>) pl[1];
                double[] x = new double[2];
                Out o = mean(new Plan(stops, List.of(), st, 100, 3, 20000), x);
                String l = line(pl[0] + ", " + st.name(), o, x);
                double keep = o == null ? 0 : st.people() * o.days * 50 / Barter.ROUND;
                out.append(l.substring(0, l.length() - 1)).append(String.format(Locale.ROOT, " %.0f | %.0f |%n", keep, o == null ? 0 : o.gain / Barter.ROUND - keep));
            }
        double[] x = new double[2];
        run(new Plan(three, List.of(), big, 100, 3, 20000), 0, x);
        out.append(String.format(Locale.ROOT, "%n## One trip's log (seed 0, the big caravan, 3 markets): purse at the start %d, wages %d, spent %d, income %d, tolls %d, taxes %d, cargo home %s, members %d, animals %d%n%n",
                lastTrip.startPurse, lastTrip.wages, lastTrip.spent, lastTrip.income, lastTrip.tolls, lastTrip.taxes, lastTrip.cargo, lastTrip.members.size(), lastTrip.animals));
        for (String s : lastLog) if (!s.contains("let the caravan by")) out.append("- ").append(s).append('\n');
        passes = false;
        Files.writeString(Path.of("build", "caravan-sim-probe.md"), out.toString());
    }

    static final String HEAD35 = "| plan | gain a trip | a day | trips at a loss | days | kg bought | units sold | sold for (net) | bought for | taxes | tolls and pass shares | wages | keep | barges | portions gone without |\n|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|\n";

    static String line35(String name, Out o, double[] x) {
        double r = Barter.ROUND;
        return o == null ? "| " + name + " | did not set out |\n" : String.format(Locale.ROOT, "| %s | %.0f | %.0f | %d %% | %.1f | %.0f | %.0f | %.0f | %.0f | %.0f | %.0f | %.0f | %.0f | %.0f | %.0f |%n", name,
                o.gain / r, o.gain / r / Math.max(1, o.days), Math.round(100 * x[0]), o.days, x[1], o.sold, o.income / r, o.cost / r, o.taxes / r, o.tolls / r, o.wages / r, o.keep / r, o.fares / r, o.hungry);
    }

    /** The purse a salt trip needs, no more (an overrun takes half of it): the salt its room holds at ~10 a kg, 26 days' keep at the
     *  season's clean food prices (a Food III portion ~40 in autumn, ~60 in spring, 37th), the wages, 1 000 for tolls and barges. */
    static int purse(Staff st, int season) {
        int heads = st.people() + st.hands() + st.soldiers();
        return (int) (10 * Caravans.capacity(Kit.room(Menus.pl, "", null, 1), st.people() + st.hands(), st.animals()) + 26 * heads * 4 * (season <= 1 ? 60 : 40)
                + (season <= 1 ? 26 * Caravans.FODDER * st.animals() : 0) + Caravans.wages(st.hands(), st.soldiers(), 26) + 1000);
    }

    /** A season of trips one after another by the same crew (35th: *"more different trips with the same people would be better"*): the
     *  markets carried over, their clock moved by each trip's days; summer, then autumn. {gain, days, trips}. */
    double[] season(List<List<Stop>> roads, Staff st, int weeks, long seed) {
        plugin.barter.store.markets.clear();
        double gain = 0, days = 0;
        int n = 0;
        while (days < weeks * 7.0) {
            List<Stop> road = roads.get(n % roads.size());
            double[] kg = new double[1];
            Out o = run(new Plan(road, List.of(), st, 100, days < 13 * 7 ? 2 : 3, purse(st, 3)), seed + 7919L * n, kg, false);
            if (o == null) break;
            gain += o.gain; days += o.days; n++;
            for (var mk : plugin.barter.store.markets.values()) for (double[] v : mk.values()) v[1] -= o.days / 7;   // the weeks it took
        }
        return new double[]{gain, days, n};
    }

    /**
     * THE 35TH (Marek 12-14): the minimum keep charged (*"That is THE principal issue why long caravans are hard"*), the market's cap = the
     * trip's length (the town's want), the bigger caravan without the bigger escort (*"Bigger caravan should make paying mercenaries less
     * costly, no more."*), the river part of the way, a season of different trips by the same people; unsold salt counted at what it cost
     * (FALLOUTAK_SIM_35 set).
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_35", matches = ".+")
    void the35th() throws Exception {
        WorldMap m = load();
        WorldMap.Place home = Crews.home();
        Row salt = new Row("Chemicals", 1, 2);
        economy(100);
        StringBuilder out = new StringBuilder("# Caravan simulation: the 35th (" + TRIPS + " trips a row; salt bought from the works at Bad Ischl, sold on the leaders' deals; "
                + "the powers' passes; Economy 100; a purse sized to the trip (kept in rounds); gain in 9 mm rounds, unsold salt at what it cost; escort " + Caravans.escortName(escort) + ")\n\n");
        out.append("Salt where it is sold (its plenty; the town's stock-up now, kg; a week's need, kg): ");
        for (String t : List.of("Třešť", "Polná", "Jihlava", "Pelhřimov", "Havlíčkův Brod", "Krems an der Donau", "Linz", "Bad Ischl")) {
            WorldMap.Place q = m.place(t);
            if (q == null) continue;
            double kgUnit = Items.unitKg("Chemicals", 1);
            out.append(String.format(Locale.ROOT, "%s %+.2f, %.0f, %.0f; ", t, Barter.plenty("Salt", Barter.landAt(m, q.i(), q.j())),
                    plugin.barter.room(t, "Salt") * Barter.size(t, "Salt") / salt.worth() * kgUnit, Barter.size(t, "Salt") * Barter.EAT / salt.worth() * kgUnit));
        }
        out.append("\n\n");
        List<Stop> road = List.of(new Stop("Bad Ischl", "direct", null, salt), new Stop("Třešť", "deal", salt, null), new Stop("Polná", "deal", salt, null),
                new Stop(home.name(), "deal", salt, null));
        List<Stop> river = List.of(new Stop("Bad Ischl", "direct", null, salt), new Stop("Linz", "outsider", null, null), new Stop("Krems an der Donau", "outsider", null, null),
                new Stop("Třešť", "deal", salt, null), new Stop("Polná", "deal", salt, null), new Stop(home.name(), "deal", salt, null));
        List<Stop> west = List.of(new Stop("Bad Ischl", "direct", null, salt), new Stop("Pelhřimov", "deal", salt, null), new Stop("Havlíčkův Brod", "deal", salt, null),
                new Stop(home.name(), "deal", salt, null));
        List<Staff> crews = List.of(new Staff("4 own + 8 animals + 3 escort", 4, 8, 0, 3, false), new Staff("4 own + 8 animals", 4, 8, 0, 0, false),
                new Staff("10 own + 20 animals", 10, 20, 0, 0, false), new Staff("10 own + 20 animals + 3 escort", 10, 20, 0, 3, false),
                new Staff("10 own + 20 animals + 6 escort", 10, 20, 0, 6, false));
        passes = true;
        for (String[] season : new String[][]{{"autumn", "3"}, {"spring", "1"}}) {
            out.append("## A. One trip, ").append(season[0]).append(" (the keep charged; the road: Bad Ischl, Třešť, Polná, home; by river: down the Traun to Linz and the Danube to Krems, then the road)\n\n").append(HEAD35);
            for (Object[] pl : new Object[][]{{"road", road}, {"river", river}})
                for (Staff st : crews) {
                    @SuppressWarnings("unchecked") List<Stop> stops = (List<Stop>) pl[1];
                    double[] x = new double[2];
                    int sn = Integer.parseInt(season[1]);
                    out.append(line35(pl[0] + ", " + st.name() + ", purse " + purse(st, sn) / Barter.ROUND, mean(new Plan(stops, List.of(), st, 100, sn, purse(st, sn)), x), x));
                }
            out.append("\n");
        }
        double[] x = new double[2];
        run(new Plan(river, List.of(), crews.get(3), 100, 3, purse(crews.get(3), 3)), 0, x);
        out.append(String.format(Locale.ROOT, "One river trip's log (seed 0, 10 own + 20 animals + 3 escort, autumn): keep %d, barges %d, wages %d, income %d, spent %d%n%n", lastTrip.keep, lastTrip.fares, lastTrip.wages, lastTrip.income, lastTrip.spent));
        for (String l : lastLog) if (l.startsWith("at ") || l.startsWith("by water") || l.contains("hungry") || l.contains("overrun")) out.append("- ").append(l).append('\n');
        out.append("\n## B. A season (summer and autumn, 26 weeks) by the same crew, the markets carried over\n\n| the trips | crew | trips | days | gain | a trip | a day |\n|---|---|---|---|---|---|---|\n");
        for (Staff st : List.of(crews.get(0), crews.get(3)))
            for (Object[] pl : new Object[][]{{"the same road every time", List.of(road)}, {"two different roads in turn (east, west)", List.of(road, west)},
                    {"three: east, west, east by river", List.of(road, west, river)}}) {
                @SuppressWarnings("unchecked") List<List<Stop>> roads = (List<List<Stop>>) pl[1];
                double g = 0, d = 0, n = 0;
                int seeds = Math.max(1, TRIPS / 4);
                for (int k = 0; k < seeds; k++) { double[] r = season(roads, st, 26, 1000L * k); g += r[0]; d += r[1]; n += r[2]; }
                g /= seeds; d /= seeds; n /= seeds;
                out.append(String.format(Locale.ROOT, "| %s | %s | %.1f | %.0f | %.0f | %.0f | %.0f |%n", pl[0], st.name(), n, d, g / Barter.ROUND, g / Barter.ROUND / Math.max(1, n), g / Barter.ROUND / Math.max(1, d)));
            }
        passes = false;
        Files.writeString(Path.of("build", "caravan-sim-35.md"), out.toString());
    }

    /** The season's west road against the east one, one trip each, summer and autumn (FALLOUTAK_SIM_WEST set). */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_WEST", matches = ".+")
    void west() throws Exception {
        WorldMap m = load();
        WorldMap.Place home = Crews.home();
        Row salt = new Row("Chemicals", 1, 2);
        economy(100);
        Staff st = new Staff("10 own + 20 animals + 3 escort", 10, 20, 0, 3, false);
        List<Stop> road = List.of(new Stop("Bad Ischl", "direct", null, salt), new Stop("Třešť", "deal", salt, null), new Stop("Polná", "deal", salt, null),
                new Stop(home.name(), "deal", salt, null));
        List<Stop> west = List.of(new Stop("Bad Ischl", "direct", null, salt), new Stop("Pelhřimov", "deal", salt, null), new Stop("Havlíčkův Brod", "deal", salt, null),
                new Stop(home.name(), "deal", salt, null));
        StringBuilder out = new StringBuilder("# The east and the west salt roads, 10 own + 20 animals + 3 escort\n\n").append(HEAD35);
        passes = true;
        for (int sn : new int[]{2, 3})
            for (Object[] pl : new Object[][]{{"east", road}, {"west", west}}) {
                @SuppressWarnings("unchecked") List<Stop> stops = (List<Stop>) pl[1];
                double[] x = new double[2];
                Caravans.Route probe = null;
                out.append(line35(pl[0] + ", " + WorldMap.SEASONS[sn] + String.format(Locale.ROOT, ", %.0f km", kmOf(m, stops)), mean(new Plan(stops, List.of(), st, 100, sn, purse(st, sn)), x), x));
            }
        passes = false;
        Files.writeString(Path.of("build", "caravan-sim-west.md"), out.toString());
    }

    static double kmOf(WorldMap m, List<Stop> stops) {
        List<WorldMap.Place> ps = new ArrayList<>();
        ps.add(Crews.home());
        for (Stop s : stops) ps.add(m.place(s.town()));
        double km = 0;
        for (int k = 1; k < ps.size(); k++) km += km(m, ps.get(k - 1), ps.get(k));
        return km;
    }

    /** An order beyond the stops' own (the circle's): a town, a row, sell or buy, its limit a unit. */
    record Ord(String town, Row row, boolean sell, int limit, int n) {
        Ord(String town, Row row, boolean sell, int limit) { this(town, row, sell, limit, 6000); }
    }
    List<Ord> extra = new ArrayList<>();

    /**
     * THE CIRCLE (Marek 12-14, 36th: *"Best trade routes are circular, buying and selling something at every part."*; *"Most caravans and
     * travel (and battles) will clearly happen in autumn, when food is cheap"*; FALLOUTAK_SIM_CIRCLE set): Food I bought at home in
     * autumn and sold in the food-poor Alps at Bad Ischl, salt bought there and sold on the way home, down the rivers or by road; against
     * the salt line alone. The towns stock up for the winter (36th).
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_CIRCLE", matches = ".+")
    void circle() throws Exception {
        WorldMap m = load();
        String home = Crews.home().name();
        Row salt = new Row("Chemicals", 1, 2), food = new Row("Food", 3, 1);   // 37th: clean food, the only food the living eat if they can help it
        economy(100);
        Staff st = new Staff("10 own + 20 animals + 3 escort", 10, 20, 0, 3, false);
        StringBuilder out = new StringBuilder("# The circle (36th-37th; the keep in clean Food III): autumn, " + st.name() + ", Economy 100, the powers' passes, the leaders' deals; " + TRIPS
                + " trips a row; gain in 9 mm rounds, what is left at its cost\n\n").append(HEAD35);
        List<Stop> line = List.of(new Stop("Bad Ischl", "direct", null, salt), new Stop("Třešť", "deal", salt, null), new Stop("Polná", "deal", salt, null),
                new Stop(home, "deal", salt, null));
        List<Stop> riverCircle = List.of(new Stop(home, "deal", null, null), new Stop("Bad Ischl", "deal", null, null), new Stop("Linz", "outsider", null, null),
                new Stop("Krems an der Donau", "outsider", null, null), new Stop("Třešť", "deal", null, null), new Stop("Polná", "deal", null, null));
        List<Stop> roadCircle = List.of(new Stop(home, "deal", null, null), new Stop("Bad Ischl", "deal", null, null), new Stop("Třešť", "deal", null, null),
                new Stop("Polná", "deal", null, null));
        List<Stop> fedLine = List.of(new Stop(home, "deal", null, null), new Stop("Bad Ischl", "direct", null, salt), new Stop("Třešť", "deal", salt, null), new Stop("Polná", "deal", salt, null));
        List<Ord> provisions = List.of(new Ord(home, food, false, 45, 1000));   // the keep's clean food for the road, from home's farms
        List<Ord> circleOrders = List.of(new Ord(home, food, false, 45), new Ord("Bad Ischl", food, true, 60), new Ord("Bad Ischl", salt, false, 15),
                new Ord("Krems an der Donau", salt, true, 20), new Ord("Třešť", salt, true, 20), new Ord("Polná", salt, true, 20));
        passes = true;
        for (int sn : new int[]{3, 2}) {
            double[] x = new double[2];
            extra = List.of();
            out.append(line35("the salt line, " + WorldMap.SEASONS[sn], mean(new Plan(line, List.of(), st, 100, sn, purse(st, sn)), x), x));
            extra = provisions;
            x = new double[2];
            out.append(line35("the salt line with clean food from home for the road, " + WorldMap.SEASONS[sn], mean(new Plan(fedLine, List.of(), st, 100, sn, purse(st, sn)), x), x));
            Staff lean = new Staff("3 own + 20 animals + 3 escort", 3, 20, 0, 3, false);
            extra = List.of(new Ord(home, food, false, 45, 300));
            x = new double[2];
            out.append(line35("the salt line, a lean crew (" + lean.name() + ") with its clean food from home, " + WorldMap.SEASONS[sn], mean(new Plan(fedLine, List.of(), lean, 100, sn, purse(lean, sn)), x), x));
            extra = circleOrders;
            x = new double[2];
            out.append(line35("the circle by road: Food out, salt home, " + WorldMap.SEASONS[sn], mean(new Plan(roadCircle, List.of(), st, 100, sn, purse(st, sn)), x), x));
            x = new double[2];
            out.append(line35("the circle down the rivers, " + WorldMap.SEASONS[sn], mean(new Plan(riverCircle, List.of(), st, 100, sn, purse(st, sn)), x), x));
        }
        extra = circleOrders;
        double[] x = new double[2];
        run(new Plan(riverCircle, List.of(), st, 100, 3, purse(st, 3)), 0, x);
        out.append(String.format(Locale.ROOT, "%nOne circle (seed 0, autumn): keep %d, barges %d, wages %d, income %d, spent %d, home with %s%n%n", lastTrip.keep, lastTrip.fares, lastTrip.wages,
                lastTrip.income, lastTrip.spent, lastTrip.cargo));
        for (String l : lastLog) if (l.startsWith("at ") || l.startsWith("by water") || l.contains("hungry") || l.contains("overrun")) out.append("- ").append(l).append('\n');
        extra = List.of();
        passes = false;
        Files.writeString(Path.of("build", "caravan-sim-circle.md"), out.toString());
    }

    /** The plenty of each kind at the towns a circular route could pass (FALLOUTAK_SIM_PLENTY set): plan from the data. */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_PLENTY", matches = ".+")
    void plentyTable() throws Exception {
        WorldMap m = load();
        List<String> kinds = List.of("Food", "Salt", "Water", "Fuel", "Wood", "Metal", "Gear and tools", "Machinery", "Electronics", "Textile", "Medicine", "Seeds", "Livestock");
        StringBuilder out = new StringBuilder("| town | km from home | people | " + String.join(" | ", kinds) + " | its producers |\n|---|---|---|" + "---|".repeat(kinds.size()) + "---|\n");
        for (String t : List.of("Jihlava", "Třešť", "Polná", "Telč", "Žďár nad Sázavou", "Humpolec", "Havlíčkův Brod", "Pelhřimov", "Jindřichův Hradec", "Třeboň", "České Budějovice",
                "Český Krumlov", "Freistadt", "Linz", "Wels", "Gmunden", "Bad Ischl", "Hallein", "Salzburg", "Ybbs an der Donau", "Melk", "Krems an der Donau", "Zwettl", "Horn",
                "Znojmo", "Třebíč", "Moravské Budějovice", "Dačice", "Slavonice", "Wien", "Brno", "Praha", "Kolín", "Tábor")) {
            WorldMap.Place q = m.place(t);
            if (q == null) { out.append("| ").append(t).append(" | not on the map |\n"); continue; }
            Map<String, Double> l = Barter.landAt(m, q.i(), q.j());
            out.append(String.format(Locale.ROOT, "| %s | %.0f | %d |", t, km(m, Crews.home(), q), (int) Barter.people(t)));
            for (String k : kinds) out.append(String.format(Locale.ROOT, " %+.2f |", Barter.plenty(k, l)));
            out.append(' ').append(String.join(", ", Barter.produced(l))).append(" |\n");
        }
        Files.writeString(Path.of("build", "caravan-sim-plenty.md"), out.toString());
    }

    /** The hostile meetings expected on a straight leg, by who makes them (the leg's walk, `Caravans.legHazards`'s sum split by kind). */
    static Map<String, Double> hostiles(WorldMap m, WorldMap.Place a, WorldMap.Place z) {
        Map<String, Double> by = new java.util.TreeMap<>();
        double fi = a.i() + 0.5, fj = a.j() + 0.5, ti = z.i() + 0.5, tj = z.j() + 0.5, km = m.km(fi, fj, ti, tj);
        int n = Math.max(1, (int) Math.ceil(km));
        double dt = Crews.walkHours(km / n);
        for (int k = 0; k < n; k++) {
            int i = (int) Math.floor(fi + (ti - fi) * (k + 0.5) / n), j = (int) Math.floor(fj + (tj - fj) * (k + 0.5) / n);
            if (!m.inside(i, j)) continue;
            for (WorldMap.Row row : m.table(i, j, Travel.season, true)) if (row.fight() > 0) by.merge(row.kind().name(), row.fight() * dt, Double::sum);
        }
        return by;
    }

    /**
     * 138 (Marek 12-16, 76th: *"depends on what territory would they need to pass through. Every raider or radiation area makes the route
     * worse and less likely do be do for little markup"*; *"please try to check/simulate it"*): the roads from the Tier III holders' seats
     * to Jihlava as the game walks them (FALLOUTAK_SIM_REACH set). Each leg's hostile meetings by who makes them, its patrols' tolls and
     * customs posts; then trips there and back by three crews, summer and autumn, carrying CARGO units of Machinery III that they never
     * sell (the goods at risk): the units lost to raiders' tolls and overruns, overrun, the dead, the days, the keep, the tolls, the wages
     * (every sum in worth). Writes build/caravan-sim-reach.md and build/caravan-reach.json (the Lore's
     * `_tools/fallout_reach.py` reads it).
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_REACH", matches = ".+")
    void reach() throws Exception {
        WorldMap m = load();
        WorldMap.Place home = Crews.home();
        String[][] roads = {{"Salt depot: D1 Velký Beranov", "the D1 tribe"}, {"Pelhřimov", "the Pirates; a region town"}, {"Třebíč", "a region town"},
                {"Žďár nad Sázavou", "the Airmen; a region town"}, {"Světlá nad Sázavou", "a region town"}, {"Dačice", "a region town"}, {"Hlinsko", "a region town"},
                {"Jindřichův Hradec", "a region town"}, {"Čáslav", "a region town"}, {"Dukovany NPP", "the Dukovanites"}, {"Třešť", "no holder: a control"}};
        List<Staff> crews = List.of(new Staff("2 own + 2 animals", 2, 2, 0, 0, false), new Staff("4 own + 4 animals", 4, 4, 0, 0, false),
                new Staff("4 own + 4 animals + 3 escort", 4, 4, 0, 3, false));
        Row mach = new Row("Machinery", 3, 1);
        final int CARGO = 40;
        StringBuilder md = new StringBuilder("# The roads to Jihlava (138, the 76th): " + TRIPS + " trips a row there and back carrying " + CARGO + " Machinery III never sold; escort "
                + Caravans.escortName(escort) + "; sums in worth (a 9 mm round " + Barter.ROUND + ")\n\n"
                + "| road | km | season | hostile meetings a leg | by whom (a leg) | patrol tolls a leg | customs posts a leg | crew | units lost of " + CARGO + " | overrun | dead a trip | days | keep | tolls | wages |\n"
                + "|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|\n");
        StringBuilder js = new StringBuilder("{\"round\": " + Barter.ROUND + ", \"keepDay\": " + Talks.keepDay() + ", \"foodIII\": " + Talks.value("Food", 3, 1)
                + ", \"tollHead\": " + Tolls.flat(1, 0) + ", \"customs\": " + Caravans.CUSTOMS + ", \"outsiderTax\": " + Caravans.OUTSIDER_TAX
                + ", \"machIII\": " + mach.worth() + ", \"cargo\": " + CARGO + ", \"trips\": " + TRIPS + ", \"roads\": [");
        boolean firstRoad = true;
        for (String[] rd : roads) {
            WorldMap.Place q = m.place(rd[0]);
            if (q == null) { md.append("| ").append(rd[0]).append(" | not on the map |\n"); continue; }
            double km = km(m, home, q);
            js.append(firstRoad ? "" : ",").append(String.format(Locale.ROOT, "\n {\"to\": \"%s\", \"who\": \"%s\", \"km\": %.2f, \"seasons\": {", rd[0], rd[1], km));
            firstRoad = false;
            boolean firstSeason = true;
            for (int sn : new int[]{2, 3}) {
                Travel.season = sn;
                double[] h = Caravans.legHazards(home.i() + 0.5, home.j() + 0.5, q.i() + 0.5, q.j() + 0.5);
                Map<String, Double> by = hostiles(m, home, q);
                StringBuilder who = new StringBuilder(), whoJs = new StringBuilder();
                by.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(4).forEach(e -> {
                    who.append(who.length() == 0 ? "" : ", ").append(String.format(Locale.ROOT, "%s %.0f %%", e.getKey(), 100 * (1 - Math.exp(-e.getValue()))));
                    whoJs.append(whoJs.length() == 0 ? "" : ", ").append(String.format(Locale.ROOT, "\"%s\": %.4f", e.getKey().replace("\"", "'"), e.getValue()));
                });
                js.append(firstSeason ? "" : ",").append(String.format(Locale.ROOT, "\n  \"%s\": {\"hostile\": %.4f, \"patrols\": %.4f, \"posts\": %.4f, \"by\": {%s}, \"crews\": {",
                        WorldMap.SEASONS[sn], h[0], h[1], h[2], whoJs));
                firstSeason = false;
                boolean firstCrew = true;
                for (Staff st : crews) {
                    economy(100);
                    extra = List.of(new Ord(rd[0], mach, true, 100 * mach.worth(), CARGO));   // carried there and never sold
                    Out o = new Out();
                    int n = 0;
                    double lostUnits = 0;
                    for (int k = 0; k < TRIPS; k++) {
                        double[] g = new double[1];
                        Out one = run(new Plan(List.of(new Stop(rd[0], "outsider", null, null)), List.of(mach), st, 100, sn, purse(st, sn)), 1000L * k + 100, g);
                        if (one == null) continue;
                        n++; o.add(one);
                        lostUnits += 4000 - plugin.base.count("Machinery", 3, 1);
                    }
                    extra = List.of();
                    if (n == 0) { md.append("| ").append(rd[0]).append(" | ").append(st.name()).append(" did not set out |\n"); continue; }
                    o.div(n);
                    lostUnits /= n;
                    md.append(String.format(Locale.ROOT, "| %s (%s) | %.0f | %s | %.0f %% | %s | %.1f | %.2f | %s | %.1f | %.0f %% | %.2f | %.1f | %.0f | %.0f | %.0f |%n", rd[0], rd[1], km,
                            WorldMap.SEASONS[sn], 100 * (1 - Math.exp(-h[0])), who, h[1], h[2], st.name(), lostUnits, 100 * o.overrun, o.dead, o.days, o.keep, o.tolls, o.wages));
                    js.append(firstCrew ? "" : ",").append(String.format(Locale.ROOT, "\n   \"%s\": {\"people\": %d, \"animals\": %d, \"escort\": %d, \"lost\": %.3f, \"overrun\": %.4f, \"dead\": %.4f, \"days\": %.3f, \"keep\": %.1f, \"tolls\": %.1f, \"wages\": %.1f, \"hungry\": %.2f}",
                            st.name(), st.people(), st.animals(), st.soldiers(), lostUnits, o.overrun, o.dead, o.days, o.keep, o.tolls, o.wages, o.hungry));
                    firstCrew = false;
                }
                js.append("}}");
            }
            js.append("}}");
        }
        js.append("\n]}\n");
        Files.writeString(Path.of("build", "caravan-sim-reach.md"), md.toString());
        Files.writeString(Path.of("build", "caravan-reach.json"), js.toString());
    }
}
