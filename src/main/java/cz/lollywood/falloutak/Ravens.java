package cz.lollywood.falloutak;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Bat;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * TODO 77, the raven flocks (`09d` §1; round 7: *"interesting uses, I am in. But the attack on wounded would be only on defenceless that
 * are alone."*; 12-02: *"Raven flocks - yes, they could show us dying people etc., but they should not be much enemies."*):
 * <ul>
 *   <li><b>the dying's sign:</b> a flock gathers and circles high over one who lies dying, in clinical death or dead out under the open
 *   sky by day, {@link #GATHER_MIN} game minutes after he went down: a sign seen from far by whoever looks for him;</li>
 *   <li><b>they peck only the lone and defenceless:</b> {@link #LAND_MIN} game minutes after he went down they land and peck, 1 HP
 *   every {@link #PECK_MIN}, while nobody who is up stands within {@link #ALONE} blocks and he cannot drive them off (dying, in clinical
 *   death or unconscious); never a real foe, never one who can fight, never at night (they roost), never the undead (12-04 (9):
 *   *"they should also ignore undead"*);</li>
 *   <li><b>over a fight</b> (12-04 (9): *"automate this to show anomalies, fights or dying people"*): from its {@link #FIGHT_ROUND}nd
 *   round, the shots heard (ravens fly toward gunshots: White 2005, *Ecology* 86: 1057), or once anyone in it is down; then over its
 *   field while its bodies lie there ({@link Loot#bodies});</li>
 *   <li><b>over gravity and time</b> (`09c` §1, their tells): a flock circles over a throw, pull, lift or time anomaly by day;</li>
 *   <li><b>their nests</b> (12-04 (9): *"it should be possible to remove their nests in the area"*): a pair holds a territory of
 *   13-14 km² (Białowieża), 1-20 pairs a 100 km² (5-7 on average: the Polish counts), so they are everywhere by default; the party
 *   takes down the nests within {@link #REACH_KM} of it ({@link Travel#takeDownNests}) and none come there for
 *   {@link Travel#NESTS_DAYS} days, until a new pair moves in;</li>
 *   <li><b>the GM's sign:</b> a flock over any place for an hour.</li>
 * </ul>
 * Game time only (Marek 11-16: *"only DM changes it"*): they gather and peck as game time passes ({@link Hud#pass}); the flock seen in
 * the sky is drawn in real time, as every tell. The numbers mine, EXAMPLE, but the territory's.
 */
final class Ravens {
    /** A fight draws them from this round (the shots of the first heard). */
    static final int FIGHT_ROUND = 2;
    /** A pair's reach from its nest: a territory of 13-14 km² (Białowieża's ravens) is a circle of ~2 km. */
    static final double REACH_KM = 2;
    /** Game minutes after he went down: the flock circles over him; they land and peck; one peck every so many [EXAMPLE]. */
    static final double GATHER_MIN = 15, LAND_MIN = 30, PECK_MIN = 10;
    /** Nobody up within so many blocks: he lies alone [EXAMPLE]. */
    static final double ALONE = 16;
    /** The flock: blocks above the place, its circle's radius, its birds; drawn to whoever is within {@link #SEEN} blocks. */
    static final double HEIGHT = 24, RADIUS = 7, SEEN = 160;
    static final int BIRDS = 7;
    /** The anomalies they circle over (09c §1: gravity and time). */
    static final Set<String> ANOMALIES = Set.of("throw", "pull", "lift", "time");
    /** A GM's flock circles so long unless sent off (real time: what is seen). */
    static final long GM_MS = 60 * 60 * 1000L;

    private static final Particle.DustOptions BLACK = new Particle.DustOptions(Color.fromRGB(14, 14, 18), 1.7f);

    private final FalloutakPlugin pl;
    /** The flocks seen now: over a player (his id), over an anomaly ("a:" its zone) or the GM's ("gm:" n), each where it circles. */
    final Map<String, Location> flocks = new LinkedHashMap<>();
    /** The GM's flocks: where and until when (ms). */
    final Map<String, Object[]> gm = new LinkedHashMap<>();
    private int gmCount;
    private long frame;

    Ravens(FalloutakPlugin pl) { this.pl = pl; }

    // ------------------------------------------------------------------ the rules (pure: game time)
    /** Lies there for the ravens: dying (HP 0 or below), in clinical death, or dead. */
    static boolean lying(Character c) { return c.dead || c.hp <= 0 || c.inArrest(); }

    /**
     * Cannot drive them off: dying (out of the fight: `05-BATTLE`, who cannot fight), in clinical death, or unconscious; the dead are
     * no one to peck.
     */
    static boolean defenceless(Character c) { return !c.dead && (c.hp <= 0 || c.inArrest() || c.unconscious()); }

    /** An undead template (the Vampire, the Revenant, the Coldvein): no one for them to peck (12-04 (9)). */
    static boolean undead(Character c) { return "undead".equals(c.tpl().family()); }

    /**
     * Ravens nest here: nowhere has the party taken their nests down within {@link #REACH_KM} in the last {@link Travel#NESTS_DAYS}
     * days (no world map: everywhere, as their territories cover the land).
     */
    static boolean here() {
        WorldMap m = Travel.map;
        if (m == null || Double.isNaN(Travel.pi)) return true;
        for (Travel.NestsGone x : Travel.nestsGone)
            if (x.until() >= Travel.today && m.km(Travel.pi, Travel.pj, x.i() + 0.5, x.j() + 0.5) <= REACH_KM) return false;
        return true;
    }

    /** Notes the game time he went down; clears it once he is up again. */
    static void mark(Character c) {
        if (!lying(c)) { c.lyingSince = -1; c.lastPeck = -1; }
        else if (c.lyingSince < 0) c.lyingSince = c.now();
    }

    /** Game minutes he has lain there, or −1. */
    static double lain(Character c) { return c.lyingSince < 0 ? -1 : (c.now() - c.lyingSince) * 60; }

    /**
     * The flock circles over him: he lies out under the open sky where they nest, by day, {@link #GATHER_MIN} game minutes or more (over
     * the undead too: the sign is for whoever looks for him).
     */
    static boolean over(Character c) { return lying(c) && c.ravensSky && !c.night() && lain(c) >= GATHER_MIN - 1e-6; }

    /** They would land on him now if their time came: alone, defenceless, out under the sky where they nest, and not undead. */
    static boolean landable(Character c) { return c.lyingSince >= 0 && c.ravensSky && c.alone && defenceless(c) && !undead(c); }

    /**
     * Game minutes to the next peck, or +∞: the pecks fall on a grid from {@link #LAND_MIN} after he went down, one every
     * {@link #PECK_MIN}; a time already pecked (or passed by at night) is not pecked again.
     */
    static double nextPeck(Character c) {
        if (!landable(c)) return Double.POSITIVE_INFINITY;
        double first = c.lyingSince * 60 + LAND_MIN, now = c.now() * 60, from = Math.max(now, c.lastPeck < 0 ? -1e18 : c.lastPeck + 1e-6);
        double k = Math.max(0, Math.ceil((from - first) / PECK_MIN - 1e-9));
        double g = first + k * PECK_MIN;
        if (c.lastPeck >= 0 && g <= c.lastPeck + 1e-6) g += PECK_MIN;
        return Math.max(0, g - now);
    }

    /** A peck now: 1 HP, as a hit (its Pain); at night they roost (the time passes by). */
    static void peck(Character c) {
        c.lastPeck = c.now() * 60;
        if (c.night()) return;
        c.news.add("a raven lands beside you and pecks: " + Hud.hit(c, 1, "peck"));
    }

    // ------------------------------------------------------------------ the world (each second: what the flags read)
    /**
     * Each second for a player: out under the open sky where they nest (no fight, not in creative or spectator), alone (nobody up within
     * {@link #ALONE} blocks), when he went down; his flock while it circles, and his note the first time it does.
     */
    void second(Player p, Character c, boolean inFight) {
        boolean gmMode = p.getGameMode() == org.bukkit.GameMode.CREATIVE || p.getGameMode() == org.bukkit.GameMode.SPECTATOR;
        c.ravensSky = !inFight && !gmMode && Anomalies.openSky(p.getWorld(), p.getLocation()) && here();
        c.alone = alone(p);
        mark(c);
        String id = p.getUniqueId().toString();
        if (over(c)) {
            flocks.put(id, p.getLocation());
            if (landable(c) && lain(c) >= LAND_MIN - 1e-6) landing.add(id);   // two of them land beside him while they peck
            if (!c.ravensTold) {
                c.ravensTold = true;
                p.sendMessage(net.kyori.adventure.text.Component.text("Ravens gather and circle high over you: a sign seen from far by whoever "
                        + "looks for you." + (landable(c) ? " Alone and down, they will land." : ""), net.kyori.adventure.text.format.NamedTextColor.DARK_GRAY));
            }
        } else {
            flocks.remove(id);
            if (!lying(c)) c.ravensTold = false;
        }
    }

    /** Nobody who is up within {@link #ALONE} blocks (the players; a GM in creative or spectator is no one). */
    boolean alone(Player p) {
        for (Player q : p.getWorld().getPlayers()) {
            if (q.equals(p) || q.getLocation().distanceSquared(p.getLocation()) > ALONE * ALONE) continue;
            if (q.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
            Character o = pl.characters.get(q.getUniqueId());
            if (o == null || !lying(o) && !o.unconscious()) return false;
        }
        return true;
    }

    /** Where the last fight was (its field, while its bodies lie there). */
    Location field;

    /**
     * Each second, before the players' {@link #second}: the flocks drawn anew where they nest, while someone near has day: over the
     * anomalies of gravity and time, over every fight from its {@link #FIGHT_ROUND}nd round or once anyone in it is down, over the last
     * fight's field while its bodies lie there; and the GM's that still circle.
     */
    void places() {
        flocks.clear();
        landing.clear();
        boolean nest = here();
        for (Zones.Zone z : pl.zones.list) {
            if (!nest || !ANOMALIES.contains(z.anomaly)) continue;
            World w = Bukkit.getWorld(z.world);
            if (w == null) continue;
            Location mid = z.centre(w);
            if (dayNear(w, mid)) flocks.put("a:" + z.id, mid);
        }
        java.util.Collection<Battle.Fight> fights = pl.battle == null ? List.of() : pl.battle.fights();
        int n = 0;
        for (Battle.Fight f : fights) {
            Location at = centre(f);
            if (at == null) continue;
            field = at;
            if (nest && (f.round >= FIGHT_ROUND || anyDown(f)) && dayNear(at.getWorld(), at)) flocks.put("f:" + (n++), at);
        }
        if (fights.isEmpty() && field != null) {
            if (Loot.bodies.isEmpty()) field = null;
            else if (nest && field.getWorld() != null && dayNear(field.getWorld(), field)) flocks.put("field", field);
        }
        long now = System.currentTimeMillis();
        gm.values().removeIf(v -> (long) v[1] < now);
        for (Map.Entry<String, Object[]> e : gm.entrySet()) flocks.put(e.getKey(), (Location) e.getValue()[0]);
    }

    /** A fight's middle: its battle map's ground, else where its players stand (in the first one's world). */
    static Location centre(Battle.Fight f) {
        List<Location> at = new ArrayList<>();
        for (java.util.UUID u : f.players) { Player p = Bukkit.getPlayer(u); if (p != null) at.add(p.getLocation()); }
        if (at.isEmpty()) return null;
        World w = at.get(0).getWorld();
        if (f.field != null) return new Location(w, f.field.getCenterX(), f.field.getMinY(), f.field.getCenterZ());
        double x = 0, y = 0, z = 0;
        for (Location l : at) { x += l.getX(); y += l.getY(); z += l.getZ(); }
        return new Location(w, x / at.size(), y / at.size(), z / at.size());
    }

    /** Anyone in the fight down: a figure dead or dying, a player lying. */
    boolean anyDown(Battle.Fight f) {
        for (Battle.Target t : f.targets.values()) if (t.dead || t.dying()) return true;
        for (java.util.UUID u : f.players) { Character c = pl.characters.get(u); if (c != null && lying(c)) return true; }
        return false;
    }

    /** Someone within sight of it whose game clock has day (the ravens roost at night). */
    boolean dayNear(World w, Location at) {
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(at) > SEEN * SEEN) continue;
            Character c = pl.characters.get(p.getUniqueId());
            if (c != null && !c.night()) return true;
        }
        return false;
    }

    /** The GM's button: a flock over the block he looks at (or where he stands) for an hour; on a place that has one, it sends it off. */
    String gmToggle(Player g) {
        Block b = null;
        try { b = g.getTargetBlockExact(200); } catch (RuntimeException ignored) { }   // a server that cannot trace it: where he stands
        Location at = (b != null ? b.getLocation().add(0.5, 1, 0.5) : g.getLocation());
        for (Map.Entry<String, Object[]> e : gm.entrySet()) {
            Location l = (Location) e.getValue()[0];
            if (l.getWorld().equals(at.getWorld()) && l.distanceSquared(at) <= 16 * 16) {
                gm.remove(e.getKey());
                flocks.remove(e.getKey());
                return "The ravens over " + where(l) + " fly off.";
            }
        }
        String id = "gm:" + (++gmCount);
        gm.put(id, new Object[]{at, System.currentTimeMillis() + GM_MS});
        flocks.put(id, at);
        return "Ravens circle over " + where(at) + " for an hour: a sign seen from far (a band, a fight or a dying man there). The button again on it sends them off.";
    }

    static String where(Location l) { return l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ(); }

    // ------------------------------------------------------------------ the birds (12-04 (9): "I would base them on MC bats")
    /**
     * Within {@link #NEAR} blocks a flock is birds: our raven model on a bat (BetterModel, `tools/models/raven.py`), the bat itself
     * without it (a bat is tracked about so far); beyond it the black specks. {@link #LANDED} of a player's flock land beside him while
     * they peck. A bird flies at most {@link #STEP} blocks a frame to its place.
     */
    static final double NEAR = 48, STEP = 1.2;
    static final int LANDED = 2;
    static final String BIRD = "falloutak_raven";
    /** Each flock's birds now; the flocks whose birds have landed (a player's, while they peck); the birds on the ground. */
    final Map<String, List<Bat>> birds = new LinkedHashMap<>();
    final Set<String> landing = new HashSet<>();
    private final Set<java.util.UUID> grounded = new HashSet<>();

    /** A bird: a bat that flies on our track (no AI, no gravity, unhurt, never saved), wearing the raven model when it can. */
    static Bat bird(Location at) {
        World w = at.getWorld();
        if (w == null) return null;
        Bat b;
        try {
            b = w.spawn(at, Bat.class, s -> {
                s.setAI(false);
                s.setSilent(true);
                s.setInvulnerable(true);
                s.setPersistent(false);
                Battle.cosmetic(() -> s.setAwake(true));
                Battle.cosmetic(() -> s.setGravity(false));
                Battle.cosmetic(() -> s.setRemoveWhenFarAway(false));
                s.addScoreboardTag(BIRD);
                s.addScoreboardTag(Creatures.TAG + ":raven");
            });
        } catch (RuntimeException e) {
            if (!e.getClass().getSimpleName().equals("UnimplementedOperationException")) throw e;
            return null;
        }
        if (Creatures.modelsOn()) BmModels.attach(b, "raven");
        return b;
    }

    static void gone(Bat b) {
        if (Creatures.modelsOn()) BmModels.close(b);
        b.remove();
    }

    /** Every bird gone (the plugin stops). */
    void clear() {
        for (List<Bat> l : birds.values()) l.forEach(Ravens::gone);
        birds.clear();
        grounded.clear();
    }

    /** The ground beside the one they peck: the i-th bird a step and a half off him, facing him. */
    static Location ground(Location c, int i) {
        double a = i * Math.PI + 0.6;
        Location at = c.clone().add(Math.cos(a) * 1.5, 0, Math.sin(a) * 1.5);
        at.setDirection(c.toVector().subtract(at.toVector()));
        at.setPitch(0);
        return at;
    }

    /** Toward its place, at most {@link #STEP} blocks; facing the way it flies (on the ground, its place's facing). */
    void move(Bat b, Location to, boolean onGround) {
        Location cur = b.getLocation();
        org.bukkit.util.Vector d = to.toVector().subtract(cur.toVector());
        double len = d.length();
        Location next = len <= STEP ? to.clone() : cur.clone().add(d.multiply(STEP / len));
        if (!onGround && len > 1e-6) { next.setDirection(to.toVector().subtract(cur.toVector())); next.setPitch(0); }
        else if (onGround && len <= STEP) { next.setYaw(to.getYaw()); next.setPitch(0); }
        b.teleport(next);
        boolean down = onGround && len <= STEP;
        if (down && grounded.add(b.getUniqueId())) { if (Creatures.modelsOn()) BmModels.animate(b, "peck"); }
        else if (!down && grounded.remove(b.getUniqueId())) { if (Creatures.modelsOn()) BmModels.animate(b, "spawn"); }
    }

    // ------------------------------------------------------------------ the look (every 2 ticks)
    /** Each bird of a flock: its place on the circle at this frame (a little apart in radius, height and speed), its wings. */
    static List<double[]> birds(long frame, int seed) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < BIRDS; i++) {
            double speed = 0.035 + 0.006 * ((i * 7 + seed) % 5);
            double a = frame * speed + i * (2 * Math.PI / BIRDS) + seed;
            double r = RADIUS * (0.8 + 0.07 * ((i * 3 + seed) % 6));
            double h = HEIGHT + 2.5 * Math.sin(frame * 0.02 + i);
            double flap = 0.35 * Math.sin(frame * 0.9 + i * 1.7);
            out.add(new double[]{Math.cos(a) * r, h, Math.sin(a) * r, a, flap});
        }
        return out;
    }

    /**
     * Every flock: to the players within {@link #NEAR} blocks its birds (bats with the raven model) on their circle, the landed ones on
     * the ground beside the one they peck, a croak now and then; to those farther, up to {@link #SEEN}, black specks (a body and two
     * wings a bird). The birds of a flock gone, or with nobody near, go.
     */
    void draw() {
        frame++;
        for (var it = birds.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!flocks.containsKey(e.getKey())) { e.getValue().forEach(Ravens::gone); it.remove(); }
        }
        for (Map.Entry<String, Location> e : flocks.entrySet()) {
            Location c = e.getValue();
            World w = c.getWorld();
            if (w == null) continue;
            List<Player> far = new ArrayList<>();
            boolean near = false;
            for (Player p : w.getPlayers()) {
                double d = p.getLocation().distanceSquared(c);
                if (d <= NEAR * NEAR) near = true;
                else if (d <= SEEN * SEEN) far.add(p);
            }
            int seed = e.getKey().hashCode() & 7;
            List<double[]> track = birds(frame, seed);
            if (!far.isEmpty())
                for (double[] b : track) {
                    double x = c.getX() + b[0], y = c.getY() + b[1], z = c.getZ() + b[2];
                    double tx = -Math.sin(b[3]), tz = Math.cos(b[3]);   // the flight: along the circle's tangent
                    double sx = -tz * 0.45, sz = tx * 0.45;             // a wing's reach, across it
                    spawn(w, far, x, y, z);
                    spawn(w, far, x + sx, y + b[4], z + sz);
                    spawn(w, far, x - sx, y + b[4], z - sz);
                }
            List<Bat> flock = birds.get(e.getKey());
            if (!near) {
                if (flock != null) { flock.forEach(Ravens::gone); birds.remove(e.getKey()); }
                continue;
            }
            if (flock == null) birds.put(e.getKey(), flock = new ArrayList<>());
            flock.removeIf(b -> !b.isValid());
            while (flock.size() < BIRDS) {
                double[] q = track.get(flock.size());
                Bat b = bird(c.clone().add(q[0], q[1], q[2]));
                if (b == null) break;
                flock.add(b);
            }
            boolean down = landing.contains(e.getKey());
            for (int i = 0; i < flock.size(); i++) {
                Bat b = flock.get(i);
                if (down && i < LANDED) { move(b, ground(c, i), true); continue; }
                double[] q = track.get(i % track.size());
                Location at = c.clone().add(q[0], q[1], q[2]);
                at.setDirection(new org.bukkit.util.Vector(-Math.sin(q[3]), 0, Math.cos(q[3])));
                move(b, at, false);
            }
            if (!flock.isEmpty() && (frame + seed * 7) % 80 == 0) Sfx.at(flock.get((int) (frame % flock.size())).getLocation(), "raven");
        }
    }

    private static void spawn(World w, List<Player> see, double x, double y, double z) {
        Battle.cosmetic(() -> w.spawnParticle(Particle.DUST, see, null, x, y, z, 1, 0, 0, 0, 0, BLACK, true));
    }
}
