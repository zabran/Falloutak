package cz.lollywood.falloutak;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

import java.util.Random;

/**
 * The 283rd: AN OLD DRIFT, a battle map of its own underground, for a quest's way with a {@code den} ({@link Quests.Way}). A miners' passage cut by hand, two wide and two high, bends twice past an old
 * working, a niche and a wider place to the fall that ends it. Who lives in it waits there, or comes out of it when the party was loud. Its shape and its numbers [mine, EXAMPLE].
 */
final class Drift {
    private Drift() {}

    static final int SIZE = 34;
    /** Its place in the arenas' world: past the beavers' lodge. */
    static final int X0 = 6 * Arena.SLOT, Z0 = 0;
    /** Its wider places: middle, radii, height (the way in, the old working, before the fall). */
    static final int[][] ROOMS = {{16, 28, 4, 3, 3}, {12, 14, 5, 4, 3}, {21, 6, 4, 3, 2}};
    /** The passage, corner by corner; the niche. */
    static final int[][] TUNNELS = {{16, 33, 16, 23, 11, 23, 11, 14}, {12, 14, 12, 9, 21, 9, 21, 6}, {11, 20, 6, 20}};
    /** So few at the least, however few come. */
    static final int LEAST = 4;

    // ------------------------------------------------------------------ the map
    static Arena.Layout build(World w, long seed) {
        Random r = new Random(seed);
        int y = Arena.Y;
        for (int x = -3; x < SIZE + 3; x++) for (int z = -3; z < SIZE + 3; z++) for (int h = -3; h <= 6; h++) set(w, x, y + h, z, h == -3 ? Material.BEDROCK : rock(r));
        for (int[] t : TUNNELS) for (int k = 0; k + 3 < t.length; k += 2) {
            int dx = Integer.signum(t[k + 2] - t[k]), dz = Integer.signum(t[k + 3] - t[k + 1]), n = 0;
            for (int x = t[k], z = t[k + 1]; ; x += dx, z += dz, n++) {
                for (int a = 0; a <= 1; a++) for (int b = 0; b <= 1; b++) for (int h = 0; h < 2; h++) set(w, x + a, y + h, z + b, Material.AIR);
                if (n % 6 == 3) prop(w, x, z, dx != 0);
                if (x == t[k + 2] && z == t[k + 3]) break;
            }
        }
        for (int[] m : ROOMS) for (int x = -m[2]; x <= m[2]; x++) for (int z = -m[3]; z <= m[3]; z++) {
            double d = Math.sqrt(x * x / (double) (m[2] * m[2]) + z * z / (double) (m[3] * m[3]));
            if (d <= 1) for (int h = 0; h < (d > 0.75 ? 2 : m[4]); h++) set(w, m[0] + x, y + h, m[1] + z, Material.AIR);
        }
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++)
            if (at(w, x, y, z).getType() == Material.AIR) { double u = r.nextDouble(); set(w, x, y - 1, z, u < 0.45 ? Material.GRAVEL : u < 0.8 ? Material.PACKED_MUD : Material.COBBLESTONE); }
        int[] fall = ROOMS[2];
        for (int x = -fall[2]; x <= fall[2]; x++) for (int z = -fall[3]; z <= -1; z++) for (int h = 0; h < 2; h++)   // the fall: what came down fills its far side
            if (at(w, fall[0] + x, y + h, fall[1] + z).getType() == Material.AIR && r.nextDouble() < (h == 0 ? 0.9 : 0.6)) set(w, fall[0] + x, y + h, fall[1] + z, r.nextBoolean() ? Material.COBBLESTONE : Material.GRAVEL);
        set(w, 13, y, 28, Material.LANTERN);   // the lamps by the way in
        set(w, 19, y, 29, Material.LANTERN);
        for (int x = -1; x < SIZE + 1; x++) for (int h = -1; h < 4; h++) set(w, x, y + h, SIZE, Material.BARRIER);
        List<Arena.Spot> party = spots(w, ROOMS[0]), theirs = spots(w, ROOMS[1]), near = passage(w);
        theirs.addAll(spots(w, ROOMS[2]));
        return new Arena.Layout("drift", X0, Z0, SIZE, party, party, theirs, near, Arena.Y - 3, Arena.Y + 6);
    }

    private static Material rock(Random r) { double u = r.nextDouble(); return u < 0.55 ? Material.STONE : u < 0.75 ? Material.ANDESITE : u < 0.9 ? Material.TUFF : u < 0.96 ? Material.COBBLESTONE : Material.DRIPSTONE_BLOCK; }

    /** A prop: two posts let into the walls and a beam over them. */
    private static void prop(World w, int x, int z, boolean alongX) {
        for (int i = -1; i <= 2; i++) {
            int px = alongX ? x : x + i, pz = alongX ? z + i : z;
            if (i == -1 || i == 2) for (int h = 0; h < 2; h++) if (at(w, px, Arena.Y + h, pz).getType() != Material.AIR) set(w, px, Arena.Y + h, pz, Material.STRIPPED_SPRUCE_LOG);
            set(w, px, Arena.Y + 2, pz, Material.SPRUCE_PLANKS);
        }
    }

    private static Block at(World w, int x, int y, int z) { return w.getBlockAt(X0 + x, y, Z0 + z); }

    private static void set(World w, int x, int y, int z, Material m) { Block b = at(w, x, y, z); if (b.getType() != m) b.setType(m, false); }

    private static boolean stands(Block b) { return b.getType() == Material.AIR && b.getRelative(0, 1, 0).getType() == Material.AIR && b.getRelative(0, -1, 0).getType().isSolid(); }

    /** Where one can stand in a room, two blocks apart. */
    private static List<Arena.Spot> spots(World w, int[] m) {
        List<Arena.Spot> l = new ArrayList<>();
        for (int x = -m[2] + 1; x < m[2]; x += 2) for (int z = -m[3] + 1; z < m[3]; z += 2) { Block b = at(w, m[0] + x, Arena.Y, m[1] + z); if (stands(b)) l.add(new Arena.Spot(b.getX(), b.getY(), b.getZ())); }
        return l;
    }

    /** Where they come from when they have heard somebody: the passage from its first bend on, and the niche. */
    private static List<Arena.Spot> passage(World w) {
        List<Arena.Spot> l = new ArrayList<>();
        for (int z = 16; z <= 24; z += 2) for (int x = 6; x <= 16; x += 2) { Block b = at(w, x, Arena.Y, z); if (stands(b)) l.add(new Arena.Spot(b.getX(), b.getY(), b.getZ())); }
        return l;
    }

    // ------------------------------------------------------------------ the party's
    /** They were quiet about it: whoever is in there has heard nothing. */
    static final String QUIET = "+quiet";

    /** Into it, whoever stands near: as many as the way says for each of them; the quest's "fight" way is passed by the fight won ({@link Quests#onFight}). */
    static String enter(FalloutakPlugin pl, Player p, Quests.Kept k, Quests.Way w) {
        if (Arena.current != null && !Arena.current.over && !pl.battle.players(Arena.current).isEmpty()) return "! another fight is on a battle map";
        Arena.Foe f = Arena.foe(w.foe);
        if (!w.foe.startsWith("creature:") || f == null) return "! nobody knows what lives there (" + w.foe + ")";
        List<Player> party = Travel.party(p);
        long seed = pl.rnd.nextLong();
        int n = Math.max(LEAST, w.count * party.size());
        boolean quiet = Affairs.passed(k, QUIET);
        WorldMap.Kind kind = new WorldMap.Kind(w.foe, f.name(), 1, 0, 1, new double[]{1, 1, 1, 1}, "sight", 1, 0, 20, 0);
        return Arena.inside(pl, party, List.of(new Arena.Group(kind, n, false)), quiet ? Arena.Mode.AMBUSH : Arena.Mode.AMBUSHED, seed, () -> { }, build(Arena.world(), seed), "the old drift");
    }
}
