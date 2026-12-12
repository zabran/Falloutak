package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * TODO 110, THE CAMPS AND THE BASES ON THE BATTLE MAP (Marek 12-12, 18th: *"it should be either part of that map, or some addable
 * schematics with just a few variants of camp. For bases, these could be prepared locations."*):
 * <ul>
 *   <li><b>a camp</b>: a few layouts ({@link #LAYOUTS}: tents round a fire, lean-tos in the wood, a tarp in a ruin's corner, a car wreck
 *   by the road), pasted on the enemies' side of the battle map when the fight is at a group's camp (its world-map sector holds a camp
 *   or a band of a group met there), the layout by the map's terrain; or pasted by the GM anywhere ({@code /camp pitch}); its chest an
 *   owned camp chest ({@link Chests}), filled at the first opening with what such a camp there could have;</li>
 *   <li><b>a base</b>: a PREPARED LOCATION (a site): the GM builds the base in Minecraft and marks it ({@code /camp site <name>}) for the
 *   world-map sector the party stands in; a fight in that sector happens there, the 128 blocks round it surveyed as they stand (as on a
 *   unique map, {@link Arena#survey}); its chests marked by {@code /chest own}. A seat with no site gets a camp.</li>
 * </ul>
 * The layouts' blocks are mine [EXAMPLE].
 */
final class Camps {
    private Camps() {}

    /** One block of a layout: its place from the centre, its height over the ground there, what it is. */
    record B(int dx, int dz, int dy, Material m) {}

    /** The layouts by name; a CHEST in one is its owned camp chest. */
    static final Map<String, List<B>> LAYOUTS = new LinkedHashMap<>();

    static {
        LAYOUTS.put("tents", tents());
        LAYOUTS.put("lean-to", leanTos());
        LAYOUTS.put("ruin", ruin());
        LAYOUTS.put("wreck", wreck());
    }

    /** A battle map's terrain's camp: tents in a field, lean-tos in a forest, a ruin's corner in a town, a wreck by a road. */
    static String layoutFor(String terrain) {
        return switch (terrain == null ? "" : terrain) {
            case "forest" -> "lean-to";
            case "town" -> "ruin";
            case "road" -> "wreck";
            default -> "tents";
        };
    }

    private static void tent(List<B> l, int x, int z, Material wool) {   // an A-frame 3 wide, 3 deep, open to the south
        for (int dz = 0; dz < 3; dz++) { l.add(new B(x - 1, z + dz, 0, wool)); l.add(new B(x + 1, z + dz, 0, wool)); l.add(new B(x, z + dz, 1, wool)); }
        l.add(new B(x, z, 0, wool));   // its back closed
    }

    static List<B> tents() {
        List<B> l = new ArrayList<>();
        l.add(new B(0, 0, 0, Material.CAMPFIRE));
        tent(l, -7, -5, Material.BROWN_WOOL);
        tent(l, 6, -6, Material.GREEN_WOOL);
        tent(l, -1, -9, Material.GRAY_WOOL);
        for (int z = -1; z <= 0; z++) l.add(new B(-3, z, 0, Material.OAK_LOG));   // a bench
        l.add(new B(3, -1, 0, Material.OAK_LOG));
        l.add(new B(3, 3, 0, Material.BARREL));
        l.add(new B(4, 3, 0, Material.CHEST));
        return l;
    }

    private static void leanTo(List<B> l, int x, int z) {   // 4 wide: a low back wall, a roof, two posts, open to the south
        for (int dx = 0; dx < 4; dx++) {
            l.add(new B(x + dx, z, 0, Material.SPRUCE_LOG));
            l.add(new B(x + dx, z, 1, Material.SPRUCE_PLANKS));
            l.add(new B(x + dx, z + 1, 2, Material.SPRUCE_SLAB));
        }
        for (int dy = 0; dy < 2; dy++) { l.add(new B(x, z + 1, dy, Material.SPRUCE_FENCE)); l.add(new B(x + 3, z + 1, dy, Material.SPRUCE_FENCE)); }
    }

    static List<B> leanTos() {
        List<B> l = new ArrayList<>();
        l.add(new B(0, 0, 0, Material.CAMPFIRE));
        leanTo(l, -6, -5);
        leanTo(l, 2, -6);
        for (int z = 1; z <= 3; z++) l.add(new B(5, z, 0, Material.SPRUCE_FENCE));   // a drying rack
        l.add(new B(-2, 1, 0, Material.SPRUCE_LOG));
        l.add(new B(-1, 3, 0, Material.CHEST));
        return l;
    }

    static List<B> ruin() {
        List<B> l = new ArrayList<>();
        l.add(new B(0, 0, 0, Material.CAMPFIRE));
        for (int z = -6; z <= 2; z++) for (int dy = 0; dy < (z % 3 == 0 ? 1 : 2); dy++) l.add(new B(-7, z, dy, z % 2 == 0 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE));
        for (int x = -6; x <= 1; x++) for (int dy = 0; dy < (x % 4 == 0 ? 1 : 3); dy++) l.add(new B(x, -7, dy, Material.STONE_BRICKS));
        for (int x = -6; x <= -3; x++) for (int z = -6; z <= -4; z++) l.add(new B(x, z, 2, Material.GRAY_WOOL));   // the tarp
        for (int dy = 0; dy < 2; dy++) l.add(new B(-3, -4, dy, Material.SPRUCE_FENCE));
        l.add(new B(3, 2, 0, Material.BARREL)); l.add(new B(4, 2, 0, Material.BARREL)); l.add(new B(3, 3, 0, Material.BARREL)); l.add(new B(3, 2, 1, Material.BARREL));
        l.add(new B(-5, -5, 0, Material.CHEST));
        return l;
    }

    static List<B> wreck() {
        List<B> l = new ArrayList<>();
        l.add(new B(0, 0, 0, Material.CAMPFIRE));
        for (int z = -4; z <= 0; z++) for (int x = 4; x <= 5; x++) {   // a car on its wheels, rusted
            l.add(new B(x, z, 0, Material.RED_TERRACOTTA));
            if (z >= -3 && z <= -1) l.add(new B(x, z, 1, Material.LIGHT_GRAY_CONCRETE));
        }
        for (int x = -4; x <= -3; x++) l.add(new B(x, 2, 0, Material.BARREL));
        for (int z = -3; z <= -1; z++) l.add(new B(-5, z, 0, Material.IRON_BARS));   // scrap
        l.add(new B(-2, -2, 0, Material.OAK_LOG));
        l.add(new B(3, 2, 0, Material.CHEST));
        return l;
    }

    /** The ground's top block at a column (the first solid block under something passable, within 4 of {@code y}), else {@code y}. */
    static int surface(World w, int x, int y, int z) {
        for (int k = y + 4; k >= y - 4; k--)
            if (w.getBlockAt(x, k, z).getType().isSolid() && w.getBlockAt(x, k + 1, z).isPassable()) return k;
        return y;
    }

    /** A layout pasted round (cx, cz), each column on its own ground near {@code y}; returns where its chests are. */
    static List<Location> paste(World w, int cx, int y, int cz, List<B> layout) {
        Map<Long, Integer> ground = new HashMap<>();
        for (B b : layout) ground.computeIfAbsent(((long) (cx + b.dx()) << 32) ^ ((cz + b.dz()) & 0xffffffffL), k -> surface(w, cx + b.dx(), y, cz + b.dz()));
        List<Location> chests = new ArrayList<>();
        for (B b : layout) {
            int x = cx + b.dx(), z = cz + b.dz();
            int yy = ground.get(((long) x << 32) ^ (z & 0xffffffffL)) + 1 + b.dy();
            w.getBlockAt(x, yy, z).setType(b.m(), false);
            if (b.m() == Material.CHEST) chests.add(new Location(w, x, yy, z));
        }
        return chests;
    }

    /** A camp pitched: its chests owned (a camp's, this tier, this owner) with the world-map sector the party stands in. */
    static List<Location> pitch(FalloutakPlugin pl, World w, int cx, int y, int cz, String layout, int tier, String owner) {
        List<B> l = LAYOUTS.get(layout);
        if (l == null) return List.of();
        List<Location> chests = paste(w, cx, y, cz, l);
        if (pl != null && pl.chests != null) for (Location c : chests) pl.chests.own(c.getBlock(), "camp", tier, owner);
        return chests;
    }

    /**
     * The camp on a battle map (the enemies' side): pasted in the middle of their far spots, those it covers dropped; the owned chests the
     * last fight left on this map forgotten first (the map is built anew). Returns the layout with the spots left.
     */
    static Arena.Layout onMap(FalloutakPlugin pl, World w, Arena.Layout lay, String layout, int tier, String owner) {
        if (lay.far().isEmpty() || !LAYOUTS.containsKey(layout)) return lay;
        if (pl != null && pl.chests != null) pl.chests.forget(w.getName(), lay.box());
        double mx = 0, mz = 0;
        int my = lay.far().get(0).y();
        for (Arena.Spot s : lay.far()) { mx += s.x(); mz += s.z(); }
        int cx = (int) Math.round(mx / lay.far().size()), cz = (int) Math.round(mz / lay.far().size());
        pitch(pl, w, cx, my - 1, cz, layout, tier, owner);
        List<Arena.Spot> far = new ArrayList<>();
        for (Arena.Spot s : lay.far()) if (Arena.standing(w, s.x(), s.y(), s.z())) far.add(s);
        if (far.isEmpty()) far = lay.far();
        return new Arena.Layout(lay.terrain(), lay.x0(), lay.z0(), lay.size(), lay.cover(), lay.open(), far, lay.ring(), lay.y0(), lay.y1());
    }

    // ------------------------------------------------------------------ the prepared locations (the sites)
    /** A prepared location: where its middle is, for which world-map sector. */
    static final class Site {
        String name = "", world = "";
        int x, y, z, i, j;
    }

    /** A sector's site, as a unique map to fight on (its middle; no map bounds), or null. */
    static WorldMap.OnUnique site(Map<String, Site> sites, double pi, double pj, double nearKm) {
        if (sites == null || Double.isNaN(pi) || Double.isNaN(pj)) return null;
        int i = (int) Math.floor(pi), j = (int) Math.floor(pj);
        for (Site s : sites.values())
            if (s.i == i && s.j == j)
                return new WorldMap.OnUnique(new WorldMap.Unique(s.name, s.world, i, i + 1, j, j + 1, s.x, 0, 0, s.z, 0, 0, 0, nearKm), s.x, s.z);
        return null;
    }

    // ------------------------------------------------------------------ /camp (the GM)
    static String command(FalloutakPlugin pl, Player p, String[] a) {
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "";
        Map<String, Site> sites = pl.chests.store.sites;
        switch (sub) {
            case "pitch" -> {
                String layout = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
                if (!LAYOUTS.containsKey(layout)) return "! /camp pitch <" + String.join("|", LAYOUTS.keySet()) + "> [tier] [owner]";
                int tier = a.length > 2 ? parse(a[2]) : 2;
                String owner = a.length > 3 ? String.join(" ", java.util.Arrays.copyOfRange(a, 3, a.length)) : "";
                Location l = p.getLocation(), at = l.clone().add(l.getDirection().setY(0).normalize().multiply(8));
                List<Location> c = pitch(pl, p.getWorld(), at.getBlockX(), l.getBlockY() - 1, at.getBlockZ(), layout, tier, owner);
                return "a camp (" + layout + ") pitched 8 blocks ahead, its chest" + (c.size() == 1 ? "" : "s") + " owned (a camp's, Tier " + Rules.roman(tier) + ")";
            }
            case "site" -> {
                if (a.length < 2) return "! /camp site <name>: this spot is the battle map of the world-map sector the party stands in";
                if (Travel.map == null || Double.isNaN(Travel.pi)) return "! no world map (the party's sector is unknown)";
                Site s = new Site();
                s.name = String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length));
                s.world = p.getWorld().getName(); s.x = p.getLocation().getBlockX(); s.y = p.getLocation().getBlockY(); s.z = p.getLocation().getBlockZ();
                s.i = (int) Math.floor(Travel.pi); s.j = (int) Math.floor(Travel.pj);
                sites.put(s.name.toLowerCase(Locale.ROOT), s);
                pl.chests.save();
                return "the site '" + s.name + "' (sector " + s.i + ", " + s.j + "): a fight there happens round this spot, the land as it stands; mark its chests with /chest own";
            }
            case "unsite" -> {
                String n = a.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)).toLowerCase(Locale.ROOT) : "";
                if (sites.remove(n) == null) return "! no site '" + n + "'";
                pl.chests.save();
                return "the site is gone";
            }
            case "sites" -> {
                if (sites.isEmpty()) return "no prepared sites";
                List<String> l = new ArrayList<>();
                for (Site s : sites.values()) l.add(s.name + ": sector " + s.i + ", " + s.j + " -> " + s.world + " " + s.x + " " + s.y + " " + s.z);
                return String.join("\n", l);
            }
            default -> {
                return "/camp pitch <" + String.join("|", LAYOUTS.keySet()) + "> [tier] [owner] (8 blocks ahead) · site <name> (this spot = the party's sector's battle map) · sites · unsite <name>";
            }
        }
    }

    private static int parse(String s) { try { return Math.max(1, Math.min(4, Integer.parseInt(s))); } catch (NumberFormatException e) { return 2; } }
}
