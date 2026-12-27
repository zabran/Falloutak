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
 * <li><b>At home</b> the garage's crew keeps every one of them ({@link #needy}, {@link #tend}); they fill their tank from the
 * store as they leave ({@link #refuel}), an electric one with fusion microcells (the 222nd: 20 of them ~1 400 km, {@link #cells}).</li>
 * <li><b>An autopilot</b> (the 222nd: *"CS person can make the car automated"*, {@link Reworks}): its hand is {@value #AUTO} of the Pilot of who wrote it or of whoever helped
 * ({@link #auto}); it needs nobody at the wheel, on the road, with a crew or a caravan, and comes or goes home by itself ({@link #send}); in a fight somebody drives.</li>
 * <li><b>With the party</b> ({@link #take}, {@link #leave}): they ride if the seats are enough, else they walk beside a cart; the way is
 * looked for along the roads ({@link #path}), 8 hours a day; what they carry over their own limits lies on the vehicle; a motor needs a
 * driver ({@code Pilot}) and its fuel, and stops when the tank is empty.</li>
 * <li><b>The roads</b>: one stretch in {@value #BLOCK_OF} is blocked by wrecks or trees until somebody clears it ({@link #blocked}); the
 * first to drive there clears it, an hour of work shared by the party, and it stays clear (*"the road needs to be clear for cars"*).</li>
 * <li><b>Meetings</b>: in a motor fewer, as Fallout 2's car ({@link #MOTOR_MEET}), but its noise calls the Krtek and is heard farther; a
 * party that rides may drive on past what it saw in time ({@link #driveOn}): only a road block of people stops it.</li>
 * <li><b>The animals</b> (the 199th: *"raiding animals or using them to carry vehicals. We have horses, cattle and Trhač would be seriously great
 * here."*): a saddle, a pack saddle, a howdah are vehicles whose engine is the beast ({@link Drive#beast}, {@link Drive#ride}): it leaves the herd while
 * it is out ({@link #free}); the driver's skill is Biology ({@link #skill}); with cattle alone it is slower ({@link #OX}); the wild beasts give a
 * Trhač a wide berth ({@link #SCARED}).</li>
 * <li><b>The garage's tier</b> (the 199th: *""One garage" - please add tiers with bonuses."*): {@link #SHOPS}.</li>
 * <li><b>With a caravan</b>: {@link Caravans.Route#vehicles}.</li>
 * </ul>
 */
final class Vehicles {
    private Vehicles() {}

    static final String PARTY = "party", TRIP = "trip:", GARAGE = "Garage", SELF = "itself";
    /** An autopilot's Pilot: so much of its author's or of any pilot's who helped (the 223rd: *"lets make it author's or any cooperating pilot"*) [the share mine, EXAMPLE]. */
    static final double AUTO = 0.75;
    /** Fallout 2's car: its encounters 40 lower in the morning, 30 in the afternoon, the same at night (`fallout-classic.md` §1), read as % [mine]. */
    static final double[] MOTOR_MEET = {0.6, 0.7, 1};
    /** The Krtek hears an engine through the ground [mine]. */
    static final double KRTEK = 2;
    /** One road sector in so many is blocked at first, and the work to clear it: a wreck freed and pushed aside ~1 h (`fallout_find_costs.py`). */
    static final int BLOCK_OF = 60;
    static final double CLEAR_H = 1, NEAR_KM = 1;
    /** A caravan's roads: so much of a leg on them, the rest across [mine]; raiders who stand across the road; what it wears when overrun. */
    static final double ON_ROAD = 0.75, ROADBLOCK = 0.25, OVERRUN = 25;
    /** The 199th: an ox's pace against a horse's before a cart, and under a rider (oxen ~24 km a day, horses ~32 [X: NPS]) [inf]; the beasts that still
     *  come near a Trhač [mine]; a rider's chance to leave people behind who are on foot [mine]; what a vehicle's load is worth in hands to a find
     *  too big for a few people, kg a hand [mine]. */
    static final double OX = 0.75, OX_RIDDEN = 0.5, SCARED = 0.5, OUTRIDE = 0.5, HAND_KG = 100;
    static final String TRHAC = "Trhač";
    /** What a garage of this tier does: its pace, the share of the spare parts it uses, a motor's fuel and every vehicle's speed as they leave it, and
     *  whether it can mend motors and railway vehicles [the numbers mine, EXAMPLE]. */
    record Shop(double pace, double parts, double fuel, double speed, boolean motors) {
        String text() {
            StringJoiner j = new StringJoiner(", ");
            j.add("repairs " + (pace == 1 ? "at the usual pace" : "× " + Txt.f(pace)));
            if (parts < 1) j.add("spare parts −" + Math.round(100 * (1 - parts)) + " %");
            if (fuel < 1) j.add("the motors' fuel −" + Math.round(100 * (1 - fuel)) + " %");
            if (speed > 1) j.add("every vehicle +" + Math.round(100 * (speed - 1)) + " % faster");
            if (!motors) j.add("saddles, carts and bicycles only, no motors");
            return j.toString();
        }
    }
    static final Shop[] SHOPS = {new Shop(0, 1, 1, 1, false), new Shop(0.5, 1, 1, 1, false), new Shop(1, 1, 1, 1, true), new Shop(1.5, 0.8, 0.9, 1, true), new Shop(2.5, 0.6, 0.8, 1.1, true)};

    static Shop shop(int tier) { return SHOPS[Math.max(0, Math.min(SHOPS.length - 1, tier))]; }

    /** The tier of the best garage that stands and works, 0 none. */
    static int garage(Production p) { int t = 0; for (Building b : p.buildings) if (GARAGE.equals(b.kind) && b.condition > 0) t = Math.max(t, b.tier); return t; }

    /** The blocked stretches somebody has cleared (sector indices), saved with the travel state. */
    static final Set<Integer> cleared = new HashSet<>();
    /** TODO 77 ({@link Burrow#week}): the stretches a Krtek's tunnels have let fall in, saved with them; how many the last drive filled. */
    static final Set<Integer> sunk = new HashSet<>();
    static int lastFilled, lastDams;
    /** What the last drive did: stretches cleared. */
    static int lastCleared;

    static boolean is(Building b) { return b != null && b.kind() != null && b.kind().vehicle != null; }

    /** What it is to ride and to carry, with its reworks on it (the 200th). */
    static Drive drive(Building b) { return Reworks.drive(b); }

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
    /** The horses and oxen taught to pull that draw nothing now. */
    static int horses(Production p, Base base) { return free(p, base, "", Training.Task.DRAW); }

    /** What this vehicle's animal must have learned (the 200th): a rider's saddle, a pack saddle, else pulling. */
    static Training.Task task(Drive d) { return d.mount.isEmpty() ? Training.Task.DRAW : d.seats > 0 ? Training.Task.RIDE : Training.Task.PACK; }

    static int free(Production p, Base base, Drive d) { return free(p, base, d.beast, task(d)); }

    /** The beasts at home taught this and free: "" the horses and oxen, "Trhač" the tamed ones; one at another task is not free for a second. */
    static int free(Production p, Base base, String beast, Training.Task t) {
        boolean big = TRHAC.equals(beast);
        int able = 0, all = 0, busy = 0, same = 0;
        for (Production.Beast b : p.beasts) {
            if (!b.with.isEmpty() || (big ? !TRHAC.equals(b.kind) : !"Horses".equals(b.kind) && !"Cattle".equals(b.kind))) continue;
            all++;
            if (Training.knows(b, t)) able++;
        }
        for (Building b : all(p)) if (!home(b) && big == TRHAC.equals(drive(b).beast)) { busy += drive(b).draught; if (task(drive(b)) == t) same += drive(b).draught; }
        return Math.max(0, Math.min(able - same, all - busy));
    }

    static String beasts(Drive d) { return TRHAC.equals(d.beast) ? "a tamed Trhač" : d.draught == 1 ? "1 horse or ox" : d.draught + " horses or oxen"; }

    /** Taught oxen and no taught horse: what they draw or carry is slower. */
    static double team(Drive d, boolean oxen) { return d.draught <= 0 || !d.beast.isEmpty() || !oxen ? 1 : d.ride ? OX_RIDDEN : OX; }

    static boolean oxen(Production p) {
        boolean ox = false;
        if (p != null) for (Production.Beast b : p.beasts) { if ("Horses".equals(b.kind) && !b.tasks.isEmpty()) return false; ox |= "Cattle".equals(b.kind); }
        return ox;
    }

    private static boolean oxen() { return pl != null && oxen(pl.production); }

    /** Who may handle it, the skill of its need: a machine by Pilot, a beast by Biology (it tames and trains them) [mine]. */
    static String skill(Drive d) { return beast(d) ? "Biology" : "Pilot"; }

    static boolean beast(Drive d) { return d.draught > 0 && !d.motor; }

    /** How well he handles it ({@link Driving}): his Pilot; with a beast half Pilot, half Biology (the 204th, Marek 12-24: *"another half of it should come from biology"*). */
    static double hand(Character c, Drive d) { return hand(c, beast(d)); }

    static double hand(Character c, boolean beast) { return beast ? (c.skill("Pilot") + c.skill("Biology")) / 2 : c.skill("Pilot"); }

    static double hand(List<Character> cs, boolean beast) { double s = 0; for (Character c : cs) if (!c.dead) s = Math.max(s, hand(c, beast)); return s; }

    /** The words for that number. */
    static String hands(Drive d) { return beast(d) ? "Pilot and Biology, half each:" : "Pilot"; }

    /** Fallen on and overrun: the condition it loses, by the hand of the group that drives it (the 203rd: all harm it takes). */
    static void overrun(List<Building> vs, String group) {
        Character c = Menus.pl == null || Menus.pl.roster == null ? null : Menus.pl.roster.statblock(group);
        for (Building b : vs) b.condition = Math.max(1, b.condition - OVERRUN * (c == null && auto(b) <= 0 ? 1 : Driving.takes(Math.max(auto(b), c == null ? 0 : hand(c, drive(b))))));
    }

    static boolean trhac(List<Building> vs) { for (Building b : vs) if (TRHAC.equals(drive(b).beast)) return true; return false; }

    /** What it burns a 100 km as its garage tuned it. */
    static double per100(Building b) { return drive(b).per100 * shop(b.tuned).fuel; }

    /** ... and as its driver drives it (the 201st, {@link Driving#thrift}). */
    static double per100(Building b, double pilot) { return per100(b) * Driving.thrift(pilot); }

    /** The hands its load is worth to a find too heavy for a few people: a crew's or a party's (72nd's {@link Forage#PARTY}). */
    static int hands(List<Building> vs) { double kg = 0; for (Building b : vs) kg += drive(b).load; return (int) Math.floor(kg / HAND_KG + 1e-9); }

    /**
     * Books a vehicle at home for a way of so many km with a group whose statblock is {@code who}: the fuel it lacks out of the store, its garage's tuning; null,
     * or why it stays ("is broken").
     */
    static String book(Production p, Base base, Building b, Character who, double km, String with) {
        Drive d = drive(b);
        int tuned = garage(p);
        double burn = d.per100 * shop(tuned).fuel * Driving.thrift(Math.max(auto(b), who == null ? 0 : who.skill("Pilot")));
        int fuel = !d.motor ? 0 : Math.max(0, (int) Math.ceil(km * burn / 100 - b.fuel - 1e-9)), have = 0;
        for (int tier = d.fuel_tier; d.motor && tier <= 4; tier++) have += base.count(d.fuel, tier, 0);
        double skill = who == null ? 0 : who.skill(skill(d));
        String no = !home(b) ? "is away" : b.condition <= 0 ? "is broken" : d.draught > free(p, base, d) ? d.beast.isEmpty() ? "has no horses taught to " + task(d).word : "has no Trhač taught to " + task(d).word
                : d.pilot > 0 && skill < d.pilot ? "has no driver (" + skill(d) + " " + d.pilot + ")"
                : fuel > have ? "lacks " + (fuel - have) + " " + (cells(d) ? fuelName(d) : d.fuel) + " for the way" : null;
        if (no != null) return no;
        for (int tier = d.fuel_tier; fuel > 0 && tier <= 4; tier++) {
            int n = Math.min(fuel, base.count(d.fuel, tier, 0));
            if (n <= 0) continue;
            base.takeUnits(d.fuel, tier, 0, n);
            b.fuel += n;
            fuel -= n;
        }
        b.tuned = tuned;
        b.with = with;
        return null;
    }

    /** Runs on fusion microcells. */
    static boolean cells(Drive d) { return "Power".equals(d.fuel); }

    static String fuelName(Drive d) { return cells(d) ? "fusion microcells" : d.fuel + " " + Rules.roman(d.fuel_tier); }

    /** Its autopilot's Pilot, 0 none. */
    static double auto(Building b) { return b.reworks.contains(Reworks.AUTOPILOT) ? b.auto : 0; }

    /** Whose hand drives them: his, or their autopilots' when every motor of them has a better one. */
    static double steer(List<Building> vs, double pilot) {
        double a = Double.MAX_VALUE;
        for (Building b : vs) if (drive(b).motor) a = Math.min(a, auto(b));
        return a == Double.MAX_VALUE ? pilot : Math.max(pilot, a);
    }

    /** Fills the tank from the store, the lowest tier that burns first; the units taken. */
    static int refuel(Building b, Base base) {
        Drive d = drive(b);
        if (!d.motor || base == null) return 0;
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

    /** The km its tank still drives; no motor needs none. */
    static double range(Building b) { Drive d = drive(b); return !d.motor || d.per100 <= 0 ? Double.MAX_VALUE : 100 * b.fuel / per100(b); }

    static double range(Building b, double pilot) { return range(b) == Double.MAX_VALUE ? Double.MAX_VALUE : range(b) / Driving.thrift(pilot); }

    // ------------------------------------------------------------------ the garage
    static Building needy(Production p, Base base) { return needy(p, base, 2); }

    /** The vehicle at home the garage's crew should see to next: an upkeep due, then the most worn; null when all are in order (a lean-to leaves the motors
     *  and the railway's to their own crews). */
    static Building needy(Production p, Base base, int tier) {
        Building worn = null;
        for (Building b : all(p)) {
            if (!home(b) || Production.upkeepTool(b, base) == 0 || !shop(tier).motors && (drive(b).motor || drive(b).rail > 0)) continue;
            if (b.upkeepDone < p.upkeep(b) - 1e-9 && Production.partsShort(b, base) == null) return b;
            if (b.condition < 100 && (worn == null || b.condition < worn.condition)) worn = b;
        }
        return worn;
    }

    /** The garage's work on it, an hour at a time, at its tier's pace; what its tier saves of the parts is credited to the next time ({@link #SHOPS}). */
    static void tend(Production p, Building v, double work, Base base, Building garage) {
        int tool = Production.upkeepTool(v, base);
        Shop shop = shop(garage.tier);
        double w = work * shop.pace;
        if (v.upkeepDone < p.upkeep(v) - 1e-9) {
            if (!v.partsDue.isEmpty()) {
                if (shop.parts < 1) v.partsDue.forEach((k, n) -> v.partsCarry.merge(k, -n * (1 / shop.parts - 1), Double::sum));   // over the years the tier's share
                Production.takeParts(v, base);
            }
            v.upkeepDone = Math.min(p.upkeep(v), v.upkeepDone + w);
        } else v.condition = Math.min(100, v.condition + Production.repairPerHour(v.tier) * w);
        base.wear(Production.UPKEEP_TOOL, tool, work * Production.toolWear(tool));
    }

    // ------------------------------------------------------------------ the ride
    /** What a party or a caravan travels with: does everybody ride, the best driver's skill at it ({@link #skill()}). */
    record Ride(List<Building> vs, boolean rides, double pilot, double aboard, String why) {   // aboard: the kilos of its load those with them take, why: nobody rides ({@link Company#room})
        Ride(List<Building> vs, boolean rides, double pilot) { this(vs, rides, pilot, 0, ""); }

        boolean motor() { for (Building b : vs) if (drive(b).motor) return true; return false; }

        /** Beasts alone draw and carry it: then its driver's hand is half Biology ({@link Vehicles#hand}). */
        boolean beasts() { for (Building b : vs) if (!beast(drive(b))) return false; return !vs.isEmpty(); }

        String skill() { return beasts() ? "Pilot and Biology, half each," : "Pilot"; }

        /** On rails: every one of them runs on them. */
        boolean rails() { for (Building b : vs) if (drive(b).rail <= 0) return false; return true; }

        /** Needs a clear road: a motor or a cart behind animals; a beast with a saddle steps round. */
        boolean heavy() { if (!rails()) for (Building b : vs) if (drive(b).motor || drive(b).draught > 0 && drive(b).mount.isEmpty()) return true; return false; }

        double load() { double kg = 0; for (Building b : vs) kg += drive(b).load; return Math.max(0, kg - aboard); }

        int loud() { int l = 0; for (Building b : vs) l = Math.max(l, drive(b).loud); return l; }

        double range() { double r = Double.MAX_VALUE; for (Building b : vs) r = Math.min(r, Vehicles.range(b, pilot)); return r; }

        /** Its speed on this terrain, km an hour: the slowest vehicle's, no faster than the walkers' beside a cart; a good driver faster. */
        double kmh(String terrain, double walk) {
            double v = Double.MAX_VALUE;
            boolean rails = rails(), oxen = oxen();
            for (Building b : vs) v = Math.min(v, (rails ? drive(b).rail / 8 : Vehicles.kmh(drive(b), terrain)) * Production.efficiency(b) * team(drive(b), oxen) * Company.pace(b) * Training.pace(pl == null ? null : pl.production, drive(b)) * shop(b.tuned).speed * (drive(b).motor ? Driving.pace(rails ? "road" : terrain, pilot) : 1));
            return rides ? v : Math.min(v, walk);
        }
    }

    /** A village's lane against a main road [mine]: narrower, its trees down, nobody's wrecks towed. */
    static final double LANE = 0.7;

    /** What is under the wheels there: the map's terrain, but "lane" where a minor road crosses it (a main road marks its whole sector). */
    static String ground(WorldMap m, int i, int j) { String t = m.terrainAt(i, j); return !t.equals("road") && !t.equals("sea") && m.road16[i * m.w + j] > 0 ? "lane" : t; }

    static double kmh(Drive d, String terrain) {
        return switch (terrain) { case "road" -> d.road / 8; case "lane" -> Math.max(LANE * d.road, d.open) / 8; case "field" -> d.open / 8; case "sea" -> 0; default -> d.rough / 8; };
    }

    static int seats(List<Building> vs) { int n = 0; for (Building b : vs) n += drive(b).seats; return n; }

    /** The party's ride now, or null on foot. */
    static Ride ride(Production p, List<Character> cs) {
        List<Building> vs = with(p, PARTY);
        if (vs.isEmpty()) return null;
        Ride r = new Ride(vs, false, 0);
        List<Company.One> with = new ArrayList<>(Company.of(pl, cs));
        if (!r.motor()) with.removeIf(o -> o.man() == null);   // the 216th: beside a cart or a saddle the animals and the robots walk
        Company.Room room = Company.room(with, cs.size(), seats(vs), r.load());
        return new Ride(vs, room.all(), steer(vs, hand(cs, r.beasts())), room.kg(), room.why());
    }

    /** The best of the living at a skill. */
    static double best(List<Character> cs, String skill) { double s = 0; for (Character c : cs) if (!c.dead) s = Math.max(s, c.skill(skill)); return s; }

    /** What the party carries over its own limits, in kg. */
    static double over(List<Character> cs) { double kg = 0; for (Character c : cs) kg += Math.max(0, c.carriedKg - c.capacityKg()); return kg; }

    // ------------------------------------------------------------------ the roads
    /** Is this road sector still blocked: one in {@value #BLOCK_OF}, always the same ones, until somebody clears it. */
    static boolean blocked(WorldMap m, int i, int j) {
        String t = ground(m, i, j);
        if (!t.equals("road") && !t.equals("lane")) return false;
        int k = i * m.w + j;
        return sunk.contains(k) || Overgrowth.dammed(k) || Overgrowth.choked(m, i, j, Travel.years()) || Math.floorMod((k * 0x9E3779B1) >>> 7, BLOCK_OF) == 0 && !cleared.contains(k);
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
                double t = best[k] + m.km(i, j, ni, nj) / v + (block > 0 && blocked(m, ni, nj) ? block * Burrow.work(m, ni, nj) / CLEAR_H : 0);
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

    /** A sector's meetings for this ride: fewer in a motor by day, but the Krtek comes to its noise; half the beasts keep away from a Trhač. */
    static List<WorldMap.Row> meet(List<WorldMap.Row> rows, Ride r, double hour) {
        if (r == null || !r.motor() && !trhac(r.vs())) return rows;
        List<WorldMap.Row> l = new ArrayList<>();
        if (!r.motor()) {
            for (WorldMap.Row x : rows) { double k = x.kind().key().startsWith("creature:") ? SCARED : 1; l.add(new WorldMap.Row(x.kind(), x.fight() * k, x.peace())); }
            return l;
        }
        double f = MOTOR_MEET[part(hour)];
        for (WorldMap.Row x : rows) { double k = f * (x.kind().key().toLowerCase(Locale.ROOT).contains("krtek") ? KRTEK / f : 1); l.add(new WorldMap.Row(x.kind(), x.fight() * k, x.peace() * k)); }
        return l;
    }

    /** The party drove so far for so long: its tank and its running hours. */
    static void drove(Ride r, double km, double hours) {
        for (Building b : r.vs()) {
            Drive d = drive(b);
            if (d.motor) b.fuel = Math.max(0, b.fuel - km * per100(b, r.pilot()) / 100);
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
        if (b.parked == null && d.draught > free(p, base, d)) return "! " + b.name + " needs " + beasts(d) + " taught to " + task(d).word + " (Trained animals), " + free(p, base, d) + " are free";
        double pilot = best(party, skill(d)), hand = Math.max(auto(b), hand(party, beast(d)));
        int drivers = 0;
        for (Character c : party) if (!c.dead) drivers++;
        if (d.pilot > 0 && pilot < d.pilot) return "! nobody of you can drive " + b.name + ": " + skill(d) + " " + d.pilot + " (your best " + Math.round(pilot) + ")";
        for (Building x : with(p, PARTY)) {
            if (drive(x).seats > 0 && auto(x) <= 0) drivers--;
            if (drive(x).rail > 0 != d.rail > 0) return "! " + (d.rail > 0 ? b.name : x.name) + " runs on rails, " + (d.rail > 0 ? x.name : b.name) + " does not";
        }
        if (d.seats > 0 && drivers <= 0 && auto(b) <= 0) return "! each of you rides one already";
        if (b.parked == null) b.tuned = garage(p);
        int took = b.parked == null ? refuel(b, base) : 0;
        if (d.motor && b.fuel < 0.05) return "! " + b.name + " has " + "no fuel: " + fuelName(d) + (cells(d) ? " in the store drive it" : " or better in the store fills it");
        b.with = PARTY;
        b.parked = null;
        return "You take " + b.name + (took > 0 ? ", its tank filled with " + took + " " + (cells(d) ? fuelName(d) : d.fuel) : "") + (d.motor ? " (it drives " + Math.round(range(b, hand)) + " km)" : "") + ". " + (auto(b) >= hand && auto(b) > 0 ? "It drives itself, Pilot" : hands(d)) + " " + Math.round(hand) + ": " + Driving.text(d, hand) + ".";
    }

    /** It stays where the party stands: at home, or parked on the map. */
    static String leave(Building b) {
        b.with = "";
        b.parked = atHome() ? null : new double[]{Travel.pi, Travel.pj};
        return b.parked == null ? b.name + " is home." : b.name + " stays " + Travel.where() + ".";
    }

    // ------------------------------------------------------------------ it drives itself
    /**
     * An autopilot alone at the wheel (the 222nd): from where it stands to {@code to} ({@code null} home) by the clear roads, through towns and across open ground, never through a forest, nor over a
     * blocked stretch (nobody aboard clears it); day and night; its fuel for the whole way at once. Nobody aboard, nobody to rob [mine].
     */
    static String send(Production p, Base base, Building b, double[] to) {
        Drive d = drive(b);
        double pilot = auto(b);
        WorldMap m = Travel.map;
        WorldMap.Place h = m == null ? null : Crews.home();
        if (pilot <= 0) return "! " + b.name + " has no autopilot";
        if (m == null || h == null) return "! no map to drive by";
        if (!b.with.isEmpty()) return "! " + b.name + " is " + where(b);
        if (b.condition <= 0) return "! " + b.name + " is broken";
        double[] at = b.parked == null ? new double[]{h.i() + 0.5, h.j() + 0.5} : b.parked, end = to == null ? new double[]{h.i() + 0.5, h.j() + 0.5} : to;
        if (m.km(at[0], at[1], end[0], end[1]) <= NEAR_KM) return "! " + b.name + " stands there";
        ToDoubleFunction<int[]> kmh = c -> { String t = ground(m, c[0], c[1]); return blocked(m, c[0], c[1]) || t.equals("forest") ? 0 : kmh(d, t) * Driving.pace(t, pilot) * Production.efficiency(b) * shop(b.tuned).speed; };
        int[] a = {(int) at[0], (int) at[1]}, z = {(int) end[0], (int) end[1]};
        List<int[]> way = path(m, a[0], a[1], z[0], z[1], c -> c[0] == z[0] && c[1] == z[1] ? Math.max(1, kmh.applyAsDouble(c)) : kmh.applyAsDouble(c), Math.max(1, kmh(d, "road") * Driving.pace("road", pilot) * 1.2), 0);
        if (way.isEmpty()) return "! no clear way leads there for " + b.name + ": it does not drive through forests, nor over a blocked road";
        double km = 0, hours = 0, i = at[0], j = at[1];
        for (int[] c : way) { double k = m.km(i, j, c[0] + 0.5, c[1] + 0.5); km += k; hours += k / Math.max(1, kmh.applyAsDouble(c)); i = c[0] + 0.5; j = c[1] + 0.5; }
        if (b.parked == null) { b.tuned = garage(p); refuel(b, base); }
        double burn = km * per100(b, pilot) / 100;
        if (burn > b.fuel + 1e-9) return "! " + b.name + " has fuel for " + Math.round(range(b, pilot)) + " km, the way is " + Math.round(km);
        b.fuel -= burn;
        b.ranHours += hours;
        b.with = SELF;
        b.selfTo = to == null ? null : to.clone();
        b.selfLeft = hours;
        b.parked = null;
        return b.name + " drives off by itself: " + Math.round(km) + " km, " + Txt.f(Math.max(0.1, Math.round(10 * hours) / 10.0)) + " h.";
    }

    /** So many hours pass for those that drive by themselves; who arrived. */
    static List<String> advance(Production p, double hours) {
        List<String> out = new ArrayList<>();
        for (Building b : all(p)) {
            if (!b.with.equals(SELF)) continue;
            b.selfLeft -= hours;
            if (b.selfLeft > 1e-9) continue;
            b.with = "";
            b.selfLeft = 0;
            b.parked = b.selfTo;
            b.selfTo = null;
            out.add(b.name + (b.parked == null ? " is home: it drove itself." : " has driven itself to where you called it."));
        }
        return out;
    }

    static String where(Building b) {
        if (b.with.equals(PARTY)) return "with the party";
        if (b.with.startsWith(TRIP)) return "with a caravan";
        if (b.with.equals(SELF)) return "on its way " + (b.selfTo == null ? "home" : "to you") + " by itself, " + Txt.f(Math.max(0.1, Math.round(10 * b.selfLeft) / 10.0)) + " h more";
        if (b.parked == null) return "at home";
        WorldMap.Place q = Travel.map == null ? null : Travel.map.nearest(b.parked[0], b.parked[1]);
        return "left on the map" + (q == null ? "" : " near " + q.name());
    }

    /** One line: where it is, its state, its tank, what it does. */
    static String text(Building b) {
        Drive d = drive(b);
        return b.name + ": " + where(b) + ", condition " + Production.pct(b.condition) + " %" + (d.motor ? ", " + Txt.f(Math.floor(b.fuel)) + " of "
                + Txt.f(d.tank) + " " + (cells(d) ? "cells live" : d.fuel + " in the tank") + " (" + Math.round(range(b)) + " km)" : "") + ". " + about(d) + "." + (Reworks.text(b).isEmpty() ? "" : " " + Reworks.text(b) + ".");
    }

    static String about(Drive d) {
        StringJoiner j = new StringJoiner(", ");
        if (d.rail > 0) j.add(Math.round(d.rail) + " km a day on a mended railway, nowhere else");
        else j.add(Math.round(d.road) + " km a day on a road, " + Math.round(d.open) + " in the open, " + Math.round(d.rough) + " in forest or ruins");
        if (d.seats > 0) j.add(d.seats + (d.seats == 1 ? " rider" : " people"));
        if (d.load > 0) j.add(Math.round(d.load) + " kg");
        if (d.draught > 0) j.add(beasts(d));
        if (d.motor) j.add(Txt.f(Math.round(100 * d.per100) / 100.0) + " " + fuelName(d) + " a 100 km");
        if (d.pilot > 0) j.add(skill(d) + " " + d.pilot);
        return j.toString();
    }

    // ------------------------------------------------------------------ driving on past a meeting
    /** Why the party cannot drive on, or null; the check of a creature's ambush against the driver's Pilot, no roll. */
    static String stopped(Ride r) {
        if (r == null || !r.rides()) return "you are on foot";
        for (Travel.Met m : Travel.scene) {
            if (!m.hostile() || m.glimpsed) continue;
            if (m.e.kind().people()) return m.e.kind().name() + " have blocked the road";
            if (r.pilot() < m.difficulty) return m.e.kind().name() + " are upon you: " + r.skill() + " " + m.difficulty + " to shake them off";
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
        for (Player q : ps) { double v = hand(pl.character(q), r.beasts()); if (v > bp) { bp = v; driver = q; } }
        long xp = 0;
        List<String> what = new ArrayList<>();
        for (Travel.Met m : Travel.scene) if (m.hostile()) { what.add(m.e.text()); if (!m.glimpsed) xp += Travel.dodgeXp(m.difficulty); }
        Travel.scene.removeIf(Travel.Met::hostile);
        Travel.dug.clear();
        if (xp > 0) pl.roster.award(driver, xp, r.motor() ? "an ambush shaken off at the wheel" : "an ambush shaken off at a gallop");
        Menus.tellGm("travel: drove on past " + String.join(", ", what));
        return "You " + (r.beasts() ? "ride" : "drive") + " on and leave them behind" + (xp > 0 ? ": " + driver.getName() + "'s hand, " + xp + " XP" : "") + ".";
    }

    // ------------------------------------------------------------------ the pages
    /** Every vehicle and the garage: a line each, its page behind a button. */
    static void page(Player p) {
        Production pr = pl.production;
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        List<Building> vs = all(pr);
        Building g = pr.buildings.stream().filter(x -> GARAGE.equals(x.kind)).max(java.util.Comparator.comparingInt(x -> x.tier)).orElse(null);
        lines.add(line(g == null ? "No garage: each vehicle needs a crew of its own for its upkeep. Build a cart shed (Work anywhere in the base)."
                : g.name + " (Tier " + Rules.roman(g.tier) + "), a crew of " + g.crew.size() + ": it keeps " + (shop(g.tier).motors ? "every vehicle" : "the saddles, carts and bicycles") + " at home in order.",
                g == null ? NamedTextColor.RED : NamedTextColor.WHITE));
        if (g != null) lines.add(line(shopText(g.tier), NamedTextColor.GRAY));
        lines.add(line("Horses and oxen free: " + horses(pr, pl.base) + " taught to pull, " + free(pr, pl.base, "", Training.Task.RIDE) + " to be ridden, " + free(pr, pl.base, "", Training.Task.PACK) + " to carry" + (oxen(pr) ? " (oxen: three quarters of a horse's pace)" : "") + (pl.base.unlockedName(TRHAC) ? "; a Trhač to pull: " + free(pr, pl.base, TRHAC, Training.Task.DRAW) : "") + ". Fuel in the store: " + pl.base.count("Fuel", 3, 0) + " of Tier III, " + pl.base.count("Fuel", 1, 0) + " of firewood's.", NamedTextColor.GRAY));
        for (Building x : vs) {
            lines.add(line(text(x), x.condition <= 0 ? NamedTextColor.RED : NamedTextColor.GOLD));
            double hand = hand(pl.character(p), drive(x)), need = pl.character(p).skill(skill(drive(x)));   // the 201st: what his skill does with it
            if (auto(x) > 0) lines.add(line("It drives itself as Pilot " + Math.round(auto(x)) + ": " + Driving.text(drive(x), auto(x)) + ".", NamedTextColor.GRAY));
            else if (drive(x).pilot > 0) lines.add(line("At your hands (" + hands(drive(x)) + " " + Math.round(hand) + "): " + (need < drive(x).pilot ? "you cannot drive it, " + skill(drive(x)) + " " + drive(x).pilot : Driving.text(drive(x), hand)) + ".", NamedTextColor.GRAY));
        }
        if (vs.isEmpty()) lines.add(line("No vehicle yet: a hand cart, a bicycle or a saddle at a workbench; carts, old cars and tractors in a garage.", NamedTextColor.GRAY));
        for (Building x : vs) b.add(btn(x.name, where(x) + ": its upkeep and its crew", y -> Works.building(y, x.id)));
        if (g != null) b.add(btn("The garage: " + g.name, "what is built there, its crew", y -> Works.building(y, g.id)));
        if (Travel.map != null && !Rails.sections().isEmpty()) b.add(btn("The railway", "the lines round the base: what is mended, whom to send", Rails::page));
        Menus.menu(p, "Vehicles", lines, b, Works::main);
    }

    /** A garage's bonuses and its next tier's. */
    static String shopText(int tier) {
        String s = "Tier " + Rules.roman(Math.max(1, tier)) + ": " + shop(tier).text() + ".";
        return tier >= 4 ? s : s + " Tier " + Rules.roman(tier + 1) + " would give: " + shop(tier + 1).text() + ".";
    }

    /** On the travel menu: what the party has, what stands here to take. */
    static void travel(Player p, List<Component> lines, List<Ui.Btn> b) {
        Production pr = pl.production;
        List<Character> cs = new ArrayList<>();
        for (Player q : Travel.party(p)) cs.add(pl.character(q));
        Ride r = ride(pr, cs);
        if (r != null) {
            StringJoiner j = new StringJoiner(", ");
            for (Building x : r.vs()) j.add(x.name + (drive(x).motor ? " (" + Math.round(range(x, r.pilot())) + " km left)" : ""));
            lines.add(line("With you: " + j + (r.rides() ? "; you ride." : "; you walk beside " + (r.vs().size() == 1 ? "it" : "them") + (r.why().isEmpty() ? "" : ": " + r.why()) + "."), NamedTextColor.AQUA));
            if (Travel.anyHostile() && r.rides()) {
                String no = stopped(r);
                if (no == null) b.add(btn(r.beasts() ? "Ride on" : "Drive on", "past them, before they reach you", x -> { say(x, driveOn(pl, x)); Travel.menu(pl, x); }));
                else lines.add(line("No driving on: " + no + ".", NamedTextColor.RED));
            }
        }
        if (!Travel.scene.isEmpty()) return;
        boolean any = false;
        for (Building x : all(pr)) if (here(x)) any = true;
        for (Building x : all(pr)) if (auto(x) > 0 && x.with.isEmpty() && !here(x)) b.add(btn("Call " + x.name, "it drives here itself by the clear roads", y -> { say(y, send(pr, pl.base, x, new double[]{Travel.pi, Travel.pj})); pr.save(); pl.base.save(); Travel.menu(pl, y); }));
        for (Building x : all(pr)) if (x.with.equals(SELF)) lines.add(line(x.name + " is " + where(x) + ".", NamedTextColor.AQUA));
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
