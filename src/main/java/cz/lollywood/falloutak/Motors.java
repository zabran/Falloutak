package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import cz.lollywood.falloutak.Production.Drive;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * THE OTHERS' VEHICLES (TODO 82, Lore `09f` §1; the 200th, Marek 12-23: *"For raiders, vehicals should be very rare - so not much of that. Faction needs to have
 * resources for that, be able to fix them and fuel to run them. And they will mostly used to transfer good."*).
 * <ul>
 * <li><b>Who has one</b> ({@link #share}): traders most of all, their truck full of goods; an army with a state behind it now and then; a raiders' camp only when it is
 * big enough to keep a workshop and a still ({@value #SEAT} fighters), one meeting in a hundred; small bands, villages' patrols and the Union's machines never. While
 * the old diesel still burned (its first {@value #OLD_FUEL} years) twice as often.</li>
 * <li><b>Met</b>: heard from far (seen in time far sooner, never sneaking); the traders' truck brings three times the goods.</li>
 * <li><b>In a fight</b> it is with them, its gun on the mount, its gunner behind it and a driver at its wheel ({@link Driving#turn}); a wreck fires no more; when none of
 * its people can fight on, its driver gives up, or drives off if they ran.</li>
 * <li><b>Won</b>: not a wreck, it is the party's, where it stands, as the fight left it.</li>
 * </ul>
 * [the numbers mine, EXAMPLE]
 */
final class Motors {
    private Motors() {}

    static final double TRADERS = 0.05, ARMY = 0.06, POOR = 0.01, RAIDERS = 0.01, OLD_FUEL = 2.5, GOODS = 3;
    static final int SEAT = 50, PEOPLE = 6, HEARD = 20;
    /** Its own draw (the meetings' keep theirs). */
    static Random dice = new Random();

    /** The share of a kind's meetings that come with a motor: {@code seat} = the fighters of its biggest base, {@code years} since day D. */
    static double share(String key, int count, double seat, double years) {
        double s = key.equals("traders") ? TRADERS : 0;
        Arena.Ops o = Arena.ops(key);
        String fa = Arena.faction(key);
        if (fa != null) s = fa.equals("union") || count < 3 ? 0 : fa.equals("league") ? POOR : ARMY;
        else if (key.startsWith("raiders:") && o != null) s = seat >= SEAT && count >= PEOPLE ? RAIDERS : 0;
        return s * (years < OLD_FUEL ? 2 : 1);
    }

    /** The biggest base's fighters of a kind on the map. */
    static double seat(WorldMap m, String key) { double n = 0; if (m != null) for (WorldMap.Src s : m.bases) if (key.equals(s.kind) && !s.cleared && !s.gone) n = Math.max(n, s.fighters); return n; }

    /** Which one a meeting comes with, "" none: the traders and the armies a truck, the raiders a car. */
    static String drawn(WorldMap.Encounter e, Random r) {
        if (e == null || e.type().equals("sight")) return "";
        String k = e.kind().key();
        if (r.nextDouble() >= share(k, e.count(), seat(Travel.map, k), Travel.years())) return "";
        return k.startsWith("raiders:") ? "Car" : "Truck";
    }

    /** What the meeting of this kind in the scene came with, "" none. */
    static String of(WorldMap.Kind k) { for (Travel.Met m : Travel.scene) if (m.e.kind() == k && !m.motor.isEmpty()) return m.motor; return ""; }

    static boolean armed(String key) { return !key.equals("traders"); }

    /** The vehicle itself: worn, plated and armed as they could, some rounds and fuel in it. */
    static Building make(String kind, boolean gun, Random r) {
        Building b = new Building();
        b.kind = kind;
        b.name = kind;
        b.tier = kind.equals("Truck") ? 3 : 2;
        b.condition = 40 + r.nextInt(45);
        if (gun) {
            b.reworks.addAll(kind.equals("Truck") ? List.of("Sheet metal", "Gun ring with a shield") : List.of("Sheet metal", "Gun mount"));
            Production.Design d = Production.DESIGNS.values().stream().filter(x -> x.name.equals(kind.equals("Truck") ? "7.62 machine gun" : "Workshop machine gun")).findFirst().orElse(null);
            if (d != null) { b.gun = Items.madeId(d); b.gunCond = 35 + r.nextInt(40); b.gunRounds = 60 + r.nextInt(120); b.gunAmmo = rounds(Reworks.gun(b)); }
        }
        b.fuel = Math.floor(Vehicles.drive(b).tank * (0.2 + 0.4 * r.nextDouble()));
        return b;
    }

    /** A load of the gun's calibre, the plainest. */
    static String rounds(Battle.Weapon w) {
        if (w == null) return "";
        return Production.DESIGNS.values().stream().filter(d -> Battle.ROUNDS.contains(d.category) && (d.key().equals(w.ammoKind) || d.key().startsWith(w.ammoKind + "|")))
                .min(java.util.Comparator.comparingInt((Production.Design d) -> d.tier * 10 + d.rarity)).map(Items::madeId).orElse("");
    }

    /** Its figure in the fight: its body's HP, its gunner's skill and senses; it stands. */
    static Battle.Target figure(Building b, Arena.Foe crew, String name) {
        Drive d = Vehicles.drive(b);
        Battle.Target t = new Battle.Target(name, Math.max(1, d.hp), 5, d.dt, 0, crew.a().clone(), crew.skill());
        t.machine = t.fixed = t.shooter = true;
        t.runAway = 0;
        t.hp = (int) Math.max(1, Math.round(t.hpMax * b.condition / 100));
        t.prize = b;
        t.foe = "";
        arm(t, b);
        if (Reworks.gun(b) == null) { t.shooter = false; t.ammo = t.reserve = 0; }
        t.xp = Battle.killXp(t);
        return t;
    }

    /** Its mounted gun into a figure's hands: a magazine in it, the rest in its box. */
    static void arm(Battle.Target t, Building b) {
        Battle.Weapon w = Reworks.gun(b);
        if (w == null) return;
        t.melee = false;
        t.gun = w;
        t.weaponName = w.name;
        t.gunHealth = Math.max(1, w.maxHealth * b.gunCond / 100);
        t.ammo = Math.min(w.magazine, b.gunRounds);
        t.reserve = b.gunRounds - t.ammo;
    }

    /** ... and back onto the mount as the fight left it. */
    static void disarm(Battle.Target t, Building b) {
        Battle.Weapon w = Reworks.gun(b);
        if (w == null || t.gun != w) return;
        b.gunRounds = Math.max(0, t.ammo + t.reserve);
        b.gunCond = Math.max(0, Math.min(100, 100 * t.gunHealth / w.maxHealth));
    }

    /** Before the fight's end is asked: a vehicle whose people are all out of it, gives up, or gets away with those who ran. */
    static void crewless(Battle b, Battle.Fight f) {
        for (Battle.Target t : f.targets.values()) {
            if (t.prize == null || t.dead || t.stopped || t.escaped || t.flees && Driving.chased(b, f)) continue;
            boolean able = false, ran = false, any = false;
            for (Battle.Target o : f.targets.values()) {
                if (o == t || o.group != t.group || o.prize != null) continue;
                any = true;
                ran |= o.escaped || o.flees && !o.dead;
                able |= !o.outOfIt() && !o.flees;
            }
            if (able || !any) continue;
            boolean chase = ran && Driving.chased(b, f);   // the 201st: somebody of the party at a wheel can still catch it
            if (chase) t.flees = true; else if (ran) t.escaped = true; else t.stopped = true;
            b.tell(f, t.name + (chase ? " picks up those who ran and drives for the edge of the map: after it!" : ran ? " drives off with those who ran." : ": none of them is left to drive it. Its engine dies."), NamedTextColor.YELLOW);
        }
    }

    /** After a won fight: theirs that stand are the party's, parked where the party is. */
    static List<String> won(Production p, Battle.Fight f, double[] here) {
        List<String> out = new ArrayList<>();
        for (Battle.Target t : f.targets.values()) {
            if (t.prize == null || t.dead || t.escaped || p == null) continue;
            Building b = p.build(t.prize.kind, t.prize.tier, Vehicles.freeName(p, t.prize.kind));
            disarm(t, t.prize);
            b.condition = Math.max(1, Math.min(t.prize.condition, 100.0 * Math.max(0, t.hp) / t.hpMax));
            b.reworks.addAll(t.prize.reworks);
            b.gun = t.prize.gun; b.gunCond = t.prize.gunCond; b.gunAmmo = t.prize.gunAmmo; b.gunRounds = t.prize.gunRounds;
            b.fuel = t.prize.fuel;
            b.parked = here == null ? null : here.clone();
            t.prize = null;
            t.escaped = true;   // nobody's body to search
            out.add("Their " + b.kind.toLowerCase(java.util.Locale.ROOT) + " is yours: " + b.name + ", " + Math.round(b.condition) + " %" + (b.reworks.isEmpty() ? "" : ", " + Reworks.text(b)) + ", " + Txt.f(b.fuel) + " fuel in the tank; it stands here");
        }
        return out;
    }

    /** The traders' truck: three times the goods, and as many kinds again. */
    static void load(Random r) {
        List<String> more = new ArrayList<>();
        for (Production.ItemType ty : Production.TYPES.values()) for (Production.Named n : ty.items) if (n.tier <= 3 && n.rarity <= 2) more.add(Items.storeId(ty.name, n.tier, n.rarity, n.name));
        java.util.Collections.shuffle(more, r);
        for (int k = 0; k < Math.min(6, more.size()); k++) Talks.wares.merge(more.get(k), 2 + r.nextInt(9), Integer::sum);
        Talks.wares.replaceAll((k, n) -> (int) Math.round(n * GOODS));
        Talks.stockWorth = 0;
        for (var w : Talks.wares.entrySet()) Talks.stockWorth += Talks.worth(w.getKey()) * w.getValue();
    }

    /** Their vehicle onto the battle map, behind the figure it came with. */
    static void deploy(FalloutakPlugin pl, Battle.Fight f, LivingEntity by, Battle.Target of, String kindKey, String motor, int count, Random r) {
        Building b = make(motor, armed(kindKey), r);
        Arena.Foe crew = Arena.foe(kindKey);
        Battle.Target t = figure(b, crew, count > 0 ? crew.name() + "s' " + motor.toLowerCase(java.util.Locale.ROOT) : motor);
        Location at = Wheels.room(by.getLocation(), 0, Vehicles.drive(b));
        LivingEntity e = pl.battle.wheels.spawn(at, Vehicles.drive(b), t.name, false);
        t.field = of.field;
        t.group = of.group;
        t.byParty = false;
        t.talking = of.talking;
        t.peaceable = of.peaceable;
        t.pilot = Driving.pilot(kindKey);   // the 201st: somebody at its wheel
        t.reckless = kindKey.startsWith("raiders:");
        t.hpSeen = t.hp;
        UUID id = e.getUniqueId();
        f.dummies.add(id);
        f.targets.put(id, t);
        pl.battle.label(e, t);
    }
}
