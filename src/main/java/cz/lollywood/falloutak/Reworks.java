package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import cz.lollywood.falloutak.Production.Drive;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.pl;
import static cz.lollywood.falloutak.Menus.say;

/**
 * THE VEHICLES REWORKED (TODO 82, Lore `09f` §1; the 200th, Marek 12-23: *"what about some vehical re-works/tunning? changing used fuel system, adding plating,
 * installing machine gun on it etc. These things should be possible to do here, at least some simple ones."*).
 * <ul>
 * <li>A {@link Rework} goes into one place of the vehicle ({@link Rework#slot}): its fuel, its plates, the gun's mount, the bumper, the wheels, the tank, the
 * hitch, the exhaust; another one there replaces it. Ordered at home in a garage of its tier by a check of the garage's crew or your own skill, its parts out
 * of the store at once, the hours the garage's crew's at its pace ({@link #work}); a big one (a ton and more of load) takes twice.</li>
 * <li>What it changes is read everywhere by {@link Vehicles#drive}: a copy of its kind's {@link Drive} with the reworks on it ({@link #drive}).</li>
 * <li><b>A mounted gun</b>: any two-handed gun or launcher from your hands with your rounds ({@link #mount}); in a fight whoever rides fires it by his own
 * skill and AP ({@link Wheels#fire}), the mount bears it: no minimum Strength, no recoil of his.</li>
 * </ul>
 * <p>The 222nd, Marek 12-27: *"500 km makes little sense here, lets go with the 1400 km. Also, since the batteries are quite tiny ... you can put in even more batteries as
 * a part of tunning. Also, car tunning is a combination of Engineer and Pilot. And as a part of tunning, CS person can make the car automated."*: an electric drive burns
 * fusion microcells ({@link Vehicles#cells}), 20 of them ~1 400 km; the racks hold more; a motor's rework is checked by *Tuning* ({@link Rules#TUNING}, the 223rd), the best
 * tuner's among you and the garage's crew ({@link #tuned}); the *Autopilot* by Computer Science, and it drives after its author or any pilot who helps ({@link #pilot}, {@link Vehicles#auto}).</p>
 * [the numbers mine, EXAMPLE, but: spirit 26.8 against petrol's 43 MJ a kg [real]; a car's firewood on wood gas by the *Wood-gas car*; 8 mm of steel over 4 m2
 * of a car's sides = 250 kg [real]]
 */
final class Reworks {
    private Reworks() {}

    /** One of them: its place, the garage's tier it needs, the card it needs ("" none), the check, the hours, the parts ("Type|tier" to units), whom it fits, what it does. */
    record Rework(String name, String slot, int garage, String card, String skill, int need, double hours, Map<String, Integer> parts, Predicate<Drive> fits,
                  Consumer<Drive> to, String does) { }

    static final Map<String, Rework> ALL = new LinkedHashMap<>();
    /** The most a vehicle's body hides, %. */
    static final int COVER_MOST = 70;
    /** What the kinds on wood gas burn, against a petrol car's 6.5 kg a 100 km. */
    static final double WOOD_KG = 30 / 6.5, SPIRIT = 1.6;
    /** The cells an electric drive takes and the km they drive a car (`09f` §3: 45 MJ a cell, 250 kWh of them, ~18 kWh a 100 km); by a petrol engine's kilos so many cells. */
    static final int CELLS = 20;
    static final double CELLS_KM = 1400, CELLS_A_KG = 100 * CELLS / CELLS_KM / 6.5;
    static final String CELL = "Power|4", CS = "Computer Science", AUTOPILOT = "Autopilot";

    private static final Predicate<Drive> MOTOR = d -> d.motor && d.rail <= 0, BURNS = MOTOR.and(d -> "Fuel".equals(d.fuel)),
            WALLS = d -> d.rail <= 0 && d.mount.isEmpty() && d.hp >= 50, CELLED = MOTOR.and(Vehicles::cells);

    static double size(Drive d) { return d.load >= 1000 ? 2 : 1; }

    private static void speed(Drive d, double road, double off) { d.road *= road; d.open *= off; d.rough *= off; }

    private static void plates(Drive d, double hp, int dt, int cover, double kg, double pace) {
        d.hp = (int) Math.round(d.hp * hp);
        d.dt += dt;
        d.cover = Math.min(COVER_MOST, d.cover + cover);
        d.load -= kg * size(d);
        speed(d, pace, pace);
        d.pace *= pace;
        if (!Vehicles.cells(d)) d.per100 *= 2 - pace;
        else d.per100 *= 1 + (1 - pace) / 2;
    }

    private static void add(String name, String slot, int garage, String card, String skill, int need, double hours, Map<String, Integer> parts, Predicate<Drive> fits, Consumer<Drive> to, String does) {
        ALL.put(name, new Rework(name, slot, garage, card, skill, need, hours, parts, fits, to, does));
    }

    static {
        add("Wood-gas generator", "fuel", 2, "Wood-gas engines", "Engineering", 55, 40, Map.of("Metal|2", 105), BURNS.and(d -> d.fuel_tier >= 2), d -> {
            d.per100 *= WOOD_KG; d.tank = 3 * d.per100; d.fuel_tier = 1; speed(d, 0.8, 0.75); d.load -= 100 * size(d); d.pilot += 10; d.pace *= 5 / 6.0;
        }, "it runs on firewood: a fifth slower, a gasifier's weight on its tail, a driver who can tend a fire");
        add("Spirit carburettor", "fuel", 2, "Engines without electronics", "Engineering", 40, 12, Map.of("Machinery|2", 4, "Metal|2", 2), BURNS.and(d -> d.fuel_tier == 3), d -> {
            d.per100 *= SPIRIT; d.fuel_tier = 2;
        }, "it runs on spirit, oil and stale petrol (Fuel II), more than half as much again of it");
        add("Electric drive", "fuel", 4, "Electric drives", "Engineering", 100, 120, Map.of("Electronics|4", 5, "Machinery|4", 3, "Power|4", 20), BURNS, d -> {
            d.per100 *= CELLS_A_KG; d.tank = CELLS * size(d); d.fuel = "Power"; d.fuel_tier = 4; d.loud = 5; speed(d, 1.2, 1.1); d.pace += 1;
        }, "it runs on fusion microcells, a car 1 400 km on twenty of them, nearly silent");
        add("Thick boards", "plate", 1, "", "Crafting", 25, 16, Map.of("Wood|2", 60, "Metal|2", 5), WALLS, d -> plates(d, 1.3, 0, 15, 60, 0.95),
                "a Hussite war wagon's sides: more of you behind wood");
        add("Sheet metal", "plate", 2, "", "Crafting", 35, 30, Map.of("Metal|2", 120), WALLS, d -> plates(d, 1.3, 3, 15, 120, 0.92), "boiler plate and road signs: pistols and arrows lose their bite");
        add("Steel plates", "plate", 3, "", "Crafting", 55, 60, Map.of("Metal|3", 250), WALLS, d -> plates(d, 1.6, 9, 25, 250, 0.85), "8 mm of steel round the seats: a rifle hardly gets through");
        add("Composite plates", "plate", 4, "", "Engineering", 80, 60, Map.of("Metal|4", 120), WALLS, d -> plates(d, 1.6, 14, 25, 120, 0.95), "2040s armour: the steel's worth and more at half its weight");
        add("Gun mount", "gun", 2, "", "Engineering", 35, 14, Map.of("Metal|2", 25, "Machinery|2", 3), d -> d.rail <= 0 && ("trhac".equals(d.mount) || WALLS.test(d)), d -> d.guns = 1,
                "a pintle that bears any gun; who stands at it is only half covered");
        add("Gun ring with a shield", "gun", 3, "", "Engineering", 50, 30, Map.of("Metal|3", 60, "Machinery|3", 8), WALLS, d -> { d.guns = 1; d.shielded = true; d.load -= 60; },
                "a ring on the roof with a plate before the gunner: he keeps the vehicle's cover");
        add("Ram bar", "bumper", 2, "", "Crafting", 35, 12, Map.of("Metal|2", 45), MOTOR, d -> { d.ram += 25; d.rammed = 0.5; }, "a welded bar: it hits harder and takes half of it itself");
        add("Off-road wheels", "wheels", 2, "", "Engineering", 45, 24, Map.of("Machinery|2", 25, "Metal|2", 20), d -> d.rail <= 0 && d.mount.isEmpty() && (d.motor || d.seats == 4), d -> { d.open *= 1.3; d.rough *= 1.6; d.road *= 0.92; },
                "tractor tyres and a raised axle: a third faster across country");
        add("Second tank", "tank", 2, "", "Crafting", 25, 5, Map.of("Metal|2", 12), BURNS, d -> { d.tank *= 2; d.load -= 40; }, "twice as far without the store");
        add("Second cell rack", "tank", 4, "", "Engineering", 60, 10, Map.of(CELL, CELLS, "Metal|4", 2), CELLED, d -> { d.tank += CELLS * size(d); d.load -= 12 * size(d); },
                "twenty more cells under the seats, ten kilos of them: twice as far");
        add("Four cell racks", "tank", 4, "", "Engineering", 75, 20, Map.of(CELL, 3 * CELLS, "Metal|4", 5), CELLED, d -> { d.tank += 3 * CELLS * size(d); d.load -= 36 * size(d); },
                "eighty cells in all: four times as far, a caravan's year without a stop for fuel");
        add(AUTOPILOT, "driver", 4, "Microelectronics", CS, 75, 60, Map.of("Electronics|4", 10, "Machinery|4", 2), MOTOR, d -> d.pilot = 0,
                "it drives itself, as well as three quarters of its programmer's Computer Science: nobody has to sit at its wheel, and it comes when it is called");
        add("Trailer", "hitch", 2, "", "Crafting", 35, 24, Map.of("Wood|2", 60, "Metal|2", 60), MOTOR.and(d -> d.load < 1000), d -> { d.load += 400; speed(d, 0.85, 0.75); d.pace *= 0.85; d.per100 *= 1.2; },
                "400 kg more, slower and thirstier");
        add("Big silencer", "exhaust", 2, "", "Engineering", 30, 5, Map.of("Metal|2", 10), BURNS.and(d -> d.loud >= 15), d -> d.loud -= 8, "it is heard less far");
    }

    // ------------------------------------------------------------------ what a vehicle is with them
    /** Its kind's ride with its reworks on it (its own copy, made anew when they change). */
    static Drive drive(Building b) {
        Drive base = b.kind().vehicle;
        if (b.reworks.isEmpty()) return base;
        String key = String.join("|", b.reworks);
        if (b.reworked == null || !key.equals(b.reworkedAs)) {
            Drive d = base.copy();
            for (Rework r : ALL.values()) if (b.reworks.contains(r.name) && r.fits.test(d)) r.to.accept(d);   // always in this order: the fuel, the plates, the rest
            b.reworked = d;
            b.reworkedAs = key;
        }
        return b.reworked;
    }

    /** Its rework in this place, or null. */
    static Rework in(Building b, String slot) { for (String n : b.reworks) { Rework r = ALL.get(n); if (r != null && r.slot.equals(slot)) return r; } return null; }

    /** The parts it takes on this vehicle. */
    static Map<String, Integer> parts(Rework r, Building b) {
        Map<String, Integer> m = new LinkedHashMap<>();
        double k = size(b.kind().vehicle);
        r.parts.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> m.put(e.getKey(), (int) Math.round(e.getValue() * (r.slot.equals("gun") ? 1 : k))));
        return m;
    }

    static double hours(Rework r, Building b) { return r.hours * (r.slot.equals("gun") ? 1 : size(b.kind().vehicle)); }

    static String partsText(Map<String, Integer> parts) {
        StringJoiner j = new StringJoiner(" + ");
        parts.forEach((k, n) -> j.add(n + " " + k.substring(0, k.indexOf('|')) + " " + Rules.roman(Integer.parseInt(k.substring(k.indexOf('|') + 1)))));
        return j.toString();
    }

    /** The vehicle as it would be with it: its kind's drive, its other reworks, this one in its place. */
    static Drive with(Building b, Rework r) {
        Drive d = b.kind().vehicle.copy();
        for (Rework x : ALL.values()) if ((x == r || b.reworks.contains(x.name) && !x.slot.equals(r.slot)) && x.fits.test(d)) x.to.accept(d);
        return d;
    }

    /** Does it fit this vehicle as its other reworks have made it: a cell rack an electric one, a tank and a silencer an engine's. */
    static boolean fits(Building b, Rework r) {
        Drive d = b.kind().vehicle.copy();
        for (Rework x : ALL.values()) { if (x == r) return r.fits.test(d); if (b.reworks.contains(x.name) && !x.slot.equals(r.slot) && x.fits.test(d)) x.to.accept(d); }
        return false;
    }

    /** One it has that would not fit any more with this one on it, or null: it comes off first. */
    static Rework inTheWay(Building b, Rework r) {
        Drive d = b.kind().vehicle.copy();
        for (Rework x : ALL.values()) if (x == r || b.reworks.contains(x.name) && !x.slot.equals(r.slot)) { if (!x.fits.test(d)) return x == r ? null : x; x.to.accept(d); }
        return null;
    }

    /** The 222nd, 223rd: a motor's is *Tuning*; a cart's by its own craft, the autopilot by its programmer's. */
    static boolean tuned(Building b, Rework r) { return b.kind().vehicle.motor && !r.skill.equals(CS); }

    static String skillText(Building b, Rework r) { return tuned(b, r) ? Rules.TUNING.name() : r.skill; }

    /** Its program written anew after a better pilot: no parts, the garage's crew for its test drives. */
    static final double REWRITE_H = 8;

    static boolean rewrites(Building b, Rework r, double pilot) { return r.name.equals(AUTOPILOT) && b.reworks.contains(AUTOPILOT) && Vehicles.AUTO * pilot > b.auto + 0.5; }

    /** Why it cannot be done, or null; {@code pilot} the best who helps with an autopilot. */
    static String refused(Production p, Base base, Building b, Rework r, double skill, double pilot) {
        if (!fits(b, r)) return "it does not fit";
        boolean again = rewrites(b, r, pilot);
        if (b.reworks.contains(r.name) && !again) return "it has it";
        Rework first = inTheWay(b, r);
        if (first != null) return "take the " + first.name + " off first";
        if (with(b, r).load < 0) return "it could not carry the weight";
        if (!Vehicles.home(b)) return b.name + " is not at home";
        if (!b.rework.isEmpty()) return "the garage works on it already (" + b.rework + ")";
        int g = Vehicles.garage(p);
        if (g < r.garage) return "it takes a garage of Tier " + Rules.roman(r.garage);
        if (!r.card.isEmpty() && !Research.done(p, r.card)) return "it takes the research " + r.card;
        if (Math.round(skill) < r.need) return skillText(b, r) + " " + Math.round(skill) + " < " + r.need;
        if (again) return null;
        for (var e : parts(r, b).entrySet()) {
            String t = e.getKey().substring(0, e.getKey().indexOf('|'));
            int tier = Integer.parseInt(e.getKey().substring(e.getKey().indexOf('|') + 1)), have = base == null ? 0 : base.count(t, tier, 0);
            if (have < e.getValue()) return "the store has " + have + " of " + e.getValue() + " " + t + " " + Rules.roman(tier);
        }
        return null;
    }

    /** Ordered: its parts out of the store, the garage's crew at it from now on. */
    static String order(Production p, Base base, Building b, Rework r, double skill, double pilot) {
        String no = refused(p, base, b, r, skill, pilot);
        if (no != null) return "! " + no;
        boolean again = b.reworks.contains(r.name);
        if (!again) for (var e : parts(r, b).entrySet()) base.takeUnits(e.getKey().substring(0, e.getKey().indexOf('|')), Integer.parseInt(e.getKey().substring(e.getKey().indexOf('|') + 1)), 0, e.getValue());
        if (r.slot.equals("fuel")) cellsBack(b, base, 0);
        b.rework = r.name;
        b.reworkSkill = pilot;
        b.reworkLeft = again ? REWRITE_H : hours(r, b);
        p.save();
        return r.name + " for " + b.name + ": " + Txt.f(b.reworkLeft) + " hours of the garage's crew.";
    }

    /** An hour of the garage's crew: the vehicle at home it is to rework; false when there is none (the crew goes on to its job). */
    static boolean work(Production p, Building garage, double work, List<String> out) {
        for (Building b : Vehicles.all(p)) {
            if (b.rework.isEmpty() || !Vehicles.home(b)) continue;
            b.reworkLeft -= work * Vehicles.shop(garage.tier).pace();
            if (b.reworkLeft <= 1e-9) out.add(done(b));
            return true;
        }
        return false;
    }

    static String done(Building b) {
        Rework r = ALL.get(b.rework);
        b.rework = "";
        b.reworkLeft = 0;
        if (r == null) return b.name + " is as it was.";
        Rework was = in(b, r.slot);
        String fuel = Vehicles.drive(b).fuel + Vehicles.drive(b).fuel_tier;
        if (was != null) b.reworks.remove(was.name);
        b.reworks.add(r.name);
        if (r.name.equals(AUTOPILOT)) {
            b.auto = Vehicles.AUTO * b.reworkSkill;
            return b.name + ": " + (was == null ? "it drives itself now" : "its program is written anew") + ", as well as Pilot " + Math.round(b.auto) + ".";
        }
        Drive d = Vehicles.drive(b);
        b.fuel = (fuel.equals(d.fuel + d.fuel_tier) ? Math.min(b.fuel, d.tank) : 0) + (Vehicles.cells(d) ? parts(r, b).getOrDefault(CELL, 0) : 0);   // its new cells are live
        return b.name + ": " + r.name + " fitted" + (was == null ? "" : " in place of " + was.name) + ".";
    }

    /** Taken off at home: half of its parts back into the store. A mount only without its gun. */
    static String off(Production p, Base base, Building b, String name) {
        Rework r = ALL.get(name);
        if (r == null || !b.reworks.contains(name)) return "! it has none";
        if (!Vehicles.home(b)) return "! " + b.name + " is not at home";
        if (r.slot.equals("gun") && !b.gun.isEmpty()) return "! take the gun down first";
        double cells = Vehicles.cells(Vehicles.drive(b)) ? b.fuel : 0;
        if (r.slot.equals("fuel")) for (Rework x : ALL.values()) if (x != r && b.reworks.contains(x.name) && x.slot.equals("tank") && x.parts.containsKey(CELL)) return "! take the " + x.name + " off first";
        b.reworks.remove(name);
        if (name.equals(AUTOPILOT)) b.auto = 0;
        Drive left = Vehicles.drive(b);
        b.fuel = r.slot.equals("fuel") ? 0 : Math.min(b.fuel, Math.max(0, left.tank));
        if (cells - b.fuel >= 1) base.addUnits("Power", 4, 1, (int) Math.floor(cells - b.fuel + 1e-9), List.of());   // the live cells come back, the spent ones are spent
        for (var e : parts(r, b).entrySet())
            if (e.getValue() / 2 > 0 && !e.getKey().equals(CELL)) base.addUnits(e.getKey().substring(0, e.getKey().indexOf('|')), Integer.parseInt(e.getKey().substring(e.getKey().indexOf('|') + 1)), 1, e.getValue() / 2, List.of());
        p.save();
        return name + " taken off " + b.name + ": half its parts are back in the store.";
    }

    /** Its live cells over so many back into the store. */
    private static void cellsBack(Building b, Base base, double keep) {
        if (!Vehicles.cells(Vehicles.drive(b)) || b.fuel <= keep) return;
        int n = (int) Math.floor(b.fuel - keep + 1e-9);
        if (n > 0) base.addUnits("Power", 4, 1, n, List.of());
        b.fuel = keep;
    }

    // ------------------------------------------------------------------ the gun on it
    static boolean mounts(Building b) { return Vehicles.drive(b).guns > 0; }

    /** Its gun, or null. */
    static Battle.Weapon gun(Building b) { Production.Design d = b == null || b.gun.isEmpty() ? null : Items.made(b.gun); return d == null ? null : Battle.GEAR.get(d.name); }

    /** May this one go on a mount: a two-handed gun or launcher that fires rounds. */
    static boolean fit(Battle.Weapon w) { return w != null && w.twoHanded && (w.skill.equals("Guns") || w.skill.equals("Rockets")) && !w.ammoKind.isEmpty() && !w.ammoKind.equals("Power"); }

    /** The gun in his hand onto the mount, with the rounds of its calibre in his pack. */
    static String mount(FalloutakPlugin pl, Player p, Building b) {
        if (!mounts(b)) return "! " + b.name + " has no mount for a gun";
        if (!b.gun.isEmpty()) return "! " + gunText(b) + " is on it already";
        if (pl.battle.state(p) != null) return "! not in a fight";
        ItemStack it = p.getInventory().getItemInMainHand();
        String id = Items.id(it);
        Production.Design d = Items.made(id);
        Battle.Weapon w = d == null ? null : Battle.GEAR.get(d.name);
        if (!fit(w)) return "! hold a two-handed gun or a launcher that fires rounds";
        b.gun = id;
        b.gunCond = Items.madeCondition(it);
        p.getInventory().setItemInMainHand(null);
        String said = loadUp(p, b, w);
        pl.production.save();
        return "The " + w.name + " is on " + b.name + "'s mount. " + said;
    }

    /** His rounds of its calibre into its box: one load at a time (the one he has most of, or the one already in it). */
    static String loadUp(Player p, Building b, Battle.Weapon w) {
        String best = b.gunRounds > 0 ? b.gunAmmo : "";
        int most = 0;
        Map<String, Integer> have = new LinkedHashMap<>();
        for (ItemStack it : p.getInventory().getContents()) {
            Production.Design d = Items.made(Items.id(it));
            if (d != null && Battle.ROUNDS.contains(d.category) && (d.key().equals(w.ammoKind) || d.key().startsWith(w.ammoKind + "|"))) have.merge(Items.id(it), it.getAmount(), Integer::sum);
        }
        for (var e : have.entrySet()) if (b.gunRounds <= 0 && e.getValue() > most || e.getKey().equals(best)) { best = e.getKey(); most = e.getValue(); }
        int n = have.getOrDefault(best, 0);
        if (n <= 0) return "No rounds of its calibre in your pack: it holds " + b.gunRounds + ".";
        for (int k = 0; k < n; k++) Items.take(p, best);
        b.gunAmmo = best;
        b.gunRounds += n;
        return n + " rounds into its box: " + b.gunRounds + ".";
    }

    /** The gun and its rounds back into his pack. */
    static String dismount(FalloutakPlugin pl, Player p, Building b) {
        Battle.Weapon w = gun(b);
        if (w == null) return "! no gun on it";
        if (pl.battle.state(p) != null) return "! not in a fight";
        List<ItemStack> l = new ArrayList<>(List.of(Items.atCondition(Items.make(b.gun, 1), b.gunCond)));
        if (b.gunRounds > 0 && !b.gunAmmo.isEmpty()) l.addAll(Arena.stacks(b.gunAmmo, b.gunRounds));
        Loot.give(p, l);
        b.gun = b.gunAmmo = "";
        b.gunRounds = 0;
        pl.production.save();
        return "You take the " + w.name + " and its rounds down.";
    }

    /** What the mounted guns add to a crew or a caravan fallen on ({@link Crews#harm}): each, with a belt in its box, one of its people behind it, over what he does with his
     *  own weapon; the vehicle's body before him half as much again. */
    static double harm(Character sb, List<Building> vs) {
        double h = 0;
        if (sb != null) for (Building b : vs) {
            Battle.Weapon w = gun(b);
            if (w == null || b.condition <= 0 || b.gunRounds < BELT) continue;
            Battle.Target t = Npcs.target(sb.name, sb, Npcs.Side.PARTY);
            double bare = Crews.harm(sb, null);
            t.melee = false;
            t.gun = w;
            h += Math.max(0, Rules.killXp(t.hpMax * 1.5, Battle.yardstickHit(t), Battle.perTurn(t)) / Rules.KILL_XP - bare);
        }
        return h;
    }
    /** A belt worth the name, in rounds. */
    static final int BELT = 20;

    static String gunText(Building b) { Battle.Weapon w = gun(b); return w == null ? "" : "a " + w.name + " (" + Math.round(b.gunCond) + " %, " + b.gunRounds + " rounds)"; }

    /** What it carries of all this, for its line; "" nothing. */
    static String text(Building b) {
        StringJoiner j = new StringJoiner(", ");
        for (String n : b.reworks) j.add(n);
        String s = j.toString();
        if (!b.gun.isEmpty()) s += (s.isEmpty() ? "" : "; ") + "on the mount " + gunText(b);
        if (!b.rework.isEmpty()) s += (s.isEmpty() ? "" : "; ") + "in the garage: " + b.rework + ", " + Txt.f(Math.max(0.1, b.reworkLeft)) + " h left";
        return s;
    }

    /** What changes: the numbers that differ, before and after. */
    static String change(Drive a, Drive z) {
        StringJoiner j = new StringJoiner(", ");
        num(j, "road", a.road, z.road, " km"); num(j, "open", a.open, z.open, " km"); num(j, "forest", a.rough, z.rough, " km"); num(j, "load", a.load, z.load, " kg");
        num(j, "body", a.hp, z.hp, " HP"); num(j, "off each hit", a.dt, z.dt, ""); num(j, "cover", a.cover, z.cover, " %"); num(j, "ram", a.ram, z.ram, "");
        num(j, "blocks an AP", a.pace, z.pace, ""); num(j, "tank", a.tank, z.tank, ""); if (z.pilot > 0) num(j, "driver", a.pilot, z.pilot, ""); else if (a.pilot > 0) j.add("no driver needed"); num(j, "heard", a.loud, z.loud, "");
        if (!a.fuel.equals(z.fuel) || a.fuel_tier != z.fuel_tier || Math.abs(a.per100 - z.per100) > 0.01)
            j.add(Txt.f(Math.round(a.per100 * 10) / 10.0) + " " + Vehicles.fuelName(a) + " → " + Txt.f(Math.round(z.per100 * 100) / 100.0) + " " + Vehicles.fuelName(z) + " a 100 km");
        return j.toString();
    }

    private static void num(StringJoiner j, String what, double a, double z, String unit) { if (Math.abs(a - z) > 0.05) j.add(what + " " + Txt.f(Math.round(a * 10) / 10.0) + " → " + Txt.f(Math.round(z * 10) / 10.0) + unit); }

    // ------------------------------------------------------------------ the page
    /** What a rework is checked by: a motor's by the best tuner among you and the garage's crew (one person's *Tuning*, as every combined skill), another by its skill's best. */
    static double skill(FalloutakPlugin pl, Player p, Building b, Rework r) {
        java.util.function.ToDoubleFunction<Character> of = tuned(b, r) ? c -> Rules.tuning(c.skill("Engineering"), c.skill("Pilot")) : c -> c.skill(r.skill);
        double s = of.applyAsDouble(pl.character(p));
        List<String> ids = new ArrayList<>();
        for (Building g : pl.production.buildings) if (Vehicles.GARAGE.equals(g.kind) && g.condition > 0) ids.addAll(g.crew);
        if (!ids.isEmpty()) for (Production.Worker w : pl.workforce().all()) if (ids.contains(w.id()) && w.sheet() != null) s = Math.max(s, of.applyAsDouble(w.sheet()) * w.share());
        return s;
    }

    record Hand(String name, double skill) { }

    /** Whose driving an autopilot is written after (the 223rd: *"author's or any cooperating pilot"*): the best Pilot of you, your party here and everybody of ours at home. */
    static Hand pilot(FalloutakPlugin pl, Player p) {
        Hand h = new Hand("yours", pl.character(p).skill("Pilot"));
        for (Player q : Travel.party(p)) if (q != p && !pl.character(q).dead && pl.character(q).skill("Pilot") > h.skill) h = new Hand(pl.character(q).name.isBlank() ? q.getName() : pl.character(q).name, pl.character(q).skill("Pilot"));
        for (Production.Worker w : pl.workforce().all()) if (w.skill("Pilot") > h.skill) h = new Hand(w.label(), w.skill("Pilot"));
        return h;
    }

    static void page(FalloutakPlugin pl, Player p, String id) {
        Production pr = pl.production;
        Building b = pr.building(id);
        if (!Vehicles.is(b)) { Vehicles.page(p); return; }
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> bs = new ArrayList<>();
        lines.add(line(Vehicles.text(b), NamedTextColor.WHITE));
        lines.add(line("One rework in each place (fuel, plate, gun, bumper, wheels, tank, driver, hitch, exhaust); the garage's crew does it. A motor's takes Tuning (" + Rules.TUNING.formula() + "), the best tuner's of you and the crew; an autopilot Computer Science.", NamedTextColor.GRAY));
        Hand hand = pilot(pl, p);
        if (Vehicles.drive(b).motor) lines.add(line("An autopilot is written after the best pilot who helps, now " + (hand.name.equals("yours") ? "you" : hand.name) + ", Pilot " + Math.round(hand.skill) + ": it drives as " + Math.round(Vehicles.AUTO * hand.skill) + ".", NamedTextColor.GRAY));
        Drive now = Vehicles.drive(b);
        for (Rework r : ALL.values()) {
            double sk = skill(pl, p, b, r);
            if (!fits(b, r) || b.reworks.contains(r.name) && !rewrites(b, r, hand.skill)) continue;
            String no = refused(pr, pl.base, b, r, sk, hand.skill);
            Rework was = in(b, r.slot);
            lines.add(line(r.name + " (" + r.slot + (was == null ? "" : ", in place of " + was.name) + "): " + r.does + ". " + change(now, with(b, r)) + ". " + partsText(parts(r, b)) + ", " + Txt.f(hours(r, b)) + " h, "
                    + skillText(b, r) + " " + r.need + (no == null ? "" : ": " + no), no == null ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY));
            if (no == null) bs.add(btn(r.name, r.does, x -> { say(x, order(pr, pl.base, b, r, skill(pl, x, b, r), pilot(pl, x).skill)); page(pl, x, id); }));
        }
        for (String n : new ArrayList<>(b.reworks)) bs.add(btn("Take off: " + n, "half its parts back", x -> { say(x, off(pr, pl.base, b, n)); page(pl, x, id); }));
        Menus.menu(p, "Rework " + b.name, lines, bs, x -> Works.building(x, id));
    }

    /** On the vehicle's own page. */
    static void buttons(Player p, Building b, List<Ui.Btn> bs) {
        if (!Vehicles.is(b)) return;
        if (Vehicles.auto(b) > 0 && b.parked != null && b.with.isEmpty()) bs.add(btn("Send it home", "it drives there itself by the clear roads", x -> { say(x, Vehicles.send(pl.production, pl.base, b, null)); pl.production.save(); Works.building(x, b.id); }));
        bs.add(btn("Rework it", "another fuel, plates, a gun's mount, off-road wheels ... in the garage", x -> page(pl, x, b.id)));
        if (!mounts(b)) return;
        if (b.gun.isEmpty()) bs.add(btn("Mount the gun in your hand", "a two-handed gun or a launcher, with the rounds of its calibre you carry", x -> { say(x, mount(pl, x, b)); Works.building(x, b.id); }));
        else {
            bs.add(btn("Load the mounted gun", gunText(b) + ": the rounds of its calibre you carry into its box", x -> { say(x, loadUp(x, b, gun(b))); pl.production.save(); Works.building(x, b.id); }));
            bs.add(btn("Take the gun down", gunText(b), x -> { say(x, dismount(pl, x, b)); Works.building(x, b.id); }));
        }
    }
}
