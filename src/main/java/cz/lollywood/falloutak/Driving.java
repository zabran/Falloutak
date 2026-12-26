package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Drive;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * THE DRIVER'S HAND AND THE CHASE (TODO 82, Lore `09f` §1; the 201st, Marek 12-24: *"how does pilot affects the actually vehical+driving? It should have a big
 * effects if it is a skill."* · on a chase: *"I think the movement could be just done in battle map."*).
 * <ul>
 * <li><b>The hand</b>: the vehicle's need ({@link Drive#pilot}) only lets him drive it; over it everything goes by his skill (Pilot at a machine;
 * on a beast half Pilot, half Biology, the 204th, {@link Vehicles#hand}): its blocks an AP ({@link #hand}), how hard it is to hit at speed ({@link #dodge}, GURPS has a vehicle dodge by half the driver's skill [memory]), how steadily
 * those aboard shoot on the move ({@link #steady}), how much of any harm its body takes ({@link #takes}) and what it does to whom it runs down ({@link #force}), both on to a skill of {@value #MASTER} (the 203rd), whether a hard hit throws it into a skid ({@link #holds}), whether another can run it down
 * ({@link #swerve}); on the map its pace, most of all off the road ({@link #pace}; Fallout Tactics' Pilot is its speed [X]), its fuel ({@link #thrift}:
 * trained drivers save 5-13 % [X: EPA, eco-driving studies]), and a caravan's way past a roadblock ({@link #roadblock}).</li>
 * <li><b>The chase</b> is the battle map: the others' vehicle has a driver of its own ({@link Battle.Target#pilot}) and moves in its turn ({@link #turn}): beaten or unarmed it runs
 * for the edge, the raiders' runs people down and shoots driving by, an army's truck stands off and comes after whoever drives away.</li>
 * <li><b>The edge</b>: whom a vehicle no slower still follows within {@value #CATCH} blocks, either side ({@link #held}, {@link #cutOff}), the land goes on for ({@link Chase}).</li>
 * </ul>
 * [the numbers mine, EXAMPLE]
 */
final class Driving {
    private Driving() {}

    /** Blocks an AP against its kind's: 0.6 at no skill, as it is at 50, 1.4 at 100, 1.8 at 150 and over; a beast has legs of its own, 1.2 at most. */
    static final double SLOW = 0.6, PER = 0.8, MOST = 150, BEAST_MOST = 1.2, MASTER = 300, SPARED = 0.05;
    /** The map's pace: so much faster at 100 on a road, off it; the fuel a driver of 100 saves. */
    static final double ROAD = 0.5, ROUGH = 1.0, THRIFT = 0.2;
    static final int DODGE_LEAST = 5, DODGE_MOST = 45, CATCH = 30, SKID_AP = 4, NEAR = 24, SWING = 2;
    /** A hit of this share of its body shakes the wheel out of a weak hand. */
    static final double JOLT = 0.1;

    static double hand(double skill, boolean motor) { double h = SLOW + PER * Math.min(MOST, Math.max(0, skill)) / 100; return motor ? h : Math.min(BEAST_MOST, h); }

    /** The % off a shot at whoever rides at speed: a third of the driver's skill. */
    static int dodge(double skill) { return -(int) Math.max(DODGE_LEAST, Math.min(DODGE_MOST, Math.round(skill / 3))); }

    /** What is left of the penalty for shooting on the move behind this driver: as on foot at 50, half at 100, none from 150. */
    static double steady(double skill) { return Math.max(0, Math.min(1.5, 1.5 - skill / 100)); }

    /** Does he hold it after a hit that took so much of its body: its need and a point for each % (a check, no roll). */
    static boolean holds(double skill, Drive d, int lost, int max) { return skill >= d.pilot + 100.0 * lost / Math.max(1, max); }

    /** What a moving one's driver takes off the chance to run it down. */
    static int swerve(double skill) { return (int) Math.round(Math.max(0, skill) / 3); }

    /** What he does to whom he runs down, against the vehicle's own {@link Drive#ram} (the 202nd): 0.6 at no skill, 1 at 50, 1.4 at 100, 3 at {@value #MASTER}. */
    static double force(double skill) { return SLOW + PER * Math.min(MASTER, Math.max(0, skill)) / 100; }

    /** The share of all harm that its body takes under him, standing too (the 203rd, Marek 12-24: *"lets simplify it to all damge it takes. also the change should go up to 300."*): as many times less as he does more
     *  up to {@value #MOST}, from there straight down to {@value #SPARED} at {@value #MASTER} (the 204th: *"x0.05 damage taken at 300"*). */
    static double takes(double skill) {
        double over = Math.min(MASTER, skill) - MOST, at = 1 / force(Math.min(MOST, skill));
        return over <= 0 ? at : at + (SPARED - at) * over / (MASTER - MOST);
    }

    /** What is left of a hit on one of their vehicles, by its driver. */
    static int taken(Battle.Target t, int dmg) { return dmg <= 0 || !drives(t) ? dmg : (int) Math.round(dmg * takes(t.pilot)); }

    static double pace(String terrain, double skill) { return 1 + (terrain.equals("road") ? ROAD : ROUGH) * Math.min(100, Math.max(0, skill)) / 100; }

    static double thrift(double skill) { return 1 - THRIFT * Math.min(100, Math.max(0, skill)) / 100; }

    /** The chance that people across the road stop a caravan's motor: a quarter at 50, one in twenty from 90. */
    static double roadblock(double skill) { return 2 * Vehicles.ROADBLOCK * (1 - Math.min(90, Math.max(0, skill)) / 100); }

    /** The words for a vehicle's page: what this hand does with it. */
    static String text(Drive d, double skill) {
        return (d.motor ? "+" + Math.round(100 * (pace("road", skill) - 1)) + " % faster on a road, +" + Math.round(100 * (pace("field", skill) - 1)) + " % off it, −" + Math.round(100 * (1 - thrift(skill))) + " % fuel; " : "")
                + (d.pace > 0 ? "in a fight " + fight(d, skill) : "");
    }

    static String fight(Drive d, double skill) {
        return Txt.f(Math.round(10 * d.pace * hand(skill, d.motor)) / 10.0) + " blocks an AP, " + dodge(skill) + " % to be hit after " + Wheels.FAST + " blocks, its body takes " + Math.round(100 * takes(skill)) + " % of every hit"
                + (d.ram > 0 ? ", running down does " + Math.round(100 * force(skill)) + " %" : "") + ", shots on the move at " + Math.round(100 * steady(skill)) + " % of their penalty";
    }

    // ------------------------------------------------------------------ the others at the wheel
    /** Their driver's Pilot by who they are. */
    static int pilot(String key) { String fa = Arena.faction(key); return key.equals("traders") ? 45 : key.startsWith("raiders:") ? 50 : "league".equals(fa) ? 40 : 60; }

    static boolean drives(Battle.Target t) { return t != null && t.prize != null && !t.dead && !t.stopped && !t.escaped && t.pilot > 0; }

    /** At speed since its last turn. */
    static boolean fast(Battle.Target t, int round) { return drives(t) && t.run >= Wheels.FAST && t.ranRound >= round - 1; }

    /** The blocks it makes on so many AP. */
    static int blocks(Battle.Target t, int ap) { Drive d = Vehicles.drive(t.prize); return (int) Math.floor(ap * d.pace * hand(t.pilot, d.motor) * Production.efficiency(t.prize) + 1e-9); }

    /** Who follows him too close to get away over the edge, or null: their vehicle within {@value #CATCH} blocks that makes no fewer blocks a turn than his. */
    static String held(Battle b, Player p, Battle.State s) {
        Battle.Target t = follower(b, p, s);
        return t == null ? null : t.name + " stays on your tail (" + blocks(t, Rules.ap(t.a)) + " blocks a turn, you " + mine(b, p, s) + ")";
    }

    /** That vehicle, or null. */
    static Battle.Target follower(Battle b, Player p, Battle.State s) {
        if (s == null || s.seat == null || s.fight == null) return null;
        Entity me = b.pl.getServer().getEntity(s.seat.on);
        if (me == null) return null;
        int mine = mine(b, p, s);
        for (var en : s.fight.targets.entrySet()) {
            Battle.Target t = en.getValue();
            if (!drives(t) || t.flees || t.talking || Battle.neutral(s.fight, t)) continue;
            Entity e = b.pl.getServer().getEntity(en.getKey());
            if (e == null || !e.getWorld().equals(me.getWorld()) || e.getLocation().distance(me.getLocation()) > Feats.lostAt(b.pl.character(p))) continue;
            if (blocks(t, Rules.ap(t.a)) >= mine) return t;
        }
        return null;
    }

    /** His vehicle's blocks in a full turn. */
    static int mine(Battle b, Player p, Battle.State s) { return (int) Math.floor(b.pl.character(p).apMax() / b.wheels.perBlock(s) + 1e-9); }

    /** The party's driver who keeps it from getting away, or null. */
    static Player cutOff(Battle b, Battle.Fight f, Location at, Battle.Target t) {
        int theirs = blocks(t, Rules.ap(t.a));
        for (Player q : b.players(f)) {
            Battle.State qs = b.state(q);
            if (qs == null || qs.seat == null || !qs.seat.drives || !q.getWorld().equals(at.getWorld()) || q.getLocation().distance(at) > CATCH) continue;
            if (mine(b, q, qs) >= theirs) return q;
        }
        return null;
    }

    /** Is anybody of the party at a wheel: then those who drive off are a chase. */
    static boolean chased(Battle b, Battle.Fight f) { for (Player q : b.players(f)) { Battle.State s = b.state(q); if (s != null && s.seat != null && s.seat.drives) return true; } return false; }

    /**
     * Their vehicle's turn: it runs for the edge (nobody left behind its gun, no gun, two thirds of its body gone, its people away); the raiders' runs down whoever is on
     * foot within its way, every other round; it comes after those it has no shot at; the raiders' drives by, an army's stands and fires. Its gunner fires from
     * where it stopped. The way as everybody's here: open ground, a block up or down.
     */
    static void turn(Raiders r, Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, UUID u) {
        Battle b = r.b;
        Battle.Fight f = s.fight;
        Deque<Runnable> q = s.pending;
        Location at = le.getLocation();
        World w = at.getWorld();
        Path.P start = new Path.P(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        Drive d = Vehicles.drive(t.prize);
        boolean gun = !t.melee && t.gun != null && t.ammo + t.reserve > 0 && t.gunWorks(), run = t.flees || !gun || 3 * t.hp < t.hpMax;
        int can = blocks(t, t.ap);
        Set<Path.P> taken = r.taken(s, u, p);
        Path.World world = new Path.World() {
            public boolean canStand(int x, int y, int z) {
                Block g = w.getBlockAt(x, y, z);
                return g.isPassable() && g.getRelative(0, 1, 0).isPassable() && g.getRelative(0, -1, 0).getType().isSolid() && !taken.contains(new Path.P(x, y, z));
            }
            public boolean free(int x, int y, int z) { return w.getBlockAt(x, y, z).isPassable(); }
        };
        double eye = le.getEyeHeight();
        int range = gun ? t.gun.range : 0;
        if (run) {
            if (!t.flees) { t.flees = true; q.add(() -> r.say(p, t.name + (gun ? ", half shot to pieces," : "") + " turns away and drives for the edge of the map.")); }
            if (t.field == null) { q.add(() -> { t.escaped = true; r.say(p, t.name + " drives off."); b.wheels.gone(u); b.checkOver(p, s, c); }); return; }
            double now = r.nearest(s, p, at);
            List<Path.P> way = Path.find(world, start, (x, y, z) -> Raiders.edge(t, x, z) && r.nearest(s, p, new Location(w, x + 0.5, y, z + 0.5)) > now * 0.6, 3 * Arena.SIZE);
            if (way == null) way = Path.find(world, start, (x, y, z) -> Raiders.edge(t, x, z), 3 * Arena.SIZE);
            if (way == null) { q.add(() -> r.say(p, t.name + " finds no way out.")); return; }
            int n = roll(r, q, le, t, u, way, can, f.round);
            q.add(() -> {
                Location l = le.getLocation();
                if (!Raiders.edge(t, l.getBlockX(), l.getBlockZ())) { r.say(p, t.name + " drives " + n + " blocks for the edge."); return; }
                Player by = cutOff(b, f, l, t);
                if (by != null) {   // the 202nd: the land goes on; at its very end the better hand wins
                    if (Chase.on(b, f, l)) { b.tell(f, t.name + " drives on with " + by.getName() + " on its tail: THE CHASE GOES ON, the land with it.", NamedTextColor.YELLOW); return; }
                    if (b.wheels.driver(f, b.state(by).seat.on) >= t.pilot) { r.say(p, t.name + " reaches the end of the map, but " + by.getName() + " is the better driver and cuts it off."); return; }
                }
                t.escaped = true;
                r.say(p, t.name + " GETS AWAY over the edge of the map.");
                b.wheels.gone(u);
                b.checkOver(p, s, c);
            });
            return;
        }
        int moved = 0;
        Player foot = t.reckless && d.ram > 0 && f.round - t.ramRound >= SWING ? victim(b, f, at) : null;
        List<Path.P> way = foot == null ? null : Path.find(world, start, (x, y, z) -> near(foot, x, y, z), can);
        if (way != null && way.size() >= Wheels.RUN_UP) {
            t.ramRound = f.round;
            moved = roll(r, q, le, t, u, way, can, f.round);
            final int n = moved;
            q.add(() -> { b.tell(f, ram(b, f, le, t, u, foot, n), NamedTextColor.RED); });
        } else {
            boolean shot = Raiders.canShoot(w, start, eye, p, range) && at.distance(p.getLocation()) <= NEAR * 1.5;
            if (!shot || t.reckless || t.hp < t.hpSeen) {   // after them; or past them, never twice from one place
                way = Path.find(world, start, (x, y, z) -> {
                    double k = Math.hypot(x + 0.5 - p.getLocation().getX(), z + 0.5 - p.getLocation().getZ());
                    return k >= 6 && k <= NEAR && (!shot || Math.abs(x - start.x()) + Math.abs(z - start.z()) >= Wheels.FAST) && Raiders.canShoot(w, new Path.P(x, y, z), eye, p, range);
                }, Math.max(can, 2 * Arena.SIZE));
                if (way != null && !way.isEmpty()) {
                    moved = roll(r, q, le, t, u, way, can, f.round);
                    final int n = moved;
                    q.add(() -> r.say(p, t.name + (shot ? " drives by, " : " comes after you, ") + n + " blocks."));
                }
            }
        }
        t.hpSeen = t.hp;
        t.moved = moved > 0;
        t.moveHit = -(int) Math.round(10 * steady(t.pilot));
        Raiders.Ready rd = r.ready(le, t, u, q, m -> r.say(p, m));
        if (rd == Raiders.Ready.KNIFE || rd == Raiders.Ready.NONE) return;
        q.add(() -> {
            Location l = le.getLocation();
            if (!t.dead && b.inBattle(p) && t.ammo > 0 && t.ap >= Raiders.shotAp(t) && Raiders.canShoot(w, new Path.P(l.getBlockX(), l.getBlockY(), l.getBlockZ()), eye, p, range)) r.volley(p, s, c, le, t, 0);
        });
    }

    private static boolean near(Player v, int x, int y, int z) {
        Location l = v.getLocation();
        return Math.abs(l.getBlockX() - x) + Math.abs(l.getBlockZ() - z) <= 1 && Math.abs(l.getBlockY() - y) <= 1;
    }

    /** The nearest of the party on foot. */
    private static Player victim(Battle b, Battle.Fight f, Location at) {
        Player best = null;
        for (Player q : b.players(f)) {
            Battle.State s = b.state(q);
            if (s == null || s.seat != null || b.pl.character(q).dead || !q.getWorld().equals(at.getWorld())) continue;
            if (best == null || q.getLocation().distanceSquared(at) < best.getLocation().distanceSquared(at)) best = q;
        }
        return best;
    }

    /** Queues its way, two blocks a step; how far it goes. */
    private static int roll(Raiders r, Deque<Runnable> q, LivingEntity le, Battle.Target t, UUID u, List<Path.P> way, int can, int round) {
        int n = Math.min(can, way.size());
        q.add(() -> { t.run = n; t.ranRound = round; });
        for (int i = 1; i <= n; i++) if (i % 2 == 0 || i == n) { Path.P to = way.get(i - 1); q.add(() -> { if (!t.dead) r.b.wheels.roll(u, le, to); }); }
        return n;
    }

    /** It runs him down: its driver's Pilot against his AC, its body by the run-up; he lies on the ground, it takes a quarter back. */
    static String ram(Battle b, Battle.Fight f, LivingEntity le, Battle.Target t, UUID u, Player v, int run) {
        Battle.State vs = b.state(v);
        if (t.dead || vs == null || vs.seat != null || !b.inBattle(v) || !near(v, le.getLocation().getBlockX(), le.getLocation().getBlockY(), le.getLocation().getBlockZ())) return t.name + " drives past.";
        Character vc = b.pl.character(v);
        Drive d = Vehicles.drive(t.prize);
        int chance = Wheels.ramChance(t.pilot, Rules.ac(vc.attrs(false)) + vc.armourAc()), roll = b.d100.getAsInt();
        StringBuilder log = new StringBuilder(t.name).append(" drives at ").append(v.getName()).append(" (").append(chance).append(" %, rolled ").append(roll).append("): ");
        if (roll > chance || Feats.proc(vc, Feats.EVADE)) return log.append(v.getName()).append(" jumps aside.").toString();
        int dmg = Math.max(0, Wheels.ramDamage(d, run, t.pilot, b.rnd) - vc.dtAt(Rules.Part.TORSO, "Normal"));
        log.append("RUN DOWN, ").append(dmg).append(" HP.");
        b.hitPlayer(v, vs, vc, le.getLocation(), dmg, Combat.critEffects(Rules.Part.TORSO, 0, vc.attrs(false)), false, 0, log, "dirty");
        if (!vc.dead && b.inBattle(v)) { b.prone(v, vs); log.append(" On the ground."); }
        t.hp = Math.max(1, t.hp - taken(t, Math.max(0, (int) Math.round(dmg * Wheels.RECOIL * (d.rammed > 0 ? d.rammed : 1)) - t.dt)));
        b.label(le, t);
        return log.toString();
    }

    /** A hard hit on their moving vehicle: does its driver hold it; "" or the words. */
    static String struck(Battle.Target t, int lost, int round) {
        if (!fast(t, round) || lost < JOLT * t.hpMax || holds(t.pilot, Vehicles.drive(t.prize), lost, t.hpMax)) return "";
        t.run = 0;
        t.apLoss += SKID_AP;
        return " Its driver loses it: IT SKIDS (" + SKID_AP + " AP less next turn).";
    }
}
