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
import java.util.Comparator;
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
 * TODO 95, THE CREWS SENT OUT FROM THE BASE (`09g-FORAGE` §2; RULED 12-02: *"it should be possible to send people from base to forage and
 * scavange, not just the party of PCs"*; the first piece of the operations level, `09-MAPS` §8): a crew of a group's idle people goes from
 * the base to a place within {@link #RANGE_KM}, works there for days at one of the forage's three things, and comes back with the haul into
 * the base's store. Time moves with the GM's *Pass time* ({@link #advance}), like the base's buildings.
 * <ul>
 *   <li>the march there and back: a day's 20 km (`09` §3.2, RULED: in the open), walked by day; at the place they work 8 hours a day,
 *   08:00-16:00, each member by the group's statblock ({@link Forage#haul}: the same checks, finds and stock as the players');</li>
 *   <li>the danger: the march's roll every 4 hours on the place's sector, none where the area is cleared or held (RULED 12-02 (7)); a
 *   hostile group the crew's best Survival spots in time (the spotting's check, no roll) is kept away from; one not spotted falls on
 *   them, the fight by both sides' strength ({@link #fallenOn}: the kill XP's harm, the crew's statblock, HP and gear against the
 *   kind's); raiders who talk take a toll, a quarter of the haul;</li>
 *   <li>a member's mishap (a rat's bite, a bad mushroom, a cut): his state and a fifth of his HP, the disease the GM's call (a base person
 *   has no disease model of his own);</li>
 *   <li>XP: each member's hardest check passed a day, into the group's pool (06 §2.1);</li>
 *   <li>TODO 82, the 199th (*"using them to haul what foraging crews find"*): away from the base's own ground each brings home what a person carries
 *   beside his own things ({@link Kit#room}); their vehicles ({@link Crew#vehicles}) take their load besides, once on the way home and once for every round trip
 *   there was time and fuel for while the others worked ({@link #trips}); they ride out if the seats are enough, and more hands bear a big find
 *   ({@link Vehicles#hands}); the dearest a kilo goes first, the rest waits there ({@link #left}) for the next crew.</li>
 * </ul>
 * The numbers are [mine, EXAMPLE].
 */
final class Crews {
    private Crews() {}

    static final class Crew {
        String id = "", group = "", place = "", activity = "hunt";
        int i, j;
        List<String> members = new ArrayList<>();
        /** Hours left: walking out, at the place, walking back; the hours walked out so far (a flight home walks them back). */
        double out, work, back, walked;
        /** Hours at the place (the work day 08:00-16:00 of each 24), a part-hour of work carried, the danger's window. */
        double clock, partHour, hazard, window;
        /** The 168th (*"Crews out on the map aren't slowed by mood." - they should be*): the hours' work done at the group's pace, an hour's finds a whole one. */
        double effort;
        /** The day's hardest check of each member (the XP at the day's end). */
        int dayHardest;
        /** TODO 82: its vehicles, the km a day they make with them. */
        List<String> vehicles = new ArrayList<>();
        double kmDay = DAY_KM;
        /** Its driver's Pilot (the 201st). */
        double pilot;
        Map<String, Double> carried = new LinkedHashMap<>();
        List<String> log = new ArrayList<>();
        /** TODO 65: the guns and the armour it took along ({@link Kit}). */
        Kit.Held kit;
    }

    static final List<Crew> crews = new ArrayList<>();
    static Path file;
    static int next = 1;
    /** A day's march in the open (RULED `09` §3.2), the farthest place a crew is sent, the work day [mine, EXAMPLE]. */
    static final double DAY_KM = 20, RANGE_KM = 30, WORK_FROM = 8, WORK_H = 8;
    /** A casualty killed (else hurt); the haul lost fleeing; a toll; a mishap's HP [mine, EXAMPLE]. */
    static final double DEAD_SHARE = 1.0 / 3, LOST_FLEEING = 0.5, TOLL = 0.25, MISHAP_HP = 0.2;
    static final int MAX_DAYS = 14;
    static final String ACTIVITY = "expedition", CREW = "crew:", FETCH = "fetch";
    /** Loading up what was left there [mine]. */
    static final double FETCH_H = 4;
    /** What crews found and could not carry home, by place: a find's row ({@link Forage#key}) to its units. */
    static final Map<String, Map<String, Double>> left = new LinkedHashMap<>();

    // ------------------------------------------------------------------ state
    static void load(Path dataFolder) {
        file = dataFolder.resolve("crews.json");
        crews.clear();
        left.clear();
        next = 1;
        if (!Files.isRegularFile(file)) return;
        try {
            JsonObject o = JsonParser.parseString(Store.readText(file)).getAsJsonObject();
            Crew[] a = new Gson().fromJson(o.get("crews"), Crew[].class);
            if (a != null) crews.addAll(List.of(a));
            if (o.has("next")) next = o.get("next").getAsInt();
            if (o.has("left")) for (var e : o.getAsJsonObject("left").entrySet()) {
                Map<String, Double> m = new LinkedHashMap<>();
                for (var x : e.getValue().getAsJsonObject().entrySet()) m.put(x.getKey(), x.getValue().getAsDouble());
                left.put(e.getKey(), m);
            }
        } catch (Exception e) { /* a broken file: no crews out */ }
    }

    /** A9 (the 115th): what the crews carry home into today's units ({@link Units}). */
    static void migrateUnits(Map<String, Integer> was) {
        for (Crew c : crews) Units.scaleDoubles(c.carried, was);
    }

    static void save() {
        if (file == null) return;
        JsonObject o = new JsonObject();
        o.add("crews", new Gson().toJsonTree(crews));
        o.addProperty("next", next);
        if (!left.isEmpty()) o.add("left", new Gson().toJsonTree(left));
        Store.save(file, o);
    }

    // ------------------------------------------------------------------ where
    /** The base's place on the world map: the shelter's town, Jihlava (the party's start), else the map's first place. */
    static WorldMap.Place home() {
        WorldMap m = Travel.map;
        if (m == null || m.places.isEmpty()) return null;
        WorldMap.Place at = Raids.home();   // TODO 283: the base lost, another found
        if (at != null) return at;
        WorldMap.Place p = m.place("Jihlava");
        return p != null ? p : m.places.get(0);
    }

    static double km(WorldMap.Place p) {
        WorldMap.Place h = home();
        return h == null ? 0 : Travel.map.km(h.i() + 0.5, h.j() + 0.5, p.i() + 0.5, p.j() + 0.5);
    }

    /** The march one way: a day's 20 km in 24 hours of the world (walked by day, rested by night). */
    static double walkHours(double km) { return 24 * km / DAY_KM; }

    /** The places a crew can be sent to: the base's own and those within {@link #RANGE_KM}, nearest first (at most 12). */
    static List<WorldMap.Place> places() {
        List<WorldMap.Place> l = new ArrayList<>();
        if (home() == null) return l;
        for (WorldMap.Place q : Travel.map.places) if (km(q) <= RANGE_KM) l.add(q);
        l.sort(Comparator.comparingDouble(Crews::km));
        return l.size() > 12 ? new ArrayList<>(l.subList(0, 12)) : l;
    }

    /** A group's idle people (not working a building, guarding, out already). */
    static List<Population.Person> idle(Population pop, String group) {
        List<Population.Person> l = new ArrayList<>();
        for (Population.Person p : pop.membersOf(group)) {
            if (p.captive || p.machine) continue;
            String a = p.activity == null ? "" : p.activity.trim().toLowerCase(Locale.ROOT);
            if (a.isEmpty() || a.equals("idling") || a.equals("idle")) l.add(p);
        }
        return l;
    }

    /** TODO 65: a group's idle people as ids: its idle rows by name, then its idle heads ({@link Population#idleHeads}). */
    static List<String> idleIds(Population pop, String group, java.util.Set<String> taken) {
        List<String> l = new ArrayList<>();
        for (Population.Person p : idle(pop, group)) l.add(p.name);
        l.addAll(pop.idleHeads(group, taken));
        return l;
    }

    private static Production prod() { return Menus.pl == null ? null : Menus.pl.production; }

    /** The trained animals with it (the 200th). */
    static List<Production.Beast> beasts(Crew c) { return Training.with(prod(), CREW + c.id); }

    // ------------------------------------------------------------------ its vehicles and what it can bring (TODO 82, the 199th)
    static List<Production.Building> vehicles(Crew c) { return Vehicles.byId(Menus.pl == null ? null : Menus.pl.production, c.vehicles); }

    /** Do they all ride: their pace is then the vehicles'. */
    static boolean rides(Crew c) { return c.kmDay > DAY_KM; }

    /** The round trips home a vehicle had time for in so many hours at a place so far. */
    static int trips(Production.Building b, double km, double hours, double pilot) {
        double day = Caravans.kmDay(List.of(b), Math.min(1, Vehicles.drive(b).seats), 0, pilot);
        return km < Vehicles.NEAR_KM ? 0 : (int) Math.floor(hours / (24 * 2 * km / day) + 1e-9);
    }

    /** A find's kilos a unit. */
    static double kg(String key) {
        String[] k = key.split("\\|", -1);
        double own = Production.nameKg(k[0], k[3]);
        return own > 0 ? own : Items.unitKg(k[0], Integer.parseInt(k[1]));
    }

    static double kg(Map<String, Double> m) { double s = 0; for (var e : m.entrySet()) s += e.getValue() * kg(e.getKey()); return s; }

    /** What it can bring home in kg: its people's backs, its vehicles' loads once and once more for each round trip ({@link #trips}); no limit on the
     *  base's own ground (the finds' rates count their half kilometre). */
    static double canBring(Crew c, double km) {
        if (km < Vehicles.NEAR_KM) return Double.MAX_VALUE;
        double kg = c.members.size() * Kit.room(Menus.pl, c.group, c.kit, c.members.size());
        for (Production.Building b : vehicles(c)) if (b.condition > 0) kg += Vehicles.drive(b).load * (1 + trips(b, km, c.clock, c.pilot));
        return kg + Training.packs(prod(), CREW + c.id);
    }

    /** Takes the dearest a kilo of {@code from} up to {@code kg} into {@code to}; the kg taken. */
    static double load(Map<String, Double> from, Map<String, Double> to, double kg) {
        double got = 0;
        List<String> keys = new ArrayList<>(from.keySet());
        keys.sort(Comparator.comparingDouble(k -> -worthKg(k)));
        for (String k : keys) {
            double u = kg(k), n = from.get(k), take = u <= 0 ? n : Math.min(n, (kg - got) / u);
            if (take <= 1e-9) continue;
            to.merge(k, take, Double::sum);
            got += take * u;
            if (n - take < 1e-6) from.remove(k); else from.put(k, n - take);
        }
        return got;
    }

    private static double worthKg(String key) {
        String[] k = key.split("\\|", -1);
        return Barter.valueD(Items.storeId(k[0], Integer.parseInt(k[1]), Integer.parseInt(k[2]), k[3])) / Math.max(0.01, kg(key));
    }

    /** What lies at a place, in words: "320 kg: 60 × Junk". */
    static String leftText(String place) {
        Map<String, Double> m = left.getOrDefault(place, Map.of());
        List<String> l = new ArrayList<>();
        for (var e : m.entrySet()) if (e.getValue() >= 0.5) l.add(Math.round(e.getValue()) + " × " + e.getKey().substring(e.getKey().lastIndexOf('|') + 1));
        return l.isEmpty() ? "" : Math.round(kg(m)) + " kg: " + String.join(", ", l);
    }

    /** They are gone: the vehicles they had stand where they fell. */
    private static void strand(Crew c) {
        Vehicles.overrun(vehicles(c), c.group);
        for (Production.Building b : vehicles(c)) { b.with = ""; b.parked = new double[]{c.i + 0.5, c.j + 0.5}; }
        if (!c.vehicles.isEmpty()) Menus.pl.production.save();
    }

    // ------------------------------------------------------------------ sending and calling back
    static String send(FalloutakPlugin pl, String group, int n, String placeName, String activity, int days) { return send(pl, group, n, placeName, activity, days, List.of()); }

    /** The same with vehicles of the base (their ids): those that can go. */
    static String send(FalloutakPlugin pl, String group, int n, String placeName, String activity, int days, List<String> with) {
        if (Travel.map == null || home() == null) return "! no world map is loaded";
        boolean rail = activity.startsWith(Rails.WORK);   // TODO 82: a railway's section
        boolean fetch = FETCH.equals(activity);
        if (!rail && !fetch && !Forage.ACTIVITIES.contains(activity)) return "! hunt, gather or scavenge";
        WorldMap.Place q = Travel.map.place(placeName);
        if (q == null || km(q) > RANGE_KM) return "! no such place within " + Math.round(RANGE_KM) + " km of the base";
        if (fetch && leftText(q.name()).isEmpty()) return "! nothing of yours lies at " + q.name();
        if (days < 1 || days > MAX_DAYS) return "! 1 to " + MAX_DAYS + " days";
        if (pl.roster.statblock(group) == null) return "! " + group + " has no statblock (the GM's /npc)";
        List<String> free = idleIds(pl.roster.pop, group, pl.takenWorkers());
        if (n < 1 || n > free.size()) return "! " + group + " has " + free.size() + " idle " + (free.size() == 1 ? "person" : "people");
        Crew c = new Crew();
        c.id = "crew" + next++;
        c.group = pl.roster.pop.group(group) != null ? pl.roster.pop.group(group).name : group;
        c.place = q.name();
        c.i = q.i(); c.j = q.j();
        c.activity = activity;
        List<String> stay = new ArrayList<>();
        for (Production.Building b : Vehicles.byId(pl.production, with)) {
            String no = Vehicles.drive(b).rail > 0 ? "runs on rails" : Vehicles.book(pl.production, pl.base, b, pl.roster.statblock(group), 2 * km(q), CREW + c.id);
            if (no != null) stay.add(b.name + " stays: it " + no); else c.vehicles.add(b.id);
        }
        List<String> dogs = new ArrayList<>();   // the 200th: the trained animals it takes
        for (String id : with) {
            Production.Beast a = Training.byId(pl.production, id);
            if (a == null) continue;
            String no = Training.take(pl.production, a, CREW + c.id);
            if (no.startsWith("!")) stay.add(a.name + " stays: " + no.substring(2)); else dogs.add(a.name);
        }
        c.pilot = Vehicles.steer(vehicles(c), pl.roster.statblock(group).skill("Pilot"));
        c.kmDay = Caravans.kmDay(vehicles(c), n, 0, c.pilot);
        c.out = c.back = 24 * km(q) / c.kmDay;
        c.work = fetch ? FETCH_H : days * 24.0;
        if (!c.vehicles.isEmpty()) { pl.production.save(); pl.base.save(); }
        for (int k = 0; k < n; k++) {
            Population.Person p = pl.roster.pop.person(free.get(k));
            if (p != null) p.activity = ACTIVITY;   // a head goes by his id alone (TODO 65)
            c.members.add(free.get(k));
        }
        c.kit = Kit.draw(pl.base, Kit.order(pl.roster.pop.group(c.group), Kit.CREWS), n);
        crews.add(c);
        save();
        pl.roster.save();
        return String.format(Locale.ROOT, "%d of %s set out for %s (%.1f km, %s there%s) to %s%s.%s", n, c.group, c.place, km(q),
                Hud.hours(c.out), c.vehicles.isEmpty() ? "" : (rides(c) ? ", riding: " : ", with ") + names(c), task(activity), (fetch ? "" : " for " + days + " day" + (days == 1 ? "" : "s")) + (dogs.isEmpty() ? "" : ", with " + String.join(", ", dogs)),
                stay.isEmpty() ? "" : " " + String.join("; ", stay) + ".");
    }

    static String names(Crew c) { List<String> l = new ArrayList<>(); for (Production.Building b : vehicles(c)) l.add(b.name); return String.join(", ", l); }

    /** What they do there, in words. */
    static String task(String activity) { return FETCH.equals(activity) ? "fetch what was left there" : activity.startsWith(Rails.WORK) ? "mend the railway " + activity.substring(Rails.WORK.length()).replace("|", " - ") : Forage.activityName(activity).toLowerCase(Locale.ROOT); }

    /** Called back: they stop and walk home (from the road, as far as they came). */
    static String recall(Crew c) {
        if (c.out > 0) { c.back = c.walked; c.out = 0; }
        c.work = 0;
        save();
        return c.group + "'s crew at " + c.place + " is called back: home in " + Hud.hours(c.back) + ".";
    }

    // ------------------------------------------------------------------ the time
    /** The GM's *Pass time*: every crew's hours (walking, working, the danger, home). Returns what the GM is told. */
    static List<String> advance(FalloutakPlugin pl, double hours, Random rnd) {
        List<String> out = new ArrayList<>();
        if (Travel.map == null || hours <= 0) return out;
        Travel.renew(Travel.dayNow(pl));   // the land renews; the safe areas' calendar
        Rails.wear(hours / 24);   // TODO 82
        for (Crew c : new ArrayList<>(crews)) {
            double t = 0;
            while (t < hours - 1e-9 && crews.contains(c)) {
                double used = step(pl, c, Math.min(1, hours - t), rnd, out);   // a phase's end leaves the rest of the hour to the next
                t += used;
                if (used <= 1e-12) break;
            }
        }
        save();
        return out;
    }

    /** Up to {@code dt} hours of the crew's phase; returns the hours used (less at a phase's end, 0 coming home). */
    private static double step(FalloutakPlugin pl, Crew c, double dt, Random rnd, List<String> out) {
        if (c.out > 1e-9) {
            double d = Math.min(dt, c.out);
            c.out -= d; c.walked += d;
            road(c, d);
            danger(pl, c, d, 12, rnd);
            return d;
        }
        if (c.work > 1e-9) {
            double d = Math.min(dt, c.work);
            double hourOfDay = (WORK_FROM + c.clock) % 24;
            boolean working = c.clock % 24 < WORK_H && !FETCH.equals(c.activity);
            if (working) {
                c.partHour += d;
                while (c.partHour >= 1 - 1e-9 && crews.contains(c)) {
                    c.partHour -= 1;
                    c.effort += pace(pl, c);   // its group's mood, dues, a break or a strike (06b §2-§3), as the base's work
                    while (c.effort >= 1 - 1e-9 && crews.contains(c)) { c.effort -= 1; workHour(pl, c, hourOfDay, rnd); }
                }
            }
            double before = c.clock;
            c.clock += d;
            c.work -= d;
            if (Math.floor(c.clock / 24) > Math.floor(before / 24)) dayXp(pl, c);
            danger(pl, c, d, hourOfDay, rnd);
            if (c.work <= 1e-9 && crews.contains(c)) { dayXp(pl, c); c.log.add(FETCH.equals(c.activity) ? "loaded up" : "worked out their days"); }
            return d;
        }
        double d = 0;
        if (c.back > 1e-9) {
            d = Math.min(dt, c.back);
            c.back -= d;
            road(c, d);
            danger(pl, c, d, 12, rnd);
            if (c.back > 1e-9) return d;
        }
        if (crews.contains(c)) out.add(home(pl, c));
        return d;
    }

    /** So many hours on the road: the vehicles' wear and fuel. */
    private static void road(Crew c, double hours) {
        double km = c.kmDay * hours / 24;
        for (Production.Building b : vehicles(c)) {
            b.ranHours += hours / 3;
            if (Vehicles.drive(b).motor) b.fuel = Math.max(0, b.fuel - km * Vehicles.per100(b, c.pilot) / 100);
        }
    }

    /** The crew's pace: its group's (06b §2-§3: the mood's factor × its dues, 0 in a break or a strike); 1 for no such group. */
    static double pace(FalloutakPlugin pl, Crew c) {
        Population.Group g = pl.roster == null ? null : pl.roster.pop.group(c.group);
        return g == null ? 1 : Society.pace(g, pl.roster.pop.worldHours);
    }

    /** One hour's work of every member at the place, by the group's statblock. */
    private static void workHour(FalloutakPlugin pl, Crew c, double hourOfDay, Random rnd) {
        Character sb = pl.roster.statblock(c.group);
        if (sb == null) return;
        if (c.activity.startsWith(Rails.WORK)) {   // TODO 82: the hour of each on the track
            Rails.Section s = Rails.section(c.activity.substring(Rails.WORK.length()));
            if (s == null || Rails.mend(s, c.members.size(), pl.base) <= 0) {
                c.work = 0;
                c.log.add(s != null && Rails.state(s) >= 99.5 ? "the line is whole" : "no rails and sleepers in the store");
            } else c.dayHardest = Math.max(c.dayHardest, 10);
            return;
        }
        int sector = c.i * Travel.map.w + c.j;
        double[] ground = Forage.ground(Travel.map, c.i, c.j);
        int hands = c.members.size() + Vehicles.hands(vehicles(c));   // the 199th: a cart bears what three people cannot
        for (String name : new ArrayList<>(c.members)) {
            Forage.Haul h = Forage.haul(sb, ground, c.activity, Travel.season, hourOfDay, 1, Travel.sky(c.i, c.j), Forage.stockFor(c.activity, sector), rnd, false,
                    hands, Training.boost(pl.production, CREW + c.id, c.members.size()));   // 72nd: the crew carries and pushes its finds home together
            for (var e : Forage.units(h.n(), sb.skill("Survival"), sb.hasPerk("Hunter")).entrySet()) c.carried.merge(e.getKey(), e.getValue(), Double::sum);
            c.dayHardest = Math.max(c.dayHardest, h.hardest());
            if (!h.harms().isEmpty()) {
                Population.Person p = pl.roster.pop.person(name);
                String what = h.harms().get(0).replaceFirst("^(a rat bit you|you tasted|you cut yourself|a nail in the rubble).*$", "$1")
                        .replace("a rat bit you", "a rat's bite").replace("you tasted", "a bad mushroom").replace("you cut yourself", "a cut on rusted metal")
                        .replace("a nail in the rubble", "a nail through the sole");   // TODO 123
                if (p != null) {
                    p.state = what;
                    if (p.hpMax > 0) p.hp = Math.max(1, p.hp - (int) Math.ceil(p.hpMax * MISHAP_HP));
                }
                c.log.add(Population.label(name) + ": " + what);
                tellGm("crew " + c.group + " at " + c.place + ": " + Population.label(name) + ": " + what + " (" + Forage.GM_CALL + ")");
            }
            if (c.activity.equals("scavenge")) for (Locks.Box x : Locks.find(sector, 1, Forage.built(ground), Forage.stockFor(c.activity, sector), rnd))   // TODO 136: they tell where it stands
                c.log.add("found " + x.name() + " at " + c.place + ", shut by " + x.lock().text + ": yours to open");
            Forage.spend(c.activity, sector, 1);
        }
    }

    /** The day's XP: each member's hardest check passed (at least 10 if any), into the group's pool. */
    private static void dayXp(FalloutakPlugin pl, Crew c) {
        if (c.dayHardest <= 0) return;
        pl.roster.pool(c.group, (double) Math.max(10, c.dayHardest) * c.members.size());
        c.dayHardest = 0;
    }

    /** The march's roll every 4 hours on the place's sector; a meeting resolved without the players. */
    static void danger(FalloutakPlugin pl, Crew c, double dt, double hourOfDay, Random rnd) {
        WorldMap m = Travel.map;
        if (Travel.safeAt(c.i, c.j, Travel.today)) return;   // RULED 12-02 (7): the area cleared or held: nobody working there is attacked
        boolean day = hourOfDay >= 6 && hourOfDay < 18;
        c.hazard += WorldMap.total(m.table(c.i, c.j, Travel.season, day)) * dt;
        c.window += dt;
        if (c.window < Travel.WINDOW_H - 1e-9) return;
        double hz = c.hazard;
        c.window = 0; c.hazard = 0;
        if (hz <= 0 || rnd.nextDouble() >= 1 - Math.exp(-hz)) return;
        Character sb = pl.roster.statblock(c.group);
        double scout = sb == null ? 0 : sb.skill("Survival");
        int cond = Travel.conditions(m.terrainAt(c.i, c.j), hourOfDay, Travel.sky(c.i, c.j));
        for (WorldMap.Encounter e : Travel.drawAll(m.table(c.i, c.j, Travel.season, day), Travel.meetings(hz, rnd), rnd)) {
            if (!crews.contains(c)) return;
            met(pl, c, e, scout, cond, rnd);
        }
    }

    /**
     * One meeting: a hostile group spotted in time (the crew's best Survival against the spotting's difficulty, no roll) is kept away
     * from, one not spotted falls on them; raiders who talk take a toll; the rest pass.
     */
    static void met(FalloutakPlugin pl, Crew c, WorldMap.Encounter e, double scout, int cond, Random rnd) {
        if (e.type().equals("fight")) {
            if ((c.out > 1e-9 || c.work <= 1e-9) && Caravans.outruns(vehicles(c), rides(c), e, rnd, c.pilot)) { c.log.add("left " + e.text() + " behind"); return; }   // the 199th: on the road, riding
            boolean sneaking = rnd.nextDouble() < e.kind().stealth();
            int diff = Training.hidden(cond, Training.nose(pl.production, CREW + c.id)) + Travel.targetTerm(e.kind(), e.count(), sneaking);
            if (scout >= diff) { c.log.add("kept away from " + e.text() + " (spotted in time)"); return; }
            fallenOn(pl, c, e, rnd);
        } else if (e.type().equals("talk") && Talks.raiderKind(e.kind())) {
            double toll = TOLL * Diplomacy.tollShare(e.kind().key());   // as agreed with them, none from who is at peace
            for (var k : c.carried.entrySet()) k.setValue(k.getValue() * (1 - toll));
            c.log.add(e.kind().name() + (toll <= 0 ? " let them pass" : " took a toll: " + Tolls.pct(toll) + " of the haul"));
        }
    }

    /**
     * A crew member's strength (RULED 12-02 (7): *"the result should depend on their stats and equipment +what they are against"*): the
     * harm he can do before he dies, the kill XP's measure ({@link Rules#killXp} ÷ 9): his group's statblock as a figure (its skills,
     * attributes and the armour it wears, {@link Npcs#target}), his own HP and his weapon when the battle knows it ({@link Battle#GEAR}).
     */
    static double harm(Character sb, Population.Person p) { return harm(sb, p, null); }

    /** ... with a gun out of his kit ({@link Kit}), unless he has a weapon of his own. */
    static double harm(Character sb, Population.Person p, Battle.Weapon kit) {
        if (sb == null) return 0;
        Battle.Target t = Npcs.target(p == null ? sb.name : p.name, sb, Npcs.Side.PARTY);
        Battle.Weapon w = p == null || p.weapon1 == null ? null : Battle.GEAR.get(p.weapon1);
        if (w == null) w = kit;
        if (w != null) t.gun = w;
        double hp = p != null && p.hpMax > 0 ? Math.max(1, p.hp) : t.hpMax;   // a wounded man does less before he falls
        return Rules.killXp(hp, Battle.yardstickHit(t), Battle.perTurn(t)) / Rules.KILL_XP;
    }

    /** What meets them: as many of its statblock (the kind's own, as the battle map makes it), each the harm it can do before it dies. */
    static double harm(WorldMap.Encounter e, Random rnd) {
        Arena.Foe f = Arena.foe(e.kind().key());
        if (f == null) return 0;
        if (Peoples.armed(e.kind().key())) return e.count() * Peoples.xp(e.kind().key(), rnd) / Rules.KILL_XP;   // TODO 115: by their own arms
        return e.count() * Arena.target(f, f.name(), rnd).xp / Rules.KILL_XP;
    }

    /**
     * Fallen on unseen: the fight by the two sides' strength, r = theirs ÷ the crew's. Stronger (r < 1), the crew beats them off and
     * works on, each member a casualty at 1 − √(1 − r²) (Lanchester's square law); weaker, they are overrun and flee home with half the
     * haul, each a casualty at r ÷ 2 (at most all). A casualty is killed one time in three, else hurt (half his HP) [mine, EXAMPLE].
     */
    static void fallenOn(FalloutakPlugin pl, Crew c, WorldMap.Encounter e, Random rnd) {
        Character sb = pl.roster.statblock(c.group);
        double mine = Kit.harm(pl.roster.pop, sb, c.members, c.kit);
        int went = c.members.size();
        mine += Reworks.harm(sb, vehicles(c));   // the 200th: the guns on their mounts
        for (Production.Beast a : beasts(c)) if (Training.knows(a, Training.Task.FIGHT)) mine += Training.figure(a, a.name, rnd).xp / Rules.KILL_XP;   // the 200th
        if (Capers.iron(pl.roster.pop.leader)) mine *= 1.1;   // the 236th: Little Putin's own, without allies
        double theirs = harm(e, rnd), r = mine <= 0 ? 99 : theirs / mine;
        boolean holds = r < 1;
        double share = casualties(r);
        List<String> dead = new ArrayList<>(), hurt = new ArrayList<>(), deadHeads = new ArrayList<>();
        for (String name : new ArrayList<>(c.members)) {
            if (rnd.nextDouble() >= share) continue;
            Population.Person p = pl.roster.pop.person(name);
            if (rnd.nextDouble() < DEAD_SHARE) {
                dead.add(Population.label(name));
                c.members.remove(name);
                if (p != null) pl.roster.pop.people.remove(p);
                else if (Population.isHead(name)) deadHeads.add(name);
            } else {
                hurt.add(Population.label(name));   // a head acts as a normal member (`06` §7.1, RULED 11-29)
                if (p != null) { p.state = "wounded"; if (p.hpMax > 0) p.hp = Math.max(1, p.hp / 2); }
            }
        }
        for (Production.Beast a : beasts(c)) {
            if (rnd.nextDouble() < share * DEAD_SHARE) { dead.add(a.name + " the " + Training.kind(a).one()); Training.fell(pl.production, pl.base, a.id); }
            else if (Training.knows(a, Training.Task.FIGHT)) { String news = Training.lived(pl.production, a, sb.skill("Biology")); if (news != null) c.log.add(news); }   // the 201st
        }
        int people = (int) dead.stream().filter(x -> !x.contains(" the ")).count();
        Kit.fought(c.kit);
        if (!holds) Kit.lost(c.kit, people, went);   // beaten off, the others bring the dead man's things home
        for (int k = 0; k < people; k++) Society.death(pl.roster.pop, c.group, pl.roster.pop.worldHours);   // the society: the base mourns
        pl.removeHeads(deadHeads);
        String losses = (dead.isEmpty() ? "" : "; killed: " + String.join(", ", dead)) + (hurt.isEmpty() ? "" : "; hurt: " + String.join(", ", hurt));
        String what = String.format(Locale.ROOT, "fallen on by %s (their strength %.1f against yours %.1f)", e.text(), theirs, mine)
                + (holds ? ": beaten off" + losses : losses + "; overrun, they fled home with half the haul");
        c.log.add(what);
        tellGm("crew " + c.group + " at " + c.place + ": " + what);
        if (!holds) {
            for (var k : c.carried.entrySet()) k.setValue(k.getValue() * (1 - LOST_FLEEING));
            if (c.out > 0) { c.back = c.walked; c.out = 0; }
            c.work = 0;
            Vehicles.overrun(vehicles(c), c.group);
        }
        pl.roster.save();
        if (c.members.isEmpty()) {
            crews.remove(c);
            strand(c);
            for (Production.Beast a : beasts(c)) Training.home(pl.production, a);   // its animals find their way home
            tellGm("crew " + c.group + " at " + c.place + ": none came back");
        }
    }

    /** Each member's chance to fall in a fight at strength ratio {@code r} (theirs ÷ the crew's). */
    static double casualties(double r) {
        if (r <= 0) return 0;
        return r < 1 ? 1 - Math.sqrt(1 - r * r) : Math.min(1, r / 2);
    }

    /** Home: the haul into the base's store, the members idle again. */
    private static String home(FalloutakPlugin pl, Crew c) {
        crews.remove(c);
        List<String> got = new ArrayList<>();
        String stays = bring(pl, c);
        Kit.back(pl.base, c.kit);
        for (Production.Beast a : beasts(c)) Training.home(pl.production, a);
        for (var e : c.carried.entrySet()) {
            int n = (int) Math.round(e.getValue());
            if (n <= 0) continue;
            String[] k = e.getKey().split("\\|");
            if (pl.base.putThing(k[0], Integer.parseInt(k[1]), Integer.parseInt(k[2]), k[3], n)) got.add(n + " × " + k[3]);
        }
        for (String name : c.members) {
            Population.Person p = pl.roster.pop.person(name);
            if (p != null && ACTIVITY.equals(p.activity)) p.activity = "Idling";
        }
        pl.roster.save();
        save();
        return c.group + "'s crew (" + c.members.size() + ") is back from " + c.place + ": " + (got.isEmpty() ? "nothing" : String.join(", ", got))
                + " into the base's store" + stays + (c.log.isEmpty() ? "." : "; " + String.join("; ", c.log) + ".");
    }

    /**
     * What it brings of its finds and of what lay there before ({@link #canBring}); the round trips it took are paid in fuel out of the store, and without
     * it they were not made; the vehicles stand at home. Says what stays there.
     */
    private static String bring(FalloutakPlugin pl, Crew c) {
        WorldMap.Place q = Travel.map.place(c.place);
        double km = q == null ? 0 : km(q);
        boolean there = c.clock > 0;   // it came as far as the place
        if (km < Vehicles.NEAR_KM && !there) return "";
        double can = c.members.size() * Kit.room(pl, c.group, c.kit, c.members.size());
        if (km < Vehicles.NEAR_KM) can = Double.MAX_VALUE;
        else {
            for (Production.Building b : vehicles(c)) if (b.condition > 0) can += Vehicles.drive(b).load;
            can += Training.packs(pl.production, CREW + c.id);
        }
        Map<String, Double> pile = new LinkedHashMap<>(c.carried), home = new LinkedHashMap<>();
        if (there && left.containsKey(c.place)) for (var e : left.remove(c.place).entrySet()) pile.merge(e.getKey(), e.getValue(), Double::sum);
        double rest = kg(pile);
        double got = load(pile, home, can);
        int made = 0;
        for (Production.Building b : vehicles(c)) {   // the shuttles, the longest-loading last
            Production.Drive d = Vehicles.drive(b);
            if (d.load <= 0 || b.condition <= 0) continue;
            for (int k = trips(b, km, c.clock, c.pilot); k > 0 && rest - got > 1; k--) {
                int fuel = !d.motor ? 0 : (int) Math.ceil(2 * km * Vehicles.per100(b, c.pilot) / 100 - 1e-9), have = 0;
                for (int t = d.fuel_tier; d.motor && t <= 4; t++) have += pl.base.count(d.fuel, t, 0);
                if (fuel > have) break;
                for (int t = d.fuel_tier; fuel > 0 && t <= 4; t++) { int x = Math.min(fuel, pl.base.count(d.fuel, t, 0)); if (x > 0) { pl.base.takeUnits(d.fuel, t, 0, x); fuel -= x; } }
                got += load(pile, home, d.load);
                b.ranHours += 2 * km / Math.max(1, d.road) * 8;
                made++;
            }
        }
        c.carried = home;
        for (Production.Building b : vehicles(c)) b.with = "";
        if (!c.vehicles.isEmpty()) pl.production.save();
        String way = made > 0 ? " (" + made + " round trip" + (made == 1 ? "" : "s") + " of their vehicles)" : "";
        if (kg(pile) < 1) return way;
        left.computeIfAbsent(c.place, k -> new LinkedHashMap<>()).putAll(pile);
        return way + "; too heavy to bring, it waits at " + c.place + ": " + leftText(c.place);
    }

    // ------------------------------------------------------------------ the page
    static String state(Crew c) {
        if (c.out > 1e-9) return "walking to " + c.place + " (" + Hud.hours(c.out) + " left)";
        if (c.work > 1e-9) return task(c.activity) + " at " + c.place + " (" + Txt.f(Math.ceil(c.work / 24 * 10) / 10)
                + " days left)";
        return "coming back from " + c.place + " (" + Hud.hours(c.back) + ")";
    }

    static String carriedText(Crew c) {
        List<String> l = new ArrayList<>();
        for (var e : c.carried.entrySet()) if (e.getValue() >= 0.5) l.add(Math.round(e.getValue()) + " × " + e.getKey().substring(e.getKey().lastIndexOf('|') + 1));
        return l.isEmpty() ? "nothing yet" : String.join(", ", l);
    }

    /** At most so many vehicles are offered on the form. */
    static final int MOST = 8;
    static final String FETCH_TEXT = "Fetch what was left there";

    private static List<Ui.In> inputs(List<String> groups, int max, List<String> where, List<String> acts, List<Production.Building> own, List<Production.Beast> dogs) {
        List<Ui.In> in = new ArrayList<>(List.of(Menus.choice("group", "Group", groups), Ui.In.numberRange("n", Component.text("How many"), 1, max).step(1f).initial(1f).width(300).build(),
                Menus.choice("place", "Where", where), Menus.choice("activity", "To do", acts),
                Ui.In.numberRange("days", Component.text("Days there"), 1, MAX_DAYS).step(1f).initial(3f).width(300).build()));
        for (int k = 0; k < own.size(); k++) {
            Production.Drive d = Vehicles.drive(own.get(k));
            in.add(Ui.In.bool("v" + k, Component.text("With the " + own.get(k).name + " (" + Math.round(d.load) + " kg" + (d.seats > 0 ? ", " + d.seats + (d.seats == 1 ? " rider" : " people") : "") + ")")).initial(false).build());
        }
        for (int k = 0; k < dogs.size(); k++) in.add(Ui.In.bool("a" + k, Component.text("With " + Training.text(dogs.get(k), ""))).initial(false).build());   // the 200th
        return in;
    }

    /** The trained animals at home that are of use to a crew (not those only ridden or put before a cart), at most {@link #MOST}. */
    static List<Production.Beast> useful(Production p) {
        List<Production.Beast> l = new ArrayList<>();
        for (Training.Task t : List.of(Training.Task.HUNT, Training.Task.SEEK, Training.Task.FIGHT, Training.Task.GUARD, Training.Task.PACK))
            for (Production.Beast b : Training.knowing(p, t, "")) if (!l.contains(b) && l.size() < MOST && !"Horses".equals(b.kind) && !"Cattle".equals(b.kind)) l.add(b);
        return l;
    }

    /** " (180 of the 125 kg they can bring)" once it is more than they can. */
    static String bringText(Crew c) {
        WorldMap.Place q = Travel.map.place(c.place);
        double can = canBring(c, q == null ? 0 : km(q)), kg = kg(c.carried);
        return kg > can ? " (" + Math.round(kg) + " kg, they can bring " + Math.round(can) + ")" : "";
    }

    static void menu(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        WorldMap.Place h = home();
        if (h == null) {
            lines.add(line("No world map is loaded.", NamedTextColor.RED));
            Menus.menu(p, "Crews outside", lines, b, x -> Travel.menu(pl, x));
            return;
        }
        lines.add(line("From the base at " + h.name() + ": " + crews.size() + " crew" + (crews.size() == 1 ? "" : "s") + " out. They walk a day's 20 km, "
                + "work 8 hours a day there as you would forage, and bring the haul into the base's store; the time moves with the GM's Pass time.",
                NamedTextColor.WHITE));
        lines.add(line("From farther than the town's own ground each carries home what he can: " + Kit.plain(pl) + " for the finds (a group's Equipment page: its guns and armour weigh too). Vehicles and pack animals take their load besides, and go there and back while the others work.",
                NamedTextColor.GRAY));
        for (String at : left.keySet()) lines.add(line("Waiting at " + at + ": " + leftText(at), NamedTextColor.GOLD));
        for (Crew c : crews) {
            lines.add(line(c.group + " (" + c.members.size() + (c.vehicles.isEmpty() ? "" : ", " + names(c)) + (beasts(c).isEmpty() ? "" : ", " + String.join(", ", beasts(c).stream().map(a -> a.name).toList())) + "): " + state(c) + "; found: " + carriedText(c) + bringText(c)
                    + (c.log.isEmpty() ? "" : "; " + c.log.get(c.log.size() - 1)), NamedTextColor.YELLOW));
            if (c.out > 1e-9 || c.work > 1e-9)
                b.add(btn("Call back: " + c.group + " at " + c.place, "they stop and walk home with what they have", x -> { say(x, recall(c)); menu(pl, x); }));
        }
        List<String> groups = new ArrayList<>();
        for (Population.Group g : pl.roster.pop.groups) if (!idle(pl.roster.pop, g.name).isEmpty() && pl.roster.statblock(g.name) != null) groups.add(g.name);
        if (groups.isEmpty()) lines.add(line("No group has idle people to send (or no statblock).", NamedTextColor.GRAY));
        else {
            List<String> idleText = new ArrayList<>();
            int most = 1;
            for (String g : groups) { int n = idle(pl.roster.pop, g).size(); idleText.add(g + " " + n); most = Math.max(most, n); }
            lines.add(line("Idle people: " + String.join(", ", idleText) + ".", NamedTextColor.GRAY));
            List<String> where = new ArrayList<>();
            for (WorldMap.Place q : places()) where.add(q.name());
            List<String> acts = new ArrayList<>();
            for (String a : Forage.ACTIVITIES) acts.add(Forage.activityName(a));
            if (!left.isEmpty()) acts.add(FETCH_TEXT);
            List<Production.Building> own = Vehicles.all(pl.production);
            own.removeIf(v -> !Vehicles.home(v) || v.condition <= 0 || Vehicles.drive(v).rail > 0 || Vehicles.drive(v).load <= 0);
            if (own.size() > MOST) own.subList(MOST, own.size()).clear();
            final int max = most;
            List<Production.Beast> dogs = useful(pl.production);
            b.add(btn("Send a crew", "a group's idle people to a place within " + Math.round(RANGE_KM) + " km, for days",
                    x -> Menus.ask(x, "Send a crew", "Places within " + Math.round(RANGE_KM) + " km of " + h.name() + ", nearest first. They go at once; "
                            + "the time moves with the GM's Pass time.", inputs(groups, max, where, acts, own, dogs),
                            Menus.form("Send", "they set out", (v, y) -> {
                                String act = "hunt";
                                for (String a : Forage.ACTIVITIES) if (Forage.activityName(a).equals(v.getText("activity"))) act = a;
                                if (FETCH_TEXT.equals(v.getText("activity"))) act = FETCH;
                                List<String> with = new ArrayList<>();
                                for (int k = 0; k < own.size(); k++) if (Boolean.TRUE.equals(v.getBoolean("v" + k))) with.add(own.get(k).id);
                                for (int k = 0; k < dogs.size(); k++) if (Boolean.TRUE.equals(v.getBoolean("a" + k))) with.add(dogs.get(k).id);
                                String r = send(pl, v.getText("group"), Math.round(v.getFloat("n")), v.getText("place"), act, Math.round(v.getFloat("days")), with);
                                say(y, r);
                                if (!r.startsWith("!")) tellGm("crews: " + r);
                                menu(pl, y);
                            }), y -> menu(pl, y))));
        }
        Menus.menu(p, "Crews outside", lines, b, x -> Travel.menu(pl, x));
    }
}
