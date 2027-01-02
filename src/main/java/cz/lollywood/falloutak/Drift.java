package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * The 283rd: AN OLD DRIFT, a battle map of its own underground, for a quest's way with a {@code den} ({@link Quests.Way}). A miners' passage cut by hand, two wide and two high, bends twice past an old
 * working, a niche and a wider place to the fall that ends it. Who lives in it waits there, or comes out of it when the party was loud. What lives in a closed hole goes in and out somewhere (the 284th): over
 * the fall a GAP stays open, a hand high; whoever comes near it sees it ({@link #tick}), in the fight or on a walk ({@link #walk}), and that is the way to dig. Its shape and its numbers [mine, EXAMPLE].
 * The 285th (<i>"why not stuck them together?"</i>): where the server has the private {@code drift.json} (Lore {@code _tools/mc_drift.py}) the passage lies on its real map ({@link Place}): the fight is there, the way in is opened,
 * the metres are dug and the gap walled up in the world itself ({@link #shape}); without it, on a map of its own as before.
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
    /** The gap over the fall: its column, how far it can be followed by the eye; whoever is this near sees it. */
    static final int GAP_X = 21, GAP_FROM = 5, GAP_TO = -2;
    static final double SEEN = 5;
    /** So few at the least, however few come. */
    static final int LEAST = 4;

    // ------------------------------------------------------------------ the real map's
    private record Cell(int x, int y, int z, String block, String was) {}

    /** What the quest changes on the real map: what stands before the way in, the lamps behind it, the metres to dig run by run, the gap walled up, the stones at the foot of the fall and what lies under them (the 286th); where the party and they stand. */
    static final class Place {
        final List<String> worlds = new ArrayList<>();
        final List<Cell> opens = new ArrayList<>(), lamps = new ArrayList<>(), walled = new ArrayList<>(), heap = new ArrayList<>();
        final List<List<Cell>> runs = new ArrayList<>();
        final List<Arena.Spot> party = new ArrayList<>(), far = new ArrayList<>(), ring = new ArrayList<>();
        int[] gap = new int[3], field = new int[5];
    }

    static Place place;
    /** As each world was last made to look. */
    private static final Map<String, String> shaped = new HashMap<>();

    static void load(java.nio.file.Path folder) {
        place = null;
        shaped.clear();
        java.nio.file.Path f = folder.resolve("drift.json");
        if (!java.nio.file.Files.isRegularFile(f)) return;
        try {
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(f)).getAsJsonObject();
            Place p = new Place();
            for (var w : o.getAsJsonArray("worlds")) p.worlds.add(w.getAsString());
            p.opens.addAll(cells(o.getAsJsonArray("opens")));
            p.lamps.addAll(cells(o.getAsJsonArray("lamps")));
            p.walled.addAll(cells(o.getAsJsonArray("walled")));
            if (o.has("heap")) p.heap.addAll(cells(o.getAsJsonArray("heap")));
            for (var r : o.getAsJsonArray("runs")) p.runs.add(cells(r.getAsJsonArray()));
            for (var e : Map.of("party", p.party, "far", p.far, "ring", p.ring).entrySet())
                for (var s : o.getAsJsonArray(e.getKey())) { var a = s.getAsJsonArray(); e.getValue().add(new Arena.Spot(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt())); }
            for (int i = 0; i < 3; i++) p.gap[i] = o.getAsJsonArray("gap").get(i).getAsInt();
            for (int i = 0; i < 5; i++) p.field[i] = o.getAsJsonArray("field").get(i).getAsInt();
            place = p;
        } catch (java.io.IOException | RuntimeException e) { Menus.tellGm("the old drift's file is not read: " + e); }
    }

    private static List<Cell> cells(com.google.gson.JsonArray a) {
        List<Cell> l = new ArrayList<>();
        for (var x : a) { var c = x.getAsJsonArray(); l.add(new Cell(c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt(), c.get(3).getAsString(), c.size() > 4 ? c.get(4).getAsString() : "air")); }
        return l;
    }

    /** The real map it is on for him: the world he stands in, else the first one loaded; null: none, a map of its own. */
    private static World real(Player p) {
        if (place == null) return null;
        if (p != null && place.worlds.contains(p.getWorld().getName())) return p.getWorld();
        for (String n : place.worlds) { World w = org.bukkit.Bukkit.getWorld(n); if (w != null) return w; }
        return null;
    }

    private static void put(World w, Cell c, boolean now) {
        String s = now ? c.block : c.was;
        Battle.cosmetic(() -> {
            org.bukkit.block.data.BlockData d = org.bukkit.Bukkit.createBlockData("minecraft:" + s);
            Block b = w.getBlockAt(c.x, c.y, c.z);
            if (b.getType() != d.getMaterial()) b.setBlockData(d, false);
        });
    }

    /** The quest's drift, its way in open, so many runs dug, its gap walled up, the foot of its fall cleared. */
    static void shape() {
        if (place == null) return;
        Quests.Kept k = Quests.den();
        boolean open = false, walled = false, cleared = false;
        int dug = 0;
        if (k != null) {
            Quests.Def d = Quests.def(k);
            walled = k.passed.containsKey(WALLED);
            cleared = k.passed.containsKey(CLEARED);
            for (Quests.Stage s : d.stages) for (Quests.Way w : s.ways) {
                if (w.kind.equals("fight") && !w.den.isEmpty()) open |= Affairs.passed(k, s.id) || Quests.open(k, d).contains(s);
                if (w.kind.equals("work") && !walled) dug = Math.max(dug, Affairs.passed(k, s.id) ? place.runs.size() : Math.min(place.runs.size(), place.runs.size() * Quests.deliveredOf(k, w) / Math.max(1, w.count)));
            }
        }
        for (String n : place.worlds) {
            World w = org.bukkit.Bukkit.getWorld(n);
            String look = open + "|" + dug + "|" + walled + "|" + cleared;
            if (w == null || look.equals(shaped.put(n, look))) continue;
            for (Cell c : place.opens) put(w, new Cell(c.x, c.y, c.z, c.block, "air"), !open);
            for (Cell c : place.lamps) put(w, c, open);
            for (Cell c : place.walled) put(w, c, walled);
            for (Cell c : place.heap) put(w, c, cleared);
            if (!walled) for (int i = 0; i < place.runs.size(); i++) for (Cell c : place.runs.get(i)) put(w, c, i < dug);
        }
    }

    /** A world has been loaded: it is made to look as the quest stands. */
    static void loaded(World w) { if (place != null && place.worlds.contains(w.getName())) { shaped.remove(w.getName()); shape(); } }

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
            if (at(w, fall[0] + x, y + h, fall[1] + z).getType() == Material.AIR && r.nextDouble() < (z < -1 ? 1 : h == 0 ? 0.9 : 0.3)) set(w, fall[0] + x, y + h, fall[1] + z, r.nextBoolean() ? Material.COBBLESTONE : Material.GRAVEL);
        for (int z = GAP_FROM; z >= GAP_TO; z--) {   // the gap: over the heap in the open, then half a block high through what fell, too low for a man
            set(w, GAP_X, y, z, Material.COBBLESTONE);
            set(w, GAP_X, y + 1, z, z >= fall[1] - fall[3] ? Material.AIR : Material.COBBLESTONE_SLAB);
        }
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
        World real = real(p);
        List<Player> party = Travel.party(p);
        long seed = pl.rnd.nextLong();
        here = k;
        told.clear();
        int n = Math.max(LEAST, w.count * party.size());
        boolean quiet = Affairs.passed(k, QUIET);
        WorldMap.Kind kind = new WorldMap.Kind(w.foe, f.name(), 1, 0, 1, new double[]{1, 1, 1, 1}, "sight", 1, 0, 20, 0);
        Arena.Mode mode = quiet ? Arena.Mode.AMBUSH : Arena.Mode.AMBUSHED;
        if (real != null) {
            shape();
            for (Player q : party) if (q.getWorld() != real) walking.putIfAbsent(q.getUniqueId(), q.getLocation().clone());   // he came from elsewhere: a button takes him back
            Arena.Layout lay = new Arena.Layout("drift", place.field[0], place.field[1], place.field[2], place.party, place.party, place.far, place.ring, place.field[3], place.field[4]);
            return taught(party, Arena.inside(pl, party, List.of(new Arena.Group(kind, n, false)), mode, seed, () -> { }, lay, real, "the old drift", true));
        }
        return taught(party, Arena.inside(pl, party, List.of(new Arena.Group(kind, n, false)), mode, seed, () -> { }, build(Arena.world(), form(k)), "the old drift"));
    }

    /** The 289th: the shelter's first fight is where one learns to fight ({@link FightSchool#real}). */
    private static String taught(List<Player> party, String r) {
        if (r.startsWith("!")) return r;
        boolean quiet = Arena.current != null && Arena.current.ambush;   // TODO 301: what it was worth
        for (Player q : party) {
            Log.send(q, Component.text(quiet ? "That is what being quiet is worth: all of you act first, and whoever you have not touched yet takes a critical hit twice as easily."
                    : "That is what the noise cost: they were waiting for you, and they act first.", NamedTextColor.GOLD));
            FightSchool.real(q);
        }
        return r;
    }

    /** The same passage each time, in the fight and on a walk. */
    private static long form(Quests.Kept k) { return java.util.Objects.hash(k.quest, k.since, k.group); }

    // ------------------------------------------------------------------ the gap (the 284th)
    /** What the one who finds it reads, and the mark it leaves while the fight still stands before it. */
    static final String NOTICE = "You see a gap", HOW = "the gap seen", MARK = "+gap", WALLED = "+walled", CLEARED = "+cleared";

    /** Whose drift it is now; who has seen the gap on this visit; who walks in it without a fight, and where he came from. */
    private static Quests.Kept here;
    private static final Set<UUID> told = new HashSet<>();
    static final Map<UUID, Location> walking = new HashMap<>();

    /** A walk through it, whoever stands near: nobody is in it any more; out again by the way in, or by the button. */
    static String walk(FalloutakPlugin pl, Player p, Quests.Kept k) {
        if (Arena.current != null && !Arena.current.over && !pl.battle.players(Arena.current).isEmpty()) return "! a fight is on a battle map";
        if (pl.battle.inBattle(p)) return "! not in a fight";
        World real = real(p), w = real != null ? real : Arena.world();
        List<Arena.Spot> in = real != null ? place.party : build(w, form(k)).cover();
        if (real != null) shape();
        here = k;
        told.clear();
        int i = 0;
        for (Player q : Travel.party(p)) {
            if (pl.battle.inBattle(q)) continue;
            if (real != null && q.getWorld() == real && within(q.getLocation())) { Log.send(q, Component.text("The passage is behind the room, to the north. Take a lamp.", NamedTextColor.AQUA)); continue; }   // he stands by it: on his own feet
            walking.putIfAbsent(q.getUniqueId(), q.getLocation().clone());
            Location at = in.get(Math.min(in.size() - 1, i++)).at(w);
            at.setYaw(180);   // the passage goes north
            q.teleport(at);
            Log.send(q, Component.text("The old drift, by lamplight. Back to where you were: Actions, Back out of the drift.", NamedTextColor.AQUA));
        }
        return "You go in. Nothing moves any more.";
    }

    /** Out of it, to where he stood. */
    static void back(Player p) {
        Location l = walking.remove(p.getUniqueId());
        if (l != null) p.teleport(l);
    }

    static void button(Player p, List<Ui.Btn> b) {
        if (walking.containsKey(p.getUniqueId())) b.add(Menus.btn("Back out of the drift", "to where you stood before", x -> { back(x); Menus.actions(x); }));
    }

    /** On the real map, in its field. */
    private static boolean within(Location l) { return l.getX() >= place.field[0] && l.getX() < place.field[0] + place.field[2] && l.getZ() >= place.field[1] && l.getZ() < place.field[1] + place.field[2] && l.getY() >= place.field[3] && l.getY() <= place.field[4]; }

    static boolean seen(Location l) { return place != null && place.worlds.contains(l.getWorld().getName()) ? Math.hypot(l.getX() - place.gap[0] - 0.5, l.getZ() - place.gap[2] - 0.5) <= SEEN && Math.abs(l.getY() - place.gap[1]) <= 3 : Math.hypot(l.getX() - X0 - GAP_X - 0.5, l.getZ() - Z0 - GAP_FROM - 0.5) <= SEEN; }

    /** Twice a second: the draught out of the gap, who has come near it, who walks out by the way in. */
    static void tick() {
        if (place != null) { onTheMap(); return; }
        if (here == null) return;
        World w = Arena.use != null ? Arena.use : org.bukkit.Bukkit.getWorld(Arena.WORLD);
        if (w == null) return;
        for (Player p : w.getPlayers()) {
            Location l = p.getLocation();
            double x = l.getX() - X0, z = l.getZ() - Z0;
            if (x < 0 || z < 0 || x > SIZE || z > SIZE + 1) continue;
            Battle.cosmetic(() -> p.spawnParticle(Particle.WHITE_SMOKE, new Location(w, X0 + GAP_X + 0.5, Arena.Y + 1.7, Z0 + GAP_FROM - 2.5), 0, 0, 0.02, 0.12, 1));   // it drifts into the room
            if (seen(l) && told.add(p.getUniqueId())) notice(p);
            if (walking.containsKey(p.getUniqueId()) && z >= SIZE - 1) back(p);
        }
    }

    private static void onTheMap() {
        Quests.Kept k = null;
        for (String n : place.worlds) {
            World w = org.bukkit.Bukkit.getWorld(n);
            if (w == null) continue;
            for (Player p : w.getPlayers()) {
                Location l = p.getLocation();
                if (!within(l)) continue;
                if (k == null && (k = Quests.den()) == null) return;
                if (k.passed.containsKey(WALLED)) return;
                Battle.cosmetic(() -> p.spawnParticle(Particle.WHITE_SMOKE, new Location(w, place.gap[0] + 0.5, place.gap[1] + 0.7, place.gap[2] - 1.5), 0, 0, 0.02, 0.12, 1));
                here = k;
                if (seen(l) && !k.passed.containsKey(MARK) && told.add(p.getUniqueId())) notice(p);
            }
        }
    }

    private static void notice(Player p) {
        Battle.cosmetic(() -> p.showTitle(net.kyori.adventure.title.Title.title(Component.empty(), Component.text(NOTICE, NamedTextColor.GOLD))));
        Battle.cosmetic(() -> p.playSound(p.getLocation(), org.bukkit.Sound.ITEM_ELYTRA_FLYING, 0.15f, 0.6f));
        Log.send(p, Component.text(NOTICE + " over the fallen stones: a hand high, and air comes out of it. That is how they go in and out. Nobody of you fits through, but behind it something is open.", NamedTextColor.GOLD));
        Quests.gap(here);
    }
}
