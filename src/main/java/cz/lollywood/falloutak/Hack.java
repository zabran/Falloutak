package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntSupplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * A MACHINE TAKEN OVER (TODO 230 and the skills audit, 214; Marek 12-24, on the animals' training: *"We should probably later add some similar content to
 * CS with drons, robots and AI"*): what taming in a fight is to Biology ({@link Taming#tameInFight}), a hack is to Computer Science (its border, 12-12:
 * *computers only: programming, a hack, a data search*). Machines alone, never people.
 * <ul>
 *   <li><b>whom</b>: an enemy robot, turret or drone that still runs, within {@value #REACH} blocks (its service radio), {@value #AP} AP;</li>
 *   <li><b>the need</b>: the law of taming, by how strong it is ({@link Rules#tameNeed} of its kill XP: a rifle drone 100, a security robot 131, a heavy humanoid
 *       178); {@value #WRITTEN} less with a hack written for its kind; {@value #OFF} less to only switch it off;</li>
 *   <li><b>at the need sure, below it a roll</b> at skill ÷ need (RULED 11-29: *"players should have chance to try if they need to"*); failed, it shuts him out for this
 *       fight (<i>Power User</i>: one more try);</li>
 *   <li><b>switched off</b> it is out of the fight, whole; <b>turned</b> it fights its own side when he orders it ({@link #ORDER_AP} AP, none from {@value #VOICE}), with
 *       <i>Daemon</i> by itself, with his Computer Science for its skill; after the fight it stands stopped, whole: salvage, or the base;</li>
 *   <li><i>Backdoor</i>: a kind he has once got into stays open to him: no new check;</li>
 *   <li><b>written at the base</b> from a stopped machine of the kind: the need a gate, {@link #days} of his evenings, half with <i>Power User</i>; everyone carries it after.</li>
 * </ul>
 * [the law and the perks RULED; the reach, AP, steps and days mine, EXAMPLE]
 */
final class Hack {
    private Hack() {}

    static final double REACH = 10;
    static final int AP = 6, ORDER_AP = 1, VOICE = 100, WRITTEN = 40, OFF = 20, LEAST = 10;

    /** Its make: what is one kind to a hack (the laser one is the same robot). */
    static String kind(String foe) { return foe == null ? "" : foe.equals("security-robot-laser") ? "security-robot" : foe; }

    static String name(String kind) { Arena.Foe f = Arena.FOES.get(kind); return f == null ? kind : f.name(); }

    /** The need, before anything makes it easier. */
    static int base(String foe) { return Math.max(LEAST, Rules.tameNeed(Math.max(0, Arena.xpOfKey(foe)))); }

    static int need(String foe, boolean written, boolean off) { return Math.max(LEAST, base(foe) - (written ? WRITTEN : 0) - (off ? OFF : 0)); }

    static boolean written(Population pop, String foe) { return pop.hacks.getOrDefault(kind(foe), Double.POSITIVE_INFINITY) <= pop.worldHours; }

    /** A machine somebody could get into: it runs, it is not ours. */
    static boolean open(Battle.Target t) { return t != null && t.machine && !t.dead && !t.stopped && !t.escaped && !t.ally && t.owner == null && t.wheels == null; }

    static List<UUID> near(Player p, Battle b, Battle.State s) {
        List<UUID> l = new ArrayList<>();
        if (s == null || s.fight == null) return l;
        for (Map.Entry<UUID, Battle.Target> e : s.fight.targets.entrySet()) {
            if (!open(e.getValue())) continue;
            Entity x = b.pl.getServer().getEntity(e.getKey());
            if (x != null && x.getWorld().equals(p.getWorld()) && x.getLocation().distance(p.getLocation()) <= REACH) l.add(e.getKey());
        }
        return l;
    }

    /** The machines he has turned and may order now. */
    static List<UUID> mine(Player p, Battle.State s) {
        List<UUID> l = new ArrayList<>();
        if (s != null && s.fight != null) for (Map.Entry<UUID, Battle.Target> e : s.fight.targets.entrySet()) {
            Battle.Target t = e.getValue();
            if (p.getUniqueId().equals(t.hacker) && !t.daemon && !t.ordered && !t.dead && !t.stopped) l.add(e.getKey());
        }
        return l;
    }

    /** His chance at it now, in % (100 = sure). */
    static double chance(Character c, Population pop, Battle.Target t, boolean off) {
        return c.hacked.contains(kind(t.foe)) && c.hasPerk("Backdoor") ? 100 : Rules.criticalChance(Math.round(c.skill("Computer Science")), need(t.foe, written(pop, t.foe), off));
    }

    /** The try itself, without its AP: null = he is in; else what he is told. */
    static String crack(Character c, UUID who, Population pop, Battle.Target t, boolean off, IntSupplier d100) {
        int tries = t.shut.getOrDefault(who, 0);
        if (tries >= (c.hasPerk("Power User") ? 2 : 1)) return "! " + t.name + " has shut you out for this fight";
        double ch = chance(c, pop, t, off);
        if (!Rules.sure(ch)) {
            int d = d100.getAsInt();
            if (d > ch) {
                t.shut.merge(who, 1, Integer::sum);
                return "Computer Science " + Math.round(c.skill("Computer Science")) + " against " + need(t.foe, written(pop, t.foe), off) + " (d100 " + d + " vs " + Math.round(ch) + " %): " + t.name
                        + " shuts you out" + (tries == 0 && c.hasPerk("Power User") ? "; you may try once more" : "") + ".";
            }
        }
        c.hacked.add(kind(t.foe));
        if (off) t.stopped = true;
        else {
            t.ally = t.paid = true;
            t.talking = t.flees = false;
            t.group = Npcs.group(Npcs.Side.PARTY);
            t.operator = null;   // a flown one: his link is yours now
            t.linkLost = false;
            t.hacker = who;
            t.daemon = c.hasPerk("Daemon");
            t.ordered = false;
            if (t.daemon) t.skill = (int) Math.round(c.skill("Computer Science"));
        }
        return null;
    }

    /** One of the fight's actions (Q). */
    static String act(Player p, Battle b, UUID id, boolean off) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null) return "! a hack is one of the fight's actions";
        if (s.enemyTurn) return "! their turn: wait";
        if (!near(p, b, s).contains(id)) return "! no machine to get into within " + Txt.f(REACH) + " blocks";
        Battle.Target t = s.fight.targets.get(id);
        Character c = b.pl.character(p);
        if (t.shut.getOrDefault(p.getUniqueId(), 0) >= (c.hasPerk("Power User") ? 2 : 1)) return "! " + t.name + " has shut you out for this fight";
        if (!b.pay(p, s, c, AP, "hacking " + t.name)) return "! not enough AP (" + AP + ")";
        long xp = Battle.xpOf(t);
        String no = crack(c, p.getUniqueId(), b.pl.roster.pop, t, off, b.d100);
        if (no != null) { b.show(p, s, c, t.name + " shuts you out"); return no; }
        if (b.pl.getServer().getEntity(id) instanceof LivingEntity le) b.label(le, t);
        String award = off ? "" : " " + b.pl.roster.killAward(List.of(p), List.of(xp), t.name + " turned in the fight");
        b.tell(s.fight, p.getName() + (off ? " switches " + t.name + " off: it stops where it is, whole." : " gets into " + t.name + ": it is yours now"
                + (t.daemon ? ", his program fights it by itself." : ", it waits for his orders.") + award), NamedTextColor.GREEN);
        b.show(p, s, c, t.name + (off ? " off" : " turned") + " (" + AP + " AP)");
        b.checkOver(p, s, c);
        return off ? t.name + " is off." : t.name + " is yours" + (t.daemon ? "." : ": order it when it should shoot.");
    }

    static int orderAp(Character c) { return Math.round(c.skill("Computer Science")) >= VOICE ? 0 : ORDER_AP; }

    /** His word to one he has turned: it fights in its next slot of the order. */
    static String order(Player p, Battle b, UUID id) {
        Battle.State s = b.state(p);
        if (s == null || s.enemyTurn || !mine(p, s).contains(id)) return "! nothing of yours to order now";
        Battle.Target t = s.fight.targets.get(id);
        int ap = orderAp(b.pl.character(p));
        if (ap > 0 && !b.pay(p, s, b.pl.character(p), ap, "ordering " + t.name)) return "! not enough AP (" + ap + ")";
        t.ordered = true;
        return t.name + " will go for them in its turn.";
    }

    /** Its turn: true = it stands and waits (turned, without a Daemon and without an order). */
    static boolean waits(Battle.Target t) {
        if (t == null || t.hacker == null || t.daemon) return false;
        if (t.ordered) { t.ordered = false; return false; }
        return true;
    }

    /** After the fight: the turned ones stand stopped, whole (stripped twice as rich, or taken to the base). */
    static List<String> afterFight(Battle.Fight f) {
        List<String> l = new ArrayList<>();
        if (f != null) for (Battle.Target t : f.targets.values()) if (t.hacker != null && !t.dead && !t.stopped) { t.stopped = true; t.ally = false; l.add(t.name + " stands still, whole: strip it, or take it to the base."); }
        return l;
    }

    // ------------------------------------------------------------------ at the base
    /** The days of evenings a hack for this kind takes to write. */
    static double days(String foe, boolean power) { return Math.ceil(base(foe) / 10.0) * (power ? 0.5 : 1); }

    /** The gate to write it: the need it makes (production's needs are never rolled). */
    static int writeNeed(String foe) { return need(foe, true, false); }

    static String write(Population pop, Character c, String foe) {
        String k = kind(foe);
        long cs = Math.round(c.skill("Computer Science"));
        if (pop.hacks.containsKey(k)) return "! a hack for that kind is " + (written(pop, k) ? "written" : "being written");
        if (cs < writeNeed(k)) return "! Computer Science " + cs + " of " + writeNeed(k);
        double d = days(k, c.hasPerk("Power User"));
        pop.hacks.put(k, pop.worldHours + 24 * d);
        return "You start on a hack for its kind (" + name(k) + "): " + Txt.f(d) + " days. Then it is " + WRITTEN + " easier to get into one in a fight, for all of you.";
    }

    /** The line of a stopped machine's page. */
    static String state(Population pop, String foe) {
        String k = kind(foe);
        Double at = pop.hacks.get(k);
        return at == null ? null : written(pop, k) ? "A hack for its kind is written: " + WRITTEN + " easier in a fight." : "A hack for its kind is being written: " + Txt.f(Math.ceil((at - pop.worldHours) / 24)) + " more days.";
    }

    static void buttons(Player p, Battle b, Battle.State s, List<Ui.Btn> l) {
        Character c = b.pl.character(p);
        Population pop = b.pl.roster.pop;
        for (UUID id : mine(p, s)) l.add(Menus.btn("Order " + s.fight.targets.get(id).name + " to fight", (orderAp(c) == 0 ? "no AP" : orderAp(c) + " AP") + ": in its next turn it goes for its own side", x -> { Menus.say(x, order(x, b, id)); Menus.fightActions(x); }));
        for (UUID id : near(p, b, s)) {
            Battle.Target t = s.fight.targets.get(id);
            if (t.shut.getOrDefault(p.getUniqueId(), 0) >= (c.hasPerk("Power User") ? 2 : 1)) continue;
            for (boolean off : new boolean[]{false, true}) {
                double ch = chance(c, pop, t, off);
                l.add(Menus.btn((off ? "Switch off " : "Take over ") + t.name, AP + " AP: your Computer Science " + Math.round(c.skill("Computer Science")) + " against " + need(t.foe, written(pop, t.foe), off) + (Rules.sure(ch) ? " (you can)" : " (a roll at "
                        + Math.round(ch) + " %; failed, it shuts you out)") + (off ? ": it stops, whole" : t.drone != null || !c.hasPerk("Daemon") ? ": it fights its own side" : ": your program fights it by itself"), x -> { Menus.say(x, act(x, b, id, off)); Menus.fightActions(x); }));
            }
        }
    }
}
