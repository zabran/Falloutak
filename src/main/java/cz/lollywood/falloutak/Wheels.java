package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import cz.lollywood.falloutak.Production.Drive;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * THE VEHICLES AND THE RIDDEN ANIMALS IN A FIGHT (TODO 82, Lore `09f` §1; the 199th: *"vehicles in battle ... please add that"* · *"raiding animals ... Trhač would be
 * seriously great here"*). What the party travels with ({@link Vehicles#PARTY}) stands behind it on the battle map: a figure of its side that never acts by
 * itself ({@link Battle.Target#wheels}), with its body's HP by its condition (an animal its statblock's).
 * <ul>
 * <li><b>Cover</b> ({@link Drive#cover}): a shot at whoever stands behind it or sits in it is so much worse, and one that misses for that alone strikes the
 * vehicle ({@link #stops}): its body takes it beyond its {@link Drive#dt}.</li>
 * <li><b>Aboard</b> (Q, {@value #BOARD_AP} AP within {@value #REACH} blocks): the first who can handle it drives, the others ride; the driver moves it as he
 * walks, at its own blocks an AP ({@link Drive#pace}, faster than any walker) by his skill ({@link Driving}), and everybody aboard goes with it; each shoots, throws and strikes from it on his own
 * AP, the moving ride as his own movement.</li>
 * <li><b>Running down</b> ({@link #ram}): after {@value #RUN_UP} blocks of run-up, {@value #RAM_AP} AP: the driver's skill against the enemy's AC; the vehicle's
 * {@link Drive#ram} by the run-up, and he lies on the ground; it takes a quarter of it itself.</li>
 * <li><b>Away</b>: at the map's edge everybody aboard is gone at once. A vehicle nobody took away and nobody won the field for stays there, parked.</li>
 * <li><b>Wrecked</b>, everybody aboard is thrown off (prone, {@value #THROWN} HP at most); the animal under a saddle is dead: the herd has one less.</li>
 * </ul>
 * [the numbers mine, EXAMPLE]
 */
final class Wheels {
    static final int BOARD_AP = 2, RAM_AP = 3, RUN_UP = 4, FULL_RUN = 16, THROWN = 6;
    static final double REACH = 3.5, RAM_REACH = 3, RECOIL = 0.25;
    /** Whoever rides so many blocks in a round is harder to hit until his next turn, by the driver's skill ({@link Driving#dodge}) [mine]. */
    static final int FAST = 8;

    final Battle b;

    Wheels(Battle b) { this.b = b; }

    /** His place on one: does he drive, what his flying was before (he sits above the ground by it), the blocks it ran this turn. */
    static final class Seat {
        final UUID on;
        boolean drives, allowed, wasFlying, jolted;
        int run, ranRound = -1, gunRound = -9;
        Location at;
        Seat(UUID on, boolean drives) { this.on = on; this.drives = drives; }
    }

    // ------------------------------------------------------------------ on the field
    static boolean is(Battle.Target t) { return t != null && t.wheels != null; }

    /** The seats a vehicle has in a fight: its own; a cart, a plough or a packed animal takes one who leads it from its box or back. */
    static int seats(Drive d) { return Math.max(1, d.seats); }

    /** The skill he drives it with ({@link Vehicles#hand}: a beast half Pilot, half Biology). */
    static double skill(Character c, Drive d) { return Vehicles.hand(c, d); }

    static boolean canDrive(Character c, Drive d) { return c.skill(Vehicles.skill(d)) >= d.pilot && !c.unconscious() && !c.dead; }

    /** How high its rider sits, in blocks. */
    static double height(Drive d) {
        return "trhac".equals(d.mount) ? 3.2 : !d.mount.isEmpty() ? 1.1 : d.seats >= 10 ? 1.2 : d.draught > 0 || d.motor && d.load >= 3000 ? 1.0 : 0.4;
    }

    /** The figure of a vehicle: an animal's own statblock, or a machine of its {@link Drive#hp} by its condition; it never acts. */
    static Battle.Target figure(Building v, java.util.Random rnd) {
        Drive d = Vehicles.drive(v);
        Battle.Target t;
        Arena.Foe foe = d.mount.isEmpty() ? null : Arena.FOES.get(d.mount);
        if (foe != null) t = Arena.target(foe, v.name, rnd);
        else {
            t = new Battle.Target(v.name, Math.max(1, d.hp), 5, d.dt, 0, new int[]{5, 1, 1, 1, 1, 1, 1}, 0);
            t.machine = true;
            t.hp = (int) Math.max(1, Math.round(t.hpMax * v.condition / 100));
        }
        t.wheels = v;
        t.shooter = false;
        Motors.arm(t, v);   // the 200th: its gun on the mount
        t.ally = true;
        t.paid = true;
        t.byParty = false;
        t.group = Npcs.group(Npcs.Side.PARTY);
        return t;
    }

    /** The party's vehicles onto the field, each behind the players at the nearest place with room; those on rails stay on their line. */
    void deploy(Battle.Fight f, List<Player> party) {
        if (b.pl.production == null || party.isEmpty() || f.demo) return;
        int k = 0;
        for (Building v : Vehicles.with(b.pl.production, Vehicles.PARTY)) {
            Drive d = Vehicles.drive(v);
            if (d.rail > 0 || d.pace <= 0 || v.condition <= 0) continue;
            Player p = party.get(k % party.size());
            Location at = room(p.getLocation(), k++, d);
            Battle.Target t = figure(v, b.rnd);
            LivingEntity e = spawn(at, d, v.name, true);
            t.field = f.field;
            f.dummies.add(e.getUniqueId());
            f.targets.put(e.getUniqueId(), t);
            b.label(e, t);
        }
        if (k > 0) for (Player q : party) q.sendMessage(Component.text("What you travel with stands behind you: get on it (Q, " + BOARD_AP + " AP within "
                + Txt.f(REACH) + " blocks), or keep it between you and them.", NamedTextColor.AQUA));
    }

    /** A place behind him (else beside him) where it can stand, the k-th vehicle farther along. */
    static Location room(Location me, int k, Drive d) {
        Vector fwd = me.getDirection().setY(0);
        if (fwd.lengthSquared() < 1e-9) fwd = new Vector(0, 0, 1);
        fwd.normalize();
        Vector right = new Vector(-fwd.getZ(), 0, fwd.getX());
        int big = d.load >= 1000 || "trhac".equals(d.mount) ? 1 : 0;
        for (int back = 2 + big; back <= 6; back++) for (int side : new int[]{0, 2, -2, 4, -4}) {
            Location at = me.clone().add(fwd.clone().multiply(-back)).add(right.clone().multiply(side + 3 * k));
            for (int dy : new int[]{0, 1, -1, 2, -2}) {
                Block f = at.clone().add(0, dy, 0).getBlock();
                if (f.isPassable() && f.getRelative(0, 1, 0).isPassable() && f.getRelative(0, -1, 0).getType().isSolid())
                    return f.getLocation().add(0.5, 0, 0.5).setDirection(fwd);
            }
        }
        return me.clone();
    }

    /** Its figure: an animal as it is met; a cart or a car an unseen body as wide as it is, wearing a few blocks for its look ({@link #LOOKS}). */
    LivingEntity spawn(Location at, Drive d, String name, boolean ours) {
        org.bukkit.World world = at.getWorld();
        Arena.Foe foe = d.mount.isEmpty() ? null : Arena.FOES.get(d.mount);
        if (foe != null) return Arena.spawn(world, foe, at, name);
        // a ravager's body, 1.95 blocks wide and 2.2 high (never a slime: a dead one falls apart into small ones), at the vehicle's size to be hit
        Entity en = Battle.orElse(() -> world.spawnEntity(at, EntityType.RAVAGER), () -> world.spawnEntity(at, EntityType.PILLAGER));
        LivingEntity e = (LivingEntity) en;
        double size = d.load >= 1000 ? 1.0 : d.load >= 200 ? 0.75 : 0.5;
        Battle.cosmetic(() -> { var a = e.getAttribute(org.bukkit.attribute.Attribute.SCALE); if (a != null) a.setBaseValue(size); });
        if (e instanceof org.bukkit.entity.Mob m) { Battle.cosmetic(() -> m.setAI(false)); Battle.cosmetic(() -> m.setPersistent(false)); }
        Battle.cosmetic(() -> e.setInvisible(true));
        Battle.cosmetic(() -> e.setSilent(true));
        Battle.cosmetic(() -> e.setInvulnerable(true));
        Battle.cosmetic(() -> e.setCollidable(false));
        Battle.cosmetic(() -> e.setRemoveWhenFarAway(false));
        e.customName(Component.text(name, ours ? NamedTextColor.GREEN : NamedTextColor.RED));
        e.setCustomNameVisible(true);
        for (Box x : look(d)) Battle.cosmetic(() -> {
            BlockDisplay bd = world.spawn(at, BlockDisplay.class, y -> {
                y.setBlock(x.of().createBlockData());
                y.setTeleportDuration(3);
                y.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(x.x(), x.y(), x.z()), new org.joml.AxisAngle4f(),
                        new org.joml.Vector3f(x.w(), x.h(), x.l()), new org.joml.AxisAngle4f()));
            });
            looks.computeIfAbsent(e.getUniqueId(), k -> new ArrayList<>()).add(bd.getUniqueId());
        });
        return e;
    }

    /** The displays of each figure's look. */
    private final Map<UUID, List<UUID>> looks = new LinkedHashMap<>();

    /** One block of a look: where its corner is from the figure's feet (x to its left, z ahead) and its size. */
    record Box(Material of, float x, float y, float z, float w, float h, float l) {}

    private static List<Box> wheels(float half, float front, float back, float r, float thick) {
        List<Box> l = new ArrayList<>();
        for (float z : new float[]{front, back}) for (int s : new int[]{-1, 1}) l.add(new Box(Material.BLACK_CONCRETE, s < 0 ? -half - thick / 2 : half - thick / 2, 0, z - r, thick, 2 * r, 2 * r));
        return l;
    }

    /** What it looks like: a cart's boards, a car's body without its roof (the riders see out), a truck, a bicycle's frame. */
    static List<Box> look(Drive d) {
        List<Box> l = new ArrayList<>();
        if (d.motor || d.draught > 0 && d.seats == 4) {   // a car, a tractor, a truck; the horse-drawn car
            float len = d.load >= 3000 ? 5.5f : 4.2f, w = d.load >= 3000 ? 2.2f : 1.7f, r = d.load >= 3000 ? 0.5f : 0.33f;
            Material body = d.seats >= 10 ? Material.GREEN_TERRACOTTA : d.load >= 3000 ? Material.RED_TERRACOTTA : d.fuel_tier == 1 && !d.fuel.equals("Power") ? Material.BROWN_TERRACOTTA : Material.LIGHT_BLUE_TERRACOTTA;
            l.addAll(wheels(w / 2, len / 2 - 0.8f, -len / 2 + 0.8f, r, 0.25f));
            l.add(new Box(body, -w / 2, r, -len / 2, w, 0.25f, len));                    // the floor
            l.add(new Box(body, -w / 2, r + 0.25f, len / 2 - 1.2f, w, 0.45f, 1.2f));      // the bonnet
            l.add(new Box(body, -w / 2, r + 0.25f, -len / 2, w, 0.45f, d.load >= 3000 ? 0.15f : 0.8f));   // the boot, a truck's tailboard
            for (int s : new int[]{0, 1}) l.add(new Box(body, s == 0 ? -w / 2 : w / 2 - 0.1f, r + 0.25f, -len / 2, 0.1f, 0.45f, len));   // the doors
            l.add(new Box(Material.LIGHT_GRAY_STAINED_GLASS, -w / 2, r + 0.7f, len / 2 - 1.3f, w, 0.5f, 0.05f));   // the windscreen
            return l;
        }
        if (d.load <= 40) {   // a bicycle
            l.add(new Box(Material.BLACK_CONCRETE, -0.04f, 0, 0.35f, 0.08f, 0.7f, 0.7f));
            l.add(new Box(Material.BLACK_CONCRETE, -0.04f, 0, -1.05f, 0.08f, 0.7f, 0.7f));
            l.add(new Box(Material.IRON_BLOCK, -0.04f, 0.5f, -0.7f, 0.08f, 0.1f, 1.4f));
            return l;
        }
        float len = d.load >= 5000 ? 6f : d.load >= 1000 ? 3.5f : d.load >= 400 ? 2.4f : 1.5f, w = d.load >= 400 ? 1.6f : 0.9f, r = d.load >= 400 ? 0.5f : 0.35f;
        l.addAll(wheels(w / 2, d.load >= 1000 ? len / 2 - 0.6f : 0, d.load >= 1000 ? -len / 2 + 0.6f : 0, r, 0.12f));
        l.add(new Box(Material.SPRUCE_PLANKS, -w / 2, r, -len / 2, w, 0.12f, len));
        for (int s : new int[]{0, 1}) l.add(new Box(Material.SPRUCE_PLANKS, s == 0 ? -w / 2 : w / 2 - 0.08f, r, -len / 2, 0.08f, 0.6f, len));
        if (d.load >= 1000 && d.load < 5000) l.add(new Box(Material.WHITE_WOOL, -w / 2, r + 1.7f, -len / 2, w, 0.1f, len));   // the canvas
        return l;
    }

    // ------------------------------------------------------------------ getting on and off
    static Drive drive(Battle.Target t) { return Vehicles.drive(t.wheels); }

    /** Everybody aboard this figure, the driver first. */
    List<Player> aboard(Battle.Fight f, UUID on) {
        List<Player> l = new ArrayList<>();
        for (Player q : b.players(f)) { Battle.State s = b.state(q); if (s != null && s.seat != null && s.seat.on.equals(on)) { if (s.seat.drives) l.add(0, q); else l.add(q); } }
        return l;
    }

    /** The party's vehicles he could get on: within reach, whole, a seat free. */
    List<UUID> near(Player p, Battle.State s) {
        List<UUID> l = new ArrayList<>();
        if (s == null || s.fight == null || s.seat != null) return l;
        for (UUID u : s.fight.dummies) {
            Battle.Target t = s.fight.targets.get(u);
            if (!is(t) || t.dead) continue;
            Entity e = b.pl.getServer().getEntity(u);
            if (e == null || !e.getWorld().equals(p.getWorld()) || e.getLocation().distance(p.getLocation()) > REACH || aboard(s.fight, u).size() >= seats(drive(t))) continue;
            l.add(u);
        }
        return l;
    }

    /** He gets on it: at the wheel (the reins) when nobody is there and he can, else as a passenger. */
    String board(Player p, UUID on) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null || s.flight != null) return "! no fight";
        if (s.enemyTurn) return "! their turn: wait";
        if (!near(p, s).contains(on)) return "! nothing to get on within " + Txt.f(REACH) + " blocks";
        Battle.Target t = s.fight.targets.get(on);
        Character c = b.pl.character(p);
        List<Player> there = aboard(s.fight, on);
        boolean lead = there.isEmpty() || !b.state(there.get(0)).seat.drives, drives = lead && canDrive(c, drive(t));
        if (!b.pay(p, s, c, BOARD_AP, "getting on " + t.name)) return "! not enough AP (" + BOARD_AP + ")";
        Seat seat = new Seat(on, drives);
        seat.allowed = Battle.orElse(p::getAllowFlight, () -> false);
        seat.wasFlying = Battle.orElse(p::isFlying, () -> false);
        s.seat = seat;
        Battle.cosmetic(() -> p.setAllowFlight(true));
        Battle.cosmetic(() -> p.setFlying(true));
        sit(p, s, there.size());
        b.anchor(p, s);
        String m = p.getName() + (drives ? " takes " + (Vehicles.beast(drive(t)) ? "the reins of " : "the wheel of ") : " gets on ") + t.name + ".";
        b.tell(s.fight, m, NamedTextColor.GREEN);
        b.show(p, s, c, drives ? "you drive " + t.name + ": " + Txt.f(Math.round(10 / perBlock(s)) / 10.0) + " blocks an AP" : "aboard " + t.name);
        return drives ? "You drive it: walk as you would (it keeps to the ground by itself, a block up or down at a time). Your " + Vehicles.hands(drive(t)) + " " + Math.round(skill(c, drive(t))) + ": " + Driving.fight(drive(t), skill(c, drive(t))) + ". The map's edge takes all of you away, unless they follow you."
                : lead ? "You sit on it, but you cannot drive it (" + Vehicles.skill(drive(t)) + " " + drive(t).pilot + ")." : "You ride with them.";
    }

    /** He gets off beside it. */
    String leave(Player p) {
        Battle.State s = b.state(p);
        if (s == null || s.seat == null) return "! you are on foot";
        if (s.enemyTurn) return "! their turn: wait";
        Character c = b.pl.character(p);
        if (!b.pay(p, s, c, BOARD_AP, "getting off")) return "! not enough AP (" + BOARD_AP + ")";
        off(p, s);
        b.anchor(p, s);
        b.show(p, s, c, "you are on foot");
        return "You get off.";
    }

    /** Off it without a word: his feet on the ground beside it, his flying as it was; another who can takes the wheel. */
    void off(Player p, Battle.State s) {
        Seat seat = s.seat;
        if (seat == null) return;
        s.seat = null;
        Entity e = b.pl.getServer().getEntity(seat.on);
        Battle.cosmetic(() -> p.setFlying(seat.wasFlying));
        Battle.cosmetic(() -> p.setAllowFlight(seat.allowed));
        Location down = PlayerDrones.beside(p, 0);
        if (e != null) {
            Location g = e.getLocation().clone();
            g.setYaw(p.getLocation().getYaw());
            for (int[] o : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {0, 0}}) {
                Location x = ground(g.clone().add(o[0], 0, o[1]), g.getBlockY(), 1);
                if (x != null) { x.setPitch(g.getPitch()); down = x; break; }
            }
        }
        p.teleport(down);
        if (seat.drives && s.fight != null) for (Player q : aboard(s.fight, seat.on)) {
            Battle.Target t = s.fight.targets.get(seat.on);
            if (t == null || !canDrive(b.pl.character(q), drive(t))) continue;
            b.state(q).seat.drives = true;
            q.sendMessage(Component.text("You take " + t.name + " over.", NamedTextColor.GREEN));
            break;
        }
    }

    /** His body on his seat: the driver in the middle, the others behind him. */
    private void sit(Player p, Battle.State s, int place) {
        Entity e = b.pl.getServer().getEntity(s.seat.on);
        if (e == null) return;
        Drive d = drive(s.fight.targets.get(s.seat.on));
        Location at = e.getLocation().clone().add(0, height(d), 0);
        if (place > 0) {
            Vector fwd = at.getDirection().setY(0);
            if (fwd.lengthSquared() < 1e-9) fwd = new Vector(0, 0, 1);
            fwd.normalize();
            at.add(fwd.multiply(-0.7 * ((place + 1) / 2))).add(new Vector(-fwd.getZ(), 0, fwd.getX()).multiply(place % 2 == 0 ? 0.4 : -0.4));
        }
        at.setYaw(p.getLocation().getYaw());
        at.setPitch(p.getLocation().getPitch());
        s.seat.at = at.clone();
        p.teleport(at);
    }

    // ------------------------------------------------------------------ driving
    /** The AP a block costs him aboard, by his vehicle; worn out it is slower. */
    double perBlock(Battle.State s) {
        Battle.Target t = s.seat == null || s.fight == null ? null : s.fight.targets.get(s.seat.on);
        if (t == null) return 1;
        double oxen = Vehicles.team(drive(t), Vehicles.oxen(b.pl.production)) * Training.pace(b.pl.production, drive(t));
        return 1 / Math.max(0.5, drive(t).pace * Driving.hand(driver(s.fight, s.seat.on), drive(t).motor) * oxen * Production.efficiency(t.wheels) * (ace(s.fight, s.seat.on) ? 1.25 : 1));
    }

    /** TODO 59, *Ace*: a vehicle he drives is a quarter faster and 2 AC harder to hit. */
    boolean ace(Battle.Fight f, UUID on) {
        List<Player> l = aboard(f, on);
        return !l.isEmpty() && b.state(l.get(0)).seat.drives && Feats.is(b.pl.character(l.get(0)), "Ace");
    }

    /** The skill of whoever drives this figure, 0 nobody (the 201st). */
    double driver(Battle.Fight f, UUID on) {
        List<Player> l = aboard(f, on);
        return l.isEmpty() || !b.state(l.get(0)).seat.drives ? 0 : skill(b.pl.character(l.get(0)), drive(f.targets.get(on)));
    }

    /** One of their vehicles moved with its look. */
    void roll(UUID u, LivingEntity le, Path.P to) {
        Location l = new Location(le.getWorld(), to.x() + 0.5, to.y(), to.z() + 0.5);
        Vector way = l.toVector().subtract(le.getLocation().toVector()).setY(0);
        l.setDirection(way.lengthSquared() > 1e-6 ? way : le.getLocation().getDirection().setY(0));
        le.teleport(l);
        for (UUID x : looks.getOrDefault(u, List.of())) { Entity e = b.pl.getServer().getEntity(x); if (e != null) e.teleport(l); }
    }

    /** One of their vehicles off the field with its look. */
    void gone(UUID u) {
        unlook(u);
        Entity e = b.pl.getServer().getEntity(u);
        if (e != null) e.remove();
    }

    private void unlook(UUID u) {
        for (UUID x : looks.getOrDefault(u, List.of())) { Entity e = b.pl.getServer().getEntity(x); if (e != null) e.remove(); }
        looks.remove(u);
    }

    /** Why he cannot go there aboard, or null: a passenger does not steer; the vehicle needs ground under it and room. */
    String beyond(Battle.State s, Location to) {
        if (!s.seat.drives) return "you ride with them: only the driver moves it (Q to get off)";
        Entity e = b.pl.getServer().getEntity(s.seat.on);
        if (e != null && under(e, to) == null) return "no way for it there: a wall, a drop or a slope over a block at a time";
        return null;
    }

    /** The ground at a place where a vehicle can stand, the nearest to the height {@code y0} it stands at now, at most {@code n} blocks up or down; null: a wall or a drop. */
    static Location ground(Location to, int y0, int n) {
        for (int k = 0; k <= 2 * n; k++) {
            int y = y0 + (k % 2 == 1 ? (k + 1) / 2 : -k / 2);
            Block f = to.getWorld().getBlockAt(to.getBlockX(), y, to.getBlockZ());
            if (f.isPassable() && f.getRelative(0, 1, 0).isPassable() && f.getRelative(0, -1, 0).getType().isSolid()) return new Location(to.getWorld(), to.getX(), y, to.getZ(), to.getYaw(), 0);
        }
        return null;
    }

    /** The ground it would stand on at {@code to}: a block up or down for each block of its way (the 202nd, Marek: *"it must be possible to drive 1 block up/down"*). */
    private static Location under(Entity e, Location to) {
        Location at = e.getLocation();
        return ground(to, at.getBlockY(), Math.max(1, Math.abs(to.getBlockX() - at.getBlockX()) + Math.abs(to.getBlockZ() - at.getBlockZ())));
    }

    /** His own place lifted before a block up ahead of him (he would run into it), or null: nothing to climb. */
    Location climb(Battle.State s, Location from, Location to) {
        Entity e = b.pl.getServer().getEntity(s.seat.on);
        Battle.Target t = s.fight == null ? null : s.fight.targets.get(s.seat.on);
        if (e == null || t == null) return null;
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        if (Math.hypot(dx, dz) < 1e-4) { Vector look = to.getDirection(); dx = look.getX(); dz = look.getZ(); }
        double l = Math.max(1e-9, Math.hypot(dx, dz)), ax = to.getX() + AHEAD * dx / l, az = to.getZ() + AHEAD * dz / l;
        int y0 = e.getLocation().getBlockY();
        for (double[] c : new double[][]{{ax, to.getZ()}, {to.getX(), az}, {ax, az}}) {
            Location g = ground(new Location(to.getWorld(), c[0], y0, c[1]), y0, 1);
            if (g == null || g.getBlockY() <= y0 || to.getY() >= g.getY()) continue;
            Location up = to.clone();
            up.setY(g.getY() + height(drive(t)));
            return up;
        }
        return null;
    }

    /** How far ahead of its driver a block up is looked for. */
    static final double AHEAD = 0.8;

    /** His own place at his seat's height over the ground it stands on now, or null: he is there. */
    Location level(Battle.State s, Location to) {
        Entity e = b.pl.getServer().getEntity(s.seat.on);
        Battle.Target t = s.fight == null ? null : s.fight.targets.get(s.seat.on);
        if (e == null || t == null) return null;
        double y = e.getLocation().getY() + height(drive(t));
        if (Math.abs(to.getY() - y) < LEVEL) return null;
        Location l = to.clone();
        l.setY(y);
        return l;
    }

    /** So far off his seat's height he is put back. */
    static final double LEVEL = 0.3;

    /** The vehicle where its driver is now, and everybody else aboard; how far it ran this turn. */
    void follow(Player p, Battle.State s, Location from, Location to) {
        Entity e = b.pl.getServer().getEntity(s.seat.on);
        Location g = e == null ? null : under(e, to);
        if (g == null) return;
        if (s.seat.ranRound != s.fight.round) { s.seat.ranRound = s.fight.round; s.seat.run = 0; }
        s.seat.run += Math.abs(from.getBlockX() - to.getBlockX()) + Math.abs(from.getBlockZ() - to.getBlockZ());
        Vector way = to.toVector().subtract(from.toVector()).setY(0);
        if (way.lengthSquared() > 1e-6) g.setDirection(way);
        e.teleport(g);
        for (UUID u : looks.getOrDefault(s.seat.on, List.of())) { Entity x = b.pl.getServer().getEntity(u); if (x != null) x.teleport(g); }
        s.seat.at = to.clone();
        int k = 0;
        for (Player q : aboard(s.fight, s.seat.on)) {
            if (q.equals(p)) continue;
            Battle.State qs = b.state(q);
            qs.seat.run = s.seat.run;
            qs.seat.ranRound = s.fight.round;
            sit(q, qs, ++k);
            b.carried(q, qs);
        }
    }

    /** At the map's edge: everybody aboard is away with the vehicle. */
    List<Player> away(Player p, Battle.State s) {
        List<Player> all = aboard(s.fight, s.seat.on);
        Battle.Target t = s.fight.targets.get(s.seat.on);
        t.escaped = true;
        StringBuilder names = new StringBuilder();
        for (Player q : all) { s.fight.fled.add(q.getUniqueId()); names.append(names.length() == 0 ? "" : ", ").append(q.getName()); }
        b.tell(s.fight, names + (all.size() == 1 ? " gets" : " get") + " away with " + t.name + " at the edge of the map.", NamedTextColor.YELLOW);
        return all;
    }

    // ------------------------------------------------------------------ what it stops
    /** The % off a shot at him for what he sits in, and for how fast it ran since his last turn: by name for the log. */
    Map<String, Integer> cover(Player p, Battle.State s) {
        Map<String, Integer> m = new LinkedHashMap<>();
        Battle.Target t = s == null || s.seat == null || s.fight == null ? null : s.fight.targets.get(s.seat.on);
        if (t == null || t.dead) return m;
        boolean out = !drive(t).shielded && s.seat.gunRound >= s.fight.round - 1;   // the 200th: who stood at the mount without a shield
        if (ace(s.fight, s.seat.on)) m.put("an Ace at the wheel", -2);
        if (drive(t).cover > 0) m.put(out ? "at " + t.name + "'s gun" : "in " + t.name, -drive(t).cover / (out ? 2 : 1));
        if (s.seat.run >= FAST && s.seat.ranRound >= s.fight.round - 1) m.put("at speed", Driving.dodge(driver(s.fight, s.seat.on)));
        return m;
    }

    /** One in the line of fire: the vehicle's cover in tens, a wreck's too. */
    static int inTheWay(Battle.Target t) { return Vehicles.drive(t.wheels != null ? t.wheels : t.prize).cover / 10; }

    /** A car or a cart without a computer: a pulse does nothing to it (only the electric drive has one to lose). */
    static boolean plain(Battle.Target t) { Building v = t.wheels != null ? t.wheels : t.prize; return v != null && !"Power".equals(Vehicles.drive(v).fuel); }

    /**
     * A shot or a bite at a rider missed: did only the vehicle stand in its way (its roll within the cover's share)? Then the vehicle takes that hit's damage;
     * the log's words, "" when it simply missed.
     */
    String stops(Player p, Battle.State s, int d100, int chance, int damage) {
        Battle.Target t = s == null || s.seat == null || s.fight == null ? null : s.fight.targets.get(s.seat.on);
        if (t == null || t.dead || d100 >= 100 || d100 > chance + Math.max(drive(t).cover, drive(t).mount.isEmpty() ? 0 : 20)) return "";
        return " It strikes " + t.name + ": " + harm(s.fight, s.seat.on, damage) + ".";
    }

    /** A creature that cannot reach the rider up there (a howdah's three metres) bites what carries him, "" when it cannot either. */
    String bitten(Player p, Battle.State s, LivingEntity le, Battle.Target by) {
        Battle.Target t = s == null || s.seat == null || s.fight == null ? null : s.fight.targets.get(s.seat.on);
        Entity e = t == null ? null : b.pl.getServer().getEntity(s.seat.on);
        if (e == null || t.dead || !e.getWorld().equals(le.getWorld())) return "";
        double dx = e.getLocation().getX() - le.getLocation().getX(), dz = e.getLocation().getZ() - le.getLocation().getZ();
        if (Math.hypot(dx, dz) > by.reach + 2) return "";
        return by.name + " cannot reach you up there and goes for " + t.name + ": " + harm(s.fight, s.seat.on, by.minDmg + b.rnd.nextInt(Math.max(1, by.maxDmg - by.minDmg + 1))) + ".";
    }

    /** Damage to a vehicle's body; at 0 it is a wreck (the animal dead) and everybody aboard is thrown off. */
    String harm(Battle.Fight f, UUID on, int damage) {
        Battle.Target t = f.targets.get(on);
        int n = Math.max(0, damage - t.dt);
        n = (int) Math.round(n * takes(f, on));
        t.hp -= n;
        String skid = t.hp <= 0 ? "" : skids(f, on, t, n);
        if (t.hp <= 0) wreck(f, on);
        Entity e = b.pl.getServer().getEntity(on);
        if (e instanceof LivingEntity le) { b.label(le, t); Sfx.at(le.getLocation(), t.machine ? "robot.hurt" : "hurt.male"); }
        return n <= 0 ? "it does nothing to it" : n + " HP, " + Math.max(0, t.hp) + " of " + t.hpMax + " left" + (t.dead ? t.machine ? ": A WRECK" : ": IT FALLS DEAD" : "") + skid;
    }

    /** The share of any hit its body takes: by its driver ({@link Driving#takes}), all of it with nobody at the wheel (the 203rd). */
    double takes(Battle.Fight f, UUID on) {
        List<Player> l = aboard(f, on);
        return l.isEmpty() || !b.state(l.get(0)).seat.drives ? 1 : Driving.takes(driver(f, on)) * Feats.getaway(b.pl.character(l.get(0)));   // the 214th
    }

    /** A hard hit at speed (the 201st): does its driver hold it ({@link Driving#holds})? Else it stands across its way, he loses AP; the words. */
    private String skids(Battle.Fight f, UUID on, Battle.Target t, int lost) {
        List<Player> l = aboard(f, on);
        if (l.isEmpty() || !b.state(l.get(0)).seat.drives || lost < Driving.JOLT * t.hpMax) return "";
        Battle.State s = b.state(l.get(0));
        double skill = driver(f, on);
        if (s.seat.run < FAST || s.seat.ranRound < f.round - 1 || Driving.holds(skill, drive(t), lost, t.hpMax)) return "";
        for (Player q : l) b.state(q).seat.run = 0;
        s.apLoss = Math.max(s.apLoss, Driving.SKID_AP);
        return "; " + l.get(0).getName() + " loses it (" + Vehicles.hands(drive(t)) + " " + Math.round(skill) + "): IT SKIDS, " + Driving.SKID_AP + " AP less next turn";
    }

    /** Its end (also by a blast, {@link Battle#hurt}): the riders are thrown. */
    void wreck(Battle.Fight f, UUID on) {
        Battle.Target t = f.targets.get(on);
        t.hp = Math.min(0, t.hp);
        t.dead = true;
        for (Player q : aboard(f, on)) {
            Battle.State qs = b.state(q);
            off(q, qs);
            int hp = 1 + b.rnd.nextInt(THROWN);
            Character c = b.pl.character(q);
            c.hp -= hp;
            b.prone(q, qs);
            b.tell(f, q.getName() + " is thrown off " + t.name + ": " + hp + " HP, on the ground.", NamedTextColor.RED);
        }
    }

    // ------------------------------------------------------------------ running them down
    /** The enemy ahead of him he could run down now, or null: the nearest within reach in front of the vehicle after enough of a run-up. */
    UUID ahead(Player p, Battle.State s) {
        if (s == null || s.seat == null || !s.seat.drives || s.fight == null || drive(s.fight.targets.get(s.seat.on)).ram <= 0) return null;
        if (s.seat.run < RUN_UP || s.seat.ranRound != s.fight.round) return null;
        Entity me = b.pl.getServer().getEntity(s.seat.on);
        if (me == null) return null;
        UUID best = null;
        double bd = RAM_REACH + 0.01;
        for (UUID u : s.fight.dummies) {
            Battle.Target t = s.fight.targets.get(u);
            if (t == null || t.ally || t.dead || t.escaped || t.flying() || t.swarm > 0) continue;
            Entity e = b.pl.getServer().getEntity(u);
            if (e == null || !e.getWorld().equals(me.getWorld())) continue;
            Vector to = e.getLocation().toVector().subtract(me.getLocation().toVector()).setY(0);
            double d = to.length();
            if (d < bd && (d < 0.5 || to.normalize().dot(me.getLocation().getDirection().setY(0).normalize()) > 0.3)) { best = u; bd = d; }
        }
        return best;
    }

    /** What it does to whom it hits after so many blocks: half to all of its {@link Drive#ram}, by the run-up and its driver ({@link Driving#force}, the 202nd). */
    static int ramDamage(Drive d, int run, double skill, java.util.Random rnd) {
        double k = Math.min(1, run / (double) FULL_RUN);
        return (int) Math.max(1, Math.round(d.ram * Driving.force(skill) * (0.5 + 0.5 * rnd.nextDouble()) * (0.4 + 0.6 * k)));
    }

    static int ramChance(double skill, int ac) { return (int) Math.max(5, Math.min(95, Math.round(skill) + 20 - ac)); }

    String ram(Player p) {
        Battle.State s = b.state(p);
        UUID at = ahead(p, s);
        if (s != null && s.enemyTurn) return "! their turn: wait";
        if (at == null) return "! nobody right ahead of you, or no run-up (" + RUN_UP + " blocks this turn)";
        Character c = b.pl.character(p);
        Battle.Fight f = s.fight;
        Battle.Target mine = f.targets.get(s.seat.on), t = f.targets.get(at);
        Drive d = drive(mine);
        if (!b.pay(p, s, c, RAM_AP, "running down " + t.name)) return "! not enough AP (" + RAM_AP + ")";
        if (t.talking || Battle.neutral(f, t)) b.provoke(f, t.group, p);
        int chance = Math.max(5, ramChance(skill(c, d), t.ac) - (Driving.fast(t, f.round) ? Driving.swerve(t.pilot) : 0)), roll = b.d100.getAsInt();
        StringBuilder log = new StringBuilder(p.getName()).append(" drives ").append(mine.name).append(" at ").append(t.name).append(" (").append(Vehicles.beast(d) ? "Pilot and Biology" : "Pilot").append(", ")
                .append(chance).append(" %, rolled ").append(roll).append("): ");
        s.attacked = true;
        if (!Feats.passes(c, roll, chance)) log.append(t.machine ? "it swerves aside." : "he jumps aside.");
        else {
            int dmg = Math.max(0, ramDamage(d, s.seat.run, skill(c, d), b.rnd) - t.dtAt(Rules.Part.TORSO));
            log.append("RUN DOWN, ").append(dmg).append(" HP.");
            Entity e = b.pl.getServer().getEntity(at);
            if (e instanceof LivingEntity le) {
                b.hurt(le, t, dmg, new Combat.CritEffects(false, false, false, false, false, false, false, false, false), false, 0, log);
                if (!t.dead && !t.machine) { t.down = true; b.label(le, t); log.append(" He lies on the ground."); }
                b.knockback(p.getLocation(), le, 2, log);
            }
            log.append(" ").append(mine.name).append(": ").append(harm(f, s.seat == null ? idOf(f, mine) : s.seat.on, (int) Math.round(dmg * RECOIL * (d.rammed > 0 ? d.rammed : 1)))).append(".");
        }
        if (s.seat != null) s.seat.run = 0;
        b.tell(f, log.toString(), NamedTextColor.GREEN);
        b.show(p, s, c, roll > chance ? "you miss him" : t.name + " run down");
        b.checkOver(p, s, c);
        return log.toString();
    }

    // ------------------------------------------------------------------ the gun on the mount (the 200th)
    static final int RELOAD_AP = 3, CLEAR_AP = 4, NEAREST = 5;

    /** Why he cannot fire it now, or null: it takes both hands, one man at a time. */
    String gunless(Player p, Battle.State s) {
        if (s == null || s.seat == null || s.fight == null) return "you are not aboard";
        Battle.Target t = s.fight.targets.get(s.seat.on);
        if (t == null || t.dead || Reworks.gun(t.wheels) == null) return "no gun on it";
        if (s.enemyTurn) return "their turn: wait";
        if (s.seat.drives && s.seat.run > 0 && s.seat.ranRound == s.fight.round) return "you drove this turn: your hands were on the wheel";
        for (Player q : aboard(s.fight, s.seat.on)) if (!q.equals(p) && b.state(q).seat.gunRound == s.fight.round) return q.getName() + " is at the gun this round";
        return null;
    }

    /** The gunner's own eyes and hands behind the vehicle's gun: his skill, his senses; the mount bears it, a ride on the move shakes it. */
    private void man(Player p, Battle.State s, Battle.Target t) {
        Character c = b.pl.character(p);
        t.skill = (int) Math.round(Battle.weaponSkill(c, t.gun.skill));
        int[] me = c.attrs(false);
        for (int k : new int[]{Rules.P, Rules.I, Rules.L}) t.a[k] = me[k];
        t.moved = s.seat.run > 0 && s.seat.ranRound == s.fight.round;
        t.steadied = false;
        t.moveHit = -(int) Math.round(10 * Driving.steady(driver(s.fight, s.seat.on)));   // the 201st: as its driver holds it
    }

    /** The enemies he could fire it at, the nearest first. */
    List<UUID> inSight(Player p, Battle.State s, Battle.Target t) {
        Entity e = b.pl.getServer().getEntity(s.seat.on);
        List<UUID> l = new ArrayList<>();
        if (!(e instanceof LivingEntity le)) return l;
        for (Map.Entry<UUID, Battle.Target> en : s.fight.targets.entrySet()) {
            Battle.Target o = en.getValue();
            if (o.ally || o.dead || o.escaped || o.swarm > 0 || o.outOfIt()) continue;
            if (b.pl.getServer().getEntity(en.getKey()) instanceof LivingEntity ol && ol.getWorld().equals(le.getWorld()) && Raiders.sees(le, ol, t.gun.range)) l.add(en.getKey());
        }
        l.sort(java.util.Comparator.comparingDouble(u -> b.pl.getServer().getEntity(u).getLocation().distanceSquared(le.getLocation())));
        return l;
    }

    private void gunButtons(Player p, Battle.State s, Battle.Target t, List<Ui.Btn> l) {
        if (Reworks.gun(t.wheels) == null || gunless(p, s) != null) return;
        man(p, s, t);
        String has = t.gun.name + ", " + t.ammo + " in it, " + t.reserve + " in the box";
        if (t.jammed) l.add(Menus.btn("Clear the mounted gun's jam", CLEAR_AP + " AP: " + has, x -> { Menus.say(x, serve(x)); Menus.fightActions(x); }));
        else if (t.ammo < Math.min(t.gun.magazine, t.ammo + t.reserve)) l.add(Menus.btn("A new belt into the mounted gun", RELOAD_AP + " AP: " + has, x -> { Menus.say(x, serve(x)); Menus.fightActions(x); }));
        if (t.jammed || t.ammo <= 0 || !(b.pl.getServer().getEntity(s.seat.on) instanceof LivingEntity le)) return;
        int k = 0;
        for (UUID u : inSight(p, s, t)) {
            if (k++ >= NEAREST || !(b.pl.getServer().getEntity(u) instanceof LivingEntity ol)) break;
            Battle.Target o = s.fight.targets.get(u);
            for (int m = 0; m < t.gun.modes.size(); m++) {
                Battle.Mode mode = t.gun.modes.get(m);
                int mm = m, chance = Combat.toHit(b.raiders.aimAt(s.fight, le, t, ol, o, mode)).chance();
                l.add(Menus.btn("Mounted gun, " + mode.name() + ": " + o.name, mode.ap() + " AP, " + chance + " % to hit; " + has, x -> { Menus.say(x, fire(x, u, mm)); Menus.fightActions(x); }));
            }
        }
    }

    /** A new belt, or the jam out of it. */
    String serve(Player p) {
        Battle.State s = b.state(p);
        String no = gunless(p, s);
        if (no != null) return "! " + no;
        Battle.Target t = s.fight.targets.get(s.seat.on);
        int ap = t.jammed ? CLEAR_AP : RELOAD_AP;
        if (!t.jammed && t.reserve <= 0) return "! its box is empty";
        if (!b.pay(p, s, b.pl.character(p), ap, t.jammed ? "clearing the jam" : "a new belt")) return "! not enough AP (" + ap + ")";
        s.seat.gunRound = s.fight.round;
        if (t.jammed) { t.jammed = false; return "You clear the " + t.gun.name + "."; }
        int all = t.ammo + t.reserve;
        t.ammo = Math.min(t.gun.magazine, all);
        t.reserve = all - t.ammo;
        return "A new belt: " + t.ammo + " in it, " + t.reserve + " in the box.";
    }

    /** He fires the mounted gun at somebody: his skill and AP, the gun's rules ({@link Raiders#fireAt}). */
    String fire(Player p, UUID at, int mode) {
        Battle.State s = b.state(p);
        String no = gunless(p, s);
        if (no != null) return "! " + no;
        Battle.Fight f = s.fight;
        Battle.Target t = f.targets.get(s.seat.on), o = f.targets.get(at);
        if (o == null || !(b.pl.getServer().getEntity(at) instanceof LivingEntity ol) || !(b.pl.getServer().getEntity(s.seat.on) instanceof LivingEntity le)) return "! nobody there";
        if (t.jammed) return "! it is jammed";
        if (t.ammo <= 0) return "! it is empty: a new belt first";
        if (!inSight(p, s, t).contains(at)) return "! it does not bear on " + o.name;
        man(p, s, t);
        Battle.Mode m = t.gun.modes.get(Math.floorMod(mode, t.gun.modes.size()));
        Character c = b.pl.character(p);
        if (!b.pay(p, s, c, m.ap(), "the mounted " + t.gun.name)) return "! not enough AP (" + m.ap() + ")";
        if (o.talking || Battle.neutral(f, o)) b.provoke(f, o.group, p);
        s.seat.gunRound = f.round;
        s.attacked = true;
        s.gunfire = true;
        Location stood = le.getLocation().clone();
        int hp = o.hp, had = t.ammo;
        b.raiders.fireAt(f, p, le, t, ol, o, m, true);
        le.teleport(stood);   // the vehicle did not turn, its gun did
        b.show(p, s, c, "the mounted gun: " + (had - t.ammo) + " round(s)");
        b.checkOver(p, s, c);
        return p.getName() + " at the mounted " + t.gun.name + ": " + (had - t.ammo) + " round(s), " + o.name + (o.dead || o.hp <= 0 ? " is down." : o.hp < hp ? " −" + (hp - o.hp) + " HP." : " not hurt.");
    }

    private static UUID idOf(Battle.Fight f, Battle.Target t) { for (var e : f.targets.entrySet()) if (e.getValue() == t) return e.getKey(); return null; }

    // ------------------------------------------------------------------ after it
    /**
     * The fight is over: each vehicle's condition by what is left of its body; one that got away, or a field the party holds, keeps it with them; else it
     * stays where the fight was. A dead animal leaves the herd, its saddle stays with the party or on the field. What happened, a line each.
     */
    List<String> settle(Battle.Fight f, Base base, double[] here) {
        List<String> out = new ArrayList<>();
        boolean held = !f.fled.containsAll(f.members) && f.died.size() < f.members.size();
        for (UUID u : new ArrayList<>(f.dummies)) {
            Battle.Target t = f.targets.get(u);
            unlook(u);   // the 201st: theirs too
            if (!is(t)) continue;
            Building v = t.wheels;
            Drive d = Vehicles.drive(v);
            Motors.disarm(t, v);
            if (d.mount.isEmpty()) v.condition = Math.max(0, Math.min(v.condition, 100.0 * Math.max(0, t.hp) / t.hpMax));
            else if (t.dead) {
                Production.Beast dead = Training.under(b.pl.production, d);   // the 200th: one of the taught, its lessons with it
                if (dead != null) Training.fell(b.pl.production, base, dead.id);
                else if (base != null) base.takeUnits("Livestock", 3, Vehicles.TRHAC.equals(d.beast) ? 3 : 2, 1);
                v.condition = Math.max(1, v.condition - Vehicles.OVERRUN);
                out.add(t.name + ": the " + (Vehicles.TRHAC.equals(d.beast) ? "Trhač" : "animal") + " under it is dead");
            }
            if (t.dead || !t.escaped && !held) {
                v.with = "";
                v.parked = here == null ? null : here.clone();
                out.add(t.name + (t.dead && d.mount.isEmpty() ? " is a wreck and" : "") + " stays where the fight was");
            }
        }
        if (!out.isEmpty() || !f.targets.isEmpty()) b.pl.production.save();
        return out;
    }

    // ------------------------------------------------------------------ the fight's actions (Q)
    void buttons(Player p, Battle.State s, List<Ui.Btn> l) {
        if (s == null || s.fight == null) return;
        for (UUID u : near(p, s)) {
            Battle.Target t = s.fight.targets.get(u);
            Drive d = drive(t);
            boolean free = aboard(s.fight, u).stream().noneMatch(q -> b.state(q).seat.drives), can = canDrive(b.pl.character(p), d);
            l.add(Menus.btn((free && can ? "Drive " : "Get on ") + t.name, BOARD_AP + " AP: " + (free && can ? Driving.fight(d, skill(b.pl.character(p), d)) : free ? "you cannot drive it (" + Vehicles.skill(d) + " " + d.pilot + ")" : "you ride with them")
                    + (d.cover > 0 ? ", −" + d.cover + " % to be hit in it" : ""), x -> { Menus.say(x, board(x, u)); Menus.fightActions(x); }));
        }
        if (s.seat == null) return;
        Battle.Target t = s.fight.targets.get(s.seat.on);
        UUID at = ahead(p, s);
        if (at != null) {
            Battle.Target o = s.fight.targets.get(at);
            l.add(Menus.btn("Run down " + o.name, RAM_AP + " AP: your " + (Vehicles.beast(drive(t)) ? "Pilot and Biology" : "Pilot") + ", " + ramChance(skill(b.pl.character(p), drive(t)), o.ac) + " %; up to " + Math.round(drive(t).ram * Driving.force(skill(b.pl.character(p), drive(t)))) + " and he lies on the ground",
                    x -> { Menus.say(x, ram(x)); Menus.fightActions(x); }));
        }
        gunButtons(p, s, t, l);
        l.add(Menus.btn("Get off " + t.name.toLowerCase(Locale.ROOT), BOARD_AP + " AP", x -> { Menus.say(x, leave(x)); Menus.fightActions(x); }));
    }
}
