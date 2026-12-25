package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * THE LEADER'S BONUS IN PLAY (TODO 57; `02-CHARACTER` §2, RULED 11-13, Marek: *"you cannot lead yourself (i.e. you need secondary leader to
 * get the bonus yourself). Charisma setting range sounds good"*; built in the skills audit, the 210th): a tenth of the leader's Leadership to
 * every skill of everyone in his range; the BEST leader counts, never a sum, never himself; a second leader in range can lead him.
 * <ul>
 *   <li><b>the range</b> {@value #BLOCKS} blocks a point of Charisma [mine, EXAMPLE]; <i>Commander</i> × 2, <i>Pack Leader</i> × 1.5;</li>
 *   <li><i>Commander</i> lends the player characters in his range half as much again ({@value #COMMAND} ×; the 213th: *My People* at the same gate made the range alone worth nothing);</li>
 *   <li><b>who</b>: the players near him, in a fight and out of it, and the party's own people in a fight ({@link Battle.Target#led}); a man who
 *       is dead, out cold or out of the game leads nobody; the hidden skill is not taught by an example;</li>
 *   <li><i>My People</i>: every PC and every group, wherever they are ({@link #people});</li>
 *   <li><i>Rally</i>: +{@value #RALLY} AP, even above the maximum, to everyone he leads: once a battle, by itself at his first turn with all
 *       his allies in range, or on his word (Q);</li>
 *   <li><i>Ferocious Loyalty</i>: while he is under half his HP, +{@value #GUARD} DT to everyone he leads;</li>
 *   <li>the genes <i>Non serviam</i> and <i>No master</i>: no leader's bonus works on her ({@link #follows}); <i>Lone Wolf</i>: never led; with no ally inside his Charisma's range +2 P, +5 Initiative, healing × 1.5;</li>
 *   <li><i>Mentor</i>: his faction learns by doing × {@value #MENTOR} ({@link Roster#work}).</li>
 * </ul>
 */
final class Lead {
    private Lead() {}

    static final int BLOCKS = 3, RALLY = 2, GUARD = 5;
    static final double SHARE = 0.1, MENTOR = 1.5, LONE_HEALING = 0.5, COMMAND = 1.5;
    static final String LONE = "lone wolf";

    /** One who may lead or be led: where he stands, what he lends, how far. */
    record One(UUID id, String name, Location at, double lends, double range, boolean everywhere, boolean leads, boolean led, boolean commands) {
        /** What he lends one who stands there: nothing out of his range, but for *My People*; a *Commander* more to a player character within it. */
        double to(Location there, boolean pc) { boolean in = within(at, there, range); return in ? Math.floor(lends * (commands && pc ? COMMAND : 1)) : everywhere ? lends : 0; }
    }

    /** What reaches somebody: how much to every skill, from whom ("" = nobody). */
    record Led(double by, String who, UUID from) { static final Led NONE = new Led(0, "", null); }

    /** Whether a leader's bonus works on him at all. */
    static boolean follows(Character c) { return !c.has("Lone Wolf") && !c.hasGene("Non serviam") && !c.hasGene("No master"); }

    /** How far his word carries, in blocks. */
    static double range(Character c) {
        return BLOCKS * Math.max(0, c.attrs(false)[Rules.C]) * (c.hasPerk("Commander") ? 2 : 1) * (c.has("Pack Leader") ? 1.5 : 1);
    }

    /** What he lends: a tenth of his OWN Leadership (never of what another lends him). */
    static double lends(Character c) { return Math.floor(SHARE * c.unled()[Rules.skillIndex("Leadership")]); }

    static One one(UUID id, String name, Location at, Character c) {
        return new One(id, name, at, lends(c), range(c), c.hasPerk("My People"), !c.dead && !c.unconscious() && !c.away, follows(c), c.hasPerk("Commander"));
    }

    static boolean within(Location a, Location b, double r) { return a != null && b != null && a.getWorld() == b.getWorld() && a.distanceSquared(b) <= r * r; }

    /** The best leader of the one who stands here: never himself. */
    static Led best(List<One> all, UUID self, Location at, boolean pc) {
        Led l = Led.NONE;
        for (One o : all) if (o.leads && !o.id.equals(self) && o.to(at, pc) > l.by) l = new Led(o.to(at, pc), o.name, o.id);
        return l;
    }

    static List<One> all(FalloutakPlugin pl) {
        List<One> l = new ArrayList<>();
        for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) { Character c = pl.characters.get(p.getUniqueId()); if (c != null) l.add(one(p.getUniqueId(), c.name.isBlank() ? p.getName() : c.name, p.getLocation(), c)); }
        return l;
    }

    /** What every group gets of a PC with <i>My People</i>, wherever he is (the best of them; 0 = nobody has it). */
    static double people(FalloutakPlugin pl) {
        double b = 0;
        for (Character c : pl.characters.values()) if (!c.dead && c.hasPerk("My People")) b = Math.max(b, lends(c));
        return b;
    }

    static boolean mentor(FalloutakPlugin pl) { for (Character c : pl.characters.values()) if (!c.dead && c.hasPerk("Mentor")) return true; return false; }

    /** Every second and at each turn's start: who is led by whom now. */
    static void tick(FalloutakPlugin pl) {
        List<One> all = all(pl);
        for (One o : all) {
            Character c = pl.characters.get(o.id);
            Led l = o.led && !c.dead && !c.away ? best(all, o.id, o.at, true) : Led.NONE;
            c.led = l.by; c.ledBy = l.who; c.guard = l.from != null && loyal(pl.characters.get(l.from)) ? GUARD : 0;
            if (c.has("Lone Wolf")) lone(c, alone(pl, all, o, c));
        }
    }

    /** <i>Ferocious Loyalty</i>: he is hurt, under half his HP. */
    static boolean loyal(Character c) { return c != null && !c.dead && c.hasPerk("Ferocious Loyalty") && c.hp * 2 < c.hpMax(); }

    private static boolean alone(FalloutakPlugin pl, List<One> all, One me, Character c) {
        double r = BLOCKS * Math.max(0, c.attrs(false)[Rules.C]);
        for (One o : all) if (!o.id.equals(me.id) && !pl.characters.get(o.id).dead && within(o.at, me.at, r)) return false;
        Player p = org.bukkit.Bukkit.getPlayer(me.id);
        Battle.State s = p == null ? null : pl.battle.state(p);
        if (s != null && s.fight != null) for (Map.Entry<UUID, Battle.Target> e : s.fight.targets.entrySet()) {
            Battle.Target t = e.getValue();
            Entity x = t.ally && !t.dead && !t.machine ? org.bukkit.Bukkit.getEntity(e.getKey()) : null;
            if (x != null && within(x.getLocation(), me.at, r)) return false;
        }
        return true;
    }

    static void lone(Character c, boolean alone) {
        boolean on = c.effects.stream().anyMatch(e -> e.slot().equals(LONE));
        if (alone && !on) c.add(new Character.Effect("Lone Wolf: nobody near (+2 P, +5 Initiative, healing × 1.5)", "trait", LONE, false, new int[]{0, 2, 0, 0, 0, 0, 0},
                Map.of("sequence", 5.0, "healing_more", LONE_HEALING), 1e6, null, 100));
        else if (!alone && on) c.effects.removeIf(e -> e.slot().equals(LONE));
    }

    /** The party's own people in a fight: what a player in range lends each. */
    static void figures(FalloutakPlugin pl, Battle.Fight f) {
        if (f == null) return;
        List<One> all = all(pl);
        all.removeIf(o -> !f.players.contains(o.id));
        for (Map.Entry<UUID, Battle.Target> e : f.targets.entrySet()) {
            Battle.Target t = e.getValue();
            if (!t.ally || t.machine || t.dead) continue;
            Entity x = org.bukkit.Bukkit.getEntity(e.getKey());
            Led l = x == null ? Led.NONE : best(all, e.getKey(), x.getLocation(), false);
            t.led = (int) l.by; t.guard = l.from != null && loyal(pl.characters.get(l.from)) ? GUARD : 0;
        }
    }

    // ------------------------------------------------------------------ Rally
    /** A player's turn begins: the bonus counted anew where all stand now, his leader named once a fight, his own Rally if it is time. */
    static void turn(Battle b, Player p, Battle.State s, Character c) {
        tick(b.pl);
        if (s.fight == null) return;
        figures(b.pl, s.fight);
        if (c.led > 0 && !s.ledTold) { s.ledTold = true; p.sendMessage(Component.text(c.ledBy + " leads you: +" + Math.round(c.led) + " to every skill while in range.", NamedTextColor.GREEN)); }
        if (c.hasPerk("Rally") && !s.rallied && allNear(b, p, s, c)) rally(b, p, s, c);
    }

    /** All his allies (at least one) are in his range. */
    static boolean allNear(Battle b, Player p, Battle.State s, Character c) {
        double r = range(c);
        int n = 0;
        for (UUID u : s.fight.players) if (!u.equals(p.getUniqueId())) {
            Player q = org.bukkit.Bukkit.getPlayer(u);
            if (q == null || b.state(q) == null || b.pl.character(q).dead) continue;
            if (!within(q.getLocation(), p.getLocation(), r)) return false;
            n++;
        }
        for (Map.Entry<UUID, Battle.Target> e : s.fight.targets.entrySet()) {
            Battle.Target t = e.getValue();
            if (!t.ally || t.machine || t.dead) continue;
            Entity x = org.bukkit.Bukkit.getEntity(e.getKey());
            if (x == null) continue;
            if (!within(x.getLocation(), p.getLocation(), r)) return false;
            n++;
        }
        return n > 0;
    }

    /** "To me!": +2 AP to everyone he leads, those whose turn runs at once, the others at their next one. Once a battle. */
    static String rally(Battle b, Player p, Battle.State s, Character c) {
        if (s.fight == null || s.rallied) return "! you have rallied them already";
        double r = range(c);
        List<String> who = new ArrayList<>();
        for (UUID u : s.fight.players) if (!u.equals(p.getUniqueId())) {
            Player q = org.bukkit.Bukkit.getPlayer(u);
            Battle.State qs = q == null ? null : b.state(q);
            if (qs == null || b.pl.character(q).dead || !follows(b.pl.character(q)) || !within(q.getLocation(), p.getLocation(), r)) continue;
            if (s.fight.turn.contains(u) && !s.fight.done.contains(u) && qs.round == s.fight.round && !qs.enemyTurn) { qs.ap += RALLY; qs.apAtAnchor += RALLY; b.show(q, qs, b.pl.character(q), "+" + RALLY + " AP"); }
            else qs.rally = RALLY;
            who.add(q.getName());
            q.sendMessage(Component.text(p.getName() + " rallies you: +" + RALLY + " AP.", NamedTextColor.GREEN));
        }
        for (Map.Entry<UUID, Battle.Target> e : s.fight.targets.entrySet()) {
            Battle.Target t = e.getValue();
            Entity x = t.ally && !t.machine && !t.dead ? org.bukkit.Bukkit.getEntity(e.getKey()) : null;
            if (x != null && within(x.getLocation(), p.getLocation(), r)) { t.rally = RALLY; who.add(t.name); }
        }
        if (who.isEmpty()) return "! nobody in range (" + Math.round(r) + " blocks)";
        s.rallied = true;
        p.sendMessage(Component.text("You rally " + String.join(", ", who) + ": +" + RALLY + " AP each.", NamedTextColor.GREEN));
        return "rallied: " + String.join(", ", who);
    }
}
