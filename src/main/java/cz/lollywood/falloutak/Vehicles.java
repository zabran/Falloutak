package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import cz.lollywood.falloutak.Production.Drive;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.ToDoubleFunction;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.pl;
import static cz.lollywood.falloutak.Menus.say;

/**
 * THE VEHICLES (TODO 82, Lore `09f` §1-§2; RULED part 8 round 8: *"should vehicles wear and get upkeep - yes. They are bit of a item/building
 * hybrid."*): a cart, a bicycle, a plough, a car, a truck are a {@link Building} whose kind has a {@link Drive}: built by a recipe, worn and
 * kept up on its tier's clock, and able to leave the base.
 * <ul>
 * <li><b>At home</b> the garage's crew keeps every one of them ({@link #needy}, {@link #tend}); an electric one charges from the base's
 * spare power ({@link #charge}); the others fill their tank from the store as they leave ({@link #refuel}).</li>
 * <li><b>With the party</b> ({@link #take}, {@link #leave}): they ride if the seats are enough, else they walk beside a cart; the way is
 * looked for along the roads ({@link #path}), 8 hours a day; what they carry over their own limits lies on the vehicle; a motor needs a
 * driver ({@code Pilot}) and its fuel, and stops when the tank is empty.</li>
 * <li><b>The roads</b>: one stretch in {@value #BLOCK_OF} is blocked by wrecks or trees until somebody clears it ({@link #blocked}); the
 * first to drive there clears it, an hour of work shared by the party, and it stays clear (*"the road needs to be clear for cars"*).</li>
 * <li><b>Meetings</b>: in a motor fewer, as Fallout 2's car ({@link #MOTOR_MEET}), but its noise calls the Krtek and is heard farther; a
 * party that rides may drive on past what it saw in time ({@link #driveOn}): only a road block of people stops it.</li>
 * <li><b>With a caravan</b>: {@link Caravans.Route#vehicles}.</li>
 * </ul>
 */
final class Vehicles {
    private Vehicles() {}

    static final String PARTY = "party", TRIP = "trip:", GARAGE = "Garage";
    /** Fallout 2's car: its encounters 40 lower in the morning, 30 in the afternoon, the same at night (`fallout-classic.md` §1), read as % [mine]. */
    static final double[] MOTOR_MEET = {0.6, 0.7, 1};
    /** The Krtek hears an engine through the ground [mine]. */
    static final double KRTEK = 2;
    /** One road sector in so many is blocked at first, and the work to clear it: a wreck freed and pushed aside ~1 h (`fallout_find_costs.py`). */
    static final int BLOCK_OF = 60;
    static final double CLEAR_H = 1, NEAR_KM = 1, PILOT_SPEED = 0.5;
    /** A caravan's roads: so much of a leg on them, the rest across [mine]; raiders who stand across the road; what it wears when overrun. */
    static final double ON_ROAD = 0.75, ROADBLOCK = 0.25, OVERRUN = 25;
    /** The blocked stretches somebody has cleared (sector indices), saved with the travel state. */
    static final Set<Integer> cleared = new HashSet<>();
    /** What the last drive did: stretches cleared. */
    static int lastCleared;

    static boolean is(Building b) { return b != null && b.kind() != null && b.kind().vehicle != null; }

    static Drive drive(Building b) { return b.kind().vehicle; }

    static List<Building> all(Production p) {
        List<Building> l = new ArrayList<>();
        for (Building b : p.buildings) if (is(b)) l.add(b);
        return l;
    }

    static boolean home(Building b) { return b.with.isEmpty() && b.parked == null; }

    static List<Building> with(Production p, String who) {
        List<Building> l = new ArrayList<>();
        for (Building b : all(p)) if (b.with.equals(who)) l.add(b);
        return l;
    }

    static List<Building> byId(Production p, List<String> ids) {
        List<Building> l = new ArrayList<>();
        if (p != null && ids != null) for (String id : ids) { Building b = p.building(id); if (is(b)) l.add(b); }
        return l;
    }

    /** "Car", "Car 2" ...: the first name free. */
    static String freeName(Production p, String kind) {
        for (int i = 1; ; i++) {
            String n = i == 1 ? kind : kind + " " + i;
            if (p.buildings.stream().noneMatch(b -> b.name.equals(n))) return n;
        }
    }

    // ------------------------------------------------------------------ what draws and drives them
    /** The horses and oxen that draw nothing now (the big stock's row, once the base has a horse or a cow). */
    static int horses(Production p, Base base) {
        if (base == null || !base.unlockedName("Horses") && !base.unlockedName("Cattle")) return 0;
        int n = base.count("Livestock", 3, 2);
        for (Building b : all(p)) if (!home(b)) n -= drive(b).draught;
        return Math.max(0, n);
    }

    static boolean electric(Drive d) { return "Power".equals(d.fuel); }

    /** Fills the tank from the store, the lowest tier that burns first; the units taken. */
    static int refuel(Building b, Base base) {
        Drive d = drive(b);
        if (!d.motor || electric(d) || base == null) return 0;
        int took = 0;
        for (int t = d.fuel_tier; t <= 4; t++) {
            int n = Math.min((int) Math.floor(d.tank - b.fuel + 1e-9), base.count(d.fuel, t, 0));
            if (n <= 0) continue;
            base.takeUnits(d.fuel, t, 0, n);
            b.fuel += n;
            took += n;
        }
        return took;
    }

    /** The day's end: the electric ones at home charge from what power the base has left. */
    static void charge(Production p) {
        for (Building b : all(p)) {
            Drive d = drive(b);
            if (!electric(d) || !home(b)) continue;
            double n = Math.max(0, Math.min(p.powerCap() - p.powerUsed, d.tank - b.fuel));
            b.fuel += n;
            p.powerUsed += n;
        }
    }

    /** The km its tank still drives; no motor needs none. */
    static double range(Building b) { Drive d = drive(b); return !d.motor || d.per100 <= 0 ? Double.MAX_VALUE : 100 * b.fuel / d.per100; }

    // ------------------------------------------------------------------ the garage
    /** The vehicle at home the garage's crew should see to next: an upkeep due, then the most worn; null when all are in order. */
    static Building needy(Production p, Base base) {
        Building worn = null;
        for (Building b : all(p)) {
            if (!home(b) || Production.upkeepTool(b, base) == 0) continue;
            if (b.upkeepDone < p.upkeep(b) - 1e-9 && Production.partsShort(b, base) == null) return b;
            if (b.condition < 100 && (worn == null || b.condition < worn.condition)) worn = b;
        }
        return worn;
    }

    /** The garage's work on it, an hour at a time: a Tier III workshop's lift and compressor half again as fast [mine]. */
    static void tend(Production p, Building v, double work, Base base, Building garage) {
        int tool = Production.upkeepTool(v, base);
        double w = work * (garage.tier >= 3 ? 1.5 : 1);
        if (v.upkeepDone < p.upkeep(v) - 1e-9) {
            if (!v.partsDue.isEmpty()) Production.takeParts(v, base);
            v.upkeepDone = Math.min(p.upkeep(v), v.upkeepDone + w);
        } else v.condition = Math.min(100, v.condition + Production.repairPerHour(v.tier) * w);
        base.wear(Production.UPKEEP_TOOL, tool, work * Production.toolWear(tool));
    }

    // ------------------------------------------------------------------ the ride
    /** What a party or a caravan travels with: does everybody ride, the best driver's Pilot. */
    record Ride(List<Building> vs, boolean rides, double pilot) {
        boolean motor() { for (Building b : vs) if (drive(b).motor) return true; return false; }

        /** On rails: every one of them runs on them. */
        boolean rails() { for (Building b : vs) if (drive(b).rail <= 0) return false; return true; }

        /** Needs a clear road: a motor or a cart behind animals. */
        boolean heavy() { if (!rails()) for (Building b : vs) if (drive(b).motor || drive(b).draught > 0) return true; return false; }

        double load() { double kg = 0; for (Building b : vs) kg += drive(b).load; return kg; }

        int loud() { int l = 0; for (Building b : vs) l = Math.max(l, drive(b).loud); return l; }

        double range() { double r = Double.MAX_VALUE; for (Building b : vs) r = Math.min(r, Vehicles.range(b)); return r; }

        /** Its speed on this terrain, km an hour: the slowest vehicle's, no faster than the walkers' beside a cart; a good driver faster. */
        double kmh(String terrain, double walk) {
            double v = Double.MAX_VALUE;
            boolean rails = rails();
            for (Building b : vs) v = Math.min(v, (rails ? drive(b).rail / 8 : Vehicles.kmh(drive(b), terrain)) * Production.efficiency(b) * (drive(b).motor ? 1 + PILOT_SPEED * Math.min(100, Math.max(0, pilot)) / 100 : 1));
            return rides ? v : Math.min(v, walk);
        }
    }

    /** A village's lane against a main road [mine]: narrower, its trees down, nobody's wrecks towed. */
    static final double LANE = 0.7;

    /** What is under the wheels there: the map's terrain, but "lane" where a minor road crosses it (a main road marks its whole sector). */
    static String ground(WorldMap m, int i, int j) { String t = m.terrainAt(i, j); return !t.equals("road") && !t.equals("sea") && m.road16[i * m.w + j] > 0 ? "lane" : t; }

    static double kmh(Drive d, String terrain) {
        return switch (terrain) { case "road" -> d.road / 8; case "lane" -> LANE * d.road / 8; case "field" -> d.open / 8; case "sea" -> 0; default -> d.rough / 8; };
    }

    static int seats(List<Building> vs) { int n = 0; for (Building b : vs) n += drive(b).seats; return n; }

    /** The party's ride now, or null on foot. */
    static Ride ride(Production p, List<Character> cs) {
        List<Building> vs = with(p, PARTY);
        if (vs.isEmpty()) return null;
        double pilot = 0;
        for (Character c : cs) if (!c.dead) pilot = Math.max(pilot, c.skill("Pilot"));
        return new Ride(vs, seats(vs) >= cs.size(), pilot);
    }

    /** What the party carries over its own limits, in kg. */
    static double over(List<Character> cs) { double kg = 0; for (Character c : cs) kg += Math.max(0, c.carriedKg - c.capacityKg()); return kg; }

    // ------------------------------------------------------------------ the roads
    /** Is this road sector still blocked: one in {@value #BLOCK_OF}, always the same ones, until somebody clears it. */
    static boolean blocked(WorldMap m, int i, int j) {
        String t = ground(m, i, j);
        if (!t.equals("road") && !t.equals("lane")) return false;
        int k = i * m.w + j;
        return Math.floorMod((k * 0x9E3779B1) >>> 7, BLOCK_OF) == 0 && !cleared.contains(k);
    }

    /**
     * The way of the least time from sector to sector (A*, eight neighbours, within 40 km of the straight line's box): the centres of the
     * sectors after the start's, the goal's last; empty when nothing passable leads there.
     */
    static List<int[]> path(WorldMap m, int i0, int j0, int i1, int j1, ToDoubleFunction<int[]> kmh, double top, double block) {
        int pad = (int) Math.ceil(40 / Math.min(m.ex, m.ey));
        int a0 = Math.max(0, Math.min(i0, i1) - pad), a1 = Math.min(m.h - 1, Math.max(i0, i1) + pad), b0 = Math.max(0, Math.min(j0, j1) - pad), b1 = Math.min(m.w - 1, Math.max(j0, j1) + pad);
        int h = a1 - a0 + 1, w = b1 - b0 + 1;
        double[] best = new double[h * w];
        int[] from = new int[h * w];
        Arrays.fill(best, Double.MAX_VALUE);
        Arrays.fill(from, -1);
        PriorityQueue<double[]> q = new PriorityQueue<>((x, y) -> Double.compare(x[0], y[0]));
        int s = (i0 - a0) * w + j0 - b0, g = (i1 - a0) * w + j1 - b0;
        best[s] = 0;
        q.add(new double[]{m.km(i0, j0, i1, j1) / top, s, 0});
        while (!q.isEmpty()) {
            double[] c = q.poll();
            int k = (int) c[1];
            if (c[2] > best[k] + 1e-12) continue;
            if (k == g) break;
            int i = k / w + a0, j = k % w + b0;
            for (int di = -1; di <= 1; di++) for (int dj = -1; dj <= 1; dj++) {
                if (di == 0 && dj == 0) continue;
                int ni = i + di, nj = j + dj;
                if (ni < a0 || ni > a1 || nj < b0 || nj > b1) continue;
                double v = kmh.applyAsDouble(new int[]{ni, nj});
                if (v <= 0) continue;
                int nk = (ni - a0) * w + nj - b0;
                double t = best[k] + m.km(i, j, ni, nj) / v + (block > 0 && blocked(m, ni, nj) ? block : 0);
                if (t >= best[nk] - 1e-12) continue;
                best[nk] = t;
                from[nk] = k;
                q.add(new double[]{t + m.km(ni, nj, i1, j1) / top, nk, t});
            }
        }
        List<int[]> l = new ArrayList<>();
        if (best[g] == Double.MAX_VALUE) return l;
        for (int k = g; k != s && k >= 0; k = from[k]) l.add(new int[]{k / w + a0, k % w + b0});
        Collections.reverse(l);
        return l;
    }

    /** The day part's index of {@link #MOTOR_MEET}. */
    static int part(double hour) { double h = ((hour % 24) + 24) % 24; return h >= 6 && h < 12 ? 0 : h >= 12 && h < 18 ? 1 : 2; }

    /** A sector's meetings for this ride: fewer in a motor by day, but the Krtek comes to its noise. */
    static List<WorldMap.Row> meet(List<WorldMap.Row> rows, Ride r, double hour) {
        if (r == null || !r.motor()) return rows;
        double f = MOTOR_MEET[part(hour)];
        List<WorldMap.Row> l = new ArrayList<>();
        for (WorldMap.Row x : rows) { double k = f * (x.kind().key().toLowerCase(Locale.ROOT).contains("krtek") ? KRTEK / f : 1); l.add(new WorldMap.Row(x.kind(), x.fight() * k, x.peace() * k)); }
        return l;
    }

    /** The party drove so far for so long: its tank and its running hours. */
    static void drove(Ride r, double km, double hours) {
        for (Building b : r.vs()) {
            Drive d = drive(b);
            if (d.motor) b.fuel = Math.max(0, b.fuel - km * d.per100 / 100);
            b.ranHours += hours;
        }
    }

    // ------------------------------------------------------------------ the party takes and leaves them
    private static boolean atHome() { WorldMap.Place h = Crews.home(); return h != null && Travel.map.km(Travel.pi, Travel.pj, h.i() + 0.5, h.j() + 0.5) <= NEAR_KM; }

    /** Stands it where the party is. */
    static boolean here(Building b) {
        if (Travel.map == null || !b.with.isEmpty()) return false;
        return b.parked == null ? atHome() : Travel.map.km(Travel.pi, Travel.pj, b.parked[0], b.parked[1]) <= NEAR_KM;
    }

    /** The party takes a vehicle that stands where it is; "! why" when it cannot. */
    static String take(Production p, Base base, Building b, List<Character> party) {
        Drive d = drive(b);
        if (!here(b)) return "! " + b.name + " does not stand here";
        if (b.condition <= 0) return "! " + b.name + " is broken: it needs a repair at the base first";
        if (d.draught > horses(p, base)) return "! " + b.name + " needs " + d.draught + (d.draught == 1 ? " horse or ox" : " horses or oxen") + ", " + horses(p, base) + " are free";
        double pilot = 0;
        int drivers = 0;
        for (Character c : party) { pilot = Math.max(pilot, c.skill("Pilot")); if (!c.dead) drivers++; }
        if (d.motor && pilot < d.pilot) return "! nobody of you can drive " + b.name + ": Pilot " + d.pilot + " (your best " + Math.round(pilot) + ")";
        for (Building x : with(p, PARTY)) {
            if (drive(x).seats > 0) drivers--;
            if (drive(x).rail > 0 != d.rail > 0) return "! " + (d.rail > 0 ? b.name : x.name) + " runs on rails, " + (d.rail > 0 ? x.name : b.name) + " does not";
        }
        if (d.seats > 0 && drivers <= 0) return "! each of you rides one already";
        int took = b.parked == null ? refuel(b, base) : 0;
        if (d.motor && b.fuel < 0.05) return "! " + b.name + " has " + (electric(d) ? "no charge: it charges at home from the power the base does not use" : "no fuel: " + d.fuel + " " + Rules.roman(d.fuel_tier) + " or better in the store fills it");
        b.with = PARTY;
        b.parked = null;
        return "You take " + b.name + (took > 0 ? ", its tank filled with " + took + " " + d.fuel : "") + (d.motor ? " (it drives " + Math.round(range(b)) + " km)" : "") + ".";
    }

    /** It stays where the party stands: at home, or parked on the map. */
    static String leave(Building b) {
        b.with = "";
        b.parked = atHome() ? null : new double[]{Travel.pi, Travel.pj};
        return b.parked == null ? b.name + " is home." : b.name + " stays " + Travel.where() + ".";
    }

    static String where(Building b) {
        if (b.with.equals(PARTY)) return "with the party";
        if (b.with.startsWith(TRIP)) return "with a caravan";
        if (b.parked == null) return "at home";
        WorldMap.Place q = Travel.map == null ? null : Travel.map.nearest(b.parked[0], b.parked[1]);
        return "left on the map" + (q == null ? "" : " near " + q.name());
    }

    /** One line: where it is, its state, its tank, what it does. */
    static String text(Building b) {
        Drive d = drive(b);
        return b.name + ": " + where(b) + ", condition " + Production.pct(b.condition) + " %" + (d.motor ? electric(d) ? ", charged for " + Math.round(range(b)) + " km" : ", " + Txt.f(Math.floor(b.fuel)) + " of "
                + Txt.f(d.tank) + " " + d.fuel + " in the tank (" + Math.round(range(b)) + " km)" : "") + ". " + about(d) + ".";
    }

    static String about(Drive d) {
        StringJoiner j = new StringJoiner(", ");
        if (d.rail > 0) j.add(Math.round(d.rail) + " km a day on a mended railway, nowhere else");
        else j.add(Math.round(d.road) + " km a day on a road, " + Math.round(d.open) + " in the open, " + Math.round(d.rough) + " in forest or ruins");
        if (d.seats > 0) j.add(d.seats + (d.seats == 1 ? " rider" : " people"));
        if (d.load > 0) j.add(Math.round(d.load) + " kg");
        if (d.draught > 0) j.add(d.draught + (d.draught == 1 ? " horse or ox" : " horses or oxen"));
        if (d.motor) j.add(electric(d) ? Txt.f(d.per100) + " power a 100 km" : Txt.f(d.per100) + " " + d.fuel + " " + Rules.roman(d.fuel_tier) + " a 100 km");
        if (d.pilot > 0) j.add("Pilot " + d.pilot);
        return j.toString();
    }

    // ------------------------------------------------------------------ driving on past a meeting
    /** Why the party cannot drive on, or null; the check of a creature's ambush against the driver's Pilot, no roll. */
    static String stopped(Ride r) {
        if (r == null || !r.rides()) return "you are on foot";
        for (Travel.Met m : Travel.scene) {
            if (!m.hostile() || m.glimpsed) continue;
            if (m.e.kind().people()) return m.e.kind().name() + " have blocked the road";
            if (r.pilot() < m.difficulty) return m.e.kind().name() + " are upon you: Pilot " + m.difficulty + " to shake them off";
        }
        return null;
    }

    /** The party drives on: the hostile ones stay behind; an ambush shaken off pays the driver the check's XP, as the go-round does the scout. */
    static String driveOn(FalloutakPlugin pl, Player p) {
        List<Player> ps = Travel.party(p);
        List<Character> cs = new ArrayList<>();
        for (Player q : ps) cs.add(pl.character(q));
        Ride r = ride(pl.production, cs);
        String no = stopped(r);
        if (no != null) return "! " + no;
        Player driver = p;
        double bp = -1;
        for (Player q : ps) { double v = pl.character(q).skill("Pilot"); if (v > bp) { bp = v; driver = q; } }
        long xp = 0;
        List<String> what = new ArrayList<>();
        for (Travel.Met m : Travel.scene) if (m.hostile()) { what.add(m.e.text()); if (!m.glimpsed) xp += Travel.dodgeXp(m.difficulty); }
        Travel.scene.removeIf(Travel.Met::hostile);
        Travel.dug.clear();
        if (xp > 0) pl.roster.award(driver, xp, "an ambush shaken off at the wheel");
        Menus.tellGm("travel: drove on past " + String.join(", ", what));
        return "You drive on and leave them behind" + (xp > 0 ? ": " + driver.getName() + "'s driving, " + xp + " XP" : "") + ".";
    }

    // ------------------------------------------------------------------ the pages
    /** Every vehicle and the garage: a line each, its page behind a button. */
    static void page(Player p) {
        Production pr = pl.production;
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        List<Building> vs = all(pr);
        Building g = pr.buildings.stream().filter(x -> GARAGE.equals(x.kind)).findFirst().orElse(null);
        lines.add(line(g == null ? "No garage: each vehicle needs a crew of its own for its upkeep. Build a cart shed (Work anywhere in the base)."
                : g.name + " (Tier " + Rules.roman(g.tier) + "), a crew of " + g.crew.size() + ": it keeps every vehicle at home in order.", g == null ? NamedTextColor.RED : NamedTextColor.WHITE));
        lines.add(line("Horses and oxen free to draw: " + horses(pr, pl.base) + ". Fuel in the store: " + pl.base.count("Fuel", 3, 0) + " of Tier III, " + pl.base.count("Fuel", 1, 0) + " of firewood's.", NamedTextColor.GRAY));
        for (Building x : vs) lines.add(line(text(x), x.condition <= 0 ? NamedTextColor.RED : NamedTextColor.GOLD));
        if (vs.isEmpty()) lines.add(line("No vehicle yet: a hand cart or a bicycle at a workbench; carts, old cars and tractors in a garage.", NamedTextColor.GRAY));
        for (Building x : vs) b.add(btn(x.name, where(x) + ": its upkeep and its crew", y -> Works.building(y, x.id)));
        if (g != null) b.add(btn("The garage: " + g.name, "what is built there, its crew", y -> Works.building(y, g.id)));
        if (Travel.map != null && !Rails.sections().isEmpty()) b.add(btn("The railway", "the lines round the base: what is mended, whom to send", Rails::page));
        Menus.menu(p, "Vehicles", lines, b, Works::main);
    }

    /** On the travel menu: what the party has, what stands here to take. */
    static void travel(Player p, List<Component> lines, List<Ui.Btn> b) {
        Production pr = pl.production;
        List<Character> cs = new ArrayList<>();
        for (Player q : Travel.party(p)) cs.add(pl.character(q));
        Ride r = ride(pr, cs);
        if (r != null) {
            StringJoiner j = new StringJoiner(", ");
            for (Building x : r.vs()) j.add(x.name + (drive(x).motor ? " (" + Math.round(range(x)) + " km left)" : ""));
            lines.add(line("With you: " + j + (r.rides() ? "; you ride." : "; you walk beside " + (r.vs().size() == 1 ? "it" : "them") + "."), NamedTextColor.AQUA));
            if (Travel.anyHostile() && r.rides()) {
                String no = stopped(r);
                if (no == null) b.add(btn("Drive on", "past them, before they reach you", x -> { say(x, driveOn(pl, x)); Travel.menu(pl, x); }));
                else lines.add(line("No driving on: " + no + ".", NamedTextColor.RED));
            }
        }
        if (!Travel.scene.isEmpty()) return;
        boolean any = false;
        for (Building x : all(pr)) if (here(x)) any = true;
        if (any) b.add(btn("Take a vehicle", "one that stands where you are", x -> pick(x)));
        if (r != null) for (Building x : r.vs()) b.add(btn("Leave " + x.name + " here", "it stays where you stand; at the base it is home", y -> { say(y, leave(x)); pr.save(); Travel.menu(pl, y); }));
    }

    static void pick(Player p) {
        Production pr = pl.production;
        List<String> ids = new ArrayList<>();
        for (Building x : all(pr)) if (here(x)) ids.add(x.id);
        Menus.pick(p, "Take a vehicle", "", ids, id -> pr.building(id).name, id -> text(pr.building(id)), (y, id) -> {
            List<Character> cs = new ArrayList<>();
            for (Player q : Travel.party(y)) cs.add(pl.character(q));
            say(y, take(pr, pl.base, pr.building(id), cs));
            pr.save();
            pl.base.save();
            Travel.menu(pl, y);
        }, y -> Travel.menu(pl, y));
    }
}
