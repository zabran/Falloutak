package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/**
 * TODO 77, NATURE TAKES THE LAND BACK (`09d` §1, Marek 11-22 of each; the forms agreed in the 229th: *"the next four - I agree here, it sounds
 * good"*; the numbers [mine, EXAMPLE]):
 * <ul>
 *   <li><b>Thorns and nettles</b> (*"nettles do hurt as well and almost every bush has thorns. So these things could be common"*): on every
 *   battle map; a thorn bush costs {@value #SNAG} AP more to push into and scratches bare legs ({@value #SCRATCH} HP a bush), nettles sting
 *   them ({@value #STING} Pain); who is in a bush is seen at {@value #HIDDEN} of the range (not one who fires).</li>
 *   <li><b>The knotweed</b> (*"it could grow in the cities, to make it more broken"*): its canes in the ruins, thicker by the year
 *   ({@link #growth}): they hide as a bush, cost an AP, tear nothing; a town is walked slower and more of its streets are blocked
 *   ({@link #choked}, {@value #CUT_H} hours to cut through).</li>
 *   <li><b>The bark beetles</b> (*"they get bigger and now they can eat trees a lot faster"*): nests in the forests, the bare land round each
 *   growing ({@link Nest#radius}); there little to gather and shoot, few leaves on the battle map, felling at {@value #BARE}; a nest burns
 *   with a fire bottle ({@link #burn}), and the forest is back in {@value #REGROW_YEARS} years.</li>
 *   <li><b>The beavers</b> (*"important as what changes the map"*): dams where a road follows a stream; the road is under water until somebody breaks the
 *   dam ({@value #BREAK_H} hours, shared) or its people do; as long as it stands, a pond full of fish.</li>
 * </ul>
 */
final class Overgrowth {

    static final int SNAG = 1, SCRATCH = 1;
    static final double STING = 2, HIDDEN = 0.5;
    static final double CUT_H = 2, BREAK_H = 4;
    /** One road sector by a stream in so many is under a pond, and how many weeks a dam stands until the locals break it. */
    static final int DAM_OF = 100, DAM_WEEKS = 26;
    /** A nest to so many km2 of forest at the start and so many new ones a year; what is left of a bare forest; the years it takes to come back. */
    static final double NEST_KM2 = 500, NEW_KM2_YEAR = 1000, BARE = 0.4, REGROW_YEARS = 10, NEST_START = 0.5, NEST_YEAR = 2, NEST_MAX = 5;
    static final int BURN_NEED = 30, BURN_MIN = 120;
    static final double BURN_KM = 1;

    static final Material THORN = Material.SWEET_BERRY_BUSH, NETTLE = Material.LARGE_FERN, CANE = Material.SUGAR_CANE;

    private Overgrowth() {}

    // ------------------------------------------------------------------ the battle map
    /** How far the knotweed has got, 0 to 1: a little at the start (1.5 years after day D), everywhere it can be ten years later. */
    static double growth(double years) { return Math.max(0, Math.min(1, 0.15 + 0.085 * (years - 1.5))); }

    /** The bushes on a built battle map, its own draw (the terrain's and the figures' stay as they were); none where somebody will stand. */
    static void grow(World w, Arena.Layout lay, long seed, double years) {
        Random r = new Random(seed ^ 0x7B0A5EEDL);
        Set<Long> stand = new java.util.HashSet<>();
        for (List<Arena.Spot> l : List.of(lay.cover(), lay.open(), lay.far(), lay.ring())) for (Arena.Spot s : l) stand.add(key(s.x(), s.z()));
        double k = lay.size() * lay.size() / (64.0 * 64);
        boolean town = lay.terrain().equals("town"), forest = lay.terrain().equals("forest");
        clumps(w, lay, r, stand, THORN, (int) Math.round(k * (forest ? 6 : town ? 2 : 4)), 3, 7);
        clumps(w, lay, r, stand, NETTLE, (int) Math.round(k * (forest ? 3 : 4)), 4, 9);
        if (town) clumps(w, lay, r, stand, CANE, (int) Math.round(k * 8 * growth(years)), 6, 14);
    }

    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    private static void clumps(World w, Arena.Layout lay, Random r, Set<Long> stand, Material m, int n, int min, int max) {
        for (int c = 0; c < n; c++) {
            int x = lay.x0() + 2 + r.nextInt(lay.size() - 4), z = lay.z0() + 2 + r.nextInt(lay.size() - 4), many = min + r.nextInt(max - min + 1);
            for (int i = 0; i < many; i++) {
                int bx = x + (int) Math.round(r.nextGaussian() * 1.4), bz = z + (int) Math.round(r.nextGaussian() * 1.4);
                if (bx <= lay.x0() || bz <= lay.z0() || bx >= lay.x0() + lay.size() - 1 || bz >= lay.z0() + lay.size() - 1 || stand.contains(key(bx, bz))) continue;
                Block b = w.getBlockAt(bx, Arena.Y, bz), under = w.getBlockAt(bx, Arena.Y - 1, bz);
                if (!soft(b.getType()) || !under.getType().isSolid()) continue;
                b.setType(m, false);
                if (m == THORN) Battle.cosmetic(() -> { if (b.getBlockData() instanceof Ageable a) { a.setAge(2); b.setBlockData(a, false); } });
                if (m == CANE) for (int y = 1; y <= 1 + r.nextInt(2); y++) if (w.getBlockAt(bx, Arena.Y + y, bz).getType() == Material.AIR) w.getBlockAt(bx, Arena.Y + y, bz).setType(CANE, false);
            }
        }
    }

    private static boolean soft(Material m) { return m == Material.AIR || m == Material.SHORT_GRASS || m == Material.TALL_GRASS || m == Material.FERN || m == Material.DEAD_BUSH; }

    /** A forest the beetles have eaten: most crowns gone, the bark off the trunks. */
    static void strip(World w, Arena.Layout lay, long seed) {
        Random r = new Random(seed ^ 0xBA4CL);
        for (int x = lay.x0(); x < lay.x0() + lay.size(); x++) for (int z = lay.z0(); z < lay.z0() + lay.size(); z++) {
            boolean bare = r.nextDouble() < 0.8;
            for (int y = Arena.Y; y < Arena.Y + Arena.H; y++) {
                Block b = w.getBlockAt(x, y, z);
                String n = b.getType().name();
                if (n.endsWith("_LEAVES") && bare) b.setType(Material.AIR, false);
                else if (n.endsWith("_LOG") && !n.startsWith("STRIPPED_")) {
                    Material s = Material.getMaterial("STRIPPED_" + n);
                    if (s != null) { org.bukkit.block.data.BlockData was = Battle.orElse(b::getBlockData, () -> null); b.setType(s, false); axis(b, was); }
                }
            }
        }
    }

    private static void axis(Block b, org.bukkit.block.data.BlockData was) {
        if (was instanceof org.bukkit.block.data.Orientable o) Battle.cosmetic(() -> { if (b.getBlockData() instanceof org.bukkit.block.data.Orientable n) { n.setAxis(o.getAxis()); b.setBlockData(n, false); } });
    }

    /** What pushing into this block costs beyond the step. */
    static int snag(Block b) { return b.getType() == THORN || b.getType() == CANE ? SNAG : 0; }

    /** Whoever is in it is hard to see. */
    static boolean hides(Block b) { return b.getType() == THORN || b.getType() == CANE; }

    /** Pushed through on bare legs: the thorns scratch, the nettles sting; "" when his legs are covered or the block is no such. */
    static String tears(Character c, Block b) {
        boolean thorn = b.getType() == THORN, nettle = b.getType() == NETTLE;
        if (!thorn && !nettle || c.dead || Math.max(c.dtAt(Rules.Part.LEFT_LEG, "Normal"), c.dtAt(Rules.Part.RIGHT_LEG, "Normal")) > 0) return "";
        if (nettle) {
            c.survival.merge(Rules.Stat.PAIN, STING, (a, x) -> Math.min(100, a + x));
            return "Nettles on your bare legs: Pain +" + Txt.f(STING) + ".";
        }
        if (c.hp <= SCRATCH) return "";   // nobody dies of a bramble
        c.hp -= SCRATCH;
        return "Thorns tear your bare legs: " + SCRATCH + " HP.";
    }

    // ------------------------------------------------------------------ the world: the knotweed
    /** A town's going: slower the more of it is overgrown, by a quarter at the most. */
    static double pace(String terrain, double years) { return terrain.equals("town") ? 1 - 0.25 * growth(years) : 1; }

    /** Is a street here grown shut: roads in and beside a town, one in twelve where the knotweed is at its fullest; the same ones, until cut. */
    static boolean choked(WorldMap m, int i, int j, double years) {
        int k = i * m.w + j;
        if (Vehicles.cleared.contains(k) || Math.floorMod((k * 0x85EBCA6B) >>> 9, 1200) >= 100 * growth(years)) return false;
        for (int di = -1; di <= 1; di++) for (int dj = -1; dj <= 1; dj++) if (m.inside(i + di, j + dj) && m.terrainAt(i + di, j + dj).equals("town")) return true;
        return false;
    }

    // ------------------------------------------------------------------ the beavers
    /** The sectors whose road lies under a beavers' pond (null: a world nobody has started yet). */
    static Set<Integer> dams;
    private static WorldMap streamsOf;
    private static int[] streams = {};

    /** The road sectors a stream runs by, where the ground is not hot. */
    static int[] streams(WorldMap m) {
        if (streamsOf == m) return streams;
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < m.h; i++) for (int j = 0; j < m.w; j++) {
            String g = Vehicles.ground(m, i, j);
            if ((g.equals("road") || g.equals("lane")) && m.river(i, j) > 0 && m.groundAt(i, j) < 2) l.add(i * m.w + j);
        }
        streams = l.stream().mapToInt(x -> x).toArray();
        streamsOf = m;
        return streams;
    }

    static boolean dammed(int k) { return dams != null && dams.contains(k); }

    /** A pond at this sector or beside it: fish. */
    static boolean pond(WorldMap m, int i, int j) {
        if (dams == null || dams.isEmpty()) return false;
        for (int di = -1; di <= 1; di++) for (int dj = -1; dj <= 1; dj++) if (m.inside(i + di, j + dj) && dams.contains((i + di) * m.w + j + dj)) return true;
        return false;
    }

    // ------------------------------------------------------------------ the bark beetles
    /** A nest: where, the week it began, the week it was burnt (-1: it lives). */
    record Nest(int i, int j, int since, int burnt) {
        double radius(int week) { return Math.min(NEST_MAX, NEST_START + NEST_YEAR * ((burnt >= 0 ? burnt : week) - since) / 52.0); }
        boolean gone(int week) { return burnt >= 0 && week - burnt >= 52 * REGROW_YEARS; }
    }
    static final List<Nest> nests = new ArrayList<>();
    /** The weeks this world has gone through. */
    static int week;

    /** What is left of the forest at a sector (1: whole). */
    static double forest(WorldMap m, double i, double j) {
        for (Nest n : nests) if (!n.gone(week) && m.km(i, j, n.i() + 0.5, n.j() + 0.5) <= n.radius(week)) return BARE;
        return 1;
    }

    /** The nearest living nest within {@code km}. */
    static Nest near(WorldMap m, double i, double j, double km) {
        Nest best = null;
        double bd = km;
        for (Nest n : nests) { double d = m.km(i, j, n.i() + 0.5, n.j() + 0.5); if (n.burnt() < 0 && d <= bd) { bd = d; best = n; } }
        return best;
    }

    /** The base's felling: twice and a half the work where its forest is eaten bare. */
    static double felling() {
        WorldMap m = Travel.map;
        WorldMap.Place h = m == null || nests.isEmpty() ? null : Crews.home();
        return h == null ? 1 : 1 / forest(m, h.i() + 0.5, h.j() + 0.5);
    }

    /** /travel's button: the nest burnt with a fire bottle. */
    static String burn(FalloutakPlugin pl, Player p) {
        WorldMap m = Travel.map;
        Nest n = m == null ? null : near(m, Travel.pi, Travel.pj, BURN_KM);
        if (n == null) return "! no beetles' nest within " + Txt.f(BURN_KM) + " km";
        Character c = pl.character(p);
        long s = Math.round(c.skill("Survival"));
        if (s < BURN_NEED) return "! Survival " + s + " < " + BURN_NEED + ": you do not find the brood under the bark";
        if (Battle.removeIds(p, x -> x != null && Items.title(x).equals(Battle.FIRE_BOTTLE), 1) < 1) return "! a " + Battle.FIRE_BOTTLE.toLowerCase(Locale.ROOT) + " to burn it with";
        nests.set(nests.indexOf(n), new Nest(n.i(), n.j(), n.since(), week));
        String r = Hud.pass(c, BURN_MIN);
        Travel.save();
        return "Survival " + s + " ≥ " + BURN_NEED + ": the brood trees burn, and the beetles in them (" + BURN_MIN / 60 + " h). The bare forest round them, "
                + Txt.f(Math.round(n.radius(week) * 10) / 10.0) + " km each way, will be back in " + Math.round(REGROW_YEARS) + " years." + (r == null ? "" : " " + r);
    }

    /** The dam under the party broken: the hours shared by all of them. */
    static String breakDam(FalloutakPlugin pl, Player p) {
        WorldMap m = Travel.map;
        int[] c = m == null ? null : Travel.cell(Travel.pi, Travel.pj);
        if (c == null || !dammed(c[0] * m.w + c[1])) return "! no beavers' dam here";
        List<Player> all = Travel.party(p);
        dams.remove(c[0] * m.w + c[1]);
        for (Player q : all) Hud.pass(pl.character(q), 60 * BREAK_H / all.size());
        Travel.save();
        return "You pull the dam apart (" + Hud.clock(60 * BREAK_H / all.size()) + "): the pond runs off and the road comes out of the mud.";
    }

    /** What the party reads and can do of it where it stands. */
    static void here(FalloutakPlugin pl, Player p, List<Component> lines, List<Ui.Btn> b) {
        WorldMap m = Travel.map;
        if (m == null || Double.isNaN(Travel.pi)) return;
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        if (dammed(c[0] * m.w + c[1])) {
            lines.add(Menus.line("Beavers have dammed the stream: the road lies under their pond. There is fish in it.", NamedTextColor.GRAY));
            if (Lodge.at(m, c[0] * m.w + c[1])) {   // TODO 77: the dam beavers' own
                lines.add(Menus.line("In the middle of the pond stands a lodge as big as a house. The stumps on the bank are as thick as a man, and the teeth marks as wide as a hand.", NamedTextColor.GOLD));
                b.add(Menus.btn("Into the beavers' lodge", "a dive under its edge, then low dark tunnels and a family of beavers as heavy as men; they gnaw through anything of wood. In its stores lies what the flood brought. Beaten, the road is dry for good",
                        x -> { String r = Lodge.enter(pl, x); Menus.say(x, r); if (r.startsWith("!")) Travel.menu(pl, x); }));
            }
            b.add(Menus.btn("Break the beavers' dam (" + Txt.f(BREAK_H) + " h, shared)", "the road is free again, the pond and its fish are gone",
                    x -> { x.sendMessage(Component.text(breakDam(pl, x), NamedTextColor.GOLD)); Travel.menu(pl, x); }));
        }
        if (forest(m, Travel.pi, Travel.pj) < 1) {
            Nest n = near(m, Travel.pi, Travel.pj, NEST_MAX);
            lines.add(Menus.line("The forest here is eaten bare: bark beetles as long as a hand." + (n == null ? " They have been burnt out; it grows back." : String.format(Locale.ROOT,
                    " Their nest: about %.0f km %s.", m.km(Travel.pi, Travel.pj, n.i() + 0.5, n.j() + 0.5), Talks.compass(-(n.i() + 0.5 - Travel.pi) * m.ey, (n.j() + 0.5 - Travel.pj) * m.ex))), NamedTextColor.GRAY));
        }
        if (near(m, Travel.pi, Travel.pj, BURN_KM) != null)
            b.add(Menus.btn("Burn the bark beetles' nest (" + BURN_MIN / 60 + " h)", "Survival " + BURN_NEED + " and a fire bottle: the forest stops dying",
                    x -> { x.sendMessage(Component.text(burn(pl, x), NamedTextColor.GOLD)); Travel.menu(pl, x); }));
    }

    // ------------------------------------------------------------------ the weeks
    private static double forestKm2(WorldMap m) { double s = 0; for (int i = 0; i < m.h; i++) for (int j = 0; j < m.w; j++) if (m.terrainAt(i, j).equals("forest")) s++; return s * m.ex * m.ey; }

    private static void nest(WorldMap m, Random rnd, int since) {
        for (int t = 0; t < 400; t++) {
            int i = rnd.nextInt(m.h), j = rnd.nextInt(m.w);
            if (m.terrainAt(i, j).equals("forest")) { nests.add(new Nest(i, j, since, -1)); return; }
        }
    }

    private static int draw(double mean, Random rnd) { int n = (int) mean; return n + (rnd.nextDouble() < mean - n ? 1 : 0); }

    /** The world as it stands when the game begins: the dams and nests of the first year and a half. */
    static void begin(WorldMap m, Random rnd) {
        dams = new TreeSet<>();
        nests.clear();
        week = 0;
        int[] s = streams(m);
        for (int n = s.length / DAM_OF; n > 0; n--) dams.add(s[rnd.nextInt(s.length)]);
        for (int n = draw(forestKm2(m) / NEST_KM2, rnd); n > 0; n--) nest(m, rnd, -rnd.nextInt(60));
    }

    /** A week: the locals break a dam here, the beavers build one there; the nests grow by themselves, a new one now and then. */
    static void week(WorldMap m, Random rnd) {
        if (dams == null) begin(m, rnd);
        week++;
        int[] s = streams(m);
        for (Iterator<Integer> it = dams.iterator(); it.hasNext(); ) { it.next(); if (rnd.nextInt(DAM_WEEKS) == 0) it.remove(); }
        if (s.length > 0) for (int n = draw(s.length / (double) DAM_OF / DAM_WEEKS, rnd); n > 0; n--) dams.add(s[rnd.nextInt(s.length)]);
        dams.removeAll(Lodge.dry);   // TODO 77: where a lodge was beaten nobody builds again
        nests.removeIf(n -> n.gone(week));
        if (rnd.nextDouble() < forestKm2(m) / NEW_KM2_YEAR / 52) nest(m, rnd, week);
    }

    static void clear() { dams = null; nests.clear(); week = 0; Lodge.dry.clear(); }
}
