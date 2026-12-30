package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * THE BASE'S WALLS IN A FIGHT (TODO 280; the 261st: *"yes, obviously. Why would we otherwise make all the work with defenses?"*, the form RULED in the 264th): what each length stops,
 * and who stands behind it. The fight itself is on the base as the players built it on the detailed map (the 265th: *"the base is build by players and on the detailed map, so it would not
 * need to be generated"*: {@link Yard}); {@link #lay} only DRAWS a base where there is no such map (a new base out in the land, a server without the worlds) [the drawing mine]: one side of
 * its perimeter (100 blocks) across the map and the first of the two sides that run back from it; as much of it walled as the lengths enclose of the whole ({@link Production#perimeter}), a
 * fair sample of its kinds with the best at the gate, a trench where no wall stands, the gate in the middle rammed open, a watchtower for each built (three at most), its lamps, its houses.
 * <p>The walls stop what they stop by the SHIELDS' LAW (`07e` §1d: *"all defensive buildings should have some DT+DR+health"*, the 137th): whoever stands close behind
 * one is covered from its front; standing at a wall to his chest, his head and arms show over it ({@link #covers}); it wears by what it stopped, and the worn share comes off the building
 * after the fight ({@link #wear}). The enemies come from the south (+z), as on every battle map.</p>
 */
final class Ground {
    private Ground() {}

    /** A side of the perimeter on the map, its pieces of 10 blocks (a length of wall), the two flanks' pieces shown, the gate's width; the most towers and houses drawn. */
    static final int SIDE = 100, PIECE = 10, FLANK = 2, GATE = 3, TOWERS = 3, HOUSES = 8;
    /** How close behind a wall he is covered; in a trench he stands in it. */
    static final double BEHIND = 2.2;

    /** One length of the defences on the map: its columns ({@link #key}: the foot's y and the y over its top); what it stops, its health and what it has stopped. Drawn ({@link #lay}): its blocks
     *  {@code x0..x1} at {@code z} (a flank's: {@code x0 == x1}, {@code z0..z}). */
    static final class Work {
        String id = "", kind = "", name = "";
        int tier, x0, x1, z0, z, y;
        int dt;
        double dr, health, worn;
        boolean trench, flank;
        /** A flank's outside: −1 west, 1 east. */
        int out;
        final Map<Long, int[]> cells = new LinkedHashMap<>();
    }

    /** A length of this building as it stands today: what it stops and its health. */
    static Work work(Production.Building b) {
        Production.Kind k = b.kind();
        Work w = new Work();
        w.id = b.id; w.kind = b.kind; w.tier = b.tier; w.name = b.kind.toLowerCase(java.util.Locale.ROOT);
        w.dt = (int) Math.round(Production.Kind.at(k.dt_tiers, b.tier));
        w.dr = Production.Kind.at(k.dr_tiers, b.tier);
        w.health = Production.Kind.at(k.health_tiers, b.tier) * b.condition / 100;
        w.trench = b.kind.equals("Trench");
        return w;
    }

    static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    /** What stands: its lengths (the best first), its towers, its lamps, its houses (each a kind). */
    record Plan(List<Work> lengths, int towers, boolean lamps, List<String> houses, double share) {}

    static boolean wall(Production.Kind k, int tier) { return k != null && k.length && Production.Kind.at(k.dt_tiers, tier) > 0; }

    /** How much of a bullet's harm a length lets by: the 7.62 machine gun's top round (26, `07e` §1d) through its DT and DR. */
    static final double TOP_ROUND = 26;
    static double lets(double dt, double dr) { return Math.max(0, TOP_ROUND - dt) * (1 - dr) / TOP_ROUND; }

    /** The defences and the houses of a base as they stand (a broken one is none). */
    static Plan plan(Production p) { return plan(p, false); }

    /** {@code marked}: the base stands on a detailed map, so only the lengths and towers that stand there count ({@link Yard#mark}). */
    static Plan plan(Production p, boolean marked) {
        List<Work> l = new ArrayList<>();
        int towers = 0;
        boolean lamps = false;
        List<String> houses = new ArrayList<>();
        for (Production.Building b : p.buildings) {
            Production.Kind k = b.kind();
            if (k == null || b.condition <= 0) continue;
            if (wall(k, b.tier)) {
                for (int n = 0; n < (marked ? Yard.lengths(b) : Math.max(1, b.units)); n++) l.add(work(b));
            } else if (Production.Kind.at(k.sight_tiers, b.tier) > 0) towers += marked ? Math.min(b.at.size(), Math.max(1, b.units)) : Math.max(1, b.units);
            else if (b.kind.equals("Lights and alarms")) lamps = true;
            else if (!k.length && !Vehicles.is(b) && !Fields.is(b) && (k.outdoors || p.aboveGround) && k.floor(b.tier) > 0) houses.add(b.kind);
        }
        l.sort(java.util.Comparator.comparingDouble((Work w) -> lets(w.dt, w.dr) + (w.trench ? 0.001 : 0)));   // the best first; of equals a wall before a trench
        double share = p.perimeter <= 0 ? 0 : Math.min(1, l.size() * Production.WALL_M / p.perimeter);
        return new Plan(l, towers, lamps, houses, share);
    }

    /**
     * How many times longer the defenders last behind what is built, as whoever looks at it from outside reckons (`05e` §3: *"good walls mean fewer raids"*): the
     * share of the perimeter walled, each length by the shot it lets by, never under a quarter (over a wall there is always a head to aim at) [mine].
     */
    static double worth(Plan p) {
        if (p.lengths.isEmpty()) return 1;
        double by = 0;
        for (Work w : p.lengths) by += Math.max(0.25, lets(w.dt, w.dr));
        by /= p.lengths.size();
        return 1 / (1 - p.share * (1 - by));
    }

    /**
     * Where the pieces stand: the front's ten from the gate outwards, then the flanks' from the corners back; a fair sample of the whole perimeter (a quarter of it in
     * stone, a quarter of these in stone), the best at the gate, what is not enclosed open at the ends.
     */
    static List<Work> place(Plan p, int x0, int z, int y) {
        List<int[]> at = new ArrayList<>();
        for (int k = 0; k < SIDE / PIECE / 2; k++) { at.add(new int[]{SIDE / PIECE / 2 - 1 - k, 0}); at.add(new int[]{SIDE / PIECE / 2 + k, 0}); }
        for (int k = 0; k < FLANK; k++) { at.add(new int[]{k, -1}); at.add(new int[]{k, 1}); }
        List<Work> out = new ArrayList<>();
        double all = p.share <= 0 ? 1 : p.lengths.size() / p.share;   // the lengths the whole perimeter takes
        for (int k = 0; k < at.size(); k++) {
            int from = (int) Math.floor((k + 0.5) * all / at.size());
            if (from >= p.lengths.size()) break;
            Work w = p.lengths.get(from);
            Work q = new Work();
            q.id = w.id; q.kind = w.kind; q.name = w.name; q.tier = w.tier; q.dt = w.dt; q.dr = w.dr; q.health = w.health; q.trench = w.trench; q.y = y;
            int[] a = at.get(k);
            if (a[1] == 0) { q.x0 = x0 + a[0] * PIECE; q.x1 = q.x0 + PIECE - 1; q.z0 = q.z = z; }
            else { q.flank = true; q.out = a[1]; q.x0 = q.x1 = a[1] < 0 ? x0 : x0 + SIDE - 1; q.z = z - 1 - a[0] * PIECE; q.z0 = q.z - PIECE + 1; }
            out.add(q);
        }
        return out;
    }

    /** What a wall is made of on the map. */
    static Material stuff(String kind) {
        return switch (kind) {
            case "Palisade" -> Material.SPRUCE_LOG;
            case "Brick wall" -> Material.BRICKS;
            case "Stone wall" -> Material.COBBLESTONE;
            case "Concrete wall" -> Material.GRAY_CONCRETE;
            case "Gabion wall" -> Material.GRAVEL;
            default -> Material.STONE_BRICKS;
        };
    }

    /**
     * The map built: a field, the base's front across it at the party's line, whoever defends it behind the works; returns the layout with their spots (the towers'
     * tops first) and fills {@code works}. A wall is two high with a step behind it: he stands on the step, the wall to his chest.
     */
    static Arena.Layout lay(World w, Plan p, long seed, List<Work> works) {
        Arena.Layout f = Arena.build(w, "field", seed, Arena.SIZE, 40);
        int x0 = f.x0() + (Arena.SIZE - SIDE) / 2, z = f.z0() + Arena.ESCAPE + 2, y = Arena.Y;
        for (int x = f.x0() + 2; x < f.x0() + Arena.SIZE - 2; x++)   // the yard and a strip before it are bare: nobody lets a bush grow up to his wall
            for (int q = f.z0() + 2; q <= z + 8; q++)
                for (int k = y; k < y + Arena.H; k++) air(w, x, k, q);
        works.addAll(place(p, x0, z, y));
        List<Arena.Spot> tops = new ArrayList<>(), line = new ArrayList<>(), yard = new ArrayList<>();
        int gate = x0 + SIDE / 2 - GATE / 2 - 1;
        for (Work q : works) {
            if (q.trench) {
                for (int x = q.x0; x <= q.x1; x++) for (int c = q.z0; c <= q.z; c++) {
                    if (!q.flank && x >= gate && x < gate + GATE) continue;
                    w.getBlockAt(x, y - 1, c).setType(Material.AIR, false);
                    q.cells.put(key(x, c), new int[]{y - 1, y});
                    if (!q.flank && (x - q.x0) % 3 == 1) line.add(new Arena.Spot(x, y - 1, c));
                }
                continue;
            }
            Material m = stuff(q.kind);
            for (int x = q.x0; x <= q.x1; x++) for (int c = q.z0; c <= q.z; c++) {
                if (!q.flank && x >= gate && x < gate + GATE) continue;   // the gate, rammed open
                q.cells.put(key(x, c), new int[]{y, y + 2});
                w.getBlockAt(x, y, c).setType(m, false);
                w.getBlockAt(x, y + 1, c).setType(m, false);
                int bx = q.flank ? x - q.out : x, bz = q.flank ? c : c - 1;
                w.getBlockAt(bx, y, bz).setType(Material.COARSE_DIRT, false);   // the step behind it
                if (!q.flank && (x - q.x0) % 3 == 1) line.add(new Arena.Spot(bx, y + 1, bz));
            }
        }
        for (int k = 0; k < Math.min(TOWERS, p.towers); k++) {
            int tx = k == 0 ? gate - 6 : k == 1 ? gate + GATE + 5 : x0 + 8, tz = z - 5;
            tower(w, tx, y, tz);
            tops.add(new Arena.Spot(tx, y + 4, tz + 1));
        }
        if (p.lamps) for (int x = x0 + 5; x < x0 + SIDE; x += 10) if (x < gate - 1 || x > gate + GATE) {
            w.getBlockAt(x, y, z - 4).setType(Material.OAK_FENCE, false);
            w.getBlockAt(x, y + 1, z - 4).setType(Material.OAK_FENCE, false);
            w.getBlockAt(x, y + 2, z - 4).setType(Material.LANTERN, false);
        }
        Set<String> seen = new LinkedHashSet<>(p.houses);
        int n = 0;
        for (String h : seen) {
            if (n >= HOUSES) break;
            house(w, x0 + 4 + n * 12, y, f.z0() + 8, h);
            n++;
        }
        for (int x = x0 + 4; x < x0 + SIDE - 4; x += 3) if (Arena.standing(w, x, y, z - 9)) yard.add(new Arena.Spot(x, y, z - 9));
        java.util.Random r = new java.util.Random(seed);
        int mid = x0 + SIDE / 2;
        line.sort(java.util.Comparator.comparingInt(s -> Math.abs(s.x() - mid)));   // the gate's sides first
        List<Arena.Spot> ours = new ArrayList<>(tops);
        ours.addAll(line);
        for (Arena.Spot s : yard) if (ours.size() < 24) ours.add(s);
        List<Arena.Spot> ring = new ArrayList<>();   // unseen till they are in: at the gate and in the yard's two ends
        for (int k = 0; k < 24; k++) {
            int rx = k % 2 == 0 ? mid - 12 + r.nextInt(25) : (r.nextBoolean() ? x0 + 6 + r.nextInt(14) : x0 + SIDE - 20 + r.nextInt(14)), rz = z - 3 + r.nextInt(3) + (k % 2 == 0 ? 6 : -10);
            if (Arena.standing(w, rx, y, rz) && ring.stream().noneMatch(s -> Math.abs(s.x() - rx) <= 1 && Math.abs(s.z() - rz) <= 1)) ring.add(new Arena.Spot(rx, y, rz));
        }
        return new Arena.Layout("the base", f.x0(), f.z0(), f.size(), ours, yard.isEmpty() ? ours : yard, f.far(), ring.isEmpty() ? f.ring() : ring, f.y0(), f.y1());
    }

    private static void air(World w, int x, int y, int z) { if (w.getBlockAt(x, y, z).getType() != Material.AIR) w.getBlockAt(x, y, z).setType(Material.AIR, false); }

    /** A tower: four posts, a floor four up with a rail to the south, steps behind it. */
    private static void tower(World w, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2) for (int k = 0; k < 3; k++) w.getBlockAt(x + dx, y + k, z + dz).setType(Material.STRIPPED_SPRUCE_LOG, false);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) w.getBlockAt(x + dx, y + 3, z + dz).setType(Material.SPRUCE_PLANKS, false);
        for (int dx = -1; dx <= 1; dx++) w.getBlockAt(x + dx, y + 4, z + 2).setType(Material.SPRUCE_FENCE, false);
        for (int dx = -1; dx <= 1; dx++) w.getBlockAt(x + dx, y + 3, z + 2).setType(Material.SPRUCE_PLANKS, false);
        for (int k = 0; k < 3; k++) for (int h = 0; h <= k; h++) w.getBlockAt(x, y + h, z - 4 + k).setType(Material.SPRUCE_PLANKS, false);   // three steps, then the floor
    }

    /** A house: a box of its stuff with a door to the yard. */
    private static void house(World w, int x, int y, int z, String kind) {
        Material m = kind.contains("Tent") ? Material.WHITE_WOOL : kind.contains("Pens") || kind.contains("Coop") || kind.contains("Granary") ? Material.OAK_PLANKS : Material.BRICKS;
        for (int dx = 0; dx < 7; dx++) for (int dz = 0; dz < 5; dz++) for (int k = 0; k < 4; k++) {
            boolean side = dx == 0 || dx == 6 || dz == 0 || dz == 4;
            boolean door = dz == 4 && dx == 3 && k < 2;
            if ((side || k == 3) && !door) w.getBlockAt(x + dx, y + k, z + dz).setType(m, false);
        }
    }

    // ------------------------------------------------------------------ the shields' law
    /**
     * Is this part of him behind a wall whose top is {@code rise} blocks over his feet [mine]: over his head all of him; to his chest his head, eyes and arms show while he stands, nothing once he
     * crouches or lies; to his knees his legs, crouched his body too, lying all of him.
     */
    static boolean covers(Rules.Part at, int stance, double rise) {
        boolean top = at == Rules.Part.HEAD || at == Rules.Part.EYES, arm = at == Rules.Part.LEFT_ARM || at == Rules.Part.RIGHT_ARM, body = at == Rules.Part.TORSO || at == Rules.Part.GROIN;
        return rise >= 1.8 || (rise >= 0.9 ? stance > 0 || !top && !arm : rise >= 0.4 && (stance > 1 || (stance == 1 ? !top : !top && !arm && !body)));
    }

    /** The length close before him on the shot's way that covers this part of him; null: none. In a trench he stands in it. */
    static Work covering(List<Work> works, double x, double y, double z, double fx, double fz, Rules.Part part, int stance) {
        double dx = fx - x, dz = fz - z, d = Math.hypot(dx, dz);
        long own = key((int) Math.floor(x), (int) Math.floor(z)), last = own;
        for (Work w : works) if (w.trench && w.worn < w.health) { int[] c = w.cells.get(own); if (c != null && covers(part, stance, c[1] - y)) return w; }
        for (double s = 0.1; s <= Math.min(BEHIND + 0.4, d); s += 0.1) {
            long k = key((int) Math.floor(x + dx / d * s), (int) Math.floor(z + dz / d * s));
            if (k == last) continue;
            last = k;
            for (Work w : works) if (!w.trench && w.worn < w.health) { int[] c = w.cells.get(k); if (c != null && c[0] <= y + 1.5 && covers(part, stance, c[1] - y)) return w; }
        }
        return null;
    }

    /** A hit on one who stands there: the length before him takes it first by the shields' law; returns what goes on. {@code who} "" = the player himself. */
    static double take(Battle.Fight f, Location at, Location from, Rules.Part part, int stance, double raw, double pen, String who, StringBuilder log) {
        if (f == null || f.works.isEmpty() || raw <= 0) return raw;
        Work w = covering(f.works, at.getX(), at.getY(), at.getZ(), from.getX(), from.getZ(), part, stance);
        if (w == null) return raw;
        double[] h = Battle.shieldHit(w.dt, w.dr, raw, pen);
        w.worn += h[1];
        if (log != null && log.indexOf(" The " + w.name + " takes") < 0)
            log.append(" The ").append(w.name).append(" takes ").append(h[0] <= 0.5 ? "it all." : Math.round(h[1]) + " of it, " + Math.round(h[0]) + " goes on" + (who.isEmpty() ? "." : " at " + who + "."));
        return h[0];
    }

    /** After the fight: the share of a standing building's health its lengths lost, off its condition; what was worn. A raid takes at least a point off each length that stopped something. */
    static List<String> wear(Production p, List<Work> works) {
        java.util.Map<String, double[]> by = new java.util.LinkedHashMap<>();
        for (Work w : works) if (w.worn > 0) { double[] v = by.computeIfAbsent(w.id, k -> new double[2]); v[0] += w.worn; v[1] = w.health; }
        List<String> out = new ArrayList<>();
        for (var e : by.entrySet()) for (Production.Building b : p.buildings) {
            if (!b.id.equals(e.getKey())) continue;
            double lost = Math.max(1, 100 * e.getValue()[0] / Math.max(1, e.getValue()[1] * Math.max(1, b.units)));
            b.condition = Math.max(0, b.condition - lost);
            out.add(b.name + " " + Math.round(b.condition) + " %");
        }
        return out;
    }
}
