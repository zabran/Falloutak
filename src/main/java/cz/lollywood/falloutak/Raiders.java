package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * The raiders' turn (Fallouťák part 5, after Marek's round 2 of 11-14: *"please continue with both the TownBuilder and
 * Fallouťák"*, the next step in Fallout/NOW.md being NPC turns). After the player ends his turn every raider still able to act takes
 * his own, one after another in Sequence order (2 x PE, Fallout 2), shown step by step: knocked down he gets up (3 AP, Fallout 2's
 * `_combat_standup`), a dropped gun is picked up (2 AP), an empty one reloaded (2 AP); then, as Fallout 2's AI does at its
 * simplest, he shoots when he can (in range and a clear line) and otherwise walks toward a spot from which he can, keeping 5 AP for
 * the shot if the spot is near enough; after walking he steadies (1 AP) when he still has a shot left; AP he cannot use for a
 * shot crouches him (2 AP) [the crouch mine, Tactics-like]. His shots are the player's own rules (Combat), with the player's AC
 * (Agility + stance) and the light at the player; his gun's BURST by Fallout 2's spray when its to-hit is 50 % or more, his ROCKET
 * bursting where it lands (TODO 42, {@link #volley}). [EXAMPLE: the raider fires a 9mm pistol ({@link Battle#SIDEARM}) with skill 50, the
 * Battle tab's two shooters' value, so he can fire it fast; the tab gives him a chainsaw and no skill.]
 */
final class Raiders {
    final Battle b;
    Raiders(Battle b) { this.b = b; }

    /** TODO 77 (RULED 12-04 (2)): a guard goose's steel beak halves the DT of a light outfit (his class, 05b §2) against its blow [EXAMPLE]. */
    static int beakDt(Battle.Target t, Character c, int dt, String kind) {
        return t.pierceLight && kind.equals("Normal") && c.armourClass() == 0 ? dt / 2 : dt;
    }

    /**
     * TODO 77 (the Pirates' eagle-owl, `09d` §1: *"a stoop from above at the head (blinds or knocks down)"* [mine, EXAMPLE]): every hit
     * of its stoop lands on the head; a bare head's eyes are raked (blinded for the fight: −25 to hit), headgear takes the talons and
     * the blow throws him down (prone; Psycho and Stonewall keep him up as for any knockdown); lying already, not further.
     */
    static Combat.CritEffects stoop(Combat.CritEffects fx, boolean headgear, int stance) {
        boolean blind = !headgear, down = headgear && stance != 2;
        return new Combat.CritEffects(fx.bypass(), fx.knockedDown() || down, fx.knockedOut(), fx.crippledArm(), fx.crippledLeg(),
                fx.blinded() || blind, fx.losesTurn(), fx.dropsWeapon(), fx.dies(), fx.heart());
    }

    /** A small thing, the eagle-owl's to snatch [EXAMPLE]: a game item of the pack weighing at most this a unit. */
    static final double SNATCH_KG = 0.5;

    /**
     * TODO 77 (the eagle-owl: *"snatches a small thing from a pack"*): one unit of a small game item ({@link #SNATCH_KG}) from his
     * PACK (the inventory's rows above the hotbar: what he holds and his belt are in his hands), drawn among them; null if none. Not
     * what the fight itself counts from his gear (his Stimpaks and grenades on the belt, his rounds and cells in the guns, his
     * weapons: anything assembled), so that the gear he gets back after it stays right [mine].
     */
    static org.bukkit.inventory.ItemStack snatch(Player p, Random rnd) {
        org.bukkit.inventory.ItemStack[] inv = p.getInventory().getStorageContents();
        List<Integer> small = new ArrayList<>();
        for (int i = 9; i < inv.length; i++) {
            String id = Items.id(inv[i]);
            if (id == null || id.equals("gear:Stimpak") || Items.made(id) != null) continue;
            String[] th = Items.thing(id);
            if (th != null && th[0].equals("Power")) continue;
            double kg = Items.kg(id);
            if (kg > 0 && kg <= SNATCH_KG) small.add(i);
        }
        if (small.isEmpty()) return null;
        int i = small.get(rnd.nextInt(small.size()));
        org.bukkit.inventory.ItemStack one = inv[i].clone(), left = inv[i].clone();
        one.setAmount(1);
        left.setAmount(inv[i].getAmount() - 1);
        p.getInventory().setItem(i, left.getAmount() > 0 ? left : null);   // the storage's slot i is the inventory's slot i
        return one;
    }

    /** One shot's AP with his weapon (the pistol's 5, a crossbow's 6). */
    static int shotAp(Battle.Target t) { return t.gun.modes.get(0).ap(); }

    /** The sound of his shot: a bow's or a gun's. */
    static String shotSound(Battle.Target t) { return t.gun.skill.equals("Bows") ? "bow.shot" : "pistol.single"; }

    /** His hoard is spent (09d round 5): he fights on with his knife, as a melee fighter; a robot with its own melee (TODO 28). */
    static void drawKnife(Battle.Target t) {
        t.melee = true;
        if (t.machine) return;
        t.minDmg = Battle.KNIFE.minDmg;
        t.maxDmg = Battle.KNIFE.maxDmg;
        t.reach = 1;
        t.attackAp = Battle.KNIFE.modes.get(0).ap();
        t.attack = "knife";
    }

    /** Whose steps run now, and where he stood when they began. */
    private Battle.Target acting;
    private Location stood;

    /** Into the log: where the last one went in his turn (the 237th). */
    private void went(Battle.Fight f) {
        LivingEntity le = acting == null || stood == null ? null : Tape.body(f, acting);
        if (le != null && !Log.spot(stood).equals(Log.spot(le.getLocation()))) Log.write(acting.name, "goes " + Log.spot(stood) + " → " + Log.spot(le.getLocation()));
        stood = null;
    }

    /** The 237th: how this attack is made once more, by the GM's word: at whoever he is now. */
    private void again(Battle.Fight f, Battle.Target t, Battle.Target o, java.util.function.BiConsumer<LivingEntity, LivingEntity> how) {
        if (f == null) return;
        final Battle.Weapon hand = LeftHand.in(t);   // 300: with the weapon of that hand
        final int both = t.both;
        Tape.again(() -> {
            LivingEntity le = Tape.body(f, t), ol = o == null ? null : Tape.body(f, o);
            if (le != null && !le.isDead() && (o == null || ol != null && !ol.isDead())) LeftHand.as(t, hand, both, () -> how.accept(le, ol));
        });
    }

    /** Ticks between two steps of the enemy turn, so it can be followed. */
    static final long TICKS = 6;
    static final int SEARCH = 40;

    /**
     * Runs every enemy's turn in Sequence order (2 x PE, Fallout 2), each at the player he picks (09d round 2: the whole party on the
     * battle map): the nearest he can shoot from where he stands, else the nearest; then {@code done}. Stops early if no player is left
     * or the fight is over.
     */
    void run(Battle.Fight f, Runnable done) { run(f, null, true, done); }

    /** The same for a block of the round's order ({@code who} in its order; null = every figure by Sequence); {@code theirs}: the
     *  others' block (their groups weigh their chances first), else the party's thinking drones'. */
    void run(Battle.Fight f, List<UUID> who, boolean theirs, Runnable done) {
        Jammer.sweep(b, f);   // TODO 28, 91: the links at the enemies' turn
        if (theirs && weigh(f)) return;   // 05 §5 (TODO 13): every group gave up or backed off: the fight is over (as the loop does on f.over)
        List<UUID> order = new ArrayList<>(who != null ? who : f.dummies);
        if (who == null) order.sort(Comparator.comparingInt((UUID u) -> { Battle.Target t = f.targets.get(u); return t == null ? 0 : -2 * t.a[Rules.P]; }));
        Iterator<UUID> it = order.iterator();
        f.pending.clear();
        f.task = b.pl.getServer().getScheduler().runTaskTimer(b.pl, () -> {
            List<Player> ps = b.players(f);
            if (ps.isEmpty() || f.over) { if (f.task != null) f.task.cancel(); f.task = null; return; }
            if (f.pending.isEmpty()) {
                if (!it.hasNext()) went(f);
                if (!it.hasNext()) { if (f.task != null) f.task.cancel(); f.task = null; done.run(); return; }
                UUID u = it.next();
                Battle.Target tu = f.targets.get(u);
                went(f);
                acting = tu;
                stood = tu != null && b.pl.getServer().getEntity(u) instanceof LivingEntity ue ? ue.getLocation() : null;
                if (tu != null && tu.talking) return;   // the talk on the battle map (09d round 4): they hold while it lasts
                if (Hack.waits(tu)) { if (!tu.dead && !tu.stopped) b.tell(f, tu.name + " stands still: it waits for an order.", NamedTextColor.GRAY); return; }   // TODO 230
                if (tu != null && tu.owner != null && !PlayerDrones.ownTurn(f, tu)) return;   // TODO 28: a player's own drone flies in his turn (the thinking one plays its own)
                if (tu != null && tu.owner != null) tu.apRound = f.round;   // its own turn taken: no fresh AP for flying it this round
                if (tu != null && (tu.drone != null || tu.flies != null)) Jammer.sweep(b, f);   // TODO 91: its link, its operator, now
                if (tu != null && tu.linkLost) {   // TODO 28: cut off, it hovers (holds) and does nothing
                    if (!tu.dead && !tu.stopped) b.tell(f, tu.name + (tu.flying() ? " hovers" : " holds") + " where it is: its link is cut.", NamedTextColor.GRAY);
                    return;
                }
                if (tu != null && tu.piloting) {   // TODO 91: the operator on his controller: his turn is his drone's
                    b.tell(f, tu.name + " flies his drone from where he stands: his turn is its.", NamedTextColor.GRAY);
                    return;
                }
                Object prey = prey(f, u, ps);
                if (Held.ours(f, prey) && Held.turn(this, f, u, tu)) return;   // 292: nobody of ours is up
                if (Held.standsDown(b, f, tu)) { b.tell(f, tu.name + (tu.machine || tu.melee ? " stands down with you." : " lays down his weapon with you."), NamedTextColor.GRAY); return; }   // 293
                if (prey instanceof Player down && Held.spares(b, tu, down)) prey = null;   // 293: who takes prisoners or leaves shoots nobody on the ground
                if (prey == null && tu != null && tu.owner != null) { b.tell(f, tu.name + " sees none of them: it hovers.", NamedTextColor.GRAY); return; }   // TODO 28
                if (tu != null && tu.under && tu.inFight() && !(prey instanceof Player)   // TODO 77: nobody moves over it
                        && Burrow.listens(b, f, b.pl.getServer().getEntity(u) instanceof LivingEntity ul ? ul : null, tu)) return;
                if (prey == null && tu != null && !tu.ally && tu.inFight()) {   // TODO 26: it perceives nobody (F2's _combat_ai)
                    if (tu.hurtSinceTurn && tu.byParty && !tu.machine) {   // a robot has no morale (TODO 28): it holds
                        tu.flees = true;
                        b.tell(f, tu.name + ": somebody is shooting at " + (tu.melee ? "it" : "him") + " that " + (tu.melee ? "it" : "he")
                                + " cannot see or hear: " + (tu.melee ? "it runs" : "he runs") + ".", NamedTextColor.YELLOW);
                        prey = pick(f, u, ps, false);
                    } else if (!onto(f, u, ps.get(0))) b.tell(f, tu.name + (tu.machine ? " senses" : " sees and hears") + " none of you: " + (tu.melee || tu.machine ? "it holds" : "he holds") + ".", NamedTextColor.GRAY);
                }
                if (tu != null) tu.hurtSinceTurn = false;
                if (prey != null && f.talk != null && tu != null && !tu.flees && !tu.ally && tu.inFight()) b.allies(f, tu.group);   // 09d round 5
                if (tu != null && tu.ally && prey instanceof Player) return;   // an ally of convenience never goes for the party
                if (prey instanceof Player p) plan(p, b.state(p), b.pl.character(p), u);
                else if (prey instanceof UUID v) cross(f, u, v, ps.get(0));
                return;
            }
            Runnable step = f.pending.poll();
            if (acting != null && f.targets.containsValue(acting)) Tape.begins(b, f, null, acting, acting.name, acting.melee ? "its attack" : "his attack");   // the 237th
            step.run();
            if (f.pending.isEmpty()) f.tape.close(b, f);
        }, TICKS, TICKS);
    }

    /**
     * THE SURRENDER (05 §5, TODO 13, RULED 11-28; {@link Morale}): at the start of the enemies' turn each sapient group weighs its
     * power against the party's (its allies of convenience with it): under a third it gives up as a whole, weaker and not yet struck
     * it backs off. True when that left no enemy in the fight (it is then over).
     */
    boolean weigh(Battle.Fight f) {
        List<Player> ps = b.players(f);
        if (ps.isEmpty() || f.over) return false;
        List<Morale.Guard> gs = new ArrayList<>();
        for (Player p : ps) gs.add(Morale.guard(b.pl.character(p)));
        Morale.Guard partyGuard = Morale.mean(gs);
        boolean changed = false;
        for (List<Battle.Target> g : Morale.sapientGroups(f)) {
            if (g.stream().noneMatch(Morale::able)) continue;
            Morale.Guard theirs = Morale.guard(g);
            double party = 0, group = 0;
            for (Player p : ps) if (!b.state(p).gaveUp) party += Morale.power(b.pl.character(p), b.carried(p), theirs);
            for (Battle.Target a : f.targets.values()) if (a.ally) party += Morale.power(a, theirs);
            for (Battle.Target t : g) group += Morale.power(t, partyGuard);
            Morale.Choice ch = Morale.choose(group, party, g.stream().anyMatch(t -> t.touched), f.forced);
            if (ch == Morale.Choice.FIGHT) continue;
            List<String> names = new ArrayList<>();
            for (var en : f.targets.entrySet()) {
                Battle.Target t = en.getValue();
                if (!g.contains(t) || !Morale.able(t)) continue;
                if (ch == Morale.Choice.GIVE_UP) t.gaveUp = true; else t.flees = true;
                names.add(t.name);
                if (b.pl.getServer().getEntity(en.getKey()) instanceof LivingEntity le) b.label(le, t);
            }
            changed = true;
            String why = "their power " + Txt.f(Math.round(group * 10) / 10.0) + " against yours " + Txt.f(Math.round(party * 10) / 10.0);
            b.tell(f, ch == Morale.Choice.GIVE_UP
                    ? String.join(", ", names) + " GIVE UP: weapons down, hands raised (" + why + ", under a third). At the fight's end take them alive, or finish them."
                    : String.join(", ", names) + " think better of it and back off (" + why + ": a group never attacks a stronger one).",
                    ch == Morale.Choice.GIVE_UP ? NamedTextColor.GREEN : NamedTextColor.YELLOW);
        }
        if (!changed) return false;
        Player q0 = ps.get(0);
        return b.checkOver(q0, b.state(q0), b.pl.character(q0));
    }

    /**
     * Whom a danger goes for (09d round 3: *"dangers should also attack each other"*): the nearest worth it ({@link Judge}, 291) that it can
     * shoot or reach from where it stands, else the nearest worth going to, else the nearest, among the players and the figures of the OTHER groups on the map (a patrol and a caravan leave each other
     * be; a hunted animal that is not hostile only runs from the players). A Player or a figure's UUID.
     */
    Object prey(Battle.Fight f, UUID u, List<Player> ps) {
        Battle.Target t = f.targets.get(u);
        Entity e = b.pl.getServer().getEntity(u);
        Player near = t != null && t.ally ? null : pick(f, u, ps);
        if (t != null && t.flees) return pick(f, u, ps, false);   // a runner runs from the nearest, seen or not (F2's _ai_run_away)
        if (t == null || !(e instanceof LivingEntity le)) return near;
        Location at = le.getLocation();
        if (t.beastOf != null && t.setOn != null) {   // the 200th: whom its master pointed at, until he is down
            Battle.Target o = f.targets.get(t.setOn);
            if (o != null && o.inFight() && !o.talking && b.pl.getServer().getEntity(t.setOn) instanceof LivingEntity) return t.setOn;
            t.setOn = null;
        }
        Player master = t.beastOf != null && t.heel ? b.pl.getServer().getPlayer(t.beastOf) : null;
        Object best = near;
        double bd = near == null || !near.getWorld().equals(at.getWorld()) ? Double.MAX_VALUE : near.getLocation().distanceSquared(at);
        int rank = near == null ? 9 : near.getWorld().equals(at.getWorld()) ? rank(f, t, le, near) : 8;
        for (UUID v : f.dummies) {
            Battle.Target o = f.targets.get(v);
            if (v.equals(u) || o == null || o.group == t.group || !o.inFight() || (t.peaceable && o.peaceable) || (t.ally && o.ally) || o.talking) continue;
            if (t.owner != null && o.peaceable) continue;   // TODO 28: the party's own drone never goes for a patrol or a caravan
            Entity oe = b.pl.getServer().getEntity(v);
            if (!(oe instanceof LivingEntity ol) || !ol.getWorld().equals(at.getWorld())) continue;
            if (master != null && (!master.getWorld().equals(ol.getWorld()) || master.getLocation().distance(ol.getLocation()) > Training.HEEL)) continue;   // the 200th: at heel
            if (o.under || !b.perceives(t, le, ol)) continue;   // TODO 26; TODO 77: nobody sees what digs
            double d = ol.getLocation().distanceSquared(at);
            boolean now = t.melee ? Math.sqrt(d) <= t.reach + 1.0 : canShootAt(at.getWorld(), at, le.getEyeHeight(), ol, t.gun.range);
            int k = Judge.rank(Judge.harmless(o), Judge.worth(this, f, t, le, ol, o, now), now, Judge.goes(f, t));
            if (k < rank || k == rank && d < bd) { rank = k; bd = d; best = v; }
        }
        return best;
    }

    /** How good a target a player is from where it stands ({@link Judge#rank}). */
    private int rank(Battle.Fight f, Battle.Target t, LivingEntity le, Player q) {
        Location at = le.getLocation();
        Character c = b.pl.character(q);
        boolean now = t.melee ? q.getLocation().distance(at) <= t.reach + 1.0
                : canShoot(at.getWorld(), new Path.P(at.getBlockX(), at.getBlockY(), at.getBlockZ()), le.getEyeHeight(), q, t.gun.range);
        return Judge.rank(Judge.harmless(b.state(q), c), Judge.worth(this, t, le, q, b.state(q), c, now), now, Judge.goes(f, t));
    }

    /** The same between two bodies where they stand. */
    static boolean sees(LivingEntity le, LivingEntity v, int range) { return canShootAt(le.getWorld(), le.getLocation(), le.getEyeHeight(), v, range); }

    /** From this spot: the other figure within the weapon's range and no block between the two eyes. */
    private static boolean canShootAt(World w, Location at, double eyeH, LivingEntity v, int range) {
        Location eye = new Location(w, at.getBlockX() + 0.5, at.getBlockY() + eyeH, at.getBlockZ() + 0.5);
        Vector to = v.getEyeLocation().toVector().subtract(eye.toVector());
        double d = to.length();
        if (d > range || d < 1e-6) return d < 1e-6;
        return w.rayTraceBlocks(eye, to.normalize(), d, FluidCollisionMode.NEVER, true) == null;
    }

    /**
     * One danger's turn against another (09d round 3) [the form mine, EXAMPLE]: a creature walks to within its reach and attacks while
     * its AP last; a gunner sees to his gun as he does at a player ({@link #ready}), walks to a spot with a shot and fires as he does at
     * a player (TODO 86: {@link #crossVolley}). The rolls are the ones the players face (the victim's AC, DT, DR); the hit is the
     * victim's, never the party's (its kill XP is nobody's). Told to everyone in the fight.
     */
    void cross(Battle.Fight f, UUID u, UUID v, Player any) {
        Battle.Target t = f.targets.get(u), o = f.targets.get(v);
        Entity e = b.pl.getServer().getEntity(u), oe = b.pl.getServer().getEntity(v);
        if (t == null || o == null || !(e instanceof LivingEntity le) || !(oe instanceof LivingEntity ol)) return;
        Deque<Runnable> q = f.pending;
        if (t.dead || t.dying() || t.out || t.escaped) return;
        t.ap = Rules.ap(t.a) - t.apLoss - (t.drowsy ? 1 : 0) + t.rally;   // TODO 57
        t.rally = 0;
        Lead.figures(b.pl, f);
        t.apLoss = 0;
        t.moved = false;
        t.steadied = false;
        if (t.lostTurn) { t.lostTurn = false; return; }
        if (t.down) { t.ap -= 3; t.down = false; }
        java.util.function.Consumer<String> told = m -> b.tell(f, m, NamedTextColor.GRAY);
        if (t.machine && !t.melee && !t.gunWorks()) {   // TODO 28: its gun off, broken or out of rounds: its own melee (as at a player)
            if (!t.armWorks()) { q.add(() -> told.accept(t.name + " has nothing left to fight with.")); return; }
            t.melee = true;
            q.add(() -> { told.accept(t.name + (t.gunOff ? "'s gun is off" : "'s gun is done") + ": it fights with its " + t.attack + "."); b.label(le, t); });
        }
        if (!t.melee && ready(le, t, u, q, told) == Ready.NONE) return;   // TODO 86: his gun seen to as at a player (a KNIFE leaves him melee)
        if (t.flying() && !t.melee) {   // TODO 28: a flying gunner (the hunter drone) flies to a shot, as the rifle drone does at a player
            World fw = le.getWorld();
            if (!canShootAt(fw, le.getLocation(), le.getEyeHeight(), ol, t.gun.range)) {
                List<Vector> way = Drones.flight(le.getLocation().toVector(), Drones.over(ol.getLocation().toVector()), t.drone.move(), pt -> airy(fw, pt));
                int n = way.size();
                for (int i = 0; i < way.size(); i++) if (canShootAt(fw, way.get(i).toLocation(fw), le.getEyeHeight(), ol, t.gun.range)) { n = i + 1; break; }
                for (int i = 0; i < n; i++) { Vector pt = way.get(i); q.add(() -> flyAt(le, pt, ol)); }
                if (n > 0) t.moved = true;
                if (n == 0 || !canShootAt(fw, way.get(n - 1).toLocation(fw), le.getEyeHeight(), ol, t.gun.range)) {
                    final int nn = n;
                    q.add(() -> b.tell(f, t.name + " flies " + nn + " block(s) toward " + o.name + ".", NamedTextColor.GRAY));
                    return;
                }
            }
            if (t.ap >= shotAp(t) && t.ammo > 0) q.add(() -> crossVolley(f, any, le, t, ol, o, 0));
            return;
        }
        Location at = le.getLocation();
        World w = at.getWorld();
        Path.P start = new Path.P(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        Battle.State any0 = b.state(any);
        Set<Path.P> taken = any0 == null ? new HashSet<>() : taken(any0, u, any);
        if (t.swims) { Waters.cross(this, f, le, t, taken, ol, o, () -> { if (any0 != null) b.checkOver(any, any0, b.pl.character(any)); }); return; }   // TODO 94
        Path.World world = new Path.World() {
            public boolean canStand(int x, int y, int z) {
                Block fb = w.getBlockAt(x, y, z);
                return fb.isPassable() && fb.getRelative(0, 1, 0).isPassable() && fb.getRelative(0, -1, 0).getType().isSolid() && !taken.contains(new Path.P(x, y, z));
            }
            public boolean free(int x, int y, int z) { return w.getBlockAt(x, y, z).isPassable(); }
        };
        int cost = t.melee ? t.attackAp : shotAp(t);
        Path.Goal there = t.melee ? (x, y, z) -> new Location(w, x + 0.5, y, z + 0.5).distance(ol.getLocation()) <= t.reach + 0.75
                : (x, y, z) -> canShootAt(w, new Location(w, x, y, z), le.getEyeHeight(), ol, t.gun.range);
        if (!there.done(start.x(), start.y(), start.z())) {
            List<Path.P> path = Path.find(world, start, there, SEARCH);
            if (path == null) { t.noWay = f.round; return; }
            double per = Rules.stepAp(0, t.legCrippled ? 1 : 0, false);
            int steps = Math.min(path.size(), (int) Math.floor(t.ap / per + 1e-9));
            if (Math.ceil(path.size() * per - 1e-9) <= t.ap - cost) steps = path.size();
            for (int i = 0; i < steps; i++) {
                Path.P to = path.get(i);
                q.add(() -> { Location l = new Location(w, to.x() + 0.5, to.y(), to.z() + 0.5); l.setDirection(ol.getLocation().toVector().subtract(l.toVector()).setY(0)); le.teleport(l); Sfx.at(l, "step"); });
            }
            t.ap -= (int) Math.ceil(steps * per - 1e-9);
            if (steps > 0) t.moved = true;
            if (steps < path.size()) { final int n = steps; q.add(() -> b.tell(f, t.name + " moves " + n + " block(s) toward " + o.name + ".", NamedTextColor.GRAY)); return; }
        }
        if (!t.melee) {   // TODO 86: his attacks one at a time, each in the mode he picks then (as at a player)
            if (t.moved && t.ap >= shotAp(t) + 1) { t.ap -= 1; t.steadied = true; q.add(() -> b.tell(f, t.name + " steadies himself (1 AP).", NamedTextColor.GRAY)); }
            if (t.ap >= shotAp(t) && t.ammo > 0) q.add(() -> crossVolley(f, any, le, t, ol, o, 0));
            return;
        }
        LeftHand.queue(t, q, LeftHand.second(t, 0, true, null, 0, () -> Combat.toHit(aimAt(f, le, t, ol, o, t.gun.modes.get(0))).chance(), () -> t.skill - o.ac, o.dtAt(Rules.Part.TORSO), o.drAt(Rules.Part.TORSO)),
                () -> strike(f, le, t, ol, o), () -> { if (o.dead || o.escaped || ol.isDead()) return; if (!t.melee) fireAt(f, any, le, t, ol, o, t.gun.modes.get(0), false); else if (LeftHand.near(le, ol) <= t.reach + 0.75) strike(f, le, t, ol, o); });
    }

    /** The ground a man walks over, where nobody of {@code taken} stands. */
    static Path.World ground(World w, Set<Path.P> taken) {
        return new Path.World() {
            public boolean canStand(int x, int y, int z) {
                Block fb = w.getBlockAt(x, y, z);
                return Yard.way(fb) && Yard.way(fb.getRelative(0, 1, 0)) && fb.getRelative(0, -1, 0).getType().isSolid() && !taken.contains(new Path.P(x, y, z));
            }
            public boolean free(int x, int y, int z) { return Yard.way(w.getBlockAt(x, y, z)); }
        };
    }

    /**
     * TODO 280: who came for something ({@link Battle.Fight#aim}, the base's yard) and sees nobody goes on toward it: as many blocks as his AP walk him, round what is in the
     * way, by the walk of anyone of them (the party's traps on his way too). False: he is there, cannot walk, or there is no way: he holds.
     */
    private boolean onto(Battle.Fight f, UUID u, Player any) {
        Battle.Target t = f.targets.get(u);
        Battle.State s = b.state(any);
        if (f.aim == null || t == null || s == null || t.flying() || t.fixed || t.out || t.lostTurn || !(b.pl.getServer().getEntity(u) instanceof LivingEntity le)) return false;
        t.ap = Rules.ap(t.a) - t.apLoss - (t.drowsy ? 1 : 0) + t.rally;   // his turn's AP, as in {@link #cross}
        t.rally = t.apLoss = 0;
        t.moved = t.steadied = false;
        if (t.down) { t.ap -= 3; t.down = false; }
        Location at = le.getLocation();
        World w = at.getWorld();
        Path.P start = new Path.P(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        double now = Math.hypot(at.getX() - f.aim[0], at.getZ() - f.aim[1]), per = Rules.stepAp(t.stance, t.legCrippled ? 1 : 0, false);
        int can = (int) Math.floor(t.ap / per + 1e-9);
        if (now <= 3 || can < 1) return false;
        Set<Path.P> taken = taken(s, u, any);
        Path.World world = ground(w, taken);
        List<Path.P> path = null;
        for (double gain = Math.min(can, now - 2); path == null && gain >= 1; gain /= 2) {   // straight on if he can; else whatever brings him nearer
            double to = now - gain * 0.75;
            path = Path.find(world, start, (x, y, z) -> Math.hypot(x + 0.5 - f.aim[0], z + 0.5 - f.aim[1]) <= to, SEARCH);
        }
        if (path == null || path.isEmpty()) return climb(f, t, le, taken);
        int[] cut = trapCut(any, s, t, path, Math.min(can, path.size()));
        int steps = cut[0];
        for (int i = 0; i < steps; i++) {
            Path.P to = path.get(i);
            f.pending.add(() -> {
                Location l = new Location(w, to.x() + 0.5, to.y(), to.z() + 0.5);
                l.setDirection(new Vector(f.aim[0] - l.getX(), 0, f.aim[1] - l.getZ()));
                le.teleport(l);
                Sfx.at(l, "step");
            });
        }
        if (cut[1] >= 0) { Battle.Trap tr = f.traps.get(cut[1]); f.pending.add(() -> b.spring(any, s, tr, le, t)); }
        t.ap -= (int) Math.ceil(steps * per - 1e-9);
        if (steps > 0) t.moved = true;
        final int n = steps;
        f.pending.add(() -> b.tell(f, t.name + " comes on, " + n + " block(s) toward the base.", NamedTextColor.GRAY));
        return true;
    }

    /** The highest wall they get over one on another's back [mine]. */
    static final int OVER = 5;

    /**
     * The 265th: at the foot of a wall with no way round it he climbs, as a player does ({@link Climbing#WALL_AP} AP a block, over as many turns as it takes): onto it, or over one too thin to
     * stand on, and down behind it. False: no wall of that kind is before him.
     */
    private boolean climb(Battle.Fight f, Battle.Target t, LivingEntity le, Set<Path.P> taken) {
        Location at = le.getLocation();
        World w = at.getWorld();
        double ax = f.aim[0] - at.getX(), az = f.aim[1] - at.getZ();
        int[][] ways = Math.abs(ax) >= Math.abs(az) ? new int[][]{{(int) Math.signum(ax), 0}, {0, (int) Math.signum(az)}} : new int[][]{{0, (int) Math.signum(az)}, {(int) Math.signum(ax), 0}};
        for (int[] d : ways) {
            if (d[0] == 0 && d[1] == 0) continue;
            int x = at.getBlockX() + d[0], y = at.getBlockY(), z = at.getBlockZ() + d[1], h = 0;
            while (h <= OVER && !(w.getBlockAt(x, y + h, z).isPassable() && w.getBlockAt(x, y + h + 1, z).isPassable())) h++;
            if (h < 1 || h > OVER) continue;
            int bx = x + d[0], bz = z + d[1], down = 0;
            Location to = new Location(w, x + 0.5, y + h, z + 0.5);
            if (w.getBlockAt(bx, y + h, bz).isPassable() && w.getBlockAt(bx, y + h + 1, bz).isPassable()) {
                while (down <= h + 2 && w.getBlockAt(bx, y + h - down - 1, bz).isPassable()) down++;
                if (down <= h + 2) to = new Location(w, bx + 0.5, y + h - down, bz + 0.5);
            }
            if (taken.contains(new Path.P(to.getBlockX(), to.getBlockY(), to.getBlockZ()))) continue;
            int cost = Climbing.WALL_AP * h, on = Math.min(t.ap, cost - t.climbed);
            t.climbed += on;
            t.ap -= on;
            t.moved = true;
            int done = t.climbed;
            if (done < cost) { f.pending.add(() -> b.tell(f, t.name + " climbs the wall (" + done + " of " + cost + " AP).", NamedTextColor.GRAY)); return true; }
            t.climbed = 0;
            Location there = to;
            there.setDirection(new Vector(d[0], 0, d[1]));
            f.pending.add(() -> { le.teleport(there); Sfx.at(there, "step"); b.tell(f, t.name + " is over the wall.", NamedTextColor.RED); });
            return true;
        }
        return false;
    }

    /** One attack of a creature (or a gunner gone to his knife) on another danger. */
    void strike(Battle.Fight f, LivingEntity le, Battle.Target t, LivingEntity ol, Battle.Target o) {
        if (t.dead || t.dying() || t.down || t.out || o.dead || o.escaped || ol.isDead()) return;
        if (o.talking && f.talk != null) b.allies(f, t.group);   // 09d round 5: allies of convenience, or the talk cut short
        Location face = le.getLocation().clone();
        face.setDirection(ol.getLocation().toVector().subtract(face.toVector()).setY(0));
        le.teleport(face);
        Combat.Shot sh = new Combat.Shot();
        sh.melee = true;
        int pack = Training.pack(f, t, ol.getUniqueId());   // the 214th, Alpha
        t.prey = ol.getUniqueId();
        sh.skill = t.skill + t.led + pack * Training.ALPHA_HIT;
        LeftHand.term(t, sh);   // 300
        sh.blocks = Math.max(1, (int) Math.round(le.getEyeLocation().distance(ol.getEyeLocation())));
        sh.range = t.reach + 1;
        sh.perception = t.a[Rules.P];
        sh.strength = t.a[Rules.S];
        sh.part = Rules.Part.TORSO;
        sh.lightLevel = Battle.lit(ol.getEyeLocation().getBlock().getLightLevel(), t.beam, sh.blocks, o.beam > 0);   // the 114th: lamps
        sh.targetAc = o.ac + (o.stance == 1 ? 2 : 0);
        sh.targetDown = o.lying();
        Combat.ToHit th = Combat.toHit(sh);
        again(f, t, o, (x, y) -> strike(f, x, t, y, o));
        Combat.Roll r = Combat.roll(th.chance(), Rules.critChance(t.a, 0), 0, t.a[Rules.L], 0, false, b.d100);
        Creatures.play(le, Creatures.strike(t));
        StringBuilder log = new StringBuilder(t.name).append(" attacks ").append(o.name).append(" (to hit ").append(th.chance()).append(" %, rolled ").append(r.d100()).append("): ");
        if (!r.hit()) { log.append("miss."); b.tell(f, log.toString(), NamedTextColor.GRAY); return; }
        int deg = r.crit() ? r.degree() : 0;
        Rules.Part at = Battle.lands(o, ol, le.getLocation(), b.rnd);   // TODO 34: his armour where it lands; the 247th: its crit too
        Combat.CritEffects fx = Combat.critEffects(at, deg, o.a, 0, blow(t, o.machine));
        double mult = Combat.critMultiplier(at, deg);
        int dmg = Combat.damage((int) Math.round((t.minDmg + b.rnd.nextInt(t.maxDmg - t.minDmg + 1)) * (1 + pack * Training.ALPHA_HARM)), mult, 0, 0, o.dtAt(at), o.drAt(at), fx.bypass());
        log.append(r.crit() ? "CRIT, " : "hit, ").append(dmg).append(" HP.");
        boolean touched = o.touched;
        b.hurt(ol, o, dmg, fx, r.crit(), deg, log);
        o.touched = touched;   // not the party's doing
        o.byParty = false;
        b.tell(f, log.toString(), NamedTextColor.GRAY);
    }

    // ------------------------------------------------------------------ TODO 86: the dangers' guns at each other
    /** What a gunner can do after seeing to his gun ({@link #ready}): fire, fight on with his knife (melee now), or nothing more this turn. */
    enum Ready { FIRE, KNIFE, NONE }

    /**
     * A gunner sees to his gun at the start of his attack, at a player or at another danger: his dropped gun picked up (2 AP); a
     * destroyed or broken one leaves him nothing; a jam cleared by the check (TODO 37) or, beyond him, his knife drawn; his knife when his
     * hoard is spent; a reload (2 AP) when his magazine is. The lines queued on {@code q}, told by {@code out}.
     */
    Ready ready(LivingEntity le, Battle.Target t, UUID u, Deque<Runnable> q, java.util.function.Consumer<String> out) {
        if (t.dropped) {
            if (t.ap < 2) { q.add(() -> out.accept(t.name + " reaches for his dropped gun.")); return Ready.NONE; }
            t.ap -= 2;
            t.dropped = false;
            q.add(() -> out.accept(t.name + " picks his gun up (2 AP)."));
        }
        if (t.broken) { q.add(() -> out.accept(t.name + "'s gun is destroyed: he has nothing to fight with.")); return Ready.NONE; }
        if (Combat.broken(t.gunHealth)) { q.add(() -> out.accept(t.name + "'s gun is broken: he has nothing to fight with.")); return Ready.NONE; }
        if (t.jammed) {   // 05 §9 (round 11): clearing his jam with his skill for JA2's Mechanical [EXAMPLE]; a check (TODO 37, RULED 11-29)
            int have = Combat.clearJam(t.skill), need = Combat.jamNeed(t.gunHealth / t.gun.maxHealth);
            if (have < need) {   // beyond him in a fight: the knife, as when his rounds run out
                drawKnife(t);
                q.add(() -> { out.accept(t.name + " cannot clear " + (t.machine ? "its" : "his") + " jammed gun (" + have + " < " + need + "): "
                        + (t.machine ? "it fights with its " + t.attack : "he draws his knife") + "."); b.label(le, t); });
                return Ready.KNIFE;
            }
            int cost = shotAp(t);   // the attack's own AP
            if (t.ap < cost) { q.add(() -> out.accept(t.name + "'s gun is still jammed.")); return Ready.NONE; }
            t.ap -= cost;
            t.jammed = false;
            q.add(() -> out.accept(t.name + " clears his jammed gun (" + have + " ≥ " + need + ", " + cost + " AP)."));
        }
        if (t.ammo <= 0 && t.reserve <= 0) {   // 09d round 5: his hoard is spent; he draws his knife
            drawKnife(t);
            q.add(() -> { out.accept(t.name + " is out of " + (t.gun.skill.equals("Bows") ? "arrows" : "rounds") + ": he draws his knife."); b.label(le, t); });
            return Ready.KNIFE;
        }
        if (t.ammo <= 0 && t.ap >= 2) {
            t.ap -= 2;
            int n = Math.min(t.gun.magazine, t.reserve);
            t.ammo = n;
            t.reserve -= n;
            q.add(() -> { out.accept(t.name + (t.gun.skill.equals("Bows") ? " nocks an arrow" : " reloads") + " (2 AP)."); Entity re = b.pl.getServer().getEntity(u); if (re != null) Sfx.at(re.getLocation(), "pistol.reload"); });
        }
        return Ready.FIRE;
    }

    /**
     * TODO 86 (found 0.142.0): a gunner's attacks at another danger one at a time, as at a player ({@link #volley}): each in the mode he
     * picks as he fires (his burst at a to-hit of {@link #BURST_SURE} or more), paid and the next queued while his AP and rounds last;
     * his fusion gun held while it must cool; his rocket held while he, or one of his own, would be in its blast (an ally of convenience
     * minds the party too [mine]).
     */
    private void crossVolley(Battle.Fight f, Player any, LivingEntity le, Battle.Target t, LivingEntity ol, Battle.Target o, int fired) {
        if (f.over || t.melee || t.dead || t.dying() || t.down || t.out || t.frozen || t.jammed || t.dropped || t.broken || Combat.broken(t.gunHealth)
                || t.ammo <= 0 || o.dead || o.escaped || ol.isDead() || b.state(any) == null) return;
        Battle.Mode m = t.gun.modes.get(0), burst = burstMode(t);
        if (burst != null && t.ap >= burst.ap() && burstPicked(Combat.toHit(aimAt(f, le, t, ol, o, burst)).chance())) m = burst;
        if (Battle.fusion(t.gun) && t.heat.mustCool(f.round, Battle.heatCap(t.gun))) {   // TODO 81
            if (fired == 0) b.tell(f, t.name + " holds " + (t.machine ? "its" : "his") + " fire at " + o.name + ": the " + t.gun.name + " must cool (heat "
                    + t.heat.percent(f.round, Battle.heatCap(t.gun)) + " %).", NamedTextColor.GRAY);
            return;
        }
        if (t.ap < m.ap()) return;
        if (t.gun.blastMax > 0) {
            double self = le.getLocation().distance(ol.getLocation());
            int minded = mindedRadius(Combat.GRENADE_RADIUS, t.a[Rules.I]);
            if (!rocketSafe(minded, self, friendsNear(f, t, ol.getLocation()))) {
                b.tell(f, t.name + " holds " + (t.machine ? "its" : "his") + " fire: " + o.name + " is too near for " + (t.machine ? "its" : "his") + " rocket ("
                        + (self <= minded ? "it would burst on " + (t.machine ? "it" : "him") : "one of " + (t.machine ? "its" : "his") + " own stands by") + ").", NamedTextColor.GRAY);
                return;
            }
        }
        final Battle.Mode one = t.gun.modes.get(0);
        Battle.Weapon two = LeftHand.second(t, LeftHand.near(le, ol), true, m == burst ? burst : null, m == burst ? Combat.toHit(aimAt(f, le, t, ol, o, burst)).chance() : 0, () -> Combat.toHit(aimAt(f, le, t, ol, o, t.gun.modes.get(0))).chance(), () -> t.skill - o.ac, o.dtAt(Rules.Part.TORSO), o.drAt(Rules.Part.TORSO));
        if (two == null) {
            t.ap -= m.ap();
            fireAt(f, any, le, t, ol, o, m, t.owner != null);   // TODO 28: the party's own drone's shot is the party's doing
        } else LeftHand.both(t, two, () -> fireAt(f, any, le, t, ol, o, one, false), () -> { if (o.dead || o.escaped || ol.isDead()) return; if (t.melee) strike(f, le, t, ol, o); else fireAt(f, any, le, t, ol, o, t.gun.modes.get(0), false); });
        final int n = fired + 1;
        if (t.ap >= shotAp(t) && t.ammo > 0 && !t.dead && !o.dead) f.pending.addFirst(() -> crossVolley(f, any, le, t, ol, o, n));
    }

    /** The distances from where a rocket at another danger would burst to the shooter's own side still in it: his group, and for an ally
     *  of convenience the other allies and the party's players [mine]. */
    private List<Double> friendsNear(Battle.Fight f, Battle.Target t, Location boom) {
        List<Double> d = new ArrayList<>();
        for (Map.Entry<UUID, Battle.Target> en : f.targets.entrySet()) {
            Battle.Target o = en.getValue();
            if (o == t || o.dead || o.escaped || (o.group != t.group && !(t.ally && o.ally))) continue;
            Entity e = b.pl.getServer().getEntity(en.getKey());
            if (e instanceof LivingEntity ol && ol.getWorld().equals(boom.getWorld())) d.add(ol.getLocation().distance(boom));
        }
        if (t.ally) for (Player q : b.players(f)) if (q.getWorld().equals(boom.getWorld())) d.add(q.getLocation().distance(boom));
        return d;
    }

    /**
     * A gunner's shot terms at another danger, as at a player ({@link #aim}): the distance, his Perception and the gas round him, the
     * anomaly he shoots from, the pollen between them, the others in the line of fire, his stance and move, a burst's Strength over the
     * gun's minimum; the other's AC and stance, the light at it, whether it lies.
     */
    Combat.Shot aimAt(LivingEntity le, Battle.Target t, LivingEntity ol, Battle.Target o, Battle.Mode m) { return aimAt(null, le, t, ol, o, m); }

    /** The same in a fight: the party's own drone at one the party's spotters see (Marek 11-30). */
    Combat.Shot aimAt(Battle.Fight f, LivingEntity le, Battle.Target t, LivingEntity ol, Battle.Target o, Battle.Mode m) {
        Location at = le.getLocation(), eye = le.getEyeLocation();
        Battle.Weapon w = t.gun;
        Combat.Shot sh = new Combat.Shot();
        sh.skill = t.skill + t.led + m.toHit();
        sh.blocks = Math.max(1, (int) Math.round(eye.distance(ol.getEyeLocation())));
        sh.above = at.getY() - ol.getLocation().getY();   // the high ground (Marek 11-30)
        sh.spotted = f != null && t.owner != null && f.spotted.contains(ol.getUniqueId());   // spotting (Marek 11-30)
        int[] gas = gasOn(le, t);
        sh.perception = t.a[Rules.P] + gas[0];
        sh.strength = t.a[Rules.S];
        sh.minStrength = t.machine ? 0 : w.minStrength;   // OPEN 41
        sh.weaponPerk = w.perk;
        Battle.steady(sh, w);
        sh.blind = t.blind;
        if (gas[1] != 0) { Zones.Zone z = b.pl.zones.at(eye); sh.extra.put(z != null ? z.gas : "gas", gas[1]); }
        Zones.Zone az = b.pl.anomalies.at(at.clone().add(0, 0.5, 0));
        if (az != null) switch (az.anomaly) {
            case "magnet" -> sh.extra.put("the magnet", -30);
            case "blind" -> sh.blind = true;
            case "echo" -> sh.skill -= 10;
            default -> { }
        }
        if (m.ammo() > 1 && Battle.recoilBonus(t.a[Rules.S], w) > 0) sh.extra.put("Strength over the minimum", Battle.recoilBonus(t.a[Rules.S], w));
        LeftHand.term(t, sh);   // 300
        Battle.veil(b.pl.zones, eye, ol.getEyeLocation(), sh, false);
        sh.part = Rules.Part.TORSO;
        sh.lightLevel = Battle.lit(ol.getEyeLocation().getBlock().getLightLevel(), t.beam, sh.blocks, o.beam > 0);   // the 114th: lamps
        sh.targetAc = o.ac + (o.stance == 1 ? 2 : 0);
        sh.targetDown = o.lying();
        sh.obstacles = inTheWay(eye, ol, le);
        if (f != null && Driving.fast(o, f.round)) sh.extra.put("at speed", Driving.dodge(o.pilot));   // the 201st
        sh.stance = t.stance;
        sh.movePenalty = t.moved && !t.steadied ? t.moveHit : 0;
        sh.range = w.range;
        return sh;
    }

    /**
     * TODO 86: one attack of a gunner at another danger in a mode of his gun, by the rules of his shots at a player ({@link #shoot}): the
     * jam by his gun's condition; a SINGLE shot, whose miss flies on to the first on its line its roll allows (TODO 87); a BURST by Fallout
     * 2's spray, the rounds at it and the others on the lines (a player of the party among them, told his own share); a ROCKET bursting on
     * it or 1-2 blocks off, everyone in the blast; his critical failure; his fusion gun's heat. None of it is the party's doing, unless
     * {@code party} (TODO 28: a player's own drone fires it: whom it strikes the party struck).
     */
    void fireAt(Battle.Fight f, Player any, LivingEntity le, Battle.Target t, LivingEntity ol, Battle.Target o, Battle.Mode m) { fireAt(f, any, le, t, ol, o, m, false); }

    void fireAt(Battle.Fight f, Player any, LivingEntity le, Battle.Target t, LivingEntity ol, Battle.Target o, Battle.Mode m, boolean party) {
        Battle.State s = b.state(any);
        if (s == null || t.dead || t.dying() || t.down || t.out || t.frozen || t.jammed || t.dropped || t.broken || Combat.broken(t.gunHealth) || t.ammo <= 0
                || o.dead || o.escaped || ol.isDead()) return;
        if (o.talking && f.talk != null) b.allies(f, t.group);   // 09d round 5: allies of convenience, or the talk cut short
        Location at = le.getLocation();
        if (!canShootAt(at.getWorld(), at, le.getEyeHeight(), ol, t.gun.range) || b.pl.anomalies.hidden(ol.getLocation(), at)) {
            b.tell(f, t.name + " has lost sight of " + o.name + ".", NamedTextColor.GRAY);
            return;
        }
        Location face = at.clone();
        face.setDirection(ol.getLocation().toVector().subtract(at.toVector()).setY(0));
        le.teleport(face);
        at = le.getLocation();
        Location eye = le.getEyeLocation();
        Battle.Weapon w = t.gun;
        String its = t.machine ? "its" : "his";
        int rounds = m.ammo() > 1 ? Math.min(m.ammo(), t.ammo) : 1;   // F2: a burst fires what is left when fewer
        boolean burst = rounds > 1;
        Zones.Zone az = b.pl.anomalies.at(at.clone().add(0, 0.5, 0));
        int jamRound = w.skill.equals("Guns") ? Combat.jamAt(t.gunHealth / w.maxHealth, rounds, b.d100, az != null && az.anomaly.equals("magnet") ? 2 : 0) : -1;
        if (jamRound == 0) {
            t.jammed = true;
            t.ammo--;
            t.gunHealth = Math.max(1, t.gunHealth - Combat.WEAR_PER_ROUND);
            Sfx.at(eye, "pistol.empty");
            b.tell(f, t.name + "'s gun JAMS at " + o.name + " (condition " + Math.round(t.gunHealth / w.maxHealth * 100) + " %): the round sticks.", NamedTextColor.GRAY);
            b.label(le, t);
            return;
        }
        int shots = jamRound < 0 ? rounds : jamRound, spent = jamRound < 0 ? rounds : jamRound + 1;
        Combat.Shot sh = aimAt(f, le, t, ol, o, m);
        Combat.ToHit th = Combat.toHit(sh);
        again(f, t, o, (x, y) -> { Player q = b.players(f).stream().findFirst().orElse(any); fireAt(f, q, x, t, y, o, m, party); });
        Combat.Roll r = Combat.roll(th.chance(), Rules.critChance(t.a, 0), 0, t.a[Rules.L], 0, false, b.d100);
        t.ammo -= spent;
        if (Battle.fusion(w) && spent > 0) t.heat.fired(spent * Battle.drawOf(w), f.round, Battle.heatCap(w));   // TODO 81
        double cf = Combat.conditionDamage(t.gunHealth / w.maxHealth);
        t.gunHealth = Math.max(1, t.gunHealth - Combat.WEAR_PER_ROUND * spent);
        if (jamRound > 0) t.jammed = true;   // the burst stops at the round that sticks
        Sfx.at(eye, burst ? "pistol.burst" : shotSound(t));
        StringBuilder log = new StringBuilder(t.name).append(w.skill.equals("Bows") ? " looses an arrow at " : w.blastMax > 0 ? " fires a rocket at "
                : burst ? " fires a burst of " + shots + " at " : " fires at ").append(o.name).append(" (to hit ").append(th.chance()).append(" %, rolled ")
                .append(r.d100()).append("): ");
        // whoever it strikes, it is not the party's doing
        Map<Battle.Target, boolean[]> was = new HashMap<>();
        for (Battle.Target x : f.targets.values()) was.put(x, new boolean[]{x.touched, x.byParty});
        int hp0 = o.hp;
        if (r.critFail()) {
            Combat.Failure cf2 = Combat.critFailure(Capers.misfortune(b, le.getLocation(), r.degree()), Combat.fireWeapon(w.damageType));
            log.append(its.toUpperCase()).append(" CRITICAL FAILURE (degree ").append(r.degree()).append("): ")
                    .append(cf2.names().isEmpty() ? "nothing worse than a miss" : String.join(", ", cf2.names())).append(".");
            failure(any, s, null, le, t, cf2, log);
            Sfx.at(le.getLocation(), "crit.fail");
        } else if (w.blastMax > 0) {   // his rocket bursts where it lands, as at a player
            Location boom = ol.getLocation().toBlockLocation();
            if (!r.hit()) boom.add(b.rnd.nextInt(5) - 2, 0, b.rnd.nextInt(5) - 2);
            log.append(r.hit() ? (r.crit() ? "CRITICAL HIT" : "HIT") + ": it bursts on " + o.name + "." : "MISS: it bursts beside " + o.name + ".");
            b.spare = Battle.smartName(w.name) ? (t.ally ? Battle.PARTY : Battle.FOES) : 0;   // the 147th: a smart rocket spares its side
            try { b.explode(null, s, null, boom, r.hit() ? ol : null, r.crit() ? r.degree() : 0, log, w.blastMin, w.blastMax, w.damageType, true); }
            finally { b.spare = 0; }
        } else {
            int hits;
            String spray = "";
            Battle.SprayLines sl = null;
            int[] sprayHits = null;
            if (burst) {   // Fallout 2's spray: the rounds at it, the centre's misses on through it, the side lines
                sl = Battle.sprayLines(eye, ol, w.range, le, x -> x instanceof Player q ? b.stands(q) && b.fightOf(q) == f
                        : f.targets.containsKey(x.getUniqueId()) && !f.targets.get(x.getUniqueId()).dead);
                int[] chance = new int[sl.bodies().size()];
                Arrays.fill(chance, th.chance());   // the others' own to-hit taken as its [mine, as at a player]
                sprayHits = Combat.spray(shots, r.crit(), sl.lines(), chance, b.d100);
                hits = sprayHits[0];
                int others = 0;
                for (int i = 1; i < sprayHits.length; i++) others += sprayHits[i];
                spray = " " + hits + " of the " + shots + " round(s) hit " + o.name + (others > 0 ? ", " + others + " others" : "") + ", "
                        + (shots - hits - others) + " flew wide.";
            } else hits = r.hit() ? 1 : 0;
            if (hits == 0) {
                log.append(burst ? "the burst misses." : "miss.").append(spray);
                // TODO 87: a missed single shot flies on; at a player on its line his own to-hit at him, at a figure the shot's [mine]
                LivingEntity x = burst || w.maxDmg <= 0 ? null : b.strayShot(eye, ol, le, w, s,
                        y -> y instanceof Player q && b.state(q) != null ? Combat.toHit(aim(q, b.state(q), b.pl.character(q), le, t, m)).chance() : th.chance());
                if (x != null) {
                    log.append(" The missed shot flies on.");
                    b.catches(x, s, t.name + "'s missed shot at " + o.name + " hits you:", at, w, 1, cf, w.ammoDamage, w.ammoPenetration, party, log);
                }
            } else {
                int deg = r.crit() ? r.degree() : 0;
                Rules.Part at0 = Battle.lands(o, ol, le.getLocation(), b.rnd);
                Combat.CritEffects fx = Combat.critEffects(at0, deg, o.a, 0, Battle.blow(o, w));   // once a burst: where its first round lands
                int dmg = 0;
                for (int i = 0; i < hits; i++) {
                    Rules.Part hitAt = i == 0 ? at0 : Battle.lands(o, ol, le.getLocation(), b.rnd);   // TODO 34: each round where it lands
                    double raw = (w.minDmg + b.rnd.nextInt(w.maxDmg - w.minDmg + 1)) * cf;
                    if (o.ally) { raw = Ground.take(f, ol.getLocation(), at, hitAt, o.stance, raw, w.ammoPenetration, o.name, log); if (raw < 0.5) continue; }   // TODO 280: the base's wall he stands behind
                    dmg += Combat.damage(raw, Combat.critMultiplier(hitAt, deg), w.ammoDamage, w.ammoPenetration, o.dtAt(hitAt), o.drAt(hitAt), Combat.through(hitAt, deg));
                }
                log.append(r.crit() ? "CRIT, " : "hit, ").append(dmg).append(" HP").append(hits > 1 ? " (" + hits + " rounds)" : "").append(".").append(spray);
                b.hurt(ol, o, dmg, fx, r.crit(), deg, log);
            }
            if (sprayHits != null)   // the others on the lines: a player of the party told his own share; no crit on them (F2)
                for (int i = 1; i < sprayHits.length; i++)
                    if (sprayHits[i] > 0)
                        b.catches(sl.bodies().get(i), s, t.name + "'s burst at " + o.name + " catches you:", at, w, sprayHits[i], cf, w.ammoDamage,
                                w.ammoPenetration, party, log);
        }
        if (!party) {
            was.forEach((x, k) -> { x.touched = k[0]; x.byParty = k[1]; });
            if (o.hp != hp0 || o.dead) o.byParty = false;   // struck: the one it fired at knows who did it (as a blow of a creature's)
        }
        if (jamRound > 0) {
            log.append(" ").append(t.machine ? "Its" : "His").append(" gun JAMS after ").append(shots).append(" round(s) (condition ")
                    .append(Math.round(t.gunHealth / w.maxHealth * 100)).append(" %).");
            b.label(le, t);
        }
        b.tell(f, log.toString(), NamedTextColor.GRAY);
    }

    /** Whom an enemy goes for among the players: the nearest worth it he can shoot (a gun) or reach (a creature) from where he stands, else on by {@link Judge#rank} (291). */
    Player pick(Battle.Fight f, UUID u, List<Player> ps) { return pick(f, u, ps, true); }

    /** The same; {@code sensed} = only the players it perceives (TODO 26: F2's {@code _ai_danger_source}), else any (a runner's). */
    Player pick(Battle.Fight f, UUID u, List<Player> ps, boolean sensed) {
        Entity e = b.pl.getServer().getEntity(u);
        Battle.Target t = f.targets.get(u);
        if (!(e instanceof LivingEntity le) || t == null) return ps.isEmpty() ? null : ps.get(0);
        Player innocent = Capers.taunted(f, t, ps);   // the 236th: Jsem nevinný
        if (innocent != null) return innocent;
        Location at = le.getLocation();
        Player best = null;
        double bd = Double.MAX_VALUE;
        int rank = 9;
        for (Player q : ps) {
            if (b.pl.character(q).dead || !q.getWorld().equals(at.getWorld())) continue;
            if (sensed && Feats.spares(b.pl.character(q), t)) continue;   // TODO 59: Animal Friend
            if (sensed && !b.perceives(t, le, q) && !spotted(f, t, q, true)) continue;   // TODO 26: only those it sees or hears; TODO 28: or its recon drone
            double d = q.getLocation().distanceSquared(at);
            int k = sensed ? rank(f, t, le, q) : 0;   // a runner's: only the nearest
            if (k < rank || k == rank && d < bd) { rank = k; bd = d; best = q; }
        }
        return best;
    }

    /** A line of the enemies' turn: the player it is about reads it as it is, the others with his name for "you". */
    void say(Player p, String text) {
        Log.send(p, Component.text(text, NamedTextColor.RED));
        Battle.Fight f = b.fightOf(p);
        if (f == null) return;
        String them = text.replaceAll("\\byour\\b", p.getName() + "'s").replaceAll("\\byou\\b", p.getName());
        for (Player q : b.players(f)) if (!q.equals(p)) Log.send(q, Component.text(them, NamedTextColor.RED));
    }

    /** `04j` §7h: the double dose's breathing stage has run out at {@code round}: he is dead (the party's kill). */
    static boolean breathEnds(Battle.Target t, int round) {
        if (t.dead || t.breathStopAt < 0 || round < t.breathStopAt) return false;
        t.dead = true;
        t.breathStopAt = -1;
        t.byParty = true;
        t.touched = true;
        return true;
    }

    /** 172 (Marek 12-18, the 112th: *"the tear gas is quite bad, it should have the effect for at least turn after"*): the riot gas a
     *  figure breathed burns as long after as the player's (`03c` §5's gases: 10 minutes; real CS 15-30 minutes after leaving the cloud
     *  and washing: CDC, UK CS guidance), here {@value #RIOT_AFTER_ROUNDS} rounds of 6 s. */
    static final int RIOT_AFTER_ROUNDS = 100;

    /** A figure's gas terms {P, to hit, AP}: the cloud it stands in, or the riot gas it breathed (172), whichever is worse; a machine none. */
    int[] gasOn(LivingEntity le, Battle.Target t) {
        int[] here = b.pl.zones.penaltyAt(le.getEyeLocation());
        if (t == null || t.machine) return t != null && t.machine ? new int[3] : here;
        Zones.Zone z = b.pl.zones.at(le.getEyeLocation());
        return gasTerms(here, t, z != null && "riot gas".equals(z.gas) ? z.strength : 0, b.pl.zones.round);
    }

    /** The same by its parts: in a riot gas cloud of this strength (0: none) it breathes it until {@value #RIOT_AFTER_ROUNDS} rounds on. */
    static int[] gasTerms(int[] here, Battle.Target t, int riotHere, long round) {
        if (riotHere > 0) { t.riotUntil = round + RIOT_AFTER_ROUNDS; t.riotStrength = Math.max(t.riotStrength, riotHere); }
        if (t.riotUntil <= round) return here;
        Rules.Gas g = Rules.GASES.get("riot gas");
        int k = t.riotStrength;
        return new int[]{Math.min(here[0], g.p() * k), Math.min(here[1], g.toHit() * k), Math.min(here[2], g.ap() * k)};
    }

    /** 172 (a): whether a figure walks out of the cloud it stands in: a gas that harms him (smoke and pollen only hide: he stays), flesh
     *  (a machine breathes nothing), no swarm (it is its own cloud), able to move; no foe wears a mask [mine]. */
    static boolean leavesGas(Battle.Target t, Zones.Zone z) {
        return t != null && z != null && z.gas != null && !z.gas.isEmpty() && !z.gas.equals("smoke") && !z.gas.equals("pollen")
                && !t.machine && t.swarm <= 0 && !t.out && !t.held && !t.inPit && t.entangled == 0;
    }

    /**
     * 172 (a) (Marek 12-18, the 111th: *"the reason for riot gas is to make them move. Without gas, at makes no sense to stay there."*): a
     * figure in a gas cloud walks out of it first, the shortest way to a place clear of it, on its own AP (standing up if crouched); a
     * gunman then fires from there if he has a shot, else the turn ends there [the rest of the turn mine]. False when there is no way out
     * (the turn goes on as usual).
     */
    private boolean leaveGas(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, UUID u) {
        Zones.Zone gz = b.pl.zones.at(le.getEyeLocation());
        World w = le.getWorld();
        Location at = le.getLocation();
        Path.P start = new Path.P(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        Set<Path.P> taken = taken(s, u, p);
        double eyeH = le.getEyeHeight();
        Path.World world = new Path.World() {
            public boolean canStand(int x, int y, int z) {
                Block f = w.getBlockAt(x, y, z);
                return f.isPassable() && f.getRelative(0, 1, 0).isPassable() && f.getRelative(0, -1, 0).getType().isSolid()
                        && !taken.contains(new Path.P(x, y, z));
            }
            public boolean free(int x, int y, int z) { return w.getBlockAt(x, y, z).isPassable(); }
        };
        List<Path.P> path = Path.find(world, start, (x, y, z) -> !gz.contains(w.getName(), x + 0.5, y + eyeH, z + 0.5), SEARCH);
        if (path == null || path.isEmpty()) return false;
        Deque<Runnable> q = s.pending;
        if (t.stance == 1) { t.ap -= 2; t.stance = 0; }
        double per = Rules.stepAp(t.stance, t.legCrippled ? 1 : 0, false);
        int steps = Math.max(0, Math.min(path.size(), (int) Math.floor(t.ap / per + 1e-9)));
        for (int i = 0; i < steps; i++) { Path.P to = path.get(i); q.add(() -> moveTo(le, to, p)); }
        t.ap -= (int) Math.ceil(steps * per - 1e-9);
        t.moved = steps > 0;
        boolean clear = steps == path.size();
        final int n = steps;
        q.add(() -> say(p, t.name + (clear ? " steps out of the " + gz.gas + " (" + n + " block(s))."
                : " stumbles " + n + " block(s) through the " + gz.gas + ", still in it.")));
        Path.P end = steps > 0 ? path.get(steps - 1) : start;
        if (clear && !t.melee && !t.flees && t.gun != null && t.ammo > 0 && t.ap >= shotAp(t) && canShoot(w, end, eyeH, p, t.gun.range))
            q.add(() -> volley(p, s, c, le, t, 0));
        return true;
    }

    /** Works out one raider's turn and queues its steps. */
    private void plan(Player p, Battle.State s, Character c, UUID u) {
        Battle.Target t = s.targets.get(u);
        Entity e = b.pl.getServer().getEntity(u);
        if (t == null || t.dead || !(e instanceof LivingEntity le) || le.isDead()) return;
        Deque<Runnable> q = s.pending;
        if (t.dying()) { q.add(() -> say(p, t.name + " lies dying.")); return; }
        if (t.gaveUp) { q.add(() -> say(p, t.name + " has given up: hands raised, his weapon down.")); return; }
        if (breathEnds(t, s.fight != null ? s.fight.round : s.round)) {   // `04j` §7h: the double dose, and no naloxone reached him
            q.add(() -> { say(p, t.name + " stops breathing for good: the double dose, and no naloxone. Dead."); b.label(le, t); });
            return;
        }
        t.ap = Rules.ap(t.a) + gasOn(le, t)[2] + t.rally;   // a tamer it went mad at ({@link Taming}); riot gas AP −2 (03b §3c; a raider has no mask), inside and after (172)
        t.rally = 0;
        t.ap -= t.apLoss;   // the lightning's or the cold's AP lost last round (09c §2)
        if (t.drowsy) t.ap -= 1;   // `04j` §7h: a dart's dose too small for him
        t.apLoss = 0;
        t.moved = false;
        t.steadied = false;
        t.held = false;
        t.frozen = false;
        if (t.core != null) {   // the 242nd: it burns, it shines, and hurt it runs
            for (String l : Core.turn(t)) q.add(() -> { say(p, l); b.label(le, t); Creatures.play(le, t.asleep ? "lie" : "burn"); });
            if (t.asleep) return;
            if (s.fight != null) for (String l : Core.shine(b.pl, s.fight, t, le)) q.add(() -> say(p, l));
            if (t.flees) t.ap = (int) Math.round(t.ap * t.core.speed());
        }
        // the anomaly he stands in acts on his body each round, whatever he does (09c §2; round 10)
        Zones.Zone az = b.pl.anomalies.at(le.getLocation().add(0, 0.5, 0));
        String inZone = az == null ? "" : az.id;
        if (az != null) {
            Anomalies.Kind k = Anomalies.KINDS.get(az.anomaly);
            boolean centre = az.centre(le.getWorld()).distanceSquared(le.getLocation().add(0, 0.5, 0)) <= 2.25;
            String what;
            if (k.recharge() > 0 && b.pl.zones.round < az.spentUntil) what = "the " + k.name() + " is spent: nothing this round";
            else {
                if (k.recharge() > 0) az.spentUntil = b.pl.zones.round + k.recharge() + 1;
                what = hit(le, t, az, centre);
            }
            q.add(() -> say(p, t.name + " in " + k.name() + ": " + what + "."));
            if (t.dead || t.dying() || t.frozen) return;
        }
        if (t.lostTurn) { t.lostTurn = false; q.add(() -> say(p, t.name + " loses this turn (a critical failure).")); return; }
        if (t.out) {
            if (--t.outRounds < 0) { t.out = false; q.add(() -> { say(p, t.name + " comes to (the turn spent; he still lies)."); b.label(le, t); }); }
            else q.add(() -> say(p, t.name + " is out cold."));
            return;
        }
        int now = s.fight != null ? s.fight.round : s.round;
        if (t.sedatedAt >= 0 && now >= t.sedatedAt) {   // 05d round 7: the dart's sedative has worked: asleep (taken alive)
            t.out = true;
            t.outRounds = 9999;
            t.asleep = true;
            t.sedatedAt = -1;
            q.add(() -> { say(p, t.name + " falls asleep: the dart's sedative. Out of the fight: take " + (t.melee ? "it" : "him") + " alive on the field after it."); b.label(le, t); });
            return;
        }
        if (t.inPit) {   // 05d §7c: the spike pit, "out next turn (all its AP)"
            t.inPit = false;
            t.down = false;
            q.add(() -> { say(p, t.name + " climbs out of the pit (all " + (t.melee ? "its" : "his") + " AP)."); b.label(le, t); });
            return;
        }
        if (t.entangled > 0) {   // 05d round 7: the bolas or the net: the turn goes on tearing free
            int d = 1 + b.rnd.nextInt(100), str = t.a[Rules.S], kind = t.entangled;
            boolean free = Battle.tearsFree(str, d, t.hold);
            if (free) { t.entangled = 0; t.hold = 0; }
            int need = 10 * str - t.hold;
            q.add(() -> say(p, t.name + (free ? " tears free" : " struggles to get free") + (kind == 2 ? " of the net" : "") + " (d100 " + d + (free ? " <= " : " > ") + need + ")."));
            return;
        }
        if (t.down) {   // Fallout 2: standing up costs 3 AP at the start of the turn
            t.ap -= 3;
            t.down = false;
            q.add(() -> { say(p, t.name + " gets up (3 AP)."); b.label(le, t); });
        }
        // the mirage and the echo: his head (round 10: "Raiders inside could get insanity effect")
        if (az != null && (t.machine ? az.anomaly.equals("radio") : az.anomaly.equals("mirage") || az.anomaly.equals("echo")) && episode(p, s, c, le, t, Anomalies.KINDS.get(az.anomaly).name())) return;
        Bodies.wearsOff(t);   // TODO 51: a flash, a fright
        Subdue.fades(t);   // TODO 124
        String broke = morale(t);   // 05 §5 (TODO 25): Fallout 2's run-away level, or blinded, or a leg crippled
        if (broke != null) q.add(() -> say(p, broke));
        if (broke == null && !t.flees && Feats.holdsBack(c, t, b.d100)) { q.add(() -> say(p, t.name + " hesitates before " + p.getName() + " (Presence): nothing this turn.")); return; }   // TODO 59
        if (t.howl > 0 && s.fight != null && s.fight.round - t.howledRound >= HOWL_EVERY && t.ap >= HOWL_AP) howl(s, le, t);   // TODO 77: the howler
        if (leavesGas(t, b.pl.zones.at(le.getEyeLocation())) && leaveGas(p, s, c, le, t, u)) return;   // 172 (a): out of the gas first
        if (Driving.drives(t) && s.fight != null) { Driving.turn(this, p, s, c, le, t, u); return; }   // the 201st: their vehicle drives
        if (t.swarm > 0) { swarm(p, s, c, le, t); return; }   // TODO 77: the hornet swarm, a cloud
        if (t.flying() && t.melee) { flyer(p, s, c, le, t); return; }   // TODO 28: the FPV, the bomber, the recon (no gun)
        if (t.machine && !t.melee && !t.gunWorks()) {   // TODO 28: its gun off, broken or out of rounds: its own melee
            if (!t.armWorks()) { q.add(() -> say(p, t.name + " has nothing left to fight with.")); return; }
            t.melee = true;
            q.add(() -> { say(p, t.name + (t.gunOff ? "'s gun is off" : "'s gun is done") + ": it fights with its " + t.attack + "."); b.label(le, t); });
        }
        if (t.swims) { Waters.turn(this, p, s, c, le, t, u); return; }   // TODO 94: out of the water at him
        if (t.digs && (t.under || t.beastOf == null) && Burrow.turn(this, p, s, c, le, t, u)) return;   // TODO 77: the Krtek, from below
        if (t.melee || t.flees) { beast(p, s, c, le, t, u, inZone); return; }   // a broken gunman runs as the hunted animal does
        Ready rd = ready(le, t, u, q, m -> say(p, m));   // his gun seen to (dropped, broken, jammed, empty)
        if (rd == Ready.KNIFE) { beast(p, s, c, le, t, u, inZone); return; }
        if (rd == Ready.NONE) return;
        if (b.pl.anomalies.hidden(p.getLocation(), le.getLocation())) {   // the player inside a blind spot: unseen (09c §2)
            q.add(() -> say(p, t.name + " cannot see you (a blind spot hides you): he waits."));
            return;
        }

        Location at = le.getLocation();
        World w = at.getWorld();
        Path.P start = new Path.P(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        double eyeH = le.getEyeHeight();
        if (t.held) q.add(() -> say(p, t.name + " is held where he stands: he cannot move."));
        else if ((t.legsOff || t.fixed) && !canShoot(w, start, eyeH, p, t.gun.range)) {   // TODO 28: a turret, or its legs off
            q.add(() -> say(p, t.name + (t.fixed ? " has no shot at you from where it stands." : " cannot move (its legs are off) and has no shot at you.")));
            return;
        }
        else if (t.flying() && !canShoot(w, start, eyeH, p, t.gun.range)) {   // TODO 28: the rifle drone flies to a shot (the table's move)
            List<Vector> way = Drones.flight(le.getLocation().toVector(), Drones.over(p.getLocation().toVector()), t.drone.move(), v -> airy(w, v));
            int n = way.size();
            for (int i = 0; i < way.size(); i++)
                if (canShoot(w, new Path.P(way.get(i).getBlockX(), way.get(i).getBlockY(), way.get(i).getBlockZ()), eyeH, p, t.gun.range)) { n = i + 1; break; }
            for (int i = 0; i < n; i++) { Vector v = way.get(i); q.add(() -> flyTo(le, v, p)); }
            if (n > 0) { t.moved = true; final int nn = n; q.add(() -> say(p, t.name + " flies " + nn + " block(s) toward a shot at you.")); }
        }
        else if (!canShoot(w, start, eyeH, p, t.gun.range)) {
            if (t.mortar > 0 && t.drone != null && t.drone.mortar() != null && t.ap >= MORTAR_AP && le.getLocation().distance(p.getLocation()) <= Drones.MORTAR_RANGE
                    && spotted(s.fight, t, p, true)) {   // TODO 28: the tracked drone's mortar over the cover, at one its recon sees
                q.add(() -> mortar(p, s, c, le, t));
                return;
            }
            Set<Path.P> taken = taken(s, u, p);
            notice(le, t);   // the tells he sees: he walks round those, into the others
            Path.World world = new Path.World() {
                public boolean canStand(int x, int y, int z) {
                    Block f = w.getBlockAt(x, y, z);
                    return f.isPassable() && f.getRelative(0, 1, 0).isPassable() && f.getRelative(0, -1, 0).getType().isSolid()
                            && !taken.contains(new Path.P(x, y, z)) && !avoids(t, inZone, w, x, y, z);
                }
                public boolean free(int x, int y, int z) { return w.getBlockAt(x, y, z).isPassable(); }
            };
            List<Path.P> path = Path.find(world, start, (x, y, z) -> canShoot(w, new Path.P(x, y, z), eyeH, p, t.gun.range), SEARCH);
            if (path == null) { if (s.fight != null) t.noWay = s.fight.round; q.add(() -> say(p, t.name + " finds no way to get a shot at you.")); return; }
            if (t.stance == 1) { t.ap -= 2; t.stance = 0; q.add(() -> say(p, t.name + " stands up to move (2 AP).")); }
            double per = Rules.stepAp(t.stance, t.legCrippled ? 1 : 0, false);
            int steps = (int) Math.floor(t.ap / per + 1e-9);
            if (Math.ceil(path.size() * per - 1e-9) <= t.ap - shotAp(t)) steps = path.size();
            steps = Math.max(0, Math.min(steps, path.size()));
            // an anomaly he has not noticed on his way: he walks into it and his move ends there (09c §1.7, round 10)
            Zones.Zone into = null;
            for (int i = 0; i < steps && into == null; i++) {
                Path.P cell = path.get(i);
                Zones.Zone z2 = b.pl.anomalies.at(new Location(w, cell.x() + 0.5, cell.y() + 0.5, cell.z() + 0.5));
                if (z2 != null && !z2.id.equals(inZone)) { into = z2; steps = i + 1; }
            }
            Battle.Trap sprung = null;   // 05d §7c: a trap of the party's on his way
            if (into == null) { int[] cut = trapCut(p, s, t, path, steps); steps = cut[0]; sprung = cut[1] >= 0 ? s.fight.traps.get(cut[1]) : null; }
            for (int i = 0; i < steps; i++) {
                Path.P to = path.get(i);
                q.add(() -> moveTo(le, to, p));
            }
            if (sprung != null) { Battle.Trap tr = sprung; q.add(() -> b.spring(p, s, tr, le, t)); }
            if (steps > 0) {
                t.ap -= (int) Math.ceil(steps * per - 1e-9);
                t.moved = true;
                final int n = steps;
                final boolean walkedIn = into != null;
                q.add(() -> say(p, t.name + " moves " + n + " block(s)" + (n < path.size() && !walkedIn ? ", toward a shot at you" : "") + "."));
            }
            if (into != null) {
                final Zones.Zone ez = into;
                final Path.P back = steps >= 2 ? path.get(steps - 2) : start;
                q.add(() -> say(p, t.name + " walks into an anomaly: " + enter(le, t, ez, back, p) + "."));
            }
        }
        if (t.moved && t.ap >= shotAp(t) + 1) { t.ap -= 1; t.steadied = true; q.add(() -> say(p, t.name + " steadies himself (1 AP).")); }
        if (t.ap >= shotAp(t) && t.ammo > 0) q.add(() -> volley(p, s, c, le, t, 0));
    }

    // ------------------------------------------------------------------ TODO 42: his burst and his rocket
    /**
     * TODO 42 (Fallout 2's AI, fallout2-ce's `_ai_pick_hit_mode`, the area-attack mode "be_careful", the commonest one of the game's
     * hostile people): he fires his gun's burst when the burst's to-hit is at least this, else single shots [the friend check below].
     */
    static final int BURST_SURE = 50;

    static boolean burstPicked(int burstChance) { return burstChance >= BURST_SURE; }

    /** His burst with the gun in his hands: the gun's own, else fast fire by his Guns ({@link Battle#fastFire}: the 209th), or null. */
    static Battle.Mode burstMode(Battle.Target t) {
        Battle.Mode own = burstMode(t.gun);
        return own != null || t.melee ? own : Battle.fastFire(t.gun, t.skill);
    }

    /** A gun's own burst mode (more than one round, not aimed), or null. */
    static Battle.Mode burstMode(Battle.Weapon w) {
        if (w == null || w.melee()) return null;
        for (Battle.Mode m : w.modes) if (m.ammo() > 1 && !m.aimed()) return m;
        return null;
    }

    /**
     * Fallout 2's `_combat_safety_invalidate_weapon` for an explosive: the blast radius he minds, less his shortfall of Intelligence under 5
     * (a dull one does not see the danger), never below 0.
     */
    static int mindedRadius(int radius, int intelligence) { return Math.max(0, radius - Math.max(0, 5 - intelligence)); }

    /**
     * The same check: his rocket is safe unless he stands within the minded radius of where it bursts, or another of his side stands closer
     * to it than that radius (Fallout 2's two comparisons, `<=` for himself, `<` for a friend).
     */
    static boolean rocketSafe(int minded, double selfDist, Collection<Double> friendDists) {
        if (selfDist <= minded) return false;
        for (double d : friendDists) if (d < minded) return false;
        return true;
    }

    /**
     * His attacks one at a time, as Fallout 2's AI makes them (`_ai_attack`): each picks its mode as he fires ({@link #burstPicked}, by
     * the to-hit from where he stands now), pays its AP and queues the next while his AP and rounds last; with 2 AP left after firing he
     * crouches [the crouch mine]. A rocket he would catch himself in, or one of his own, he holds [holding mine; Fallout 2 steps away].
     */
    void volley(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, int fired) {
        boolean can = b.inBattle(p) && !t.dead && !t.dying() && !t.down && !t.out && !t.frozen && !t.jammed && !t.dropped && !t.broken
                && !Combat.broken(t.gunHealth) && t.ammo > 0 && !t.melee;
        if (can) {
            Battle.Mode m = t.gun.modes.get(0), burst = burstMode(t);
            if (burst != null && t.ap >= burst.ap() && burstPicked(chanceNow(p, s, c, le, t, burst))) m = burst;
            if (Battle.fusion(t.gun) && t.heat.mustCool(Battle.roundNow(s), Battle.heatCap(t.gun))) {   // TODO 81: his fusion gun must cool: he holds his fire
                if (fired == 0) say(p, t.name + " holds " + (t.machine ? "its" : "his") + " fire: the " + t.gun.name + " must cool (heat "
                        + t.heat.percent(Battle.roundNow(s), Battle.heatCap(t.gun)) + " %).");
            } else if (t.ap >= m.ap()) {
                if (t.gun.blastMax > 0 && !rocketSafe(mindedRadius(Combat.GRENADE_RADIUS, t.a[Rules.I]), le.getLocation().distance(p.getLocation()), ownSide(s, le, t, p.getLocation()))) {
                    say(p, t.name + " holds his fire: you are too near for his rocket (" + (le.getLocation().distance(p.getLocation()) <= Combat.GRENADE_RADIUS ? "it would burst on him" : "one of his own stands by you") + ").");
                } else {
                    final Battle.Mode one = t.gun.modes.get(0);
                    Battle.Weapon two = atHim(p, s, c, le, t, LeftHand.near(le, p), m == burst ? burst : null);
                    if (two == null) { t.ap -= m.ap(); shoot(p, s, c, le, t, m); }
                    else LeftHand.both(t, two, () -> shoot(p, s, c, le, t, one), () -> other(p, s, c, le, t));
                    final int n = fired + 1;
                    if (t.ap >= shotAp(t) && t.ammo > 0 && !t.dead) { s.pending.addFirst(() -> volley(p, s, c, le, t, n)); return; }
                    fired = n;
                }
            }
        }
        if (fired > 0 && t.ap >= 2 && t.stance == 0 && !t.dead && !t.down && b.inBattle(p)) {
            t.ap -= 2;
            t.stance = 1;
            say(p, t.name + " crouches (2 AP: AC +2, his shots +5).");
            b.label(le, t);
        }
    }

    /** 300: the weapon his other hand strikes this player with too, if that does more ({@link LeftHand#second}). */
    private Battle.Weapon atHim(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, double dist, Battle.Mode burst) {
        return LeftHand.second(t, dist, true, burst, burst == null ? 0 : chanceNow(p, s, c, le, t, burst), () -> chanceNow(p, s, c, le, t, t.gun.modes.get(0)), () -> Combat.toHit(swing(p, s, c, le, t)).chance(), c.dtAt(Rules.Part.TORSO, "Normal"), c.drAt(Rules.Part.TORSO, "Normal"));
    }

    /** ... and its attack. */
    private void other(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        if (!b.inBattle(p)) return;
        if (!t.melee) shoot(p, s, c, le, t, t.gun.modes.get(0)); else if (reaches(le.getLocation(), p, t)) bite(p, s, c, le, t);
    }

    /** The distances from where his rocket would burst to the others of his side still in the fight. */
    private List<Double> ownSide(Battle.State s, LivingEntity le, Battle.Target t, Location boom) {
        List<Double> d = new ArrayList<>();
        for (Map.Entry<UUID, Battle.Target> en : s.targets.entrySet()) {
            Battle.Target o = en.getValue();
            if (o == t || o.dead || o.escaped || o.ally || o.group != t.group) continue;
            Entity e = b.pl.getServer().getEntity(en.getKey());
            if (e instanceof LivingEntity ol && ol.getWorld().equals(boom.getWorld())) d.add(ol.getLocation().distance(boom));
        }
        return d;
    }

    /** The to-hit of a shot in this mode from where he stands now (his shot's own terms, {@link #aim}). */
    int chanceNow(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, Battle.Mode m) {
        return Combat.toHit(aim(p, s, c, le, t, m)).chance();
    }

    // ------------------------------------------------------------------ TODO 28: the drones (05d-MACHINES §2), AI-flown
    /** A mortar round's AP [mine, EXAMPLE: a launcher's 6]. */
    static final int MORTAR_AP = 6;
    /** How high over his feet a flying creature strikes from (TODO 77) [mine]: at his chest, within a strike's reach. */
    static final double STING_HEIGHT = 1.0;
    /** TODO 77: an allergic one stung takes this many times the venom (`09d` §1: *"an allergic one in danger"*) [mine, EXAMPLE]. */
    static final int ALLERGY = 3;

    /**
     * TODO 77, THE HORNET SWARM (RULED 12-02: *"yes for the hornet swarms idea (smaller hornets)"*; `09d` §1): no figure but a cloud. Smoke
     * round it drives it off (it leaves the fight); else it drifts its {@code drone.move} blocks onto him and stings everyone of the fight
     * within its radius ({@link #stings}) [mine, EXAMPLE].
     */
    /**
     * TODO 77, THE HOWLER (round 7, Marek: *"great, I agree"*; `09d` §1: *"a bark that stuns like a flashbang"*): its howl as a
     * flashbang (03b §3c) on everyone of the fight within its {@code howl}: the flashbang's ears (ringing within 5, an eardrum roll within
     * 2) and, unless his ears are covered (earplugs, muffs) or deaf-proof, {@value #HOWL_LOSS} AP less next turn (the shock's way);
     * {@value #HOWL_AP} AP, again after {@value #HOWL_EVERY} rounds [mine, EXAMPLE].
     */
    static final int HOWL_AP = 3, HOWL_EVERY = 3, HOWL_LOSS = 3;

    private void howl(Battle.State s, LivingEntity le, Battle.Target t) {
        t.ap -= HOWL_AP;
        t.howledRound = s.fight.round;
        Battle.Fight f = s.fight;
        s.pending.add(() -> {
            if (t.dead || t.dying() || le.isDead()) return;
            Location mid = le.getLocation();
            Battle.cosmetic(() -> mid.getWorld().playSound(mid, org.bukkit.Sound.ENTITY_WOLF_ANGRY_GROWL, 3f, 0.5f));
            for (Player q : b.players(f)) {
                Battle.State qs = b.state(q);
                if (qs == null || !q.getWorld().equals(mid.getWorld())) continue;
                double d = q.getLocation().distance(mid);
                if (d > t.howl + 0.5) continue;
                Character qc = b.pl.character(q);
                boolean covered = qc.earProtection() > 0 || qc.deafProof();
                String ears = qc.flashbang(d, b.rnd);
                if (!covered) qs.apLoss = Math.max(qs.apLoss, HOWL_LOSS);
                String log = t.name + " howls (" + HOWL_AP + " AP): a blast of sound like a flashbang" + (covered ? "; your ears are covered, it does "
                        + "not stun you" : "; stunned: AP -" + HOWL_LOSS + " next turn") + (ears.isEmpty() ? "" : "; " + ears) + ".";
                Log.send(q, Component.text(log, NamedTextColor.RED));
                if (b.inBattle(q)) b.show(q, qs, qc, covered ? "the howl" : "stunned by the howl");
            }
        });
    }

    /** TODO 77: whether smoke drives this swarm off: the hornets' yes, the bats' no (they find their way by echo; RULED 12-02, `09d` §1). */
    static boolean smokeDrives(Battle.Target t) { return t.swarm > 0 && !t.echo; }

    /** TODO 77: the % that any of {@code bites} bites carries rabies when each does at {@code pct} % (one roll for the round's bites). */
    static double rabiesPct(double pct, int bites) { return bites <= 0 ? 0 : 100 * (1 - Math.pow(1 - pct / 100, bites)); }

    /** TODO 77 (12-04): a cloud's bites a round: its AP ÷ its attack's AP, thinned by the share of its bats still in it (at least 1). */
    static int cloudBites(Battle.Target t) {
        int n = Math.max(1, t.ap / Math.max(1, t.attackAp));
        return t.cloud ? Math.max(1, (int) Math.round(n * Math.max(0, t.hp) / (double) Math.max(1, t.hpMax))) : n;
    }

    /** TODO 77: the bats' colony has streamed past and is gone once the fight's round is past its {@code leaves} (0 = it stays). */
    static boolean gone(Battle.Target t, int round) { return t.leaves > 0 && round > t.leaves; }

    private void swarm(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        Deque<Runnable> q = s.pending;
        if (smokeDrives(t) && b.pl.zones.gasNear(le.getLocation(), "smoke", t.swarm) != null) {
            q.add(() -> { say(p, b.driveOff(le, t, "the smoke").trim()); b.checkOver(p, s, c); });
            return;
        }
        if (s.fight != null && gone(t, s.fight.round)) {
            q.add(() -> {
                if (t.cloud && t.fallen > 0) {   // TODO 77 (12-04): its fallen stay on the floor, one body to butcher
                    t.dead = true;
                    say(p, "The " + t.name + " streams past you and out of the roost; " + t.fallen + " dead bats lie on the floor.");
                } else {
                    b.driveOff(le, t, "its flight");
                    say(p, "The " + t.name + " streams past you and out of the roost: it is gone.");
                }
                b.checkOver(p, s, c);
            });
            return;
        }
        World w = le.getWorld();
        Vector at = le.getLocation().toVector(), aim = p.getLocation().toVector().add(new Vector(0, STING_HEIGHT, 0));   // onto him
        List<Vector> way = at.distance(aim) < 0.5 ? List.of() : Drones.flight(at, aim, t.drone == null ? 6 : t.drone.move(), v -> airy(w, v) || v.distance(aim) < 1);
        for (Vector v : way) q.add(() -> flyTo(le, v, p));
        q.add(() -> stings(p, s, c, le, t));
    }

    /**
     * The swarm's stings where it hangs: everyone of the fight within its radius gets its AP ÷ its attack's AP stings, each its damage
     * through the DT and DR of the part it lands on (a sealed suit keeps them all out), the venom of each in that part (an allergic one
     * {@value #ALLERGY} times the venom); the pain and the wound as one hit, no knockback (a cloud does not push).
     */
    private void stings(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        if (!b.inBattle(p) || t.escaped || t.dead || le.isDead()) return;
        Location mid = le.getLocation();
        Battle.cosmetic(() -> mid.getWorld().spawnParticle(Particle.DUST, mid, 60, t.swarm / 2, 0.6, t.swarm / 2, 0,
                new Particle.DustOptions(org.bukkit.Color.fromRGB(60, 40, 10), 0.6f)));
        int n = cloudBites(t);
        boolean anyone = false;
        for (Player q : s.fight != null ? b.players(s.fight) : List.of(p)) {
            Location at = q.getLocation().add(0, 1, 0);
            Battle.State qs = b.state(q);
            if (qs == null || !at.getWorld().equals(mid.getWorld()) || at.distance(mid) > t.swarm + 0.5) continue;
            anyone = true;
            Character qc = b.pl.character(q);
            double reach = Rules.reach(Battle.MAN_HEIGHT, Battle.MAN_HEIGHT, qs.stance(), true);
            int total = 0, through = 0;
            List<String> venom = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                Rules.Part part = Rules.strikePart(360 * b.rnd.nextDouble(), false, false, reach, qs.stance(), b.rnd.nextDouble());
                int raw = t.minDmg + b.rnd.nextInt(t.maxDmg - t.minDmg + 1);
                int d = Combat.damage(raw, 1, 0, 0, qc.dtAt(part, "Normal"), qc.drAt(part, "Normal"), false);
                if (d <= 0) continue;
                through++;
                total += d;
                if (t.venom && !qc.dead) {
                    String v = Poison.bite(qc, Poison.part(part), d * (qc.allergic() ? ALLERGY : 1), b.rnd, t.name);
                    if (!v.isEmpty()) venom.add(v.trim());
                }
            }
            if (t.rabies > 0 && through > 0 && !qc.dead) {   // TODO 77: the bats' bites (rabies: the European bat lyssaviruses [real]), one roll
                String v = Diseases.expose(qc, "Rabies", rabiesPct(t.rabies, through), false, false, b.rnd);
                if (!v.startsWith("!") && !v.contains("already")) venom.add("Bitten by bats: " + v.trim());
            }
            String verb = t.attack == null || t.attack.isEmpty() ? "stings" : t.attack;
            StringBuilder log = new StringBuilder(t.name).append(" engulfs you: ").append(n).append(" ").append(verb).append(", ").append(through)
                    .append(through == n ? "" : " (the rest stopped by what you wear)").append(through > 0 ? ", " + total + " HP" : "")
                    .append(qc.allergic() && through > 0 ? ". YOU ARE ALLERGIC: " + ALLERGY + " times the venom" : "").append(".");
            if (total > 0) b.hitPlayer(q, qs, qc, q.getLocation(), total, Combat.critEffects(Rules.Part.TORSO, 0, qc.attrs(false)), false, 0, log, "cut");
            for (String v : venom) Log.send(q, Component.text(v, NamedTextColor.DARK_GREEN));
            Log.send(q, Component.text(log.toString(), NamedTextColor.RED));
            if (b.inBattle(q)) b.show(q, qs, qc, through > 0 ? "stung " + through + " times" : "the stings did not get through");
        }
        if (!anyone) say(p, t.name + " hums round the place: nobody inside it.");
    }

    /**
     * A player its side sees through its recon drone (05d §2: it *"sees from above"*, *"a spotter for artillery"*): one of its group, a
     * recon drone when {@code reconOnly}, else any of them (the mortar's spotter), perceives him.
     */
    boolean spotted(Battle.Fight f, Battle.Target t, Player q, boolean reconOnly) {
        if (f == null || t == null) return false;
        for (Map.Entry<UUID, Battle.Target> en : f.targets.entrySet()) {
            Battle.Target o = en.getValue();
            if (o == t || o.group != t.group || !o.inFight() || o.ally != t.ally || o.linkLost) continue;   // TODO 28: a cut-off recon sees for nobody
            if (reconOnly && (o.drone == null || !o.drone.spotter())) continue;
            Entity oe = b.pl.getServer().getEntity(en.getKey());
            if (oe instanceof LivingEntity ol && ol.getWorld().equals(q.getWorld()) && b.perceives(o, ol, q)) return true;
        }
        return false;
    }

    /** Air a flyer can be in: its block and the one above passable. */
    private static boolean airy(World w, Vector v) {
        return w.getBlockAt(v.getBlockX(), v.getBlockY(), v.getBlockZ()).isPassable() && w.getBlockAt(v.getBlockX(), v.getBlockY() + 1, v.getBlockZ()).isPassable();
    }

    /** One block of a drone's flight, facing another figure (TODO 28: the hunter's). */
    private void flyAt(LivingEntity le, Vector v, LivingEntity o) {
        if (le.isDead()) return;
        Location l = new Location(le.getWorld(), v.getX(), v.getY(), v.getZ());
        Vector look = o.getLocation().toVector().subtract(v).setY(0);
        if (look.lengthSquared() > 1e-9) l.setDirection(look);
        le.teleport(l);
    }

    /** One block of a drone's flight, facing the player. */
    private void flyTo(LivingEntity le, Vector v, Player p) {
        if (le.isDead()) return;
        Location l = new Location(le.getWorld(), v.getX(), v.getY(), v.getZ());
        Vector look = p.getLocation().toVector().subtract(v).setY(0);
        if (look.lengthSquared() > 1e-9) l.setDirection(look);
        le.teleport(l);
    }

    /** The to-hit of a drone's own attack at the player (a dive, a drop, a mortar round): his own shot's terms from this distance. */
    private Combat.ToHit plainHit(Player p, Battle.State s, Character c, Battle.Target t, int blocks, int range) {
        Combat.Shot sh = new Combat.Shot();
        sh.skill = t.skill + t.led;
        sh.blocks = Math.max(1, blocks);
        sh.perception = t.a[Rules.P];
        sh.strength = t.a[Rules.S];
        sh.blind = t.blind;
        sh.part = Rules.Part.TORSO;
        sh.lightLevel = Battle.lit(p.getEyeLocation().getBlock().getLightLevel(), t.beam, sh.blocks, Battle.lamp(p) > 0);   // the 114th: lamps
        sh.targetAc = c.agilityAc() + Laurels.stanceAc(c, s) + c.armourAc() + Battle.cosAc(s);   // TODO 98: a CoS weapon held
        sh.targetProne = s.stance() == 2;
        sh.range = range;
        sh.spotted = spotted(s.fight, t, p, true);   // spotting (Marek 11-30)
        CosWear.near(sh, s, c, blocks);   // TODO 52
        return Combat.toHit(sh);
    }

    /** Where a blast lands: on him when it hit, else {@code off} blocks away in a random direction. */
    private Location landing(Player p, boolean hit, int off) {
        Location at = p.getLocation().toBlockLocation();
        if (hit || off <= 0) return at;
        double a = b.rnd.nextDouble() * 2 * Math.PI;
        return at.add(Math.round(Math.cos(a) * off), 0, Math.round(Math.sin(a) * off));
    }

    /** A blast of his on the party ({@code Battle.explode}); his own side caught in it is not the party's doing. */
    private void blast(Player p, Battle.State s, Character c, Location boom, LivingEntity direct, StringBuilder log, int lo, int hi) {
        Map<Battle.Target, boolean[]> was = new HashMap<>();
        for (Battle.Target o : s.targets.values()) was.put(o, new boolean[]{o.touched, o.byParty});
        b.explode(p, s, c, boom, direct, 0, log, lo, hi);
        was.forEach((o, f) -> { o.touched = f[0]; o.byParty = f[1]; });
    }

    /** The end of a drone's attack: the log to him, the line to the others, the hotbar. */
    private void told(Player p, Battle.State s, Character c, Battle.Target t, StringBuilder log, String result) {
        Log.send(p, Component.text(log.toString(), NamedTextColor.RED));
        others(p, t.name + " at " + p.getName() + ": " + result.replace(" you", " " + p.getName()) + ".");
        if (b.inBattle(p)) b.show(p, s, c, result);
    }

    /**
     * A drone with no gun, its turn (the table's kinds): the FPV flies at the player and, reaching him, dives and bursts (the rocket's
     * blast, the drone spent); the bomber flies over him and drops its grenades while its AP last; the recon keeps {@link Drones#STANDOFF}
     * blocks off and watches (its side sees him: {@link #spotted}). Each flies the table's blocks a turn in a straight line at
     * {@link Drones#HOVER}, stopping at a wall [the flight and the dive's roll mine, EXAMPLE]. A FLYING CREATURE (TODO 77, the giant hornet)
     * flies to a block off him at his chest ({@link #STING_HEIGHT}) and, there, strikes from above while its AP last (the flight costs none).
     */
    private void flyer(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        Deque<Runnable> q = s.pending;
        if (t.held) { q.add(() -> say(p, t.name + " is held where it hovers.")); return; }
        if (b.pl.anomalies.hidden(p.getLocation(), le.getLocation())) { q.add(() -> say(p, t.name + " cannot find you (a blind spot hides you).")); return; }
        World w = le.getWorld();
        Vector at = le.getLocation().toVector(), him = p.getLocation().toVector();
        if (!t.machine && t.flees) { flyOff(p, s, c, le, t); return; }   // TODO 77: a flying creature that breaks flies off
        if (!t.machine) {   // TODO 77 (RULED 12-02: the giant hornets, *"big enough to shoot"*): a flying creature flies in and strikes from above
            Vector side = at.clone().subtract(him).setY(0);
            side = side.lengthSquared() < 1e-9 ? new Vector(1, 0, 0) : side.normalize();
            Vector aim = him.clone().add(side).add(new Vector(0, STING_HEIGHT, 0));   // a block off him, at his chest
            List<Vector> way = at.distance(aim) < 0.5 ? List.of() : Drones.flight(at, aim, t.drone.move(), v -> airy(w, v));
            for (Vector v : way) q.add(() -> flyTo(le, v, p));
            Vector end = way.isEmpty() ? at : way.get(way.size() - 1);
            if (reaches(new Location(w, end.getX(), end.getY(), end.getZ()), p, t)) {
                int attacks = Math.max(0, t.ap / t.attackAp);
                for (int i = 0; i < attacks; i++) q.add(() -> bite(p, s, c, le, t));
                t.ap -= attacks * t.attackAp;
            } else { final int n = way.size(); q.add(() -> say(p, t.name + " flies " + n + " block(s) toward you.")); }
            return;
        }
        if (t.drone.dive()) {
            Vector aim = p.getLocation().add(0, p.getHeight() / 2, 0).toVector();
            List<Vector> way = Drones.flight(at, aim, t.drone.move(), v -> airy(w, v) || v.distance(aim) < 1.5);
            boolean reaches = !way.isEmpty() && way.get(way.size() - 1).distance(aim) < 1.5;
            for (Vector v : way) q.add(() -> flyTo(le, v, p));
            if (reaches) q.add(() -> dive(p, s, c, le, t));
            else { final int n = way.size(); q.add(() -> say(p, t.name + " flies " + n + " block(s) at you.")); }
            return;
        }
        if (t.bombs > 0) {
            List<Vector> way = Drones.flight(at, Drones.over(him), t.drone.move(), v -> airy(w, v));
            for (Vector v : way) q.add(() -> flyTo(le, v, p));
            Vector end = way.isEmpty() ? at : way.get(way.size() - 1);
            if (Drones.overhead(end, him)) q.add(() -> drop(p, s, c, le, t));
            else { final int n = way.size(); q.add(() -> say(p, t.name + " flies " + n + " block(s) toward you.")); }
            return;
        }
        if (t.drone.spotter()) {
            Vector back = at.clone().subtract(him).setY(0);
            back = back.lengthSquared() < 1e-9 ? new Vector(1, 0, 0) : back.normalize();
            Vector post = Drones.over(him.clone().add(back.multiply(Drones.STANDOFF)));
            List<Vector> way = at.distance(post) < 1.5 ? List.of() : Drones.flight(at, post, t.drone.move(), v -> airy(w, v));
            for (Vector v : way) q.add(() -> flyTo(le, v, p));
            q.add(() -> say(p, t.name + (way.isEmpty() ? " hovers" : " flies " + way.size() + " block(s)") + (b.perceives(t, le, p)
                    ? ", watching you: its side sees where you are." : ", looking for you.")));
            return;
        }
        q.add(() -> say(p, t.name + " has nothing left to fight with: it hovers."));
    }

    /**
     * A flying creature that breaks (its run-away level, blinded, or the eagle-owl with what it snatched, TODO 77) flies straight away
     * from him its move a turn at its height, and is gone at the battle map's edge (Marek 11-27: *"yes, only escaped at the map
     * edge."*), with none {@link #GONE} blocks from everyone; what it snatched goes with it [mine, EXAMPLE]. Found with the eagle-owl:
     * a breaking flyer (the giant hornet under its run-away level) had kept striking.
     */
    private void flyOff(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        Deque<Runnable> q = s.pending;
        World w = le.getWorld();
        Vector at = le.getLocation().toVector(), him = p.getLocation().toVector();
        Vector away = at.clone().subtract(him).setY(0);
        away = away.lengthSquared() < 1e-9 ? new Vector(1, 0, 0) : away.normalize();
        List<Vector> way = Drones.flight(at, at.clone().add(away.multiply(t.drone.move())), t.drone.move(), v -> airy(w, v));
        for (Vector v : way) q.add(() -> {
            if (le.isDead()) return;
            Location l = new Location(w, v.getX(), v.getY(), v.getZ());
            Vector look = v.clone().subtract(him).setY(0);   // its back to him
            if (look.lengthSquared() > 1e-9) l.setDirection(look);
            le.teleport(l);
        });
        final int n = way.size();
        q.add(() -> {
            if (!b.inBattle(p) || t.dead || t.dying() || t.escaped) return;
            Location l = le.getLocation();
            String with = t.snatched == null ? "" : " with your " + Items.title(Items.id(t.snatched));
            if (gone(t, l.getBlockX(), l.getBlockZ(), nearest(s, p, l))) {
                t.escaped = true;
                say(p, t.name + " flies off" + with + ": GONE" + (t.snatched == null ? "." : ", and your thing with it."));
                le.remove();
                b.checkOver(p, s, c);
            } else say(p, t.name + (n == 0 ? " beats its wings, hemmed in" : " flies " + n + " block(s) away") + with + ".");
        });
    }

    /** The FPV's dive (the table: *"flies into the target and explodes (one use)"*): its skill at point-blank; a miss bursts a block or two off. */
    private void dive(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        if (!b.inBattle(p) || t.dead || t.dying() || t.stopped) return;
        Combat.ToHit th = plainHit(p, s, c, t, 1, 2);
        StringBuilder fate = new StringBuilder();
        Combat.Roll r = Feats.against(s, c, Combat.roll(th.chance(), Rules.critChance(t.a, 0), 0, t.a[Rules.L], 0, b.jinxed(c), b.d100), b.d100, fate);
        boolean hit = r.hit() && !r.critFail();
        StringBuilder log = new StringBuilder(t.name).append(" dives at you. To hit ").append(th.chance()).append(" %. Rolled ").append(r.d100()).append(fate)
                .append(hit ? ": HIT: it bursts on you." : ": MISS: it bursts beside you.");
        t.dead = true;   // spent in its own blast
        t.hp = 0;
        Battle.cosmetic(() -> le.setGravity(true));
        blast(p, s, c, landing(p, hit, 1 + b.rnd.nextInt(2)), hit ? p : null, log, t.minDmg, t.maxDmg);
        if (!b.inBattle(p)) { Log.send(p, Component.text(log.toString(), NamedTextColor.RED)); return; }
        b.label(le, t);
        told(p, s, c, t, log, hit ? "the FPV drone burst on you" : "the FPV drone burst beside you");
    }

    /**
     * The bomber's drop (the table: 2-4 frag grenades): its skill from its height, a throw's distance; a miss lands Fallout 2's 1 to
     * distance / 2 blocks off; one grenade a drop, its attack's AP each, the next queued while its AP and grenades last.
     */
    private void drop(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        if (!b.inBattle(p) || t.dead || t.dying() || t.stopped || t.bombs <= 0 || t.ap < t.attackAp) return;
        int height = (int) Math.max(1, Math.round(le.getLocation().getY() - p.getLocation().getY()));
        Combat.ToHit th = plainHit(p, s, c, t, height, 10);
        Combat.Roll r = Combat.roll(th.chance(), Rules.critChance(t.a, 0), 0, t.a[Rules.L], 0, b.jinxed(c), b.d100);
        boolean hit = r.hit() && !r.critFail();
        t.bombs--;
        t.ap -= t.attackAp;
        StringBuilder log = new StringBuilder(t.name).append(" drops a grenade on you from ").append(height).append(" blocks (").append(t.attackAp)
                .append(" AP). To hit ").append(th.chance()).append(" %. Rolled ").append(r.d100()).append(hit ? ": HIT: it bursts on you." : ": MISS: it bursts beside you.");
        blast(p, s, c, landing(p, hit, Combat.grenadeScatter(height, (lo, hi) -> lo + b.rnd.nextInt(hi - lo + 1))), hit ? p : null, log, t.minDmg, t.maxDmg);
        if (!b.inBattle(p)) { Log.send(p, Component.text(log.toString(), NamedTextColor.RED)); return; }
        if (t.bombs == 0) log.append(" It has dropped its last grenade.");
        told(p, s, c, t, log, hit ? "a grenade on you" : "a grenade beside you");
        if (t.bombs > 0 && t.ap >= t.attackAp && !t.dead) s.pending.addFirst(() -> drop(p, s, c, le, t));
    }

    /**
     * The tracked drone's mortar (the table: a 60 mm mortar, *"indirect, beyond sight with a spotter: 20-45 blast"*): at a player its
     * side's recon drone sees (the recon *"a spotter for artillery"*), over any cover; its skill at that distance; a miss lands 1 to distance / 2 blocks off; held when its own side or itself
     * would be in the blast (as a rocket, {@link #rocketSafe}) [the roll and the AP mine, EXAMPLE].
     */
    private void mortar(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        if (!b.inBattle(p) || t.dead || t.dying() || t.stopped || t.mortar <= 0) return;
        if (!rocketSafe(mindedRadius(Combat.GRENADE_RADIUS, t.a[Rules.I]), le.getLocation().distance(p.getLocation()), ownSide(s, le, t, p.getLocation()))) {
            say(p, t.name + " holds its mortar: one of its own stands by you.");
            return;
        }
        int dist = (int) Math.max(1, Math.round(le.getLocation().distance(p.getLocation())));
        Combat.ToHit th = plainHit(p, s, c, t, dist, Drones.MORTAR_RANGE);
        Combat.Roll r = Combat.roll(th.chance(), Rules.critChance(t.a, 0), 0, t.a[Rules.L], 0, b.jinxed(c), b.d100);
        boolean hit = r.hit() && !r.critFail();
        t.mortar--;
        t.ap -= MORTAR_AP;
        int[] m = t.drone.mortar();
        StringBuilder log = new StringBuilder(t.name).append(" fires its mortar at you over the cover, ").append(dist).append(" blocks (").append(MORTAR_AP)
                .append(" AP; its recon sees you). To hit ").append(th.chance()).append(" %. Rolled ").append(r.d100()).append(hit ? ": HIT: it bursts on you." : ": MISS: it bursts nearby.");
        Sfx.at(le.getLocation(), "explosion");
        blast(p, s, c, landing(p, hit, Combat.grenadeScatter(dist, (lo, hi) -> lo + b.rnd.nextInt(hi - lo + 1))), hit ? p : null, log, m[0], m[1]);
        if (!b.inBattle(p)) { Log.send(p, Component.text(log.toString(), NamedTextColor.RED)); return; }
        told(p, s, c, t, log, hit ? "a mortar round on you" : "a mortar round near you");
    }

    // ------------------------------------------------------------------ the anomalies (09c; round 10)
    /*
     * Marek 11-23, `09b` round 10, verbatim: *"raiders walking into anomalies - it should happen and they should get affected by the
     * anomaly."* · *"Raiders inside could get insanity effect."* A raider sees an anomaly's tell as a person would in a fight (09c §1.2,
     * §1.7): d100 ≤ 10 × his Perception, once an anomaly a fight; the blind spot never. He walks round the ones he noticed and into the
     * others, and his move ends there; walking in, its first hit (Lucky Escape 2 × Luck % jerks him back); at the start of each of his
     * turns inside, its round. His body has no sheet: Normal damage through his DT and DR, the rest whole; no Pain, Hypothermia or thirst
     * [the raider's forms mine, EXAMPLE; the dice 09c §2's].
     */
    /** The tells he sees, among the anomalies within his search. */
    /**
     * Morale per creature (05 §5, RULED 11-14: Fallout 2's AI packets, `combat_ai.cc`; TODO 25, 0.120.0): at the start of its turn a
     * figure with a run-away level breaks and runs when its HP falls below that share of its maximum (75 / 60 / 40 / 25 %, by its
     * statblock's {@code run_away} [EXAMPLE]) or when it is blinded or a leg is crippled (F2's hurt_too_much); never at 0. Running, it
     * goes as the hunted animal does: away from the party, out at the map's edge. The news, or null.
     */
    static String morale(Battle.Target t) {
        if (t.flees || t.runAway <= 0 || t.dead || t.dying()) return null;
        boolean low = t.hp < t.runAway / 100.0 * t.hpMax;
        if (!low && (!t.blind || t.dazzled) && !t.legCrippled) return null;
        t.flees = true;
        return t.name + " breaks and runs (" + (low ? "HP " + t.hp + " of " + t.hpMax + ", under its " + t.runAway + " %"
                : t.blind ? "blinded" : "a leg crippled") + ")";
    }

    void notice(LivingEntity le, Battle.Target t) {
        Location me = le.getLocation();
        for (Zones.Zone z : b.pl.zones.list) {
            if (z.anomaly.isEmpty() || !z.world.equals(me.getWorld().getName()) || t.noticed.contains(z.id) || t.missed.contains(z.id)) continue;
            if (z.centre(me.getWorld()).distanceSquared(me) > SEARCH * SEARCH) continue;
            boolean saw = !z.anomaly.equals("blind") && 1 + b.rnd.nextInt(100) <= 10 * t.a[Rules.P];
            (saw ? t.noticed : t.missed).add(z.id);
        }
    }

    /** A cell inside an anomaly he noticed (and is not already in): he will not step there. */
    boolean avoids(Battle.Target t, String inZone, World w, int x, int y, int z) {
        if (t.noticed.isEmpty()) return false;
        Zones.Zone a = b.pl.anomalies.at(new Location(w, x + 0.5, y + 0.5, z + 0.5));
        return a != null && !a.id.equals(inZone) && t.noticed.contains(a.id);
    }

    /** Walking in (09c §1.5): Lucky Escape at 2 × Luck % (he jerks back to where he came from), else its first hit. */
    String enter(LivingEntity le, Battle.Target t, Zones.Zone z, Path.P back, Player p) {
        Anomalies.Kind k = Anomalies.KINDS.get(z.anomaly);
        if (t.dead) return k.name();
        int d = 1 + b.rnd.nextInt(100), luck = t.a[Rules.L];
        if ((k.hurts() || k.recharge() > 0) && d <= 2 * luck) {
            moveTo(le, back, p);
            return k.name() + ", LUCKY ESCAPE (d100 " + d + " ≤ 2 × Luck " + luck + "): he jerks back out of it";
        }
        boolean centre = z.centre(le.getWorld()).distanceSquared(le.getLocation().add(0, 0.5, 0)) <= 2.25;
        if (k.recharge() > 0) {
            if (b.pl.zones.round < z.spentUntil) return k.name() + " (spent: nothing happens)";
            z.spentUntil = b.pl.zones.round + k.recharge() + 1;
        }
        return k.name() + ": " + hit(le, t, z, centre);
    }

    private int harm(LivingEntity le, Battle.Target t, int raw, boolean normal, StringBuilder log) {
        int dmg = normal ? Combat.damage(raw, 1, 0, 0, t.dt, t.dr, false) : raw;
        b.hurt(le, t, dmg, Combat.critEffects(Rules.Part.TORSO, 0, t.a), false, 0, log);
        return dmg;
    }

    /** What an anomaly does to a raider's body, once (09c §2's dice). Returns what happened. */
    String hit(LivingEntity le, Battle.Target t, Zones.Zone z, boolean centre) {
        Random rnd = b.rnd;
        StringBuilder log = new StringBuilder();
        Location mid = z.centre(le.getWorld());
        String what = switch (z.anomaly) {
            case "throw" -> {
                int d = harm(le, t, Anomalies.dice(rnd, 3, 10), true, log);
                if (!t.dead) { t.down = true; t.stance = 0; b.knockback(mid, le, Anomalies.dice(rnd, 2, 6), log); b.label(le, t); }
                yield "the throw hurls him, " + d + " HP, knocked down";
            }
            case "pull" -> {
                if (!centre) {
                    Vector to = mid.toVector().subtract(le.getLocation().toVector()).setY(0);
                    if (to.lengthSquared() > 1e-6) {
                        Location l = le.getLocation().add(to.normalize());
                        if (l.getBlock().isPassable() && l.clone().add(0, 1, 0).getBlock().isPassable()) le.teleport(l);
                    }
                    int d = 1 + rnd.nextInt(100), need = 10 * t.a[Rules.S];
                    t.held = d > need;
                    yield "the pull drags him a block toward its heart; " + (t.held ? "held (Strength, d100 " + d + " > " + need + ")" : "he tears free (Strength, d100 " + d + " ≤ " + need + ")");
                }
                t.held = true;
                yield "crushed at the pull's heart, " + harm(le, t, Anomalies.dice(rnd, 2, 10), true, log) + " HP";
            }
            case "lightning" -> {
                Battle.cosmetic(() -> le.getWorld().strikeLightningEffect(le.getLocation()));
                t.apLoss = 4;
                yield "lightning, " + harm(le, t, Anomalies.dice(rnd, 4, 8), false, log) + " HP, AP −4 next turn";
            }
            case "heat" -> "the heat, " + harm(le, t, Anomalies.dice(rnd, 2, 10), false, log) + " HP";
            case "acid" -> "the acid fog on his skin, " + harm(le, t, 2 * Anomalies.dice(rnd, 1, 6), false, log) + " HP";
            case "time" -> {
                t.frozen = true;
                if (t.bleeding > 0) { t.hp = -t.a[Rules.E] - 1; t.dead = true; b.label(le, t); yield "six hours pass for his body in a round: he bleeds out, dead"; }
                yield "six hours pass for his body in a round: he stands frozen";
            }
            case "cold" -> { t.apLoss = Math.max(t.apLoss, 2); yield "the cold numbs him, AP −2 next turn"; }
            case "growth" -> {
                int d = 1 + rnd.nextInt(100);
                if (d <= t.skill) yield "he tears free of the growth (Athletics " + t.skill + ", d100 " + d + ")";
                t.held = true;
                yield "held by the growth (d100 " + d + "): the thorns, " + harm(le, t, Anomalies.dice(rnd, 1, 6), true, log) + " HP";
            }
            case "lift" -> {
                t.held = true;
                Battle.cosmetic(() -> le.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 40, 0, false, false)));
                yield "the lift raises him, he hangs and cannot move";
            }
            case "magnet" -> "the magnet tugs at his gun: −30 to hit from inside";
            case "blind" -> "blind inside, unseen from outside";
            case "radio" -> "his radio wakes and blares";
            case "echo" -> "day D's voices all round him";
            case "mirage" -> "figures move round him that are not there";
            default -> "";
        };
        return what + (log.length() == 0 ? "" : " (" + log.toString().trim() + ")");
    }

    /**
     * His head in the mirage or the echo (round 10: *"Raiders inside could get insanity effect"*): at the start of his turn d100 ≤ 10 ×
     * Perception − 20 keeps it (the PCs' −20); else one of the glowing one's episodes (03b §7b), for this turn [the use mine, EXAMPLE].
     * Returns true when his turn is spent.
     */
    private boolean episode(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, String where) {
        Deque<Runnable> q = s.pending;
        if (t.machine) return tangled(p, s, c, le, t, where);
        int need = 10 * t.a[Rules.P] - 20, d = 1 + b.rnd.nextInt(100);
        if (d <= need) { q.add(() -> say(p, t.name + " keeps his head in " + where + " (Perception, d100 " + d + " ≤ " + need + ").")); return false; }
        String head = t.name + " loses his head in " + where + " (Perception, d100 " + d + " > " + need + "): ";
        switch (b.rnd.nextInt(6)) {
            case 0 -> q.add(() -> say(p, head + "he freezes, staring at nothing (his turn lost)."));
            case 1 -> {   // flees: up to 4 blocks straight away from the player
                Vector away = le.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                if (away.lengthSquared() < 1e-6) away = new Vector(1, 0, 0);
                away.normalize();
                Location from = le.getLocation();
                int n = 0;
                for (int i = 1; i <= 4; i++) {
                    Location l = from.clone().add(away.clone().multiply(i));
                    Block f = l.getBlock();
                    if (!f.isPassable() || !f.getRelative(0, 1, 0).isPassable() || !f.getRelative(0, -1, 0).getType().isSolid()) break;
                    Path.P to = new Path.P(l.getBlockX(), l.getBlockY(), l.getBlockZ());
                    q.add(() -> moveTo(le, to, p));
                    n++;
                }
                final int fled = n;
                q.add(() -> say(p, head + "he flees from what he sees" + (fled > 0 ? ", " + fled + " block(s)" : ", but has nowhere to go") + "."));
            }
            case 2 -> q.add(() -> turnOn(p, s, c, le, t, head));
            case 3 -> q.add(() -> say(p, head + "he shouts and babbles at the voices (his turn lost; everyone hears where he is)."));
            case 4 -> {
                int n = Math.min(t.ap / shotAp(t), t.ammo);
                t.ammo -= n;
                q.add(() -> { say(p, head + (n > 0 ? "he empties " + n + " shot(s) into figures that are not there." : "he aims at figures that are not there.")); if (n > 0) Sfx.at(le.getLocation(), "pistol.burst"); });
            }
            default -> {
                t.out = true;
                t.outRounds = 0;
                q.add(() -> { say(p, head + "a vision takes him: he drops, out cold (the next turn spent coming to)."); b.label(le, t); });
            }
        }
        return true;
    }

    /** TODO 84: a robot in the radio ghost: 10 x its Intelligence sorts its orders from the dead ones; else it stands, turns on the nearest, or empties its gun. */
    private boolean tangled(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, String where) {
        Deque<Runnable> q = s.pending;
        int need = 10 * t.a[Rules.I], d = 1 + b.rnd.nextInt(100);
        if (d <= need) { q.add(() -> say(p, t.name + " sorts the voices in " + where + " from its orders (Intelligence, d100 " + d + " ≤ " + need + ").")); return false; }
        String head = t.name + " takes orders from " + where + " (Intelligence, d100 " + d + " > " + need + "): ";
        int k = b.rnd.nextInt(3);
        if (k == 0 || t.gun == null) q.add(() -> say(p, head + "it stands and answers a station that is dead (its turn lost)."));
        else if (k == 1) q.add(() -> turnOn(p, s, c, le, t, head));
        else {
            int n = Math.min(t.ap / shotAp(t), t.ammo);
            t.ammo -= n;
            q.add(() -> { say(p, head + (n > 0 ? "it empties " + n + " shot(s) at targets of day D." : "it aims at targets of day D.")); if (n > 0) Sfx.at(le.getLocation(), "pistol.burst"); });
        }
        return true;
    }

    /** The episode's "attacks the nearest, friend or foe": the nearest other raider he can shoot at, if nearer than the player. */
    private void turnOn(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, String head) {
        LivingEntity best = null;
        Battle.Target bt = null;
        double bd = le.getLocation().distanceSquared(p.getLocation());
        for (UUID o : s.dummies) {
            Battle.Target ot = s.targets.get(o);
            Entity oe = b.pl.getServer().getEntity(o);
            if (ot == null || ot == t || ot.dead || !(oe instanceof LivingEntity ole)) continue;
            double dd = le.getLocation().distanceSquared(ole.getLocation());
            if (dd < bd && dd <= t.gun.range * t.gun.range) { bd = dd; best = ole; bt = ot; }
        }
        if (best == null) { say(p, head + "he turns on the nearest: you."); shoot(p, s, c, le, t); return; }
        if (t.ammo <= 0) { say(p, head + "he turns on " + bt.name + ", but his gun is empty."); return; }
        t.ammo--;
        Sfx.at(le.getLocation(), shotSound(t));
        int d = 1 + b.rnd.nextInt(100);
        StringBuilder log = new StringBuilder(head + "he turns his gun on " + bt.name + " (d100 " + d + " vs his " + t.skill + "): ");
        if (d > t.skill) log.append("a miss.");
        else {
            Battle.Weapon w = t.gun;
            Rules.Part at = Battle.lands(bt, best, le.getLocation(), b.rnd);   // TODO 34
            int dmg = Combat.damage(w.minDmg + b.rnd.nextInt(w.maxDmg - w.minDmg + 1), 1, w.ammoDamage, w.ammoPenetration, bt.dtAt(at), bt.drAt(at), false);
            log.append(dmg).append(" HP.");
            b.hurt(best, bt, dmg, Combat.critEffects(Rules.Part.TORSO, 0, bt.a), false, 0, log);
        }
        say(p, log.toString());
    }

    /** Where the others stand (the player, the other raiders): nobody walks into them. */
    Set<Path.P> taken(Battle.State s, UUID me, Player p) {
        Set<Path.P> l = new HashSet<>();
        for (Player q : s.fight == null ? List.of(p) : b.players(s.fight)) {
            Location pl = q.getLocation();
            l.add(new Path.P(pl.getBlockX(), pl.getBlockY(), pl.getBlockZ()));
        }
        for (UUID o : s.dummies) {
            if (o.equals(me)) continue;
            Entity e = b.pl.getServer().getEntity(o);
            if (e != null) { Location x = e.getLocation(); l.add(new Path.P(x.getBlockX(), x.getBlockY(), x.getBlockZ())); }
        }
        l.addAll(Battle.knownTraps(s.fight));   // 05d §7c: the traps they spotted, walked round
        l.addAll(b.wallCells(s.fight));   // 05c §11: a pavise set down stands in the way
        return l;
    }

    /** From this spot: the player within the weapon's range and no block between the two eyes. */
    static boolean canShoot(World w, Path.P at, double eyeH, Player p, int range) {
        Location eye = new Location(w, at.x() + 0.5, at.y() + eyeH, at.z() + 0.5);
        Vector to = p.getEyeLocation().toVector().subtract(eye.toVector());
        double d = to.length();
        if (d > range || d < 1e-6) return d < 1e-6;
        RayTraceResult r = w.rayTraceBlocks(eye, to.normalize(), d, FluidCollisionMode.NEVER, true);
        return r == null;
    }

    /**
     * The party's traps on his way (05d §7c): at each, he spots it (d100 <= 10 x Perception + 1/2 his skill - 1/2 the setter's + its
     * modifier) and stops before it, or walks onto it and it springs (his move ends there). A friend-safe trap never fires on the party.
     * Returns {the steps he takes, the trap's index in the fight or -1}.
     */
    private int[] trapCut(Player p, Battle.State s, Battle.Target t, List<Path.P> path, int steps) {
        if (s.fight == null || s.fight.traps.isEmpty()) return new int[]{steps, -1};
        for (int i = 0; i < steps; i++) {
            Path.P cell = path.get(i);
            Battle.Trap tr = Battle.trapAt(s.fight, cell.x(), cell.y(), cell.z());
            if (tr == null || Snares.knows(tr, t)) continue;   // the 212th: his own people's
            if (tr.known) return new int[]{i, -1};
            int d = 1 + b.rnd.nextInt(100);
            if (Battle.spots(t.a[Rules.P], t.skill, tr.setterSkill, tr.def.spot(), d)) {
                tr.known = true;
                say(p, t.name + " spots " + (tr.owner == null ? "your " : "a ") + tr.def.name() + " and stops short of it.");
                return new int[]{i, -1};
            }
            return new int[]{i + 1, s.fight.traps.indexOf(tr)};
        }
        return new int[]{steps, -1};
    }

    private void moveTo(LivingEntity le, Path.P to, Player p) {
        Location l = new Location(le.getWorld(), to.x() + 0.5, to.y(), to.z() + 0.5);
        l.setDirection(p.getLocation().toVector().subtract(l.toVector()).setY(0));
        Battle.Target who = b.figure(le);
        if (who != null && who.gnaws) Lodge.gnaw(le.getWorld(), to);   // TODO 77
        if (who != null && who.slime > 0) for (Battle.Fight f : b.fights()) if (f.targets.containsValue(who)) { Slime.creep(f, le.getLocation()); break; }   // TODO 77: its trail behind it
        le.teleport(l);
        if (who != null) for (Battle.Fight f : b.fights()) if (f.targets.containsValue(who)) { Spores.step(b, f, l.getBlock(), who.name); break; }   // TODO 77: the puffballs
        Sfx.at(l, "step");
    }

    /** Fallout 2: −10 for each creature in the line of fire. */
    private int inTheWay(Location eye, LivingEntity target, Entity shooter) {
        Vector to = target.getEyeLocation().toVector().subtract(eye.toVector());
        double len = to.length();
        if (len < 1e-6) return 0;
        Vector dir = to.clone().normalize();
        int n = 0;
        for (Entity e : eye.getWorld().getNearbyEntities(eye.clone().add(to.clone().multiply(0.5)), len / 2 + 1, len / 2 + 1, len / 2 + 1)) {
            if (e.equals(shooter) || e.equals(target) || !(e instanceof LivingEntity le) || le.isDead() || Anomalies.figure(e) || target instanceof Player q && b.sameRide(q, e)) continue;
            if (e.getBoundingBox().rayTrace(eye.toVector(), dir, len - 0.3) != null) n += Battle.inTheWayOf(b.figure(e));   // TODO 82: a car in the way its cover
        }
        return n;
    }

    /** One single shot at the player, by the rules the player shoots by. */
    private void shoot(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) { shoot(p, s, c, le, t, t.gun.modes.get(0)); }

    /**
     * His shot's terms from where he stands (the player's own rules, Combat): the distance, his Perception and the gas round him, the
     * anomaly he shoots from, the pollen between them, the player's AC, stance and cover, his move; a burst adds his Strength over the gun's
     * minimum as the player's does (05d round 5).
     */
    private Combat.Shot aim(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, Battle.Mode m) {
        Location at = le.getLocation();
        Location eye = le.getEyeLocation();
        Battle.Weapon w = t.gun;
        Combat.Shot sh = new Combat.Shot();
        sh.skill = t.skill + t.led + m.toHit();
        sh.blocks = Math.max(1, (int) Math.round(eye.distance(p.getEyeLocation())));
        sh.above = at.getY() - p.getLocation().getY();   // the high ground (Marek 11-30)
        sh.spotted = spotted(s.fight, t, p, true);   // his side's recon sees the player (Marek 11-30)
        int[] gas = gasOn(le, t);   // a gas zone around the raider (03b §3c): P and to hit; riot gas 10 minutes after (172)
        sh.perception = t.a[Rules.P] + gas[0];
        sh.strength = t.a[Rules.S];
        sh.minStrength = t.machine ? 0 : w.minStrength;   // OPEN 41 (RULED 11-30: *"robot's built-in weapon - yes, minimum is removed"*)
        sh.weaponPerk = w.perk;
        Battle.steady(sh, w);
        sh.blind = t.blind;
        if (gas[1] != 0) { Zones.Zone z = b.pl.zones.at(eye); sh.extra.put(z != null ? z.gas : "gas", gas[1]); }
        Zones.Zone az = b.pl.anomalies.at(at.clone().add(0, 0.5, 0));   // the anomaly he shoots from (09c §2, round 10)
        if (az != null) switch (az.anomaly) {
            case "magnet" -> sh.extra.put("the magnet", -30);
            case "blind" -> sh.blind = true;
            case "echo" -> sh.skill -= 10;
            default -> { }
        }
        if (m.ammo() > 1 && Battle.recoilBonus(t.a[Rules.S], w) > 0) sh.extra.put("Strength over the minimum", Battle.recoilBonus(t.a[Rules.S], w));
        LeftHand.term(t, sh);   // 300
        Battle.veil(b.pl.zones, eye, p.getEyeLocation(), sh, false);   // the Trhač's pollen hides the player from him too
        sh.part = Rules.Part.TORSO;
        sh.lightLevel = Battle.lit(p.getEyeLocation().getBlock().getLightLevel(), t.beam, sh.blocks, Battle.lamp(p) > 0);   // the 114th: lamps
        sh.targetAc = c.agilityAc() + Laurels.stanceAc(c, s) + c.armourAc() + Battle.cosAc(s);   // TODO 98: a CoS weapon held   // + the armour's AC (05c)
        sh.targetProne = s.stance() == 2;
        sh.obstacles = inTheWay(eye, p, le) + (s.smokeRound == s.round ? 1 : 0)   // 05d round 7: his black-powder smoke hides him
                + b.shieldObscures(p, s, le.getLocation())   // 05c §11: a holed shield in front of him
                + b.wallObscures(p, le.getLocation());   // ... or a holed pavise set down in front of him
        sh.huge = c.tpl().huge();   // the Ent (03b §2d): +15 to hit it, obstacles x 2
        sh.extra.putAll(b.wheels.cover(p, s));   // TODO 82: what he sits in, its speed
        CosWear.near(sh, s, c, at.distance(p.getLocation()));   // TODO 52
        sh.stance = t.stance;
        sh.movePenalty = t.moved && !t.steadied ? t.moveHit : 0;
        sh.range = w.range;
        return sh;
    }

    /**
     * One attack at the player in a mode of his gun: a single shot, a BURST by Fallout 2's spray as the player fires it (one roll; the
     * rounds at the target roll again, +20 on a crit; each round that hits lands by the body's area and goes through its own piece), or a
     * ROCKET that bursts where it lands (on the player if it hit, 1-2 blocks off if not: {@code Battle.explode}, everyone in it).
     */
    void shoot(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, Battle.Mode m) {
        if (!b.inBattle(p) || t.dead || t.dying() || t.down || t.out || t.frozen || t.jammed || t.dropped || t.broken || Combat.broken(t.gunHealth) || t.ammo <= 0) return;
        Location at = le.getLocation();
        if (!canShoot(le.getWorld(), new Path.P(at.getBlockX(), at.getBlockY(), at.getBlockZ()), le.getEyeHeight(), p, t.gun.range)
                || b.pl.anomalies.hidden(p.getLocation(), at)) {
            say(p, t.name + " has lost sight of you.");
            return;
        }
        Location face = at.clone();
        face.setDirection(p.getLocation().toVector().subtract(at.toVector()).setY(0));
        le.teleport(face);
        at = le.getLocation();
        Location eye = le.getEyeLocation();
        Battle.Weapon w = t.gun;
        int rounds = m.ammo() > 1 ? Math.min(m.ammo(), t.ammo) : 1;   // F2: a burst fires what is left when fewer
        boolean burst = rounds > 1;
        Zones.Zone az = b.pl.anomalies.at(at.clone().add(0, 0.5, 0));
        // the jam (05 §9, round 11: raiders too, Marek *"yes, 100%"*): his used gun's condition, the magnet's 1-2 of d6; in a burst the
        // round that sticks: those before it leave the barrel (JA2), the stuck one is lost
        int jamRound = w.skill.equals("Guns") ? Combat.jamAt(t.gunHealth / w.maxHealth, rounds, b.d100, az != null && az.anomaly.equals("magnet") ? 2 : 0) : -1;   // a bow does not jam
        if (jamRound == 0) {
            t.jammed = true;
            t.ammo--;
            t.gunHealth = Math.max(1, t.gunHealth - Combat.WEAR_PER_ROUND);
            Sfx.at(eye, "pistol.empty");
            say(p, t.name + "'s gun JAMS (condition " + Math.round(t.gunHealth / w.maxHealth * 100) + " %): the round sticks; he will try to clear it.");
            b.label(le, t);
            return;
        }
        int shots = jamRound < 0 ? rounds : jamRound, spent = jamRound < 0 ? rounds : jamRound + 1;
        Combat.Shot sh = aim(p, s, c, le, t, m);
        Rules.Part called = burst || w.blastMax > 0 ? null : called(t, sh);
        Combat.ToHit th = Combat.toHit(sh);
        again(s.fight, t, null, (x, y) -> { Player q = b.pl.getServer().getPlayer(p.getUniqueId()); if (q != null) shoot(q, s, c, x, t, m); });
        StringBuilder fate = new StringBuilder();
        Combat.Roll theirs = Combat.roll(th.chance(), Rules.critChance(t.a, 0), Combat.partTerm(sh.part, sh.aimed, sh.blocks), t.a[Rules.L], 0, b.jinxed(c), b.d100), r = Feats.against(s, c, theirs, b.d100, fate);   // TODO 58, 59
        boolean evaded = theirs.hit() && !r.hit();
        Tape.fell(r);
        t.ammo -= spent;
        if (Battle.fusion(w) && spent > 0) t.heat.fired(spent * Battle.drawOf(w), Battle.roundNow(s), Battle.heatCap(w));   // TODO 81: his fusion gun's heat
        double cf = Combat.conditionDamage(t.gunHealth / w.maxHealth);
        t.gunHealth = Math.max(1, t.gunHealth - Combat.WEAR_PER_ROUND * spent);
        if (jamRound > 0) t.jammed = true;   // the burst stops at the round that sticks
        Sfx.at(eye, burst ? "pistol.burst" : shotSound(t));
        Vector dir = p.getEyeLocation().toVector().subtract(eye.toVector());
        double len = dir.length();
        dir.normalize();
        for (double k = 0.6; k < len; k += 0.5) le.getWorld().spawnParticle(Particle.CRIT, eye.clone().add(dir.clone().multiply(k)), 1, 0, 0, 0, 0);
        StringBuilder log = new StringBuilder(t.name).append(w.skill.equals("Bows") ? " looses an arrow at you, " : w.blastMax > 0 ? " fires a rocket at you, "
                : burst ? " fires a burst of " + shots + " at you, " : called != null ? " AIMS at your " + called.label + " and fires, " : " fires at you, ").append(sh.blocks).append(" blocks (").append(LeftHand.told(t, m.ap() + (called != null ? 1 : 0))).append("). To hit ").append(th.chance()).append(" % =");
        th.terms().forEach((k, v) -> log.append(" ").append(k.equals("skill") ? w.skill + " " + v : Battle.sign(v) + " " + k));
        log.append(". Rolled ").append(r.d100()).append(r.d100() >= 100 ? " (a 100 always misses)" : "").append(fate).append(": ");
        String result;
        if (r.critFail()) {
            Combat.Failure f = Combat.critFailure(Capers.misfortune(b, le.getLocation(), r.degree()), Combat.fireWeapon(w.damageType));
            String what = f.names().isEmpty() ? "nothing worse than a miss" : String.join(", ", f.names());
            log.append("HIS CRITICAL FAILURE (degree ").append(r.degree()).append("): ").append(what).append(".");
            failure(p, s, c, le, t, f, log);
            Sfx.at(le.getLocation(), "crit.fail");
            Narrator.fumble(le.getLocation(), f, false);
            result = t.name + ": critical failure";
        } else if (w.blastMax > 0) {   // TODO 42: his rocket bursts where it lands, as the player's does (Battle: on him if it hit, 1-2 blocks off if not)
            Location boom = p.getLocation().toBlockLocation();
            if (!r.hit()) boom.add(b.rnd.nextInt(5) - 2, 0, b.rnd.nextInt(5) - 2);
            log.append(r.hit() ? (r.crit() ? "CRITICAL HIT" : "HIT") + ": it bursts on you." : "MISS: it bursts beside you.");
            result = r.hit() ? "his rocket hit you" : "his rocket missed you";
            Map<Battle.Target, boolean[]> was = new HashMap<>();   // his own side caught in it: not the party's doing
            for (Battle.Target o : s.targets.values()) was.put(o, new boolean[]{o.touched, o.byParty});
            b.spare = Battle.smartName(w.name) ? Battle.FOES : 0;   // the 147th: a smart rocket spares his own side
            try { b.explode(p, s, c, boom, r.hit() ? p : null, r.crit() ? r.degree() : 0, log, w.blastMin, w.blastMax, w.damageType, true); }
            finally { b.spare = 0; }
            was.forEach((o, f) -> { o.touched = f[0]; o.byParty = f[1]; });
            if (!b.inBattle(p)) { Log.send(p, Component.text(log.toString(), NamedTextColor.RED)); return; }
        } else {
            int hits;
            String spray = "";
            Battle.SprayLines sl = null;
            int[] sprayHits = null;
            if (burst) {   // TODO 42: Fallout 2's spray (Combat.spray): the rounds at you, the centre's misses on through you, the side lines
                sl = Battle.sprayLines(eye, p, w.range, le, x -> x instanceof Player q ? b.stands(q) : s.targets.containsKey(x.getUniqueId()) && !s.targets.get(x.getUniqueId()).dead);
                int[] chance = new int[sl.bodies().size()];
                Arrays.fill(chance, th.chance());   // the others' own to-hit taken as yours [mine: F2 works each one's out]
                sprayHits = Combat.spray(shots, r.crit(), sl.lines(), chance, b.d100);
                hits = sprayHits[0];
                if (evaded) hits = sprayHits[0] = 0;   // TODO 58
                int others = 0;
                for (int i = 1; i < sprayHits.length; i++) others += sprayHits[i];
                spray = " " + hits + " of the " + shots + " round(s) hit you" + (others > 0 ? ", " + others + " others" : "") + ", "
                        + (shots - hits - others) + " flew wide.";
            } else hits = r.hit() ? 1 : 0;
            if (hits == 0) {
                log.append(burst ? "the burst misses you." : "MISS.").append(spray);
                String body = b.wheels.stops(p, s, r.d100(), th.chance(), (int) Math.round((w.minDmg + b.rnd.nextInt(Math.max(1, w.maxDmg - w.minDmg + 1))) * cf));   // TODO 82
                log.append(body);
                result = t.name + " missed you";
                Sfx.at(p.getLocation(), "bullet.miss");
                // TODO 87 (RULED 11-30): his missed shot flies on through you; the first on its line its roll allows takes it, his own
                // side too (F2); his to-hit at a player his aim at him, at one of his own the shot's [mine: F2 works each one's out]
                LivingEntity x = burst || w.maxDmg <= 0 || !body.isEmpty() ? null : b.strayShot(eye, p, le, w, s,
                        y -> y instanceof Player q && b.state(q) != null ? Combat.toHit(aim(q, b.state(q), b.pl.character(q), le, t, m)).chance() : th.chance());
                if (x != null) {
                    log.append(" The missed shot flies on.");
                    b.catches(x, s, t.name + "'s missed shot at " + p.getName() + " hits you:", at, w, 1, cf, w.ammoDamage, w.ammoPenetration, false, log);
                    result += ": it flies on into " + (x instanceof Player q ? q.getName() : s.targets.get(x.getUniqueId()).name);
                }
            } else {
                StringBuilder ach = new StringBuilder();   // TODO 114: Dragon-Blood Tattoo, Axe in the Back
                int deg = Achievements.critOn(c, s, r.crit() ? Laurels.shielded(p, c, le.getEyeLocation(), r.degree(), ach) : 0, Achievements.unperceived(p, s, le.getLocation()), ach);
                boolean crit = deg > 0;
                Rules.Part struck = called != null ? called : b.landsOn(p, s, at);   // the 247th: an unaimed one where it lands, its crit too
                double mult = Combat.critMultiplier(struck, deg);
                log.append(crit ? "CRITICAL HIT, degree " + deg + " (x" + Txt.f(mult) + ")" : "HIT").append(ach).append(spray);
                if (burst) log.append(" You:");
                int total = b.roundsOnPlayer(p, s, c, at, w, hits, cf, struck, crit, deg, log);
                result = (crit ? "CRIT on you, " : "hit, ") + total + " HP" + (hits > 1 ? " (" + hits + " rounds)" : "");
            }
            if (sprayHits != null)   // the others on the lines: the party's players and his own side (no crit on them, F2; not the party's doing)
                for (int i = 1; i < sprayHits.length && b.inBattle(p); i++)
                    if (sprayHits[i] > 0)
                        b.catches(sl.bodies().get(i), s, t.name + "'s burst at " + p.getName() + " catches you:", at, w, sprayHits[i], cf, w.ammoDamage,
                                w.ammoPenetration, false, log);
        }
        if (jamRound > 0 && b.inBattle(p)) {
            log.append(" His gun JAMS after ").append(shots).append(" round(s) (condition ").append(Math.round(t.gunHealth / w.maxHealth * 100)).append(" %).");
            b.label(le, t);
        }
        Log.send(p, Component.text(log.toString(), NamedTextColor.RED));
        others(p, t.name + " fires at " + p.getName() + ": " + result.replace(" you", " " + p.getName()) + ".");
        if (b.inBattle(p)) b.show(p, s, c, result);
    }

    private void others(Player p, String text) {
        Battle.Fight f = b.fightOf(p);
        if (f != null) for (Player q : b.players(f)) if (!q.equals(p)) Log.send(q, Component.text(text, NamedTextColor.RED));
    }

    // ------------------------------------------------------------------ the creatures (09d round 2: the world map's encounters)
    /** A hunted animal is gone ONLY AT THE BATTLE MAP'S EDGE (Marek 11-27: *"yes, only escaped at the map edge."*); off a battle map (the
     *  demo, no edge) this far from every player [mine]. */
    static final int GONE = 40;

    /** Got away: at the edge of its battle map, or, with none, {@link #GONE} blocks from everyone. */
    static boolean gone(Battle.Target t, int x, int z, double nearest) { return t.field != null ? edge(t, x, z) : nearest >= GONE - 1e-9; }

    /** Within a block of the battle map's edge. */
    static boolean edge(Battle.Target t, int x, int z) {
        var f = t.field;
        return f != null && (x <= f.getMinX() + 1 || x >= f.getMaxX() - 2 || z <= f.getMinZ() + 1 || z >= f.getMaxZ() - 2);
    }

    /** The distance to the nearest player of the fight. */
    double nearest(Battle.State s, Player p, Location at) {
        double d = Double.MAX_VALUE;
        for (Player q : s.fight == null ? List.of(p) : b.players(s.fight))
            if (q.getWorld().equals(at.getWorld())) d = Math.min(d, q.getLocation().distance(at));
        return d;
    }

    /**
     * A creature's turn [the form mine, EXAMPLE, after Fallout 2's simplest AI]: a HUNTED one that is not hostile runs from the party
     * and is gone at the map's edge ({@link #gone}); a hostile one walks to the nearest spot within its reach of the player and
     * attacks while its AP last (its attack's AP each), keeping the AP for one attack when the walk allows it.
     */
    private void beast(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, UUID u, String inZone) {
        Deque<Runnable> q = s.pending;
        if (b.pl.anomalies.hidden(p.getLocation(), le.getLocation())) { q.add(() -> say(p, t.name + " cannot find you (a blind spot hides you).")); return; }
        if (t.held) { q.add(() -> say(p, t.name + " is held where it stands.")); return; }
        if (t.machine && !t.armWorks()) { q.add(() -> say(p, t.name + " has nothing left to strike with.")); return; }   // TODO 28
        Location at = le.getLocation();
        World w = at.getWorld();
        Path.P start = new Path.P(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        Set<Path.P> taken = taken(s, u, p);
        notice(le, t);
        boolean gnaws = t.gnaws && (Arena.use != null || Arena.WORLD.equals(w.getName()));   // TODO 77: the dam beaver goes through wood
        Path.World world = new Path.World() {
            private boolean open(Block f) { return f.isPassable() || gnaws && Lodge.gnawable(f.getType()); }
            public boolean canStand(int x, int y, int z) {
                Block f = w.getBlockAt(x, y, z);
                return open(f) && open(f.getRelative(0, 1, 0)) && f.getRelative(0, -1, 0).getType().isSolid()
                        && !taken.contains(new Path.P(x, y, z)) && !avoids(t, inZone, w, x, y, z);
            }
            public boolean free(int x, int y, int z) { return open(w.getBlockAt(x, y, z)); }
        };
        double per = Rules.stepAp(0, t.legCrippled ? 1 : 0, false);
        int can = (int) Math.floor(t.ap / per + 1e-9);
        if (t.flees) {
            double now = nearest(s, p, at);
            if (gone(t, start.x(), start.z(), now)) {
                t.escaped = true;
                q.add(() -> { say(p, t.name + " slips away (the edge of the map)."); le.remove(); b.checkOver(p, s, c); });
                return;
            }
            double want = now + Math.max(2, can);
            List<Path.P> path = Path.find(world, start, (x, y, z) -> {   // away: the edge only where it is farther from them than now
                double d = nearest(s, p, new Location(w, x + 0.5, y, z + 0.5));
                return d >= want || edge(t, x, z) && d > now;
            }, SEARCH);
            if (path == null) path = Path.find(world, start, (x, y, z) -> nearest(s, p, new Location(w, x + 0.5, y, z + 0.5)) > now + 1, SEARCH);
            if (path == null || path.isEmpty()) { q.add(() -> say(p, t.name + " is cornered.")); return; }
            int steps = Math.min(can, path.size());
            int[] cut = trapCut(p, s, t, path, steps);   // 05d §7c: a pit or a snare on the way it runs (the hunters' trick)
            steps = cut[0];
            for (int i = 0; i < steps; i++) { Path.P to = path.get(i); q.add(() -> away(le, to, p)); }
            if (cut[1] >= 0) { Battle.Trap tr = s.fight.traps.get(cut[1]); q.add(() -> b.spring(p, s, tr, le, t)); }
            t.ap -= (int) Math.ceil(steps * per - 1e-9);
            final int n = steps;
            final boolean caught = cut[1] >= 0;
            q.add(() -> {
                Location l = le.getLocation();
                if (caught) say(p, t.name + " runs " + n + " block(s) into your trap.");
                else if (gone(t, l.getBlockX(), l.getBlockZ(), nearest(s, p, l))) {
                    t.escaped = true;
                    say(p, t.name + " runs " + n + " block(s) and GETS AWAY.");
                    le.remove();
                    b.checkOver(p, s, c);
                } else say(p, t.name + " runs " + n + " block(s) away from you.");
            });
            return;
        }
        if (le.getLocation().distance(p.getLocation()) > t.reach + 1.0) {
            if (t.legsOff || t.fixed) { q.add(() -> say(p, t.name + " cannot move to you (" + (t.fixed ? "it never moves" : "its legs are off") + ").")); return; }   // TODO 28
            List<Path.P> path = Path.find(world, start, (x, y, z) -> reaches(new Location(w, x + 0.5, y, z + 0.5), p, t), SEARCH);
            if (path == null) { if (s.fight != null) t.noWay = s.fight.round; q.add(() -> say(p, t.name + " finds no way to you.")); return; }
            int steps = Math.min(can, path.size());
            if (Math.ceil(path.size() * per - 1e-9) <= t.ap - t.attackAp) steps = path.size();
            int[] cut = trapCut(p, s, t, path, steps);   // 05d §7c: a trap of the party's on its way
            steps = cut[0];
            for (int i = 0; i < steps; i++) { Path.P to = path.get(i); q.add(() -> moveTo(le, to, p)); }
            if (cut[1] >= 0) { Battle.Trap tr = s.fight.traps.get(cut[1]); q.add(() -> b.spring(p, s, tr, le, t)); }
            if (steps > 0) {
                t.ap -= (int) Math.ceil(steps * per - 1e-9);
                t.moved = true;
                final int n = steps;
                final boolean there = steps == path.size();
                q.add(() -> say(p, t.name + " moves " + n + " block(s)" + (there ? " to you" : " toward you") + "."));
            }
        }
        LeftHand.queue(t, q, atHim(p, s, c, le, t, 0, null), () -> bite(p, s, c, le, t), () -> other(p, s, c, le, t));
    }

    /** From this spot the player is within its reach (a step up or down allowed). */
    static boolean reaches(Location from, Player p, Battle.Target t) {
        Location l = p.getLocation();
        double dx = l.getX() - from.getX(), dz = l.getZ() - from.getZ();
        return Math.abs(l.getY() - from.getY()) <= 1.5 && Math.sqrt(dx * dx + dz * dz) <= t.reach + 0.75;
    }

    private void away(LivingEntity le, Path.P to, Player p) {
        Location l = new Location(le.getWorld(), to.x() + 0.5, to.y(), to.z() + 0.5);
        l.setDirection(l.toVector().subtract(p.getLocation().toVector()).setY(0));
        le.teleport(l);
        Sfx.at(l, "step");
    }

    /**
     * ENEMIES AIM, AS FALLOUT 2'S DO (270; Marek, the 247th: *"Yes."*; {@code combat_ai.cc}'s {@code _ai_called_shot}): with 1 AP to spare for it, one attack
     * in so many ({@link #calledEvery}, its AI packets' {@code called_freq}) goes at a part drawn at random, if he is clever enough ({@value #CALLED_WIT} at the
     * normal difficulty: no animal is) and would still hit it {@value #CALLED_LEAST} times in a hundred; else he fires as ever. Never a burst or a rocket.
     * Sets the shot's part and pays the AP; null: not aimed.
     */
    Rules.Part called(Battle.Target t, Combat.Shot sh) {
        if (t.both >= 0 || t.ap < 1 || t.a[Rules.I] < CALLED_WIT || b.rnd.nextInt(calledEvery(t.foe)) != 0) return null;
        Rules.Part x = CALLED[b.rnd.nextInt(CALLED.length)];
        if (x == Rules.Part.TORSO) return null;   // Fallout 2 draws the torso too: that is the shot he had
        sh.part = x;
        sh.aimed = true;
        if (Combat.toHit(sh).chance() < CALLED_LEAST) { sh.part = Rules.Part.TORSO; sh.aimed = false; return null; }
        t.ap -= 1;
        return x;
    }

    static final int CALLED_WIT = 5, CALLED_LEAST = 10;
    static final Rules.Part[] CALLED = {Rules.Part.HEAD, Rules.Part.LEFT_ARM, Rules.Part.RIGHT_ARM, Rules.Part.TORSO, Rules.Part.RIGHT_LEG, Rules.Part.LEFT_LEG, Rules.Part.EYES, Rules.Part.GROIN};

    /** One attack in so many is aimed: a raider 3 (its *Merc Raider*), a soldier or a guard 5 (*Generic Guards*), anybody else 10 (the median of its 187 packets). */
    static int calledEvery(String foe) { return foe == null ? 10 : foe.startsWith("raider") ? 3 : foe.equals("patrol") || foe.equals("league") ? 5 : 10; }

    /** What a figure's own blow is to a heart ({@link Battle#blow} for its limbs): a fist, a kick or a stamp blunt, the pacifier's arm electric. */
    static String blow(Battle.Target t, boolean machine) {
        return machine ? "" : t.attackType.equals("Electrical") ? "electric" : BLUNT.contains(t.attack) ? "blunt" : "";
    }

    static final Set<String> BLUNT = Set.of("punch", "kick", "stomp", "strike", "the butt of an empty gun");

    /** Its blow's terms at the player, as he stands. */
    private Combat.Shot swing(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        Combat.Shot sh = new Combat.Shot();
        sh.melee = true;
        sh.skill = t.skill + t.led;
        LeftHand.term(t, sh);   // 300
        sh.blocks = 1;
        sh.range = t.reach + 1;
        int[] gas = gasOn(le, t);
        sh.perception = t.a[Rules.P] + gas[0];
        sh.strength = t.a[Rules.S];
        sh.blind = t.blind;
        if (gas[1] != 0) sh.extra.put("gas", gas[1]);
        sh.part = Rules.Part.TORSO;
        sh.lightLevel = Battle.lit(p.getEyeLocation().getBlock().getLightLevel(), t.beam, sh.blocks, Battle.lamp(p) > 0);   // the 114th: lamps
        sh.targetAc = c.agilityAc() + Laurels.stanceAc(c, s) + c.armourAc() + Battle.cosAc(s);   // TODO 98: a CoS weapon held
        sh.targetProne = s.stance() == 2;
        sh.huge = c.tpl().huge();
        Battle.Weapon held = b.heldWeapon(p);   // 05d round 5: his guard, a blade or his fists ready (a gun: none)
        if (s.stance() != 2 && !t.fromBelow && (held == null || held.melee())) {   // TODO 77: no guard against the ground
            int g = Battle.guardAc(Battle.weaponSkill(c, held == null ? "Unarmed" : held.skill));   // of two weapons the one in the hand he leads with
            if (g > 0) sh.extra.put("your guard", -g);
        }
        sh.extra.putAll(b.wheels.cover(p, s));   // TODO 82
        CosWear.near(sh, s, c, le.getLocation().distance(p.getLocation()));   // TODO 52
        return sh;
    }

    /** A creature's attack on the player by the rules the player hits by (melee: no distance term; a crit's degree on the part it struck). */
    void bite(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        if (!b.inBattle(p) || t.dead || t.dying() || t.down || t.out || t.frozen || t.escaped) return;
        if (t.snatched != null) return;   // TODO 77: the eagle-owl holds what it snatched: no more strikes, it flies off on its turn
        if (!reaches(le.getLocation(), p, t)) {
            String mount = b.wheels.bitten(p, s, le, t);   // TODO 82: up in a howdah, it bites what carries him
            say(p, mount.isEmpty() ? t.name + " cannot reach you." : mount);
            return;
        }
        if (t.unseen) {   // TODO 77, the ghost dog: *"unseen until it bites"*: it shows itself as it bites
            t.unseen = false;
            Battle.cosmetic(() -> le.setInvisible(false));
            say(p, t.name + " appears at your side: its chameleon skin hid it.");
        }
        Location face = le.getLocation().clone();
        face.setDirection(p.getLocation().toVector().subtract(face.toVector()).setY(0));
        le.teleport(face);
        Combat.Shot sh = swing(p, s, c, le, t);
        Rules.Part called = t.stoop || t.fromBelow ? null : called(t, sh);
        Combat.ToHit th = Combat.toHit(sh);
        StringBuilder fate = new StringBuilder();
        again(s.fight, t, null, (x, y) -> { Player q = b.pl.getServer().getPlayer(p.getUniqueId()); if (q != null) bite(q, s, c, x, t); });
        Combat.Roll r = Feats.against(s, c, Combat.roll(th.chance(), Rules.critChance(t.a, 0), Combat.partTerm(sh.part, sh.aimed, sh.blocks), t.a[Rules.L], 0, b.jinxed(c), b.d100), b.d100, fate);   // TODO 58, 59
        Tape.fell(r);
        Creatures.play(le, Creatures.strike(t));
        StringBuilder log = new StringBuilder(t.name).append(called != null ? " aims at your " + called.label + " (" : " attacks you (").append(t.attack).append(", ").append(LeftHand.told(t, t.attackAp)).append("). To hit ").append(th.chance()).append(" % =");
        th.terms().forEach((k, v) -> log.append(" ").append(k.equals("skill") ? "skill " + v : Battle.sign(v) + " " + k));
        log.append(". Rolled ").append(r.d100()).append(r.d100() >= 100 ? " (a 100 always misses)" : "").append(fate).append(": ");
        String result;
        if (r.critFail()) {
            t.lostTurn = true;
            log.append("ITS CRITICAL FAILURE: it stumbles and loses its next turn.").append(Capers.curse(b, le.getLocation(), t));
            result = t.name + ": critical failure";
        } else if (!r.hit()) {
            log.append("MISS.").append(b.wheels.stops(p, s, r.d100(), th.chance(), t.minDmg + b.rnd.nextInt(Math.max(1, t.maxDmg - t.minDmg + 1))));   // TODO 82
            result = t.name + " missed you";
            Sfx.at(p.getLocation(), "bullet.miss");
        } else {
            StringBuilder ach = new StringBuilder();   // TODO 114: Dragon-Blood Tattoo, Axe in the Back
            int deg = Achievements.critOn(c, s, r.crit() ? r.degree() : 0, Achievements.unperceived(p, s, le.getLocation()), ach);
            boolean crit = deg > 0;
            double base = t.minDmg + b.rnd.nextInt(t.maxDmg - t.minDmg + 1);
            // 04d §1 (TODO 29, RULED 11-28): where it lands, by the body's area seen from its side; a free hand shields the chest;
            // TODO 32 (RULED 11-28 evening): a creature smaller than him reaches only what is below its height
            boolean[] free = b.freeHands(p, s);
            double phi = Rules.bearing(s.faceYaw, p.getLocation().getX(), p.getLocation().getZ(), le.getLocation().getX(), le.getLocation().getZ());
            double reach = t.fromBelow ? s.stance() == 2 ? 1 : Burrow.FROM_BELOW : Rules.reach(le.getHeight(), Battle.MAN_HEIGHT, s.stance(), t.fromAbove);
            Rules.Part at = Rules.strikePart(phi, free[0], free[1], reach, s.stance(), b.rnd.nextDouble());
            if (t.stoop) at = Rules.Part.HEAD;   // TODO 77: the eagle-owl stoops from above at the head (the draw kept: the stream stays)
            if (called != null) at = called;
            Combat.CritEffects fx = Combat.critEffects(at, deg, c.attrs(false), Genes.frame(c), blow(t, false));   // the 247th: the crit of the part it struck
            double mult = Combat.critMultiplier(at, deg);
            StringBuilder onShield = new StringBuilder();   // 05c §11: his shield, if it covers this side
            double raw = t.fromBelow ? base * Math.max(1, mult) : b.shieldTake(p, s, c, le.getLocation(), base * Math.max(1, mult), 0, false, onShield);
            boolean arc = t.attackType.equals("Electrical");   // TODO 28: the pacifier's electric arm, through his Isolation
            boolean fire = t.attackType.equals("Fire");   // TODO 77: the hell dog's breath, through his Fire DT and DR
            String kind = arc ? "Isolation" : fire ? "Fire" : "Normal";
            int dtv = beakDt(t, c, c.dtAt(at, kind), kind);   // TODO 77: the guard goose's steel beak
            int dmg = Combat.damage(raw, 1, 0, 0, dtv, c.drAt(at, kind), fx.bypass());
            if (fire) dmg = Achievements.burning(c, dmg);   // TODO 114: Burning Trousers
            if (!arc && !fire && s.fight != null && s.fight.field != null && Research.plated(c, at)) Research.plate(c, raw, dmg);   // TODO 21
            String wear = c.wearArmour(at, (int) Math.round(raw));
            String slime = t.slime > 0 ? Slime.touch(c, at, t.slime) : "";   // TODO 77: the acid slug
            if (!wear.isEmpty() || !slime.isEmpty()) Items.writeArmour(p, c);
            wear += slime;
            log.append(crit ? "CRITICAL HIT, degree " + deg + " (x" + Txt.f(mult) + ")" : "HIT").append(ach).append(" on your ").append(at.label).append(", ").append(dmg).append(" HP (")
                    .append(t.minDmg).append("-").append(t.maxDmg).append(arc ? " Electrical" : fire ? " Fire" : "").append("; your ").append(arc ? "Isolation " : fire ? "Fire " : "").append("DT ").append(dtv)
                    .append(dtv < c.dtAt(at, kind) ? " (its steel beak halves light armour's " + c.dtAt(at, kind) + ")" : "").append(", DR ")
                    .append(Math.round(c.drAt(at, kind) * 100)).append(" %).").append(onShield).append(wear);
            if (arc && dmg > 0) log.append(b.shockPlayer(p, s, c, dmg, Battle.orElse(p::isInWaterOrRain, () -> false)));   // 05d §2e, TODO 40
            if (fire && dmg > 0) {   // the fire as the flamer's: x3 into Hyperthermia, burning to see (Fallout 2: no harm over time)
                log.append(" ").append(Battle.heat(c, dmg)).append("; you are on fire.");
                s.burning = true;
                Battle.cosmetic(() -> p.setVisualFire(true));
            }
            if (!fx.names().isEmpty()) log.append(" The crit: ").append(String.join(", ", fx.names())).append(".");
            result = (crit ? "CRIT on you, " : "hit, ") + dmg + " HP";
            Sfx.at(p.getLocation(), "knife.flesh");
            if (t.stoop) {   // TODO 77: the eagle-owl's talons at the head
                boolean helmet = c.armour.get("Head") != null;
                log.append(helmet ? " Its talons strike your headgear" + (s.stance() == 2 ? "." : ": the blow throws you down.") : " Its talons rake your eyes.");
                fx = stoop(fx, helmet, s.stance());
            }
            if (t.fromBelow && s.stance() != 2) { log.append(" The ground goes from under you: you fall."); fx = stoop(fx, true, s.stance()); }   // TODO 77: the Krtek
            if (t.snatch && t.snatched == null) {   // TODO 77: and a small thing torn from his pack: it makes off with it
                org.bukkit.inventory.ItemStack took = snatch(p, b.rnd);
                if (took != null) {
                    t.snatched = took;
                    t.snatchedFrom = p.getUniqueId();
                    t.flees = true;
                    s.used.merge("item:" + Items.id(took), 1, Integer::sum);   // gone from the gear he gets back (settleGear), unless it comes back
                    log.append(" It tears your ").append(Items.title(Items.id(took))).append(" from your pack and makes off with it: bring it down before it gets away.");
                }
            }
            // 04b §5: a bite 40 %, a tusk's gore a dirty wound, claws and blades a cut
            b.hitPlayer(p, s, c, le.getLocation(), dmg, fx, crit, deg, log, t.attack.equals("bite") ? "bite" : t.attack.equals("gore") ? "dirty" : "cut", at);
            if (dmg > 0 && t.drags && !c.dead) log.append(Waters.drags(b, p, s, c, le, t));   // TODO 94
            // `09b` §4 (Marek: *"radiation has made them several times bigger"*; 11-24: the small ticks are out, only the giant tick):
            // its bite carries what a tick carries (04b §5)
            if (dmg > 0 && t.name.startsWith("Giant tick")) Diseases.tickBite(c, b.rnd);
            if (dmg > 0 && t.rabies > 0 && !c.dead) {   // TODO 77: a rabid marten's or badger's bite that got through
                String v = Diseases.expose(c, "Rabies", t.rabies, false, false, b.rnd);
                if (!v.startsWith("!") && !v.contains("already")) Log.send(p, Component.text(t.name + "'s bite: " + v.trim(), NamedTextColor.DARK_GREEN));
            }
            if (dmg > 0 && t.venom && !c.dead) {   // 04d §1 (RULED): the attack's roll is the only one that adds poison
                String v = Poison.bite(c, Poison.part(at), dmg, b.rnd, t.name);   // the venom where it struck (a limb's depot)
                if (!v.isEmpty()) Log.send(p, Component.text(v.trim(), NamedTextColor.DARK_GREEN));
            }
            if (r.crit()) Narrator.crit(p.getLocation(), Rules.Part.TORSO, fx, c.female, p);
        }
        Log.send(p, Component.text(log.toString(), NamedTextColor.RED));
        others(p, t.name + " attacks " + p.getName() + ": " + result.replace(" you", " " + p.getName()) + ".");
        if (b.inBattle(p)) b.show(p, s, c, result);
    }

    /** A raider's critical failure: the sheet's combined list, on him. */
    private void failure(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, Combat.Failure f, StringBuilder log) {
        Battle.Weapon w = t.gun;
        if (f.losesAmmo()) { t.ammo = 0; log.append(" His magazine is empty."); }
        if (f.dropsWeapon()) { t.dropped = true; log.append(" He drops his gun."); }
        if (f.weaponDamaged()) {
            t.gunHealth = Combat.damaged(t.gunHealth, w.maxHealth);
            log.append(" His gun is damaged: condition ").append(Math.round(t.gunHealth / w.maxHealth * 100)).append(" %").append(Combat.broken(t.gunHealth) ? ", broken." : ".");
        }
        if (f.weaponDestroyed()) { t.broken = true; log.append(" His gun is destroyed."); }
        if (f.hitsRandom()) {
            List<UUID> others = new ArrayList<>(s.dummies);
            Collections.shuffle(others, b.rnd);
            boolean hit = false;
            for (UUID o : others) {
                Battle.Target ot = s.targets.get(o);
                Entity oe = b.pl.getServer().getEntity(o);
                if (ot == null || ot == t || ot.dead || !(oe instanceof LivingEntity ole)) continue;
                Rules.Part at = Battle.lands(ot, ole, le.getLocation(), b.rnd);   // TODO 34
                int dmg = Combat.damage(w.minDmg + b.rnd.nextInt(w.maxDmg - w.minDmg + 1), 1, w.ammoDamage, w.ammoPenetration, ot.dtAt(at), ot.drAt(at), false);
                log.append(" It hit ").append(ot.name).append(" for ").append(dmg).append(" HP.");
                b.hurt(ole, ot, dmg, Combat.critEffects(Rules.Part.TORSO, 0, ot.a), false, 0, log);
                hit = true;
                break;
            }
            if (!hit) log.append(" The stray round hits nobody.");
        }
        if (f.hurt1d6()) { int d = 1 + b.rnd.nextInt(6); t.hp -= d; log.append(" He takes ").append(d).append(" HP."); }
        if (f.hitsSelf()) {
            int dmg = Combat.damage(w.minDmg + b.rnd.nextInt(w.maxDmg - w.minDmg + 1), 1, w.ammoDamage, w.ammoPenetration, t.dt, t.dr, false);
            t.hp -= dmg;
            log.append(" He shoots himself for ").append(dmg).append(" HP.");
        }
        if (f.knockedDown()) { t.down = true; t.stance = 0; log.append(" He falls."); }
        if (f.crippledArm()) { t.armCrippled = true; log.append(" He cripples an arm."); }
        if (f.onFire()) log.append(" He catches fire.");
        if (f.losesTurn()) { s.pending.clear(); log.append(" His turn is over."); }
        if (t.hp < -t.a[Rules.E]) { t.dead = true; log.append(" Dead."); }
        b.label(le, t);
    }
}
