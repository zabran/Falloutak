package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Beast;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * TODO 94, BIG WATERS and what lives in them [the forms and the numbers mine, EXAMPLE]:
 * <ul>
 *   <li><b>On the world map</b>: a lake is what lies open and together (sectors at least half under water, Arag's River layer), deep from {@value #DEEP_KM2} km² on ({@link #deep});
 *   from it a big fish swims wherever a wide water goes on, {@value #NET_KM} km along it ({@link #net}).</li>
 *   <li><b>In a fight</b>: the shore's battle map ({@link #shore}: the water along its west side, shallows, then deep, a jetty). A statblock that {@code swims} never leaves the water: it goes
 *   under ({@value Burrow#DIVE_AP} AP, as the Krtek: nothing to aim at), runs {@value #BLOCKS_AP} blocks an AP and bursts up at whoever it can reach from there; it stays up till its next turn. A blast in
 *   the water strikes it whole and brings it up stunned. Nobody within its reach: it circles, and after {@value #PATIENCE} rounds it is off. One that {@code drags} pulls whom it has bitten off the bank
 *   and under, where the held breath counts; his Athletics against its Strength ({@link #pull}).</li>
 *   <li><b>One that lives with the players</b> ({@link Production.Beast#home}, a hidden quest's): no head of the herd, it finds its own food; it comes into their fights by its water, by itself, and
 *   nothing hostile comes near them at its own lake ({@link #guarded}).</li>
 * </ul>
 */
final class Waters {
    private Waters() {}

    /** A sector counts as open water from this share on, a lake as deep from so many km²; the narrowest water it swims (a share of the sector's width: ~60 m), how far from its lake along it. */
    static final double OPEN = 0.5, DEEP_KM2 = 0.4, NARROW = 2 / 16.0, NET_KM = 30;
    static final String SHORE = "shore";
    /** How far it swims on an AP (twice a man's walk), how many rounds it waits for somebody within its reach, how far from the edge it pulls a man in, how far it is off the bank at the start. */
    static final double BLOCKS_AP = 2;
    static final int PATIENCE = 3, PULL = 3, OFF = 10, DEPTH = 3, SHALLOWS = 4;

    // ------------------------------------------------------------------ the world map's lakes
    /** Each sector's lake (its number; −1 none), and each lake's km². */
    record Lakes(int[] of, double[] km2) {}

    private static WorldMap known;
    private static Lakes lakes;
    private static final Map<Integer, Set<Integer>> NETS = new HashMap<>();

    static Lakes lakes(WorldMap m) {
        if (m == known && lakes != null) return lakes;
        int[] of = new int[m.w * m.h];
        java.util.Arrays.fill(of, -1);
        List<Double> km2 = new ArrayList<>();
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int k = 0; k < of.length; k++) {
            if (of[k] >= 0 || m.river(k / m.w, k % m.w) < OPEN) continue;
            double s = 0;
            of[k] = km2.size();
            q.add(k);
            while (!q.isEmpty()) {
                int a = q.poll(), i = a / m.w, j = a % m.w;
                s += m.river(i, j) * m.area;
                for (int di = -1; di <= 1; di++) for (int dj = -1; dj <= 1; dj++) {
                    int n = (i + di) * m.w + j + dj;
                    if (!m.inside(i + di, j + dj) || of[n] >= 0 || m.river(i + di, j + dj) < OPEN) continue;
                    of[n] = of[k];
                    q.add(n);
                }
            }
            km2.add(s);
        }
        known = m;
        NETS.clear();
        return lakes = new Lakes(of, km2.stream().mapToDouble(Double::doubleValue).toArray());
    }

    /** The deep lake a point lies at (its sector and the eight round it), the largest of several; −1: none. */
    static int deep(WorldMap m, double pi, double pj) {
        if (m == null || Double.isNaN(pi)) return -1;
        Lakes l = lakes(m);
        int best = -1;
        for (int i = (int) pi - 1; i <= (int) pi + 1; i++) for (int j = (int) pj - 1; j <= (int) pj + 1; j++) {
            int k = m.inside(i, j) ? l.of[i * m.w + j] : -1;
            if (k >= 0 && l.km2[k] >= DEEP_KM2 && (best < 0 || l.km2[k] > l.km2[best])) best = k;
        }
        return best;
    }

    /** The party stands by deep water. */
    static boolean here() { return deep(Travel.map, Travel.pi, Travel.pj) >= 0; }

    /** Every deep lake's first sector, in the map's order. */
    static List<int[]> all(WorldMap m) {
        Lakes l = lakes(m);
        List<int[]> out = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (int k = 0; k < l.of.length; k++) if (l.of[k] >= 0 && l.km2[l.of[k]] >= DEEP_KM2 && seen.add(l.of[k])) out.add(new int[]{k / m.w, k % m.w});
        return out;
    }

    /** The deep lake nearest a point (a sector of it), null: the map has none. */
    static int[] nearest(WorldMap m, double pi, double pj) {
        Lakes l = lakes(m);
        int[] best = null;
        double bd = Double.MAX_VALUE;
        for (int k = 0; k < l.of.length; k++) {
            if (l.of[k] < 0 || l.km2[l.of[k]] < DEEP_KM2) continue;
            double d = m.km(pi, pj, k / m.w + 0.5, k % m.w + 0.5);
            if (d < bd) { bd = d; best = new int[]{k / m.w, k % m.w}; }
        }
        return best;
    }

    /** What to call the water of a sector: by the nearest place. */
    static String name(WorldMap m, double i, double j) {
        WorldMap.Place p = m == null ? null : m.nearest(i, j);
        return p == null ? "its lake" : "the lake near " + p.name();
    }

    /** The sectors a big fish of this lake can swim to. */
    static Set<Integer> net(WorldMap m, int lake) {
        Lakes l = lakes(m);
        return NETS.computeIfAbsent(lake, x -> {
            Map<Integer, Double> km = new HashMap<>();
            PriorityQueue<double[]> q = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
            for (int k = 0; k < l.of.length; k++) if (l.of[k] == lake) { km.put(k, 0.0); q.add(new double[]{0, k}); }
            while (!q.isEmpty()) {
                double[] a = q.poll();
                int k = (int) a[1], i = k / m.w, j = k % m.w;
                if (a[0] > km.get(k)) continue;
                for (int di = -1; di <= 1; di++) for (int dj = -1; dj <= 1; dj++) {
                    if (di == 0 && dj == 0 || !m.inside(i + di, j + dj) || m.river(i + di, j + dj) < NARROW) continue;
                    double d = a[0] + Math.hypot(dj * m.ex, di * m.ey);
                    int n = (i + di) * m.w + j + dj;
                    if (d > NET_KM || d >= km.getOrDefault(n, Double.MAX_VALUE)) continue;
                    km.put(n, d);
                    q.add(new double[]{d, n});
                }
            }
            return new HashSet<>(km.keySet());
        });
    }

    /** Can the one that lives at {@code home} (a sector of its lake) come to where the party stands? */
    static boolean comes(WorldMap m, int[] home, double pi, double pj) {
        if (m == null || home == null || Double.isNaN(pi) || !m.inside(home[0], home[1])) return false;
        int lake = lakes(m).of[home[0] * m.w + home[1]];
        if (lake < 0) return false;
        Set<Integer> net = net(m, lake);
        for (int i = (int) pi - 1; i <= (int) pi + 1; i++) for (int j = (int) pj - 1; j <= (int) pj + 1; j++) if (m.inside(i, j) && net.contains(i * m.w + j)) return true;
        return false;
    }

    /** Is the party at its own lake? */
    static boolean at(WorldMap m, int[] home, double pi, double pj) {
        return m != null && home != null && m.inside(home[0], home[1]) && deep(m, pi, pj) >= 0 && deep(m, pi, pj) == lakes(m).of[home[0] * m.w + home[1]];
    }

    // ------------------------------------------------------------------ the one that lives with the players
    /** Those of theirs that can come to where the party stands. */
    static List<Beast> friends() {
        List<Beast> l = new ArrayList<>();
        if (Menus.pl != null && Menus.pl.production != null) for (Beast b : Menus.pl.production.beasts) if (b.home != null && comes(Travel.map, b.home, Travel.pi, Travel.pj)) l.add(b);
        return l;
    }

    /** One of theirs keeps this lake: nothing hostile comes near its bank. Its name, or "". */
    static String guarded() {
        if (Menus.pl != null && Menus.pl.production != null) for (Beast b : Menus.pl.production.beasts) if (at(Travel.map, b.home, Travel.pi, Travel.pj)) return b.name;
        return "";
    }

    /** Is this fight one for the shore's map: with something of the water in it, or one of theirs near enough to come. */
    static boolean wanted(List<Arena.Group> groups) {
        for (Arena.Group g : groups) if (Arena.foe(g.kind().key()).swims()) return true;
        return !friends().isEmpty();
    }

    /** They come into the fight by themselves, where there is water. */
    static void join(Battle b, Player p, Battle.State s) {
        if (s == null || s.fight == null) return;
        for (Beast own : friends()) {
            Training.Kind kd = Training.kind(own);
            Arena.Foe foe = kd == null ? null : Arena.statblock(kd.foe());
            if (foe == null || s.fight.targets.values().stream().anyMatch(t -> own.id.equals(t.beastId))) continue;
            Location at = spot(p.getLocation(), OFF);
            if (at == null) continue;
            LivingEntity e = Arena.spawn(p.getWorld(), foe, at, own.name);
            Battle.Target t = Training.figure(own, own.name, b.rnd);
            t.ally = true;
            t.paid = true;   // the party's own: no kill XP for it
            t.beastOf = p.getUniqueId();
            t.beastId = own.id;
            t.group = Npcs.group(Npcs.Side.PARTY);
            t.field = s.fight.field;
            s.fight.dummies.add(e.getUniqueId());
            s.fight.targets.put(e.getUniqueId(), t);
            b.label(e, t);
            b.tell(s.fight, "The water heaves: " + own.name + " is here, and it knows whose side it is on.", NamedTextColor.GREEN);
        }
    }

    // ------------------------------------------------------------------ the shore's battle map
    /** Where the bank runs at this z: the first x of the land. */
    static int bank(long seed, int x0, int z) { return x0 + 44 + (int) Math.round(3 * Math.sin((z + (seed & 63)) / 9.0) + 1.5 * Math.sin((z + (seed >> 6 & 63)) / 3.7)); }

    /** The lake along the west side, the bank with reeds, willows, boulders and logs to lie behind, a jetty and a boathouse fallen in. */
    static void shore(World w, Random r, int x0, int z0, int size) {
        long bend = r.nextInt(4096);
        int y = Arena.Y;
        for (int z = z0 - Arena.MARGIN + 1; z < z0 + size + Arena.MARGIN - 1; z++) {
            int bank = bank(bend, x0, z);
            for (int x = x0 - Arena.MARGIN + 1; x < bank; x++) {
                int depth = bank - x <= SHALLOWS ? 1 : DEPTH;
                for (int d = 1; d <= DEPTH; d++) Arena.set(w, x, y - d, z, d <= depth ? Material.WATER : Material.SAND);
            }
            for (int x = bank; x < bank + 3; x++) Arena.set(w, x, y - 1, z, r.nextDouble() < 0.6 ? Material.SAND : r.nextBoolean() ? Material.MUD : Material.GRAVEL);
            if (r.nextDouble() < 0.25) for (int h = 0; h < 2; h++) Arena.set(w, bank, y + h, z, Material.SUGAR_CANE);
        }
        int jz = z0 + Arena.coverZ + 4 + r.nextInt(6), jb = bank(bend, x0, jz);
        for (int x = jb - 9; x < jb + 2; x++) for (int z = jz; z < jz + 2; z++) Arena.set(w, x, y - 1, z, Material.SPRUCE_PLANKS);
        int hx = jb + 5, hz = jz - 2;
        for (int x = hx; x < hx + 7; x++) for (int z = hz; z < hz + 6; z++) if (x == hx || x == hx + 6 || z == hz || z == hz + 5) for (int h = 0; h < 1 + r.nextInt(3); h++) Arena.set(w, x, y + h, z, Material.SPRUCE_PLANKS);
        for (int k = 0; k < size / 5; k++) {   // boulders and logs along the bank, some thirty blocks deep
            int z = z0 + 4 + r.nextInt(size - 8), x = bank(bend, x0, z) + 2 + r.nextInt(30);
            Material m = r.nextBoolean() ? Material.MOSSY_COBBLESTONE : Material.OAK_LOG;
            for (int n = 0; n < 1 + r.nextInt(3); n++) if (Arena.freeAt(w, x + n, y, z)) Arena.set(w, x + n, y, z, m);
        }
        for (int k = 0; k < 10; k++) {   // where the party lies: logs washed up, one after another away from the water
            int z = z0 + Arena.coverZ + 1 + r.nextInt(2), x = bank(bend, x0, z) + 3 + 6 * k + r.nextInt(3);
            for (int n = 0; n < 2; n++) if (Arena.freeAt(w, x + n, y, z)) Arena.set(w, x + n, y, z, Material.OAK_LOG);
        }
        for (int k = 0; k < size / 8; k++) {
            int z = z0 + 4 + r.nextInt(size - 8), x = bank(bend, x0, z) + 6 + r.nextInt(Math.max(1, x0 + size - 10 - bank(bend, x0, z)));
            if (Arena.freeAt(w, x, y, z)) Arena.tree(w, r, x, z, Material.OAK_LOG, Material.OAK_LEAVES, 4 + r.nextInt(3));
        }
        for (int k = 0; k < size; k++) {
            int z = z0 + r.nextInt(size), x = bank(bend, x0, z) + 3 + r.nextInt(60);
            if (x < x0 + size && Arena.freeAt(w, x, y, z) && w.getBlockAt(x, y - 1, z).getType() == Material.GRASS_BLOCK) Arena.set(w, x, y, z, r.nextBoolean() ? Material.FERN : Material.SHORT_GRASS);
        }
    }

    // ------------------------------------------------------------------ where it can be
    /** The top of a water: a fish lies in it, its back out. */
    static boolean top(World w, int x, int y, int z) { return w.getBlockAt(x, y, z).getType() == Material.WATER && w.getBlockAt(x, y + 1, z).isPassable() && w.getBlockAt(x, y + 1, z).getType() != Material.WATER; }

    /** The water's top about {@code off} blocks from a man, the nearest there is to that; null: no water within 60 blocks. */
    static Location spot(Location him, double off) {
        World w = him.getWorld();
        Location best = null;
        double bd = Double.MAX_VALUE;
        for (int x = him.getBlockX() - 60; x <= him.getBlockX() + 60; x++) for (int z = him.getBlockZ() - 60; z <= him.getBlockZ() + 60; z++) for (int y = him.getBlockY(); y >= him.getBlockY() - 3; y--) {
            double d = Math.abs(Math.hypot(x + 0.5 - him.getX(), z + 0.5 - him.getZ()) - off);
            if (d >= bd || !top(w, x, y, z)) continue;
            bd = d;
            best = new Location(w, x + 0.5, y, z + 0.5);
        }
        return best;
    }

    /** Its way over the water to where it can bite; empty: from here; null: nowhere. */
    static List<Path.P> way(Location from, java.util.function.Predicate<Location> bites, Set<Path.P> taken) {
        World w = from.getWorld();
        return Path.find(new Path.World() {
            public boolean canStand(int x, int y, int z) { return top(w, x, y, z) && !taken.contains(new Path.P(x, y, z)); }
            public boolean free(int x, int y, int z) { return w.getBlockAt(x, y, z).isPassable(); }
        }, new Path.P(from.getBlockX(), from.getBlockY(), from.getBlockZ()), (x, y, z) -> bites.test(new Location(w, x + 0.5, y, z + 0.5)), 2 * Raiders.SEARCH);
    }

    // ------------------------------------------------------------------ its turn
    static void splash(Location at, int n) { Battle.cosmetic(() -> at.getWorld().spawnParticle(Particle.SPLASH, at.clone().add(0, 1, 0), n, 1, 0.2, 1, 0)); }

    static void hide(LivingEntity le, Battle.Target t) {
        t.under = true;
        Creatures.play(le, "hide");   // its own model dives (263)
        Battle.cosmetic(() -> { le.setInvisible(true); le.setCollidable(false); });
        splash(le.getLocation(), 60);
        Sfx.at(le.getLocation(), "dive");
    }

    static void show(LivingEntity le, Battle.Target t) {
        t.under = false;
        Battle.cosmetic(() -> { le.setInvisible(false); le.setCollidable(true); });
        Creatures.play(le, "rise");
        splash(le.getLocation(), 200);
        Sfx.at(le.getLocation(), "surface");
    }

    /** Its turn at a player: under and up at him, or nobody within its reach. */
    static void turn(Raiders r, Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, UUID u) {
        Battle b = r.b;
        if (t.flees) { off(b, s.fight, le, t, () -> b.checkOver(p, s, c)); return; }
        List<Path.P> way = way(le.getLocation(), x -> Raiders.reaches(x, p, t), r.taken(s, u, p));
        if (way == null) { idle(b, s.fight, le, t, () -> b.checkOver(p, s, c)); return; }
        t.idle = 0;
        int steps = go(s.pending, le, t, way, m -> r.say(p, m));
        if (steps < way.size()) { s.pending.add(() -> r.say(p, "A wave runs " + steps + " block(s) toward you: " + t.name + " is under it.")); return; }
        int bites = Math.max(0, t.ap / t.attackAp);
        if (bites == 0 && t.under) { s.pending.add(() -> r.say(p, "A wave runs " + steps + " block(s) toward you and lies down right beside you.")); return; }   // as the Krtek: it does not show itself for nothing
        t.ap -= bites * t.attackAp;
        if (t.under) s.pending.add(() -> { show(le, t); b.label(le, t); r.say(p, "The water bursts open: " + t.name + " comes up beside you!"); });
        for (int i = 0; i < bites; i++) s.pending.add(() -> { if (Raiders.reaches(le.getLocation(), p, t)) r.bite(p, s, c, le, t); });
    }

    /** ... at somebody else; one of the players' own stays up (nobody of its side is to lose sight of it). */
    static void cross(Raiders r, Battle.Fight f, LivingEntity le, Battle.Target t, Set<Path.P> taken, LivingEntity ol, Battle.Target o, Runnable over) {
        List<Path.P> way = way(le.getLocation(), x -> Math.abs(x.getY() - ol.getLocation().getY()) <= 1.5 && Math.hypot(x.getX() - ol.getLocation().getX(), x.getZ() - ol.getLocation().getZ()) <= t.reach + 0.75, taken);
        if (way == null) { idle(r.b, f, le, t, over); return; }
        t.idle = 0;
        int steps = go(f.pending, le, t, way, m -> r.b.tell(f, m, NamedTextColor.GRAY));
        if (steps < way.size()) { f.pending.add(() -> r.b.tell(f, t.name + " swims " + steps + " block(s) toward " + o.name + ".", NamedTextColor.GRAY)); return; }
        int bites = Math.max(0, t.ap / t.attackAp);
        if (bites == 0 && t.under) return;
        t.ap -= bites * t.attackAp;
        if (t.under) f.pending.add(() -> { show(le, t); r.b.label(le, t); r.b.tell(f, "The water bursts open: " + t.name + " comes up beside " + o.name + ".", NamedTextColor.YELLOW); });
        for (int i = 0; i < bites; i++) f.pending.add(() -> r.strike(f, le, t, ol, o));
    }

    /** It goes under if the way is longer than a stroke, and swims as far as its AP take it, a bite's kept back when that reaches; how many blocks. */
    private static int go(java.util.Collection<Runnable> q, LivingEntity le, Battle.Target t, List<Path.P> way, java.util.function.Consumer<String> say) {
        if (way.isEmpty()) return 0;
        if (!t.under && t.beastOf == null && way.size() > 1 && t.ap > Burrow.DIVE_AP) {
            t.ap -= Burrow.DIVE_AP;
            t.under = true;
            q.add(() -> { hide(le, t); say.accept(t.name + " goes under (" + Burrow.DIVE_AP + " AP): only a wave runs where it swims."); });
        }
        int steps = Math.min(way.size(), (int) Math.floor(t.ap * BLOCKS_AP + 1e-9));
        World w = le.getWorld();
        for (int i = 0; i < steps; i++) {
            Path.P to = way.get(i);
            q.add(() -> { Location l = new Location(w, to.x() + 0.5, to.y(), to.z() + 0.5); l.setDirection(l.toVector().subtract(le.getLocation().toVector()).setY(0)); le.teleport(l); splash(l, 15); });
        }
        t.ap -= (int) Math.ceil(steps / BLOCKS_AP - 1e-9);
        if (steps > 0) t.moved = true;
        return steps;
    }

    /** Nobody it can come at: it circles under the water; its patience over, a hidden quest's goes for what it was after ({@link Quests#harried}), any other is off. */
    private static void idle(Battle b, Battle.Fight f, LivingEntity le, Battle.Target t, Runnable over) {
        t.idle++;
        if (t.beastOf != null) return;   // ours waits
        f.pending.add(() -> {
            if (!t.under) hide(le, t);
            String after = t.idle >= PATIENCE ? Quests.harried(t.foe) : null;
            if (after != null) b.tell(f, after, NamedTextColor.RED);
            else if (t.idle >= PATIENCE) off(b, f, le, t, over);
            else b.tell(f, t.name + " circles under the water: nobody is within its reach. Whoever steps to the edge brings it up.", NamedTextColor.GRAY);
        });
    }

    private static void off(Battle b, Battle.Fight f, LivingEntity le, Battle.Target t, Runnable over) {
        t.escaped = true;
        b.tell(f, "A long wave runs out into the lake: " + t.name + " is gone.", NamedTextColor.YELLOW);
        le.remove();
        over.run();
    }

    /** Nobody to be perceived ({@link Raiders#run}): it stays where it is under the water. */
    static boolean waits(Battle b, Battle.Fight f, Battle.Target t) { b.tell(f, "The water lies still: " + t.name + " is somewhere under it.", NamedTextColor.GRAY); return true; }

    // ------------------------------------------------------------------ pulled under
    /** The Athletics that keeps a hold on the bank against its pull: ten a point of its Strength; below it a roll, as every check ({@link Try}). */
    static int pull(Battle.Target t) { return 10 * t.a[Rules.S]; }

    /** It has bitten one near the edge: held on or pulled in and under (his breath counts there, {@link Hud#headInWater}); "" when he stands too far from deep water. */
    static String drags(Battle b, Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        Location to = bottom(p.getLocation(), le.getLocation(), t.reach + 1 + PULL);
        if (to == null) return "";
        Try.Roll r = Try.at(c, c.skill("Athletics"), pull(t));
        if (r.ok()) return " It drags at you, and you hold on to the bank" + r.text("Athletics") + ".";
        p.teleport(to);
        b.anchor(p, s);
        splash(le.getLocation(), 200);
        return " IT DRAGS YOU UNDER" + r.text("Athletics") + ": you are at the bottom, your breath counts. Swim up and out.";
    }

    /** The bottom of the deep nearest him, round him or the beast, {@code far} blocks from him at most (its reach and {@value #PULL} on); null: none so near. */
    static Location bottom(Location him, Location it, double far) {
        World w = him.getWorld();
        Location best = null;
        double bd = Double.MAX_VALUE;
        for (Location from : List.of(him, it)) for (int x = -PULL - 2; x <= PULL + 2; x++) for (int z = -PULL - 2; z <= PULL + 2; z++) for (int y = 1; y >= -DEPTH; y--) {
            Block k = w.getBlockAt(from.getBlockX() + x, from.getBlockY() + y, from.getBlockZ() + z);
            if (k.getType() != Material.WATER || k.getRelative(0, 1, 0).getType() != Material.WATER || !k.getRelative(0, -1, 0).getType().isSolid()) continue;
            Location l = new Location(w, k.getX() + 0.5, k.getY(), k.getZ() + 0.5);
            double d = Math.hypot(l.getX() - him.getX(), l.getZ() - him.getZ());
            if (d <= far && d < bd) { bd = d; best = l; }
        }
        return best;
    }

    /** The Travel page's line where the party stands by deep water; null elsewhere. */
    static Component line() {
        int k = deep(Travel.map, Travel.pi, Travel.pj);
        if (k < 0) return null;
        String who = guarded();
        return Menus.line("You stand by deep water, " + Txt.f(Math.round(lakes(Travel.map).km2[k] * 10) / 10.0) + " km² of it" + (who.isEmpty() ? "." : ": " + who + " keeps it, and nothing hostile comes near its bank."), who.isEmpty() ? NamedTextColor.GRAY : NamedTextColor.GREEN);
    }

    /** The nearest deep water, in words; "" where there is none. */
    static String nearest() {
        int[] n = Travel.map == null || Double.isNaN(Travel.pi) ? null : nearest(Travel.map, Travel.pi, Travel.pj);
        return n == null ? "" : name(Travel.map, n[0], n[1]) + ", " + Math.round(Travel.map.km(Travel.pi, Travel.pj, n[0] + 0.5, n[1] + 0.5)) + " km from here";
    }
}
