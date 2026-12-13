package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 113, THE TRADE ROUTES (Marek 12-13, 27th: *"they need logistics (some people to transfer the good over some road preferably using a
 * vehicle and being armed for defence) + agreement of both sides + to actually be profitable, they need to sell goods that are more
 * expensive in the place and buy cheaper goods in the place at the time they get there ... the measure, timing and rate are also
 * important."*; 28th: the journey *"agreed"*, *"since the caravan passes through other places, it can sell and buy at more than one
 * place"*, *"they can also buy and sell in bigger trading route"*, without vehicles first, the ambush *"settled by the plugin from the
 * guards' strength"*) [mine, EXAMPLE unless quoted]:
 * <ul>
 *   <li>a ROUTE is the plan: its towns in order from the base, what to sell and buy at each (a row of the base's store, how many, the
 *   lowest price a unit is sold at, the highest one is bought at), the group whose idle people go (porters and guards in one: each
 *   carries {@value #PERSON_KG} kg and fights), the pack animals ({@value #ANIMAL_KG} kg each), how often it sets out, and its purse of
 *   9 mm rounds (the currency) to buy with; its ledger keeps each trip;</li>
 *   <li>a CARAVAN is one trip: it takes the goods to sell from the base's store (as much as it can carry) and the purse, walks a crew's
 *   {@value #DAY_KM} km a day from town to town, rolls the danger every 4 hours where it is on the road (the crews' rule: a hostile group
 *   spotted in time is kept away from, one not spotted falls on it and the fight goes by both sides' strength; overrun, it loses half its
 *   goods and purse and turns home; raiders who talk take a quarter), and trades at each town on the town's market (the barter's
 *   prices and walk: the group's Economy against the town's traders, the land, the market, the season; each unit moves the market);
 *   home, the goods go into the base's store and the purse back to the route;</li>
 *   <li>time moves with the GM's Pass time, as the crews' and the base's.</li>
 * </ul>
 */
final class Caravans {
    private Caravans() {}

    static final double DAY_KM = Crews.DAY_KM, PERSON_KG = 25, ANIMAL_KG = 100, WEEK_H = 168;
    static final String ACTIVITY = "caravan";
    static final int MAX_LEDGER = 12, MAX_STOPS = 6;

    /** An order at a stop: a row of the store, sell or buy, how many, the limit a unit (the lowest sold at, the highest bought at). */
    static final class Order {
        String stop = "", type = "";
        int tier = 1, rarity = 1, n, limit;
        boolean sell;

        String row() { return type + "|" + tier + "|" + rarity; }

        String text() { return (sell ? "sell " : "buy ") + n + " x " + Base.genericName(type, tier, rarity) + " at " + stop + (sell ? ", at least " : ", at most ") + Barter.money(limit) + " each"; }
    }

    static final class Route {
        String id = "", name = "", group = "";
        List<String> stops = new ArrayList<>();
        int people = 1, animals, every = 1;
        /** Hours since it last set out (it sets out when it reaches {@code every} weeks). */
        double since = Double.MAX_VALUE / 4;
        boolean active = true;
        List<Order> orders = new ArrayList<>();
        int purse;
        List<String> ledger = new ArrayList<>();
    }

    static final class Trip {
        String route = "", group = "";
        List<String> members = new ArrayList<>(), path = new ArrayList<>();
        int leg, animals, purse, startPurse;
        /** The leg's ends (sector centres) and its hours, the hours walked on it. */
        double fi, fj, ti, tj, legHours, walked, hazard, window, clock;
        Map<String, Integer> cargo = new LinkedHashMap<>();
        Map<String, Integer> sold = new LinkedHashMap<>(), bought = new LinkedHashMap<>();
        int income, spent;
        List<String> log = new ArrayList<>();
    }

    static final List<Route> routes = new ArrayList<>();
    static final List<Trip> trips = new ArrayList<>();
    static Path file;
    static int next = 1;

    // ------------------------------------------------------------------ state
    static void load(Path dataFolder) {
        file = dataFolder.resolve("caravans.json");
        routes.clear();
        trips.clear();
        next = 1;
        if (!Files.isRegularFile(file)) return;
        try {
            JsonObject o = JsonParser.parseString(Store.readText(file)).getAsJsonObject();
            Route[] r = new Gson().fromJson(o.get("routes"), Route[].class);
            if (r != null) routes.addAll(List.of(r));
            Trip[] t = new Gson().fromJson(o.get("trips"), Trip[].class);
            if (t != null) trips.addAll(List.of(t));
            if (o.has("next")) next = o.get("next").getAsInt();
        } catch (Exception e) { /* a broken file: no routes */ }
    }

    static void save() {
        if (file == null) return;
        JsonObject o = new JsonObject();
        o.add("routes", new Gson().toJsonTree(routes));
        o.add("trips", new Gson().toJsonTree(trips));
        o.addProperty("next", next);
        Store.save(file, o);
    }

    static Route route(String id) { for (Route r : routes) if (r.id.equals(id) || r.name.equalsIgnoreCase(id)) return r; return null; }

    static Trip tripOf(Route r) { for (Trip t : trips) if (t.route.equals(r.id)) return t; return null; }

    // ------------------------------------------------------------------ the plan
    static String create(FalloutakPlugin pl, String name, String group, List<String> stops, int people, int animals, int every) {
        if (Travel.map == null || Crews.home() == null) return "! no world map is loaded";
        if (name == null || name.isBlank() || route(name) != null) return "! a new route needs a name of its own";
        if (pl.roster.statblock(group) == null) return "! " + group + " has no statblock (the GM's /npc)";
        if (stops.isEmpty() || stops.size() > MAX_STOPS) return "! 1 to " + MAX_STOPS + " towns";
        for (String s : stops) if (Travel.map.place(s) == null) return "! no such place: " + s;
        if (people < 1 || animals < 0 || every < 1) return "! at least one person, and every week or more";
        Route r = new Route();
        r.id = "route" + next++;
        r.name = name.trim();
        r.group = pl.roster.pop.group(group) != null ? pl.roster.pop.group(group).name : group;
        for (String s : stops) r.stops.add(Travel.map.place(s).name());
        r.people = people; r.animals = animals; r.every = every;
        routes.add(r);
        save();
        return "The route " + r.name + ": " + Crews.home().name() + " - " + String.join(" - ", r.stops) + " - home, " + people + " of " + r.group
                + (animals > 0 ? " and " + animals + " pack animals" : "") + ", every " + every + " week" + (every == 1 ? "" : "s") + " (" + Math.round(km(r)) + " km).";
    }

    static String order(Route r, String stop, String type, int tier, int rarity, boolean sell, int n, int limit) {
        if (!r.stops.contains(stop)) return "! " + stop + " is not on the route";
        if (Production.TYPES.get(type) == null) return "! no such type: " + type;
        if (tier < 1 || tier > 3 || rarity < 1 || rarity > 4 || n < 1 || limit < 1) return "! tier I-III, rarity 1-4, at least one, a price of 1 or more";
        Order o = new Order();
        o.stop = stop; o.type = type; o.tier = tier; o.rarity = rarity; o.sell = sell; o.n = n; o.limit = limit;
        r.orders.add(o);
        save();
        return "Order: " + o.text() + ".";
    }

    /** The whole way: home, the towns, home. */
    static double km(Route r) {
        List<WorldMap.Place> ps = new ArrayList<>();
        ps.add(Crews.home());
        for (String s : r.stops) ps.add(Travel.map.place(s));
        ps.add(Crews.home());
        double km = 0;
        for (int k = 1; k < ps.size(); k++) km += Travel.map.km(ps.get(k - 1).i() + 0.5, ps.get(k - 1).j() + 0.5, ps.get(k).i() + 0.5, ps.get(k).j() + 0.5);
        return km;
    }

    static double capacity(int people, int animals) { return people * PERSON_KG + animals * ANIMAL_KG; }

    static double kg(Map<String, Integer> cargo) {
        double kg = 0;
        for (var e : cargo.entrySet()) { String[] k = e.getKey().split("\\|"); kg += Items.unitKg(k[0], Integer.parseInt(k[1])) * e.getValue(); }
        return kg;
    }

    // ------------------------------------------------------------------ the prices at a town
    /** A town's traders' Economy: a hub's, else a base's (the barter's {@link Barter#HUBS}). */
    static int economyAt(String town) { return Barter.HUBS.getOrDefault(town, Talks.TRADERS); }

    /** A unit's price at a town for the caravan: buying (they ask) or selling (they pay), with the deal's own move so far. */
    static int unit(Barter b, String town, String type, int tier, int rarity, boolean buying, double econ, double moved) {
        WorldMap.Place q = Travel.map.place(town);
        Map<String, Double> land;
        try { land = Forage.grounds(Travel.map, q.i(), q.j()); } catch (RuntimeException e) { land = null; }
        double dev = Math.max(-1, Math.min(1, b.dev(town, type) + moved));
        double p = Math.max(-1.5, Math.min(1.5, Barter.plenty(type, land) + dev + Barter.season(type, Travel.season)));
        double d = Talks.diff(econ, economyAt(town), true, 0);
        int v = Talks.value(tier, rarity);
        return buying ? (int) Math.ceil(v * Talks.buyFactor(d + Barter.PLENTY * p)) : (int) Math.floor(v * Talks.sellFactor(d - Barter.PLENTY * p));
    }

    // ------------------------------------------------------------------ the time
    /** The GM's Pass time: the routes due set out, the caravans walk, trade and come home. Returns what the GM is told. */
    static List<String> advance(FalloutakPlugin pl, double hours, Random rnd) {
        List<String> out = new ArrayList<>();
        if (Travel.map == null || hours <= 0) return out;
        for (Route r : routes) {
            if (tripOf(r) != null) continue;
            r.since += hours;
            if (r.active && r.since >= r.every * WEEK_H) out.add(setOut(pl, r));
        }
        for (Trip t : new ArrayList<>(trips)) {
            double h = 0;
            while (h < hours - 1e-9 && trips.contains(t)) {
                double used = step(pl, t, Math.min(1, hours - h), rnd, out);
                h += used;
                if (used <= 1e-12) break;
            }
        }
        save();
        return out;
    }

    /** A route sets out: its people, its goods to sell from the base's store (as much as they carry), its purse. */
    static String setOut(FalloutakPlugin pl, Route r) {
        List<Population.Person> free = Crews.idle(pl.roster.pop, r.group);
        if (free.size() < r.people) { r.since = r.every * WEEK_H - 24; return r.name + ": " + r.group + " has " + free.size() + " idle of " + r.people + " needed: a day's wait"; }
        Trip t = new Trip();
        t.route = r.id;
        t.group = r.group;
        t.animals = r.animals;
        for (int k = 0; k < r.people; k++) { Population.Person p = free.get(k); p.activity = ACTIVITY; t.members.add(p.name); }
        double room = capacity(r.people, r.animals);
        for (Order o : r.orders) {
            if (!o.sell) continue;
            int want = o.n - t.cargo.getOrDefault(o.row(), 0);
            int can = (int) Math.floor((room - kg(t.cargo)) / Math.max(0.01, Items.unitKg(o.type, o.tier)));
            int n = Math.min(Math.min(want, can), pl.base.count(o.type, o.tier, o.rarity));
            if (n > 0 && pl.base.takeUnits(o.type, o.tier, o.rarity, n) > 0) t.cargo.merge(o.row(), n, Integer::sum);
        }
        t.purse = t.startPurse = r.purse;
        r.purse = 0;
        t.path.addAll(r.stops);
        t.path.add(Crews.home().name());
        WorldMap.Place h = Crews.home();
        startLeg(t, h.i() + 0.5, h.j() + 0.5);
        r.since = 0;
        trips.add(t);
        pl.roster.save();
        tellGm("caravans: " + r.name + " sets out (" + t.members.size() + " of " + r.group + ", " + Math.round(kg(t.cargo)) + " kg of goods, " + Barter.money(t.purse) + ")");
        return r.name + " sets out for " + t.path.get(0) + " with " + Math.round(kg(t.cargo)) + " kg of goods and " + Barter.money(t.purse) + ".";
    }

    private static void startLeg(Trip t, double fi, double fj) {
        WorldMap.Place to = Travel.map.place(t.path.get(t.leg));
        t.fi = fi; t.fj = fj; t.ti = to.i() + 0.5; t.tj = to.j() + 0.5;
        t.legHours = Crews.walkHours(Travel.map.km(t.fi, t.fj, t.ti, t.tj));
        t.walked = 0;
    }

    /** Up to {@code dt} hours of the walk; a town reached trades, home ends the trip. */
    private static double step(FalloutakPlugin pl, Trip t, double dt, Random rnd, List<String> out) {
        double d = Math.min(dt, Math.max(0, t.legHours - t.walked));
        t.walked += d;
        t.clock += d;
        if (d > 0) danger(pl, t, d, rnd);
        if (!trips.contains(t)) return d;
        if (t.walked >= t.legHours - 1e-9) {
            String at = t.path.get(t.leg);
            if (t.leg == t.path.size() - 1) { out.add(home(pl, t)); return Math.max(d, 1e-6); }
            t.log.add(trade(pl, t, at));
            t.leg++;
            startLeg(t, t.ti, t.tj);
        }
        return Math.max(d, 1e-6);
    }

    /** Where the caravan is on its leg (a sector). */
    static int[] at(Trip t) {
        double f = t.legHours <= 0 ? 1 : Math.min(1, t.walked / t.legHours);
        return new int[]{(int) Math.floor(t.fi + (t.ti - t.fi) * f), (int) Math.floor(t.fj + (t.tj - t.fj) * f)};
    }

    /** The danger every 4 hours where it is (the crews' rule; walked by day). */
    static void danger(FalloutakPlugin pl, Trip t, double dt, Random rnd) {
        WorldMap m = Travel.map;
        int[] c = at(t);
        if (!m.inside(c[0], c[1]) || Travel.safeAt(c[0], c[1], Travel.today)) return;
        t.hazard += WorldMap.total(m.table(c[0], c[1], Travel.season, true)) * dt;
        t.window += dt;
        if (t.window < Travel.WINDOW_H - 1e-9) return;
        double hz = t.hazard;
        t.window = 0; t.hazard = 0;
        if (hz <= 0 || rnd.nextDouble() >= 1 - Math.exp(-hz)) return;
        Character sb = pl.roster.statblock(t.group);
        double scout = sb == null ? 0 : sb.skill("Survival");
        int cond = Travel.conditions(m.terrainAt(c[0], c[1]), 12, Travel.weather);
        for (WorldMap.Encounter e : Travel.drawAll(m.table(c[0], c[1], Travel.season, true), Travel.meetings(hz, rnd), rnd)) {
            if (!trips.contains(t)) return;
            if (e.type().equals("fight")) {
                boolean sneaking = rnd.nextDouble() < e.kind().stealth();
                if (scout >= cond + Travel.targetTerm(e.kind(), e.count(), sneaking)) { t.log.add("kept away from " + e.text()); continue; }
                fallenOn(pl, t, e, rnd);
            } else if (e.type().equals("talk") && Talks.raiderKind(e.kind())) {
                for (var k : t.cargo.entrySet()) k.setValue((int) Math.floor(k.getValue() * (1 - Crews.TOLL)));
                t.log.add(e.kind().name() + " took a toll: a quarter of the goods");
            }
        }
    }

    /** Fallen on: the crews' fight by strength; overrun, half the goods and the purse are lost and the caravan turns home. */
    static void fallenOn(FalloutakPlugin pl, Trip t, WorldMap.Encounter e, Random rnd) {
        Character sb = pl.roster.statblock(t.group);
        double mine = 0;
        for (String name : t.members) mine += Crews.harm(sb, pl.roster.pop.person(name));
        double theirs = Crews.harm(e, rnd), r = mine <= 0 ? 99 : theirs / mine;
        boolean holds = r < 1;
        double share = Crews.casualties(r);
        List<String> dead = new ArrayList<>(), hurt = new ArrayList<>();
        for (String name : new ArrayList<>(t.members)) {
            if (rnd.nextDouble() >= share) continue;
            Population.Person p = pl.roster.pop.person(name);
            if (rnd.nextDouble() < Crews.DEAD_SHARE) { dead.add(name); t.members.remove(name); if (p != null) pl.roster.pop.people.remove(p); }
            else { hurt.add(name); if (p != null) { p.state = "wounded"; if (p.hpMax > 0) p.hp = Math.max(1, p.hp / 2); } }
        }
        String what = String.format(Locale.ROOT, "fallen on by %s (their strength %.1f against yours %.1f)", e.text(), theirs, mine)
                + (dead.isEmpty() ? "" : "; killed: " + String.join(", ", dead)) + (hurt.isEmpty() ? "" : "; hurt: " + String.join(", ", hurt))
                + (holds ? ": beaten off" : "; overrun: half the goods and the purse lost, they turn home");
        t.log.add(what);
        tellGm("caravans: " + t.group + "'s caravan: " + what);
        if (!holds) {
            for (var k : t.cargo.entrySet()) k.setValue((int) Math.floor(k.getValue() * (1 - Crews.LOST_FLEEING)));
            t.purse = (int) Math.floor(t.purse * (1 - Crews.LOST_FLEEING));
            int[] c = at(t);
            while (t.path.size() > t.leg + 1) t.path.remove(t.leg);   // home is the last
            startLeg(t, c[0] + 0.5, c[1] + 0.5);
        }
        pl.roster.save();
        if (t.members.isEmpty()) {
            trips.remove(t);
            Route rt = route(t.route);
            if (rt != null) rt.ledger.add(0, "lost on the road: none came back (" + Barter.money(t.purse) + " and the goods gone)");
            tellGm("caravans: " + t.group + "'s caravan: none came back");
        }
    }

    /**
     * Trading at a town: first what it sells here, unit by unit while a unit fetches at least its limit; then what it buys here, while a
     * unit costs at most its limit, the purse pays and the people and animals can carry it. Every unit moves the town's market.
     */
    static String trade(FalloutakPlugin pl, Trip t, String town) {
        Route r = route(t.route);
        if (r == null) return "at " + town + ": no plan";
        Character sb = pl.roster.statblock(t.group);
        double econ = sb == null ? 0 : sb.skill("Economy");
        Barter b = pl.barter;
        List<String> did = new ArrayList<>();
        for (Order o : r.orders) {
            if (!o.sell || !o.stop.equals(town)) continue;
            int n = 0, got = 0, v = Talks.value(o.tier, o.rarity);
            while (n < o.n && t.cargo.getOrDefault(o.row(), 0) > 0) {
                int u = unit(b, town, o.type, o.tier, o.rarity, false, econ, v / Barter.MARKET_SIZE);
                if (u < o.limit) break;
                b.move(town, o.type, v);
                t.cargo.merge(o.row(), -1, Integer::sum);
                t.purse += u; got += u; n++;
            }
            if (n > 0) { did.add("sold " + n + " x " + Base.genericName(o.type, o.tier, o.rarity) + " for " + Barter.money(got)); t.income += got; t.sold.merge(o.row(), n, Integer::sum); }
        }
        double room = capacity(t.members.size(), t.animals);
        for (Order o : r.orders) {
            if (o.sell || !o.stop.equals(town)) continue;
            if (o.tier > 2 && !Barter.HUBS.containsKey(town)) { did.add("no " + Base.genericName(o.type, o.tier, o.rarity) + " here (tier III only in a hub)"); continue; }
            int n = 0, paid = 0, v = Talks.value(o.tier, o.rarity);
            double kgEach = Items.unitKg(o.type, o.tier);
            while (n < o.n) {
                int u = unit(b, town, o.type, o.tier, o.rarity, true, econ, -v / Barter.MARKET_SIZE);
                if (u > o.limit || u > t.purse || kg(t.cargo) + kgEach > room + 1e-9) break;
                b.move(town, o.type, -v);
                t.cargo.merge(o.row(), 1, Integer::sum);
                t.purse -= u; paid += u; n++;
            }
            if (n > 0) { did.add("bought " + n + " x " + Base.genericName(o.type, o.tier, o.rarity) + " for " + Barter.money(paid)); t.spent += paid; t.bought.merge(o.row(), n, Integer::sum); }
        }
        b.save();
        return "at " + town + ": " + (did.isEmpty() ? "nothing at its prices" : String.join(", ", did));
    }

    /** Home: the goods into the base's store, the purse back to the route, the people idle, the trip into the ledger. */
    static String home(FalloutakPlugin pl, Trip t) {
        trips.remove(t);
        Route r = route(t.route);
        List<String> got = new ArrayList<>();
        for (var e : t.cargo.entrySet()) {
            if (e.getValue() <= 0) continue;
            String[] k = e.getKey().split("\\|");
            int tier = Integer.parseInt(k[1]), rar = Integer.parseInt(k[2]);
            if (pl.base.putThing(k[0], tier, rar, Base.genericName(k[0], tier, rar), e.getValue())) got.add(e.getValue() + " x " + Base.genericName(k[0], tier, rar));
        }
        for (String name : t.members) {
            Population.Person p = pl.roster.pop.person(name);
            if (p != null && ACTIVITY.equals(p.activity)) p.activity = "Idling";
        }
        pl.roster.save();
        String name = r == null ? t.route : r.name;
        String line = String.format(Locale.ROOT, "%s: sold for %s, bought for %s, the purse %s -> %s; home %s",
                Travel.dayNow(pl) >= 0 ? "day " + Travel.dayNow(pl) : "a trip", Barter.money(t.income), Barter.money(t.spent), Barter.money(t.startPurse),
                Barter.money(t.purse), got.isEmpty() ? "with nothing" : "with " + String.join(", ", got)) + (t.log.isEmpty() ? "" : " (" + String.join("; ", t.log) + ")");
        if (r != null) {
            r.purse += t.purse;
            r.ledger.add(0, line);
            while (r.ledger.size() > MAX_LEDGER) r.ledger.remove(r.ledger.size() - 1);
        }
        save();
        return name + " is home: " + line;
    }

    static String state(Trip t) {
        String to = t.path.get(t.leg);
        return (t.leg == t.path.size() - 1 ? "coming home" : "on the way to " + to) + " (" + Hud.clock(Math.max(0, t.legHours - t.walked) * 60) + " left on the leg), "
                + Math.round(kg(t.cargo)) + " kg, " + Barter.money(t.purse);
    }

    // ------------------------------------------------------------------ the page
    static void menu(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        WorldMap.Place h = Crews.home();
        if (h == null) {
            lines.add(line("No world map is loaded.", NamedTextColor.RED));
            Menus.menu(p, "Trade routes", lines, b, x -> Travel.menu(pl, x));
            return;
        }
        lines.add(line("Trade routes from the base at " + h.name() + ": a group's idle people carry " + Math.round(PERSON_KG) + " kg each and guard the goods, a pack "
                + "animal " + Math.round(ANIMAL_KG) + " kg; " + Math.round(DAY_KM) + " km a day; they trade at each town on its market, within your prices. "
                + "Time moves with the GM's Pass time.", NamedTextColor.GRAY));
        for (Route r : routes) {
            Trip t = tripOf(r);
            lines.add(line(r.name + " (" + String.join(" - ", r.stops) + ", every " + r.every + " wk, " + r.people + " of " + r.group + (r.animals > 0 ? " + " + r.animals + " animals" : "")
                    + "): " + (t != null ? state(t) : r.active ? "at home, purse " + Barter.money(r.purse) : "paused"), NamedTextColor.YELLOW));
            b.add(btn(r.name, "its orders, its purse, its ledger", x -> routePage(pl, x, r)));
        }
        List<String> groups = new ArrayList<>();
        for (Population.Group g : pl.roster.pop.groups) if (pl.roster.statblock(g.name) != null) groups.add(g.name);
        if (!groups.isEmpty())
            b.add(btn("A new route", "its towns, its people, how often",
                    x -> Menus.ask(x, "A new trade route", "The towns in order, separated by commas (world-map names); the caravan goes from the base through them "
                                    + "and back.", List.of(Ui.In.text("name", Component.text("Name")).maxLength(40).build(),
                                    Menus.choice("group", "Whose people", groups),
                                    Ui.In.text("stops", Component.text("Towns")).maxLength(200).build(),
                                    Ui.In.numberRange("people", Component.text("People"), 1, 20).step(1f).initial(3f).width(300).build(),
                                    Ui.In.numberRange("animals", Component.text("Pack animals"), 0, 20).step(1f).initial(0f).width(300).build(),
                                    Ui.In.numberRange("every", Component.text("Every how many weeks"), 1, 12).step(1f).initial(2f).width(300).build()),
                            Menus.form("Make it", "the plan; it sets out at the next Pass time", (v, y) -> {
                                List<String> st = new ArrayList<>();
                                for (String s : v.getText("stops").split(",")) if (!s.isBlank()) st.add(s.trim());
                                String res = create(pl, v.getText("name"), v.getText("group"), st, Math.round(v.getFloat("people")), Math.round(v.getFloat("animals")),
                                        Math.round(v.getFloat("every")));
                                say(y, res);
                                menu(pl, y);
                            }), y -> menu(pl, y))));
        Menus.menu(p, "Trade routes", lines, b, x -> Travel.menu(pl, x));
    }

    static void routePage(FalloutakPlugin pl, Player p, Route r) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Trip t = tripOf(r);
        lines.add(line(r.name + ": " + Crews.home().name() + " - " + String.join(" - ", r.stops) + " - home (" + Math.round(km(r)) + " km, about "
                + Txt.f(Math.round(km(r) / DAY_KM * 10) / 10.0) + " days); " + r.people + " of " + r.group + (r.animals > 0 ? " and " + r.animals + " pack animals" : "")
                + " carry " + Math.round(capacity(r.people, r.animals)) + " kg; every " + r.every + " week" + (r.every == 1 ? "" : "s") + "; purse " + Barter.money(r.purse)
                + (t != null ? "; now " + state(t) : ""), NamedTextColor.GOLD));
        for (Order o : r.orders) lines.add(line("- " + o.text(), NamedTextColor.AQUA));
        for (String l : r.ledger) lines.add(line(l, NamedTextColor.GRAY));
        List<String> types = new ArrayList<>(Production.TYPES.keySet());
        b.add(btn("An order", "sell or buy a row of the store at one of its towns, with your price",
                x -> Menus.ask(x, "An order on " + r.name, "Sell: taken from the base's store when it sets out, sold while a unit fetches at least your price. Buy: while a "
                                + "unit costs at most your price, the purse pays and they can carry it. Prices are worths (a 9 mm round = " + Barter.ROUND + ").",
                        List.of(Menus.choice("stop", "At", r.stops), Menus.choice("type", "Type", types),
                                Ui.In.numberRange("tier", Component.text("Tier"), 1, 3).step(1f).initial(1f).width(300).build(),
                                Ui.In.numberRange("rarity", Component.text("Rarity"), 1, 4).step(1f).initial(1f).width(300).build(),
                                Menus.choice("way", "Sell or buy", List.of("sell", "buy")),
                                Ui.In.numberRange("n", Component.text("How many"), 1, 200).step(1f).initial(10f).width(300).build(),
                                Ui.In.numberRange("limit", Component.text("Your price a unit (worth)"), 1, 2000).step(1f).initial(10f).width(300).build()),
                        Menus.form("Add it", "into the plan", (v, y) -> {
                            say(y, order(r, v.getText("stop"), v.getText("type"), Math.round(v.getFloat("tier")), Math.round(v.getFloat("rarity")),
                                    "sell".equals(v.getText("way")), Math.round(v.getFloat("n")), Math.round(v.getFloat("limit"))));
                            routePage(pl, y, r);
                        }), y -> routePage(pl, y, r))));
        if (!r.orders.isEmpty()) b.add(btn("Drop the last order", r.orders.get(r.orders.size() - 1).text(), x -> { r.orders.remove(r.orders.size() - 1); save(); routePage(pl, x, r); }));
        b.add(btn("Put 9 mm rounds in its purse", "all the 9x19 rounds you carry", x -> {
            int w = Casino.roundsWorth(x);
            if (w > 0 && Casino.takeRounds(x, w)) { r.purse += w; save(); say(x, Barter.money(w) + " into " + r.name + "'s purse."); }
            routePage(pl, x, r);
        }));
        if (t == null && r.purse > 0) b.add(btn("Take its purse", Barter.money(r.purse) + " in 9 mm rounds", x -> { Casino.giveRounds(x, r.purse); r.purse = 0; save(); routePage(pl, x, r); }));
        b.add(btn(r.active ? "Pause it" : "Resume it", r.active ? "it sets out no more until resumed" : "it sets out at its next due time", x -> { r.active = !r.active; save(); routePage(pl, x, r); }));
        if (t == null) b.add(btn("Set out now", "at the next Pass time", x -> { r.since = r.every * WEEK_H; r.active = true; save(); routePage(pl, x, r); }));
        if (t == null) b.add(btn("Give the route up", "its purse to you first", x -> { Casino.giveRounds(x, r.purse); routes.remove(r); save(); menu(pl, x); }));
        Menus.menu(p, "Route: " + r.name, lines, b, x -> menu(pl, x));
    }
}
