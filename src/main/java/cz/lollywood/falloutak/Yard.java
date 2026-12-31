package cz.lollywood.falloutak;

import org.bukkit.FluidCollisionMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * THE BASE AS THE PLAYERS BUILT IT (the 265th, 12-30: *"the base is build by players and on the detailed map, so it would not need to be generated"*): a raid is fought on the local map itself
 * ({@link Places}, a new base's prepared site: {@link Camps#site}), round the base's middle, every block as it stands [the numbers mine, EXAMPLE]:
 * <ul>
 *   <li><b>its middle</b>: before the shelter's steps, or where the players say ({@link #middle});</li>
 *   <li><b>its walls</b>: the blocks are theirs, what a length stops is its building's (`07e` §1d). One click on a wall tells the plugin which blocks are that palisade ({@link #mark}: all of it
 *   that hangs together, 10 columns a length built); a watchtower is marked from its top; who has no blocks lets the crew put a length up ({@link #raise}). What stands nowhere on the map
 *   guards nothing;</li>
 *   <li><b>the ground of the fight</b> ({@link #survey}): the side they come from, by the way their camp lies; they form up beyond the walls, ours stand where they stand, else on the towers and
 *   the steps behind the walls; the nearest gate is rammed open ({@link #ram}), and who finds no gate climbs ({@link Raiders#onto}).</li>
 * </ul>
 */
final class Yard {
    private Yard() {}

    /** Without a wall the base's yard goes this far round its middle; how far a wall may stand from it at the least; the margin behind their line. */
    static final int YARD = 16, FAR = 150, BEHIND_THEM = 14;
    /** How near a wall he looks to mark it; the columns of a length; how high a wall counts. */
    static final int LOOK = 12, COLUMNS = 10, HIGH = 6;
    /** How uneven the ground of one side of the fight may be, blocks from its middle height. */
    static final int UNEVEN = 5;

    /** Where the players said their base's middle is. */
    static final class Middle { String world = ""; int x, y, z; }

    // ------------------------------------------------------------------ where
    /** Is the base on a detailed map of this server (nothing is loaded for the answer). */
    static boolean there() {
        if (Raids.onTheRun()) return false;
        if (Raids.st.middle != null) return Maps.there(Raids.st.middle.world);
        WorldMap.Unique u = under();
        return u != null && Maps.there(u.world()) || site() != null;
    }

    /** The local map the shelter lies under. */
    private static WorldMap.Unique under() {
        WorldMap.Place h = Raids.st.home != null || Travel.map == null ? null : Crews.home();
        return h == null ? null : Places.under(h.i() + 0.5, h.j() + 0.5);
    }

    /** The GM's prepared site in the new base's sector. */
    private static WorldMap.OnUnique site() {
        WorldMap.Place h = Raids.st.home == null || Menus.pl == null || Menus.pl.chests == null ? null : Crews.home();
        return h == null ? null : Camps.site(Menus.pl.chests.store.sites, h.i() + 0.5, h.j() + 0.5, 0.5);
    }

    /** The base's middle on the detailed map, or null: it stands on none. */
    static Location middle() {
        if (!there()) return null;
        Middle m = Raids.st.middle;
        if (m != null) { World w = Maps.world(m.world); return w == null ? null : new Location(w, m.x + 0.5, m.y, m.z + 0.5); }
        WorldMap.Unique u = under();
        if (u != null) { World w = Maps.world(u.world()); return w == null ? null : Maps.arrival(w); }
        WorldMap.OnUnique s = site();
        World w = s == null ? null : Maps.world(s.u().world());
        return w == null ? null : new Location(w, s.x() + 0.5, top(w, s.x(), s.z()) + 1, s.z() + 0.5);
    }

    private static int top(World w, int x, int z) { return Battle.orElse(() -> w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES), () -> w.getHighestBlockYAt(x, z)); }

    static String here(Player p) {
        Middle m = new Middle();
        m.world = p.getWorld().getName(); m.x = p.getLocation().getBlockX(); m.y = p.getLocation().getBlockY(); m.z = p.getLocation().getBlockZ();
        Raids.st.middle = m;
        Raids.save();
        return "The base's middle is here (" + m.x + ", " + m.z + "). A raid comes at what stands round it.";
    }

    // ------------------------------------------------------------------ what stands where
    static boolean tower(Production.Building b) { return b.kind() != null && Production.Kind.at(b.kind().sight_tiers, b.tier) > 0; }

    /** The lengths of it that stand on the map (a begun one counts). */
    static int lengths(Production.Building b) { return Math.min(Math.max(1, b.units), (b.at.size() + COLUMNS - 1) / COLUMNS); }

    /** The walls, trenches and towers built, each to be marked. */
    static List<Production.Building> defences(Production p) {
        List<Production.Building> l = new ArrayList<>();
        for (Production.Building b : p.buildings) if (b.kind() != null && (Ground.wall(b.kind(), b.tier) || tower(b))) l.add(b);
        return l;
    }

    private static Set<Long> marked(Production p, String world) {
        Set<Long> s = new HashSet<>();
        for (Production.Building b : p.buildings) if (b.world.equals(world) && !tower(b)) for (int[] c : b.at) s.add(Ground.key(c[0], c[2]));
        return s;
    }

    private static boolean open(World w, int x, int y, int z) { return w.getBlockAt(x, y, z).isPassable(); }

    /** A block that stands free on one side at least: a wall's, not the ground's. */
    private static boolean free(World w, int x, int y, int z) { return !open(w, x, y, z) && (open(w, x + 1, y, z) || open(w, x - 1, y, z) || open(w, x, y, z + 1) || open(w, x, y, z - 1)); }

    /** The wall's column through this block: its foot and the y over its top; null: none. */
    private static int[] column(World w, int x, int y, int z) {
        if (!free(w, x, y, z)) return null;
        int lo = y, hi = y;
        while (y - lo < HIGH && free(w, x, lo - 1, z)) lo--;
        while (hi - lo < HIGH && !open(w, x, hi + 1, z)) hi++;
        return new int[]{x, lo, z, hi + 1};
    }

    /** All of a wall that hangs together from this block, at most {@code most} columns, one after another from its end: the same stuff, a step up or down at a time, a gap of one between posts; null: this one is marked already. */
    static List<int[]> wall(World w, Block hit, int most, Set<Long> taken) {
        int[] c0 = column(w, hit.getX(), hit.getY(), hit.getZ());
        if (c0 == null) return List.of();
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {   // he looked at the step behind it: the wall is what is higher
            int[] c = column(w, hit.getX() + d[0], hit.getY(), hit.getZ() + d[1]);
            if (c != null && c[3] > c0[3]) c0 = c;
        }
        if (taken.contains(Ground.key(c0[0], c0[2]))) return null;
        Set<Material> stuff = new HashSet<>();
        for (int y = c0[1]; y < c0[3]; y++) stuff.add(w.getBlockAt(c0[0], y, c0[2]).getType());
        Map<Long, int[]> all = new HashMap<>();
        int[] end = c0;
        for (int pass = 0; pass < 2; pass++) {   // the second time from its far end, so that ten columns in a row are one length
            all.clear();
            Deque<int[]> q = new ArrayDeque<>(List.of(end));
            List<int[]> out = new ArrayList<>(List.of(end));
            all.put(Ground.key(end[0], end[2]), end);
            int cap = pass == 0 ? Math.max(most, 1) * 4 : most;
            while (!q.isEmpty() && out.size() < cap) {
                int[] a = q.poll();
                List<int[]> near = new ArrayList<>();
                for (int r = 1; r <= 2; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (Math.max(Math.abs(dx), Math.abs(dz)) == r) near.add(new int[]{dx, dz});
                near.sort(Comparator.comparingInt(d -> d[0] * d[0] + d[1] * d[1]));
                for (int[] d : near) {
                    int x = a[0] + d[0], z = a[2] + d[1];
                    if (all.containsKey(Ground.key(x, z)) || taken.contains(Ground.key(x, z))) continue;
                    int[] c = null;
                    for (int dy : new int[]{0, 1, -1}) if (c == null && stuff.contains(w.getBlockAt(x, a[1] + dy, z).getType())) c = column(w, x, a[1] + dy, z);
                    if (c == null || out.size() >= cap) continue;
                    all.put(Ground.key(x, z), c);
                    out.add(c);
                    q.add(c);
                }
            }
            if (pass == 1) return out;
            if (out.size() <= most) end = out.get(out.size() - 1);   // more of it than was built: from where he looks
        }
        return List.of();
    }

    /** All of a trench from this column of its floor: what lies a block at least under the ground beside it. */
    static List<int[]> trench(World w, int x0, int y0, int z0, int most, Set<Long> taken) {
        List<int[]> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>(Set.of(Ground.key(x0, z0)));
        Deque<int[]> q = new ArrayDeque<>(List.of(new int[]{x0, y0, z0}));
        while (!q.isEmpty() && out.size() < most) {
            int[] a = q.poll();
            int deep = 0;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { int n = 0; while (n < 3 && !open(w, a[0] + d[0], a[1] + n, a[2] + d[1])) n++; deep = Math.max(deep, n); }
            if (deep == 0 || !open(w, a[0], a[1], a[2]) || open(w, a[0], a[1] - 1, a[2])) continue;
            out.add(new int[]{a[0], a[1], a[2], a[1] + deep});
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int dy = -1; dy <= 1; dy++) {
                int x = a[0] + d[0], y = a[1] + dy, z = a[2] + d[1];
                if (open(w, x, y, z) && !open(w, x, y - 1, z) && !taken.contains(Ground.key(x, z)) && seen.add(Ground.key(x, z))) q.add(new int[]{x, y, z});
            }
        }
        return out;
    }

    /** The one who looks at a wall (stands in a trench, on a tower) says: this is it. */
    static String mark(Player p, Production.Building b) {
        Location mid = middle();
        Production pr = Menus.pl.production;
        if (mid == null) return "! the base stands on no detailed map of this server";
        World w = p.getWorld();
        Location l = p.getLocation();
        if (!w.equals(mid.getWorld())) return "! the base stands on another map: go home first";
        double reach = Math.max(FAR, pr.perimeter / 2);
        if (Math.hypot(l.getX() - mid.getX(), l.getZ() - mid.getZ()) > reach) return "! " + Math.round(l.distance(mid)) + " blocks from the base's middle: too far to be a part of it";
        if (!b.world.equals(w.getName())) { b.at.clear(); b.world = w.getName(); }
        if (tower(b)) {
            int[] f = {l.getBlockX(), (int) Math.ceil(l.getY() - 0.01), l.getBlockZ()};
            b.at.removeIf(c -> Math.hypot(c[0] - f[0], c[2] - f[2]) < 4);
            while (b.at.size() >= Math.max(1, b.units)) b.at.remove(0);
            b.at.add(f);
            pr.save();
            return "This is " + b.name + ": one of ours stands here when they come (" + b.at.size() + " of " + Math.max(1, b.units) + " marked).";
        }
        int left = Math.max(1, b.units) * COLUMNS - b.at.size();
        if (left <= 0) return "! all " + Math.max(1, b.units) + " lengths of " + b.name + " are marked: take the marks off first, or build on";
        Set<Long> taken = marked(pr, w.getName());
        List<int[]> c;
        if (b.kind.equals("Trench")) c = trench(w, l.getBlockX(), (int) Math.ceil(l.getY() - 0.01), l.getBlockZ(), left, taken);
        else {
            var hit = Battle.orElse(() -> w.rayTraceBlocks(p.getEyeLocation(), p.getEyeLocation().getDirection(), LOOK, FluidCollisionMode.NEVER, true), () -> null);
            Block t = hit == null ? null : hit.getHitBlock();
            if (t == null) return "! look at one of its blocks, no farther than " + LOOK + " from you";
            c = wall(w, t, left, taken);
            if (c == null) return "! this one is marked already";
        }
        if (c.isEmpty()) return b.kind.equals("Trench") ? "! stand on the trench's floor" : "! this is no wall: nothing stands free here";
        b.at.addAll(c);
        pr.save();
        return "This is " + b.name + ": " + c.size() + " m of it (" + b.at.size() + " of " + Math.max(1, b.units) * COLUMNS + " m stand on the map).";
    }

    // the 268th (Marek 12-31: *"I think we already have a buildingsystem on place that should cover this"*): the order names the place, the crew's work ends with it standing there
    static final int[] DX = {0, -1, 0, 1}, DZ = {1, 0, -1, 0};   // the way he looks in quarter turns, as {@link Climbing#wall} reads it

    /** Can he show the crew where, now: a wall, a trench or a tower, he at the base on its own map? */
    static boolean shows(Player p, String kind, int tier) {
        Production.Kind k = Production.KINDS.get(kind);
        Location mid = k == null || !Ground.wall(k, tier) && Production.Kind.at(k.sight_tiers, tier) <= 0 ? null : middle();
        return mid != null && p.getWorld().equals(mid.getWorld()) && Math.hypot(p.getX() - mid.getX(), p.getZ() - mid.getZ()) <= Math.max(FAR, Menus.pl.production.perimeter / 2);
    }

    /** Where he stands and looks, as the order carries it ({@link Production#start}). */
    static String look(Player p) {
        Location l = p.getLocation();
        return "@" + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ() + "," + Math.floorMod(Math.round(l.getYaw() / 90f), 4) + "," + l.getWorld().getName();
    }

    static void spot(Production.Job j, String look) {
        String[] f = look.split(",", 5);
        if (f.length < 5) return;
        j.spot = new int[]{Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3])};
        j.spotWorld = f[4];
    }

    /** What the crew has just built, put up where it was ordered; the next run goes on from its end. */
    static String stand(Production.Building b, Production.Job j) {
        Location mid = middle();
        if (mid == null || !mid.getWorld().getName().equals(j.spotWorld)) return "it stands nowhere on the map yet";
        int n = up(mid, b, j.spot[0], j.spot[1], j.spot[2], j.spot[3]);
        if (!tower(b)) { j.spot[0] += DX[j.spot[3]] * COLUMNS; j.spot[2] += DZ[j.spot[3]] * COLUMNS; }
        else { j.spot[0] += DX[j.spot[3]] * 8; j.spot[2] += DZ[j.spot[3]] * 8; }
        return n == 0 ? "no room for it where you showed: put it up elsewhere (Defence, The base on the map)" : tower(b) ? "it stands on the map" : n + " m of it stand on the map";
    }

    /** One built and not yet standing is put up by the crew from where he stands, the way he looks. */
    static String raise(Player p, Production.Building b) {
        Location mid = middle(), l = p.getLocation();
        if (mid == null || !p.getWorld().equals(mid.getWorld())) return "! only at the base, on its own map";
        if (b.world.equals(p.getWorld().getName()) && b.at.size() + (tower(b) ? 1 : COLUMNS) > Math.max(1, b.units) * (tower(b) ? 1 : COLUMNS)) return "! every " + (tower(b) ? "one" : "length") + " of " + b.name + " stands already";
        int n = up(mid, b, l.getBlockX(), l.getBlockY(), l.getBlockZ(), Math.floorMod(Math.round(l.getYaw() / 90f), 4));
        if (n == 0) return "! no room for it here";
        Menus.pl.production.save();
        return tower(b) ? b.name + " put up (" + b.at.size() + " of " + Math.max(1, b.units) + " stand on the map)."
                : n + " m of " + b.name + (b.kind.equals("Trench") ? " dug (" : " put up (") + b.at.size() + " of " + Math.max(1, b.units) * COLUMNS + " m stand on the map).";
    }

    private static final Set<Material> SOIL = Set.of(Material.DIRT, Material.GRASS_BLOCK, Material.COARSE_DIRT, Material.PODZOL, Material.ROOTED_DIRT, Material.MUD, Material.CLAY, Material.SAND, Material.RED_SAND,
            Material.GRAVEL, Material.DIRT_PATH, Material.FARMLAND, Material.MYCELIUM, Material.MOSS_BLOCK, Material.SNOW_BLOCK);

    /** Put up from this block the way {@code turn} goes, on the ground as it lies, nothing torn down: a wall two high with the step behind it on the middle's side, a trench a block deep in soil, a
     *  watchtower where a 3 x 7 yard is free. Its metres that stand (a tower 1), 0: no room. */
    private static int up(Location mid, Production.Building b, int px, int py, int pz, int turn) {
        Production pr = Menus.pl.production;
        World w = mid.getWorld();
        if (!b.world.equals(w.getName())) { b.at.clear(); b.world = w.getName(); }
        int dx = DX[turn], dz = DZ[turn], y = py, n = 0;
        Set<Long> taken = marked(pr, w.getName());
        if (tower(b)) {
            int cx = px + dx * 3, cz = pz + dz * 3, foot = Camps.surface(w, cx, py - 1, cz) + 1;
            for (int x = cx - 1; x <= cx + 1; x++) for (int z = cz - 4; z <= cz + 2; z++) {
                if (Camps.surface(w, x, foot - 1, z) + 1 > foot || taken.contains(Ground.key(x, z))) return 0;
                for (int k = 0; k < 6; k++) if (!open(w, x, foot + k, z)) return 0;
            }
            Ground.tower(w, cx, foot, cz);
            b.at.add(new int[]{cx, foot + 4, cz + 1});
            return 1;
        }
        if (b.kind.equals("Trench")) {
            for (int k = 0; k < COLUMNS; k++) {
                int x = px + dx * k, z = pz + dz * k, top = Camps.surface(w, x, y - 1, z);
                if (taken.contains(Ground.key(x, z)) || !SOIL.contains(w.getBlockAt(x, top, z).getType()) || open(w, x, top - 1, z)) continue;
                y = top + 1;
                w.getBlockAt(x, top + 1, z).setType(Material.AIR, false);   // the grass on it
                w.getBlockAt(x, top, z).setType(Material.AIR, false);
                b.at.add(new int[]{x, top, z, top + 1});
                n++;
            }
            return n;
        }
        int side = (mid.getX() - px - 0.5) * -dz + (mid.getZ() - pz - 0.5) * dx >= 0 ? 1 : -1, sx = -dz * side, sz = dx * side;
        Material m = Ground.stuff(b.kind);
        for (int k = 1; k <= COLUMNS; k++) {
            int x = px + dx * k, z = pz + dz * k, foot = Camps.surface(w, x, y - 1, z) + 1;
            if (taken.contains(Ground.key(x, z)) || !open(w, x, foot, z) || !open(w, x, foot + 1, z)) continue;   // something stands there already
            y = foot;
            w.getBlockAt(x, foot, z).setType(m, false);
            w.getBlockAt(x, foot + 1, z).setType(m, false);
            int bx = x + sx, bz = z + sz, step = Camps.surface(w, bx, foot - 1, bz) + 1;
            if (open(w, bx, step, bz) && step <= foot) w.getBlockAt(bx, step, bz).setType(Material.COARSE_DIRT, false);
            b.at.add(new int[]{x, foot, z, foot + 2});
            n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ the fight's ground
    /** The lengths standing on this map, ten columns each. */
    static List<Ground.Work> works(Production p, String world) {
        List<Ground.Work> l = new ArrayList<>();
        for (Production.Building b : p.buildings) {
            if (b.kind() == null || b.condition <= 0 || !b.world.equals(world) || tower(b) || !Ground.wall(b.kind(), b.tier)) continue;
            Ground.Work w = null;
            for (int k = 0; k < b.at.size(); k++) {
                if (k % COLUMNS == 0) l.add(w = Ground.work(b));
                int[] c = b.at.get(k);
                w.cells.put(Ground.key(c[0], c[2]), new int[]{c[1], c[3]});
            }
        }
        return l;
    }

    static List<int[]> tops(Production p, String world) {
        List<int[]> l = new ArrayList<>();
        for (Production.Building b : p.buildings) if (b.condition > 0 && b.world.equals(world) && tower(b)) l.addAll(b.at);
        return l;
    }

    /** Which way they come (a unit step on the map, x east, z south): from their nearest camp; nobody's known, from the south. */
    static double[] from(String key) {
        WorldMap.Place h = Travel.map == null ? null : Crews.home();
        double best = Double.MAX_VALUE, dx = 0, dz = 1;
        if (h != null) for (WorldMap.Src b : Travel.map.bases) {
            if (!b.key.equals(key) || b.cleared || b.gone) continue;
            double d = Travel.map.km(b.i + 0.5, b.j + 0.5, h.i() + 0.5, h.j() + 0.5);
            if (d < best && (b.i != h.i() || b.j != h.j())) { best = d; dx = b.j - h.j(); dz = b.i - h.i(); }
        }
        double n = Math.hypot(dx, dz);
        return new double[]{dx / n, dz / n};
    }

    /**
     * The ground one walks to from the base's middle and back, a block up or down at a time, inside this square: every column's height; through the marked walls (their gate is rammed, or they
     * climb) and any door. The streets, not the roofs beside them (City Park's lies twelve blocks over the shelter's steps).
     */
    static Map<Long, Integer> ground(World w, Location mid, int x0, int z0, int sz, List<Ground.Work> works) {
        Map<Long, int[]> walls = new HashMap<>();
        for (Ground.Work k : works) if (!k.trench) walls.putAll(k.cells);
        Map<Long, Integer> at = new HashMap<>();
        Deque<int[]> q = new ArrayDeque<>();
        int mx = Math.max(x0 + 3, Math.min(x0 + sz - 4, mid.getBlockX())), mz = Math.max(z0 + 3, Math.min(z0 + sz - 4, mid.getBlockZ()));
        for (int r = 0; r <= 6 && q.isEmpty(); r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (!q.isEmpty() || Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            boolean same = mx == mid.getBlockX() && mz == mid.getBlockZ();
            int y0 = same ? mid.getBlockY() : top(w, mx + dx, mz + dz) + 1;
            for (int dy : new int[]{0, 1, -1, 2, -2}) if (q.isEmpty() && walkable(w, mx + dx, y0 + dy, mz + dz)) { q.add(new int[]{mx + dx, y0 + dy, mz + dz}); at.put(Ground.key(mx + dx, mz + dz), y0 + dy); }
        }
        while (!q.isEmpty()) {
            int[] a = q.poll();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = a[0] + d[0], z = a[2] + d[1];
                long k = Ground.key(x, z);
                if (x < x0 || z < z0 || x >= x0 + sz || z >= z0 + sz || at.containsKey(k)) continue;
                int[] c = walls.get(k);
                if (c != null) { if (Math.abs(c[0] - a[1]) <= 2) { at.put(k, c[0]); q.add(new int[]{x, c[0], z}); } continue; }
                for (int dy : new int[]{0, 1, -1}) if (walkable(w, x, a[1] + dy, z)) { at.put(k, a[1] + dy); q.add(new int[]{x, a[1] + dy, z}); break; }
            }
        }
        return at;
    }

    private static boolean walkable(World w, int x, int y, int z) { return door(w.getBlockAt(x, y, z)) && door(w.getBlockAt(x, y + 1, z)) && w.getBlockAt(x, y - 1, z).getType().isSolid(); }

    private static boolean door(Block b) { return b.isPassable() || Battle.orElse(() -> b.getBlockData() instanceof Openable, () -> false); }

    /** The median height of these spots, and those within {@link #UNEVEN} of it: the ground of one side, no roof over it. */
    private static List<Arena.Spot> level(List<Arena.Spot> l) {
        if (l.isEmpty()) return l;
        List<Integer> y = new ArrayList<>(l.stream().map(Arena.Spot::y).toList());
        Collections.sort(y);
        int m = y.get(y.size() / 2);
        return new ArrayList<>(l.stream().filter(s -> Math.abs(s.y() - m) <= UNEVEN).toList());
    }

    private static void thin(List<Arena.Spot> l, List<Arena.Spot> from, int most) {
        for (Arena.Spot s : from) if (l.size() < most && l.stream().noneMatch(o -> Math.abs(o.x() - s.x()) <= 1 && Math.abs(o.z() - s.z()) <= 1)) l.add(s);
    }

    /**
     * The 128 blocks of the fight round the base's side toward {@code dir}, as they stand: our places (the towers, then the steps behind the walls from which one sees over them, then the yard), the
     * yard's own, theirs {@code dist} blocks beyond the walls, and in the yard for whom nobody saw; {@code works}: the lengths. Null: they would have nowhere to stand (a river, a cliff).
     */
    static Arena.Layout survey(Location mid, double[] dir, int dist, List<int[]> tops, List<Ground.Work> works, boolean unseen) {
        World w = mid.getWorld();
        double mx = mid.getX(), mz = mid.getZ(), dx = dir[0], dz = dir[1], r = 0;
        for (Ground.Work k : works) for (long c : k.cells.keySet()) {
            double ox = (int) (c >> 32) + 0.5 - mx, oz = (int) c + 0.5 - mz;
            if (Math.abs(ox * -dz + oz * dx) <= 40) r = Math.max(r, ox * dx + oz * dz);
        }
        if (r <= 0) r = YARD;
        int sz = Arena.SIZE;
        double along = unseen ? 0 : r + dist + BEHIND_THEM - sz / 2.0;
        int x0 = (int) Math.floor(mx + dx * along) - sz / 2, z0 = (int) Math.floor(mz + dz * along) - sz / 2;
        WorldMap.Unique u = Places.of(w);
        if (u != null) { x0 = Math.max(0, Math.min(u.size() - sz, x0)); z0 = Math.max(0, Math.min(u.size() - sz, z0)); }
        List<Arena.Spot> far = new ArrayList<>(), yard = new ArrayList<>(), ring = new ArrayList<>(), wide = new ArrayList<>(), round = new ArrayList<>(), roofs = new ArrayList<>();
        Map<Long, Integer> walk = ground(w, mid, x0, z0, sz, works);
        Set<Long> walls = new HashSet<>();
        for (Ground.Work k : works) walls.addAll(k.cells.keySet());
        for (int x = x0 + 3; x < x0 + sz - 3; x++) for (int z = z0 + 3; z < z0 + sz - 3; z++) {
            double ox = x + 0.5 - mx, oz = z + 0.5 - mz, d = Math.hypot(ox, oz), on = ox * dx + oz * dz, aside = Math.abs(ox * -dz + oz * dx);
            boolean theirs = on >= r + 8 && on <= r + dist + BEHIND_THEM - 2, near = d <= 24;
            if (!theirs && !near && d < r + 8 || walls.contains(Ground.key(x, z))) continue;
            int y = top(w, x, z) + 1;
            if (!Arena.standing(w, x, y, z)) continue;
            Arena.Spot s = new Arena.Spot(x, y, z);
            if (walk.getOrDefault(Ground.key(x, z), Integer.MIN_VALUE) != y) { if (theirs && aside <= 40) roofs.add(s); continue; }   // under the open sky, and one walks there
            if (theirs) { wide.add(s); if (on >= r + dist - 2 && aside <= 40) far.add(s); }
            else if (d <= 10) yard.add(s);
            else if (near) ring.add(s);
            else if (d >= r + dist - 2) round.add(s);
        }
        if (far.size() < 24) far = wide;   // a street narrower than their line: nearer, or farther aside
        if (far.size() < 24) far = round;  // houses all along that side: they come by another street
        if (far.isEmpty()) far = level(roofs);   // the base shut in by what nobody marked
        yard = level(yard);
        if (unseen ? ring.isEmpty() : far.isEmpty()) return null;
        java.util.Random rnd = new java.util.Random(((long) mid.getBlockX() << 20) ^ mid.getBlockZ());
        for (List<Arena.Spot> l : List.of(far, yard, ring)) Collections.shuffle(l, rnd);
        List<Arena.Spot> ours = new ArrayList<>(), steps = new ArrayList<>(), rest = new ArrayList<>();
        for (int[] t : tops) if (in(x0, z0, sz, t[0], t[2]) && Arena.standing(w, t[0], t[1], t[2])) ours.add(new Arena.Spot(t[0], t[1], t[2]));
        for (Ground.Work k : works) for (var c : k.cells.entrySet()) {
            int x = (int) (c.getKey() >> 32), z = c.getKey().intValue(), foot = c.getValue()[0], over = c.getValue()[1];
            if ((x + 0.5 - mx) * dx + (z + 0.5 - mz) * dz < r - 30 || !in(x0, z0, sz, x, z)) continue;   // the walls at their back wait
            if (k.trench) { if (Arena.standing(w, x, foot, z)) steps.add(new Arena.Spot(x, foot, z)); continue; }
            Arena.Spot s = behind(w, x, z, foot, over, dx, dz, walls);
            if (s != null) (over - s.y() < 1.8 ? steps : rest).add(s);   // a step from which one shoots over it, else only its foot
        }
        steps.sort(Comparator.comparingDouble(s -> Math.abs((s.x() + 0.5 - mx) * -dz + (s.z() + 0.5 - mz) * dx)));
        thin(ours, steps, 40);
        thin(ours, yard, 40);
        thin(ours, rest, 48);
        if (yard.isEmpty()) yard = ours;
        if (ours.isEmpty()) { ours.add(new Arena.Spot(mid.getBlockX(), mid.getBlockY(), mid.getBlockZ())); if (yard.isEmpty()) yard = ours; }
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (List<Arena.Spot> l : List.of(ours, yard, unseen ? ring : far)) for (Arena.Spot s : l) { lo = Math.min(lo, s.y()); hi = Math.max(hi, s.y()); }
        List<Arena.Spot> apart = new ArrayList<>(), near = new ArrayList<>();
        thin(apart, far, 64);
        thin(near, ring, 48);
        return new Arena.Layout("town", x0, z0, sz, ours, yard, apart.isEmpty() ? near : apart, near.isEmpty() ? apart : near, lo - 8, hi + 24);
    }

    private static boolean in(int x0, int z0, int sz, int x, int z) { return x >= x0 + 3 && z >= z0 + 3 && x < x0 + sz - 3 && z < z0 + sz - 3; }

    /** Where one of ours stands behind this column of a wall: the side away from them, the highest he can stand and still have it to his chest. */
    private static Arena.Spot behind(World w, int x, int z, int foot, int over, double dx, double dz, Set<Long> walls) {
        int bx = Math.abs(dx) >= Math.abs(dz) ? -(int) Math.signum(dx) : 0, bz = bx != 0 ? 0 : -(int) Math.signum(dz);
        for (int k = 1; k <= 2; k++) {
            int cx = x + bx * k, cz = z + bz * k;
            if (walls.contains(Ground.key(cx, cz))) continue;
            for (int y = over - 1; y >= foot - 1; y--) if (Arena.standing(w, cx, y, cz)) return new Arena.Spot(cx, y, cz);
        }
        return null;
    }

    /** Each keeps his own place in the base, if he stands on this ground; the others the next free one; then the places left for those who stand with them. */
    static Arena.Layout own(Arena.Layout lay, List<Player> party, World w, boolean unseen) {
        List<Arena.Spot> next = new ArrayList<>(unseen ? lay.open() : lay.cover()), l = new ArrayList<>();
        int n = 0;
        for (Player q : party) {
            Location at = q.getLocation();
            int y = (int) Math.ceil(at.getY() - 0.01);
            boolean his = !Locals.is(q.getUniqueId()) && at.getWorld().equals(w) && in(lay.x0(), lay.z0(), lay.size(), at.getBlockX(), at.getBlockZ()) && y > lay.y0() && y < lay.y1() - 2
                    && Arena.standing(w, at.getBlockX(), y, at.getBlockZ());
            Arena.Spot s = his ? new Arena.Spot(at.getBlockX(), y, at.getBlockZ()) : next.get(Math.min(next.size() - 1, n++));
            l.add(s);
        }
        for (Arena.Spot s : next) if (!l.contains(s)) l.add(s);
        return new Arena.Layout(lay.terrain(), lay.x0(), lay.z0(), lay.size(), l, l, lay.far(), lay.ring(), lay.y0(), lay.y1());
    }

    /** An open door or gate is a way through (a door in its frame has a shape and is no passable block). */
    static boolean way(Block b) { return b.isPassable() || Battle.orElse(() -> b.getBlockData() instanceof Openable o && o.isOpen(), () -> false); }

    /** The gate in the walls nearest to them is rammed open; false: there is none (they climb). */
    static boolean ram(World w, List<Ground.Work> works, double x, double z) {
        List<Block> gates = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        for (Ground.Work k : works) if (!k.trench) for (var c : k.cells.entrySet()) {
            int cx = (int) (c.getKey() >> 32), cz = c.getKey().intValue();
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = c.getValue()[0]; y < c.getValue()[0] + 2; y++) {
                Block b = w.getBlockAt(cx + dx, y, cz + dz);
                if (seen.add(b) && Battle.orElse(() -> b.getBlockData() instanceof Openable, () -> false) && !b.getType().name().endsWith("TRAPDOOR")) gates.add(b);
            }
        }
        if (gates.isEmpty()) return false;
        Block g = Collections.min(gates, Comparator.comparingDouble(b -> Math.hypot(b.getX() + 0.5 - x, b.getZ() + 0.5 - z)));
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -1; dy <= 2; dy++) {   // both its wings
            Block b = g.getRelative(dx, dy, dz);
            BlockData d = Battle.orElse(b::getBlockData, () -> null);
            if (d instanceof Openable o && !o.isOpen() && !b.getType().name().endsWith("TRAPDOOR")) { o.setOpen(true); b.setBlockData(d, false); }
        }
        return true;
    }

    // ------------------------------------------------------------------ the page
    static void page(FalloutakPlugin pl, Player p) {
        Production pr = pl.production;
        Location mid = middle();
        List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        if (mid == null) lines.add(line("The base stands on no detailed map of this server: its walls are drawn as built when somebody comes.", net.kyori.adventure.text.format.NamedTextColor.GRAY));
        else {
            boolean home = p.getWorld().equals(mid.getWorld());
            lines.add(line("Whoever comes at the base fights on this map as you built it. Its middle: " + mid.getBlockX() + ", " + mid.getBlockZ() + (home ? ", " + Math.round(Math.hypot(p.getX() - mid.getX(), p.getZ() - mid.getZ()))
                    + " blocks from you" : ", on another map than you") + ".", net.kyori.adventure.text.format.NamedTextColor.WHITE));
            lines.add(line("Order a wall, a trench or a tower as any building (Work, the open ground): stand where it is to be, look along it and pick *Here on the map*; the crew puts it up there with the work and the "
                    + "materials it costs. Leave a gap for a gate: where there is none they climb. Would you rather lay the blocks yourselves? Then order it on the open ground, build it, and look at it (stand on a tower, in a trench) "
                    + "and say which one it is. Blocks nobody ordered only hide you.", net.kyori.adventure.text.format.NamedTextColor.GRAY));
            for (Production.Building d : defences(pr)) {
                boolean t = tower(d);
                int all = Math.max(1, d.units) * (t ? 1 : COLUMNS), on = d.world.equals(mid.getWorld().getName()) ? d.at.size() : 0;
                String how = t ? on + " of " + all + " stand on the map" : on + " of " + all + " m stand on the map";
                lines.add(line(d.name + " " + Rules.roman(d.tier) + ": " + how + ".", on >= all ? net.kyori.adventure.text.format.NamedTextColor.GREEN : net.kyori.adventure.text.format.NamedTextColor.YELLOW));
                if (!home) continue;
                if (on < all || t) b.add(btn("This is " + d.name + " " + Rules.roman(d.tier), t ? "you stand on its top" : d.kind.equals("Trench") ? "you stand in it" : "you look at it", x -> { say(x, mark(x, d)); page(pl, x); }));
                if (on + (t ? 1 : COLUMNS) <= all) b.add(btn((t ? "Put up " : d.kind.equals("Trench") ? "Dig 10 m of " : "Put up 10 m of ") + d.name + " here", "it is paid for and stands nowhere yet: the crew puts it up from where you stand, the way you look", x -> { say(x, raise(x, d)); page(pl, x); }));
                if (on > 0) b.add(btn("Take the marks off " + d.name, "its blocks stay; mark it again as it stands now", x -> { d.at.clear(); pr.save(); page(pl, x); }));
            }
            if (home) b.add(btn("The base's middle is where I stand", "they come at what stands round it", x -> { say(x, here(x)); page(pl, x); }));
        }
        if (mid == null && Places.of(p.getWorld()) != null && !Raids.onTheRun()) b.add(btn("The base's middle is where I stand", "this map is where it is fought for", x -> { say(x, here(x)); page(pl, x); }));
        Menus.menu(p, "The base on the map", lines, b, x -> Raids.menu(pl, x));
    }
}
