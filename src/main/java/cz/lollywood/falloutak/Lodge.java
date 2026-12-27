package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * TODO 77, THE DAM BEAVER'S LODGE (Marek 11-22: *"interesting idea with it creating dungeons"*; its form the 231st, question 244): at one beavers' pond in
 * {@value #ONE_IN} ({@link Overgrowth#dams}) stands a lodge as big as a house. The way in is under the water; inside low dark tunnels, two
 * wide and two high, a hall, two stores and the nest, a family of {@value #LEAST} to {@value #MOST} dam beavers that feel every step (they
 * need no light) and gnaw through anything of wood ({@link #gnawable}: a statblock's {@code gnaws}). In the stores is what the flood brought: a
 * chest in each. Beaten, the dam is nobody's: the road is dry for good ({@link #dry}: no beaver dams it again). The numbers [mine, EXAMPLE].
 */
final class Lodge {
    static final int ONE_IN = 4, LEAST = 3, MOST = 5, SIZE = 44, TIER = 2;
    /** Its place in the arenas' world: past the four terrains' slots. */
    static final int X0 = 5 * Arena.SLOT, Z0 = 0;
    static final double DIVE_MIN = 15;
    static final WorldMap.Kind KIND = new WorldMap.Kind("creature:dambeaver", "Dam beaver", 0, 0, 1, new double[]{1, 1, 1, 1}, "sight", 4, 0, 0, 0);
    /** The ponds emptied for good: sector indexes, saved with the journey. */
    static final Set<Integer> dry = new java.util.TreeSet<>();

    /** Its rooms: middle, radii, height (the pool's room first, the nest last). */
    static final int[][] ROOMS = {{22, 5, 6, 4, 3}, {22, 18, 4, 4, 3}, {9, 20, 4, 4, 3}, {35, 22, 4, 4, 3}, {22, 35, 7, 6, 4}};
    /** Its tunnels, corner by corner; the two walled with branches at their first corner's end. */
    static final int[][] TUNNELS = {{22, 5, 15, 5, 15, 12, 22, 12, 22, 18}, {22, 18, 29, 18, 29, 28, 22, 28, 22, 35}, {9, 20, 9, 31, 22, 31}, {22, 18, 35, 18, 35, 22}, {22, 5, 8, 5, 8, 20}, {35, 22, 35, 35, 22, 35}};
    static final int[][] WALLS = {{8, 12}, {35, 30}};

    private Lodge() {}

    static boolean gnawable(Material m) {
        String n = m.name();
        return n.endsWith("_PLANKS") || n.endsWith("_LOG") || n.endsWith("_WOOD") || n.endsWith("_FENCE") || n.endsWith("_FENCE_GATE") || n.endsWith("_ROOTS") || m == Material.BARREL || m == Material.CRAFTING_TABLE
                || (n.endsWith("_DOOR") || n.endsWith("_TRAPDOOR")) && !n.startsWith("IRON") && !n.contains("COPPER");
    }

    /** A lodge stands at this dam: always the same ones on the same map. */
    static boolean at(WorldMap m, int k) { return Overgrowth.dammed(k) && WorldMap.unit(WorldMap.mix(m.seed, k, 0x10D6EL)) < 1.0 / ONE_IN; }

    // ------------------------------------------------------------------ the map
    static Arena.Layout build(World w, long seed) {
        Random r = new Random(seed);
        int y = Arena.Y;
        for (int x = -3; x < SIZE + 3; x++) for (int z = -3; z < SIZE + 3; z++) for (int h = -3; h <= 6; h++) {
            double u = r.nextDouble();
            set(w, x, y + h, z, h == -3 ? Material.BEDROCK : u < 0.5 ? Material.PACKED_MUD : u < 0.62 ? Material.MUDDY_MANGROVE_ROOTS : u < 0.84 ? Material.OAK_LOG : Material.SPRUCE_LOG);
        }
        for (int[] t : TUNNELS) for (int k = 0; k + 3 < t.length; k += 2) {
            int dx = Integer.signum(t[k + 2] - t[k]), dz = Integer.signum(t[k + 3] - t[k + 1]);
            for (int x = t[k], z = t[k + 1]; ; x += dx, z += dz) {
                for (int a = 0; a <= 1; a++) for (int b = 0; b <= 1; b++) for (int h = 0; h < 2; h++) set(w, x + a, y + h, z + b, Material.AIR);
                if (x == t[k + 2] && z == t[k + 3]) break;
            }
        }
        for (int[] m : ROOMS) for (int x = -m[2]; x <= m[2]; x++) for (int z = -m[3]; z <= m[3]; z++) {
            double d = Math.sqrt(x * x / (double) (m[2] * m[2]) + z * z / (double) (m[3] * m[3]));
            if (d > 1) continue;
            for (int h = 0; h < (d > 0.7 ? 2 : m[4]); h++) set(w, m[0] + x, y + h, m[1] + z, Material.AIR);
        }
        floor(w, r);
        for (int x = 18; x <= 26; x++) for (int z = 0; z <= 2; z++) {   // the pool they came up from: the way out
            for (int h = 0; h < 2; h++) set(w, x, y + h, z, Material.AIR);
            set(w, x, y - 1, z, Material.WATER);
            set(w, x, y - 2, z, Material.PACKED_MUD);
        }
        for (int x = -1; x < SIZE + 1; x++) for (int h = -1; h < 4; h++) set(w, x, y + h, -1, Material.BARRIER);
        for (int[] b : WALLS) for (int x = 0; x <= 1; x++) for (int h = 0; h < 2; h++) set(w, b[0] + x, y + h, b[1], Material.MANGROVE_ROOTS);
        int[] nest = ROOMS[ROOMS.length - 1];
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if (x * x + z * z <= 10) set(w, nest[0] + x, y - 1, nest[1] + z, Material.MOSS_BLOCK);   // their bedding
        List<Arena.Spot> party = spots(w, ROOMS[0], 4), theirs = spots(w, nest, 0), hall = spots(w, ROOMS[1], 0);
        theirs.addAll(hall);
        return new Arena.Layout("lodge", X0, Z0, SIZE, party, party, theirs, theirs, Arena.Y - 3, Arena.Y + 6);
    }

    private static void floor(World w, Random r) {
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++)
            if (w.getBlockAt(X0 + x, Arena.Y, Z0 + z).getType() == Material.AIR) set(w, x, Arena.Y - 1, z, r.nextDouble() < 0.7 ? Material.PACKED_MUD : Material.COARSE_DIRT);
    }

    private static void set(World w, int x, int y, int z, Material m) { Block b = w.getBlockAt(X0 + x, y, Z0 + z); if (b.getType() != m) b.setType(m, false); }

    /** Where one can stand in a room, two blocks apart, from this row on. */
    private static List<Arena.Spot> spots(World w, int[] m, int from) {
        List<Arena.Spot> l = new ArrayList<>();
        for (int x = -m[2] + 1; x < m[2]; x += 2) for (int z = Math.max(from - m[1], -m[3] + 1); z < m[3]; z += 2) {
            Block b = w.getBlockAt(X0 + m[0] + x, Arena.Y, Z0 + m[1] + z);
            if (b.getType() == Material.AIR && b.getRelative(0, 1, 0).getType() == Material.AIR && b.getRelative(0, -1, 0).getType().isSolid()) l.add(new Arena.Spot(b.getX(), b.getY(), b.getZ()));
        }
        return l;
    }

    // ------------------------------------------------------------------ the family
    static int family(long seed) { return LEAST + new Random(seed ^ 0xBEAFL).nextInt(MOST - LEAST + 1); }

    /** A step of one that gnaws: the wood in its way is gone (only on the battle maps: it eats nobody's house). */
    static void gnaw(World w, Path.P to) {
        if (w == null || Arena.use == null && !Arena.WORLD.equals(w.getName())) return;
        for (int h = 0; h <= 1; h++) {
            Block b = w.getBlockAt(to.x(), to.y() + h, to.z());
            if (gnawable(b.getType())) { b.setType(Material.AIR, false); Sfx.at(b.getLocation(), "dambeaver"); }
        }
    }

    // ------------------------------------------------------------------ the party's
    static String enter(FalloutakPlugin pl, Player p) {
        WorldMap m = Travel.map;
        int[] c = m == null || Double.isNaN(Travel.pi) ? null : Travel.cell(Travel.pi, Travel.pj);
        if (c == null || !at(m, c[0] * m.w + c[1])) return "! no lodge here";
        if (!Travel.scene.isEmpty()) return "! an encounter waits (" + Travel.sceneShort() + ")";
        int k = c[0] * m.w + c[1];
        long seed = WorldMap.mix(m.seed, k, 7);
        List<Player> party = Travel.party(p);
        World w = Arena.world();
        if (Arena.current != null && !Arena.current.over && !pl.battle.players(Arena.current).isEmpty()) return "! another fight is on a battle map";
        Arena.Layout lay = build(w, seed);
        if (pl.chests != null) {
            pl.chests.forget(w.getName(), lay.box());
            for (int i = 2; i <= 3; i++) pl.chests.place(new Location(w, X0 + ROOMS[i][0] + 0.5, Arena.Y, Z0 + ROOMS[i][1] + 0.5), "camp", TIER, "", null);
        }
        for (Player q : party) Hud.pass(pl.character(q), DIVE_MIN);
        Battle.Fight[] held = new Battle.Fight[1];
        String r = Arena.inside(pl, party, List.of(new Arena.Group(KIND, family(seed), false)), Arena.Mode.HUNT, seed, () -> after(k, held[0]), lay, "the beavers' lodge");
        if (r.startsWith("!")) return r;
        held[0] = Arena.current;
        Menus.tellGm("travel: into a dam beavers' lodge (" + family(seed) + " of them) at " + Travel.where());
        return "You dive under its edge and come up in the dark, in a room of mud and branches. The way out is the pool behind you.\n" + r;
    }

    /** The fight in it ended: won, the dam falls to nobody and nobody builds it again. */
    static void after(int k, Battle.Fight f) {
        if (!Travel.beaten(f)) { Menus.tellGm("travel: the lodge's beavers hold it still"); return; }
        if (Overgrowth.dams != null) Overgrowth.dams.remove(k);
        dry.add(k);
        Travel.save();
        Menus.tellGm("travel: the lodge is empty: its dam is gone for good");
    }
}
