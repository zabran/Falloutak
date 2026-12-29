package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * THEIR TRAPS (the 212th, Marek 12-25: *"there should probably be traps around raider camps - at least the band should have it + near the frontlines and maybe even some bases."*).
 * The same traps the players set (`data/traps.json`, 05c §9), the same roll to see them; who lays what is {@link #kit}:
 * <ul>
 *   <li><b>in a fight at their camp</b> (and on any battle map within {@value #FRONT_KM} km of a front): a belt of them on the way to it. Whoever lies within {@value #NOTICE} blocks of one is
 *   looked for by each player once (d100 up to 10 x Perception + half his skill of its kind - half its setter's; sneaking +{@value #CAREFUL}, a danger sense +{@value #SENSE}); seen, it is
 *   marked for all of them and nobody steps on it. Whoever walks onto one unseen sets it off. Its owners know where they lie; any other danger does not;</li>
 *   <li><b>a trap seen</b> is taken apart from beside it ({@value #DISARM_AP} AP, the skill of its kind against its setter's, a roll below it; above {@value #BUNGLE} it goes off) and is his;</li>
 *   <li><b>on the march</b> on foot: a sector of theirs has one on the path at the odds of {@link #onWay}; the best eye finds it, or one of the party treads on it. It leaves him at least 1 HP:
 *   nobody dies of one unseen roll outside a fight. A people that likes us shows us the way;</li>
 *   <li><i>Light Step</i> sets off none; a Lucky Escape finds a dud.</li>
 * </ul>
 * [the kits, the counts, the odds, the reaches and the AP mine, EXAMPLE]
 */
final class Snares {
    private Snares() {}

    enum Post { BAND, CAMP, SEAT, GARRISON, FRONT }

    /** Whose traps lie here: the kind of place, its people's key and name. */
    record Nest(Post post, String key, String name) {}

    static final double FRONT_KM = 3;
    static final int NOTICE = 3, CAREFUL = 20, SENSE = 30, FREE_AP = 4, DISARM_AP = 4, BUNGLE = 95, WIDE = 8, LEAST = 8;

    /** Set by {@link Travel#battleMap} for the fight about to start, taken by {@link Arena}. */
    static Nest next;

    // ------------------------------------------------------------------ who lays what
    static Post post(String key, String src) {
        if (src.equals("patrol")) return null;
        if (key.startsWith("army:")) return key.endsWith("-base") ? Post.GARRISON : Post.FRONT;
        if (!Arena.raiderKind(key)) return null;
        return key.equals("bands") || src.equals("band") ? Post.BAND : src.equals("seat") ? Post.SEAT : Post.CAMP;
    }

    /** Their kit: a band what a wood and a yard give, a camp the smith's jaws too, a seat fused mines, an army its own; the machines what the 2040s made, the League what the raiders have. */
    static List<String> kit(Nest n) {
        String side = Arena.faction(n.key);
        boolean union = "union".equals(side), poor = "league".equals(side);
        return switch (n.post) {
            case BAND -> List.of("Tin-can line", "Snare", "Spike pit", "Deadfall");
            case CAMP -> List.of("Tin-can line", "Snare", "Spike pit", "Bear trap", "Tripwire grenade", "Battery bell");
            case SEAT -> List.of("Battery bell", "Bear trap", "Factory leg-hold trap", "Tripwire grenade", "Fused mine", "Electric wire");
            case GARRISON -> union ? List.of("Stun mine", "Linked sensor net", "Autonomous sentry net", "Networked directional mine") : poor ? List.of("Tin-can line", "Battery bell", "Spike pit", "Fused mine")
                    : List.of("Electric wire", "Motion sensor", "Stun mine", "Directional mine");
            case FRONT -> union ? List.of("Directional mine", "Smart mine", "Linked sensor net", "Networked directional mine") : poor ? List.of("Tin-can line", "Spike pit", "Tripwire grenade", "Fused mine")
                    : List.of("Tripwire grenade", "Fused mine", "Fused mine", "Directional mine", "Motion sensor");
        };
    }

    static int count(Post p) { return switch (p) { case BAND -> 3; case CAMP -> 5; case GARRISON -> 6; case SEAT, FRONT -> 8; }; }

    /** Its layer's skill of the trap's kind. */
    static int skill(Nest n) {
        if ("union".equals(Arena.faction(n.key))) return 90;
        return switch (n.post) { case BAND -> 30; case CAMP -> 40; case SEAT -> 55; case GARRISON, FRONT -> 70; };
    }

    /** The odds that one lies on a walker's own path through their sector. */
    static double onWay(Post p) { return switch (p) { case BAND -> 0.05; case CAMP -> 0.10; case GARRISON, FRONT -> 0.15; case SEAT -> 0.20; }; }

    /** Whose traps lie in this sector: the ones who live in it, else the nearest front's. */
    static Nest nest(WorldMap map, double i, double j) {
        if (map == null || Double.isNaN(i) || Double.isNaN(j)) return null;
        int ci = (int) Math.floor(i), cj = (int) Math.floor(j);
        Nest front = null, here = null;
        double best = FRONT_KM;
        for (WorldMap.Src b : map.bases) {
            if (b.cleared || b.gone || Math.abs(b.i - ci) > 8 || Math.abs(b.j - cj) > 8) continue;
            Post p = post(b.key, b.kind);
            if (p == null) continue;
            WorldMap.Kind k = map.kinds.get(b.key);
            Nest n = new Nest(p, b.key, k == null ? b.group : k.name());
            if (b.i == ci && b.j == cj) { if (here == null || p.ordinal() > here.post.ordinal()) here = n; continue; }
            if (p != Post.FRONT) continue;
            double km = map.km(ci + 0.5, cj + 0.5, b.i + 0.5, b.j + 0.5);
            if (km <= best) { best = km; front = n; }
        }
        return here != null ? here : front;
    }

    /** For the fight about to start: a camp's only against its own people, a front's against anybody. */
    static Nest forFight(WorldMap map, double i, double j, Set<String> foes) {
        Nest n = nest(map, i, j);
        return n == null || n.post != Post.FRONT && foes.stream().noneMatch(k -> theirs(n.key, k)) ? null : n;
    }

    /** One people: the same kind, or the same side of the war. */
    static boolean theirs(String a, String b) { return a.equals(b) || Arena.faction(a) != null && Arena.faction(a).equals(Arena.faction(b)); }

    // ------------------------------------------------------------------ on the battle map
    /** The belt: between 2/5 and 17/20 of the way from the party to them, {@value #WIDE} blocks either side of it; none when they stand round the party already. */
    static List<Battle.Trap> lay(World w, Arena.Layout lay, double px, double pz, double py, double ex, double ez, Nest n, Set<Integer> groups, Set<Long> stand, Random r) {
        List<Battle.Trap> out = new ArrayList<>();
        double dx = ex - px, dz = ez - pz, len = Math.hypot(dx, dz);
        if (len < LEAST) return out;
        double ux = dx / len, uz = dz / len;
        float yaw = (float) Math.toDegrees(Math.atan2(ux, -uz));   // a directional mine looks at the party
        Set<Long> used = new HashSet<>(stand);
        List<String> kit = kit(n);
        for (int k = 0; k < count(n.post); k++) {
            Data.TrapDef d = Data.TRAPS.get(kit.get(r.nextInt(kit.size())));
            double along = 0.4 + 0.45 * r.nextDouble(), off = (2 * r.nextDouble() - 1) * WIDE;
            int[] c = Arena.standNear(w, lay, px + dx * along - uz * off, pz + dz * along + ux * off, (int) Math.round(py), used);
            if (d == null || c == null) continue;
            Battle.Trap t = new Battle.Trap(d, c[0], c[1], c[2], null, skill(n), yaw);
            t.owner = n.name;
            t.owners.addAll(groups);
            out.add(t);
        }
        return out;
    }

    /** He knows where it lies: his own people laid it. */
    static boolean knows(Battle.Trap tr, Battle.Target t) { return tr.owner != null && tr.owners.contains(t.group); }

    private static Battle.Trap at(Battle.Fight f, Location l) {
        if (f != null) for (Battle.Trap t : f.traps) if (t.owner != null && !t.sprung && t.x == l.getBlockX() && t.z == l.getBlockZ() && Math.abs(t.y - l.getBlockY()) <= 1) return t;
        return null;
    }

    /** Why he may not step there, or null: jaws hold his leg, or a trap he knows of lies there. */
    static String stops(Battle.State s, Location from, Location to) {
        if (s.fight == null || from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ()) return null;
        if (s.jaws >= 0) return "your leg is held: Q, Pull your leg out (" + FREE_AP + " AP)";
        Battle.Trap t = at(s.fight, to);
        return t != null && t.known ? "the " + t.def.name() + " lies there: go round it, or take it apart (Q)" : null;
    }

    /** He has stepped there: what he treads on, then what he sees from there. */
    static void stepped(Battle b, Player p, Battle.State s, Character c, Location to) {
        if (s.fight == null || s.fight.over || s.fight.traps.isEmpty()) return;
        look(b, p, s, c, to);
        Battle.Trap t = at(s.fight, to);
        if (t == null) return;
        if (t.known) { b.tell(s.fight, p.getName() + " stops with a foot over the " + t.def.name() + ".", NamedTextColor.YELLOW); return; }
        if (Feats.is(c, "Light Step")) { found(b, s.fight, t); b.tell(s.fight, p.getName() + " feels the " + t.def.name() + " under the sole and steps over it (Light Step).", NamedTextColor.GREEN); return; }
        if (Feats.escapes(c)) { t.sprung = true; b.tell(s.fight, "A click under " + p.getName() + "'s foot, and nothing more: the " + t.def.name() + " is a dud (Lucky Escape).", NamedTextColor.GREEN); return; }
        springs(b, p, s, c, t);
    }

    /** A danger sense: one of theirs he has not seen lies within so many blocks. */
    static boolean felt(Battle b, Player p, double reach) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null) return false;
        for (Battle.Trap t : s.fight.traps) if (t.owner != null && !t.known && !t.sprung && Math.hypot(t.x + 0.5 - p.getLocation().getX(), t.z + 0.5 - p.getLocation().getZ()) <= reach) return true;
        return false;
    }

    /** What the eye has to beat. */
    static double sight(Character c, Data.TrapDef d, double setter, boolean careful) {
        return 10 * c.attr(Rules.P, false) + Battle.weaponSkill(c, d.kind()) / 2 - setter / 2 + d.spot() + (careful ? CAREFUL : 0)
                + (c.other("danger_sense") > 0 ? SENSE : 0) + Genes.spot(c);   // TODO 269: eyes that break camouflage
    }

    private static void look(Battle b, Player p, Battle.State s, Character c, Location to) {
        for (Battle.Trap t : s.fight.traps) {
            if (t.owner == null || t.sprung || t.known || Math.abs(t.y - to.getBlockY()) > 2 || Math.hypot(t.x - to.getBlockX(), t.z - to.getBlockZ()) > NOTICE + 0.5 || !t.looked.add(p.getUniqueId())) continue;
            if (!Feats.passes(c, b.d100.getAsInt(), sight(c, t.def, t.setterSkill, s.sneaking))) continue;
            found(b, s.fight, t);
            b.tell(s.fight, p.getName() + " sees a trap of " + t.owner + ": a " + t.def.name() + ", marked for all of you.", NamedTextColor.GOLD);
        }
    }

    private static void found(Battle b, Battle.Fight f, Battle.Trap t) {
        t.known = true;
        Player any = b.players(f).isEmpty() ? null : b.players(f).get(0);
        if (any == null) return;
        Battle.cosmetic(() -> t.mark = any.getWorld().spawn(new Location(any.getWorld(), t.x + 0.5, t.y + 0.6, t.z + 0.5), org.bukkit.entity.TextDisplay.class, x -> {
            x.text(Component.text("⚠ " + t.def.name(), NamedTextColor.RED));
            x.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            x.setPersistent(false);
        }).getUniqueId());
    }

    /** Its mark gone: sprung, taken apart, or the fight over. */
    static void unmark(Battle b, Battle.Trap t) {
        if (t.mark == null) return;
        Entity e = b.pl.getServer().getEntity(t.mark);
        if (e != null) e.remove();
        t.mark = null;
    }

    static void springs(Battle b, Player p, Battle.State s, Character c, Battle.Trap t) {
        Data.TrapDef d = t.def;
        Battle.Fight f = s.fight;
        World w = p.getWorld();
        Location at = new Location(w, t.x + 0.5, t.y, t.z + 0.5);
        Random rnd = b.rnd;
        int raw = d.max() <= 0 ? 0 : d.min() + rnd.nextInt(d.max() - d.min() + 1);
        StringBuilder log = new StringBuilder(p.getName().toUpperCase(java.util.Locale.ROOT)).append(" WALKS INTO A TRAP of ").append(t.owner).append(", a ").append(d.name()).append(":");
        t.sprung = true;
        unmark(b, t);
        s.sneaking = false;
        switch (d.effect()) {
            case "held", "fall", "knock", "cut" -> {
                Rules.Part by = Battle.trapPart(d.effect());
                b.hitPlayer(p, s, c, at, Combat.damage(raw, 1, 0, d.pen(), c.dtAt(by, "Normal"), c.drAt(by, "Normal"), d.pen() >= 0.8), Combat.critEffects(by, 0, c.attrs(false)), false, 0, log, "dirty", by);
                if (!b.inBattle(p)) return;
                if (d.effect().equals("held")) { s.jaws = d.hold(); log.append(" HELD by the leg: Q, Pull your leg out (").append(FREE_AP).append(" AP, d100 up to ").append(freeing(c, d.hold())).append("), or somebody beside you does it."); }
                if (!d.effect().equals("cut") && !d.effect().equals("held")) b.prone(p, s);
                if (d.effect().equals("fall")) { s.lostTurns = Math.max(s.lostTurns, 1); log.append(" In the pit: your next turn goes on climbing out."); }
            }
            case "blast" -> b.explode(p, s, c, at, p, 0, log, d.min(), d.max());
            case "cone" -> {
                w.spawnParticle(org.bukkit.Particle.EXPLOSION, at, 1);
                Sfx.at(at, "explosion");
                log.append(" the steel balls sweep the cone.");
                for (Player q : new ArrayList<>(b.players(f))) {
                    Battle.State qs = b.state(q);
                    if (qs == null || !q.equals(p) && !Battle.inCone(t.yaw, at.getX(), at.getZ(), q.getLocation().getX(), q.getLocation().getZ(), d.cone(), d.range())) continue;
                    Character qc = b.pl.character(q);
                    Character.BlastHit bh = qc.blastHit(Rules.bearing(qs.faceYaw, q.getLocation().getX(), q.getLocation().getZ(), at.getX(), at.getZ()), d.min() + rnd.nextInt(d.max() - d.min() + 1), qs.stance());
                    StringBuilder own = q.equals(p) ? log : new StringBuilder("The mine's cone:");
                    b.hitPlayer(q, qs, qc, at, bh.dmg(), Combat.critEffects(Rules.Part.TORSO, 0, qc.attrs(false)), false, 0, own, "gunshot", null);
                    if (!q.equals(p) && !own.isEmpty()) Log.send(q, Component.text(own.toString(), NamedTextColor.RED));
                }
                if (!d.friendSafe()) for (Map.Entry<UUID, Battle.Target> en : f.targets.entrySet())
                    if (!en.getValue().dead && b.pl.getServer().getEntity(en.getKey()) instanceof LivingEntity le && Battle.inCone(t.yaw, at.getX(), at.getZ(), le.getLocation().getX(), le.getLocation().getZ(), d.cone(), d.range()))
                        b.hurt(le, en.getValue(), b.spread(en.getValue(), le, at, d.min() + rnd.nextInt(d.max() - d.min() + 1), 1, false), Combat.critEffects(Rules.Part.TORSO, 0, en.getValue().a), false, 0, log);
            }
            case "shock" -> {
                int zap = d.shockMin() + rnd.nextInt(Math.max(1, d.shockMax() - d.shockMin() + 1)), got = Combat.damage(zap, 1, 0, 0, c.dtAt(Rules.Part.LEFT_LEG, "Isolation"), c.drAt(Rules.Part.LEFT_LEG, "Isolation"), false);
                if (got > 0) b.hitPlayer(p, s, c, at, got, Combat.critEffects(Rules.Part.LEFT_LEG, 0, c.attrs(false)), false, 0, log, "burn", Rules.Part.LEFT_LEG);
                if (!b.inBattle(p)) return;
                log.append(b.shockPlayer(p, s, c, got, p.isInWaterOrRain()));
            }
            default -> {   // noise, alert: they all know
                for (Battle.Target x : f.targets.values()) { x.surprised = false; x.touched = true; }
                s.loud = true;
                s.reach = Math.max(s.reach, 200);
                log.append(d.effect().equals("noise") ? " it rattles through the whole camp: they know where you are." : " nothing happens. Somewhere a lamp has just lit: they know where you are.");
            }
        }
        if (!log.isEmpty()) b.tell(f, log.toString(), NamedTextColor.RED);
    }

    // ------------------------------------------------------------------ held, and taken apart
    static int freeing(Character c, int hold) { return Math.max(5, 10 * c.attr(Rules.S, false) - hold); }

    static String pull(Player p, Battle b) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null || s.jaws < 0) return "! nothing holds you";
        if (s.enemyTurn) return "! their turn: wait";
        Character c = b.pl.character(p);
        if (!b.pay(p, s, c, FREE_AP, "the jaws")) return "! not enough AP (" + FREE_AP + ")";
        int d = b.d100.getAsInt(), need = freeing(c, s.jaws);
        if (!Feats.passes(c, d, need)) return "It holds (d100 " + d + " against " + need + ").";
        s.jaws = -1;
        return "Your leg is out (d100 " + d + " against " + need + ").";
    }

    static List<Player> heldNear(Player p, Battle b, Battle.State s) {
        List<Player> l = new ArrayList<>();
        for (Player q : b.players(s.fight)) if (q != p && b.state(q) != null && b.state(q).jaws >= 0 && q.getLocation().distance(p.getLocation()) <= 2.5) l.add(q);
        return l;
    }

    static String open(Player p, Battle b, Player q) {
        Battle.State s = b.state(p), o = b.state(q);
        if (s == null || s.fight == null || o == null || !heldNear(p, b, s).contains(q)) return "! nobody held beside you";
        if (s.enemyTurn) return "! their turn: wait";
        if (!b.pay(p, s, b.pl.character(p), FREE_AP, "the jaws round " + q.getName())) return "! not enough AP (" + FREE_AP + ")";
        o.jaws = -1;
        Log.send(q, Component.text(p.getName() + " opens it: your leg is out.", NamedTextColor.GREEN));
        return "You open it: " + q.getName() + " is free.";
    }

    static List<Battle.Trap> near(Player p, Battle.State s) {
        List<Battle.Trap> l = new ArrayList<>();
        for (Battle.Trap t : s.fight.traps) if (t.owner != null && t.known && !t.sprung && Math.abs(t.y - p.getLocation().getBlockY()) <= 1 && Math.hypot(t.x + 0.5 - p.getLocation().getX(), t.z + 0.5 - p.getLocation().getZ()) <= 2.2) l.add(t);
        return l;
    }

    /** TODO 269: red and green are one colour to some eyes ({@code wires}): a trap comes apart the worse for it. */
    static double hand(Character c, Battle.Trap t) { return Battle.weaponSkill(c, t.def.kind()) + (Feats.is(c, "Thief") ? 25 : 0) + Genes.wires(c); }

    static double chance(Character c, Battle.Trap t) { return Rules.criticalChance(hand(c, t), t.setterSkill); }

    static String disarm(Player p, Battle b, Battle.Trap t) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null || !near(p, s).contains(t)) return "! no trap you know of beside you";
        if (s.enemyTurn) return "! their turn: wait";
        Character c = b.pl.character(p);
        if (!b.pay(p, s, c, Feats.apartAp(c), "the " + t.def.name())) return "! not enough AP (" + Feats.apartAp(c) + ")";
        double ch = chance(c, t);
        int d = Rules.sure(ch) ? 0 : b.d100.getAsInt();
        if (!Rules.sure(ch) && !Feats.passes(c, d, ch)) {
            if (d <= BUNGLE || Feats.is(c, "Light Step")) return "It will not come apart (d100 " + d + " against " + Math.round(ch) + "); you let go in time.";
            springs(b, p, s, c, t);
            return "It goes off in your hands (d100 " + d + ").";
        }
        t.sprung = true;
        unmark(b, t);
        Production.Design x = Production.design(t.def.kind(), t.def.name());
        boolean mine = x != null && t.def.ap() >= 0;
        if (mine && !b.pocket(s, Items.made(x, 1, 100))) s.fight.spoils.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>()).add(Items.made(x, 1, 100));   // the 214th: his at once, to lay again
        return "The " + t.def.name() + (mine ? " is yours: Q lays it again." : " is filled in.") + " " + b.pl.roster.award(p, Rules.checkXp(t.setterSkill, false), "a trap taken apart");
    }

    static void buttons(Player p, Battle b, Battle.State s, List<Ui.Btn> l) {
        Character c = b.pl.character(p);
        if (s.jaws >= 0) l.add(0, Menus.btn("Pull your leg out", FREE_AP + " AP: a d100 up to " + freeing(c, s.jaws) + " (10 x Strength less its spring)", x -> { Menus.say(x, pull(x, b)); Menus.fightActions(x); }));
        for (Player q : heldNear(p, b, s)) l.add(0, Menus.btn("Open the jaws round " + q.getName() + "'s leg", FREE_AP + " AP, no roll: two hands more", x -> { Menus.say(x, open(x, b, q)); Menus.fightActions(x); }));
        for (Battle.Trap t : near(p, s)) {
            double ch = chance(c, t);
            l.add(Menus.btn("Take the " + t.def.name() + " apart", Feats.apartAp(c) + " AP: your " + t.def.kind() + " " + Math.round(hand(c, t)) + " against " + Math.round(t.setterSkill)
                    + (Rules.sure(ch) ? ", sure" : ": a roll at " + Math.round(ch) + " %, over " + BUNGLE + " it goes off") + (t.def.ap() >= 0 ? "; then it is yours" : ""), x -> { Menus.say(x, disarm(x, b, t)); Menus.fightActions(x); }));
        }
    }

    // ------------------------------------------------------------------ on the march
    /** The sectors a walk went through, in order. */
    static List<int[]> sectors(double fi, double fj, double ti, double tj) {
        List<int[]> l = new ArrayList<>();
        int n = (int) Math.ceil(Math.hypot(ti - fi, tj - fj) * 4);
        Set<String> seen = new LinkedHashSet<>();
        for (int k = 0; k <= n; k++) {
            double x = n == 0 ? 0 : (double) k / n;
            int[] c = {(int) Math.floor(fi + (ti - fi) * x), (int) Math.floor(fj + (tj - fj) * x)};
            if (seen.add(c[0] + ":" + c[1])) l.add(c);
        }
        return l;
    }

    /** A march on foot through their ground (who rides keeps to the swept road): what lay on the path; "" = nothing. */
    static String march(WorldMap map, List<Character> cs, List<int[]> way, Random rnd) {
        StringBuilder out = new StringBuilder();
        for (int[] at : way) {
            Nest n = nest(map, at[0] + 0.5, at[1] + 0.5);
            if (n == null || rnd.nextDouble() >= onWay(n.post) || Reputation.band(Reputation.of(n.key)).ordinal() >= Reputation.Band.FRIENDLY.ordinal()) continue;
            List<String> kit = new ArrayList<>(kit(n));
            kit.removeIf(k -> { Data.TrapDef d = Data.TRAPS.get(k); return d == null || d.max() <= 0 && !d.effect().equals("held"); });   // an alarm on a path: nobody hears it out here
            List<Character> up = cs.stream().filter(c -> !c.dead && !c.inArrest()).toList();
            if (kit.isEmpty() || up.isEmpty()) continue;
            Data.TrapDef d = Data.TRAPS.get(kit.get(rnd.nextInt(kit.size())));
            Character eye = null;
            for (Character c : up) if (eye == null && Feats.passes(c, 1 + rnd.nextInt(100), sight(c, d, skill(n), true))) eye = c;
            if (eye != null) { out.append("\n").append(eye.name).append(" stops you all: a ").append(d.name()).append(" on the path, laid by ").append(n.name).append(". You go round it."); continue; }
            Character v = up.get(rnd.nextInt(up.size()));
            out.append("\n").append(v.name).append(" treads on a ").append(d.name()).append(" laid by ").append(n.name).append(": ");
            if (Feats.is(v, "Light Step")) { out.append("a light foot, it does not go off."); continue; }
            if (Feats.escapes(v)) { out.append("a click, and nothing more (Lucky Escape)."); continue; }
            boolean burst = d.effect().equals("blast") || d.effect().equals("cone");
            int raw = d.max() <= 0 ? 0 : d.min() + rnd.nextInt(d.max() - d.min() + 1);
            Rules.Part by = Battle.trapPart(d.effect());
            int dmg = burst ? v.blastHit(0, raw).dmg() : Combat.damage(raw, 1, 0, d.pen(), v.dtAt(by, "Normal"), v.drAt(by, "Normal"), d.pen() >= 0.8);
            dmg = Math.max(0, Math.min(dmg, v.hp - 1));   // never the last HP
            if (dmg > 0) Wounds.open(v, burst ? "gunshot" : "dirty", false);
            out.append(dmg > 0 ? Hud.hit(v, dmg, "normal") : "his boots and clothes stop it").append(".");
        }
        return out.toString();
    }
}
