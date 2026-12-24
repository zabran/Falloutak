package cz.lollywood.falloutak;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * THE LAND A CHASE GOES ON OVER (TODO 82, Lore `09f` §1; the 202nd, Marek 12-24: *"if they get to the edge of the map, the chase cannot continue unless the map is
 * bigger."*). Whoever comes to the battle map's edge on wheels with a vehicle no slower within {@value Driving#CATCH} blocks behind him does not leave: the map grows
 * ({@link #on}), as often as they need.
 * <ul>
 * <li><b>A built map</b> gets the next stretch of the same land, as big as the first ({@link Arena#stretch}; a road runs on east and west). The field is then the
 * smallest rectangle of stretches with everybody still in the fight in it, so the land behind the chase drops off.</li>
 * <li><b>A unique map</b> is a real piece of land already: the field reaches {@value #OPEN} blocks farther over it, to its own end. There the better driver
 * wins: who is chased gets away, or is headed off ({@link #atEdge}, {@link Driving#turn}).</li>
 * <li><b>Left behind</b>: their people on foot over {@value #LEFT} blocks from everybody of the party are out of it.</li>
 * </ul>
 * It ends as any fight: thirty blocks ahead at an edge, a wreck, a driver shot. [the numbers mine, EXAMPLE]
 */
final class Chase {
    private Chase() {}

    static final int OPEN = 128, LEFT = 64, LEAST = 16;

    /** The land of one fight: built in stretches (its first at x0, z0, each {@code size} wide), or a unique map {@code end} blocks wide (0: no end known). */
    static final class Land {
        final World w;
        final String terrain;
        final long seed;
        final int x0, z0, size, end;
        final boolean built;
        final Set<Long> stretches = new HashSet<>();

        Land(World w, String terrain, long seed, int x0, int z0, int size, int end, boolean built) {
            this.w = w; this.terrain = terrain; this.seed = seed; this.x0 = x0; this.z0 = z0; this.size = size; this.end = end; this.built = built;
            stretches.add(key(0, 0));
        }
    }

    static long key(int i, int k) { return ((long) i << 32) ^ (k & 0xffffffffL); }

    /** Which way over the edge a place lies, along x and z: -1, 0, 1. */
    static int[] way(BoundingBox f, Location at) {
        int x = at.getBlockX(), z = at.getBlockZ();
        return new int[]{x <= f.getMinX() + 1 ? -1 : x >= f.getMaxX() - 2 ? 1 : 0, z <= f.getMinZ() + 1 ? -1 : z >= f.getMaxZ() - 2 ? 1 : 0};
    }

    /** A driver of the party at the edge: null = he goes on (away, or over new land with whoever follows him); else why not. */
    static String atEdge(Battle b, Player p, Battle.State s, Location to) {
        Battle.Target t = Driving.follower(b, p, s);
        if (t == null) return null;
        if (on(b, s.fight, to)) {
            b.tell(s.fight, p.getName() + " drives on with " + t.name + " on the tail: THE CHASE GOES ON, the land with it. Get " + Driving.CATCH + " blocks ahead at the next edge, or wreck it.", NamedTextColor.YELLOW);
            return null;
        }
        if (b.wheels.driver(s.fight, s.seat.on) > t.pilot) return null;
        return Driving.held(b, p, s) + " and heads you off at the end of the map: be the better driver, get " + Driving.CATCH + " blocks ahead of it, or wreck it";
    }

    /** The map grown over the edge at this place; false: it is not at an edge, or no land lies beyond. */
    static boolean on(Battle b, Battle.Fight f, Location at) {
        if (f == null || f.land == null || f.field == null) return false;
        int[] d = way(f.field, at);
        if (d[0] == 0 && d[1] == 0) return false;
        BoundingBox was = f.field, now = f.land.built ? grown(b, f, at, d) : wider(f.land, was, d);
        if (now == null) return false;
        f.field = now;
        for (Battle.Target t : f.targets.values()) if (t.field != null) t.field = now;
        for (Player q : b.players(f)) Arena.border(q, now, q.getLocation());
        return true;
    }

    /** A unique map: so much farther over it, not past its end; null when hardly anything is left. */
    static BoundingBox wider(Land l, BoundingBox f, int[] d) {
        double x0 = f.getMinX() + (d[0] < 0 ? -OPEN : 0), x1 = f.getMaxX() + (d[0] > 0 ? OPEN : 0), z0 = f.getMinZ() + (d[1] < 0 ? -OPEN : 0), z1 = f.getMaxZ() + (d[1] > 0 ? OPEN : 0);
        if (l.end > 0) { x0 = Math.max(0, x0); z0 = Math.max(0, z0); x1 = Math.min(l.end, x1); z1 = Math.min(l.end, z1); }
        if (f.getMinX() - x0 + x1 - f.getMaxX() < LEAST && f.getMinZ() - z0 + z1 - f.getMaxZ() < LEAST) return null;
        return new BoundingBox(x0, f.getMinY() - LEAST, z0, x1, f.getMaxY() + LEAST, z1);
    }

    /** A built map: the next stretch, and the rectangle of stretches round everybody still in the fight. */
    private static BoundingBox grown(Battle b, Battle.Fight f, Location at, int[] d) {
        Land l = f.land;
        behind(b, f);
        int i = Math.floorDiv(at.getBlockX() - l.x0, l.size), k = Math.floorDiv(at.getBlockZ() - l.z0, l.size);
        int i0 = Math.min(i, i + d[0]), i1 = Math.max(i, i + d[0]), k0 = Math.min(k, k + d[1]), k1 = Math.max(k, k + d[1]);
        Set<Location> all = new HashSet<>();
        for (Player q : b.players(f)) all.add(q.getLocation());
        for (Map.Entry<UUID, Battle.Target> en : f.targets.entrySet()) {
            Battle.Target t = en.getValue();
            Entity e = t.dead || t.escaped ? null : b.pl.getServer().getEntity(en.getKey());
            if (e != null) all.add(e.getLocation());
        }
        for (Location x : all) {
            int a = Math.floorDiv(x.getBlockX() - l.x0, l.size), c = Math.floorDiv(x.getBlockZ() - l.z0, l.size);
            i0 = Math.min(i0, a); i1 = Math.max(i1, a); k0 = Math.min(k0, c); k1 = Math.max(k1, c);
        }
        for (int a = i0; a <= i1; a++) for (int c = k0; c <= k1; c++) if (l.stretches.add(key(a, c)))
            Arena.stretch(l, a, c, f.targets.keySet());
        return new BoundingBox(l.x0 + i0 * l.size, f.field.getMinY(), l.z0 + k0 * l.size, l.x0 + (i1 + 1) * l.size, f.field.getMaxY(), l.z0 + (k1 + 1) * l.size);
    }

    /** Their people on foot whom the chase has left behind are out of the fight. */
    static int behind(Battle b, Battle.Fight f) {
        int n = 0;
        for (Map.Entry<UUID, Battle.Target> en : f.targets.entrySet()) {
            Battle.Target t = en.getValue();
            if (t.ally || t.dead || t.escaped || t.wheels != null || t.prize != null) continue;
            Entity e = b.pl.getServer().getEntity(en.getKey());
            if (e == null) continue;
            double near = Double.MAX_VALUE;
            for (Player q : b.players(f)) if (q.getWorld().equals(e.getWorld())) near = Math.min(near, q.getLocation().distance(e.getLocation()));
            if (near <= LEFT) continue;
            t.escaped = true;
            e.remove();
            n++;
        }
        if (n > 0) b.tell(f, n + (n == 1 ? " of them is" : " of them are") + " left behind, out of the fight.", NamedTextColor.GRAY);
        return n;
    }

    /** The world border is a square, the grown field need not be: it lies at the nearer of the long sides, and moves over as he crosses the middle. */
    static void border(Player p, Battle.Fight f, Location from, Location to) {
        if (f.field.getWidthX() == f.field.getWidthZ()) return;
        double[] a = square(f.field, from.getX(), from.getZ()), b = square(f.field, to.getX(), to.getZ());
        if (a[0] != b[0] || a[1] != b[1]) Arena.border(p, f.field, to);
    }

    /** The square for somebody at (x, z): its middle and its side. */
    static double[] square(BoundingBox f, double x, double z) {
        double s = Math.max(f.getWidthX(), f.getWidthZ());
        return new double[]{f.getWidthX() == s || x < f.getCenterX() ? f.getMinX() + s / 2 : f.getMaxX() - s / 2, f.getWidthZ() == s || z < f.getCenterZ() ? f.getMinZ() + s / 2 : f.getMaxZ() - s / 2, s};
    }
}
