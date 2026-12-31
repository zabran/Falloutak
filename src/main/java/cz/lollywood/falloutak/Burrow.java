package cz.lollywood.falloutak;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * TODO 77, the Krtek's digging (`09d` §1, RULED round 7: *"an ambush from below; its tunnels drop roads into sinkholes, its molehills the
 * size of sheds, claws through concrete, it digs up what was buried"*; the forms and the numbers [mine, EXAMPLE]):
 * <ul>
 *   <li><b>In a fight</b> it goes under when its prey is farther than it can walk and strike ({@value #DIVE_AP} AP), digs in a straight line
 *   under walls, cover and traps ({@value #BLOCKS_AP} blocks an AP; only metal and water stop it) and comes up from below: the strike lands
 *   on the legs, no guard and no shield against it, and a hit throws him down. Under the ground nothing can be aimed at it, only its ridge
 *   runs over the ground; a blast reaches it through the soil at half, stuns it and brings it up. It feels only who moves: when nobody does,
 *   it comes up to listen. After it has struck it stays up till its next turn.</li>
 *   <li><b>An ambush by it</b> starts from below, beside one of the party.</li>
 *   <li><b>The roads</b>: each den's tunnels drop a stretch near it now and then ({@link #week}): a hole to be filled ({@value #FILL_H} hours'
 *   work, shared) or gone round; the locals fill one in a year.</li>
 *   <li><b>Its den cleared</b>: what its claws have brought up lies in the molehills ({@link #hoard}).</li>
 * </ul>
 */
final class Burrow {

    /** Going under, and how far it digs on an AP: as fast as a man walks. */
    static final int DIVE_AP = 2;
    static final double BLOCKS_AP = 1;
    /** What the soil leaves of a blast, and the AP it costs whoever listens through the ground. */
    static final double SOIL = 0.5;
    static final int STUN_AP = 3;
    /** A blow from below reaches so much of a man's height: the legs. */
    static final double FROM_BELOW = 0.45;
    /** A den drops a stretch of road once in so many weeks, the locals fill one in so many; the work of filling one, in a man's hours (~9 m3 of loose soil). */
    static final int SINK_WEEKS = 26, FILLED_WEEKS = 52;
    static final double FILL_H = 8;
    /** How far from its den it digs, km (the danger map's home range), and the things its molehills hold: a Krtek's, the old one's. */
    static final double RANGE_KM = 4;
    static final int HOARD = 1, OLD_HOARD = 3;
    /** The GM reads of a road fallen in within so many km of the party. */
    static final double NEWS_KM = 15;
    static final int SEARCH_MIN = 60;

    private Burrow() {}

    // ------------------------------------------------------------------ the fight
    /** What stops its claws: metal and what is wet; stone and concrete do not. */
    static boolean digs(Material m) {
        String n = m.name();
        return m.isSolid() && !n.contains("IRON") && !n.contains("COPPER") && !n.contains("NETHERITE") && !n.contains("GOLD_BLOCK") && m != Material.BEDROCK
                && m != Material.ANVIL && m != Material.HEAVY_CORE;
    }

    /**
     * Its way under the ground: the cells of the straight line from {@code from} toward {@code to}, at most {@code n} blocks of it, ending at
     * the last one where it can come up ({@code taken}: somebody stands there); empty when there is none.
     */
    static List<Location> way(Location from, Location to, int n, Set<Path.P> taken) {
        List<Location> l = new ArrayList<>();
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ(), d = Math.hypot(dx, dz);
        if (d < 0.5) return l;
        int y = from.getBlockY(), good = 0;
        for (int k = 1; k <= Math.min(n, (int) Math.ceil(d)); k++) {
            double u = Math.min(1, k / d);
            Location c = new Location(from.getWorld(), Math.floor(from.getX() + dx * u) + 0.5, y, Math.floor(from.getZ() + dz * u) + 0.5);
            Location g = Wheels.ground(c, y, 3);
            Block under = (g == null ? c : g).getBlock().getRelative(0, -1, 0);
            if (g != null && !digs(under.getType()) || g == null && under.isLiquid()) break;
            if (g != null) y = g.getBlockY();
            l.add(g != null ? g : c);
            if (g != null && !taken.contains(new Path.P(g.getBlockX(), g.getBlockY(), g.getBlockZ()))) good = l.size();
        }
        return new ArrayList<>(l.subList(0, good));
    }

    static void hide(LivingEntity le, Battle.Target t) {
        t.under = true;
        Battle.cosmetic(() -> { le.setInvisible(true); le.setCollidable(false); });
        ridge(le.getLocation(), 40);
        Sfx.at(le.getLocation(), "burrow");
    }

    static void show(LivingEntity le, Battle.Target t) {
        t.under = false;
        t.listened = false;
        Battle.cosmetic(() -> { le.setInvisible(false); le.setCollidable(true); });
        ridge(le.getLocation(), 60);
        Sfx.at(le.getLocation(), "emerge");
    }

    /** The earth it throws up where it runs. */
    static void ridge(Location at, int n) {
        Battle.cosmetic(() -> {
            Block g = at.getBlock().getRelative(0, -1, 0);
            at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, 0.2, 0), n, 0.5, 0.15, 0.5, 0, (g.getType().isSolid() ? g.getType() : Material.COARSE_DIRT).createBlockData());
        });
    }

    /** Does it go under this turn: its prey farther than it could walk and still strike. */
    static boolean dives(Battle.Target t, double distance) {
        return t.digs && !t.under && !t.flees && !t.held && !t.legsOff && !t.legCrippled && !t.blind && t.entangled == 0
                && t.ap > DIVE_AP && distance > t.reach + 1 + Math.max(0, t.ap - t.attackAp);
    }

    /**
     * Its turn when it digs ({@link Raiders#plan}): under toward its prey, up beside it when its AP reach that far and leave it a strike,
     * else it waits under the ground where it got to. False: it has nothing to dig for (it walks and bites as any beast).
     */
    static boolean turn(Raiders r, Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, java.util.UUID u) {
        double d = le.getWorld().equals(p.getWorld()) ? le.getLocation().distance(p.getLocation()) : Double.MAX_VALUE;
        if (!t.under) {
            if (!dives(t, d)) return false;
            if (!digs(le.getLocation().getBlock().getRelative(0, -1, 0).getType())) return false;
            t.ap -= DIVE_AP;
            t.under = true;
            s.pending.add(() -> { hide(le, t); r.say(p, t.name + " digs itself in (" + DIVE_AP + " AP): only a ridge of earth runs where it goes."); });
        }
        t.listened = false;
        Set<Path.P> taken = r.taken(s, u, p);
        List<Location> way = way(le.getLocation(), p.getLocation(), (int) Math.floor(t.ap * BLOCKS_AP + 1e-9), taken);
        int near = -1;   // the first place it can strike from
        if (d <= t.reach + 0.75) near = 0;
        for (int i = 0; i < way.size() && near < 0; i++)
            if (Raiders.reaches(way.get(i), p, t) && !taken.contains(new Path.P(way.get(i).getBlockX(), way.get(i).getBlockY(), way.get(i).getBlockZ()))
                    && way.get(i).getBlock().isPassable()) near = i + 1;
        int steps = near >= 0 ? near : way.size();
        for (int i = 0; i < steps; i++) { Location to = way.get(i); s.pending.add(() -> { le.teleport(to); ridge(to, 25); Sfx.at(to, "step"); }); }
        t.ap -= (int) Math.ceil(steps / BLOCKS_AP - 1e-9);
        if (steps > 0) t.moved = true;
        if (near < 0 || t.ap < t.attackAp) {
            boolean beside = near >= 0;
            s.pending.add(() -> r.say(p, "The ridge " + (steps > 0 ? "runs " + steps + " block(s) toward you" : "does not move") + (beside ? " and stops under your feet." : ".")));
            return true;
        }
        t.ap = 0;
        s.pending.add(() -> {
            show(le, t);
            r.b.label(le, t);
            r.say(p, "The ground bursts open: " + t.name + " comes up from below!");
            t.fromBelow = true;
            try { r.bite(p, s, c, le, t); } finally { t.fromBelow = false; }
        });
        return true;
    }

    /** Nobody moves, it feels nobody: a round it listens, then it comes up to hear. True: that was its turn. */
    static boolean listens(Battle b, Battle.Fight f, LivingEntity le, Battle.Target t) {
        if (t == null || !t.under || le == null) return false;
        if (t.swims) return Waters.waits(b, f, t);
        if (!t.listened) { t.listened = true; b.tell(f, "The ridge stops: " + t.name + " feels nobody move.", NamedTextColor.GRAY); return true; }
        show(le, t);
        b.label(le, t);
        b.tell(f, t.name + " comes up to listen.", NamedTextColor.YELLOW);
        return true;
    }

    /** A blast in the ground over it: up it comes, stunned (its ears are the ground). */
    static String shaken(LivingEntity le, Battle.Target t) {
        if (!t.under) return "";
        if (t.swims) Waters.show(le, t); else show(le, t);
        t.apLoss = Math.max(t.apLoss, STUN_AP);
        if (t.swims) return " The burst in the water brings it up, stunned (AP −" + STUN_AP + " next turn).";
        return " The burst shakes it out of the ground, stunned (AP −" + STUN_AP + " next turn).";
    }

    /** An ambush of theirs: whoever digs lies under the party already, each beside one of them. */
    static void lurk(FalloutakPlugin pl, Battle.Fight f, List<Player> party) {
        int k = 0;
        for (java.util.UUID u : f.dummies) {
            Battle.Target t = f.targets.get(u);
            if (t == null || !t.digs || party.isEmpty() || !(pl.getServer().getEntity(u) instanceof LivingEntity le)) continue;
            Location him = party.get(k++ % party.size()).getLocation();
            for (int[] o : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}, {-2, -2}, {1, 0}, {0, 1}}) {
                Location g = Wheels.ground(him.clone().add(o[0], 0, o[1]), him.getBlockY(), 2);
                if (g == null || !digs(g.getBlock().getRelative(0, -1, 0).getType())) continue;
                le.teleport(g);
                t.under = true;
                Battle.cosmetic(() -> { le.setInvisible(true); le.setCollidable(false); });
                break;
            }
        }
    }

    // ------------------------------------------------------------------ the roads
    /** The hours of one man's work a blocked stretch takes: a wreck's, a hole's, a beavers' dam's, the knotweed's ({@link Overgrowth}). */
    static double work(WorldMap m, int i, int j) {
        int k = i * m.w + j;
        return Vehicles.sunk.contains(k) ? FILL_H : Overgrowth.dammed(k) ? Overgrowth.BREAK_H : Overgrowth.choked(m, i, j, Travel.years()) ? Overgrowth.CUT_H : Vehicles.CLEAR_H;
    }

    static boolean den(WorldMap.Src x) { return x.lair && x.kind.startsWith("krtek") && !x.gone && !x.cleared && x.animals > 0; }

    /**
     * A week of the dens' digging: each lets the road over its tunnels fall in once in {@value #SINK_WEEKS} weeks (a stretch within its
     * range drawn, none if the draw finds no road), and the locals fill one hole in {@value #FILLED_WEEKS}. The new holes' sectors.
     */
    static List<int[]> week(WorldMap m, Random rnd) {
        Vehicles.sunk.removeIf(k -> rnd.nextInt(FILLED_WEEKS) == 0);
        List<int[]> l = new ArrayList<>();
        for (WorldMap.Src x : m.lairs) {
            if (!den(x) || rnd.nextInt(SINK_WEEKS) != 0) continue;
            for (int n = 0; n < 40; n++) {
                double a = rnd.nextDouble() * 2 * Math.PI, r = RANGE_KM * Math.sqrt(rnd.nextDouble());
                int i = (int) Math.round(x.i + r * Math.sin(a) / m.ey), j = (int) Math.round(x.j + r * Math.cos(a) / m.ex);
                if (!m.inside(i, j) || Vehicles.blocked(m, i, j)) continue;
                String g = Vehicles.ground(m, i, j);
                if (!g.equals("road") && !g.equals("lane")) continue;
                Vehicles.sunk.add(i * m.w + j);
                l.add(new int[]{i, j});
                break;
            }
        }
        return l;
    }

    /** What the GM reads of it: the holes within {@code km} of a place (the party finds them on its way). */
    static String news(WorldMap m, List<int[]> holes, double i0, double j0, double km) {
        int n = 0;
        double near = Double.MAX_VALUE;
        for (int[] h : holes) { double d = m.km(i0, j0, h[0] + 0.5, h[1] + 0.5); if (d <= km) { n++; near = Math.min(near, d); } }
        return n == 0 ? "" : String.format(Locale.ROOT, "travel: %s fell in near here (the nearest %.0f km off): a Krtek's tunnels", n == 1 ? "a stretch of road" : n + " stretches of road", near);
    }

    // ------------------------------------------------------------------ what was buried
    /** The molehills of the den the party has just cleared, where they stand, until they move on or search them. */
    static final List<String> heap = new ArrayList<>();
    static double heapI = Double.NaN, heapJ = Double.NaN;

    /** The dens of a won clearing: their molehills lie open ({@link #button}). */
    static void cleared(List<String> dens, Random rnd) {
        heap.clear();
        heap.addAll(hoard(dens, rnd));
        heapI = Travel.pi;
        heapJ = Travel.pj;
    }

    static boolean open() { return !heap.isEmpty() && heapI == Travel.pi && heapJ == Travel.pj; }

    /** The world map's button while they lie open: an hour's digging, what is found into his pack. */
    static void button(FalloutakPlugin pl, Player p, List<Ui.Btn> b) {
        if (!open()) return;
        b.add(Menus.btn("Search the Krtek's molehills (1 h)", "heaps as big as a shed: its claws bring up what was buried", x -> { Log.send(x, net.kyori.adventure.text.Component.text(search(pl, x), NamedTextColor.GOLD)); Travel.menu(pl, x); }));
    }

    static String search(FalloutakPlugin pl, Player p) {
        if (!open()) return "! no molehills lie open here";
        List<String> l = new ArrayList<>();
        for (String id : heap) {
            for (org.bukkit.inventory.ItemStack rest : p.getInventory().addItem(Items.make(id, 1)).values()) p.getWorld().dropItem(p.getLocation(), rest);
            l.add(Items.title(id));
        }
        heap.clear();
        String r = Hud.pass(pl.character(p), SEARCH_MIN);
        return "In the heaps its claws have thrown up: " + String.join(", ", l) + "." + (r == null ? "" : " " + r);
    }

    /** Its den cleared: what its claws have brought up, a thing of Tier I-II as a hoard's ({@link Talks#find}); the ids. */
    static List<String> hoard(List<String> dens, Random rnd) {
        List<String> l = new ArrayList<>();
        for (String k : dens) for (int n = k.startsWith("krtek-old") ? OLD_HOARD : k.startsWith("krtek") ? HOARD : 0; n > 0; n--) l.add(Talks.find(rnd));
        return l;
    }
}
